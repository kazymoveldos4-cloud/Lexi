package kz.lexi.app.di

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.database.LexiDatabase
import kz.lexi.data.database.local.*
import kz.lexi.data.repository.LocalWrites
import kz.lexi.domain.SpacedRepetition
import kz.lexi.domain.repository.ReviewWrite
import kz.lexi.domain.repository.SaveOutcome
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalGraphTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val a = UUID(0, 1)
    private val b = UUID(0, 2)
    private val at = Instant.parse("2026-03-29T01:00:00.987654321Z")
    private val meta = RecordMeta(at, at)
    private val word = Word(UUID(1, 1), a, Language.ENGLISH, "Water", "Су", meta)
    private val session = LearningSession(UUID(2, 1), a, word.language, at, null, meta)
    private val zone = ZoneId.of("Europe/Berlin")

    @Test fun applicationGraphSharesBindingsWithoutReadingProductionRows() {
        val graph = EntryPointAccessors.fromApplication(context, DebugGraph::class.java)
        assertSame(graph.wordRepository(), graph.wordRepository())
        assertSame(graph.dictionaryRepository(), graph.dictionaryRepository())
        assertSame(graph.learningRepository(), graph.learningRepository())
        assertSame(graph.statisticsRepository(), graph.statisticsRepository())
        assertSame(graph.userRepository(), graph.userRepository())
        assertSame(graph.settingsRepository(), graph.settingsRepository())
        assertSame(graph.database(), graph.database())
        assertSame(graph.transactions(), graph.transactions())
        assertSame(graph.storage(), graph.storage())
        assertSame(graph.writes(), graph.writes())
    }

    private fun isolated(test: suspend CoroutineScope.(LocalStorage, LocalWrites) -> Unit) {
        runBlocking(Dispatchers.IO) {
            val db = Room.inMemoryDatabaseBuilder(context, LexiDatabase::class.java).build()
            try {
                val tx = DatabaseModule.transactions(db)
                val local = DatabaseModule.storage(db, tx, ClockProvider { at })
                withTimeout(30_000) {
                    for (owner in listOf(a, b)) assertEquals(AppResult.Success(Unit), local.initialize(
                        owner, User(owner, meta), UserProfile(owner, "Test", meta),
                        UserSettings(owner, zone, 10, null, meta),
                    ))
                    test(local, DatabaseModule.writes(tx))
                }
            } finally {
                db.close()
            }
        }
    }

    private fun <T> AppResult<T>.value(): T = (this as AppResult.Success).value

    @Test fun zoneEditRejectsEarlierAckAndPreservesProfile() = isolated { local, _ ->
        val saved = local.settings(a).value()
        val target = ZoneId.of("Asia/Almaty")
        assertEquals(AppResult.Success(Unit), local.updateZone(a, target))
        assertEquals(AppResult.Failure(SyncError.CONFLICT),
            local.sync.acknowledge(a, RecordKind.USER_SETTINGS, a, saved.meta.updatedAt, false))
        assertEquals(saved.copy(zoneId = target, meta = meta.copy(updatedAt = at.plusNanos(1))), local.settings(a).value())
        assertEquals(zone, local.settings(b).value().zoneId)
        assertEquals("Test", local.profile(a).value().displayName)
    }

    @Test fun settingsAreIsolatedWithFixedClock() = isolated { local, _ ->
        assertEquals(AppResult.Success(Unit), local.updateGoal(a, 20))
        assertEquals(AppResult.Success(Unit), local.updateReminder(a, LocalTime.MAX))
        assertEquals(AppResult.Success(Unit), local.updateTranslationLanguage(a, Language.GERMAN))
        assertEquals(AppResult.Success(Unit), local.rename(a, "Edited"))
        local.initialize(a, User(a, meta), UserProfile(a, "Default", meta), UserSettings(a, zone, 1, null, meta))
        assertEquals("Edited", local.observeProfile(a).first().value()?.displayName)
        assertEquals("Test", local.profile(b).value().displayName)
        val settings = local.observeSettings(a).first().value()!!
        assertEquals(20, settings.dailyReviewGoal)
        assertEquals(at.plusNanos(3), settings.meta.updatedAt)
        assertEquals(Language.GERMAN, settings.translationLanguage)
        assertEquals(LocalTime.MAX, settings.reminderTime)
        assertEquals(10, local.settings(b).value().dailyReviewGoal)
        assertTrue((local.updateGoal(a, 0) as AppResult.Failure).error is ValidationError)
    }

    @Test fun searchEmissionsNeverCrossAccounts() = isolated { local, writes ->
        val changes = Channel<List<Word>>(Channel.UNLIMITED)
        val job = launch { local.observeWords(a, word.language, " СУ ").collect { changes.send(it.value()) } }
        try {
            assertTrue(changes.receive().isEmpty())
            assertEquals(SaveOutcome.INSERTED, writes.saveWord(a, word).value())
            assertEquals(listOf(word), changes.receive())
            assertEquals(word, local.word(a, word.id).value())
            assertEquals(AppResult.Failure(NoResult), local.word(b, word.id))
            assertEquals(AppResult.Failure(AuthenticationError.FORBIDDEN), writes.saveWord(b, word))
            assertEquals(SaveOutcome.DUPLICATE, writes.saveWord(a, word.copy(id = UUID(1, 2))).value())
            assertEquals(SaveOutcome.UPDATED, writes.saveWord(a, word.copy(translation = "Мұз")).value())
            while (changes.receive().isNotEmpty()) Unit
            assertEquals("Мұз", local.word(a, word.id).value().translation)
        } finally {
            job.cancelAndJoin()
            changes.close()
        }
    }

    @Test fun singleOpenSessionAndNewWordQueue() = isolated { local, writes ->
        assertNull(local.active(a).value())
        assertTrue(local.newWords(a, word.language).value().isEmpty())
        writes.saveWord(a, word).value()
        assertEquals(listOf(word), local.newWords(a, word.language).value())
        val attempts = listOf(session, session.copy(id = UUID.randomUUID())).map { candidate ->
            async { local.start(a, candidate).value() }
        }.awaitAll()
        assertEquals(attempts.first(), attempts.last())
        val open = requireNotNull(local.active(a).value())
        assertEquals(open, attempts.first())
        assertNull(local.active(b).value())
        assertEquals(AppResult.Failure(SyncError.CONFLICT),
            local.start(a, session.copy(id = UUID.randomUUID(), language = Language.FRENCH)))
        val before = local.statistics.vocabulary(a, null, at).first().value()
        assertEquals(VocabularyStats(1, 0, 0, 1, 0.0), before)
        val previous = requireNotNull(local.progress(a, word.id).value())
        val time = at.plusSeconds(10)
        val result = SpacedRepetition.calculate(previous, ReviewRating.GOOD, time)
        val event = ReviewHistory(UUID.randomUUID(), a, open.id, word.id, ReviewRating.GOOD,
            result.xp, time, RecordMeta(time, time))
        val write = ReviewWrite(event, previous, result.progress)
        writes.commitReview(a, write).value()
        assertEquals(AppResult.Failure(SyncError.CONFLICT), local.finish(a, open.id, at))
        assertTrue(local.newWords(a, word.language).value().isEmpty())
        assertEquals(VocabularyStats(1, 1, 0, 0, 10.0),
            local.statistics.vocabulary(a, word.language, time).first().value())
        val closed = local.finish(a, open.id, time).value()
        assertNull(local.active(a).value())
        assertEquals(listOf(closed), local.completed(a, null).value())
        assertEquals(event, writes.commitReview(a, write).value())
        local.softDelete(a, word.id).value()
        assertEquals(VocabularyStats(0, 0, 0, 0, 0.0), local.statistics.vocabulary(a, null, time).first().value())
        assertEquals(listOf(event), local.history(a, open.id).value())
        assertEquals(10L, local.statistics.sessionXp(a, open.id).first().value())
    }

    @Test fun reviewAndStatisticsShareOneDatabase() = isolated { local, writes ->
        writes.saveWord(a, word).value()
        local.start(a, session).value()
        assertEquals(1L, local.observeDueCount(a, word.language, at).first().value())
        val initial = WordProgress(a, word.id, 0, 0, 0, null, meta)
        assertEquals(initial, local.progress(a, word.id).value())
        for (i in 1L..3L) {
            val previous = local.progress(a, word.id).value()
            val rating = ReviewRating.GOOD
            val result = SpacedRepetition.calculate(previous ?: initial, rating, at)
            val event = ReviewHistory(UUID(3, i), a, session.id, word.id, rating, result.xp, at, meta)
            val request = ReviewWrite(event, previous, result.progress)
            assertEquals(event, writes.commitReview(a, request).value())
            assertEquals(event, writes.commitReview(a, request).value())
            val stored = local.observeProgress(a, word.id).first().value()!!
            assertEquals(result.progress.nextReviewAt, stored.nextReviewAt)
            assertEquals(at.plusNanos(i), stored.meta.updatedAt)
        }
        assertTrue(local.due(a, word.language, at).value().isEmpty())
        assertEquals(3, local.history(a, session.id).value().size)
        assertEquals(30L, local.statistics.totalXp(a).first().value())
        assertEquals(0L, local.statistics.totalXp(b).first().value())
        assertEquals(30L, local.statistics.sessionXp(a, session.id).first().value())
        val day = at.atZone(zone).toLocalDate()
        assertEquals(3L, local.statistics.daily(a, day, zone).first().value().reviewCount)
        val finished = local.finish(a, session.id, at).value()
        assertEquals(at, finished.endedAt)
        assertEquals(finished, local.finish(a, session.id, at.plusSeconds(5)).value())
        local.softDelete(a, word.id).value()
        assertEquals(30L, local.statistics.totalXp(a).first().value())
    }

    @Test fun staleAcknowledgementCannotClearTombstone() = isolated { local, writes ->
        writes.saveWord(a, word).value()
        val sync = local.sync
        val kind = RecordKind.WORD
        local.softDelete(a, word.id).value()
        assertEquals(AppResult.Failure(SyncError.CONFLICT), sync.acknowledge(a, kind, word.id, at, false))
        assertEquals(AppResult.Failure(SyncError.CONFLICT), sync.acknowledge(b, kind, word.id, at.plusNanos(1), false))
        val pending = sync.batch(a, kind, SyncStatus.PENDING, 10).value().single() as SyncRow.WordRow
        assertNotNull(pending.value.meta.deletedAt)
        sync.acknowledge(a, kind, word.id, pending.value.meta.updatedAt, true).value()
        assertEquals(listOf(pending.copy(value = pending.value.copy(
            meta = pending.value.meta.copy(syncStatus = SyncStatus.CONFLICT)
        ))), sync.batch(a, kind, SyncStatus.CONFLICT, 10).value())
        assertTrue(sync.batch(b, kind, SyncStatus.CONFLICT, 10).value().isEmpty())
    }
}
