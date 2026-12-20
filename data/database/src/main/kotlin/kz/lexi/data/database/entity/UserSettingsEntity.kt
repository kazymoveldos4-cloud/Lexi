package kz.lexi.data.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kz.lexi.core.model.Language

@Entity(
    tableName = "user_settings",
    primaryKeys = ["user_id"],
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.RESTRICT,
        ),
    ],
)
data class UserSettingsEntity(
    @ColumnInfo(name = "user_id") val userId: UUID,
    @ColumnInfo(name = "zone_id") val zoneId: ZoneId,
    @ColumnInfo(name = "daily_review_goal") val dailyReviewGoal: Int,
    @ColumnInfo(name = "reminder_time") val reminderTime: LocalTime?,
    @ColumnInfo(name = "translation_language") val translationLanguage: Language = Language.KAZAKH,
    @Embedded val meta: RecordMetaColumns,
) {
    init {
        require(dailyReviewGoal > 0)
    }
}
