package kz.lexi.core.model

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

enum class SyncStatus { PENDING, SYNCED, CONFLICT }

data class RecordMeta(
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
) {
    init {
        require(updatedAt >= createdAt)
        require(deletedAt == null || deletedAt in createdAt..updatedAt)
    }
}

data class User(val id: UUID, val meta: RecordMeta)

data class UserProfile(val userId: UUID, val displayName: String, val meta: RecordMeta) {
    init { require(displayName.isNotBlank()) }
}

enum class Language(val code: String) {
    ENGLISH("en"), SPANISH("es"), GERMAN("de"), FRENCH("fr"),
    TURKISH("tr"), KOREAN("ko"), KAZAKH("kk");

    companion object {
        val studyLanguages: List<Language> get() = entries.filterNot { it == KAZAKH }
        fun fromCode(code: String): Language? = entries.find { it.code == code.trim().lowercase() }
    }
}

data class UserSettings(
    val userId: UUID,
    val zoneId: ZoneId,
    val dailyReviewGoal: Int,
    val reminderTime: LocalTime?,
    val meta: RecordMeta,
    val translationLanguage: Language = Language.KAZAKH,
) {
    init { require(dailyReviewGoal > 0) }
}
