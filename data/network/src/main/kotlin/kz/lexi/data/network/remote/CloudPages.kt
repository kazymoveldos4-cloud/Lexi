package kz.lexi.data.network.remote

import java.util.UUID
import kz.lexi.core.model.*

internal const val PROFILE_FIELDS =
    "user_id,created_at,updated_at,deleted_at,server_revision," +
        "display_name"

internal suspend fun Calls.profilePage(after: Long, limit: Int) =
    page(after, limit, { api.readProfile(bearer, it + ("select" to PROFILE_FIELDS)) }) { it.row(owner) }

internal const val SETTINGS_FIELDS =
    "user_id,created_at,updated_at,deleted_at,server_revision," +
        "zone_id,daily_review_goal,reminder_time,translation_language"

internal suspend fun Calls.settingsPage(after: Long, limit: Int) =
    page(after, limit, { api.readSettings(bearer, it + ("select" to SETTINGS_FIELDS)) }) { it.row(owner) }

internal const val WORD_FIELDS =
    "user_id,created_at,updated_at,deleted_at,server_revision," +
        "id,language,translation_language,text,translation,definition,transcription,audio_url"

internal suspend fun Calls.wordPage(after: Long, limit: Int) =
    page(after, limit, { api.readWord(bearer, it + ("select" to WORD_FIELDS)) }) { it.row(owner) }

internal const val PROGRESS_FIELDS =
    "user_id,created_at,updated_at,deleted_at,server_revision," +
        "word_id,correct_count,incorrect_count,mastery_percent,next_review_at,interval_us"

internal suspend fun Calls.progressPage(after: Long, limit: Int) =
    page(after, limit, { api.readProgress(bearer, it + ("select" to PROGRESS_FIELDS)) }) { it.row(owner) }

internal const val SESSION_FIELDS =
    "user_id,created_at,updated_at,deleted_at,server_revision," +
        "id,language,started_at,ended_at"

internal suspend fun Calls.sessionPage(after: Long, limit: Int) =
    page(after, limit, { api.readSession(bearer, it + ("select" to SESSION_FIELDS)) }) { it.row(owner) }

internal const val REVIEW_FIELDS =
    "user_id,created_at,updated_at,deleted_at,server_revision," +
        "id,session_id,word_id,rating,earned_xp,reviewed_at"

internal suspend fun Calls.reviewPage(after: Long, limit: Int) =
    page(after, limit, { api.readReview(bearer, it + ("select" to REVIEW_FIELDS)) }) { it.row(owner) }

// Each table advances only through its own returned records. A missing page fails the entire pull.
data class RemoteCursor(
    val owner: UUID,
    val profile: Long = 0,
    val settings: Long = 0,
    val word: Long = 0,
    val progress: Long = 0,
    val session: Long = 0,
    val review: Long = 0,
)

data class ChangeBatch(
    val profile: List<RemoteRow<UserProfile>>,
    val settings: List<RemoteRow<UserSettings>>,
    val word: List<RemoteRow<Word>>,
    val progress: List<RemoteRow<WordProgress>>,
    val session: List<RemoteRow<LearningSession>>,
    val review: List<RemoteRow<ReviewHistory>>,
    val next: RemoteCursor,
)

class RemoteChanges(private val client: RemoteClient) {
    suspend fun pull(cursor: RemoteCursor, perTable: Int = 50) = client.run(cursor.owner) {
        val profile = profilePage(cursor.profile, perTable)
        val settings = settingsPage(cursor.settings, perTable)
        val word = wordPage(cursor.word, perTable)
        val progress = progressPage(cursor.progress, perTable)
        val session = sessionPage(cursor.session, perTable)
        val review = reviewPage(cursor.review, perTable)
        val next = cursor.copy(
            profile = profile.lastOrNull()?.revision ?: cursor.profile,
            settings = settings.lastOrNull()?.revision ?: cursor.settings,
            word = word.lastOrNull()?.revision ?: cursor.word,
            progress = progress.lastOrNull()?.revision ?: cursor.progress,
            session = session.lastOrNull()?.revision ?: cursor.session,
            review = review.lastOrNull()?.revision ?: cursor.review,
        )
        ChangeBatch(profile, settings, word, progress, session, review, next)
    }
}
