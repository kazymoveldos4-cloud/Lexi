package kz.lexi.data.repository

import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.network.auth.*
import kz.lexi.data.network.remote.RemoteRow
import kz.lexi.data.repository.auth.*
import org.junit.Assert.*
import org.junit.Test

abstract class RepositorySessionFixture {
    protected val at = Instant.ofEpochSecond(1000)
    protected val meta = RecordMeta(at, at)
    protected val id = UUID.randomUUID()
    protected val other = UUID.randomUUID()
    protected var current = id
    protected var elapsed = 0L
    protected var offline = false
    protected val fixture = SessionTest()
    protected val auth = object : AuthRemote by fixture {
        override suspend fun current(access: String) = AppResult.Success(current)
        override suspend fun refresh(token: String): AppResult<Tokens> = AppResult.Failure(NetworkError.Offline)
    }
    protected val manager = SessionManager(auth, fixture, fixture,
        ClockProvider { if (offline) at.plusSeconds(500) else at }, BootClock { BootTime(1, elapsed) })
    protected val scope = RepositoryScope(manager)

    protected suspend fun login(owner: UUID = id) {
        current = owner
        check(manager.accept(manager.begin(), Tokens("access", "refresh", 1300, owner)) is AppResult.Success)
    }
}

class AccountRepositoriesTest : RepositorySessionFixture() {
    private val profile = MutableStateFlow<UserProfile?>(UserProfile(id, "Асан", meta))
    private val prefs = MutableStateFlow(UserSettings(id, ZoneId.of("UTC"), 10, null, meta))
    private var fetchProfile: suspend (UUID) -> AppResult<RemoteRow<UserProfile>?> = { AppResult.Success(null) }
    private var fetchSettings: suspend (UUID) -> AppResult<RemoteRow<UserSettings>?> = { AppResult.Failure(NetworkError.Timeout) }
    private var writeError: AppError? = null
    private val users = OfflineUserRepository(scope, fixture::existing,
        { profile.value?.let { AppResult.Success(it) } ?: AppResult.Failure(NoResult) },
        { profile.map { AppResult.Success(it) } },
        { owner, name ->
            check(owner == id)
            writeError?.let { AppResult.Failure(it) } ?: run {
                profile.value = profile.value!!.copy(displayName = name, meta = next(profile.value!!.meta))
                AppResult.Success(Unit)
            }
        }, { fetchProfile(it) })

    private fun next(old: RecordMeta) = old.copy(updatedAt = old.updatedAt.plusNanos(1), syncStatus = SyncStatus.PENDING)
    private fun change(owner: UUID, update: UserSettings.() -> UserSettings): AppResult<Unit> {
        check(owner == id)
        prefs.value = prefs.value.update().copy(meta = next(prefs.value.meta))
        return AppResult.Success(Unit)
    }
    private val study = MutableStateFlow<Language?>(null)
    private val settings = OfflineSettingsRepository(scope, { AppResult.Success(prefs.value) },
        { prefs.map { AppResult.Success(it) } },
        { owner, n -> change(owner) { copy(dailyReviewGoal = n) } },
        { owner, time -> change(owner) { copy(reminderTime = time) } },
        { owner, lang -> change(owner) { copy(translationLanguage = lang) } },
        { owner, zone -> change(owner) { copy(zoneId = zone) } },
        { fetchSettings(it) }, { study }, { _, language -> study.value = language })

    @Test fun studyPreferenceIsOwnerScopedAndSeparateFromTranslation() = runBlocking {
        login()
        assertNull(settings.studyLanguage(id).first())
        assertTrue(settings.updateStudyLanguage(other, Language.SPANISH) is AppResult.Failure)
        assertTrue(settings.updateStudyLanguage(id, Language.KAZAKH) is AppResult.Failure)
        Language.studyLanguages.forEach {
            assertTrue(settings.updateStudyLanguage(id, it) is AppResult.Success)
            assertEquals(it, settings.studyLanguage(id).first())
        }
        assertEquals(Language.KAZAKH, prefs.value.translationLanguage)
    }

    @Test fun profileReadEditAndRepeatLogin() = runBlocking {
        login()
        assertEquals(AppResult.Success(User(id, meta)), users.activeUser())
        assertEquals(users.profile(id), users.observeProfile(id).first())
        val saved = users.updateProfile(id, "  Әлия  ")
        login()
        assertEquals("Әлия", profile.value!!.displayName)
        assertEquals(saved, users.profile(id))
        assertEquals(SyncStatus.PENDING, profile.value!!.meta.syncStatus)
    }

