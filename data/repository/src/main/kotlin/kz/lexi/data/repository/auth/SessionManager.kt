package kz.lexi.data.repository.auth

import java.time.Duration
import kz.lexi.data.repository.AccountKey
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kz.lexi.core.common.*
import kz.lexi.core.model.User
import kz.lexi.data.network.auth.*

data class BootTime(val boot: Int, val millis: Long) {
    init { require(boot >= 0 && millis >= 0) }
}

fun interface BootClock { fun sample(): BootTime? }

class SavedSession(val tokens: Tokens, val verifiedAt: Long, val anchor: BootTime? = null, val epoch: UUID = UUID.randomUUID())

interface SessionVault {
    suspend fun read(): SavedSession?
    suspend fun write(value: SavedSession)
    suspend fun clear()
}

interface LocalAccounts {
    suspend fun initialize(owner: UUID): AppResult<User>
    suspend fun existing(owner: UUID): AppResult<User>
}

class ActiveAccount(val user: User, val epoch: UUID, val offline: Boolean)

class SessionManager(
    private val remote: AuthRemote,
    private val vault: SessionVault,
    private val accounts: LocalAccounts,
    private val clock: ClockProvider,
    private val bootClock: BootClock,
) {
    private val lock = Mutex()
    private val refreshLock = Mutex()
    private var generation = 0L
    private var saved: SavedSession? = null
    private var loaded = false
    private var pendingVerification = false
    private var renewedAccess: String? = null

    private class Rotation(val source: String, val result: Deferred<AppResult<Tokens>>)
    // The server consumes the old token even if the caller is cancelled. The exchange therefore
    // outlives its caller, and the next check picks up the result. Guarded by refreshLock.
    private val exchanges = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private var rotation: Rotation? = null
    private val mutable = MutableStateFlow<ActiveAccount?>(null)
    val active = mutable.asStateFlow()
    private val denied = AppResult.Failure(AuthenticationError.UNAUTHORIZED)
    private val storageFailure = AppResult.Failure(StorageError.WRITE)
    private fun now() = clock.now().epochSecond

    private fun graceMillis(session: SavedSession): Long {
        val then = session.anchor ?: return 0
        val current = bootClock.sample() ?: return 0
        if (current.boot != then.boot || current.millis < then.millis) return 0
        return (Duration.ofHours(24).toMillis() - (current.millis - then.millis)).coerceAtLeast(0)
    }

    private fun withinGrace(session: SavedSession) = graceMillis(session) > 0

    private fun remainingLocked(key: AccountKey): Long {
        val account = mutable.value ?: return 0
        val session = saved ?: return 0
        if (account.epoch != key.epoch || account.user.id != key.owner || session.tokens.owner != key.owner) return 0
        return graceMillis(session)
    }

    // Display only. Never use a decoded claim to authenticate or authorize a request.
    suspend fun profileEmail(owner: UUID, epoch: UUID): String? = lock.withLock {
        if (remainingLocked(AccountKey(owner,epoch)) <= 0) return@withLock null
        val segment = saved?.tokens?.access?.split('.')?.getOrNull(1) ?: return@withLock null
        try {
            val claims = org.json.JSONObject(String(java.util.Base64.getUrlDecoder().decode(segment), Charsets.UTF_8))
            if (claims.optString("sub") != owner.toString()) null
            else claims.optString("email").takeIf { it.contains('@') && it.length <= 254 }
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: org.json.JSONException) {
            null
        }
    }

    internal suspend fun remaining(key: AccountKey) = lock.withLock { remainingLocked(key) }

    internal suspend fun <T> localWrite(key: AccountKey, transaction: suspend (UUID) -> AppResult<T>): AppResult<T> =
        lock.withLock {
            if (remainingLocked(key) <= 0) return@withLock denied
            val result = transaction(key.owner)
            if (result is AppResult.Failure || remainingLocked(key) > 0) result else denied
        }

    private suspend fun erase(): Boolean {
        generation++
        saved = null
        mutable.value = null
        loaded = true
        return try {
            withContext(NonCancellable) { vault.clear() }
            true
        } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
    }

    suspend fun begin(): Long = lock.withLock { ++generation }

    suspend fun accept(ticket: Long, tokens: Tokens): AppResult<User> {
        val identity = remote.current(tokens.access)
        if (identity is AppResult.Failure) return identity
        if ((identity as AppResult.Success).value != tokens.owner) return denied
        return lock.withLock {
            if (ticket != generation) return@withLock denied
            val local = accounts.initialize(tokens.owner)
            if (local is AppResult.Failure) return@withLock local
            val user = (local as AppResult.Success).value
            if (user.id != tokens.owner) return@withLock denied
            if (!persist(SavedSession(tokens, now(), bootClock.sample()))) return@withLock storageFailure
            generation++
            pendingVerification = false
            mutable.value = ActiveAccount(user, checkNotNull(saved).epoch, false)
            local
        }
    }

    private suspend fun persist(next: SavedSession): Boolean = try {
        withContext(NonCancellable) {
            vault.write(next)
            saved = next
            loaded = true
        }
        true
    } catch (e: CancellationException) { throw e } catch (_: Exception) {
        erase()
        false
    }

    suspend fun signOut(owner: UUID): AppResult<Unit> {
        val previous = lock.withLock {
            val current = saved ?: return denied
            if (current.tokens.owner != owner) return denied
            if (!erase()) return storageFailure
            current
        }
        return remote.logout(previous.tokens.access)
    }

    suspend fun restore(): AppResult<User?> = refreshLock.withLock {
        val (ticket, previous) = lock.withLock {
            if (!loaded) {
                try {
                    saved = vault.read()
                    loaded = true
                } catch (e: CancellationException) { throw e } catch (_: Exception) {
                    erase()
                    return AppResult.Failure(StorageError.CORRUPTED)
                }
            }
            generation to (saved ?: return AppResult.Success(null))
        }
        checkSession(ticket, previous)
    }

    // Refresh only while this same account and navigation epoch are still active.
    suspend fun maintain(): AppResult<User?> = refreshLock.withLock {
        val (ticket, previous) = lock.withLock {
            val account = mutable.value
            // Without an active account the stored session is still waiting for a successful check.
            val old = saved ?: return if (account == null) AppResult.Success(null) else denied
            if (account != null && !pendingVerification && !account.offline && withinGrace(old) && old.tokens.expiresAt > now() + 60) return AppResult.Success(account.user)
            generation to old
        }
        checkSession(ticket, previous)
    }

    /**
     * Forced refresh after a server 401. Concurrent callers share one rotation: whoever arrives later
     * finds that [rejected] is no longer current. A token obtained here is never force-renewed again,
     * so a server that rejects every token cannot start a refresh loop.
     */
    internal suspend fun renew(owner: UUID, rejected: String): AppResult<String> = refreshLock.withLock {
        val (ticket, previous) = lock.withLock {
            val account = mutable.value ?: return denied
            val current = saved ?: return denied
            if (account.user.id != owner || current.tokens.owner != owner) return denied
            if (account.offline || pendingVerification) return AppResult.Failure(NetworkError.Offline)
            if (current.tokens.access != rejected) return AppResult.Success(current.tokens.access)
            if (rejected == renewedAccess) return denied
            generation to current
        }
        val result = checkSession(ticket, previous, force = true)
        if (result is AppResult.Failure) return result
        lock.withLock {
            val account = mutable.value
            val current = saved
            if (account == null || current == null || account.epoch != previous.epoch) return denied
            if (account.offline || pendingVerification) return AppResult.Failure(NetworkError.Offline)
            renewedAccess = current.tokens.access
            AppResult.Success(current.tokens.access)
        }
    }

    private suspend fun rotate(refresh: String): AppResult<Tokens> {
        val current = rotation?.takeIf { it.source == refresh }
            ?: Rotation(refresh, exchanges.async { remote.refresh(refresh) }).also { rotation = it }
        val result = try {
            current.result.await()
        } catch (e: CancellationException) {
            // Keep the exchange only when the caller, not the exchange itself, was cancelled.
            if (current.result.isCancelled) rotation = null
            throw e
        }
        if (result is AppResult.Failure) rotation = null
        return result
    }

    private suspend fun checkSession(ticket: Long, previous: SavedSession, force: Boolean = false): AppResult<User?> {
        val old = previous.tokens
        var tokens = old
        if (force || old.expiresAt <= now() + 60) {
            when (val result = rotate(old.refresh)) {
                is AppResult.Failure -> return failed(ticket, previous, result)
                is AppResult.Success -> tokens = result.value
            }
            if (tokens.owner != old.owner) return failed(ticket, previous, denied)
            // Rotation consumes the old refresh token. Keep the last verified timestamp
            // and block cloud requests until /user confirms this pair.
            val committed = withContext(NonCancellable) {
                lock.withLock {
                    if (generation != ticket) return@withLock false
                    pendingVerification = true
                    persist(SavedSession(tokens, previous.verifiedAt, previous.anchor, previous.epoch))
                }
            }
            rotation = null
            if (!committed) return storageFailure
        }
        val identity = remote.current(tokens.access)
        if (identity is AppResult.Failure) return failed(ticket, previous, identity)
        if ((identity as AppResult.Success).value != old.owner) return failed(ticket, previous, denied)
        return lock.withLock {
            if (ticket != generation) return@withLock denied
            // An open account is already initialized. A Room write here, under the lock, could wait for an
            // exercise transaction that is itself waiting for this lock.
            val open = mutable.value?.user?.takeIf { it.id == old.owner }
            val user = if (open != null) AppResult.Success(open) else accounts.initialize(old.owner)
            if (user is AppResult.Failure) {
                erase()
                return@withLock user
            }
            if (!persist(SavedSession(tokens, now(), bootClock.sample(), previous.epoch))) return@withLock storageFailure
            pendingVerification = false
            val epoch = previous.epoch
            mutable.value = ActiveAccount((user as AppResult.Success).value, epoch, false)
            user
        }
    }

    // Only an explicit refusal by the auth server ends the session. TLS failures, unreadable replies
    // and unknown statuses say nothing about the refresh token.
    private fun refused(failure: AppResult.Failure) = failure.error is AuthenticationError

    private suspend fun failed(ticket: Long, previous: SavedSession, failure: AppResult.Failure): AppResult<User?> =
        lock.withLock {
            if (ticket != generation) return@withLock denied
            if (!refused(failure) && withinGrace(previous)) {
                val local = accounts.existing(previous.tokens.owner)
                if (local is AppResult.Success && local.value.id == previous.tokens.owner) {
                    mutable.value = ActiveAccount(local.value, previous.epoch, true)
                    return@withLock local
                }
            }
            if (refused(failure)) erase() else mutable.value = null
            failure
        }

    internal suspend fun <T> authorized(owner: UUID, action: suspend (String) -> AppResult<T>): AppResult<T> {
        val account = active.value ?: return denied
        if (account.user.id != owner) return denied
        val check = maintain()
        if (check is AppResult.Failure) return check
        val token = lock.withLock {
            if (mutable.value?.epoch != account.epoch) return denied
            if (pendingVerification || mutable.value?.offline != false) return AppResult.Failure(NetworkError.Offline)
            saved?.tokens?.access ?: return denied
        }
        val result = action(token)
        return if (active.value?.epoch == account.epoch) result else denied
    }
}
