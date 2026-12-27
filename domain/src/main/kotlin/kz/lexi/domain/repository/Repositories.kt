package kz.lexi.domain.repository

import java.time.*
import java.util.UUID
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kotlinx.coroutines.flow.Flow
import java.net.URI

interface AuthRepository {
    fun observeCurrentUser(): Flow<User?>
    suspend fun signUp(email: String, password: String): AppResult<Unit>
    suspend fun signIn(email: String, password: String): AppResult<User>
    suspend fun signOut(userId: UUID): AppResult<Unit>
    suspend fun resetPassword(email: String): AppResult<Unit>
    suspend fun restoreSession(): AppResult<User?>
    suspend fun confirmEmail(email: String, code: String): AppResult<User>
    suspend fun resendCode(email: String): AppResult<Unit>
    suspend fun finishRecovery(email: String, code: String, password: String): AppResult<Unit>
}

interface UserRepository {
    suspend fun activeUser(): AppResult<User>
    fun observeProfile(userId: UUID): Flow<AppResult<UserProfile>>
    suspend fun fetchRemoteProfile(userId: UUID): AppResult<UserProfile>
    suspend fun profile(userId: UUID): AppResult<UserProfile>
    suspend fun updateProfile(userId: UUID, displayName: String): AppResult<UserProfile>
}

enum class SaveOutcome { INSERTED, UPDATED, DUPLICATE }

class WordObservationException(val error: AppError) : RuntimeException()

interface WordRepository {
    suspend fun fetchRemoteWord(userId: UUID, wordId: UUID): AppResult<Word>
    fun observeWords(userId: UUID, language: Language?, query: String): Flow<List<Word>>
    suspend fun word(userId: UUID, wordId: UUID): AppResult<Word>
    suspend fun save(userId: UUID, word: Word): AppResult<SaveOutcome>
    suspend fun softDelete(userId: UUID, wordId: UUID, at: Instant): AppResult<Unit>
}

data class DictionaryEntry(
    val text: String,
    val language: Language,
    val target: Language,
    val translation: String?,
    val definition: String?,
    val transcription: String?,
    val audioUrl: URI?,
    val partOfSpeech: String? = null,
    val example: String? = null,
)

interface DictionaryRepository {
    suspend fun lookup(query: String, language: Language, target: Language): AppResult<List<DictionaryEntry>>
}

data class ReviewWrite(
    val history: ReviewHistory,
    val expected: WordProgress?,
    val updated: WordProgress,
)

interface LearningRepository {
    suspend fun newWords(userId: UUID, language: Language): AppResult<List<Word>>
    suspend fun active(userId: UUID): AppResult<LearningSession?>
    suspend fun completed(userId: UUID, language: Language? = null): AppResult<List<LearningSession>>
    suspend fun fetchRemoteProgress(userId: UUID, wordId: UUID): AppResult<WordProgress>
    suspend fun fetchRemoteSession(userId: UUID, sessionId: UUID): AppResult<LearningSession>
    suspend fun fetchRemoteEvent(userId: UUID, eventId: UUID): AppResult<ReviewHistory>
    suspend fun due(userId: UUID, language: Language, at: Instant): AppResult<List<Word>>
    suspend fun progress(userId: UUID, wordId: UUID): AppResult<WordProgress?>
    suspend fun start(session: LearningSession): AppResult<LearningSession>
    suspend fun session(userId: UUID, sessionId: UUID): AppResult<LearningSession>
    suspend fun finish(userId: UUID, sessionId: UUID, at: Instant): AppResult<LearningSession>
    suspend fun history(userId: UUID, sessionId: UUID): AppResult<List<ReviewHistory>>
    suspend fun event(userId: UUID, eventId: UUID): AppResult<ReviewHistory?>

    /** Deduplicate first, recheck ownership and active session, then compare expected
     * and insert history + replace progress in one transaction. Return persisted event. */
    suspend fun commitReview(write: ReviewWrite): AppResult<ReviewHistory>
}

class StatisticsObservationException(val error: AppError) : RuntimeException()

interface StatisticsRepository {
    fun vocabulary(userId: UUID, at: Instant, language: Language? = null): Flow<VocabularyStats>
    fun sessionXp(userId: UUID, sessionId: UUID): Flow<Long>
    fun goal(userId: UUID, day: LocalDate, zone: ZoneId): Flow<GoalProgress>

    /** Seven calendar days ending on through (inclusive). */
    suspend fun week(userId: UUID, through: LocalDate, zone: ZoneId): AppResult<List<DailyStats>> =
        if (through < LocalDate.MIN.plusDays(6)) AppResult.Failure(ValidationError("day", ValidationError.Reason.OUT_OF_RANGE))
        else period(userId, through.minusDays(6), through, zone)

    fun daily(userId: UUID, day: LocalDate, zone: ZoneId): Flow<DailyStats>
    fun totalXp(userId: UUID): Flow<Long>
    fun streak(userId: UUID, day: LocalDate, zone: ZoneId): Flow<Int>
    suspend fun period(userId: UUID, from: LocalDate, through: LocalDate, zone: ZoneId): AppResult<List<DailyStats>>
}

class SettingsObservationException(val error: AppError) : RuntimeException()

interface SettingsRepository {
    /** Local owner preference, independent from the translation target. */
    fun studyLanguage(userId: UUID): Flow<Language?>
    suspend fun updateStudyLanguage(userId: UUID, language: Language): AppResult<Unit>
    suspend fun settings(userId: UUID): AppResult<UserSettings>
    suspend fun fetchRemoteSettings(userId: UUID): AppResult<UserSettings>
    fun observeResult(userId: UUID): Flow<AppResult<UserSettings>>
    suspend fun updateZone(userId: UUID, zoneId: ZoneId): AppResult<Unit>
    fun observe(userId: UUID): Flow<UserSettings>
    suspend fun updateGoal(userId: UUID, reviews: Int): AppResult<Unit>
    suspend fun updateReminder(userId: UUID, time: LocalTime?): AppResult<Unit>
    suspend fun updateTranslationLanguage(userId: UUID, language: Language): AppResult<Unit>
}

enum class SyncState { IDLE, RUNNING, CONFLICT, FAILED }
enum class Resolution { KEEP_LOCAL, ACCEPT_REMOTE }

interface SyncRepository {
    fun observe(userId: UUID): Flow<SyncState>
    suspend fun sync(userId: UUID): AppResult<Unit>
    suspend fun pendingCount(userId: UUID): AppResult<Int>
    suspend fun conflicts(userId: UUID): AppResult<List<UUID>>
    suspend fun resolve(userId: UUID, conflictId: UUID, resolution: Resolution): AppResult<Unit>
}
