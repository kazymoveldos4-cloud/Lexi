package kz.lexi.data.repository

import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.selects.select
import kz.lexi.core.common.*
import kz.lexi.core.model.ReviewHistory
import kz.lexi.core.model.SyncStatus
import kz.lexi.data.database.local.LocalSync
import kz.lexi.data.database.local.RecordKind
import kz.lexi.data.repository.auth.SessionManager

internal data class AccountKey(val owner: UUID, val epoch: UUID)
internal data class LocalRevision(val updatedAt: Instant)
internal data class ServerRevision(val value: Long) {
    init { require(value >= 0) }
}

internal data class PendingRecord(
    val account: AccountKey,
    val kind: RecordKind,
    val id: UUID,
    val local: LocalRevision,
)

/** Frozen payload for a single attempt and all retries after a lost response. */
internal data class ReviewSubmission(
    val account: AccountKey,
    val event: ReviewHistory,
    val expectedProgress: ServerRevision,
) {
    init {
        require(event.userId == account.owner && event.meta.deletedAt == null)
        require(event.meta.syncStatus == SyncStatus.PENDING)
    }

    val pending = PendingRecord(account, RecordKind.REVIEW_HISTORY, event.id, LocalRevision(event.meta.updatedAt))
}

/** Capture once per operation or subscription. Never rebind an existing request to a new login. */
class RepositoryScope(private val sessions: SessionManager) {
    private val denied = AppResult.Failure(AuthenticationError.UNAUTHORIZED)

    internal fun activeKey() = sessions.active.value?.let { AccountKey(it.user.id, it.epoch) }

    internal suspend fun capture(owner: UUID): AccountKey? {
        val account = sessions.active.value ?: return null
        if (account.user.id != owner) return null
        return AccountKey(owner, account.epoch).takeIf { sessions.remaining(it) > 0 }
    }

    private suspend fun awaitInvalidation(key: AccountKey) {
        while (true) {
            val remaining = sessions.remaining(key)
            if (remaining <= 0) return
            // Recheck the monotonic deadline even if Room has not emitted anything.
            withTimeoutOrNull(remaining) {
                sessions.active.first { it?.epoch != key.epoch || it.user.id != key.owner }
            }
        }
    }

    internal suspend fun <T> run(key: AccountKey, operation: suspend (UUID) -> AppResult<T>): AppResult<T> =
        observe(key) { owner -> flow { emit(operation(owner)) } }.first()

    internal fun <T> observe(key: AccountKey, source: (UUID) -> Flow<AppResult<T>>): Flow<AppResult<T>> =
        channelFlow<AppResult<T>> {
            if (sessions.remaining(key) <= 0) {
                send(denied)
                return@channelFlow
            }
            val invalid = async { awaitInvalidation(key) }
            val reader = async {
                source(key.owner).collect {
                    if (sessions.remaining(key) > 0) send(it)
                }
            }
            try {
                select<Unit> {
                    invalid.onAwait { reader.cancel() }
                    reader.onAwait { invalid.cancel() }
                }
            } finally {
                reader.cancel()
                invalid.cancel()
            }
        }.buffer(0).catch { error ->
            if (error !is Exception || error is CancellationException) throw error
            currentCoroutineContext().ensureActive()
            emit(AppResult.Failure(UnknownError))
        }.onCompletion { cause ->
            if (cause == null && sessions.remaining(key) <= 0) emit(denied)
        }.transformWhile {
            val valid = sessions.remaining(key) > 0
            emit(if (valid) it else denied)
            valid
        }

    internal suspend fun submit(
        request: ReviewSubmission,
        remote: kz.lexi.data.network.remote.ReviewRemoteSource,
    ) = run(request.account) { remote.commit(request.event, request.expectedProgress.value) }

    // Only short Room transactions here. Never run HTTP or re-enter SessionManager under this lock.
    internal suspend fun <T> write(key: AccountKey, transaction: suspend (UUID) -> AppResult<T>) =
        sessions.localWrite(key, transaction)

    internal suspend fun acknowledge(pending: PendingRecord, sync: LocalSync) =
        acknowledge(pending, sync::acknowledge)

    internal suspend fun acknowledge(
        pending: PendingRecord,
        apply: suspend (UUID, RecordKind, UUID, Instant, Boolean) -> AppResult<Unit>,
    ) =
        write(pending.account) { owner ->
            apply(owner, pending.kind, pending.id, pending.local.updatedAt, false)
        }
}
