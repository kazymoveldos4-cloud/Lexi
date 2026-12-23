package kz.lexi.domain

import java.time.*
import java.util.UUID
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.domain.repository.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test

private val now = Instant.parse("2026-12-17T12:00:00Z")
private val meta = RecordMeta(now, now)
private val owner = UUID.randomUUID()
private val card = Word(UUID.randomUUID(), owner, Language.ENGLISH, "sun", "күн", meta)
private val initial = WordProgress(owner, card.id, 0, 0, 0, null, meta)

private class Fake : LearningRepository, WordRepository {
    var word = card
    var session = LearningSession(UUID.randomUUID(), owner, card.language, now, null, meta)
    var progress: WordProgress? = null
    val events = mutableMapOf<UUID, ReviewHistory>()
    var writes = 0
    var race = false

    override suspend fun commitReview(write: ReviewWrite): AppResult<ReviewHistory> {
        writes++
        val event = write.history
        events[event.id]?.let {
            return if (it.userId == event.userId && it.wordId == event.wordId &&
                it.sessionId == event.sessionId && it.rating == event.rating) AppResult.Success(it)
            else AppResult.Failure(SyncError.CONFLICT)
        }
        if (race || write.expected != progress) return AppResult.Failure(SyncError.CONFLICT)
        progress = write.updated
        events[event.id] = event
        return AppResult.Success(event)
    }

    override suspend fun event(userId: UUID, eventId: UUID) = AppResult.Success(events[eventId])
    override suspend fun progress(userId: UUID, wordId: UUID) = AppResult.Success(progress)
    override suspend fun session(userId: UUID, sessionId: UUID) = AppResult.Success(session)
    override suspend fun active(userId: UUID) = AppResult.Success(session.takeIf { it.endedAt == null })
    override suspend fun completed(userId: UUID, language: Language?) =
        AppResult.Success(listOfNotNull(session.takeIf { it.endedAt != null }))
    override suspend fun newWords(userId: UUID, language: Language) = AppResult.Success(listOf(word))
    override suspend fun fetchRemoteProgress(userId: UUID, wordId: UUID) = error("Unexpected network access")
    override suspend fun fetchRemoteSession(userId: UUID, sessionId: UUID) = error("Unexpected network access")
    override suspend fun fetchRemoteEvent(userId: UUID, eventId: UUID) = error("Unexpected network access")
    override suspend fun fetchRemoteWord(userId: UUID, wordId: UUID) = error("Unexpected network access")
    override suspend fun word(userId: UUID, wordId: UUID) = AppResult.Success(word)
    override suspend fun due(userId: UUID, language: Language, at: Instant) = AppResult.Success(listOf(word))
    override suspend fun history(userId: UUID, sessionId: UUID) = AppResult.Success(events.values.toList())
    override suspend fun start(session: LearningSession) = AppResult.Success(session.also { this.session = it })
    override suspend fun finish(userId: UUID, sessionId: UUID, at: Instant): AppResult<LearningSession> {
        if (session.userId != userId || session.id != sessionId) return AppResult.Failure(NoResult)
        session = session.copy(endedAt = at)
        return AppResult.Success(session)
    }
    override fun observeWords(userId: UUID, language: Language?, query: String) = flowOf(listOf(word))
    override suspend fun save(userId: UUID, word: Word): AppResult<SaveOutcome> {
        if (word.id != this.word.id && word.text == this.word.text) return AppResult.Success(SaveOutcome.DUPLICATE)
        this.word = word
        return AppResult.Success(SaveOutcome.UPDATED)
    }
    override suspend fun softDelete(userId: UUID, wordId: UUID, at: Instant): AppResult<Unit> {
        word = word.copy(meta = meta.copy(deletedAt = at))
        return AppResult.Success(Unit)
    }
}

class DomainTest {
    private val fake = Fake()
    private val clock = ClockProvider { now }
    private val submit = SubmitReviewUseCase(fake, fake, clock, IdGenerator.RANDOM)
    private val eventId = submit.newEventId()

    @Test fun impossibleScheduleIsRejectedBeforeCommit() = runBlocking {
        val useCase = SubmitReviewUseCase(fake, fake, ClockProvider { Instant.MAX }, IdGenerator.RANDOM)
        val result = useCase(owner, fake.session.id, card.id, ReviewRating.GOOD, eventId)
        assertEquals(invalid("nextReviewAt", ValidationError.Reason.OUT_OF_RANGE), result)
        assertEquals(0, fake.writes)
    }

