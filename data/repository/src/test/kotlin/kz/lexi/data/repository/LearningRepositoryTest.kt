package kz.lexi.data.repository

import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.network.remote.RemoteRow
import kz.lexi.domain.*
import kz.lexi.domain.repository.*
import org.junit.Assert.*
import org.junit.Test

class LearningRepositoryTest : RepositorySessionFixture() {
    private val clock = ClockProvider { at }
    private val en = Language.ENGLISH
    private val card = Word(UUID.randomUUID(), id, en, "Water", "Су", meta)
    private var visible = false
    private var session: LearningSession? = null
    private var progress: WordProgress? = null
    private val events = linkedMapOf<UUID, ReviewHistory>()
    private var reject = false
    private var remote: suspend () -> AppResult<RemoteRow<ReviewHistory>?> = { error("unexpected network") }

    private val words = OfflineWordRepository(scope,
        { _, _, _ -> error("unused") },
        { owner, key ->
            if (visible && owner == id && key == card.id) AppResult.Success(card) else AppResult.Failure(NoResult)
        },
        { _, _ -> error("unused") },
        { _, _, _ -> visible = false; AppResult.Success(Unit) },
        { _, _ -> error("unexpected network") },
    )

    private fun repository() = OfflineLearningRepository(scope,
        queue = { owner, language, time ->
            check(owner == id && language == en && time == at)
            AppResult.Success(if (visible) listOf(card) else emptyList())
        },
        fresh = { _, _ -> AppResult.Success(if (visible && progress == null) listOf(card) else emptyList()) },
        state = { _, _ -> AppResult.Success(progress) },
        open = { _, row -> AppResult.Success(row.also { session = it }) },
        current = { AppResult.Success(session?.takeIf { it.endedAt == null }) },
        past = { _, _ -> AppResult.Success(listOfNotNull(session?.takeIf { it.endedAt != null })) },
        find = { owner, key ->
            check(owner == id && key == session?.id)
            AppResult.Success(checkNotNull(session))
        },
        close = { owner, key, time ->
            check(owner == id && key == session?.id)
            AppResult.Success(checkNotNull(session).copy(endedAt = time).also { session = it })
        },
        answers = { _, _ -> AppResult.Success(events.values.toList()) },
        receipt = { _, key -> AppResult.Success(events[key]) },
        commit = { owner, write ->
            check(owner == id && write.expected == progress)
            if (reject) AppResult.Failure(SyncError.CONFLICT) else {
                check(events.put(write.history.id, write.history) == null)
                progress = write.updated
                AppResult.Success(write.history)
            }
        },
        remoteProgress = { _, _ -> error("unexpected network") },
        remoteSession = { _, _ -> error("unexpected network") },
        remoteEvent = { _, _ -> remote() },
    )

    private val learning = repository()
    private val submit = SubmitReviewUseCase(words, learning, clock, IdGenerator.RANDOM)
    private suspend fun begin(): LearningSession {
        visible = true
        return (StartLearningSessionUseCase(learning, clock, IdGenerator.RANDOM)(id, en) as AppResult.Success).value
    }

    @Test fun emptyQueueNewWordsAndResume() = runBlocking {
        login()
        val due = GetDueWordsUseCase(learning, clock)
        assertEquals(AppResult.Success(emptyList<Word>()), due(id, en))
        val started = begin()
        assertEquals(AppResult.Success(listOf(card)), due(id, en))
        assertEquals(due(id, en), learning.newWords(id, en))
        assertEquals(AppResult.Success(started), repository().active(id))
    }

    @Test fun offlineReviewReplayCompletionAndDeletion() = runBlocking {
        login()
        offline = true
        manager.maintain()
        check(manager.active.value!!.offline)
        val s = begin()
        for (rating in ReviewRating.entries) {
            val key = submit.newEventId()
            val first = submit(id, s.id, card.id, rating, key)
            assertEquals(AppResult.Success(events.getValue(key)), first)
            assertEquals(first, submit(id, s.id, card.id, rating, key))
            assertEquals(SyncStatus.PENDING, events.getValue(key).meta.syncStatus)
            assertEquals(SyncStatus.PENDING, progress!!.meta.syncStatus)
        }
        assertEquals(4, events.size)
        assertEquals(30, events.values.sumOf { it.earnedXp })
        assertEquals(30, progress!!.masteryPercent)
        assertEquals(AppResult.Success(s.copy(endedAt = at)), learning.finish(id, s.id, at))
        assertEquals(AppResult.Success(null), learning.active(id))
        assertTrue(submit(id, s.id, card.id, ReviewRating.EASY, submit.newEventId()) is AppResult.Failure)
        words.softDelete(id, card.id, at)
        assertEquals(AppResult.Success(events.values.toList()), learning.history(id, s.id))
        assertEquals(AppResult.Success(listOf(session)), learning.completed(id))
        assertEquals(AppResult.Success(emptyList<Word>()), learning.due(id, en, at))
    }

    @Test fun conflictHasNoReceiptOrXp() = runBlocking {
        login()
        reject = true
        val s = begin()
        assertEquals(AppResult.Failure(SyncError.CONFLICT), submit(id, s.id, card.id, ReviewRating.GOOD, submit.newEventId()))
        assertTrue(events.isEmpty())
        assertNull(progress)
    }

    @Test fun ownershipAndExpiryBlockWrites() = runBlocking {
        login()
        val s = begin()
        val denied = AppResult.Failure(AuthenticationError.UNAUTHORIZED)
        assertEquals(denied, learning.finish(other, s.id, at))
        val history = ReviewHistory(UUID.randomUUID(), id, s.id, card.id, ReviewRating.GOOD, 10, at, meta)
        val foreign = WordProgress(other, card.id, 1, 0, 10, null, meta)
        assertEquals(AppResult.Failure(AuthenticationError.FORBIDDEN),
            learning.commitReview(ReviewWrite(history, null, foreign)))
        elapsed = 86_400_000
        assertEquals(denied, learning.finish(id, s.id, at))
        assertEquals(s, session)
    }

    @Test fun staleRemoteReceiptIsDiscardedAndCancellationPropagates() = runBlocking {
        login()
        val s = begin()
        val key = submit.newEventId()
        remote = { throw CancellationException() }
        assertTrue(runCatching { learning.fetchRemoteEvent(id, key) }.exceptionOrNull() is CancellationException)
        remote = {
            login(other)
            val row = ReviewHistory(key, id, s.id, card.id, ReviewRating.GOOD, 10, at, meta)
            AppResult.Success(RemoteRow(row, 1, meta))
        }
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), learning.fetchRemoteEvent(id, key))
        assertTrue(events.isEmpty())
    }
}
