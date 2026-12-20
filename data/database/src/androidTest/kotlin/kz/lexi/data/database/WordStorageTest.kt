package kz.lexi.data.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kz.lexi.core.model.Language
import kz.lexi.core.model.SyncStatus
import kz.lexi.data.database.entity.WordEntity

@RunWith(AndroidJUnit4::class)
class WordStorageTest : MemoryFixture() {
    @Test fun ownerScopedReadsAndWrites() = checkRoom {
        val mine = word(1)
        val other = word(2, b)
        db.seed(mine, other)
        val dao = db.wordDao()
        assertEquals(listOf(mine), dao.observeWords(a).first())
        assertNull(dao.getWord(a, other.id))
        assertEquals(0, dao.edit(a, word(2, stamp = meta.copy(updatedAt = now))))
        assertEquals(0, dao.softDelete(a, other.id, now))
        assertEquals(0, dao.acknowledge(a, other.id, start, false))
        assertEquals(other, dao.getWord(b, other.id))
        db.reviewHistoryDao().insert(b, event(1, other))
        assertEquals(0L, db.statisticsDao().totalXp(a).first())
        assertNull(db.reviewHistoryDao().event(a, event(1, other).id))
    }

    @Test fun rejectsForeignProgress() = checkRoom {
        val other = word(8, b)
        db.seed(other)
        constraint { db.wordProgressDao().insert(a, progress(other).copy(userId = a)) }
    }

    @Test fun rejectsForeignHistoryWord() = checkRoom {
        val other = word(8, b)
        db.seed(other)
        constraint { db.reviewHistoryDao().insert(a, event(1, other).copy(userId = a, sessionId = session().id)) }
    }

    @Test fun rejectsForeignSession() = checkRoom {
        val w = word(8)
        db.seed(w)
        constraint { db.reviewHistoryDao().insert(a, event(1, w).copy(sessionId = session(b).id)) }
    }

    @Test fun unicodeSearchAndLiteralSymbols() = checkRoom {
        val first = word(1, text = "ÄPFEL", translation = "Алма", language = Language.GERMAN)
        val second = word(2, text = "100%_\\")
        db.seed(first, second)
        val dao = db.wordDao()
        assertEquals(setOf(first, second), dao.observeWords(a, query = "   ").first().toSet())
        for (q in listOf(" äPf ", " АЛМА ")) {
            assertEquals(listOf(first), dao.observeWords(a, Language.GERMAN, q).first())
            assertTrue(dao.observeWords(a, en, q).first().isEmpty())
        }
        for (q in listOf("%", "_", "\\")) assertEquals(listOf(second), dao.observeWords(a, en, q).first())
    }

    @Test fun duplicatePairAndDifferentMeaning() = checkRoom {
        val w = word(1, text = "bank", translation = "банк")
        db.seed(w)
        val dao = db.wordDao()
        val same = word(2, text = " BANK ", translation = " Банк ")
        assertEquals(w.id, dao.findDuplicate(a, same))
        constraint { dao.insert(a, same) }
        dao.insert(a, word(3, text = "bank", translation = "жағалау"))
        assertEquals(2, dao.observeWords(a).first().size)
    }

    @Test fun editAndTombstonePreserveHistory() = checkRoom {
        val w = word(1)
        db.seed(w)
        val dao = db.wordDao()
        val updated = word(1, text = " Water ", translation = " СУ ", stamp = meta.copy(updatedAt = now))
        assertEquals(1, dao.edit(a, updated))
        val saved = requireNotNull(dao.getWord(a, w.id))
        assertEquals(updated, saved)
        assertEquals("water", saved.normalizedText)
        assertEquals("су", saved.normalizedTranslation)
        val e = event(1, saved)
        db.reviewHistoryDao().insert(a, e)
        val at = now.plusNanos(1)
        assertEquals(1, dao.softDelete(a, w.id, at))
        assertNull(dao.getWord(a, w.id))
        val tombstone = dao.tombstones(a, 10).single()
        assertEquals(w.id.toString(), tombstone.activeKey)
        assertEquals(at, tombstone.meta.deletedAt)
        assertEquals(at, tombstone.meta.updatedAt)
        assertEquals(listOf(e), db.reviewHistoryDao().forWord(a, w.id))
        assertEquals(7L, db.statisticsDao().totalXp(a).first())
        dao.insert(a, word(2, text = "water", translation = "су"))
        assertEquals(1, dao.observeWords(a).first().size)
    }

    @Test fun flowTracksChangesAndCancels() = checkRoom {
        db.seed()
        val dao = db.wordDao()
        val changes = Channel<List<WordEntity>>(Channel.UNLIMITED)
        val job = launch { dao.observeWords(a).collect { changes.send(it) } }
        try {
            assertTrue(changes.receive().isEmpty())
            dao.insert(b, word(2, b))
            val w = word(1)
            dao.insert(a, w)
            suspend fun awaitRows(expected: List<WordEntity>) {
                while (true) {
                    val rows = changes.receive()
                    assertTrue(rows.all { it.userId == a })
                    if (rows == expected) return
                }
            }
            awaitRows(listOf(w))
            val updated = word(1, text = "changed", stamp = meta.copy(updatedAt = now))
            dao.edit(a, updated)
            awaitRows(listOf(updated))
            dao.softDelete(a, w.id, now.plusNanos(1))
            awaitRows(emptyList())
        } finally {
            job.cancelAndJoin()
            changes.close()
        }
        assertTrue(job.isCancelled)
    }

    @Test fun boundedQueueAndConditionalAck() = checkRoom {
        val w = word(1)
        db.seed(word(3), word(2), w, word(4, b))
        val dao = db.wordDao()
        assertEquals(listOf(w, word(2)), dao.pending(a, 2))
        for (limit in listOf(-1, 0, 101)) assertTrue(dao.pending(a, limit).isEmpty())
        assertEquals(1, dao.edit(a, word(1, text = "new", stamp = meta.copy(updatedAt = now))))
        assertEquals(0, dao.acknowledge(a, w.id, start, false))
        assertEquals("new", dao.pending(a, 10).last().text)
        assertEquals(1, dao.acknowledge(a, w.id, now, false))
        assertEquals(SyncStatus.SYNCED, dao.getWord(a, w.id)?.meta?.syncStatus)
        assertEquals(1, dao.acknowledge(a, word(2).id, start, true))
        assertEquals(SyncStatus.CONFLICT, dao.getWord(a, word(2).id)?.meta?.syncStatus)
        dao.softDelete(a, word(3).id, now)
        assertEquals(now, dao.pending(a, 10).single().meta.deletedAt)
        assertEquals(1, dao.acknowledge(a, word(3).id, now, false))
        assertTrue(dao.pending(a, 10).isEmpty())
        assertEquals(SyncStatus.SYNCED, dao.tombstones(a, 10).single().meta.syncStatus)
    }
}