    @Test fun technicalRevisionDoesNotDelayAnotherAnswer() = runBlocking {
        val prior = SpacedRepetition.calculate(initial, ReviewRating.GOOD, now).progress
        fake.progress = prior.copy(meta = meta.copy(updatedAt = now.plusNanos(1)))
        val receipt = (answer() as AppResult.Success).value
        assertEquals(now, receipt.reviewedAt)
        assertEquals(now.plus(Duration.ofDays(6)), fake.progress!!.nextReviewAt)
        assertFalse(prior.copy(nextReviewAt = prior.nextReviewAt!!.plusNanos(1),
            meta = meta.copy(updatedAt = now.plusNanos(1))).acceptsReviewAt(now))
    }

    private suspend fun answer(rating: ReviewRating = ReviewRating.GOOD, id: UUID = eventId) =
        submit(owner, fake.session.id, card.id, rating, id)

    @Test fun readFailureCannotBeMistakenForNewProgress() = runBlocking {
        val broken = object : LearningRepository by fake {
            override suspend fun progress(userId: UUID, wordId: UUID) =
                AppResult.Failure(StorageError.READ)
        }
        val useCase = SubmitReviewUseCase(fake, broken, clock, IdGenerator.RANDOM)
        val result = useCase(owner, fake.session.id, card.id, ReviewRating.GOOD, eventId)
        assertEquals(AppResult.Failure(StorageError.READ), result)
        assertEquals(0, fake.writes)
    }

    @Test fun retryAfterLostAcknowledgementUsesSameReceipt() = runBlocking {
        val interrupted = object : LearningRepository by fake {
            override suspend fun commitReview(write: ReviewWrite): AppResult<ReviewHistory> {
                fake.commitReview(write)
                throw CancellationException()
            }
        }
        val useCase = SubmitReviewUseCase(fake, interrupted, clock, IdGenerator.RANDOM)
        try {
            useCase(owner, fake.session.id, card.id, ReviewRating.GOOD, eventId)
            fail("Cancellation swallowed")
        } catch (_: CancellationException) {
            // The write reached the repository before the caller lost its response.
        }
        assertEquals(AppResult.Success(fake.events.getValue(eventId)), answer())
        assertEquals(1, fake.writes)
        assertEquals(1, fake.progress!!.correctCount)
        assertEquals(10, fake.events.values.sumOf { it.earnedXp })
    }

    @Test fun deletedEventCannotBeReplayedForXp() = runBlocking {
        answer()
        fake.events[eventId] = fake.events.getValue(eventId).copy(meta = meta.copy(deletedAt = now))
        assertEquals(AppResult.Failure(SyncError.CONFLICT), answer())
        assertEquals(1, fake.writes)
    }

    @Test fun conflictOrCounterOverflowStopsBeforeWrite() = runBlocking {
        fake.progress = initial.copy(meta = meta.copy(syncStatus = SyncStatus.CONFLICT))
        assertEquals(AppResult.Failure(SyncError.CONFLICT), answer())
        fake.progress = initial.copy(correctCount = Int.MAX_VALUE)
        assertEquals(AppResult.Failure(ValidationError("count", ValidationError.Reason.OUT_OF_RANGE)), answer())
        assertEquals(0, fake.writes)
    }

    @Test fun downgradeAtCapResetsIntervalAndReducesMastery() {
        val capped = initial.copy(correctCount = 50, masteryPercent = 100,
            interval = Duration.ofDays(365), nextReviewAt = now)
        val (progress, xp) = SpacedRepetition.calculate(capped, ReviewRating.AGAIN, now)
        assertEquals(80, progress.masteryPercent)
        assertEquals(now.plusSeconds(600), progress.nextReviewAt)
        assertEquals(0, xp)
        assertEquals(50, progress.correctCount)
    }

    @Test fun firstRatingsSetExactIntervalsAndRewards() {
        val intervals = listOf(Duration.ofMinutes(10), Duration.ofDays(1), Duration.ofDays(3), Duration.ofDays(7))
        ReviewRating.entries.forEachIndexed { index, rating ->
            val (p, xp) = SpacedRepetition.calculate(initial, rating, now)
            assertEquals(intervals[index], p.interval)
            assertEquals(now.plus(intervals[index]), p.nextReviewAt)
            assertEquals(index * 5, xp)
            assertEquals(if (index == 0) 1 else 0, p.incorrectCount)
            assertEquals(if (index == 0) 0 else 1, p.correctCount)
        }
    }

    @Test fun intervalAndMasterySaturate() {
        var p = initial
        repeat(20) {
            p = SpacedRepetition.calculate(p, ReviewRating.EASY, p.nextReviewAt ?: now).progress
            if (it == 1) assertEquals(Duration.ofDays(14), p.interval)
        }
        assertEquals(100, p.masteryPercent)
        assertEquals(Duration.ofDays(365), p.interval)
        assertEquals(20, p.correctCount)
    }

