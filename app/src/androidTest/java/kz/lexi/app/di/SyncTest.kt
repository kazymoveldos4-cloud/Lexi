package kz.lexi.app.di

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.database.LexiDatabase
import kz.lexi.data.database.local.RecordKind
import kz.lexi.data.network.auth.*
import kz.lexi.data.repository.*
import kz.lexi.data.repository.auth.*
import kz.lexi.data.repository.sync.OfflineSyncRepository
import kz.lexi.domain.*
import kz.lexi.domain.repository.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

/** Each device is a real Room database with the production repositories. Only the cloud is in memory. */
class SyncTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val en = Language.ENGLISH
    private val alice = UUID.randomUUID()
    private var now = Instant.parse("2026-12-21T10:00:00Z")
    private val clock = ClockProvider { now }
    private val cloud = FakeCloud(alice, clock)
    private val devices = mutableListOf<Device>()

    private inner class Device(var owner: UUID = alice) : AuthRemote, SessionVault {
        val db = Room.inMemoryDatabaseBuilder(context, LexiDatabase::class.java).build().also { devices += this }
        val tx = DatabaseModule.transactions(db)
        val local = DatabaseModule.storage(db, tx, clock)
        val writes = DatabaseModule.writes(tx)
        val manager = SessionManager(this, this, RoomAccounts(local, clock), clock) { BootTime(1, 1) }
        val scope = RepositoryScope(manager)
        val auth = SupabaseAuthRepository(this, manager)
        val words = OfflineWordRepository(scope, local, writes, remoteWords, clock)
        var sync = newSync()
        fun newSync() = OfflineSyncRepository(scope, local, writes, cloud, DatabaseModule.unit(db), clock)
        private var saved: SavedSession? = null

        override suspend fun login(email: String, password: String) =
            AppResult.Success(Tokens("access-$owner", "refresh", now.epochSecond + 100_000_000, owner))
        override suspend fun current(access: String): AppResult<UUID> = AppResult.Success(owner)
        override suspend fun logout(access: String) = AppResult.Success(Unit)
        override suspend fun refresh(token: String) = error("unexpected")
        override suspend fun signup(email: String, password: String) = error("unexpected")
        override suspend fun verify(email: String, code: String, recovery: Boolean) = error("unexpected")
        override suspend fun recover(email: String) = error("unexpected")
        override suspend fun resend(email: String) = error("unexpected")
        override suspend fun change(access: String, password: String) = error("unexpected")
        override suspend fun read() = saved
        override suspend fun write(value: SavedSession) { saved = value }
        override suspend fun clear() { saved = null }

        suspend fun login(): Device = apply { auth.signIn("test@example.invalid", "test-only-value").ok() }

        suspend fun add(text: String, translation: String = "$text-kk", id: UUID = UUID.randomUUID()): Word {
            val word = Word(id, owner, en, text, translation, RecordMeta(now, now))
            SaveWordUseCase(words, clock)(owner, word).ok()
            return word
        }

        suspend fun open() = LearningSession(UUID.randomUUID(), owner, en, now, null, RecordMeta(now, now))
            .also { local.start(owner, it).ok() }.id

        suspend fun answer(session: UUID, word: UUID, rating: ReviewRating = ReviewRating.GOOD): UUID {
            now = now.plusSeconds(5)
            val event = UUID.randomUUID()
            val previous = local.progress(owner, word).ok()
            val decision = SpacedRepetition.calculate(checkNotNull(previous), rating, now)
            writes.commitReview(owner, ReviewWrite(ReviewHistory(event, owner, session, word, rating, decision.xp, now,
                RecordMeta(now, now)), previous, decision.progress)).ok()
            return event
        }

        suspend fun finish(session: UUID) {
            now = now.plusSeconds(5)
            local.finish(owner, session, now).ok()
        }

        suspend fun lesson(vararg ids: UUID) {
            val session = open()
            for (id in ids) answer(session, id)
            finish(session)
        }

        suspend fun xp() = local.statistics.totalXp(owner).first().ok()
        suspend fun waiting() = sync.pendingCount(owner).ok()
        suspend fun state() = sync.observe(owner).first()
    }

    private val remoteWords = DatabaseModule.let {
        dagger.hilt.android.EntryPointAccessors.fromApplication(context.applicationContext, DebugGraph::class.java).wordRemoteSource()
    }

    private fun <T> AppResult<T>.ok(): T = when (this) {
        is AppResult.Success -> value
        is AppResult.Failure -> throw AssertionError("Unexpected failure: $error")
    }

    private fun later(days: Long = 1) { now = now.plusSeconds(TimeUnit.DAYS.toSeconds(days)) }
    private fun check(test: suspend CoroutineScope.() -> Unit) = runBlocking(Dispatchers.IO) { withTimeout(30_000, test) }

    @After fun close() = devices.forEach { it.db.close() }

    @Test fun offlineLessonReachesCloudInRequiredOrder() = check {
        val a = Device().login()
        val word = a.add("house")
        a.lesson(word.id, word.id)
        a.sync.sync(alice).ok()
        val writes = cloud.calls.filter { it in setOf("createWord", "createSession", "commit", "finish") }
        assertEquals(listOf("createWord", "createSession", "commit", "commit", "finish"), writes)
        assertEquals(20, cloud.xp)
        assertEquals(0, a.waiting())
        assertEquals(SyncState.IDLE, a.state())
        val local = a.local.progress(alice, word.id).ok()!!
        val remote = cloud.progress.getValue(word.id).value
        assertEquals(local.nextReviewAt, remote.nextReviewAt)
        assertEquals(local.masteryPercent, remote.masteryPercent)
        cloud.calls.clear()
        a.sync.sync(alice).ok()
        assertTrue(cloud.calls.none { it.startsWith("create") || it == "commit" || it == "finish" })
        assertEquals(20L, a.xp())
    }

    @Test fun newDeviceRestoresWordsHistoryAndSettings() = check {
        val a = Device().login()
        now = now.plusSeconds(1)
        a.local.rename(alice, "Әлия").ok()
        a.local.updateGoal(alice, 25).ok()
        a.local.updateZone(alice, ZoneId.of("Asia/Almaty")).ok()
        val kept = a.add("house")
        val removed = a.add("river")
        a.lesson(kept.id, removed.id, kept.id)
        later()
        a.lesson(kept.id)
        a.local.softDelete(alice, removed.id, now).ok()
        a.sync.sync(alice).ok()
        assertEquals(40, cloud.xp)
        assertNotNull(cloud.words.getValue(removed.id).serverMeta.deletedAt)

        later()
        val b = Device().login()
        b.sync.sync(alice).ok()
        assertEquals("Әлия", b.local.profile(alice).ok().displayName)
        assertEquals(25, b.local.settings(alice).ok().dailyReviewGoal)
        assertEquals(ZoneId.of("Asia/Almaty"), b.local.settings(alice).ok().zoneId)
        assertEquals(40L, b.xp())
        assertEquals(listOf(kept.id), b.words.observeWords(alice, null, "").first().map { it.id })
        assertEquals(2, b.local.completed(alice, en).ok().size)
        val expected = a.local.progress(alice, kept.id).ok()!!
        val restored = b.local.progress(alice, kept.id).ok()!!
        assertEquals(expected.nextReviewAt, restored.nextReviewAt)
        assertEquals(expected.correctCount, restored.correctCount)
        assertEquals(expected.interval, restored.interval)
        assertEquals(0, b.waiting())
        assertEquals(SyncState.IDLE, b.state())
        assertEquals("Әлия", cloud.profile!!.value.displayName)
        assertEquals(25, cloud.settings!!.value.dailyReviewGoal)

        b.sync.sync(alice).ok()
        assertEquals(40L, b.xp())
        assertEquals(40, cloud.xp)
    }

    @Test fun lostRepliesNeverDuplicateAnswers() = check {
        val a = Device().login()
        val word = a.add("house")
        a.lesson(word.id, word.id)
        for (step in listOf("createWord", "createSession", "commit", "finish")) {
            cloud.after = { if (it == step) NetworkError.Timeout else null }
            assertEquals(step, AppResult.Failure(NetworkError.Timeout), a.sync.sync(alice))
            assertEquals(SyncState.FAILED, a.state())
            cloud.after = { null }
        }
        a.sync.sync(alice).ok()
        assertEquals(2, cloud.events.size)
        assertEquals(20, cloud.xp)
        assertEquals(20L, a.xp())
        assertEquals(0, a.waiting())
    }

    @Test fun outageKeepsLocalChangesAndContinuesFromSamePlace() = check {
        val a = Device().login()
        val word = a.add("house")
        a.lesson(word.id, word.id, word.id)
        for (error in listOf(NetworkError.Offline, NetworkError.Timeout, AuthenticationError.UNAUTHORIZED)) {
            cloud.before = { if (it == "commit" && cloud.events.size == 1) error else null }
            assertEquals(AppResult.Failure(error), a.sync.sync(alice))
            assertEquals(1, cloud.events.size)
            assertEquals(30L, a.xp())
        }
        cloud.before = { null }
        a.sync.sync(alice).ok()
        assertEquals(30, cloud.xp)
        assertEquals(0, a.waiting())
    }

    @Test fun cancellationAndParallelCallsAreSafe() = check {
        val a = Device().login()
        val words = List(12) { a.add("word$it") }
        a.lesson(*words.map { it.id }.toTypedArray())
        repeat(6) {
            val job = launch { a.sync.sync(alice) }
            delay(3L * it)
            job.cancelAndJoin()
        }
        List(4) { async { a.sync.sync(alice).ok() } }.awaitAll()
        assertEquals(12, cloud.events.size)
        assertEquals(120, cloud.xp)
        assertEquals(12, cloud.calls.count { it == "commit" } - (cloud.calls.count { it == "event" }))
        assertEquals(0, a.waiting())
        assertEquals(SyncState.IDLE, a.state())
    }

    @Test fun twoDevicesExchangeNewLessons() = check {
        val a = Device().login()
        val word = a.add("house")
        a.lesson(word.id)
        a.sync.sync(alice).ok()
        val b = Device().login()
        b.sync.sync(alice).ok()
        later()
        b.lesson(word.id)
        val fresh = b.add("lake")
        b.sync.sync(alice).ok()
        a.sync.sync(alice).ok()
        assertEquals(20L, a.xp())
        assertEquals(20L, b.xp())
        assertEquals(20, cloud.xp)
        assertEquals(2, a.words.observeWords(alice, null, "").first().size)
        assertEquals(cloud.progress.getValue(word.id).value.nextReviewAt, a.local.progress(alice, word.id).ok()!!.nextReviewAt)
        a.local.softDelete(alice, fresh.id, now.plusSeconds(1)).ok()
        a.sync.sync(alice).ok()
        b.sync.sync(alice).ok()
        assertEquals(listOf(word.id), b.words.observeWords(alice, null, "").first().map { it.id })
        assertEquals(0, a.waiting() + b.waiting())
    }

    @Test fun answersOfflineOnBothDevicesKeepServerTruth() = check {
        val a = Device().login()
        val word = a.add("house")
        a.sync.sync(alice).ok()
        val b = Device().login()
        b.sync.sync(alice).ok()
        later()
        a.lesson(word.id)
        later(4)
        b.lesson(word.id)
        b.sync.sync(alice).ok()
        // The answer of device A is older than the one already accepted by the server.
        a.sync.sync(alice).ok()
        assertEquals(1, cloud.events.size)
        assertEquals(10, cloud.xp)
        assertEquals(SyncState.CONFLICT, a.state())
        assertEquals(20L, a.xp())
        assertEquals(1, a.waiting())
        assertEquals(SyncState.IDLE, b.state())
    }

    @Test fun openLessonIsNotDisturbed() = check {
        val a = Device().login()
        val word = a.add("house")
        a.sync.sync(alice).ok()
        val b = Device().login()
        b.sync.sync(alice).ok()
        later()
        a.lesson(word.id)
        a.sync.sync(alice).ok()
        val lesson = b.open()
        val before = b.local.progress(alice, word.id).ok()
        b.sync.sync(alice).ok()
        assertEquals(before, b.local.progress(alice, word.id).ok())
        assertEquals(lesson, b.local.active(alice).ok()!!.id)
        b.finish(lesson)
        b.sync.sync(alice).ok()
        assertEquals(10L, b.xp())
        assertEquals(1, b.local.progress(alice, word.id).ok()!!.correctCount)
    }

    @Test fun samePairFromTwoDevicesBecomesOneWord() = check {
        val a = Device().login()
        val b = Device().login()
        val first = a.add("house", "үй")
        b.add(" House ", "Үй")
        a.sync.sync(alice).ok()
        b.sync.sync(alice).ok()
        assertEquals(listOf(first.id), b.words.observeWords(alice, null, "").first().map { it.id })
        assertEquals(1, cloud.words.size)
        assertEquals(SyncState.IDLE, b.state())
        assertEquals(0, b.waiting())
    }

    @Test fun concurrentEditsAreReportedAndResolved() = check {
        val a = Device().login()
        val word = a.add("house", "үй")
        a.sync.sync(alice).ok()
        val b = Device().login()
        b.sync.sync(alice).ok()
        suspend fun Device.edit(translation: String) {
            now = now.plusSeconds(10)
            val current = words.word(alice, word.id).ok()
            SaveWordUseCase(words, clock)(alice, current.copy(translation = translation)).ok()
        }
        b.edit("баспана")
        a.edit("үйлер")
        now = now.plusSeconds(10)
        a.sync.sync(alice).ok()
        b.sync.sync(alice).ok()
        assertEquals(SyncState.CONFLICT, b.state())
        assertEquals(listOf(word.id), b.sync.conflicts(alice).ok())
        assertEquals("баспана", b.words.word(alice, word.id).ok().translation)
        assertEquals("үйлер", cloud.words.getValue(word.id).value.translation)
        b.sync.resolve(alice, word.id, Resolution.KEEP_LOCAL).ok()
        assertEquals("баспана", cloud.words.getValue(word.id).value.translation)
        assertEquals(SyncState.IDLE, b.state())
        a.sync.sync(alice).ok()
        assertEquals("баспана", a.words.word(alice, word.id).ok().translation)

        b.edit("екі")
        a.edit("үш")
        now = now.plusSeconds(10)
        a.sync.sync(alice).ok()
        b.sync.sync(alice).ok()
        b.sync.resolve(alice, word.id, Resolution.ACCEPT_REMOTE).ok()
        assertEquals("үш", b.words.word(alice, word.id).ok().translation)
        assertTrue(b.sync.conflicts(alice).ok().isEmpty())
        assertEquals(0, b.waiting())
    }

    @Test fun defaultsNeverReplaceCloudSettings() = check {
        cloud.ensure(UserProfile(alice, "Бұлт", RecordMeta(now, now))).ok()
        cloud.ensure(UserSettings(alice, ZoneId.of("Asia/Almaty"), 40, null, RecordMeta(now, now))).ok()
        later()
        val a = Device().login()
        a.sync.sync(alice).ok()
        assertEquals(40, a.local.settings(alice).ok().dailyReviewGoal)
        assertEquals("Бұлт", a.local.profile(alice).ok().displayName)
        assertTrue(cloud.calls.none { it.startsWith("update") })
        now = now.plusSeconds(60)
        a.local.updateGoal(alice, 5).ok()
        a.sync.sync(alice).ok()
        assertEquals(5, cloud.settings!!.value.dailyReviewGoal)
        assertEquals(0, a.waiting())
    }

    @Test fun refusedSettingsDoNotBlockLearningData() = check {
        val a = Device().login()
        val word = a.add("house")
        a.lesson(word.id)
        cloud.before = { if (it == "ensureSettings") SyncError.REJECTED else null }
        a.sync.sync(alice).ok()
        assertEquals(10, cloud.xp)
        assertNull(cloud.settings)
        assertEquals(SyncState.CONFLICT, a.state())
    }

    @Test fun accountsStaySeparateOnOneDevice() = check {
        val a = Device().login()
        a.add("house")
        val bob = UUID.randomUUID()
        assertTrue(a.sync.sync(bob) is AppResult.Failure)
        a.auth.signOut(alice).ok()
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), a.sync.sync(alice))
        assertTrue(cloud.words.isEmpty())
        a.owner = bob
        a.login()
        assertTrue(a.sync.sync(alice) is AppResult.Failure)
        assertTrue(a.sync.sync(bob) is AppResult.Failure)
        assertTrue(cloud.words.isEmpty())
        assertTrue(a.words.observeWords(bob, null, "").first().isEmpty())
        assertEquals(1, a.local.sync.batch(alice, RecordKind.WORD, SyncStatus.PENDING, 10).ok().size)
    }

    @Test fun restartedProcessContinuesInterruptedExchange() = check {
        val a = Device().login()
        val word = a.add("house")
        a.lesson(word.id, word.id)
        cloud.after = { if (it == "commit" && cloud.events.size == 2) NetworkError.Offline else null }
        assertTrue(a.sync.sync(alice) is AppResult.Failure)
        cloud.after = { null }
        // Everything kept in memory is lost, only Room remains.
        a.sync = a.newSync()
        a.sync.sync(alice).ok()
        assertEquals(20, cloud.xp)
        assertEquals(20L, a.xp())
        assertEquals(0, a.waiting())
        assertNotNull(cloud.sessions.values.single().value.endedAt)
    }

    @Test fun signingOutStopsExchange() = check {
        val a = Device().login()
        repeat(5) { a.add("word$it") }
        cloud.before = {
            if (it == "createWord" && cloud.words.size == 2) runBlocking { a.auth.signOut(alice) }
            null
        }
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), a.sync.sync(alice))
        assertTrue("${cloud.words.size}", cloud.words.size <= 3)
        cloud.before = { null }
        a.login()
        a.sync.sync(alice).ok()
        assertEquals(5, cloud.words.size)
        assertEquals(0, a.waiting())
    }

    @Test fun largeHistoryIsReadInPages() = check {
        val a = Device().login()
        val words = List(130) { a.add("word$it") }
        a.lesson(*words.map { it.id }.toTypedArray())
        a.sync.sync(alice).ok()
        assertEquals(1300, cloud.xp)
        val b = Device().login()
        b.sync.sync(alice).ok()
        assertEquals(1300L, b.xp())
        assertEquals(130, b.words.observeWords(alice, null, "").first().size)
        assertEquals(0, a.waiting() + b.waiting())
    }
}
