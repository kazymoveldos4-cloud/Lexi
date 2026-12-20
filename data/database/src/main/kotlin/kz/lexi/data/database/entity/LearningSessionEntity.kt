package kz.lexi.data.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import java.time.Instant
import java.util.UUID
import kz.lexi.core.model.Language

@Entity(
    tableName = "learning_sessions",
    primaryKeys = ["id"],
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["user_id", "id"], unique = true),
        Index(value = ["user_id", "sync_status", "updated_at"]),
    ],
)
data class LearningSessionEntity(
    @ColumnInfo(name = "id") val id: UUID,
    @ColumnInfo(name = "user_id") val userId: UUID,
    @ColumnInfo(name = "language") val language: Language,
    @ColumnInfo(name = "started_at") val startedAt: Instant,
    @ColumnInfo(name = "ended_at") val endedAt: Instant?,
    @Embedded val meta: RecordMetaColumns,
) {
    init {
        require(language in Language.studyLanguages)
        require(endedAt == null || endedAt >= startedAt)
    }
}