    @Test fun missingProfileAndWriteFailureAreExplicit() = runBlocking {
        login()
        writeError = StorageError.FULL
        assertEquals(AppResult.Failure(StorageError.FULL), users.updateProfile(id, "New"))
        assertEquals("Асан", profile.value!!.displayName)
        profile.value = null
        assertEquals(AppResult.Failure(NoResult), users.profile(id))
        assertEquals(AppResult.Failure(NoResult), users.observeProfile(id).first())
        assertEquals(AppResult.Failure(NoResult), users.fetchRemoteProfile(id))
    }

    @Test fun validationPreventsWrites() = runBlocking {
        login()
        assertTrue((users.updateProfile(id, "  ") as AppResult.Failure).error is ValidationError)
        assertTrue((settings.updateGoal(id, 0) as AppResult.Failure).error is ValidationError)
        assertEquals(meta, prefs.value.meta)
        assertEquals(meta, profile.value!!.meta)
    }

    @Test fun offlinePreferencesPreserveOtherFields() = runBlocking {
        login()
        offline = true
        manager.maintain()
        check(manager.active.value!!.offline)
        val zone = ZoneId.of("Asia/Almaty")
        settings.updateZone(id, zone)
        settings.updateGoal(id, 21)
        settings.updateReminder(id, LocalTime.NOON)
        settings.updateTranslationLanguage(id, Language.FRENCH)
        val row = settings.observe(id).first()
        assertEquals(UserSettings(id, zone, 21, LocalTime.NOON, meta.copy(updatedAt = at.plusNanos(4)), Language.FRENCH), row)
        settings.updateReminder(id, null)
        assertEquals(AppResult.Success(prefs.value), settings.settings(id))
        assertNull(prefs.value.reminderTime)
        assertEquals(users.updateProfile(id, "Offline"), users.profile(id))
        elapsed = 86_400_000
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), settings.updateGoal(id, 7))
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), users.profile(id))
    }

    @Test fun networkErrorAndRemoteSnapshotNeverReplacePending() = runBlocking {
        login()
        settings.updateGoal(id, 22)
        val saved = settings.settings(id)
        assertEquals(AppResult.Failure(NetworkError.Timeout), settings.fetchRemoteSettings(id))
        val synced = meta.copy(syncStatus = SyncStatus.SYNCED)
        val cloud = prefs.value.copy(dailyReviewGoal = 1, meta = synced)
        fetchSettings = { AppResult.Success(RemoteRow(cloud, 123, synced)) }
        assertEquals(AppResult.Success(cloud), settings.fetchRemoteSettings(id))
        assertEquals(saved, settings.settings(id))
        val old = profile.value!!.copy(meta = synced)
        fetchProfile = {
            users.updateProfile(id, "New")
            AppResult.Success(RemoteRow(old, 4, synced))
        }
        assertEquals(AppResult.Success(old), users.fetchRemoteProfile(id))
        assertEquals("New", profile.value!!.displayName)
    }

    @Test fun switchTerminatesOldSubscription() = runBlocking {
        login()
        val seen = withTimeout(3000) {
            settings.observeResult(id).onEach { if (it is AppResult.Success) login(other) }.toList()
        }
        assertEquals(listOf(AppResult.Success(prefs.value), AppResult.Failure(AuthenticationError.UNAUTHORIZED)), seen)
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), users.profile(id))
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), settings.updateGoal(id, 9))
    }

    @Test fun logoutCancelsRemoteRead() = runBlocking {
        login()
        val started = CompletableDeferred<Unit>()
        fetchProfile = { started.complete(Unit); awaitCancellation() }
        val job = async { users.fetchRemoteProfile(id) }
        withTimeout(3000) { started.await() }
        manager.signOut(id)
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), withTimeout(3000) { job.await() })
        assertNotNull(profile.value)
    }

    @Test fun cancellationEscapes() = runBlocking {
        login()
        fetchSettings = { throw CancellationException() }
        assertTrue(runCatching { settings.fetchRemoteSettings(id) }.exceptionOrNull() is CancellationException)
    }
}
