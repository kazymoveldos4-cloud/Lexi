package kz.lexi.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import java.time.Instant
import java.util.UUID
import kz.lexi.core.model.Language
import kz.lexi.data.database.entity.LearningSessionEntity

@Dao
abstract class LearningSessionDao {
    @Insert
    protected abstract suspend fun insertRow(row: LearningSessionEntity)

    suspend fun insert(userId: UUID, row: LearningSessionEntity) {
        require(row.userId == userId && row.meta.deletedAt == null)
        require(row.meta.syncStatus == kz.lexi.core.model.SyncStatus.PENDING)
        require(row.endedAt == null)
        insertRow(row)
    }

    @Query(
        """
        SELECT * FROM learning_sessions WHERE user_id = :userId AND deleted_at IS NULL AND id = :sessionId
        """
    )
    abstract suspend fun getSession(userId: UUID, sessionId: UUID): LearningSessionEntity?

    @Query(
        """
        SELECT * FROM learning_sessions WHERE user_id = :userId AND deleted_at IS NULL
          AND (:language IS NULL OR language = :language) AND ended_at IS NULL
        ORDER BY started_at DESC, id
        """
    )
    abstract suspend fun activeSessions(userId: UUID, language: Language?): List<LearningSessionEntity>

    // The classic lesson flow must not adopt or finish an exercise's learning session.
    @Query("""SELECT s.* FROM learning_sessions s WHERE s.user_id=:owner
        AND s.deleted_at IS NULL AND s.ended_at IS NULL
        AND NOT EXISTS (SELECT 1 FROM exercise_sessions e
            WHERE e.user_id=s.user_id AND e.learning_session_id=s.id)
        ORDER BY s.started_at DESC, s.id LIMIT 1""")
    abstract suspend fun classic(owner: UUID): LearningSessionEntity?

    @Query(
        """
        SELECT * FROM learning_sessions WHERE user_id = :userId AND deleted_at IS NULL
          AND (:language IS NULL OR language = :language) AND ended_at IS NOT NULL
        ORDER BY started_at DESC, id
        """
    )
    abstract suspend fun history(userId: UUID, language: Language?): List<LearningSessionEntity>

    @Query(
        """
        UPDATE learning_sessions SET ended_at = :at, updated_at = :revision, sync_status = 'PENDING'
        WHERE user_id = :userId AND deleted_at IS NULL AND id = :sessionId AND ended_at IS NULL
          AND started_at <= :at AND updated_at < :revision AND sync_status != 'CONFLICT'
          AND NOT EXISTS (SELECT 1 FROM review_history WHERE user_id = :userId
              AND session_id = :sessionId AND deleted_at IS NULL AND reviewed_at > :at)
        """
    )
    protected abstract suspend fun closeOnce(userId: UUID, sessionId: UUID, at: Instant, revision: Instant): Int

    @Transaction
    open suspend fun finish(userId: UUID, sessionId: UUID, at: Instant): LearningSessionEntity? {
        val session = getSession(userId, sessionId) ?: return null
        if (session.endedAt != null) return session
        if (at < session.startedAt) return null
        val stamp = kz.lexi.data.database.local.revision(session.meta.updatedAt, at) ?: return null
        closeOnce(userId, sessionId, at, stamp)
        return getSession(userId, sessionId)?.takeIf { it.endedAt != null }
    }

    @Query(
        """
        SELECT * FROM learning_sessions WHERE user_id = :userId AND sync_status = 'PENDING'
        ORDER BY updated_at, id LIMIT CASE WHEN :limit BETWEEN 1 AND 100 THEN :limit ELSE 0 END
        """
    )
    abstract suspend fun pending(userId: UUID, limit: Int): List<LearningSessionEntity>

    @Query(
        """
        SELECT * FROM learning_sessions WHERE user_id = :userId AND sync_status = 'CONFLICT'
        ORDER BY updated_at, id LIMIT CASE WHEN :limit BETWEEN 1 AND 100 THEN :limit ELSE 0 END
        """
    )
    abstract suspend fun conflicts(userId: UUID, limit: Int): List<LearningSessionEntity>

    @Query(
        """
        UPDATE learning_sessions SET sync_status = CASE WHEN :conflict THEN 'CONFLICT' ELSE 'SYNCED' END
        WHERE user_id = :userId AND id = :recordId AND sync_status = 'PENDING' AND updated_at = :expectedAt
        """
    )
    abstract suspend fun acknowledge(userId: UUID, recordId: UUID, expectedAt: Instant, conflict: Boolean): Int
}
