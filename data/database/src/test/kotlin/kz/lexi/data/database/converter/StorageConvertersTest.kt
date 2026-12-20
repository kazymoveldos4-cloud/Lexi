package kz.lexi.data.database.converter

import java.net.URI
import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kz.lexi.core.model.Language
import kz.lexi.core.model.ReviewRating
import kz.lexi.core.model.SyncStatus
import kz.lexi.data.database.entity.RecordMetaColumns
import kz.lexi.data.database.entity.WordEntity
import org.junit.Assert.*
import org.junit.Test

class StorageConvertersTest {
    private val c = StorageConverters()
    private val id = UUID.fromString("abcdef12-1234-4567-8000-0123456789ab")

    @Test fun canonicalUuid() {
        assertEquals(id, c.decodeUuid(c.encodeUuid(id)))
        assertThrows(IllegalArgumentException::class.java) { c.decodeUuid("1-2-3-4-5") }
    }

    @Test fun timestampsAreExactAndSortable() {
        val times = listOf(Instant.MIN, Instant.EPOCH.minusNanos(1), Instant.EPOCH,
            Instant.EPOCH.plusNanos(1), Instant.parse("2026-12-29T12:30:01.123456789Z"), Instant.MAX)
        val keys = times.map { requireNotNull(c.encodeInstant(it)) }
        assertEquals(times, keys.map(c::decodeInstant))
        assertTrue(keys.zipWithNext().all { (a, b) -> a < b })
    }

    @Test fun durationsIncludeSubmillisecondAndLargeIntervals() {
        for (d in listOf(Duration.ZERO, Duration.ofNanos(-1), Duration.ofNanos(1),
            Duration.ofDays(365).plusNanos(999), Duration.ofSeconds(Long.MAX_VALUE))) {
            assertEquals(d, c.decodeDuration(c.encodeDuration(d)))
        }
    }

    @Test fun calendarDate() {
        val leap = LocalDate.of(1968, 2, 29)
        assertEquals(leap, c.decodeDate(c.encodeDate(leap)))
        assertEquals(0L, c.encodeDate(LocalDate.of(1970, 1, 1)))
    }

    @Test fun wallClockTime() {
        assertEquals(LocalTime.MAX, c.decodeTime(c.encodeTime(LocalTime.MAX)))
        assertEquals(0L, c.encodeTime(LocalTime.MIDNIGHT))
    }

    @Test fun regionIsNotReducedToOffset() {
        val zone = ZoneId.of("Europe/Berlin")
        assertEquals(zone, c.decodeZone(c.encodeZone(zone)))
    }

    @Test fun languageCodes() {
        assertEquals("kk", c.encodeLanguage(Language.KAZAKH))
        Language.entries.forEach { assertEquals(it, c.decodeLanguage(c.encodeLanguage(it))) }
    }

    @Test fun ratingNames() {
        assertEquals("AGAIN", c.encodeRating(ReviewRating.AGAIN))
        ReviewRating.entries.forEach { assertEquals(it, c.decodeRating(c.encodeRating(it))) }
    }

    @Test fun syncNames() {
        assertEquals("PENDING", c.encodeStatus(SyncStatus.PENDING))
        SyncStatus.entries.forEach { assertEquals(it, c.decodeStatus(c.encodeStatus(it))) }
    }

    @Test fun uriRetainsEscaping() {
        val raw = "https://example.org/сөз%20test?q=1"
        assertEquals(raw, c.encodeUri(c.decodeUri(raw)))
        assertEquals(URI.create(raw), c.decodeUri(raw))
    }

    @Test fun nullIsNotASentinel() {
        assertNull(c.encodeUuid(null))
        assertNull(c.decodeUuid(null))
        assertNull(c.encodeInstant(null))
        assertNull(c.decodeInstant(null))
        assertNull(c.encodeDuration(null))
        assertNull(c.decodeDuration(null))
        assertNull(c.encodeDate(null))
        assertNull(c.decodeDate(null))
        assertNull(c.encodeTime(null))
        assertNull(c.decodeTime(null))
        assertNull(c.encodeZone(null))
        assertNull(c.decodeZone(null))
        assertNull(c.encodeLanguage(null))
        assertNull(c.decodeLanguage(null))
        assertNull(c.encodeRating(null))
        assertNull(c.decodeRating(null))
        assertNull(c.encodeStatus(null))
        assertNull(c.decodeStatus(null))
        assertNull(c.encodeUri(null))
        assertNull(c.decodeUri(null))
    }

    @Test fun corruptStorageIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { c.decodeInstant("0") }
        assertThrows(DateTimeException::class.java) { c.decodeInstant("9".repeat(26)) }
        assertThrows(DateTimeException::class.java) { c.decodeDuration("1 day") }
        assertThrows(DateTimeException::class.java) { c.decodeTime(-1L) }
        assertThrows(DateTimeException::class.java) { c.decodeDate(Long.MAX_VALUE) }
        assertThrows(DateTimeException::class.java) { c.decodeZone("Invalid/Zone") }
        assertThrows(IllegalArgumentException::class.java) { c.decodeLanguage("xx") }
        assertThrows(IllegalArgumentException::class.java) { c.decodeRating("2") }
        assertThrows(IllegalArgumentException::class.java) { c.decodeStatus("NEW") }
        assertThrows(IllegalArgumentException::class.java) { c.decodeUri("bad uri") }
    }

    @Test fun localeAndDefaultZoneDoNotAffectStorage() {
        val locale = Locale.getDefault()
        val zone = TimeZone.getDefault()
        val instant = Instant.EPOCH.minusNanos(1)
        val key = c.encodeInstant(instant)
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Honolulu"))
            assertEquals(key, c.encodeInstant(instant))
            assertEquals(instant, c.decodeInstant(key))
            assertEquals("ice", word().normalizedText)
            assertEquals(LocalTime.NOON, c.decodeTime(43200000000000L))
        } finally {
            Locale.setDefault(locale)
            TimeZone.setDefault(zone)
        }
    }

    private fun word(deleted: Instant? = null) = WordEntity(
        id, UUID(0, 1), Language.ENGLISH, " ICE ", " Мұз ",
        meta = RecordMetaColumns(Instant.EPOCH, Instant.EPOCH, deleted),
    )

    @Test fun tombstoneReleasesActiveKey() {
        assertEquals("мұз", word().normalizedTranslation)
        assertEquals("active", word().activeKey)
        assertEquals(id.toString(), word(Instant.EPOCH).activeKey)
        assertThrows(IllegalArgumentException::class.java) { word().copy(activeKey = "other") }
        assertThrows(IllegalArgumentException::class.java) { word().copy(translation = "other") }
    }
}
