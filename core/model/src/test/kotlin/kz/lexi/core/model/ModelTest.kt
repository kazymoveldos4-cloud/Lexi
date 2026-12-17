package kz.lexi.core.model

import java.net.URI
import java.time.*
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class ModelTest {
    private val user = UUID.randomUUID()
    private val id = UUID.randomUUID()
    private val now = Instant.parse("2026-03-29T00:00:00Z")
    private val meta = RecordMeta(now, now)
    private val word = Word(id, user, Language.ENGLISH, "sun", "күн", meta)
    private val progress = WordProgress(user, id, 0, 0, 0, null, meta)

    private fun invalid(block: () -> Unit) {
        assertThrows(IllegalArgumentException::class.java) { block() }
    }

    @Test fun languageCodesAreUniqueAndRoundTrip() {
        assertEquals(setOf("en","es","de","fr","tr","ko"), Language.studyLanguages.map { it.code }.toSet())
        Language.entries.forEach { assertEquals(it, Language.fromCode(it.code.uppercase())) }
        assertNull(Language.fromCode("zz"))
        assertEquals(Language.KAZAKH, word.translationLanguage)
    }

    @Test fun rejectsInvalidWordPairs() {
        invalid { word.copy(text = " ") }
        invalid { word.copy(translation = "") }
        invalid { word.copy(translationLanguage = word.language) }
        invalid { word.copy(definition = " ") }
    }

    @Test fun audioNeedsSecureHostWithoutCredentials() {
        word.copy(audioUrl = URI("https://example.org/a.mp3"))
        listOf("/a", "http://example.org", "https://u@example.org").forEach {
            invalid { word.copy(audioUrl = URI(it)) }
        }
    }

    @Test fun deletionMustFallWithinRecordLifetime() {
        invalid { meta.copy(updatedAt = now.minusSeconds(1)) }
        invalid { meta.copy(deletedAt = now.plusSeconds(1)) }
        invalid { meta.copy(deletedAt = now.minusSeconds(1)) }
        val deleted = meta.copy(deletedAt = now)
        assertEquals(now, deleted.copy(syncStatus = SyncStatus.SYNCED).deletedAt)
    }

    @Test fun progressRespectsBounds() {
        invalid { progress.copy(correctCount = -1) }
        invalid { progress.copy(incorrectCount = -1) }
        invalid { progress.copy(masteryPercent = 1) }
        invalid { progress.copy(correctCount = 2, masteryPercent = 101) }
        invalid { progress.copy(masteryPercent = -1) }
        progress.copy(correctCount = 1, masteryPercent = 100)
    }

    @Test fun overdueReviewIsValidAfterEdit() {
        progress.copy(nextReviewAt = now, meta = meta.copy(updatedAt = now.plusSeconds(60)))
        invalid { progress.copy(nextReviewAt = now.minusSeconds(1)) }
    }

    @Test fun sessionMayBeOpenButCannotEndBeforeStart() {
        val session = LearningSession(id, user, word.language, now, null, meta)
        invalid { session.copy(endedAt = now.minusMillis(1)) }
    }

    @Test fun rejectsNegativeRewards() {
        invalid { ReviewHistory(id, user, UUID.randomUUID(), word.id, ReviewRating.GOOD, -1, now, meta) }
    }

    @Test fun dailyGoalMustBePositive() {
        invalid { UserSettings(user, ZoneOffset.UTC, 0, null, meta) }
    }

    @Test fun daylightSavingDayHasLocalBoundaries() {
        val stats = DailyStats(user, LocalDate.parse("2026-03-29"), ZoneId.of("Europe/Berlin"), 0, 0, 0)
        assertTrue(stats.includes(Instant.parse("2026-03-28T23:00:00Z")))
        assertFalse(stats.includes(Instant.parse("2026-03-29T22:00:00Z")))
        invalid { stats.copy(earnedXp = 1) }
        invalid { stats.copy(reviewCount = 1) }
    }
}
