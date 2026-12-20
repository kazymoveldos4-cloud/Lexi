package kz.lexi.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kz.lexi.data.database.entity.UserProfileEntity

@Dao
abstract class UserProfileDao {
    @Query(
        """
        SELECT * FROM user_profiles WHERE user_id = :userId AND deleted_at IS NULL
        """
    )
    abstract suspend fun getProfile(userId: UUID): UserProfileEntity?

    @Query(
        """
        SELECT * FROM user_profiles WHERE user_id = :userId AND deleted_at IS NULL
        """
    )
    abstract fun observeProfile(userId: UUID): Flow<UserProfileEntity?>

    @Insert
    protected abstract suspend fun insertRow(row: UserProfileEntity)

    suspend fun insert(userId: UUID, row: UserProfileEntity) {
        require(row.userId == userId && row.meta.deletedAt == null)
        require(row.meta.syncStatus == kz.lexi.core.model.SyncStatus.PENDING)
        insertRow(row)
    }

    @Query(
        """
        UPDATE user_profiles SET display_name = :displayName, updated_at = :at, sync_status = 'PENDING'
        WHERE user_id = :userId AND deleted_at IS NULL AND updated_at < :at AND sync_status != 'CONFLICT'
        """
    )
    protected abstract suspend fun rename(userId: UUID, displayName: String, at: Instant): Int

    suspend fun updateProfile(userId: UUID, displayName: String, at: Instant): Int {
        require(displayName.isNotBlank())
        return rename(userId, displayName, at)
    }

    @Query(
        """
        SELECT * FROM user_profiles WHERE user_id = :userId AND sync_status = 'PENDING'
        """
    )
    abstract suspend fun pending(userId: UUID): UserProfileEntity?

    @Query(
        """
        SELECT * FROM user_profiles WHERE user_id = :userId AND sync_status = 'CONFLICT'
        """
    )
    abstract suspend fun conflicts(userId: UUID): UserProfileEntity?

    @Query(
        """
        UPDATE user_profiles SET sync_status = CASE WHEN :conflict THEN 'CONFLICT' ELSE 'SYNCED' END
        WHERE user_id = :userId AND sync_status = 'PENDING' AND updated_at = :expectedAt
        """
    )
    abstract suspend fun acknowledge(userId: UUID, expectedAt: Instant, conflict: Boolean): Int
}
