package kz.lexi.data.database.dao

import androidx.room.*
import java.util.UUID
import kz.lexi.data.database.entity.*

@Dao
internal interface ExerciseDao {
    @Query("SELECT * FROM exercise_sessions WHERE user_id=:owner AND epoch=:epoch AND status='open' ORDER BY started_at DESC LIMIT 1")
    suspend fun active(owner: UUID, epoch: String): ExerciseSessionEntity?
    @Query("UPDATE exercise_questions SET draft=:value WHERE user_id=:owner AND id=:question AND status='open' AND session_id IN (SELECT id FROM exercise_sessions WHERE user_id=:owner AND epoch=:epoch AND status='open')")
    suspend fun draft(owner: UUID, epoch: String, question: UUID, value: String)
    @Query("""
        SELECT COALESCE(SUM(h.earned_xp),0) FROM exercise_questions q
        JOIN exercise_attempts a ON q.user_id=a.user_id AND q.id=a.question_id
        JOIN review_history h ON h.user_id=a.user_id AND h.id=a.review_id
        WHERE q.session_id=:id AND q.user_id=:owner AND h.deleted_at IS NULL
    """)
    suspend fun earnedXp(owner: UUID, id: UUID): Long
    @Insert suspend fun insert(row: ExerciseSessionEntity)
    @Insert suspend fun insertQuestions(rows: List<ExerciseQuestionEntity>)
    @Insert suspend fun insert(row: ExerciseAttemptEntity)
    @Query("SELECT * FROM exercise_sessions WHERE user_id=:owner AND id=:id AND epoch=:epoch")
    suspend fun session(owner: UUID, id: UUID, epoch: String): ExerciseSessionEntity?
    @Query("SELECT * FROM exercise_questions WHERE user_id=:owner AND session_id=:id ORDER BY position")
    suspend fun questions(owner: UUID, id: UUID): List<ExerciseQuestionEntity>
    @Query("SELECT a.* FROM exercise_attempts a JOIN exercise_questions q ON q.id=a.question_id AND q.user_id=a.user_id WHERE q.session_id=:id AND q.user_id=:owner ORDER BY q.position, a.ordinal")
    suspend fun attempts(owner: UUID, id: UUID): List<ExerciseAttemptEntity>
    @Query("UPDATE exercise_questions SET status=:status, draft=:draft WHERE id=:id AND user_id=:owner")
    suspend fun update(owner: UUID, id: UUID, status: String, draft: String)
    @Query("UPDATE exercise_sessions SET ended_at=:at, status='done' WHERE id=:id AND user_id=:owner")
    suspend fun finish(owner: UUID, id: UUID, at: Long)
}
