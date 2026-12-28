package kz.lexi.data.repository.auth

import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.*
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.database.local.LocalStorage
import kz.lexi.data.network.auth.*
import kz.lexi.domain.repository.AuthRepository

class RoomAccounts(private val local: LocalStorage, private val clock: ClockProvider) : LocalAccounts {
    override suspend fun initialize(owner: UUID): AppResult<User> {
        val now = clock.now()
        val meta = RecordMeta(now, now)
        val user = User(owner, meta)
        val result = local.initialize(owner, user, UserProfile(owner, "Пайдаланушы", meta),
            UserSettings(owner, ZoneId.systemDefault(), 10, null, meta))
        return when (result) {
            is AppResult.Failure -> result
            is AppResult.Success -> existing(owner)
        }
    }

    override suspend fun existing(owner: UUID) = local.account(owner)
}

class SupabaseAuthRepository(
    private val remote: AuthRemote,
    private val sessions: SessionManager,
) : AuthRepository {
    private val emailPattern = Regex("""[^@\s]+@[^@\s]+\.[^@\s]+""")
    private fun bad(field: String) = AppResult.Failure(ValidationError(field, ValidationError.Reason.INVALID_FORMAT))
    private fun emailOk(email: String) = email.length <= 254 && emailPattern.matches(email)
    private fun passwordOk(password: String) = password.length >= 8 && password.isNotBlank()
    private fun codeOk(code: String) = code.matches(Regex("[0-9]{6,10}"))

    override fun observeCurrentUser() = sessions.active.map { it?.user }.distinctUntilChanged()
    override suspend fun restoreSession() = sessions.restore()
    override suspend fun signOut(userId: UUID) = sessions.signOut(userId)

    override suspend fun signUp(email: String, password: String): AppResult<Unit> {
        if (!emailOk(email)) return bad("email")
        if (!passwordOk(password)) return bad("password")
        sessions.begin()
        return when (val result = remote.signup(email, password)) {
            is AppResult.Failure -> result
            // Signup never establishes the local session. Require the email verification grant.
            is AppResult.Success -> if (result.value == null) AppResult.Success(Unit)
                else AppResult.Failure(AuthenticationError.FORBIDDEN)
        }
    }

    private suspend fun authenticate(request: suspend () -> AppResult<Tokens>): AppResult<User> {
        val ticket = sessions.begin()
        return when (val result = request()) {
            is AppResult.Failure -> result
            is AppResult.Success -> sessions.accept(ticket, result.value)
        }
    }

    override suspend fun signIn(email: String, password: String): AppResult<User> {
        if (!emailOk(email)) return bad("email")
        if (password.isBlank()) return bad("password")
        return authenticate { remote.login(email, password) }
    }

    override suspend fun confirmEmail(email: String, code: String): AppResult<User> {
        if (!emailOk(email)) return bad("email")
        if (!codeOk(code)) return bad("otp")
        return authenticate { remote.verify(email, code, false) }
    }

    override suspend fun resendCode(email: String) = if (emailOk(email)) remote.resend(email) else bad("email")
    override suspend fun resetPassword(email: String) = if (emailOk(email)) remote.recover(email) else bad("email")

    override suspend fun finishRecovery(email: String, code: String, password: String): AppResult<Unit> {
        if (!emailOk(email)) return bad("email")
        if (!codeOk(code)) return bad("otp")
        if (!passwordOk(password)) return bad("password")
        val grant = when (val result = remote.verify(email, code, true)) {
            is AppResult.Failure -> return result
            is AppResult.Success -> result.value
        }
        // Recovery credentials are never submitted to SessionManager or exposed to navigation.
        try {
            val identity = remote.current(grant.access)
            if (identity is AppResult.Failure) return identity
            if ((identity as AppResult.Success).value != grant.owner)
                return AppResult.Failure(AuthenticationError.UNAUTHORIZED)
            return remote.change(grant.access, password)
        } finally {
            remote.logout(grant.access)
        }
    }
}
