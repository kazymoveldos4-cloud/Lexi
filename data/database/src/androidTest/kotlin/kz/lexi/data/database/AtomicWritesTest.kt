package kz.lexi.data.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.database.entity.*
import kz.lexi.data.database.mapper.*
import kz.lexi.data.database.transaction.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AtomicWritesTest : MemoryFixture() {
    private val tx get() = DatabaseTransactions(db)
    private val w = word(1)
    private val other = word(2, b)

    private fun answer(
        id: Long = 1,
        card: WordEntity = w,
        old: WordProgress? = null,
        time: Instant = now,
    ): ReviewChange {
        val h = event(id, card, time, 10).model()
        val step = Duration.ofDays(if (old == null) 3L else 6L)
        val p = WordProgress(card.userId, card.id, if (old == null) 1 else 2, 0,
            if (old == null) 10 else 20, time.plus(step),
            RecordMeta(old?.meta?.createdAt ?: time, time), step)
        return ReviewChange(h, old, p)
    }

    private suspend fun state(expected: WordProgress?, count: Int, owner: UUID = a, card: WordEntity = w) {
        val history = db.reviewHistoryDao().forWord(owner, card.id)
        assertEquals(count, history.size)
        assertEquals(count * 10L, db.statisticsDao().totalXp(owner).first())
        assertEquals(count * 10L, db.statisticsDao().sessionXp(owner, session(owner).id))
        assertEquals(expected, db.wordProgressDao().stored(owner, card.id)?.model())
    }

    private suspend fun <T> race(left: suspend () -> T, right: suspend () -> T): List<T> =
        withTimeout(15_000) {
            coroutineScope {
                val ready = List(2) { CompletableDeferred<Unit>() }
                val go = CompletableDeferred<Unit>()
                val jobs = listOf(left, right).mapIndexed { i, action ->
                    async {
                        ready[i].complete(Unit)
                        go.await()
                        action()
                    }
                }
                ready.awaitAll()
                go.complete(Unit)
                jobs.awaitAll()
            }
        }

    @Test fun firstAndNextAnswerPersistExactPendingState() = checkRoom {
        db.seed(w)
        val first = answer()
        assertEquals(AppResult.Success(first.history), tx.commitReview(a, first))
        state(first.updated, 1)
        val next = answer(2, old = first.updated, time = now.plusNanos(1))
        assertEquals(AppResult.Success(next.history), tx.commitReview(a, next))
        state(next.updated, 2)
        assertEquals(listOf(first.history, next.history), db.reviewHistoryDao().pending(a, 10).map { it.model() })
        assertEquals(next.updated, db.wordProgressDao().pending(a, 10).single().model())
    }

    @Test fun lostAckAfterClosureAndDeletion() = checkRoom {
        db.seed(w)
        val request = answer()
        tx.commitReview(a, request)
        val later = now.plusSeconds(10)
        assertNotNull(db.learningSessionDao().finish(a, session().id, later))
        val retry = answer(time = later)
        assertEquals(AppResult.Success(request.history), tx.commitReview(a, retry))
        val rejected = tx.commitReview(a, answer(2, old = request.updated, time = later))
        assertTrue((rejected as AppResult.Failure).error is ValidationError)
        state(request.updated, 1)
        assertEquals(1, db.wordDao().softDelete(a, w.id, later))
        assertEquals(AppResult.Success(request.history), tx.commitReview(a, retry))
        state(request.updated, 1)
    }

    @Test fun changedIdentityConflicts() = checkRoom {
        db.seed(w)
        val x = answer()
        tx.commitReview(a, x)
        val h = x.history
        for (bad in listOf(h.copy(rating = ReviewRating.EASY), h.copy(wordId = UUID(5, 7)),
            h.copy(sessionId = UUID(6, 7)))) {
            assertEquals(AppResult.Failure(SyncError.CONFLICT), tx.commitReview(a, x.copy(history = bad)))
            assertEquals(h, db.reviewHistoryDao().event(a, h.id)?.model())
            state(x.updated, 1)
        }
    }

    @Test fun foreignUuidNeverReturnsAnotherReceipt() = checkRoom {
        db.seed(w, other)
        val x = answer()
        tx.commitReview(a, x)
        assertEquals(AppResult.Failure(SyncError.CONFLICT), tx.commitReview(b, answer(card = other)))
        state(null, 0, b, other)
        state(x.updated, 1)
    }

    @Test fun deletedEventReservesId() = checkRoom {
        db.seed(w)
        val x = answer()
        tx.commitReview(a, x)
        db.openHelper.writableDatabase.execSQL("UPDATE review_history SET deleted_at = updated_at WHERE user_id = ?",
            arrayOf(a.toString()))
        assertEquals(AppResult.Failure(SyncError.CONFLICT), tx.commitReview(a, x))
        state(x.updated, 0)
        assertNotNull(db.reviewHistoryDao().event(a, x.history.id)?.meta?.deletedAt)
    }

    @Test fun unavailableWordsAndSessions() = checkRoom {
        db.seed(other)
        val x = answer()
        assertEquals(AppResult.Failure(NoResult), tx.commitReview(a, x))
        state(null, 0)
        db.wordDao().insert(a, w)
        for (id in listOf(session(b).id, UUID(8, 8))) {
            assertEquals(AppResult.Failure(NoResult), tx.commitReview(a, x.copy(history = x.history.copy(sessionId = id))))
            state(null, 0)
        }
        assertEquals(AppResult.Failure(NoResult), tx.commitReview(a, x.copy(history = x.history.copy(wordId = other.id))))
        state(null, 0)
        state(null, 0, b, other)
        assertEquals(1, db.wordDao().softDelete(a, w.id, now))
        assertEquals(AppResult.Failure(NoResult), tx.commitReview(a, x))
        state(null, 0)
    }

    @Test fun wrongLanguageAndForgedXp() = checkRoom {
        val french = word(2, language = Language.FRENCH)
        db.seed(w, french)
        val invalid = tx.commitReview(a, answer(card = french))
        assertTrue((invalid as AppResult.Failure).error is ValidationError)
        state(null, 0, a, french)
        val x = answer()
        assertEquals(AppResult.Failure(SyncError.REJECTED),
            tx.commitReview(a, x.copy(history = x.history.copy(earnedXp = 999))))
        state(null, 0)
    }

    @Test fun fullSnapshotComparedBeforeUpdate() = checkRoom {
        db.seed(w)
        val p = answer().updated
        tx.commitReview(a, answer())
        for (bad in listOf(p.copy(interval = p.interval!!.plusNanos(1)),
            p.copy(nextReviewAt = p.nextReviewAt!!.minusNanos(1)), p.copy(masteryPercent = 11),
            p.copy(meta = p.meta.copy(syncStatus = SyncStatus.SYNCED)))) {
            val next = answer(2, old = bad, time = now.plusNanos(1))
            assertEquals(AppResult.Failure(SyncError.CONFLICT), tx.commitReview(a, next))
            state(p, 1)
        }
    }

    @Test fun concurrentIdenticalAnswers() = checkRoom {
        db.seed(w)
        val x = answer()
        val results = race({ tx.commitReview(a, x) }, { tx.commitReview(a, x) })
        assertEquals(List(2) { AppResult.Success(x.history) }, results)
        state(x.updated, 1)
    }

    @Test fun competingFirstAndSubsequentAnswers() = checkRoom {
        db.seed(w, other)
        var old: WordProgress? = null
        for (round in 1..2) {
            val left = answer(round * 2L, old = old, time = now.plusNanos(round.toLong()))
            val right = left.copy(history = left.history.copy(id = UUID(7, round.toLong())))
            val results = race({ tx.commitReview(a, left) }, { tx.commitReview(a, right) })
            assertEquals(1, results.count { it is AppResult.Success })
            assertEquals(1, results.count { it == AppResult.Failure(SyncError.CONFLICT) })
            old = left.updated
            state(old, round)
            state(null, 0, b, other)
        }
    }

    private fun blockWrite(action: String, result: String = "ABORT, 'test failure'") {
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_write BEFORE $action BEGIN SELECT RAISE($result); END"
        )
    }

    @Test fun historyInsertFailureLeavesProgressUntouched() = checkRoom {
        db.seed(w)
        val p = answer().updated
        tx.commitReview(a, answer())
        blockWrite("INSERT ON review_history")
        assertTrue(tx.commitReview(a, answer(2, old = p, time = now.plusNanos(1))) is AppResult.Failure)
        state(p, 1)
    }

    @Test fun progressInsertFailureRollsBackHistory() = checkRoom {
        db.seed(w)
        blockWrite("INSERT ON word_progress")
        assertTrue(tx.commitReview(a, answer()) is AppResult.Failure)
        state(null, 0)
        assertTrue(db.reviewHistoryDao().pending(a, 10).isEmpty())
    }

    @Test fun zeroRowsRollBackSecondReceipt() = checkRoom {
        db.seed(w)
        val p = answer().updated
        tx.commitReview(a, answer())
        blockWrite("UPDATE ON word_progress", "IGNORE")
        val x = answer(2, old = p, time = now.plusNanos(1))
        assertEquals(AppResult.Failure(SyncError.CONFLICT), tx.commitReview(a, x))
        assertNull(db.reviewHistoryDao().event(a, x.history.id))
        state(p, 1)
    }

    private suspend fun initialize() = tx.initializeAccount(a, UserEntity(a, meta),
        UserProfileEntity(a, "Initial", meta),
        UserSettingsEntity(a, ZoneId.of("UTC"), 10, LocalTime.NOON, meta = meta))

    @Test fun accountRetryPreservesLocalChanges() = checkRoom {
        assertEquals(AppResult.Success(Unit), initialize())
        db.userProfileDao().updateProfile(a, "Edited", now)
        db.userSettingsDao().updateGoal(a, 20, now)
        assertEquals(AppResult.Success(Unit), initialize())
        assertEquals("Edited", db.userProfileDao().getProfile(a)?.displayName)
        assertEquals(20, db.userSettingsDao().getSettings(a)?.dailyReviewGoal)
    }

    @Test fun settingsFailureRollsBackAccount() = checkRoom {
        blockWrite("INSERT ON user_settings")
        assertTrue(initialize() is AppResult.Failure)
        assertNull(db.userDao().getUser(a))
        assertNull(db.userProfileDao().getProfile(a))
        assertNull(db.userSettingsDao().getSettings(a))
    }

    @Test fun progressInsertFailureRollsBackWord() = checkRoom {
        db.seed()
        blockWrite("INSERT ON word_progress")
        assertTrue(tx.saveWord(a, w) is AppResult.Failure)
        assertNull(db.wordDao().getWord(a, w.id))
        assertNull(db.wordProgressDao().stored(a, w.id))
    }

    @Test fun editKeepsProgressAndRejectsStaleRevision() = checkRoom {
        db.seed()
        assertEquals(AppResult.Success(WordSave.INSERTED), tx.saveWord(a, w))
        val initial = requireNotNull(db.wordProgressDao().getProgress(a, w.id))
        assertEquals(0, initial.correctCount + initial.incorrectCount)
        assertNull(initial.nextReviewAt)
        assertEquals(SyncStatus.PENDING, initial.meta.syncStatus)
        assertEquals(AppResult.Success(WordSave.DUPLICATE), tx.saveWord(a, w))
        val corrected = word(1, translation = "Түзету")
        assertEquals(AppResult.Success(WordSave.UPDATED), tx.saveWord(a, corrected, now))
        assertEquals(AppResult.Failure(SyncError.CONFLICT), tx.saveWord(a, w, now.plusSeconds(1)))
        assertEquals(initial, db.wordProgressDao().getProgress(a, w.id))
        assertEquals("Түзету", db.wordDao().getWord(a, w.id)?.translation)
    }

    @Test fun sameUnicodePairInDifferentLanguagesAndAccounts() = checkRoom {
        db.seed()
        val first = word(1, text = " ÉCOLE ", translation = " МЕКТЕП ")
        val next = word(2, text = "école", translation = "мектеп")
        assertEquals(AppResult.Success(WordSave.INSERTED), tx.saveWord(a, first))
        assertEquals(AppResult.Success(WordSave.DUPLICATE), tx.saveWord(a, next))
        assertEquals(AppResult.Success(WordSave.INSERTED), tx.saveWord(b, next.copy(userId = b)))
        assertEquals(AppResult.Success(WordSave.INSERTED), tx.saveWord(a, next.copy(id = UUID.randomUUID(), language = Language.FRENCH)))
    }

    @Test fun concurrentEquivalentWordsAndTombstone() = checkRoom {
        db.seed()
        val first = word(1, text = " Water ", translation = "СУ")
        val second = word(2, text = "water", translation = "су")
        val results = race({ tx.saveWord(a, first) }, { tx.saveWord(a, second) })
        assertEquals(setOf(AppResult.Success(WordSave.INSERTED), AppResult.Success(WordSave.DUPLICATE)),
            results.toSet())
        val saved = db.wordDao().observeWords(a).first().single()
        val different = word(3, text = "water", translation = "суару")
        assertEquals(AppResult.Success(WordSave.INSERTED), tx.saveWord(a, different))
        assertEquals(1, db.wordDao().softDelete(a, saved.id, now))
        assertEquals(AppResult.Failure(SyncError.CONFLICT), tx.saveWord(a, saved))
        assertEquals(saved.id, db.wordDao().tombstones(a, 1).single().id)
        assertEquals(listOf(different), db.wordDao().observeWords(a).first())
        val replacement = saved.copy(id = UUID.randomUUID())
        assertEquals(AppResult.Success(WordSave.INSERTED), tx.saveWord(a, replacement))
        assertNotNull(db.wordProgressDao().getProgress(a, replacement.id))
        assertEquals(saved.id, db.wordDao().tombstones(a, 1).single().id)
    }
}
