package kz.lexi.data.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import java.net.URI
import java.util.UUID
import kz.lexi.core.model.Language

@Entity(
    tableName = "words",
    primaryKeys = ["id"],
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["user_id", "id"], unique = true),
        Index(value = ["user_id", "active_key", "language", "translation_language", "normalized_text", "normalized_translation"], unique = true),
        Index(value = ["user_id", "active_key", "normalized_text"]),
        Index(value = ["user_id", "active_key", "normalized_translation"]),
        Index(value = ["user_id", "sync_status", "updated_at"]),
    ],
)
data class WordEntity(
    @ColumnInfo(name = "id") val id: UUID,
    @ColumnInfo(name = "user_id") val userId: UUID,
    @ColumnInfo(name = "language") val language: Language,
    @ColumnInfo(name = "text") val text: String,
    @ColumnInfo(name = "translation") val translation: String,
    @ColumnInfo(name = "translation_language") val translationLanguage: Language = Language.KAZAKH,
    @ColumnInfo(name = "definition") val definition: String? = null,
    @ColumnInfo(name = "transcription") val transcription: String? = null,
    @ColumnInfo(name = "audio_url") val audioUrl: URI? = null,
    @Embedded val meta: RecordMetaColumns,
    @ColumnInfo(name = "normalized_text") val normalizedText: String = normalizeWord(text),
    @ColumnInfo(name = "normalized_translation") val normalizedTranslation: String = normalizeWord(translation),
    @ColumnInfo(name = "active_key") val activeKey: String = activityKey(id, meta),
) {
    init {
        require(language in Language.studyLanguages && language != translationLanguage)
        require(text.isNotBlank() && translation.isNotBlank())
        require(definition == null || definition.isNotBlank())
        require(transcription == null || transcription.isNotBlank())
        require(audioUrl == null || (audioUrl.scheme.equals("https", true) &&
            audioUrl.host != null && audioUrl.userInfo == null))
        require(normalizedText == normalizeWord(text) && normalizedTranslation == normalizeWord(translation))
        require(activeKey == activityKey(id, meta))
    }
}

internal fun normalizeWord(value: String): String = value.trim().lowercase()

private fun activityKey(id: UUID, meta: RecordMetaColumns): String =
    if (meta.deletedAt == null) "active" else id.toString()
