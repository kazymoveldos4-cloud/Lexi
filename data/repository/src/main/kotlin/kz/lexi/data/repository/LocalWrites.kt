package kz.lexi.data.repository

import java.util.UUID
import kz.lexi.core.common.AppResult
import kz.lexi.core.model.ReviewHistory
import kz.lexi.data.database.entity.WordEntity
import kz.lexi.data.database.transaction.DatabaseTransactions
import kz.lexi.data.database.transaction.ReviewChange
import kz.lexi.data.database.transaction.WordSave
import kz.lexi.domain.repository.ReviewWrite
import kz.lexi.domain.repository.SaveOutcome

/** Adapter for future repositories, after session verification. */
internal class LocalWrites(private val database: DatabaseTransactions) {
    suspend fun commitReview(owner: UUID, write: ReviewWrite): AppResult<ReviewHistory> =
        database.commitReview(owner, ReviewChange(write.history, write.expected, write.updated))

    suspend fun saveWord(owner: UUID, row: WordEntity): AppResult<SaveOutcome> =
        database.saveWord(owner, row).map {
            when (it) {
                WordSave.INSERTED -> SaveOutcome.INSERTED
                WordSave.UPDATED -> SaveOutcome.UPDATED
                WordSave.DUPLICATE -> SaveOutcome.DUPLICATE
            }
        }
}
