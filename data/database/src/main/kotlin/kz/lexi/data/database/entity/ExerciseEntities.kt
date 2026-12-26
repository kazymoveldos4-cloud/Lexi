package kz.lexi.data.database.entity

import androidx.room.*
import java.util.UUID

@Entity(
    tableName = "exercise_sessions",
    foreignKeys = [
        ForeignKey(entity = UserEntity::class, parentColumns = ["id"], childColumns = ["user_id"]),
        ForeignKey(entity = LearningSessionEntity::class, parentColumns = ["user_id", "id"], childColumns = ["user_id", "learning_session_id"]),
    ],
    indices = [
        Index(value = ["user_id", "id"], unique = true),
        Index(value = ["user_id", "learning_session_id"]),
        Index(value = ["user_id", "epoch", "status"]),
    ],
)
data class ExerciseSessionEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: UUID,
    @ColumnInfo(name = "user_id") val userId: UUID,
    @ColumnInfo(name = "epoch") val epoch: String,
    @ColumnInfo(name = "language") val language: String,
    @ColumnInfo(name = "catalog_version") val catalogVersion: Int,
    @ColumnInfo(name = "lesson_id") val lessonId: String?,
    @ColumnInfo(name = "learning_session_id") val learningSessionId: UUID?,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "ended_at") val endedAt: Long?,
    @ColumnInfo(name = "status") val status: String,
)

@Entity(
    tableName = "exercise_questions",
    foreignKeys = [
        ForeignKey(entity = ExerciseSessionEntity::class, parentColumns = ["user_id", "id"], childColumns = ["user_id", "session_id"]),
        ForeignKey(entity = WordEntity::class, parentColumns = ["user_id", "id"], childColumns = ["user_id", "word_id"]),
    ],
    indices = [
        Index(value = ["user_id", "id"], unique = true),
        Index(value = ["user_id", "session_id", "position"], unique = true),
        Index(value = ["user_id", "word_id"]),
    ],
)
data class ExerciseQuestionEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: UUID,
    @ColumnInfo(name = "user_id") val userId: UUID,
    @ColumnInfo(name = "session_id") val sessionId: UUID,
    @ColumnInfo(name = "position") val position: Int,
    @ColumnInfo(name = "word_id") val wordId: UUID,
    @ColumnInfo(name = "mode") val mode: String,
    @ColumnInfo(name = "prompt") val prompt: String,
    @ColumnInfo(name = "expected") val expected: String,
    @ColumnInfo(name = "choices") val choices: String,
    @ColumnInfo(name = "mask") val mask: String,
    @ColumnInfo(name = "draft") val draft: String,
    @ColumnInfo(name = "status") val status: String,
)

@Entity(
    tableName = "exercise_attempts",
    foreignKeys = [
        ForeignKey(entity = ExerciseQuestionEntity::class, parentColumns = ["user_id", "id"], childColumns = ["user_id", "question_id"]),
        ForeignKey(entity = ReviewHistoryEntity::class, parentColumns = ["user_id", "id"], childColumns = ["user_id", "review_id"]),
    ],
    indices = [
        Index(value = ["user_id", "question_id", "ordinal"], unique = true),
        Index(value = ["review_id"], unique = true),
        Index(value = ["user_id", "review_id"]),
        Index(value = ["user_id", "attempted_at"]),
    ],
)
data class ExerciseAttemptEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: UUID,
    @ColumnInfo(name = "user_id") val userId: UUID,
    @ColumnInfo(name = "question_id") val questionId: UUID,
    @ColumnInfo(name = "ordinal") val ordinal: Int,
    @ColumnInfo(name = "input") val input: String,
    @ColumnInfo(name = "expected") val expected: String,
    @ColumnInfo(name = "correct") val correct: Boolean,
    @ColumnInfo(name = "attempted_at") val attemptedAt: Long,
    @ColumnInfo(name = "review_id") val reviewId: UUID?,
)
