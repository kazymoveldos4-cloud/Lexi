package kz.lexi.data.network.auth

import java.util.UUID
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kz.lexi.core.common.*
import kz.lexi.data.network.error.NetworkExecutor
import retrofit2.Response

class Tokens(val access: String, val refresh: String, val expiresAt: Long, val owner: UUID)
interface AuthRemote {
    suspend fun signup(email: String, password: String): AppResult<Tokens?>
    suspend fun login(email: String, password: String): AppResult<Tokens>
    suspend fun verify(email: String, code: String, recovery: Boolean): AppResult<Tokens>
    suspend fun refresh(token: String): AppResult<Tokens>
    suspend fun current(access: String): AppResult<UUID>
    suspend fun logout(access: String): AppResult<Unit>
    suspend fun recover(email: String): AppResult<Unit>
    suspend fun resend(email: String): AppResult<Unit>
    suspend fun change(access: String, password: String): AppResult<Unit>
}

class SupabaseAuth(
    private val api: AuthApi?,
    private val executor: NetworkExecutor,
    private val json: Json,
    private val clock: ClockProvider,
) : AuthRemote {
    private val invalid = AppResult.Failure(ValidationError("response", ValidationError.Reason.INVALID_FORMAT))
    private val denied = AppResult.Failure(AuthenticationError.UNAUTHORIZED)

    private fun failure(response: Response<*>): AppResult.Failure {
        val status = response.code()
        val body = response.errorBody()?.use { it.string() }.orEmpty()
        val problem = try { json.decodeFromString<AuthProblem>(body) } catch (_: SerializationException) { null }
        if (status >= 500 || status == 429 || status == 408) return AppResult.Failure(classifyHttpError(status))
        return when (problem?.code ?: problem?.error) {
            "over_email_send_rate_limit", "over_request_rate_limit" -> AppResult.Failure(NetworkError.RateLimited)
            "email_not_confirmed" -> AppResult.Failure(AuthenticationError.FORBIDDEN)
            "weak_password", "same_password" -> AppResult.Failure(ValidationError("password", ValidationError.Reason.INVALID_FORMAT))
            "otp_expired", "otp_disabled" -> AppResult.Failure(ValidationError("otp", ValidationError.Reason.INVALID_FORMAT))
            "invalid_credentials", "invalid_grant", "refresh_token_not_found", "refresh_token_already_used",
            "session_not_found", "session_expired", "bad_jwt", "user_not_found", "invalid_token" -> denied
            else -> AppResult.Failure(classifyHttpError(status))
        }
    }

    private suspend fun <T : Any> call(block: suspend AuthApi.() -> Response<T>): AppResult<T> {
        val service = api ?: return AppResult.Failure(UnknownError)
        return executor.execute({ response -> failure(response).error }) { service.block() }
    }

    private suspend fun identity(access: String): AppResult<Identity> {
        val service = api ?: return AppResult.Failure(UnknownError)
        return executor.read({ response -> failure(response).error }) { service.user("Bearer $access") }
    }

    private fun uuid(raw: String?): UUID? = try {
        raw?.let { UUID.fromString(it) }?.takeIf { it.toString().equals(raw, true) && it != UUID(0, 0) }
    } catch (_: IllegalArgumentException) { null }

    private fun mapped(g: Grant): AppResult<Tokens> {
        val owner = uuid(g.user?.id) ?: return invalid
        val now = clock.now().epochSecond
        val expiry = g.expiry ?: g.lifetime?.takeIf { it in 1..604800 }?.plus(now) ?: return invalid
        if (expiry <= now || g.access.isNullOrBlank() || g.refresh.isNullOrBlank() ||
            g.access.any { it.code !in 33..126 }) return invalid
        return AppResult.Success(Tokens(g.access, g.refresh, expiry, owner))
    }

    private fun tokens(result: AppResult<Grant>) = when (result) {
        is AppResult.Failure -> result
        is AppResult.Success -> mapped(result.value)
    }

    override suspend fun signup(email: String, password: String): AppResult<Tokens?> =
        when (val result = call { signup(Credentials(email, password)) }) {
            is AppResult.Failure -> result
            is AppResult.Success -> {
                val g = result.value
                if (g.access == null && g.refresh == null && uuid(g.id) != null) AppResult.Success(null)
                else mapped(g)
            }
        }

    override suspend fun login(email: String, password: String) = tokens(call { login(Credentials(email, password)) })
    override suspend fun verify(email: String, code: String, recovery: Boolean) =
        tokens(call { verify(Code(email, code, if (recovery) "recovery" else "signup")) })
    override suspend fun refresh(token: String): AppResult<Tokens> {
        val service = api ?: return AppResult.Failure(UnknownError)
        return tokens(executor.execute({ response ->
            // A malformed refresh token is reported as validation_failed and can never succeed later.
            failure(response).error.let { if (it == NetworkError.OtherHttp(400)) AuthenticationError.UNAUTHORIZED else it }
        }) { service.refresh(Rotation(token)) })
    }
    override suspend fun current(access: String): AppResult<UUID> = when (val result = identity(access)) {
        is AppResult.Failure -> result
        is AppResult.Success -> {
            val identity = result.value
            if (identity.anonymous || identity.confirmed.isNullOrBlank()) denied
            else uuid(identity.id)?.let { AppResult.Success(it) } ?: invalid
        }
    }
    override suspend fun logout(access: String) = call { logout("Bearer $access").let { if (it.isSuccessful) Response.success(Unit) else it } }
    override suspend fun recover(email: String) = call { recover(Address(email)) }
    override suspend fun resend(email: String) = call { resend(Address(email, "signup")) }
    override suspend fun change(access: String, password: String) =
        call { change("Bearer $access", Password(password)) }.map { Unit }
}
