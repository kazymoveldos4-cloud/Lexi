package kz.lexi.data.database.mapper

import kz.lexi.core.model.RecordMeta
import kz.lexi.core.model.ReviewHistory
import kz.lexi.core.model.WordProgress
import kz.lexi.data.database.entity.RecordMetaColumns
import kz.lexi.data.database.entity.ReviewHistoryEntity
import kz.lexi.data.database.entity.WordProgressEntity

internal fun RecordMeta.columns() = RecordMetaColumns(createdAt, updatedAt, deletedAt, syncStatus)
internal fun RecordMetaColumns.model() = RecordMeta(createdAt, updatedAt, deletedAt, syncStatus)

internal fun ReviewHistory.entity() = ReviewHistoryEntity(
    id, userId, sessionId, wordId, rating, earnedXp, reviewedAt, meta.columns(),
)
internal fun ReviewHistoryEntity.model() = ReviewHistory(
    id, userId, sessionId, wordId, rating, earnedXp, reviewedAt, meta.model(),
)

internal fun WordProgress.entity() = WordProgressEntity(
    userId, wordId, correctCount, incorrectCount, masteryPercent, nextReviewAt,
    interval = interval, meta = meta.columns(),
)
internal fun WordProgressEntity.model() = WordProgress(
    userId, wordId, correctCount, incorrectCount, masteryPercent, nextReviewAt,
    meta = meta.model(), interval = interval,
)
