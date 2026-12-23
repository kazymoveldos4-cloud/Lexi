package kz.lexi.data.repository

import java.time.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.database.dao.ReviewActivity
import kz.lexi.data.database.dao.ReviewWindow
import kz.lexi.domain.repository.StatisticsObservationException
import org.junit.Assert.*
import org.junit.Test

class StatisticsRepositoryTest : RepositorySessionFixture() {
    private val day = LocalDate.of(2026, 3, 29)
    private val utc = ZoneId.of("UTC")
    private val berlin = ZoneId.of("Europe/Berlin")
    private val midnight = day.atStartOfDay(berlin).toInstant()
    private val rows = mutableListOf<ReviewActivity>()
    private fun add(time: Instant, rating: ReviewRating = ReviewRating.GOOD) {
        rows += ReviewActivity(time, rating.awardXp, rating)
    }
    private fun readRange(window: ReviewWindow) =
        AppResult.Success(rows.filter { it.reviewedAt >= window.startInclusive && it.reviewedAt < window.endExclusive })

    private val stats = OfflineStatisticsRepository(scope,
        xp = { owner ->
            check(owner == id)
            flow { emit(AppResult.Success(rows.sumOf { it.earnedXp.toLong() })); awaitCancellation() }
        },
        session = { _, _ -> error("unused") },
        counts = { _, _, _ -> error("unused") },
        settings = { flowOf(AppResult.Success(UserSettings(id, berlin, 2, null, meta))) },
        activity = { owner, window -> check(owner == id); flowOf(readRange(window)) },
        load = { owner, window -> check(owner == id); readRange(window) },
    )

    @Test fun emptyWeekAndInvalidRange() = runBlocking {
        login()
        assertEquals(0L, stats.totalXp(id).first())
        val week = (stats.week(id, day, utc) as AppResult.Success).value
        assertEquals(7, week.size)
        assertEquals(day.minusDays(6), week.first().day)
        assertTrue(week.all { it.reviewCount == 0 && it.streakDays == 0 && it.earnedXp == 0L })
        assertFalse(stats.goal(id, day, utc).first().reached)
        assertTrue(stats.period(id, day, day.minusDays(1), utc) is AppResult.Failure)
    }

    @Test fun localMidnightDstAndGoalUseAnswersNotXp() = runBlocking {
        login()
        val end = day.plusDays(1).atStartOfDay(berlin).toInstant()
        assertEquals(23L, Duration.between(midnight, end).toHours())
        add(midnight.minusNanos(1))
        add(midnight, ReviewRating.AGAIN)
        add(end.minusNanos(1), ReviewRating.HARD)
        add(end, ReviewRating.EASY)
        assertEquals(DailyStats(id, day, berlin, 2, 5, 2, 1), stats.daily(id, day, berlin).first())
        assertTrue(stats.goal(id, day, berlin).first().reached)
        assertEquals(30L, stats.totalXp(id).first())
        val before = rows.toList()
        assertEquals(20L, stats.daily(id, day, utc).first().earnedXp)
        assertEquals(before, rows)
    }

    @Test fun streakStartsBeforeWeekAndResetsOnGap() = runBlocking {
        login()
        for (offset in 9 downTo 3) add(day.minusDays(offset.toLong()).atStartOfDay(utc).toInstant())
        add(day.minusDays(3).atTime(22, 0).toInstant(ZoneOffset.UTC))
        add(day.minusDays(1).atStartOfDay(utc).toInstant(), ReviewRating.AGAIN)
        val week = (stats.week(id, day, utc) as AppResult.Success).value
        assertEquals(listOf(4, 5, 6, 7, 0, 1, 0), week.map { it.streakDays })
        assertEquals(2, week[3].reviewCount)
        assertEquals(0, stats.streak(id, day, utc).first())
        assertEquals(1, stats.streak(id, day.minusDays(1), utc).first())
    }

    @Test fun logoutEndsStatisticsAndForeignOwnerCannotRead() = runBlocking {
        login()
        add(midnight)
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), stats.week(other, day, utc))
        val seen = mutableListOf<Long>()
        val error = withTimeout(3000) {
            runCatching {
                stats.totalXp(id).collect { seen.add(it); manager.signOut(id) }
            }.exceptionOrNull()
        }
        assertEquals(AuthenticationError.UNAUTHORIZED, (error as StatisticsObservationException).error)
        assertEquals(listOf(10L), seen)
    }
}
