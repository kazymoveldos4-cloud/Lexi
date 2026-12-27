package kz.lexi.app.di

import android.os.Bundle
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kz.lexi.app.BuildConfig
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.app.navigation.*
import kz.lexi.data.database.LexiDatabase
import kz.lexi.data.network.auth.Tokens
import kz.lexi.data.network.remote.*
import kz.lexi.data.repository.*
import kz.lexi.data.repository.auth.*
import kz.lexi.data.repository.sync.*
import kz.lexi.domain.*
import kz.lexi.domain.repository.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * Real Supabase project. Skipped unless the run is given liveCloud=true. Tests with accounts are started
 * by supabase/tests/run_live.ps1, which delivers the credentials without arguments, logs or tracked files.
 */
class LiveCloudTest {
    private val arguments: Bundle = InstrumentationRegistry.getArguments()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val graph by lazy { EntryPointAccessors.fromApplication(context.applicationContext, DebugGraph::class.java) }
    private val clock = ClockProvider.SYSTEM

    private class Account(val email: String, val password: String)

    private companion object {
        // Read once per process and removed at once. Four Base64 lines: e-mail and password of A, then of B.
        val accounts: List<Account> by lazy {
            val file = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "live_accounts")
            if (!file.exists()) return@lazy emptyList()
            val lines = try { file.readLines() } finally { check(file.delete()) }
            lines.filter { it.isNotBlank() }.map { String(Base64.getDecoder().decode(it.trim())) }
                .chunked(2) { Account(it[0], it[1]) }
        }
    }

    private fun account(index: Int): Account {
        assumeTrue("Test accounts are not provided", accounts.size == 2)
        return accounts[index]
    }

    @Before fun requested() = assumeTrue(arguments.getString("liveCloud") == "true" && BuildConfig.SUPABASE_URL.isNotEmpty())

    private inner class Device : SessionVault, AutoCloseable {
        val db = Room.inMemoryDatabaseBuilder(context, LexiDatabase::class.java).build()
        val tx = DatabaseModule.transactions(db)
        val local = DatabaseModule.storage(db, tx, clock)
        val writes = DatabaseModule.writes(tx)
        val remote = SessionModule.remote(graph.supabase(), graph.networkExecutor(), graph.json(), clock)
        val manager = SessionManager(remote, this, RoomAccounts(local, clock), clock) { BootTime(1, 1) }
        val auth = SupabaseAuthRepository(remote, manager)
        val scope = RepositoryScope(manager)
        val client = AccountRest.client(manager, graph.supabase(), graph.networkExecutor())
        val cloud = RestCloud(UserRemoteSource(client), SettingsRemoteSource(client), WordRemoteSource(client),
            SessionRemoteSource(client), ProgressRemoteSource(client), ReviewRemoteSource(client), RemoteChanges(client))
        val words = OfflineWordRepository(scope, local, writes, WordRemoteSource(client), clock)
        val learning = OfflineLearningRepository(scope, local, writes, ProgressRemoteSource(client),
            SessionRemoteSource(client), ReviewRemoteSource(client))
        val sync = OfflineSyncRepository(scope, local, writes, cloud, DatabaseModule.unit(db), clock)
        val statistics = OfflineStatisticsRepository(scope, local)
        val settings = DevicePreferences(context.cacheDir)
        val preferences = PreferenceSync(scope, settings.cloud, PreferenceRemoteSource(client))
        var saved: SavedSession? = null
            private set
        override suspend fun read() = saved
        override suspend fun write(value: SavedSession) { saved = value }
        override suspend fun clear() { saved = null }
        override fun close() {
            settings.close()
            db.close()
        }

        suspend fun signIn(account: Account): UUID = when (val result = auth.signIn(account.email, account.password)) {
            is AppResult.Success -> result.value.id
            is AppResult.Failure -> throw AssertionError(
                "Sign-in refused for account ${if (account === accounts[0]) "A" else "B"}: ${result.error}")
        }

        suspend fun add(owner: UUID, text: String): Word {
            val now = clock.now()
            return Word(UUID.randomUUID(), owner, Language.ENGLISH, text, "сынақ", RecordMeta(now, now))
                .also { SaveWordUseCase(words, clock)(owner, it).ok() }
        }

        suspend fun lesson(owner: UUID, word: UUID) {
            val lesson = StartLearningSessionUseCase(learning, clock, IdGenerator.RANDOM)(owner, Language.ENGLISH).ok()
            SubmitReviewUseCase(words, learning, clock, IdGenerator.RANDOM)(
                owner, lesson.id, word, ReviewRating.GOOD, UUID.randomUUID()).ok()
            FinishLearningSessionUseCase(learning, clock)(owner, lesson.id).ok()
        }

        suspend fun edit(owner: UUID, word: UUID, translation: String) {
            val current = words.word(owner, word).ok()
            SaveWordUseCase(words, clock)(owner, current.copy(translation = translation)).ok()
        }

        suspend fun xp(owner: UUID) = local.statistics.totalXp(owner).first().ok()

        suspend fun remove(owner: UUID, vararg ids: UUID) {
            for (id in ids) words.softDelete(owner, id, clock.now())
            sync.sync(owner)
        }
    }

    // The message contains only the type. It never repeats credentials.
    private fun <T> AppResult<T>.ok(): T = when (this) {
        is AppResult.Success -> value
        is AppResult.Failure -> throw AssertionError("Unexpected failure: $error")
    }

    @Test fun unknownAccountIsRefusedWithoutSession() = runBlocking {
        Device().use {
            assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED),
                it.auth.signIn("nobody@example.invalid", "not-a-real-account"))
            assertNull(it.read())
            assertNull(it.manager.active.value)
        }
    }

    @Test fun forgedTokenReadsNothing() = runBlocking {
        val owner = UUID.randomUUID()
        val client = RemoteClient(graph.supabase(), graph.networkExecutor(), forged)
        for (result in listOf(WordRemoteSource(client).changes(owner), UserRemoteSource(client).own(owner),
            ReviewRemoteSource(client).changes(owner)))
            assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), result)
    }

    private fun text() = "lexi test ${UUID.randomUUID()}"

    private fun live(test: suspend CoroutineScope.() -> Unit) = runBlocking(Dispatchers.IO) { withTimeout(180_000, test) }

    @Test fun progressAndAwardsReachSecondDeviceOnce() = live {
        val account = account(0)
        Device().use { a -> Device().use { b ->
            val owner = a.signIn(account)
            a.sync.sync(owner).ok()
            val before = a.xp(owner)
            val first = a.add(owner, text())
            a.lesson(owner, first.id)
            a.sync.sync(owner).ok()
            assertEquals(0, a.sync.pendingCount(owner).ok())
            var second: Word? = null
            try {
                b.signIn(account)
                b.sync.sync(owner).ok()
                assertEquals(first.text, b.words.word(owner, first.id).ok().text)
                assertEquals(before + 10, b.xp(owner))
                assertEquals(a.learning.progress(owner, first.id).ok()?.masteryPercent,
                    b.learning.progress(owner, first.id).ok()?.masteryPercent)
                // Both devices study different words, then exchange everything repeatedly.
                second = b.add(owner, text())
                b.lesson(owner, second.id)
                repeat(2) {
                    b.sync.sync(owner).ok()
                    a.sync.sync(owner).ok()
                }
                assertEquals(before + 20, a.xp(owner))
                assertEquals(before + 20, b.xp(owner))
                assertEquals(syncedAwards(a.db, owner), syncedAwards(b.db, owner))
            } finally {
                a.remove(owner, *listOfNotNull(first.id, second?.id).toTypedArray())
            }
        } }
    }

    @Test fun rlsSeparatesTwoAccounts() = live {
        val (one, two) = account(0) to account(1)
        Device().use { a -> Device().use { b ->
            val alice = a.signIn(one)
            val bob = b.signIn(two)
            assertNotEquals(alice, bob)
            a.sync.sync(alice).ok()
            val word = b.add(bob, text())
            try {
                b.lesson(bob, word.id)
                b.sync.sync(bob).ok()
                a.sync.sync(alice).ok()
                assertTrue(a.words.word(alice, word.id) is AppResult.Failure)

                // The client checks are bypassed on purpose: the token of A asks for the rows of B.
                val token = checkNotNull(a.saved).tokens.access
                val foreign = RemoteClient(graph.supabase(), graph.networkExecutor(), object : OwnerAccess {
                    override suspend fun <T> authorized(owner: UUID,
                        block: suspend (String, () -> Boolean) -> AppResult<T>) = block(token) { true }
                })
                assertTrue(UserRemoteSource(foreign).own(alice).ok() != null)
                assertNull(UserRemoteSource(foreign).own(bob).ok())
                assertNull(SettingsRemoteSource(foreign).own(bob).ok())
                assertTrue(WordRemoteSource(foreign).changes(bob).ok().isEmpty())
                assertTrue(SessionRemoteSource(foreign).changes(bob).ok().isEmpty())
                assertTrue(ProgressRemoteSource(foreign).changes(bob).ok().isEmpty())
                assertTrue(ReviewRemoteSource(foreign).changes(bob).ok().isEmpty())
                assertTrue(ReviewRemoteSource(b.client).changes(bob).ok().isNotEmpty())
                assertEquals(AppResult.Failure(AuthenticationError.FORBIDDEN),
                    WordRemoteSource(foreign).create(word.copy(id = UUID.randomUUID(), text = text())))
                val row = checkNotNull(b.cloud.word(bob, word.id).ok())
                assertTrue(WordRemoteSource(foreign).update(row.value.copy(translation = "бөтен"), row.revision)
                    is AppResult.Failure)
                assertTrue(WordRemoteSource(foreign).softDelete(bob, word.id, row.revision, clock.now())
                    is AppResult.Failure)
                assertEquals(row, b.cloud.word(bob, word.id).ok())
            } finally {
                b.remove(bob, word.id)
            }
        } }
    }

    @Test fun accountSwitchOnOneDeviceKeepsDataSeparate() = live {
        val (one, two) = account(0) to account(1)
        Device().use { device ->
            val alice = device.signIn(one)
            val word = device.add(alice, text())
            try {
                device.sync.sync(alice).ok()
                device.auth.signOut(alice).ok()
                val bob = device.signIn(two)
                device.sync.sync(bob).ok()
                assertTrue(device.words.word(bob, word.id) is AppResult.Failure)
                assertTrue(device.words.word(alice, word.id) is AppResult.Failure)
                assertTrue(device.sync.sync(alice) is AppResult.Failure)
                assertNull(device.cloud.word(bob, word.id).ok())
                device.auth.signOut(bob).ok()
            } finally {
                device.signIn(one)
                device.remove(alice, word.id)
            }
        }
    }

    @Test fun expiredTokenIsReplacedOnce() = live {
        val account = account(0)
        Device().use { a -> Device().use { b ->
            val owner = a.signIn(account)
            val old = checkNotNull(a.saved)
            b.write(SavedSession(Tokens(old.tokens.access, old.tokens.refresh, 0, owner), old.verifiedAt))
            assertEquals(owner, b.manager.restore().ok()?.id)
            val renewed = checkNotNull(b.saved).tokens
            assertNotEquals(old.tokens.refresh, renewed.refresh)
            b.sync.sync(owner).ok()
            assertEquals(renewed.refresh, checkNotNull(b.saved).tokens.refresh)
            b.auth.signOut(owner)
        } }
    }

    @Test fun simultaneousEditsAreKeptAsConflict() = live {
        val account = account(0)
        Device().use { a -> Device().use { b ->
            val owner = a.signIn(account)
            b.signIn(account)
            val word = a.add(owner, text())
            try {
                a.sync.sync(owner).ok()
                b.sync.sync(owner).ok()
                b.edit(owner, word.id, "баспана")
                a.edit(owner, word.id, "үйлер")
                delay(1_000)
                a.sync.sync(owner).ok()
                b.sync.sync(owner).ok()
                assertEquals(listOf(word.id), b.sync.conflicts(owner).ok())
                assertEquals("баспана", b.words.word(owner, word.id).ok().translation)
                b.sync.resolve(owner, word.id, Resolution.KEEP_LOCAL).ok()
                a.sync.sync(owner).ok()
                assertEquals("баспана", a.words.word(owner, word.id).ok().translation)
                assertTrue(b.sync.conflicts(owner).ok().isEmpty())
            } finally {
                a.remove(owner, word.id)
            }
        } }
    }

    private val forged = object : OwnerAccess {
        override suspend fun <T> authorized(owner: UUID, block: suspend (String, () -> Boolean) -> AppResult<T>) =
            block("eyJhbGciOiJub25lIn0.e30.") { true }
    }

    /** Switches the network of the emulator and waits until the application notices it. */
    private suspend fun network(connected: Boolean) = withContext(NonCancellable) {
        // Airplane mode may keep Wi-Fi connected, so both transports are switched directly.
        for (transport in listOf("wifi", "data")) {
            val output = InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand("svc $transport " + if (connected) "enable" else "disable")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
        }
        val probe = WordRemoteSource(RemoteClient(graph.supabase(), graph.networkExecutor(), forged))
        val expected = AppResult.Failure(if (connected) AuthenticationError.UNAUTHORIZED else NetworkError.Offline)
        withTimeout(60_000) { while (probe.changes(UUID.randomUUID()) != expected) delay(1_000) }
    }

    /** Needs no account. Proves that the offline test really switches the network off. */
    @Test fun lostNetworkIsReportedAsOffline() = live {
        try {
            network(false)
            Device().use {
                assertEquals(AppResult.Failure(NetworkError.Offline), it.auth.signIn("nobody@example.invalid", "none"))
            }
        } finally {
            network(true)
        }
    }

    @Test fun offlineLessonIsSentAfterReconnect() = live {
        val account = account(0)
        Device().use { a -> Device().use { b ->
            val owner = a.signIn(account)
            a.sync.sync(owner).ok()
            val before = a.xp(owner)
            var word: Word? = null
            try {
                try {
                    network(false)
                    word = a.add(owner, text())
                    a.lesson(owner, word.id)
                    assertEquals(before + 10, a.xp(owner))
                    assertTrue(a.sync.sync(owner) is AppResult.Failure)
                    assertTrue(a.sync.pendingCount(owner).ok() > 0)
                } finally {
                    network(true)
                }
                withTimeout(60_000) { while (a.sync.sync(owner) is AppResult.Failure) delay(2_000) }
                assertEquals(0, a.sync.pendingCount(owner).ok())
                b.signIn(account)
                b.sync.sync(owner).ok()
                assertEquals(before + 10, b.xp(owner))
            } finally {
                word?.let { a.remove(owner, it.id) }
            }
        } }
    }

    @Test fun preferencesReachSecondDevice() = live {
        val account = account(0)
        Device().use { a -> Device().use { b ->
            val owner = a.signIn(account)
            val first = a.preferences.sync(owner)
            assumeTrue("learning_preferences is not deployed", first != AppResult.Failure(NetworkError.NotFound))
            first.ok()
            val previous = a.settings.cloud.load(owner).value
            val value = LearningProfile(if (previous?.mascot == "Luna") "Mint" else "Luna", "Dark", Language.KOREAN,
                "B1", setOf("Work", "Travel"), setOf("Music"), 20)
            a.settings.choose(owner, value)
            a.preferences.sync(owner).ok()
            b.signIn(account)
            b.preferences.sync(owner).ok()
            assertEquals(value, b.settings.cloud.load(owner).value)
        } }
    }

    // The two methods below run in separate installations or on separate emulators.

    private val phase get() = arguments.getString("livePhase")
    private val run get() = checkNotNull(arguments.getString("liveRun"))

    @Test fun firstEmulatorSaves() = live {
        assumeTrue(phase == "save")
        val account = account(0)
        Device().use { a ->
            val owner = a.signIn(account)
            a.sync.sync(owner).ok()
            val word = a.add(owner, "lexi emulator $run")
            a.lesson(owner, word.id)
            a.sync.sync(owner).ok()
            assertEquals(0, a.sync.pendingCount(owner).ok())
            File(context.filesDir, "live_result").writeText("${word.id}/${a.xp(owner)}")
        }
    }

    @Test fun secondEmulatorRestores() = live {
        assumeTrue(phase == "restore")
        val account = account(0)
        val (id, xp) = checkNotNull(arguments.getString("liveExpected")).split('/')
        Device().use { b ->
            val owner = b.signIn(account)
            val word = UUID.fromString(id)
            try {
                repeat(2) { b.sync.sync(owner).ok() }
                assertEquals("lexi emulator $run", b.words.word(owner, word).ok().text)
                assertEquals(xp.toLong(), b.xp(owner))
                assertEquals(1, b.learning.progress(owner, word).ok()?.correctCount)
            } finally {
                b.remove(owner, word)
            }
        }
    }
}
