package kz.lexi.data.repository.sync

import android.database.SQLException
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kz.lexi.core.common.*
import kz.lexi.core.model.SyncStatus
import kz.lexi.data.database.local.LocalStorage
import kz.lexi.data.database.local.RecordKind
import kz.lexi.data.network.remote.RemoteCursor
import kz.lexi.data.repository.*
import kz.lexi.domain.repository.*

/** Runs the block as one Room transaction. An exception rolls back everything and is rethrown. */
fun interface LocalTransaction {
    suspend fun run(block: suspend () -> Unit)
}

internal class Stop(val error: AppError) : RuntimeException()

internal fun <T> AppResult<T>.orStop(): T = when (this) {
    is AppResult.Success -> value
    is AppResult.Failure -> throw Stop(error)
}

/** State of one sign-in. The cursor lives in memory because Room has no place for it yet. */
internal class SyncMemory(val account: AccountKey) {
    var cursor = RemoteCursor(account.owner)
    // Server revisions seen by this process. A match proves that no other device changed the word.
    val revisions = mutableMapOf<UUID, Long>()
    // Words whose local and cloud versions both remain and need a decision.
    val conflicts = linkedSetOf<UUID>()
    // Some cloud answers cannot be inserted into the local history.
    var incomplete = false
}

class OfflineSyncRepository(
    private val scope: RepositoryScope,
    private val local: LocalStorage,
    private val writes: LocalWrites,
    private val cloud: CloudRecords,
    private val transaction: LocalTransaction,
    private val clock: ClockProvider,
) : SyncRepository {
    private val denied = AppResult.Failure(AuthenticationError.UNAUTHORIZED)
    private val running = Mutex()
    private val states = MutableStateFlow<Map<UUID, SyncState>>(emptyMap())
    private var memory: SyncMemory? = null

    override fun observe(userId: UUID): Flow<SyncState> =
        states.map { it[userId] ?: SyncState.IDLE }.distinctUntilChanged()

    /** Runs never overlap. A second caller waits and then exchanges only what is still missing. */
    private suspend fun exclusive(owner: UUID, action: suspend (SyncExchange) -> Unit): AppResult<Unit> {
        val key = scope.capture(owner) ?: return denied
        return running.withLock {
            val current = memory?.takeIf { it.account == key } ?: SyncMemory(key).also { memory = it }
            states.update { it + (owner to SyncState.RUNNING) }
            var state = SyncState.IDLE
            try {
                val result = scope.run(key) {
                    try {
                        action(SyncExchange(local, writes, cloud, transaction, clock, current))
                        AppResult.Success(Unit)
                    } catch (e: Stop) {
                        AppResult.Failure(e.error)
                    } catch (_: SQLException) {
                        AppResult.Failure(StorageError.WRITE)
                    }
                }
                state = when {
                    result is AppResult.Failure -> SyncState.FAILED
                    current.conflicts.isNotEmpty() || current.incomplete -> SyncState.CONFLICT
                    else -> SyncState.IDLE
                }
                result
            } finally {
                states.update { it + (owner to state) }
            }
        }
    }

    override suspend fun sync(userId: UUID) = exclusive(userId) {
        it.pull()
        it.push()
    }

    /** At least this many local changes wait for the cloud. Each kind is counted up to 100. */
    override suspend fun pendingCount(userId: UUID): AppResult<Int> = scope.read(userId) { owner ->
        var count = 0
        for (kind in listOf(RecordKind.USER_PROFILE, RecordKind.USER_SETTINGS, RecordKind.WORD,
            RecordKind.LEARNING_SESSION, RecordKind.REVIEW_HISTORY)) {
            when (val rows = local.sync.batch(owner, kind, SyncStatus.PENDING, 100)) {
                is AppResult.Failure -> return@read rows
                is AppResult.Success -> count += rows.value.size
            }
        }
        AppResult.Success(count)
    }

    override suspend fun conflicts(userId: UUID): AppResult<List<UUID>> {
        val key = scope.capture(userId) ?: return denied
        return running.withLock {
            AppResult.Success(memory?.takeIf { it.account == key }?.conflicts?.toList().orEmpty())
        }
    }

    override suspend fun resolve(userId: UUID, conflictId: UUID, resolution: Resolution) =
        exclusive(userId) { it.resolve(conflictId, resolution) }
}
