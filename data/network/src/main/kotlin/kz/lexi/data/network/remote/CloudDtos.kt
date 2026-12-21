package kz.lexi.data.network.remote

import kotlinx.serialization.Serializable

// Wire names are identical to PostgREST columns. Nullable read fields are still required.
@Serializable internal class ProfileDto(
    val user_id: String,
    val created_at: String,
    val updated_at: String,
    val deleted_at: String?,
    val server_revision: Long,
    val display_name: String,
)

@Serializable internal class CreateProfile(
    val user_id: String,
    val display_name: String,
)

@Serializable internal class EditProfile(
    val display_name: String,
)

@Serializable internal class SettingsDto(
    val user_id: String,
    val created_at: String,
    val updated_at: String,
    val deleted_at: String?,
    val server_revision: Long,
    val zone_id: String,
    val daily_review_goal: Int,
    val reminder_time: String?,
    val translation_language: String,
)

@Serializable internal class CreateSettings(
    val user_id: String,
    val zone_id: String,
    val daily_review_goal: Int,
    val reminder_time: String?,
    val translation_language: String,
)

@Serializable internal class EditSettings(
    val zone_id: String,
    val daily_review_goal: Int,
    val reminder_time: String?,
    val translation_language: String,
)

@Serializable internal class WordDto(
    val user_id: String,
    val created_at: String,
    val updated_at: String,
    val deleted_at: String?,
    val server_revision: Long,
    val id: String,
    val language: String,
    val translation_language: String,
    val text: String,
    val translation: String,
    val definition: String?,
    val transcription: String?,
    val audio_url: String?,
)

@Serializable internal class CreateWord(
    val user_id: String,
    val id: String,
    val language: String,
    val translation_language: String,
    val text: String,
    val translation: String,
    val definition: String?,
    val transcription: String?,
    val audio_url: String?,
)

@Serializable internal class EditWord(
    val text: String,
    val translation: String,
    val definition: String?,
    val transcription: String?,
    val audio_url: String?,
)

@Serializable internal class ProgressDto(
    val user_id: String,
    val created_at: String,
    val updated_at: String,
    val deleted_at: String?,
    val server_revision: Long,
    val word_id: String,
    val correct_count: Int,
    val incorrect_count: Int,
    val mastery_percent: Int,
    val next_review_at: String?,
    val interval_us: Long?,
)

@Serializable internal class SessionDto(
    val user_id: String,
    val created_at: String,
    val updated_at: String,
    val deleted_at: String?,
    val server_revision: Long,
    val id: String,
    val language: String,
    val started_at: String,
    val ended_at: String?,
)

@Serializable internal class CreateSession(
    val user_id: String,
    val id: String,
    val language: String,
    val started_at: String,
)

@Serializable internal class ReviewDto(
    val user_id: String,
    val created_at: String,
    val updated_at: String,
    val deleted_at: String?,
    val server_revision: Long,
    val id: String,
    val session_id: String,
    val word_id: String,
    val rating: String,
    val earned_xp: Int,
    val reviewed_at: String,
)

@Serializable internal class DeleteWord(val deleted_at: String)
@Serializable internal class FinishSession(val p_session_id: String, val p_ended_at: String)
@Serializable internal class CommitReview(
    val p_event_id: String,
    val p_word_id: String,
    val p_session_id: String,
    val p_rating: String,
    val p_reviewed_at: String,
    val p_expected_revision: Long,
)

@Serializable internal class ReceiptDto(val history: ReviewDto, val progress: ProgressDto)
