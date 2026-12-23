package kz.lexi.data.network.remote

import java.net.URI
import java.time.*
import java.time.temporal.ChronoUnit
import java.util.UUID
import kz.lexi.core.common.*
import kz.lexi.core.model.*

data class RemoteRow<out T>(
    val value: T,
    val revision: Long,
    val serverMeta: RecordMeta,
)

data class ReviewReceipt(val history: RemoteRow<ReviewHistory>, val progress: RemoteRow<WordProgress>)

// The six tables have no DATE column. Keep a date independent of the device time zone.
internal fun String.cloudDate(): LocalDate = LocalDate.parse(this)
internal fun Instant.micros() = truncatedTo(ChronoUnit.MICROS)
internal fun LocalTime.micros() = truncatedTo(ChronoUnit.MICROS)
internal fun String.instant() = OffsetDateTime.parse(this).toInstant()
internal fun String.uuid() = UUID.fromString(this).also { require(it.toString().equals(this, true)) }
private fun String.language() = Language.entries.singleOrNull { it.code == this } ?: invalid()

private inline fun <T> mapped(
    owner: UUID, rawOwner: String, revision: Long, created: String, updated: String, deleted: String?,
    build: (RecordMeta) -> T,
): RemoteRow<T> {
    if (rawOwner.uuid() != owner) fail(AuthenticationError.FORBIDDEN)
    require(revision > 0)
    val meta = RecordMeta(created.instant(), updated.instant(), deleted?.instant(), SyncStatus.SYNCED)
    return RemoteRow(build(meta), revision, meta)
}

internal fun ProfileDto.row(owner: UUID) =
    mapped(owner, user_id, server_revision, created_at, updated_at, deleted_at) { meta ->
        UserProfile(owner, display_name, meta)
    }

internal fun SettingsDto.row(owner: UUID) =
    mapped(owner, user_id, server_revision, created_at, updated_at, deleted_at) { meta ->
        UserSettings(owner, ZoneId.of(zone_id), daily_review_goal, reminder_time?.let { LocalTime.parse(it) },
            meta, translation_language.language())
    }

internal fun WordDto.row(owner: UUID) =
    mapped(owner, user_id, server_revision, created_at, updated_at, deleted_at) { meta ->
        Word(id.uuid(), owner, language.language(), text, translation, meta, translation_language.language(),
            definition, transcription, audio_url?.let(URI::create))
    }

internal fun ProgressDto.row(owner: UUID) =
    mapped(owner, user_id, server_revision, created_at, updated_at, deleted_at) { meta ->
        val due = next_review_at?.instant()
        val interval = interval_us?.let { Duration.of(it, ChronoUnit.MICROS) }
        // An offline answer may already be due when it first reaches PostgreSQL.
        // Keep the exact server timestamps in RemoteRow, separately from logical creation.
        val first = if (due == null) meta.createdAt else minOf(meta.createdAt, due.minus(interval ?: Duration.ZERO))
        WordProgress(owner, word_id.uuid(), correct_count, incorrect_count, mastery_percent, due,
            meta.copy(createdAt = first), interval)
    }

internal fun SessionDto.row(owner: UUID) =
    mapped(owner, user_id, server_revision, created_at, updated_at, deleted_at) { meta ->
        LearningSession(id.uuid(), owner, language.language(), started_at.instant(), ended_at?.instant(), meta)
    }

internal fun ReviewDto.row(owner: UUID) =
    mapped(owner, user_id, server_revision, created_at, updated_at, deleted_at) { meta ->
        ReviewHistory(id.uuid(), owner, session_id.uuid(), word_id.uuid(), ReviewRating.valueOf(rating),
            earned_xp, reviewed_at.instant(), meta)
    }
