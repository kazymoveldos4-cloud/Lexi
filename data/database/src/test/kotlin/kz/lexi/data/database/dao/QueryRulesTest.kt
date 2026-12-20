package kz.lexi.data.database.dao

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kz.lexi.data.database.entity.normalizeWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class QueryRulesTest {
    private val berlin = ZoneId.of("Europe/Berlin")

    @Test fun literalSearchCharacters() {
        assertEquals("a%_\\b", normalizeWord("  A%_\\B  "))
    }

    @Test fun unicodeAndInternalSpaces() {
        assertEquals("қазақ  әліпбиі", normalizeWord("\tҚАЗАҚ  ӘЛІПБИІ\n"))
    }

    @Test fun blankSearch() {
        assertEquals("", normalizeWord("\t  \n"))
    }

    private fun length(date: String): Duration {
        val day = LocalDate.parse(date)
        val range = ReviewWindow.period(day, day, berlin)
        return Duration.between(range.startInclusive, range.endExclusive)
    }

    @Test fun springGap() {
        assertEquals(Duration.ofHours(23), length("2026-03-29"))
    }

    @Test fun autumnOverlap() {
        assertEquals(Duration.ofHours(25), length("2026-10-25"))
    }

    @Test fun inclusiveDatesUseLocalMidnight() {
        val start = LocalDate.of(2026, 3, 28)
        val range = ReviewWindow.period(start, start.plusDays(1), berlin)
        assertEquals(Instant.parse("2026-03-27T23:00:00Z"), range.startInclusive)
        assertEquals(Instant.parse("2026-03-29T22:00:00Z"), range.endExclusive)
        assertEquals(range.endExclusive, ReviewWindow.period(start.plusDays(2), start.plusDays(2), berlin).startInclusive)
    }

    @Test fun skippedLocalDayHasNoEvents() {
        val day = LocalDate.parse("2011-12-30")
        val range = ReviewWindow.period(day, day, ZoneId.of("Pacific/Apia"))
        assertEquals(range.startInclusive, range.endExclusive)
    }

    @Test fun reversedDatesRejected() {
        val day = LocalDate.parse("2026-03-29")
        assertThrows(IllegalArgumentException::class.java) {
            ReviewWindow.period(day, day.minusDays(1), berlin)
        }
    }
}