    @Test fun mistakeResetsScheduleWithoutLosingHistory() {
        val first = SpacedRepetition.calculate(initial, ReviewRating.EASY, now).progress
        val missed = SpacedRepetition.calculate(first, ReviewRating.AGAIN, now).progress
        assertEquals(0, missed.masteryPercent)
        assertEquals(Duration.ofMinutes(10), missed.interval)
        val next = SpacedRepetition.calculate(missed, ReviewRating.HARD, now).progress
        assertEquals(Duration.ofDays(1), next.interval)
        assertEquals(2, next.correctCount)
        assertEquals(1, next.incorrectCount)
    }

    @Test fun atomicCommandCarriesBothChanges() = runBlocking {
        assertTrue(answer() is AppResult.Success)
        assertEquals(1, fake.writes)
        assertEquals(10, fake.events.getValue(eventId).earnedXp)
        assertEquals(1, fake.progress!!.correctCount)
        answer(ReviewRating.HARD, submit.newEventId())
        assertEquals(2, fake.progress!!.correctCount)
        assertEquals(Duration.ofDays(6), fake.progress!!.interval)
    }

    @Test fun retryAfterClosingReturnsOriginalReceipt() = runBlocking {
        val receipt = answer()
        FinishLearningSessionUseCase(fake, clock)(owner, fake.session.id)
        assertEquals(receipt, answer())
        assertEquals(1, fake.writes)
        assertEquals(10, fake.events.values.sumOf { it.earnedXp })
    }

    @Test fun keyReuseWithDifferentRatingFails() = runBlocking {
        answer()
        assertEquals(AppResult.Failure(SyncError.CONFLICT), answer(ReviewRating.EASY))
        assertEquals(1, fake.writes)
    }

    @Test fun staleWriteDoesNotAwardXp() = runBlocking {
        fake.race = true
        assertEquals(AppResult.Failure(SyncError.CONFLICT), answer())
        assertNull(fake.progress)
        assertTrue(fake.events.isEmpty())
    }

    @Test fun rejectsCrossAccountRecords() = runBlocking {
        val other = UUID.randomUUID()
        val denied = AppResult.Failure(AuthenticationError.FORBIDDEN)
        fake.word = card.copy(userId = other)
        assertEquals(denied, answer())
        fake.word = card
        fake.session = fake.session.copy(userId = other)
        assertEquals(denied, answer())
        fake.session = fake.session.copy(userId = owner)
        fake.progress = initial.copy(userId = other)
        assertEquals(denied, answer())
        assertEquals(0, fake.writes)
    }

    @Test fun deletedWordsDisappearAndCannotBeReviewed() = runBlocking {
        DeleteWordUseCase(fake, clock)(owner, card.id)
        assertTrue(ObserveWordsUseCase(fake)(owner).first().isEmpty())
        assertEquals(AppResult.Failure(NoResult), answer())
        assertEquals(0, fake.writes)
    }

    @Test fun closedAndWrongLanguageSessionsRejectNewAnswers() = runBlocking {
        fake.session = fake.session.copy(language = Language.FRENCH)
        assertTrue(answer() is AppResult.Failure)
        val id = UUID.randomUUID()
        StartLearningSessionUseCase(fake, clock, IdGenerator { id })(owner, card.language)
        FinishLearningSessionUseCase(fake, clock)(owner, id)
        assertEquals(now, fake.session.endedAt)
        assertTrue(answer() is AppResult.Failure)
        assertEquals(0, fake.writes)
    }

    @Test fun saveNormalizesBeforeDuplicateCheck() = runBlocking {
        val duplicate = card.copy(id = UUID.randomUUID(), text = " sun ")
        assertEquals(AppResult.Success(SaveOutcome.DUPLICATE), SaveWordUseCase(fake, clock)(owner, duplicate))
    }

    private val search = SearchDictionaryUseCase(object : DictionaryRepository {
        override suspend fun lookup(query: String, language: Language, target: Language): AppResult<List<DictionaryEntry>> =
            when (query) {
                "cancel" -> throw CancellationException()
                "offline" -> AppResult.Failure(NetworkError.Offline)
                "empty" -> AppResult.Success(emptyList())
                else -> error("Unexpected lookup")
            }
    })

    @Test fun rejectsInvalidQueryBeforeNetwork() = runBlocking {
        assertTrue(search(" ", card.language) is AppResult.Failure)
        assertTrue(search("sun", card.language, card.language) is AppResult.Failure)
    }

    @Test fun distinguishesEmptyFromOffline() = runBlocking {
        assertEquals(AppResult.Failure(NoResult), search(" empty ", card.language))
        assertEquals(AppResult.Failure(NetworkError.Offline), search("offline", card.language))
    }

    @Test(expected = CancellationException::class)
    fun cancellationPropagates() {
        runBlocking { search("cancel", card.language) }
    }
}
