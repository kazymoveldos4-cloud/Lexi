package kz.lexi.data.network.remote

import java.util.UUID
import kotlinx.serialization.Serializable
import kz.lexi.core.model.Language
import kz.lexi.core.model.RecordMeta
import kz.lexi.core.model.SyncStatus

/** Closed option names of the application, exactly as the cloud schema stores them. */
data class LearningProfile(
    val mascot: String,
    val theme: String,
    val language: Language,
    val level: String,
    val goals: Set<String>,
    val interests: Set<String>,
    val minutes: Int,
) {
    init {
        require(language in Language.studyLanguages && goals.isNotEmpty() && minutes > 0)
        require((goals + interests + mascot + theme + level).all { it.isNotBlank() })
    }
}

@Serializable internal class PreferenceDto(
    val user_id: String,
    val created_at: String,
    val updated_at: String,
    val deleted_at: String?,
    val server_revision: Long,
    val mascot: String,
    val theme: String,
    val study_language: String,
    val level: String,
    val goals: List<String>,
    val interests: List<String>,
    val daily_minutes: Int,
)

@Serializable internal class CreatePreference(
    val user_id: String,
    val mascot: String,
    val theme: String,
    val study_language: String,
    val level: String,
    val goals: List<String>,
    val interests: List<String>,
    val daily_minutes: Int,
)

@Serializable internal class EditPreference(
    val mascot: String,
    val theme: String,
    val study_language: String,
    val level: String,
    val goals: List<String>,
    val interests: List<String>,
    val daily_minutes: Int,
)

internal const val PREFERENCE_FIELDS =
    "user_id,created_at,updated_at,deleted_at,server_revision," +
        "mascot,theme,study_language,level,goals,interests,daily_minutes"

internal fun PreferenceDto.row(owner: UUID): RemoteRow<LearningProfile> {
    if (user_id.uuid() != owner) fail(kz.lexi.core.common.AuthenticationError.FORBIDDEN)
    require(server_revision > 0)
    val language = Language.studyLanguages.singleOrNull { it.code == study_language } ?: invalid()
    return RemoteRow(
        LearningProfile(mascot, theme, language, level, goals.toSet(), interests.toSet(), daily_minutes),
        server_revision,
        RecordMeta(created_at.instant(), updated_at.instant(), deleted_at?.instant(), SyncStatus.SYNCED),
    )
}

class PreferenceRemoteSource(private val client: RemoteClient) {
    private suspend fun Calls.current() = read {
        api.readPreference(bearer, filter() + ("select" to PREFERENCE_FIELDS))
    }.oneOrNull()?.row(owner)

    suspend fun own(owner: UUID) = client.run(owner) { current() }

    /** Fails with a conflict when another device has created the row first. Never replaces it. */
    suspend fun create(owner: UUID, value: LearningProfile) = client.run(owner) {
        request {
            api.createPreference(bearer, mapOf("select" to PREFERENCE_FIELDS), with(value) {
                CreatePreference(owner.toString(), mascot, theme, language.code, level,
                    goals.sorted(), interests.sorted(), minutes)
            })
        }.written().row(owner).checked()
    }

    suspend fun update(owner: UUID, value: LearningProfile, expected: Long) = client.run(owner) {
        request {
            api.editPreference(bearer, patch(expected) + ("select" to PREFERENCE_FIELDS), with(value) {
                EditPreference(mascot, theme, language.code, level, goals.sorted(), interests.sorted(), minutes)
            })
        }.written().row(owner).checked(expected)
    }
}
