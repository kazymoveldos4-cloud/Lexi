package kz.lexi.data.database.transaction

import java.time.DateTimeException
import java.util.UUID
import kz.lexi.core.common.*
import kz.lexi.core.model.*

/** The three fields correspond one-to-one to ReviewWrite. */
data class ReviewChange(
    val history: ReviewHistory,
    val expected: WordProgress?,
    val updated: WordProgress,
)

internal fun ReviewHistory.matches(request: ReviewHistory): Boolean =
    meta.deletedAt == null && id == request.id && userId == request.userId &&
        wordId == request.wordId && sessionId == request.sessionId && rating == request.rating

internal fun ReviewChange.problem(owner: UUID): AppError? {
    val h = history
    val p = updated
    val old = expected
    if (h.userId != owner || p.userId != owner || (old != null && old.userId != owner)) {
        return AuthenticationError.FORBIDDEN
    }
    val at = h.reviewedAt
    if (old != null && (old.wordId != h.wordId || old.meta.deletedAt != null ||
            old.meta.syncStatus == SyncStatus.CONFLICT || !old.acceptsReviewAt(at) || p == old)) {
        return SyncError.CONFLICT
    }
    if (p.wordId != h.wordId || h.earnedXp != h.rating.awardXp ||
        h.meta != RecordMeta(at, at) || p.meta != RecordMeta(old?.meta?.createdAt ?: at, at)) {
        return SyncError.REJECTED
    }
    val correct = (old?.correctCount ?: 0).toLong()
    val incorrect = (old?.incorrectCount ?: 0).toLong()
    if (p.correctCount.toLong() != correct + (if (h.rating.isCorrect) 1 else 0) ||
        p.incorrectCount.toLong() != incorrect + (if (h.rating.isCorrect) 0 else 1)) {
        return SyncError.REJECTED
    }
    val interval = p.interval ?: return SyncError.REJECTED
    return try {
        if (p.nextReviewAt == at.plus(interval)) null else SyncError.REJECTED
    } catch (_: DateTimeException) {
        SyncError.REJECTED
    } catch (_: ArithmeticException) {
        SyncError.REJECTED
    }
}
