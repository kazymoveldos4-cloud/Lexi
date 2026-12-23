package kz.lexi.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kz.lexi.core.model.Language
import kz.lexi.data.database.entity.WordEntity
import kz.lexi.data.database.entity.WordProgressEntity

private const val DUE_COUNT_SQL = """
        SELECT COUNT(*) FROM words w LEFT JOIN word_progress p
          ON w.user_id = p.user_id AND w.id = p.word_id
        WHERE w.user_id = :userId AND w.active_key = 'active' AND w.deleted_at IS NULL
          AND w.language = :language AND p.deleted_at IS NULL
          AND (p.next_review_at IS NULL OR p.next_review_at <= :at)
        """

@Dao
abstract class WordProgressDao {
    @Insert
    protected abstract suspend fun insertRow(row: WordProgressEntity)

    internal suspend fun insert(userId: UUID, row: WordProgressEntity) {
        require(row.userId == userId && row.meta.deletedAt == null)
        require(row.meta.syncStatus == kz.lexi.core.model.SyncStatus.PENDING)
        insertRow(row)
    }

    @Query(
        """
        SELECT p.* FROM word_progress p JOIN words w ON w.user_id = p.user_id AND w.id = p.word_id
        WHERE p.user_id = :userId AND p.deleted_at IS NULL AND w.deleted_at IS NULL
          AND w.active_key = 'active' AND p.word_id = :wordId
        """
    )
    abstract suspend fun getProgress(userId: UUID, wordId: UUID): WordProgressEntity?

    @Query(
        """
        SELECT p.* FROM word_progress p JOIN words w ON w.user_id = p.user_id AND w.id = p.word_id
        WHERE p.user_id = :userId AND p.deleted_at IS NULL AND w.deleted_at IS NULL
          AND w.active_key = 'active' AND p.word_id = :wordId
        """
    )
    abstract fun observeProgress(userId: UUID, wordId: UUID): Flow<WordProgressEntity?>

    @Query(
        """
        SELECT p.* FROM word_progress p JOIN words w ON w.user_id = p.user_id AND w.id = p.word_id
        WHERE p.user_id = :userId AND p.deleted_at IS NULL AND w.deleted_at IS NULL
          AND w.active_key = 'active' ORDER BY p.word_id
        """
    )
    abstract fun observeActive(userId: UUID): Flow<List<WordProgressEntity>>

    @Query(
        """
        SELECT w.* FROM words w LEFT JOIN word_progress p
          ON w.user_id = p.user_id AND w.id = p.word_id
        WHERE w.user_id = :userId AND w.active_key = 'active' AND w.deleted_at IS NULL
          AND w.language = :language AND p.deleted_at IS NULL
          AND (p.next_review_at IS NULL OR p.next_review_at <= :at)
        ORDER BY p.next_review_at, w.id
        """
    )
    abstract suspend fun due(userId: UUID, language: Language, at: Instant): List<WordEntity>

    @Query(
        """
        SELECT w.* FROM words w LEFT JOIN word_progress p ON p.user_id = w.user_id AND p.word_id = w.id
        WHERE w.user_id = :owner AND w.active_key = 'active' AND w.deleted_at IS NULL
          AND w.language = :language AND p.deleted_at IS NULL AND p.next_review_at IS NULL
          AND COALESCE(p.correct_count, 0) = 0 AND COALESCE(p.incorrect_count, 0) = 0
        ORDER BY w.id
        """
    )
    abstract suspend fun newWords(owner: UUID, language: Language): List<WordEntity>

    @Query(DUE_COUNT_SQL)
    abstract suspend fun dueCount(userId: UUID, language: Language, at: Instant): Long

    @Query(DUE_COUNT_SQL)
    abstract fun observeDueCount(userId: UUID, language: Language, at: Instant): Flow<Long>

    @Query(
        """
        SELECT * FROM word_progress WHERE user_id = :userId AND word_id = :wordId
        """
    )
    protected abstract suspend fun snapshot(userId: UUID, wordId: UUID): WordProgressEntity?

    @Query(
        """
        UPDATE word_progress SET correct_count = :correct, incorrect_count = :incorrect,
            mastery_percent = :mastery, next_review_at = :next, interval = :interval, updated_at = :at, sync_status = 'PENDING'
        WHERE user_id = :userId AND deleted_at IS NULL AND word_id = :wordId AND updated_at = :expectedAt AND updated_at < :at AND sync_status != 'CONFLICT'
        """
    )
    protected abstract suspend fun writeProgress(
        userId: UUID,
        wordId: UUID,
        correct: Int,
        incorrect: Int,
        mastery: Int,
        next: Instant?,
        interval: Duration?,
        expectedAt: Instant,
        at: Instant,
    ): Int

    internal suspend fun stored(userId: UUID, wordId: UUID) = snapshot(userId, wordId)

    internal suspend fun updateIfCurrent(userId: UUID, expected: WordProgressEntity, row: WordProgressEntity): Int {
        require(row.userId == userId && expected.userId == userId && expected.wordId == row.wordId)
        require(expected.meta.createdAt == row.meta.createdAt && row.meta.deletedAt == null)
        // The caller must hold the Stage 2.5 transaction across snapshot and write.
        if (snapshot(userId, row.wordId) != expected) return 0
        return writeProgress(userId, row.wordId, row.correctCount, row.incorrectCount,
            row.masteryPercent, row.nextReviewAt, row.interval, expected.meta.updatedAt, row.meta.updatedAt)
    }

    @Query(
        """
        SELECT * FROM word_progress WHERE user_id = :userId AND sync_status = 'PENDING'
        ORDER BY updated_at, word_id LIMIT CASE WHEN :limit BETWEEN 1 AND 100 THEN :limit ELSE 0 END
        """
    )
    abstract suspend fun pending(userId: UUID, limit: Int): List<WordProgressEntity>

    @Query(
        """
        SELECT * FROM word_progress WHERE user_id = :userId AND sync_status = 'CONFLICT'
        ORDER BY updated_at, word_id LIMIT CASE WHEN :limit BETWEEN 1 AND 100 THEN :limit ELSE 0 END
        """
    )
    abstract suspend fun conflicts(userId: UUID, limit: Int): List<WordProgressEntity>

    @Query(
        """
        UPDATE word_progress SET sync_status = CASE WHEN :conflict THEN 'CONFLICT' ELSE 'SYNCED' END
        WHERE user_id = :userId AND word_id = :recordId AND sync_status = 'PENDING' AND updated_at = :expectedAt
        """
    )
    abstract suspend fun acknowledge(userId: UUID, recordId: UUID, expectedAt: Instant, conflict: Boolean): Int
}
