package kz.lexi.data.database.local

import androidx.room.withTransaction
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.map
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.database.LexiDatabase
import kz.lexi.data.database.dao.ReviewWindow
import kz.lexi.data.database.mapper.*
import kz.lexi.data.database.transaction.DatabaseTransactions

/** Stateless owner-scoped access. Repository writes of words and reviews go through LocalWrites. */
class LocalStorage(
    private val db: LexiDatabase,
    private val transactions: DatabaseTransactions,
    private val clock: ClockProvider,
) {
    init {
        require(transactions.db === db)
    }

    val sync = LocalSync(db)
    val statistics = LocalStatistics(db)
    private val profiles get() = db.userProfileDao()
    private val preferences get() = db.userSettingsDao()
    private val sessions get() = db.learningSessionDao()

    suspend fun initialize(owner: UUID, user: User, profile: UserProfile, settings: UserSettings) =
        transactions.initializeAccount(owner, user.entity(), profile.entity(), settings.entity())

    suspend fun account(owner: UUID) = guarded { db.userDao().getUser(owner)?.model().required() }

    suspend fun profile(owner: UUID) = guarded { profiles.getProfile(owner)?.model().required() }
    fun observeProfile(owner: UUID) = profiles.observeProfile(owner).map { it?.model() }.results()
    suspend fun settings(owner: UUID) = guarded { preferences.getSettings(owner)?.model().required() }
    fun observeSettings(owner: UUID) = preferences.observeSettings(owner).map { it?.model() }.results()

    private suspend fun mutate(
        previous: suspend () -> Instant?,
        requested: Instant? = null,
        write: suspend (Instant) -> Int,
    ): AppResult<Unit> = guarded(reading = false) {
        db.withTransaction {
            val old = previous() ?: return@withTransaction AppResult.Failure(NoResult)
            val stamp = revision(old, requested ?: clock.now()) ?: return@withTransaction AppResult.Failure(SyncError.CONFLICT)
            affected(write(stamp))
        }
    }

    suspend fun rename(owner: UUID, name: String): AppResult<Unit> {
        if (name.isBlank()) return AppResult.Failure(ValidationError("displayName", ValidationError.Reason.REQUIRED))
        return mutate({ profiles.getProfile(owner)?.meta?.updatedAt }) { profiles.updateProfile(owner, name, it) }
    }

    private suspend fun setting(owner: UUID, write: suspend (Instant) -> Int) =
        mutate({ preferences.getSettings(owner)?.meta?.updatedAt }, write = write)

    suspend fun updateGoal(owner: UUID, goal: Int): AppResult<Unit> {
        if (goal <= 0) return AppResult.Failure(ValidationError("dailyReviewGoal", ValidationError.Reason.OUT_OF_RANGE))
        return setting(owner) { preferences.updateGoal(owner, goal, it) }
    }

    suspend fun updateZone(owner: UUID, zone: ZoneId) =
        setting(owner) { preferences.updateZone(owner, zone, it) }

    suspend fun updateReminder(owner: UUID, time: LocalTime?) =
        setting(owner) { preferences.updateReminder(owner, time, it) }

    suspend fun updateTranslationLanguage(owner: UUID, language: Language) =
        setting(owner) { preferences.updateTranslationLanguage(owner, language, it) }

    fun catalog(owner: UUID) = db.wordDao().catalog(owner, Language.KAZAKH).results()
    suspend fun importCatalog(owner: UUID, words: List<Word>) =
        transactions.importCatalog(owner, words.map { it.entity() })

    fun observeWords(owner: UUID, language: Language? = null, query: String = "") =
        db.wordDao().observeWords(owner, language, query).map { rows -> rows.map { it.model() } }.results()

    suspend fun word(owner: UUID, id: UUID) = guarded { db.wordDao().getWord(owner, id)?.model().required() }

    suspend fun softDelete(owner: UUID, id: UUID, at: Instant = clock.now()) =
        mutate({ db.wordDao().getWord(owner, id)?.meta?.updatedAt }, at) { db.wordDao().softDelete(owner, id, it) }

    suspend fun due(owner: UUID, language: Language, at: Instant) = guarded {
        AppResult.Success(db.wordProgressDao().due(owner, language, at).map { it.model() })
    }

    fun observeDueCount(owner: UUID, language: Language, at: Instant) =
        db.wordProgressDao().observeDueCount(owner, language, at).results()

    suspend fun progress(owner: UUID, id: UUID) = guarded {
        AppResult.Success(db.wordProgressDao().getProgress(owner, id)?.model())
    }

    fun observeProgress(owner: UUID, id: UUID) =
        db.wordProgressDao().observeProgress(owner, id).map { it?.model() }.results()

    suspend fun newWords(owner: UUID, language: Language) = guarded {
        AppResult.Success(db.wordProgressDao().newWords(owner, language).map { it.model() })
    }

    suspend fun active(owner: UUID) = guarded {
        AppResult.Success(sessions.activeSessions(owner, null).firstOrNull()?.model())
    }

    suspend fun completed(owner: UUID, language: Language?) = guarded {
        AppResult.Success(sessions.history(owner, language).map { it.model() })
    }

    suspend fun start(owner: UUID, session: LearningSession): AppResult<LearningSession> = guarded(false) {
        when {
            owner != session.userId -> AppResult.Failure(AuthenticationError.FORBIDDEN)
            session.endedAt != null || session.meta.deletedAt != null ||
                session.meta.syncStatus != SyncStatus.PENDING -> AppResult.Failure(SyncError.REJECTED)
            else -> db.withTransaction {
                val open = sessions.activeSessions(owner, null).firstOrNull()
                when {
                    open == null -> {
                        sessions.insert(owner, session.entity())
                        AppResult.Success(session)
                    }
                    open.language != session.language || open.meta.syncStatus == SyncStatus.CONFLICT ->
                        AppResult.Failure(SyncError.CONFLICT)
                    else -> AppResult.Success(open.model())
                }
            }
        }
    }

    suspend fun session(owner: UUID, id: UUID) = guarded { sessions.getSession(owner, id)?.model().required() }

    suspend fun finish(owner: UUID, id: UUID, at: Instant) = guarded(false) {
        val closed = sessions.finish(owner, id, at)
        when {
            closed != null -> AppResult.Success(closed.model())
            sessions.getSession(owner, id) == null -> AppResult.Failure(NoResult)
            else -> AppResult.Failure(SyncError.CONFLICT)
        }
    }

    suspend fun history(owner: UUID, sessionId: UUID) = guarded {
        AppResult.Success(db.reviewHistoryDao().forSession(owner, sessionId).map { it.model() })
    }

    suspend fun event(owner: UUID, eventId: UUID) = guarded {
        AppResult.Success(db.reviewHistoryDao().event(owner, eventId)?.model())
    }
}

class LocalStatistics internal constructor(db: LexiDatabase) {
    private val dao = db.statisticsDao()

    fun vocabulary(owner: UUID, language: Language?, at: Instant) =
        dao.vocabulary(owner, language, at).results()

    fun totalXp(owner: UUID) = dao.totalXp(owner).results()
    fun sessionXp(owner: UUID, id: UUID) = dao.observeSessionXp(owner, id).results()

    fun daily(owner: UUID, day: LocalDate, zone: ZoneId) =
        ReviewWindow.period(day, day, zone).let {
            dao.observeTotals(owner, it.startInclusive, it.endExclusive).results()
        }

    fun observeActivity(owner: UUID, window: ReviewWindow) =
        dao.observeActivity(owner, window.startInclusive, window.endExclusive).results()

    suspend fun period(owner: UUID, window: ReviewWindow) = guarded {
        AppResult.Success(dao.activity(owner, window.startInclusive, window.endExclusive))
    }

    fun streakInput(owner: UUID, window: ReviewWindow) =
        dao.observeStreakInput(owner, window.endExclusive).results()
}
