package kz.lexi.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kz.lexi.data.database.entity.UserEntity

@Dao
abstract class UserDao {
    @Query(
        """
        SELECT * FROM users WHERE id = :userId AND deleted_at IS NULL
        """
    )
    abstract suspend fun getUser(userId: UUID): UserEntity?

    @Query(
        """
        SELECT * FROM users WHERE id = :userId AND deleted_at IS NULL
        """
    )
    abstract fun observeUser(userId: UUID): Flow<UserEntity?>

    @Insert
    protected abstract suspend fun insertRow(row: UserEntity)

    suspend fun insert(userId: UUID, row: UserEntity) {
        require(row.id == userId && row.meta.deletedAt == null)
        require(row.meta.syncStatus == kz.lexi.core.model.SyncStatus.PENDING)
        insertRow(row)
    }

    @Query(
        """
        UPDATE users SET updated_at = :at, sync_status = 'PENDING', deleted_at = :deletedAt
        WHERE id = :userId AND deleted_at IS NULL AND updated_at < :at AND sync_status != 'CONFLICT'
          AND (:deletedAt IS NULL OR :deletedAt BETWEEN created_at AND :at)
        """
    )
    abstract suspend fun updateMeta(userId: UUID, at: Instant, deletedAt: Instant?): Int

    @Query(
        """
        SELECT * FROM users WHERE id = :userId AND sync_status = 'PENDING'
        """
    )
    abstract suspend fun pending(userId: UUID): UserEntity?

    @Query(
        """
        SELECT * FROM users WHERE id = :userId AND sync_status = 'CONFLICT'
        """
    )
    abstract suspend fun conflicts(userId: UUID): UserEntity?

    @Query(
        """
        UPDATE users SET sync_status = CASE WHEN :conflict THEN 'CONFLICT' ELSE 'SYNCED' END
        WHERE id = :userId AND sync_status = 'PENDING' AND updated_at = :expectedAt
        """
    )
    abstract suspend fun acknowledge(userId: UUID, expectedAt: Instant, conflict: Boolean): Int
}
