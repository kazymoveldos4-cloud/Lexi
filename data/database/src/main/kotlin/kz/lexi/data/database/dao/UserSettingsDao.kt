package kz.lexi.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kz.lexi.core.model.Language
import kz.lexi.data.database.entity.UserSettingsEntity

@Dao
abstract class UserSettingsDao {
    @Query(
        """
        SELECT * FROM user_settings WHERE user_id = :userId AND deleted_at IS NULL
        """
    )
    abstract suspend fun getSettings(userId: UUID): UserSettingsEntity?

    @Query(
        """
        SELECT * FROM user_settings WHERE user_id = :userId AND deleted_at IS NULL
        """
    )
    abstract fun observeSettings(userId: UUID): Flow<UserSettingsEntity?>

    @Insert
    protected abstract suspend fun insertRow(row: UserSettingsEntity)

    suspend fun insert(userId: UUID, row: UserSettingsEntity) {
        require(row.userId == userId && row.meta.deletedAt == null)
        require(row.meta.syncStatus == kz.lexi.core.model.SyncStatus.PENDING)
        insertRow(row)
    }

    @Query(
        """
        UPDATE user_settings SET daily_review_goal = :goal, reminder_time = :reminder,
            translation_language = :language, zone_id = :zone, updated_at = :at, sync_status = 'PENDING'
        WHERE user_id = :userId AND deleted_at IS NULL AND updated_at < :at AND sync_status != 'CONFLICT' AND :goal > 0
        """
    )
    abstract suspend fun updateSettings(
        userId: UUID,
        goal: Int,
        reminder: LocalTime?,
        language: Language,
        zone: ZoneId,
        at: Instant,
    ): Int

    @Query(
        """
        UPDATE user_settings SET zone_id = :zone, updated_at = :at, sync_status = 'PENDING'
        WHERE user_id = :userId AND deleted_at IS NULL AND updated_at < :at AND sync_status != 'CONFLICT'
        """
    )
    abstract suspend fun updateZone(userId: UUID, zone: ZoneId, at: Instant): Int

    @Query(
        """
        UPDATE user_settings SET daily_review_goal = :goal, updated_at = :at, sync_status = 'PENDING'
        WHERE user_id = :userId AND deleted_at IS NULL AND updated_at < :at AND sync_status != 'CONFLICT' AND :goal > 0
        """
    )
    abstract suspend fun updateGoal(userId: UUID, goal: Int, at: Instant): Int

    @Query(
        """
        UPDATE user_settings SET reminder_time = :reminder, updated_at = :at, sync_status = 'PENDING'
        WHERE user_id = :userId AND deleted_at IS NULL AND updated_at < :at AND sync_status != 'CONFLICT'
        """
    )
    abstract suspend fun updateReminder(userId: UUID, reminder: LocalTime?, at: Instant): Int

    @Query(
        """
        UPDATE user_settings SET translation_language = :language, updated_at = :at, sync_status = 'PENDING'
        WHERE user_id = :userId AND deleted_at IS NULL AND updated_at < :at AND sync_status != 'CONFLICT'
        """
    )
    abstract suspend fun updateTranslationLanguage(userId: UUID, language: Language, at: Instant): Int

    @Query(
        """
        SELECT * FROM user_settings WHERE user_id = :userId AND sync_status = 'PENDING'
        """
    )
    abstract suspend fun pending(userId: UUID): UserSettingsEntity?

    @Query(
        """
        SELECT * FROM user_settings WHERE user_id = :userId AND sync_status = 'CONFLICT'
        """
    )
    abstract suspend fun conflicts(userId: UUID): UserSettingsEntity?

    @Query(
        """
        UPDATE user_settings SET sync_status = CASE WHEN :conflict THEN 'CONFLICT' ELSE 'SYNCED' END
        WHERE user_id = :userId AND sync_status = 'PENDING' AND updated_at = :expectedAt
        """
    )
    abstract suspend fun acknowledge(userId: UUID, expectedAt: Instant, conflict: Boolean): Int
}
