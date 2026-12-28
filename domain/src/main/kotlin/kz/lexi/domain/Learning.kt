package kz.lexi.domain

import java.time.*
import java.util.UUID
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.domain.repository.*

class GetDueWordsUseCase(private val learning: LearningRepository, private val clock: ClockProvider) {
    suspend operator fun invoke(userId: UUID, language: Language): AppResult<List<Word>> {
        if (language !in Language.studyLanguages) return invalid("language")
        return learning.due(userId, language, clock.now()).map { list ->
            list.filter { it.userId == userId && it.language == language && it.meta.deletedAt == null }
        }
    }
}

class StartLearningSessionUseCase(
    private val learning: LearningRepository,
    private val clock: ClockProvider,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(userId: UUID, language: Language): AppResult<LearningSession> {
        if (language !in Language.studyLanguages) return invalid("language")
        val now = clock.now()
        return learning.start(LearningSession(ids.nextId(), userId, language, now, null, RecordMeta(now, now)))
    }
}

class FinishLearningSessionUseCase(private val learning: LearningRepository, private val clock: ClockProvider) {
    suspend operator fun invoke(userId: UUID, sessionId: UUID) = learning.finish(userId, sessionId, clock.now())
}

data class ReviewDecision(val progress: WordProgress, val xp: Int)

object SpacedRepetition {
    private val cap = Duration.ofDays(365)

    fun nextInterval(previousInterval: Duration?, rating: ReviewRating): Duration {
        val base = when (rating) {
            ReviewRating.AGAIN -> Duration.ofMinutes(10)
            ReviewRating.HARD -> Duration.ofDays(1)
            ReviewRating.GOOD -> Duration.ofDays(3)
            ReviewRating.EASY -> Duration.ofDays(7)
        }
        val previous = previousInterval?.coerceAtMost(cap)
        return if (!rating.isCorrect || previous == null) base
            else maxOf(base, previous.multipliedBy(2)).coerceAtMost(cap)
    }

    fun calculate(current: WordProgress, rating: ReviewRating, at: Instant): ReviewDecision {
        require(current.meta.deletedAt == null && current.acceptsReviewAt(at))
        val interval = nextInterval(current.interval, rating)
        val change = when (rating) {
            ReviewRating.AGAIN -> -20
            ReviewRating.HARD -> 5
            ReviewRating.GOOD -> 10
            ReviewRating.EASY -> 15
        }
        val progress = current.copy(
            correctCount = if (rating.isCorrect) Math.incrementExact(current.correctCount) else current.correctCount,
            incorrectCount = if (rating.isCorrect) current.incorrectCount else Math.incrementExact(current.incorrectCount),
            masteryPercent = (current.masteryPercent + change).coerceIn(0, 100),
            nextReviewAt = at.plus(interval),
            meta = current.meta.copy(updatedAt = at, syncStatus = SyncStatus.PENDING),
            interval = interval,
        )
        return ReviewDecision(progress, rating.awardXp)
    }
}

class SubmitReviewUseCase(
    private val words: WordRepository,
    private val learning: LearningRepository,
    private val clock: ClockProvider,
    private val ids: IdGenerator,
) {
    /** Generate once per answer and retain across retries. */
    fun newEventId(): UUID = ids.nextId()

    suspend operator fun invoke(
        userId: UUID, sessionId: UUID, wordId: UUID, rating: ReviewRating, eventId: UUID,
    ): AppResult<ReviewHistory> {
        val conflict = AppResult.Failure(SyncError.CONFLICT)
        val forbidden = AppResult.Failure(AuthenticationError.FORBIDDEN)
        val missing = AppResult.Failure(NoResult)
        // A committed answer remains replayable even after session closure.
        when (val result = learning.event(userId, eventId)) {
            is AppResult.Failure -> return result
            is AppResult.Success -> result.value?.let {
                if (it.userId != userId) return forbidden
                if (it.id != eventId || it.sessionId != sessionId || it.wordId != wordId ||
                    it.rating != rating || it.meta.deletedAt != null) return conflict
                return AppResult.Success(it)
            }
        }
        val word = when (val result = words.word(userId, wordId)) {
            is AppResult.Failure -> return result
            is AppResult.Success -> result.value
        }
        if (word.userId != userId) return forbidden
        if (word.id != wordId || word.meta.deletedAt != null) return missing
        val session = when (val result = learning.session(userId, sessionId)) {
            is AppResult.Failure -> return result
            is AppResult.Success -> result.value
        }
        if (session.userId != userId) return forbidden
        if (session.id != sessionId || session.meta.deletedAt != null) return missing
        if (session.endedAt != null || session.language != word.language) return invalid("session")
        val previous = when (val result = learning.progress(userId, wordId)) {
            is AppResult.Failure -> return result
            is AppResult.Success -> result.value
        }
        val now = clock.now()
        val meta = RecordMeta(now, now)
        val current = previous ?: WordProgress(userId, wordId, 0, 0, 0, null, meta)
        if (current.userId != userId || current.wordId != wordId) return forbidden
        if (current.meta.deletedAt != null || current.meta.syncStatus == SyncStatus.CONFLICT ||
            !current.acceptsReviewAt(now) || now < session.startedAt || now < word.meta.createdAt) return conflict
        val count = if (rating.isCorrect) current.correctCount else current.incorrectCount
        if (count == Int.MAX_VALUE) return invalid("count", ValidationError.Reason.OUT_OF_RANGE)
        val decision = try {
            SpacedRepetition.calculate(current, rating, now)
        } catch (_: DateTimeException) {
            return invalid("nextReviewAt", ValidationError.Reason.OUT_OF_RANGE)
        }
        val history = ReviewHistory(eventId, userId, sessionId, wordId, rating, decision.xp, now, meta)
        return learning.commitReview(ReviewWrite(history, previous, decision.progress))
    }
}
