package kz.lexi.data.repository.sync

import java.util.UUID
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import kz.lexi.core.common.*
import kz.lexi.data.repository.AccountKey
import kz.lexi.domain.repository.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SyncRunnerTest : SyncRepository {
    private val account = MutableStateFlow<AccountKey?>(null)
    private val settings = MutableStateFlow(0)
    private val runs = mutableListOf<UUID>()
    private val exchanges = mutableListOf<UUID>()
    private var outcome: AppResult<Unit> = AppResult.Success(Unit)
    private var pending = 0
    private var cancelled = 0
    private var hang = false

    override fun observe(userId: UUID) = flowOf(SyncState.IDLE)
    override suspend fun sync(userId: UUID): AppResult<Unit> {
        runs += userId
        if (hang) try { awaitCancellation() } finally { cancelled++ }
        return outcome
    }
    override suspend fun pendingCount(userId: UUID) = AppResult.Success(pending)
    override suspend fun conflicts(userId: UUID) = AppResult.Success(emptyList<UUID>())
    override suspend fun resolve(userId: UUID, conflictId: UUID, resolution: Resolution) = AppResult.Success(Unit)

    private fun key() = AccountKey(UUID.randomUUID(), UUID.randomUUID())
    private fun TestScope.start() = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
        SyncRunner(account, this@SyncRunnerTest, { settings }) {
            exchanges += it
            outcome
        }.run()
    }

    @Test fun startsOnlyForOnlineAccountAndStopsOnLogout() = runTest {
        start()
        advanceTimeBy(1.minutes)
        assertTrue(runs.isEmpty())
        hang = true
        val first = key()
        account.value = first
        assertEquals(listOf(first.owner), runs)
        account.value = null
        assertEquals(1, cancelled)
        hang = false
        val second = key()
        account.value = second
        assertEquals(second.owner, runs.last())
        assertEquals(second.owner, exchanges.last())
    }

    @Test fun newLocalChangesStartEarlyRun() = runTest {
        start()
        account.value = key()
        advanceTimeBy(5.minutes)
        assertEquals(1, runs.size)
        pending = 3
        advanceTimeBy(61.seconds)
        assertEquals(2, runs.size)
        advanceTimeBy(8.minutes)
        assertEquals(2, runs.size)
        advanceTimeBy(2.minutes)
        assertEquals(3, runs.size)
        val before = exchanges.size
        settings.value++
        assertEquals(before + 1, exchanges.size)
    }

    @Test fun failuresAreRetriedWithGrowingPause() = runTest {
        outcome = AppResult.Failure(NetworkError.Offline)
        start()
        account.value = key()
        advanceTimeBy(30.minutes)
        assertTrue("${runs.size}", runs.size in 6..8)
        assertEquals(runs.size, exchanges.size)
        outcome = AppResult.Success(Unit)
        val before = exchanges.size
        settings.value++
        assertEquals(before + 1, exchanges.size)
    }
}
