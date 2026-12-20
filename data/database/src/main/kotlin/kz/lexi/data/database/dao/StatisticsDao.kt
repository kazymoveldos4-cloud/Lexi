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
        SELECT reviewed_at AS reviewedAt, earned_xp AS earnedXp FROM review_history WHERE user_id = :userId AND deleted_at IS NULL
          AND reviewed_at >= :startInclusive AND reviewed_at < :endExclusive
        ORDER BY reviewed_at, id
        """

@Dao
abstract class StatisticsDao {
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
