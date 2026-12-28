package kz.lexi.data.database.dao

import androidx.room.*
import java.util.UUID
import kz.lexi.data.database.entity.*

data class AttemptFact(
    val word: UUID, val source: String, val translation: String, val language: String,
    val mode: String, val input: String, val expected: String, val time: Long,
    val correct: Boolean, val ordinal: Int, val due: java.time.Instant?, val mastery: Int,
    val question: UUID, val session: UUID, val removed: Boolean
)

data class AwardReview(val reviewedAt: java.time.Instant, val xp: Int)
data class AwardWord(val id: UUID, val language: String, val source: String, val removed: Boolean, val target: String)

@Dao
internal interface ExerciseDao {
    @Query("SELECT reviewed_at AS reviewedAt, earned_xp AS xp FROM review_history WHERE user_id=:owner AND deleted_at IS NULL")
    fun reviews(owner: UUID): kotlinx.coroutines.flow.Flow<List<AwardReview>>

    @Query("SELECT id, language, normalized_text AS source, deleted_at IS NOT NULL AS removed, translation_language AS target FROM words WHERE user_id=:owner")
    fun words(owner: UUID): kotlinx.coroutines.flow.Flow<List<AwardWord>>

    @Query("""
        SELECT q.word_id AS word, w.text AS source, w.translation, w.language, q.mode,
               a.input, a.expected, a.attempted_at AS time, a.correct, a.ordinal,
               p.next_review_at AS due, COALESCE(p.mastery_percent,0) AS mastery,
               q.id AS question, q.session_id AS session, w.deleted_at IS NOT NULL AS removed
        FROM exercise_attempts a
        JOIN exercise_questions q ON q.user_id=a.user_id AND q.id=a.question_id
        JOIN words w ON w.user_id=q.user_id AND w.id=q.word_id
        LEFT JOIN word_progress p ON p.user_id=w.user_id AND p.word_id=w.id AND p.deleted_at IS NULL
        WHERE a.user_id=:owner ORDER BY a.attempted_at,a.rowid
    """)
    fun facts(owner: UUID): kotlinx.coroutines.flow.Flow<List<AttemptFact>>

    @Query("UPDATE exercise_questions SET mode=:mode WHERE user_id=:owner AND id=:id")
    suspend fun markMode(owner: UUID, id: UUID, mode: String)

    // Position zero retains the original mode, optionally suffixed with /audio or /text.
    @Query("""
        SELECT s.* FROM exercise_sessions s
        JOIN exercise_questions q ON q.user_id=s.user_id AND q.session_id=s.id AND q.position=0
        WHERE s.user_id=:owner AND s.epoch=:epoch AND s.status='open'
          AND s.language=:language AND s.lesson_id IS :lesson
          AND (s.learning_session_id IS NOT NULL) = :graded
          AND (q.mode=:mode OR q.mode=:mode || '/audio' OR q.mode=:mode || '/text')
        ORDER BY s.started_at DESC, s.id LIMIT 1
    """)
    suspend fun active(owner: UUID, epoch: String, language: String, mode: String,
        lesson: String?, graded: Boolean): ExerciseSessionEntity?

    @Query("""SELECT * FROM exercise_sessions WHERE user_id=:owner AND epoch=:epoch
        AND status='open' AND language=:language AND lesson_id='notebook'
        AND learning_session_id IS NULL ORDER BY started_at DESC, id""")
    suspend fun notebooks(owner: UUID, epoch: String, language: String): List<ExerciseSessionEntity>

    @Query("UPDATE exercise_questions SET draft=:value WHERE user_id=:owner AND id=:question AND status='open' AND session_id IN (SELECT id FROM exercise_sessions WHERE user_id=:owner AND epoch=:epoch AND status='open')")
    suspend fun draft(owner: UUID, epoch: String, question: UUID, value: String)
    @Query("""
        SELECT COALESCE(SUM(h.earned_xp),0) FROM exercise_questions q
        JOIN exercise_attempts a ON q.user_id=a.user_id AND q.id=a.question_id
        JOIN review_history h ON h.user_id=a.user_id AND h.id=a.review_id
        WHERE q.session_id=:id AND q.user_id=:owner AND h.deleted_at IS NULL
    """)
    suspend fun earnedXp(owner: UUID, id: UUID): Long
    @Query("SELECT * FROM exercise_questions WHERE user_id=:owner AND id=:key")
    suspend fun question(owner: UUID, key: UUID): ExerciseQuestionEntity?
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
