package kz.lexi.data.database.transaction

import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.database.mapper.*
import org.junit.Assert.*
import org.junit.Test

class ReviewChangeTest {
    private val owner = UUID(1, 0)
    private val at = Instant.parse("2026-01-01T00:00:00.123456789Z")
    private val meta = RecordMeta(at, at)
    private val event = ReviewHistory(UUID(2, 0), owner, UUID(3, 0), UUID(4, 0),
        ReviewRating.GOOD, 10, at, meta)
    private val step = Duration.ofDays(3).plusNanos(1)
    private val p = WordProgress(owner, event.wordId, 1, 0, 10, at.plus(step), meta, step)
    private val change = ReviewChange(event, null, p)

    @Test fun futureRevisionDoesNotOverrideActualReviewTime() {
        val prior = p.copy(meta = meta.copy(updatedAt = at.plusNanos(1)))
        val next = change.copy(expected = prior, updated = p.copy(correctCount = 2))
        assertNull(next.problem(owner))
        assertEquals(SyncError.CONFLICT, next.copy(expected =
            prior.copy(nextReviewAt = at.plus(step).plusNanos(1))).problem(owner))
    }

    @Test fun retryIgnoresDerivedValues() {
        assertTrue(event.matches(event.copy(earnedXp = 5, reviewedAt = at.plusSeconds(1),
            meta = meta.copy(syncStatus = SyncStatus.SYNCED))))
    }

    @Test fun identityIncludesAllInputKeys() {
        val other = UUID(9, 0)
        for (different in listOf(event.copy(id = other), event.copy(wordId = other),
            event.copy(sessionId = other), event.copy(userId = other), event.copy(rating = ReviewRating.HARD))) {
            assertFalse(event.matches(different))
        }
        assertFalse(event.copy(meta = meta.copy(deletedAt = at)).matches(event))
    }

    @Test fun progressMappingPreservesPrecisionAndNulls() {
        assertEquals(p, p.entity().model())
        val empty = p.copy(nextReviewAt = null, interval = null)
        assertEquals(empty, empty.entity().model())
        assertNotEquals(p, p.copy(nextReviewAt = p.nextReviewAt!!.plusNanos(1)).entity().model())
    }

    @Test fun receiptAndTombstoneRoundTrip() {
        val deleted = meta.copy(updatedAt = at.plusNanos(3), deletedAt = at.plusNanos(2))
        for (state in SyncStatus.entries) {
            val m = deleted.copy(syncStatus = state)
            assertEquals(m, m.columns().model())
            val e = event.copy(meta = m)
            assertEquals(e, e.entity().model())
        }
    }

    @Test fun awardsAndCounters() {
        for ((rating, xp) in mapOf(ReviewRating.AGAIN to 0, ReviewRating.HARD to 5,
            ReviewRating.GOOD to 10, ReviewRating.EASY to 15)) {
            val next = if (rating.isCorrect) p else p.copy(correctCount = 0, incorrectCount = 1, masteryPercent = 0)
            val valid = change.copy(history = event.copy(rating = rating, earnedXp = xp), updated = next)
            assertNull(valid.problem(owner))
            assertEquals(SyncError.REJECTED, valid.copy(history = valid.history.copy(earnedXp = xp + 1)).problem(owner))
        }
    }

    @Test fun mismatchedOwnerRejected() {
        assertEquals(AuthenticationError.FORBIDDEN, change.problem(UUID(5, 0)))
        assertEquals(AuthenticationError.FORBIDDEN, change.copy(updated = p.copy(userId = UUID(6, 0))).problem(owner))
    }

    @Test fun invalidChangesRejected() {
        for (bad in listOf(p.copy(correctCount = 2), p.copy(incorrectCount = 1),
            p.copy(interval = null), p.copy(wordId = UUID(9, 0)), p.copy(nextReviewAt = at),
            p.copy(meta = meta.copy(syncStatus = SyncStatus.SYNCED)))) {
            assertEquals(SyncError.REJECTED, change.copy(updated = bad).problem(owner))
        }
    }

    @Test fun oldOrConflictedRevisionRejected() {
        assertEquals(SyncError.CONFLICT, change.copy(expected = p).problem(owner))
        val before = at.minusNanos(1)
        val old = p.copy(meta = RecordMeta(before, before, syncStatus = SyncStatus.CONFLICT))
        assertEquals(SyncError.CONFLICT, change.copy(expected = old).problem(owner))
    }

    @Test fun storageErrorsAndCancellation() {
        assertEquals(StorageError.WRITE, classifyStorageFailure(IOException("private")))
        assertEquals(StorageError.CORRUPTED, classifyStorageFailure(IllegalArgumentException()))
        val cancelled = CancellationException("cancel")
        assertSame(cancelled, assertThrows(CancellationException::class.java) { classifyStorageFailure(cancelled) })
    }
}
