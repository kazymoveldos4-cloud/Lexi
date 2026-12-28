package kz.lexi.data.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import java.time.Instant
import java.util.UUID
import kz.lexi.core.model.ReviewRating

@Entity(
    tableName = "review_history",
    primaryKeys = ["id"],
    foreignKeys = [
        ForeignKey(
            entity = WordEntity::class,
            parentColumns = ["user_id", "id"],
            childColumns = ["user_id", "word_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = LearningSessionEntity::class,
            parentColumns = ["user_id", "id"],
            childColumns = ["user_id", "session_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["user_id", "id"], unique = true),
        Index(value = ["user_id", "word_id"]),
        Index(value = ["user_id", "session_id", "reviewed_at"]),
        Index(value = ["user_id", "deleted_at", "reviewed_at"]),
        Index(value = ["user_id", "sync_status", "updated_at"]),
    ],
)
data class ReviewHistoryEntity(
    @ColumnInfo(name = "id") val id: UUID,
    @ColumnInfo(name = "user_id") val userId: UUID,
    @ColumnInfo(name = "session_id") val sessionId: UUID,
    @ColumnInfo(name = "word_id") val wordId: UUID,
    @ColumnInfo(name = "rating") val rating: ReviewRating,
    @ColumnInfo(name = "earned_xp") val earnedXp: Int,
    @ColumnInfo(name = "reviewed_at") val reviewedAt: Instant,
    @Embedded val meta: RecordMetaColumns,
) {
    init {
        require(earnedXp >= 0)
    }
}
