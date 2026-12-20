package kz.lexi.data.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import androidx.room.withTransaction
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kz.lexi.core.model.Language
import kz.lexi.data.database.dao.ReviewTotals
import kz.lexi.data.database.dao.ReviewWindow

@RunWith(AndroidJUnit4::class)
class LearningStorageTest : MemoryFixture() {
    private fun tombstone(table: String, key: String, id: String) {
        db.openHelper.writableDatabase.execSQL(
            "UPDATE $table SET deleted_at = updated_at WHERE user_id = ? AND $key = ?",
            arrayOf(a.toString(), id),
        )
    }

    @Test fun dueOrderCountAndNanoseconds() = checkRoom {
        val words = (1L..7L).map { word(it) }
        db.seed(*words.toTypedArray(), word(8, b), word(9, language = Language.KOREAN))
        val dao = db.wordProgressDao()
        assertNull(dao.getProgress(a, words.first().id))
        val times = listOf(null, now.minusNanos(1), now, now.plusNanos(1), now, now)
        times.forEachIndexed { index, time ->
            val p = progress(words[index + 1], time)
            dao.insert(a, p)
            assertEquals(p, dao.getProgress(a, p.wordId))
        }
        db.wordDao().softDelete(a, word(6).id, now)
        tombstone("word_progress", "word_id", word(7).id.toString())
        assertEquals(words.take(4), dao.due(a, en, now))
        assertEquals(4L, dao.dueCount(a, en, now))
        assertEquals(3L, dao.dueCount(a, en, now.minusNanos(1)))
        assertEquals(5L, dao.dueCount(a, en, now.plusNanos(1)))
        assertEquals(4, dao.observeActive(a).first().size)
    }

    @Test fun optimisticComparisonChecksEntireSnapshot() = checkRoom {
        val w = word(1)
        db.seed(w)
        val dao = db.wordProgressDao()
        val original = progress(w)
        val changed = original.copy(correctCount = 2, meta = meta.copy(updatedAt = now))
        dao.insert(a, original)
        db.withTransaction {
            val stale = original.copy(nextReviewAt = now.minusNanos(1))
            assertEquals(0, dao.updateIfCurrent(a, stale, changed))
            assertEquals(1, dao.updateIfCurrent(a, original, changed))
        }
        assertEquals(changed, dao.observeProgress(a, w.id).first())
    }

    @Test fun sessionFinishIsOwnerScopedAndIdempotent() = checkRoom {
        db.seed()
        val dao = db.learningSessionDao()
        val s = session()
        assertEquals(listOf(s), dao.activeSessions(a, en))
        assertNull(dao.getSession(b, s.id))
        assertNull(dao.finish(b, s.id, now))
        assertNull(dao.finish(a, s.id, start.minusNanos(1)))
        assertEquals(s, dao.getSession(a, s.id))
        val closed = requireNotNull(dao.finish(a, s.id, now))
        assertEquals(now, closed.endedAt)
        assertEquals(closed, dao.finish(a, s.id, now.plusSeconds(90)))
        assertTrue(dao.activeSessions(a, null).isEmpty())
        assertEquals(listOf(closed), dao.history(a, en))
    }

    @Test fun eventIdCannotBeReused() = checkRoom {
        val w = word(1)
        db.seed(w)
        val e = event(1, w)
        val dao = db.reviewHistoryDao()
        dao.insert(a, e)
        constraint { dao.insert(a, e) }
        constraint { dao.insert(a, e.copy(earnedXp = 20)) }
        assertEquals(e, dao.event(a, e.id))
        assertEquals(listOf(e), dao.forSession(a, e.sessionId))
    }

    @Test fun totalsUseLongAndIgnoreDeletedEvents() = checkRoom {
        val w = word(1)
        db.seed(w)
        val stats = db.statisticsDao()
        val history = db.reviewHistoryDao()
        val end = now.plusSeconds(1)
        assertEquals(0L, stats.totalXp(a).first())
        assertEquals(ReviewTotals(0, 0), stats.observeTotals(a, start, end).first())
        history.insert(a, event(1, w, xp = Int.MAX_VALUE))
        history.insert(a, event(2, w, xp = 2))
        val removed = event(3, w)
        history.insert(a, removed)
        tombstone("review_history", "id", removed.id.toString())
        val total = Int.MAX_VALUE.toLong() + 2
        assertEquals(total, stats.totalXp(a).first())
        assertEquals(total, stats.sessionXp(a, session().id))
        assertEquals(ReviewTotals(2, total), stats.observeTotals(a, start, end).first())
        assertNotNull(history.event(a, removed.id)?.meta?.deletedAt)
    }

    @Test fun adjacentLocalDaysAcrossDst() = checkRoom {
        val w = word(1)
        db.seed(w)
        val day = LocalDate.parse("2026-03-29")
        val zone = ZoneId.of("Europe/Berlin")
        val (lo, hi) = ReviewWindow.period(day, day, zone)
        val next = ReviewWindow.period(day.plusDays(1), day.plusDays(1), zone)
        assertEquals(23 * 3600L, hi.epochSecond - lo.epochSecond)
        val events = listOf(lo.minusNanos(1), lo, hi.minusNanos(1), hi)
            .mapIndexed { i, t -> event(i.toLong(), w, t) }
        val dao = db.reviewHistoryDao()
        events.forEach { dao.insert(a, it) }
        assertEquals(events.slice(1..2), dao.period(a, lo, hi))
        assertEquals(listOf(events.last()), dao.observePeriod(a, next.startInclusive, next.endExclusive).first())
        val stats = db.statisticsDao()
        assertEquals(listOf(lo, hi.minusNanos(1)), stats.activity(a, lo, hi).map { it.reviewedAt })
        assertEquals(3, stats.observeStreakInput(a, hi).first().size)
    }

    @Test fun statisticsFlowInvalidates() = checkRoom {
        val w = word(1)
        db.seed(w)
        val totals = Channel<Long>(Channel.UNLIMITED)
        val job = launch { db.statisticsDao().totalXp(a).collect { totals.send(it) } }
        try {
            assertEquals(0L, totals.receive())
            db.reviewHistoryDao().insert(a, event(1, w))
            while (totals.receive() != 7L) Unit
        } finally {
            job.cancelAndJoin()
            totals.close()
        }
    }
}
