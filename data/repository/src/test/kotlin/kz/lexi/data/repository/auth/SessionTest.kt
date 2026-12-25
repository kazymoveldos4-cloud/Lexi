package kz.lexi.data.repository.auth

import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kz.lexi.data.repository.*
import kz.lexi.data.database.local.RecordKind
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.network.auth.*
import org.junit.Assert.*
import org.junit.Test

class SessionTest : AuthRemote, SessionVault, LocalAccounts {
    private var time = 1000L
    private val clock = ClockProvider { Instant.ofEpochSecond(time) }
    private var owner = UUID.randomUUID()
    private var saved: SavedSession? = null
    private val known = mutableSetOf<UUID>()
    private var corrupt = false
    private var rotations = 0
    private var blocked = CompletableDeferred<Unit>().apply { complete(Unit) }
    private var failure: AppResult.Failure? = null
    private var pending = false
    private var changed = false
    private val email = "local@example.invalid"
    private val password = "test-only-password"
    private var boot = 1
    private var elapsed = 100L
    private val uptime = BootClock { if (boot >= 0) BootTime(boot, elapsed) else null }
    private fun restart() = SessionManager(this, this, this, clock, uptime)
    private val manager = restart()
    private val auth = SupabaseAuthRepository(this, manager)
    private fun grant() = Tokens("a$rotations", "r$rotations", time + 300, owner)
    override suspend fun read(): SavedSession? {
        check(!corrupt)
        return saved
    }
    override suspend fun write(value: SavedSession) { saved = value }
    override suspend fun clear() { saved = null }
    override suspend fun initialize(owner: UUID): AppResult<User> {
        known.add(owner)
        return existing(owner)
    }
    override suspend fun existing(owner: UUID): AppResult<User> {
        check(owner in known)
        return AppResult.Success(User(owner, RecordMeta(clock.now(), clock.now())))
    }
    override suspend fun signup(email: String, password: String) = AppResult.Success(if (pending) null else grant())
    override suspend fun login(email: String, password: String) = failure ?: AppResult.Success(grant())
    override suspend fun verify(email: String, code: String, recovery: Boolean) =
        if (code in listOf("123456", "01234567", "0123456789")) AppResult.Success(grant()) else AppResult.Failure(AuthenticationError.UNAUTHORIZED)
    override suspend fun refresh(token: String): AppResult<Tokens> {
        rotations++
        blocked.await()
        return failure ?: AppResult.Success(grant())
    }
    private var cancelIdentity = false
    override suspend fun current(access: String): AppResult<UUID> {
        if (cancelIdentity) throw CancellationException()
        return failure ?: AppResult.Success(owner)
    }

    @Test fun cancellationAfterRotationKeepsNewPair() = runBlocking {
        auth.signIn(email, password)
        time += 300
        cancelIdentity = true
        assertTrue(runCatching { manager.maintain() }.exceptionOrNull() is CancellationException)
        assertEquals("r1", saved?.tokens?.refresh)
        cancelIdentity = false
        manager.maintain()
        assertEquals(1, rotations)
    }
    override suspend fun logout(access: String) = AppResult.Success(Unit)
    override suspend fun recover(email: String) = AppResult.Success(Unit)
    override suspend fun resend(email: String) = AppResult.Success(Unit)
    override suspend fun change(access: String, password: String): AppResult<Unit> {
        changed = true
        return AppResult.Success(Unit)
    }

    @Test fun timeoutCannotCreateAnAccount() = runBlocking {
        failure = AppResult.Failure(NetworkError.Timeout)
        assertTrue(auth.signIn(email, password) is AppResult.Failure)
        assertNull(saved)
        assertTrue(known.isEmpty())
    }

    @Test fun confirmationRequired() = runBlocking {
        pending = true
        assertTrue(auth.signUp(email, password) is AppResult.Success)
        assertTrue(auth.confirmEmail(email, "654321") is AppResult.Failure)
        assertNull(saved)
        assertTrue(known.isEmpty())
        auth.confirmEmail(email, "123456")
        assertEquals(owner, manager.active.value?.user?.id)
    }

    @Test fun immediateSignupCannotBypassOtp() = runBlocking {
        assertTrue(auth.signUp(email, password) is AppResult.Failure)
        assertNull(manager.active.value)
        assertNull(saved)
        assertTrue(known.isEmpty())
        assertTrue(auth.confirmEmail(email, "123456") is AppResult.Success)
        val restart = restart()
        restart.restore()
        assertEquals(owner, restart.active.value?.user?.id)
        assertEquals(1, known.size)
    }

    @Test fun emailCodesKeepLeadingZerosAndRejectInvalidLengths() = runBlocking {
        for (invalid in listOf("12345", "12345678901", "12345x")) {
            val result = auth.confirmEmail(email, invalid)
            assertTrue(result is AppResult.Failure && result.error is ValidationError)
        }
        assertTrue(auth.confirmEmail(email, "01234567") is AppResult.Success)
        assertTrue(auth.finishRecovery(email, "0123456789", password) is AppResult.Success)
    }

