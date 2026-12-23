package kz.lexi.data.repository

import java.time.*
import java.util.UUID
import kotlinx.coroutines.flow.*
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.database.dao.ReviewActivity
import kz.lexi.data.database.dao.ReviewWindow
import kz.lexi.data.database.local.LocalStorage
import kz.lexi.domain.repository.StatisticsObservationException
import kz.lexi.domain.repository.StatisticsRepository

private val invalidPeriod = AppResult.Failure(ValidationError("period", ValidationError.Reason.OUT_OF_RANGE))

// A single history snapshot keeps counts, XP and the streak consistent across a commit.
// Include earlier days so a streak can start before the requested reporting window.
private fun window(through: LocalDate, zone: ZoneId) =
    ReviewWindow(Instant.MIN, ReviewWindow.period(through, through, zone).endExclusive)

private class ActivityDays(rows: List<ReviewActivity>, zone: ZoneId) {
    private class Totals(var count: Int = 0, var correct: Int = 0, var xp: Long = 0)
    private val days = mutableMapOf<LocalDate, Totals>()

    init {
        for (row in rows) {
            val totals = days.getOrPut(row.reviewedAt.atZone(zone).toLocalDate()) { Totals() }
            totals.count++
            if (row.rating.isCorrect) totals.correct++
            totals.xp += row.earnedXp
        }
    }

    fun report(owner: UUID, from: LocalDate, through: LocalDate, zone: ZoneId): List<DailyStats> {
        var streak = 0
        var previous = from
        while (previous > LocalDate.MIN && previous.minusDays(1) in days) {
            previous = previous.minusDays(1)
            streak++
        }
        return buildList {
            var date = from
            while (date <= through) {
                val totals = days[date]
                streak = if (totals == null) 0 else streak + 1
                add(DailyStats(owner, date, zone, totals?.count ?: 0, totals?.xp ?: 0L, streak, totals?.correct ?: 0))
                date = date.plusDays(1)
            }
        }
    }
}

class OfflineStatisticsRepository internal constructor(
    private val scope: RepositoryScope,
    private val xp: (UUID) -> Flow<AppResult<Long>>,
    private val session: (UUID, UUID) -> Flow<AppResult<Long>>,
    private val counts: (UUID, Language?, Instant) -> Flow<AppResult<VocabularyStats>>,
    private val settings: (UUID) -> Flow<AppResult<UserSettings?>>,
    private val activity: (UUID, ReviewWindow) -> Flow<AppResult<List<ReviewActivity>>>,
    private val load: suspend (UUID, ReviewWindow) -> AppResult<List<ReviewActivity>>,
) : StatisticsRepository {
    constructor(scope: RepositoryScope, local: LocalStorage) : this(
        scope, local.statistics::totalXp, local.statistics::sessionXp, local.statistics::vocabulary,
        local::observeSettings, local.statistics::observeActivity, local.statistics::period,
    )

    private fun <T> observe(owner: UUID, source: (UUID) -> Flow<AppResult<T>>): Flow<T> = flow {
        val key = scope.capture(owner) ?: throw StatisticsObservationException(AuthenticationError.UNAUTHORIZED)
        scope.observe(key, source).collect {
            when (it) {
                is AppResult.Success -> emit(it.value)
                is AppResult.Failure -> throw StatisticsObservationException(it.error)
            }
        }
    }.distinctUntilChanged()

    override fun totalXp(userId: UUID) = observe(userId, xp)

    override fun sessionXp(userId: UUID, sessionId: UUID) = observe(userId) { session(it, sessionId) }

    override fun vocabulary(userId: UUID, at: Instant, language: Language?) =
        observe(userId) { counts(it, language, at) }

    private fun dayRows(owner: UUID, day: LocalDate, zone: ZoneId): Flow<AppResult<DailyStats>> {
        if (day == LocalDate.MAX) return flowOf(invalidPeriod)
        return activity(owner, window(day, zone)).map { result ->
            result.map { ActivityDays(it, zone).report(owner, day, day, zone).single() }
        }
    }

    override fun daily(userId: UUID, day: LocalDate, zone: ZoneId) =
        observe(userId) { dayRows(it, day, zone) }

    override fun streak(userId: UUID, day: LocalDate, zone: ZoneId) =
        daily(userId, day, zone).map { it.streakDays }.distinctUntilChanged()

    override fun goal(userId: UUID, day: LocalDate, zone: ZoneId) = observe(userId) { owner ->
        combine(dayRows(owner, day, zone), settings(owner)) { stats, prefs ->
            when {
                stats is AppResult.Failure -> stats
                prefs is AppResult.Failure -> prefs
                else -> {
                    val goal = (prefs as AppResult.Success).value?.dailyReviewGoal
                    if (goal == null) AppResult.Failure(NoResult)
                    else stats.map { GoalProgress(it.reviewCount, goal) }
                }
            }
        }
    }

    override suspend fun period(userId: UUID, from: LocalDate, through: LocalDate, zone: ZoneId) =
        scope.read(userId) { owner ->
            if (through < from || through == LocalDate.MAX || through.toEpochDay() - from.toEpochDay() >= Int.MAX_VALUE) {
                invalidPeriod
            } else load(owner, window(through, zone)).map { ActivityDays(it, zone).report(owner, from, through, zone) }
        }
}
