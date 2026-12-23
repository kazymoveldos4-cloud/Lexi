package kz.lexi.data.network.remote

import java.util.UUID
import kz.lexi.core.common.*
import kz.lexi.core.model.*

private suspend fun Calls.profile() = request {
    api.readProfile(bearer, filter() + ("select" to PROFILE_FIELDS))
}.oneOrNull()?.row(owner)

private suspend fun Calls.settings() = request {
    api.readSettings(bearer, filter() + ("select" to SETTINGS_FIELDS))
}.oneOrNull()?.row(owner)

internal fun <T> RemoteRow<T>.checked(previous: Long = 0, deleted: Boolean = false): RemoteRow<T> {
    if (revision <= previous || (serverMeta.deletedAt != null) != deleted) fail(SyncError.CONFLICT)
    return this
}

class UserRemoteSource(private val client: RemoteClient) {
    suspend fun own(owner: UUID) = client.run(owner) { profile() }

    suspend fun ensure(value: UserProfile) = client.run(value.userId) {
        initialize({ profile()?.checked() }) {
            request {
                api.createProfile(bearer, mapOf("select" to PROFILE_FIELDS),
                    CreateProfile(owner.toString(), value.displayName))
            }.written().row(owner).checked()
        }
    }

    suspend fun update(value: UserProfile, expected: Long) = client.run(value.userId) {
        request {
            api.editProfile(bearer, patch(expected) + ("select" to PROFILE_FIELDS), EditProfile(value.displayName))
        }.written().row(owner).checked(expected)
    }
}

class SettingsRemoteSource(private val client: RemoteClient) {
    suspend fun own(owner: UUID) = client.run(owner) { settings() }

    suspend fun ensure(value: UserSettings) = client.run(value.userId) {
        initialize({ settings()?.checked() }) {
            val body = CreateSettings(owner.toString(), value.zoneId.id, value.dailyReviewGoal,
                value.reminderTime?.micros()?.toString(), value.translationLanguage.code)
            request {
                api.createSettings(bearer, mapOf("select" to SETTINGS_FIELDS), body)
            }.written().row(owner).checked()
        }
    }

    suspend fun update(value: UserSettings, expected: Long) = client.run(value.userId) {
        val body = EditSettings(value.zoneId.id, value.dailyReviewGoal,
            value.reminderTime?.micros()?.toString(), value.translationLanguage.code)
        request {
            api.editSettings(bearer, patch(expected) + ("select" to SETTINGS_FIELDS), body)
        }.written().row(owner).checked(expected)
    }
}
