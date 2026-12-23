package kz.lexi.data.database.dao

import androidx.room.Dao
import androidx.room.Query
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.Flow

private const val SESSION_XP_SQL = """
        SELECT COALESCE(SUM(earned_xp), 0) FROM review_history WHERE user_id = :userId AND deleted_at IS NULL AND session_id = :sessionId
        """

private const val ACTIVITY_SQL = """
        SELECT reviewed_at AS reviewedAt, earned_xp AS earnedXp, rating FROM review_history WHERE user_id = :userId AND deleted_at IS NULL
          AND reviewed_at >= :startInclusive AND reviewed_at < :endExclusive
        ORDER BY reviewed_at, id
        """

@Dao
abstract class StatisticsDao {
    @Query(
        """
        SELECT COUNT(*) AS total,
          COUNT(CASE WHEN p.correct_count > 0 OR p.incorrect_count > 0 THEN 1 END) AS reviewed,
          COUNT(CASE WHEN p.mastery_percent = 100 THEN 1 END) AS mastered,
          COUNT(CASE WHEN p.next_review_at IS NULL OR p.next_review_at <= :at THEN 1 END) AS due,
          COALESCE(AVG(COALESCE(p.mastery_percent, 0)), 0.0) AS averageMastery
        FROM words w LEFT JOIN word_progress p ON w.user_id = p.user_id AND w.id = p.word_id
        WHERE w.user_id = :owner AND w.deleted_at IS NULL AND w.active_key = 'active'
          AND p.deleted_at IS NULL AND (:language IS NULL OR w.language = :language)
        """
    )
    abstract fun vocabulary(owner: UUID, language: kz.lexi.core.model.Language?, at: Instant):
        Flow<kz.lexi.core.model.VocabularyStats>

    @Query(
        """
        SELECT COALESCE(SUM(earned_xp), 0) FROM review_history WHERE user_id = :userId AND deleted_at IS NULL
        """
    )
    abstract fun totalXp(userId: UUID): Flow<Long>

    @Query(SESSION_XP_SQL)
    abstract suspend fun sessionXp(userId: UUID, sessionId: UUID): Long

    @Query(SESSION_XP_SQL)
    abstract fun observeSessionXp(userId: UUID, sessionId: UUID): Flow<Long>

    @Query(
        """
        SELECT COUNT(*) AS reviewCount, COALESCE(SUM(earned_xp), 0) AS earnedXp FROM review_history WHERE user_id = :userId AND deleted_at IS NULL
          AND reviewed_at >= :startInclusive AND reviewed_at < :endExclusive
        """
    )
    abstract fun observeTotals(userId: UUID, startInclusive: Instant, endExclusive: Instant): Flow<ReviewTotals>

    @Query(ACTIVITY_SQL)
    abstract suspend fun activity(userId: UUID, startInclusive: Instant, endExclusive: Instant): List<ReviewActivity>

    @Query(ACTIVITY_SQL)
    abstract fun observeActivity(userId: UUID, startInclusive: Instant, endExclusive: Instant): Flow<List<ReviewActivity>>

    @Query(
        """
        SELECT reviewed_at FROM review_history WHERE user_id = :userId AND deleted_at IS NULL
          AND reviewed_at < :endExclusive ORDER BY reviewed_at DESC, id
        """
    )
    abstract fun observeStreakInput(userId: UUID, endExclusive: Instant): Flow<List<Instant>>
}
