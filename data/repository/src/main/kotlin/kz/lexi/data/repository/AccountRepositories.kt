package kz.lexi.data.repository

import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.*
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.database.local.LocalStorage
import kz.lexi.data.network.remote.*
import kz.lexi.domain.repository.*

private val denied = AppResult.Failure(AuthenticationError.UNAUTHORIZED)

internal suspend fun <T> RepositoryScope.read(owner: UUID, block: suspend (UUID) -> AppResult<T>): AppResult<T> {
    val key = capture(owner) ?: return denied
    return run(key, block)
}

internal suspend fun <T> RepositoryScope.edit(owner: UUID, block: suspend (UUID) -> AppResult<T>): AppResult<T> {
    val key = capture(owner) ?: return denied
    return write(key, block)
}

private fun <T : Any> RepositoryScope.rows(
    owner: UUID,
    source: (UUID) -> Flow<AppResult<T?>>,
): Flow<AppResult<T>> = flow {
    val key = capture(owner)
    if (key == null) {
        emit(denied)
        return@flow
    }
    observe(key, source).collect { row ->
        emit(when (row) {
            is AppResult.Failure -> row
            is AppResult.Success -> row.value?.let { AppResult.Success(it) } ?: AppResult.Failure(NoResult)
        })
    }
}

// A snapshot is not an ACK. Room v1 has no durable server revision for safe replacement.
internal suspend fun <T> RepositoryScope.snapshot(
    owner: UUID,
    fetch: suspend (UUID) -> AppResult<RemoteRow<T>?>,
): AppResult<T> = read(owner) { id ->
    when (val result = fetch(id)) {
        is AppResult.Failure -> result
        is AppResult.Success -> {
            val row = result.value
            if (row == null || row.serverMeta.deletedAt != null) AppResult.Failure(NoResult)
            else AppResult.Success(row.value)
        }
    }
}

class OfflineUserRepository internal constructor(
    private val scope: RepositoryScope,
    private val account: suspend (UUID) -> AppResult<User>,
    private val load: suspend (UUID) -> AppResult<UserProfile>,
    private val changes: (UUID) -> Flow<AppResult<UserProfile?>>,
    private val rename: suspend (UUID, String) -> AppResult<Unit>,
    private val fetch: suspend (UUID) -> AppResult<RemoteRow<UserProfile>?>,
) : UserRepository {
    constructor(scope: RepositoryScope, local: LocalStorage, remote: UserRemoteSource) :
        this(scope, local::account, local::profile, local::observeProfile, local::rename, remote::own)

    override suspend fun activeUser(): AppResult<User> {
        val key = scope.activeKey() ?: return denied
        return scope.run(key, account)
    }

    override suspend fun profile(userId: UUID) = scope.read(userId, load)
    override fun observeProfile(userId: UUID) = scope.rows(userId, changes)
    override suspend fun fetchRemoteProfile(userId: UUID) = scope.snapshot(userId, fetch)

    override suspend fun updateProfile(userId: UUID, displayName: String) = scope.edit(userId) { id ->
        val name = displayName.trim()
        if (name.isEmpty()) return@edit AppResult.Failure(ValidationError("displayName", ValidationError.Reason.REQUIRED))
        when (val result = rename(id, name)) {
            is AppResult.Failure -> result
            is AppResult.Success -> load(id)
        }
    }
}

class OfflineSettingsRepository internal constructor(
    private val scope: RepositoryScope,
    private val load: suspend (UUID) -> AppResult<UserSettings>,
    private val changes: (UUID) -> Flow<AppResult<UserSettings?>>,
    private val goal: suspend (UUID, Int) -> AppResult<Unit>,
    private val reminder: suspend (UUID, LocalTime?) -> AppResult<Unit>,
    private val language: suspend (UUID, Language) -> AppResult<Unit>,
    private val zone: suspend (UUID, ZoneId) -> AppResult<Unit>,
    private val fetch: suspend (UUID) -> AppResult<RemoteRow<UserSettings>?>,
    private val study: (UUID) -> Flow<Language?>,
    private val select: suspend (UUID, Language) -> Unit,
) : SettingsRepository {
    constructor(scope: RepositoryScope, local: LocalStorage, remote: SettingsRemoteSource,
                study: (UUID) -> Flow<Language?>, select: suspend (UUID, Language) -> Unit) :
        this(scope, local::settings, local::observeSettings, local::updateGoal, local::updateReminder,
            local::updateTranslationLanguage, local::updateZone, remote::own, study, select)

    override fun studyLanguage(userId: UUID): Flow<Language?> = flow {
        val key = scope.capture(userId) ?: throw SettingsObservationException(AuthenticationError.UNAUTHORIZED)
        scope.observe(key) { id -> study(id).map { AppResult.Success(it) } }.collect {
            when (it) {
                is AppResult.Success -> emit(it.value)
                is AppResult.Failure -> throw SettingsObservationException(it.error)
            }
        }
    }

    override suspend fun updateStudyLanguage(userId: UUID, language: Language) = scope.edit(userId) { id ->
        if (language !in Language.studyLanguages)
            AppResult.Failure(ValidationError("studyLanguage", ValidationError.Reason.INVALID_FORMAT))
        else try {
            select(id, language)
            AppResult.Success(Unit)
        } catch (_: java.io.IOException) {
            AppResult.Failure(StorageError.WRITE)
        }
    }

    override suspend fun settings(userId: UUID) = scope.read(userId, load)
    override suspend fun fetchRemoteSettings(userId: UUID) = scope.snapshot(userId, fetch)
    override fun observeResult(userId: UUID) = scope.rows(userId, changes)

    override fun observe(userId: UUID) = observeResult(userId).map { result ->
        when (result) {
            is AppResult.Success -> result.value
            is AppResult.Failure -> throw SettingsObservationException(result.error)
        }
    }

    override suspend fun updateGoal(userId: UUID, reviews: Int) = scope.edit(userId) {
        if (reviews <= 0) AppResult.Failure(ValidationError("dailyReviewGoal", ValidationError.Reason.OUT_OF_RANGE))
        else goal(it, reviews)
    }

    override suspend fun updateReminder(userId: UUID, time: LocalTime?) =
        scope.edit(userId) { reminder(it, time) }

    override suspend fun updateTranslationLanguage(userId: UUID, language: Language) =
        scope.edit(userId) { this.language(it, language) }

    override suspend fun updateZone(userId: UUID, zoneId: ZoneId) =
        scope.edit(userId) { zone(it, zoneId) }
}
