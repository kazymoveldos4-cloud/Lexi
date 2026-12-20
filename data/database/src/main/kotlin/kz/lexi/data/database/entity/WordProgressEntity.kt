package kz.lexi.data.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import java.time.Duration
import java.time.Instant
import java.util.UUID

@Entity(
    tableName = "word_progress",
    primaryKeys = ["user_id", "word_id"],
    foreignKeys = [
        ForeignKey(
            entity = WordEntity::class,
            parentColumns = ["user_id", "id"],
            childColumns = ["user_id", "word_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["user_id", "deleted_at", "next_review_at"]),
        Index(value = ["user_id", "sync_status", "updated_at"]),
    ],
)
data class WordProgressEntity(
    @ColumnInfo(name = "user_id") val userId: UUID,
    @ColumnInfo(name = "word_id") val wordId: UUID,
    @ColumnInfo(name = "correct_count") val correctCount: Int,
    @ColumnInfo(name = "incorrect_count") val incorrectCount: Int,
    @ColumnInfo(name = "mastery_percent") val masteryPercent: Int,
    @ColumnInfo(name = "next_review_at") val nextReviewAt: Instant?,
    @ColumnInfo(name = "interval") val interval: Duration? = null,
    @Embedded val meta: RecordMetaColumns,
) {
    init {
        require(correctCount >= 0 && incorrectCount >= 0)
        require(masteryPercent in 0..100 && (correctCount > 0 || masteryPercent == 0))
        require(nextReviewAt == null || nextReviewAt >= meta.createdAt)
        require(interval == null || (interval > Duration.ZERO && nextReviewAt != null))
    }
}