    @Test fun recoveryDoesNotSignIn() = runBlocking {
        auth.resetPassword(email)
        auth.finishRecovery(email, "123456", password)
        assertTrue(changed)
        assertNull(saved)
        assertNull(manager.active.value)
    }

    @Test fun singleFlight() = runBlocking {
        auth.signIn(email, password)
        time += 290
        blocked = CompletableDeferred()
        val jobs = List(8) { async(start = CoroutineStart.UNDISPATCHED) { manager.maintain() } }
        blocked.complete(Unit)
        jobs.awaitAll()
        assertEquals(1, rotations)
        assertEquals("r1", saved?.tokens?.refresh)
    }

    @Test fun logoutWins() = runBlocking {
        auth.signIn(email, password)
        time += 300
        blocked = CompletableDeferred()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { manager.maintain() }
        auth.signOut(owner)
        blocked.complete(Unit)
        job.join()
        assertNull(saved)
        assertNull(manager.active.value)
    }

    @Test fun logoutAndSameOwnerReloginDiscardLateResults() = runBlocking {
        auth.signIn(email, password)
        repeat(2) { attempt ->
            val resume = CompletableDeferred<Unit>()
            val late = async(start = CoroutineStart.UNDISPATCHED) {
                manager.authorized(owner) {
                    resume.await()
                    AppResult.Success(Unit)
                }
            }
            auth.signOut(owner)
            if (attempt == 1) auth.signIn(email, password)
            resume.complete(Unit)
            assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), late.await())
            if (attempt == 0) auth.signIn(email, password)
        }
    }

    @Test fun switchInvalidatesRequests() = runBlocking {
        auth.signIn(email, password)
        val old = owner
        val result = manager.authorized(old) {
            owner = UUID.randomUUID()
            auth.signIn(email, password)
        }
        assertTrue(result is AppResult.Failure)
        assertTrue(auth.signOut(old) is AppResult.Failure)
        assertEquals(owner, saved?.tokens?.owner)
    }

    @Test fun rollbackCannotReopenExpiredGraceAcrossProcesses() = runBlocking {
        auth.signIn(email, password)
        failure = AppResult.Failure(NetworkError.Offline)
        val anchor = saved?.anchor
        elapsed += 86_399_999
        time += 172800
        val before = restart()
        before.restore()
        assertEquals(true, before.active.value?.offline)
        assertEquals(anchor, saved?.anchor)
        elapsed++
        time = 1001
        before.maintain()
        assertNull(before.active.value)
        val again = restart()
        again.restore()
        assertNull(again.active.value)
        assertTrue(known.contains(owner))
    }

    @Test fun rebootMissingCounterAndLegacyVaultRequireOnlineCheck() = runBlocking {
        auth.signIn(email, password)
        failure = AppResult.Failure(NetworkError.Offline)
        for ((count, ticks) in listOf(1 to 99L, 2 to 999L, -1 to 100L)) {
            boot = count
            elapsed = ticks
            val next = restart()
            next.restore()
            assertNull(next.active.value)
        }
        boot = 2
        saved = SavedSession(checkNotNull(saved).tokens, time)
        val legacy = restart()
        legacy.restore()
        assertNull(legacy.active.value)
        failure = null
        legacy.restore()
        assertEquals(2, saved?.anchor?.boot)
        assertEquals(owner, legacy.active.value?.user?.id)
    }

    @Test fun offlineGraceIsBounded() = runBlocking {
        auth.signIn(email, password)
        failure = AppResult.Failure(NetworkError.Offline)
        manager.restore()
        assertEquals(true, manager.active.value?.offline)
        elapsed += 86_400_000
        time += 86400
        manager.maintain()
        assertNull(manager.active.value)
    }

    @Test fun rejectedRefreshClearsSession() = runBlocking {
        auth.signIn(email, password)
        failure = AppResult.Failure(AuthenticationError.UNAUTHORIZED)
        time += 300
        manager.restore()
        assertNull(saved)
        assertNull(manager.active.value)
    }

    @Test fun corruptStorageFailsClosed() = runBlocking {
        corrupt = true
        assertTrue(manager.restore() is AppResult.Failure)
        assertNull(manager.active.value)
    }

    @Test fun cancellationReleasesRefreshLock() = runBlocking {
        auth.signIn(email, password)
        time += 300
        blocked = CompletableDeferred()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { manager.maintain() }
        job.cancelAndJoin()
        blocked.complete(Unit)
        assertTrue(manager.maintain() is AppResult.Success)
    }

    private val scope = RepositoryScope(manager)
    private suspend fun loginKey(): AccountKey {
        assertTrue(manager.accept(manager.begin(), grant()) is AppResult.Success)
        return checkNotNull(scope.capture(owner))
    }

    @Test fun repositoryChecksOwnerAndNewLoginEpoch() = runBlocking {
        val old = loginKey()
        assertNull(scope.capture(UUID.randomUUID()))
        assertEquals(AppResult.Success(owner), scope.run(old) { AppResult.Success(it) })
        val fresh = loginKey()
        assertNotEquals(old, fresh)
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), scope.write<Unit>(old) { error("stale") })
    }

    @Test fun switchClearsRoomFlowEvenWithoutAnotherRow() = runBlocking {
        val key = loginKey()
        val started = CompletableDeferred<Unit>()
        val rows = async {
            scope.observe(key) { id -> flow {
                emit(AppResult.Success(id))
                started.complete(Unit)
                awaitCancellation()
            } }.toList()
        }
        withTimeout(3000) { started.await() }
        owner = UUID.randomUUID()
        loginKey()
        assertEquals(listOf(AppResult.Success(key.owner), AppResult.Failure(AuthenticationError.UNAUTHORIZED)),
            withTimeout(3000) { rows.await() })
    }

    @Test fun logoutCancelsInFlightReadAndKeepsLocalAccount() = runBlocking {
        val key = loginKey()
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val request = async { scope.run<Unit>(key) {
            started.complete(Unit)
            try { awaitCancellation() } finally { stopped.complete(Unit) }
        } }
        withTimeout(3000) { started.await() }
        manager.signOut(owner)
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), withTimeout(3000) { request.await() })
        assertTrue(stopped.isCompleted && owner in known)
    }

    @Test fun lateResponseCannotFollowOwnerSwitch() = runBlocking {
        val key = loginKey()
        val response = scope.run(key) {
            owner = UUID.randomUUID()
            loginKey()
            AppResult.Success(it)
        }
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), response)
    }

    @Test fun offlineReadsExpireByElapsedTimeAndIgnoreWallClock() = runBlocking {
        val key = loginKey()
        time += 400
        failure = AppResult.Failure(NetworkError.Offline)
        manager.maintain()
        assertTrue(manager.active.value!!.offline)
        time = 0
        elapsed += 86_399_999
        assertTrue(scope.capture(owner) == key)
        elapsed++
        assertNull(scope.capture(owner))
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), scope.run<Unit>(key) { error("expired") })
    }

    @Test fun networkFailurePreservesLocalReadAndTypedFailures() = runBlocking {
        val key = loginKey()
        for (error in listOf(NetworkError.Offline, NetworkError.Timeout, NetworkError.RateLimited,
            NetworkError.NotFound, AuthenticationError.FORBIDDEN, StorageError.WRITE,
            ValidationError("word", ValidationError.Reason.REQUIRED), SyncError.CONFLICT)) {
            assertEquals(AppResult.Failure(error), scope.run<Unit>(key) { AppResult.Failure(error) })
        }
        assertEquals(AppResult.Failure(UnknownError), scope.run<Unit>(key) { error("unexpected") })
        assertEquals(existing(owner), scope.run(key) { existing(it) })
    }

    @Test fun repositoryPropagatesCancellation() = runBlocking {
        val key = loginKey()
        try {
            scope.run<Unit>(key) { throw CancellationException() }
            fail("cancellation swallowed")
        } catch (_: CancellationException) { }
    }

    @Test fun reviewRetryKeepsEventAndDistinctRevisions() = runBlocking {
        val key = loginKey()
        val at = clock.now()
        val event = ReviewHistory(UUID.randomUUID(), owner, UUID.randomUUID(), UUID.randomUUID(),
            ReviewRating.HARD, 5, at, RecordMeta(at, at))
        val request = ReviewSubmission(key, event, ServerRevision(42))
        val retry = request.copy()
        assertEquals(event.id, retry.pending.id)
        assertEquals(LocalRevision(at), retry.pending.local)
        assertEquals(ServerRevision(42), retry.expectedProgress)
        assertThrows(IllegalArgumentException::class.java) {
            request.copy(event = event.copy(userId = UUID.randomUUID()))
        }
        Unit
    }

    @Test fun ackUsesCapturedLocalTimestampAndRejectsSupersededWrite() = runBlocking {
        val key = loginKey()
        val stamp = clock.now()
        val pending = PendingRecord(key, RecordKind.WORD, UUID.randomUUID(), LocalRevision(stamp))
        val current = stamp.plusMillis(1)
        val result = scope.acknowledge(pending) { id, kind, row, expected, conflict ->
            assertEquals(owner, id)
            assertEquals(RecordKind.WORD, kind)
            assertEquals(pending.id, row)
            assertEquals(stamp, expected)
            assertFalse(conflict)
            if (expected == current) AppResult.Success(Unit) else AppResult.Failure(SyncError.CONFLICT)
        }
        assertEquals(AppResult.Failure(SyncError.CONFLICT), result)
        loginKey()
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED),
            scope.acknowledge(pending) { _, _, _, _, _ -> error("old ACK") })
    }
}
