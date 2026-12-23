package kz.lexi.data.repository

import java.time.Instant
import java.util.UUID
import kz.lexi.core.common.AppResult
import kz.lexi.core.model.ReviewHistory
import kz.lexi.core.model.Word
import kz.lexi.data.database.mapper.entity
import kz.lexi.data.database.transaction.DatabaseTransactions
import kz.lexi.data.database.transaction.ReviewChange
import kz.lexi.data.database.transaction.WordSave
import kz.lexi.domain.repository.ReviewWrite
import kz.lexi.domain.repository.SaveOutcome

/** Adapter for future repositories, after session verification. */
class LocalWrites(private val database: DatabaseTransactions) {
    suspend fun commitReview(owner: UUID, write: ReviewWrite): AppResult<ReviewHistory> =
        database.commitReview(owner, write.change())

    suspend fun saveWord(owner: UUID, word: Word, at: Instant = word.meta.updatedAt): AppResult<SaveOutcome> =
        database.saveWord(owner, word.entity(), at).map { it.outcome() }
}

internal fun ReviewWrite.change() = ReviewChange(history, expected, updated)

internal fun WordSave.outcome() = when (this) {
    WordSave.INSERTED -> SaveOutcome.INSERTED
    WordSave.UPDATED -> SaveOutcome.UPDATED
    WordSave.DUPLICATE -> SaveOutcome.DUPLICATE
}
