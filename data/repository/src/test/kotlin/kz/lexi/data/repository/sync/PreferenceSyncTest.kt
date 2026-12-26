package kz.lexi.data.repository.sync

import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.network.auth.*
import kz.lexi.data.network.remote.*
import kz.lexi.data.repository.RepositoryScope
import kz.lexi.data.repository.auth.*
import org.junit.Assert.*
import org.junit.Test

class PreferenceSyncTest : AuthRemote, SessionVault, LocalAccounts {
    private val owner = UUID.randomUUID()
    private val time = Instant.parse("2026-12-21T10:00:00Z")
    private val meta = RecordMeta(time, time, null, SyncStatus.SYNCED)
    private val manager = SessionManager(this, this, this, { time }) { BootTime(1, 1) }
    private val initial = LearningProfile("Ocean", "System", Language.ENGLISH, "A1", setOf("Work"), emptySet(), 10)

    override suspend fun login(email: String, password: String) =
        AppResult.Success(Tokens("access", "refresh", time.epochSecond + 3600, owner))
    override suspend fun current(access: String): AppResult<UUID> = AppResult.Success(owner)
    override suspend fun logout(access: String) = AppResult.Success(Unit)
    override suspend fun refresh(token: String) = error("unexpected")
    override suspend fun signup(email: String, password: String) = error("unexpected")
    override suspend fun verify(email: String, code: String, recovery: Boolean) = error("unexpected")
    override suspend fun recover(email: String) = error("unexpected")
    override suspend fun resend(email: String) = error("unexpected")
    override suspend fun change(access: String, password: String) = error("unexpected")
    override suspend fun read(): SavedSession? = null
    override suspend fun write(value: SavedSession) = Unit
    override suspend fun clear() = Unit
    override suspend fun initialize(owner: UUID) = existing(owner)
    override suspend fun existing(owner: UUID): AppResult<User> = AppResult.Success(User(owner, meta))

    private var row: RemoteRow<LearningProfile>? = null
    private var writes = 0
    private var failure: AppError? = null
    private fun put(value: LearningProfile) = RemoteRow(value, (row?.revision ?: 0) + 1, meta).also {
        row = it
        writes++
    }

    private inner class Device(value: LearningProfile? = null) : PreferenceStore {
        val state = MutableStateFlow(LocalPreferences(value, null))
        var beforeCommit: () -> Unit = {}
        override fun observe(owner: UUID) = state
        override suspend fun load(owner: UUID) = state.value
        override suspend fun commit(owner: UUID, seen: LearningProfile?, next: PreferenceBase): Boolean {
            beforeCommit().also { beforeCommit = {} }
            if (state.value.value != seen) return false
            state.value = LocalPreferences(next.value, next)
            return true
        }
        fun edit(change: LearningProfile.() -> LearningProfile) {
            state.value = state.value.copy(value = state.value.value!!.change())
        }
        val sync = PreferenceSync(RepositoryScope(manager), this,
            own = { failure?.let { AppResult.Failure(it) } ?: AppResult.Success(row) },
            create = { _, v -> if (row != null) AppResult.Failure(SyncError.CONFLICT) else AppResult.Success(put(v)) },
            update = { _, v, expected ->
                if (row?.revision != expected) AppResult.Failure(SyncError.CONFLICT) else AppResult.Success(put(v))
            })
        suspend fun exchange() = assertEquals(AppResult.Success(Unit), sync.sync(owner))
        val value get() = state.value.value
    }

    private fun signed(test: suspend () -> Unit) = runBlocking {
        assertTrue(SupabaseAuthRepository(this@PreferenceSyncTest, manager).signIn("a@example.invalid", "test-only") is AppResult.Success)
        test()
    }

    @Test fun unfinishedOnboardingNeverPublishesDefaults() = signed {
        val device = Device()
        device.exchange()
        assertNull(row)
        put(initial.copy(mascot = "Luna"))
        device.exchange()
        assertEquals("Luna", device.value?.mascot)
        assertEquals(1, writes)
    }

    @Test fun completedPlanIsPublishedOnceAndRestored() = signed {
        val first = Device(initial)
        first.exchange()
        first.exchange()
        assertEquals(1, writes)
        val second = Device()
        second.exchange()
        assertEquals(initial, second.value)
        second.edit { copy(theme = "Dark") }
        second.exchange()
        first.exchange()
        assertEquals("Dark", first.value?.theme)
        assertEquals(2, writes)
    }

    @Test fun accountWinsWithoutCommonBase() = signed {
        put(initial.copy(minutes = 30))
        val device = Device(initial)
        device.exchange()
        assertEquals(30, device.value?.minutes)
        assertEquals(30, row?.value?.minutes)
    }

    @Test fun differentFieldsMergeAndLocalEditWinsSameField() = signed {
        val first = Device(initial)
        first.exchange()
        val second = Device()
        second.exchange()
        first.edit { copy(mascot = "Mint", minutes = 15) }
        second.edit { copy(goals = setOf("Travel", "Exam"), minutes = 20) }
        first.exchange()
        second.exchange()
        first.exchange()
        val expected = initial.copy(mascot = "Mint", minutes = 20, goals = setOf("Travel", "Exam"))
        assertEquals(expected, row?.value)
        assertEquals(expected, first.value)
        assertEquals(expected, second.value)
    }

    @Test fun offlineEditSurvivesOutage() = signed {
        val device = Device(initial)
        device.exchange()
        device.edit { copy(language = Language.KOREAN) }
        for (error in listOf(NetworkError.Offline, NetworkError.NotFound, AuthenticationError.UNAUTHORIZED)) {
            failure = error
            assertEquals(AppResult.Failure(error), device.sync.sync(owner))
            assertEquals(Language.KOREAN, device.value?.language)
        }
        failure = null
        device.exchange()
        assertEquals(Language.KOREAN, row?.value?.language)
    }

    @Test fun editDuringExchangeIsNotLost() = signed {
        val device = Device(initial)
        device.exchange()
        device.edit { copy(theme = "Dark") }
        device.beforeCommit = { device.edit { copy(mascot = "Sunny") } }
        device.exchange()
        assertEquals(initial.copy(theme = "Dark", mascot = "Sunny"), row?.value)
        assertEquals(row?.value, device.value)
    }

    @Test fun otherAccountIsRefused() = signed {
        val device = Device(initial)
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), device.sync.sync(UUID.randomUUID()))
        manager.signOut(owner)
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), device.sync.sync(owner))
        assertEquals(0, writes)
    }
}
