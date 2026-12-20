package kz.lexi.data.repository

import java.time.Duration
import java.time.Instant
import java.util.UUID
import kz.lexi.core.model.*
import kz.lexi.data.database.transaction.WordSave
import kz.lexi.domain.repository.ReviewWrite
import kz.lexi.domain.repository.SaveOutcome
import org.junit.Assert.*
import org.junit.Test

class LocalWritesTest {
    @Test fun preservesReceiptAndExpectedSnapshotIncludingFirstAnswer() {
        val at = Instant.EPOCH.plusNanos(7)
        val meta = RecordMeta(at, at)
        val h = ReviewHistory(UUID(0, 1), UUID(0, 2), UUID(0, 3), UUID(0, 4),
            ReviewRating.GOOD, 10, at, meta)
        val step = Duration.ofDays(3)
        val p = WordProgress(h.userId, h.wordId, 1, 0, 10, at.plus(step), meta, step)
        assertNull(ReviewWrite(h, null, p).change().expected)
        val updated = p.copy(correctCount = 2)
        val change = ReviewWrite(h, p, updated).change()
        assertEquals(h, change.history)
        assertEquals(p, change.expected)
        assertEquals(updated, change.updated)
    }

    @Test fun duplicateIsDistinctFromSuccessfulMutation() {
        assertEquals(SaveOutcome.DUPLICATE, WordSave.DUPLICATE.outcome())
        assertEquals(SaveOutcome.INSERTED, WordSave.INSERTED.outcome())
        assertEquals(SaveOutcome.UPDATED, WordSave.UPDATED.outcome())
    }
}
