package kz.lexi.data.repository.sync

import java.io.IOException
import java.util.UUID
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kz.lexi.core.common.AppResult
import kz.lexi.data.repository.AccountKey
import kz.lexi.data.repository.auth.SessionManager
import kz.lexi.domain.repository.SyncRepository

/**
 * Synchronizes the open account while the application is running. Starts after sign-in and after the
 * session comes back online. Signing out or changing the account cancels everything in progress.
 */
class SyncRunner internal constructor(
    private val accounts: Flow<AccountKey?>,
    private val records: SyncRepository,
    private val personal: (UUID) -> Flow<Any>,
    private val exchange: suspend (UUID) -> AppResult<Unit>,
) {
    constructor(sessions: SessionManager, records: SyncRepository, preferences: PreferenceSync) : this(
        sessions.active.map { account ->
            account?.takeUnless { it.offline }?.let { AccountKey(it.user.id, it.epoch) }
        }, records, preferences::observe, preferences::sync)

    private val poll = 1.minutes
    private val refresh = 10.minutes

    suspend fun run() = accounts.distinctUntilChanged().collectLatest { account ->
        if (account != null) coroutineScope {
            launch { preferences(account.owner) }
            launch { records(account.owner) }
        }
    }

    // Every local change restarts the exchange. An interrupted one is safe to repeat.
    private suspend fun preferences(owner: UUID) = personal(owner)
        .catch { if (it !is IOException) throw it }
        .collectLatest { repeating({ delay(refresh) }) { exchange(owner) } }

    private suspend fun repeating(rest: suspend () -> Unit, action: suspend () -> AppResult<Unit>): Nothing {
        var pause = 30.seconds
        while (true) {
            if (action() is AppResult.Success) {
                pause = 30.seconds
                rest()
            } else {
                delay(pause)
                pause = minOf(pause * 2, refresh)
            }
        }
    }

    private suspend fun records(owner: UUID): Nothing = repeating({
        // Whatever remains now cannot be sent yet. Only new local changes start an early run.
        val rest = records.pendingCount(owner)
        withTimeoutOrNull(refresh) {
            do delay(poll) while (records.pendingCount(owner) == rest)
        }
    }) { records.sync(owner) }
}
