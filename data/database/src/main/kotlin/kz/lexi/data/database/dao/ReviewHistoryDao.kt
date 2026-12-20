package kz.lexi.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kz.lexi.data.database.entity.ReviewHistoryEntity

@Dao
abstract class ReviewHistoryDao {
    @Insert
    protected abstract suspend fun insertRow(row: ReviewHistoryEntity)

    internal suspend fun insert(userId: UUID, row: ReviewHistoryEntity) {
        require(row.userId == userId && row.meta.deletedAt == null)
        require(row.meta.syncStatus == kz.lexi.core.model.SyncStatus.PENDING)
        insertRow(row)
    }

    @Query(
        """
        SELECT * FROM review_history WHERE user_id = :userId AND id = :eventId
        """
    )
    abstract suspend fun event(userId: UUID, eventId: UUID): ReviewHistoryEntity?

    @Query(
        """
        SELECT * FROM review_history WHERE user_id = :userId AND deleted_at IS NULL
          AND word_id = :wordId ORDER BY reviewed_at, id
        """
    )
    abstract suspend fun forWord(userId: UUID, wordId: UUID): List<ReviewHistoryEntity>

    @Query(
        """
        SELECT * FROM review_history WHERE user_id = :userId AND deleted_at IS NULL
          AND session_id = :sessionId ORDER BY reviewed_at, id
        """
    )
    abstract suspend fun forSession(userId: UUID, sessionId: UUID): List<ReviewHistoryEntity>

    @Query(
        """
        SELECT * FROM review_history WHERE user_id = :userId AND deleted_at IS NULL
          AND reviewed_at >= :startInclusive AND reviewed_at < :endExclusive ORDER BY reviewed_at, id
        """
    )
    abstract suspend fun period(userId: UUID, startInclusive: Instant, endExclusive: Instant): List<ReviewHistoryEntity>

    @Query(
        """
        SELECT * FROM review_history WHERE user_id = :userId AND deleted_at IS NULL
          AND reviewed_at >= :startInclusive AND reviewed_at < :endExclusive ORDER BY reviewed_at, id
        """
    )
    abstract fun observePeriod(userId: UUID, startInclusive: Instant, endExclusive: Instant): Flow<List<ReviewHistoryEntity>>

    @Query(
        """
        SELECT * FROM review_history WHERE user_id = :userId AND sync_status = 'PENDING'
        ORDER BY updated_at, id LIMIT CASE WHEN :limit BETWEEN 1 AND 100 THEN :limit ELSE 0 END
        """
    )
    abstract suspend fun pending(userId: UUID, limit: Int): List<ReviewHistoryEntity>

    @Query(
        """
        SELECT * FROM review_history WHERE user_id = :userId AND sync_status = 'CONFLICT'
        ORDER BY updated_at, id LIMIT CASE WHEN :limit BETWEEN 1 AND 100 THEN :limit ELSE 0 END
        """
    )
    abstract suspend fun conflicts(userId: UUID, limit: Int): List<ReviewHistoryEntity>

    @Query(
        """
        UPDATE review_history SET sync_status = CASE WHEN :conflict THEN 'CONFLICT' ELSE 'SYNCED' END
        WHERE user_id = :userId AND id = :recordId AND sync_status = 'PENDING' AND updated_at = :expectedAt
        """
    )
    abstract suspend fun acknowledge(userId: UUID, recordId: UUID, expectedAt: Instant, conflict: Boolean): Int
}
