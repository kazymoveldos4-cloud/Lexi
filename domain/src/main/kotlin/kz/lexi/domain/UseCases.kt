package kz.lexi.domain

import java.time.*
import java.util.UUID
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.domain.repository.*
import kotlinx.coroutines.flow.map

internal fun invalid(field: String, reason: ValidationError.Reason = ValidationError.Reason.INVALID_FORMAT) =
    AppResult.Failure(ValidationError(field, reason))

private suspend fun <T> authenticate(email: String, password: String, call: suspend (String, String) -> AppResult<T>): AppResult<T> {
    val address = email.trim()
    if (!Regex("""[^@\s]+@[^@\s]+\.[^@\s]+""").matches(address)) return invalid("email")
    if (password.isBlank()) return invalid("password", ValidationError.Reason.REQUIRED)
    return call(address, password)
}

class SignInUseCase(private val auth: AuthRepository) {
    suspend operator fun invoke(email: String, password: String) = authenticate(email, password, auth::signIn)
}

class SignUpUseCase(private val auth: AuthRepository) {
    suspend operator fun invoke(email: String, password: String) = authenticate(email, password, auth::signUp)
}

class SignOutUseCase(private val auth: AuthRepository) {
    suspend operator fun invoke(userId: UUID) = auth.signOut(userId)
}

class ObserveCurrentUserUseCase(private val auth: AuthRepository) {
    operator fun invoke() = auth.observeCurrentUser()
}

class SearchDictionaryUseCase(private val dictionary: DictionaryRepository) {
    suspend operator fun invoke(query: String, language: Language, target: Language = Language.KAZAKH): AppResult<List<DictionaryEntry>> {
        if (query.isBlank()) return invalid("query", ValidationError.Reason.REQUIRED)
        if (language == target || language !in Language.studyLanguages) return invalid("language")
        return when (val result = dictionary.lookup(query.trim(), language, target)) {
            is AppResult.Failure -> result
            is AppResult.Success -> {
                val entries = result.value.filter {
                    it.language == language && it.target == target && it.text.isNotBlank() &&
                        (!it.translation.isNullOrBlank() || !it.definition.isNullOrBlank() ||
                            !it.transcription.isNullOrBlank() || it.audioUrl != null)
                }
                if (entries.isEmpty()) AppResult.Failure(NoResult) else AppResult.Success(entries)
            }
        }
    }
}

class SaveWordUseCase(private val words: WordRepository, private val clock: ClockProvider) {
    suspend operator fun invoke(userId: UUID, word: Word): AppResult<SaveOutcome> {
        if (word.userId != userId) return AppResult.Failure(AuthenticationError.FORBIDDEN)
        if (word.meta.deletedAt != null) return AppResult.Failure(NoResult)
        val now = clock.now()
        if (word.meta.syncStatus == SyncStatus.CONFLICT || now < word.meta.updatedAt) return AppResult.Failure(SyncError.CONFLICT)
        return words.save(userId, word.copy(
            text = word.text.trim(), translation = word.translation.trim(),
            // Keep the observed revision until Room compares it inside the transaction.
            meta = word.meta.copy(syncStatus = SyncStatus.PENDING),
        ))
    }
}

class ObserveWordsUseCase(private val words: WordRepository) {
    operator fun invoke(userId: UUID, language: Language? = null, query: String = "") =
        words.observeWords(userId, language, query.trim()).map { list ->
            list.filter { it.userId == userId && it.meta.deletedAt == null && (language == null || it.language == language) }
        }
}

class DeleteWordUseCase(private val words: WordRepository, private val clock: ClockProvider) {
    suspend operator fun invoke(userId: UUID, wordId: UUID) = words.softDelete(userId, wordId, clock.now())
}

class ObserveDailyStatsUseCase(private val stats: StatisticsRepository) {
    operator fun invoke(userId: UUID, day: LocalDate, zone: ZoneId) = stats.daily(userId, day, zone)
}

class ObserveTotalXpUseCase(private val stats: StatisticsRepository) {
    operator fun invoke(userId: UUID) = stats.totalXp(userId)
}

class ObserveStreakUseCase(private val stats: StatisticsRepository) {
    operator fun invoke(userId: UUID, day: LocalDate, zone: ZoneId) = stats.streak(userId, day, zone)
}

class ObserveSettingsUseCase(private val settings: SettingsRepository) {
    operator fun invoke(userId: UUID) = settings.observe(userId)
}

class UpdateDailyGoalUseCase(private val settings: SettingsRepository) {
    suspend operator fun invoke(userId: UUID, reviews: Int) =
        if (reviews > 0) settings.updateGoal(userId, reviews)
        else invalid("dailyReviewGoal", ValidationError.Reason.OUT_OF_RANGE)
}

class UpdateReminderUseCase(private val settings: SettingsRepository) {
    suspend operator fun invoke(userId: UUID, time: LocalTime?) = settings.updateReminder(userId, time)
}

class SyncDataUseCase(private val sync: SyncRepository) {
    suspend operator fun invoke(userId: UUID) = sync.sync(userId)
}
