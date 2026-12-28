package kz.lexi.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import java.net.URI
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kz.lexi.core.model.Language
import kz.lexi.data.database.entity.WordEntity
import kz.lexi.data.database.entity.normalizeWord

@Dao
abstract class WordDao {
    @Query("""
        SELECT w.id, w.language, w.normalized_text AS source, w.translation,
            (w.deleted_at IS NOT NULL) AS removed,
            COALESCE(p.correct_count + p.incorrect_count, 0) AS answers, p.next_review_at AS due,
            (SELECT MIN(h.reviewed_at) FROM review_history h
             WHERE h.user_id = w.user_id AND h.word_id = w.id AND h.deleted_at IS NULL) AS firstReview
        FROM words w LEFT JOIN word_progress p
            ON w.id = p.word_id AND w.user_id = p.user_id AND p.deleted_at IS NULL
        WHERE w.user_id = :owner AND w.translation_language = :target
        ORDER BY removed, answers DESC, w.id
    """)
    abstract fun catalog(owner: UUID, target: Language): Flow<List<kz.lexi.core.model.VocabularyRecord>>

    @Query("""
        SELECT EXISTS(SELECT 1 FROM words WHERE user_id = :owner AND
          (id = :id OR (language = :language AND translation_language = :target AND normalized_text = :source)))
    """)
    abstract suspend fun catalogMatch(owner: UUID, id: UUID, language: Language, target: Language, source: String): Boolean

    @Insert
    protected abstract suspend fun insertRow(row: WordEntity)

    suspend fun insert(userId: UUID, row: WordEntity) {
        require(row.userId == userId && row.meta.deletedAt == null)
        require(row.meta.syncStatus == kz.lexi.core.model.SyncStatus.PENDING)
        insertRow(row)
    }

    @Query(
        """
        SELECT * FROM words WHERE user_id = :userId AND deleted_at IS NULL AND active_key = 'active'
          AND (:language IS NULL OR language = :language)
          AND (:needle = '' OR instr(normalized_text, :needle) > 0
               OR instr(normalized_translation, :needle) > 0)
        ORDER BY normalized_text, id
        """
    )
    protected abstract fun observeMatching(userId: UUID, language: Language?, needle: String): Flow<List<WordEntity>>

    fun observeWords(userId: UUID, language: Language? = null, query: String = ""): Flow<List<WordEntity>> {
        return observeMatching(userId, language, normalizeWord(query))
    }

    @Query(
        """
        SELECT * FROM words WHERE user_id = :userId AND deleted_at IS NULL AND active_key = 'active' AND id = :wordId
        """
    )
    abstract suspend fun getWord(userId: UUID, wordId: UUID): WordEntity?

    @Query(
        """
        SELECT id FROM words WHERE user_id = :userId AND deleted_at IS NULL AND active_key = 'active'
          AND language = :language AND translation_language = :target
          AND normalized_text = :normalizedText AND normalized_translation = :normalizedTranslation
        """
    )
    protected abstract suspend fun duplicateId(
        userId: UUID,
        language: Language,
        target: Language,
        normalizedText: String,
        normalizedTranslation: String,
    ): UUID?

    suspend fun findDuplicate(userId: UUID, row: WordEntity): UUID? {
        require(row.userId == userId)
        return duplicateId(userId, row.language, row.translationLanguage,
            row.normalizedText, row.normalizedTranslation)
    }

    @Query(
        """
        UPDATE words SET language = :language, translation_language = :target,
            text = :text, translation = :translation, normalized_text = :normalizedText,
            normalized_translation = :normalizedTranslation, definition = :definition,
            transcription = :transcription, audio_url = :audio, updated_at = :at, sync_status = 'PENDING'
        WHERE user_id = :userId AND deleted_at IS NULL AND active_key = 'active' AND id = :wordId AND updated_at < :at AND sync_status != 'CONFLICT'
        """
    )
    protected abstract suspend fun editRow(
        userId: UUID,
        wordId: UUID,
        language: Language,
        target: Language,
        text: String,
        translation: String,
        normalizedText: String,
        normalizedTranslation: String,
        definition: String?,
        transcription: String?,
        audio: URI?,
        at: Instant,
    ): Int

    suspend fun edit(userId: UUID, row: WordEntity): Int {
        require(row.userId == userId && row.meta.deletedAt == null)
        return editRow(userId, row.id, row.language, row.translationLanguage, row.text,
            row.translation, row.normalizedText, row.normalizedTranslation, row.definition,
            row.transcription, row.audioUrl, row.meta.updatedAt)
    }

    @Query(
        """
        UPDATE words SET deleted_at = :at, active_key = id, updated_at = :at, sync_status = 'PENDING'
        WHERE user_id = :userId AND deleted_at IS NULL AND active_key = 'active' AND id = :wordId AND updated_at < :at AND sync_status != 'CONFLICT'
        """
    )
    abstract suspend fun softDelete(userId: UUID, wordId: UUID, at: Instant): Int

    @Query(
        """
        SELECT * FROM words WHERE user_id = :userId AND deleted_at IS NOT NULL
        ORDER BY updated_at, id LIMIT CASE WHEN :limit BETWEEN 1 AND 100 THEN :limit ELSE 0 END
        """
    )
    abstract suspend fun tombstones(userId: UUID, limit: Int): List<WordEntity>

    @Query(
        """
        SELECT * FROM words WHERE user_id = :userId AND sync_status = 'PENDING'
        ORDER BY updated_at, id LIMIT CASE WHEN :limit BETWEEN 1 AND 100 THEN :limit ELSE 0 END
        """
    )
    abstract suspend fun pending(userId: UUID, limit: Int): List<WordEntity>

    @Query(
        """
        SELECT * FROM words WHERE user_id = :userId AND sync_status = 'CONFLICT'
        ORDER BY updated_at, id LIMIT CASE WHEN :limit BETWEEN 1 AND 100 THEN :limit ELSE 0 END
        """
    )
    abstract suspend fun conflicts(userId: UUID, limit: Int): List<WordEntity>

    @Query(
        """
        UPDATE words SET sync_status = CASE WHEN :conflict THEN 'CONFLICT' ELSE 'SYNCED' END
        WHERE user_id = :userId AND id = :recordId AND sync_status = 'PENDING' AND updated_at = :expectedAt
        """
    )
    abstract suspend fun acknowledge(userId: UUID, recordId: UUID, expectedAt: Instant, conflict: Boolean): Int
}
