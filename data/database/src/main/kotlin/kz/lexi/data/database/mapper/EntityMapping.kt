package kz.lexi.data.database.mapper

import kz.lexi.core.model.*
import kz.lexi.data.database.entity.*

internal fun User.entity() = UserEntity(id, meta.columns())
internal fun UserEntity.model() = User(id, meta.model())
internal fun UserProfile.entity() = UserProfileEntity(userId, displayName, meta.columns())
internal fun UserProfileEntity.model() = UserProfile(userId, displayName, meta.model())
internal fun UserSettings.entity() = UserSettingsEntity(
    userId, zoneId, dailyReviewGoal, reminderTime, translationLanguage, meta.columns(),
)
internal fun UserSettingsEntity.model() = UserSettings(
    userId, zoneId, dailyReviewGoal, reminderTime, meta.model(), translationLanguage,
)

// Constructor defaults derive both normalized fields and activeKey, including tombstones.
fun Word.entity() = WordEntity(
    id, userId, language, text, translation, translationLanguage, definition, transcription,
    audioUrl, meta.columns(),
)
internal fun WordEntity.model() = Word(
    id, userId, language, text, translation, meta.model(), translationLanguage, definition,
    transcription, audioUrl,
)
internal fun LearningSession.entity() =
    LearningSessionEntity(id, userId, language, startedAt, endedAt, meta.columns())
internal fun LearningSessionEntity.model() =
    LearningSession(id, userId, language, startedAt, endedAt, meta.model())
