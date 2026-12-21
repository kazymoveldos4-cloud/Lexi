package kz.lexi.data.network.remote

import java.time.Instant
import java.util.UUID
import kz.lexi.core.common.*
import kz.lexi.core.model.*

private fun RemoteRow<Word>.matching(id: UUID) = also { if (value.id != id) invalid() }

class WordRemoteSource(private val client: RemoteClient) {
    suspend fun changes(owner: UUID, after: Long = 0, limit: Int = 50) =
        client.run(owner) { wordPage(after, limit) }

    suspend fun get(owner: UUID, id: UUID) = client.run(owner) {
        request {
            api.readWord(bearer, filter() + mapOf("select" to WORD_FIELDS, "id" to "eq.$id"))
        }.oneOrNull()?.row(owner)?.matching(id)
    }

    suspend fun create(word: Word) = client.run(word.userId) {
        if (word.meta.deletedAt != null) fail(SyncError.REJECTED)
        val body = CreateWord(owner.toString(), word.id.toString(), word.language.code,
            word.translationLanguage.code, word.text, word.translation, word.definition,
            word.transcription, word.audioUrl?.toString())
        request {
            api.createWord(bearer, mapOf("select" to WORD_FIELDS), body)
        }.written().row(owner).matching(word.id).checked()
    }

    suspend fun update(word: Word, expected: Long) = client.run(word.userId) {
        if (word.meta.deletedAt != null) fail(SyncError.REJECTED)
        val body = EditWord(word.text, word.translation, word.definition, word.transcription, word.audioUrl?.toString())
        val query = patch(expected) + mapOf("select" to WORD_FIELDS, "id" to "eq.${word.id}",
            "language" to "eq.${word.language.code}", "translation_language" to "eq.${word.translationLanguage.code}")
        request { api.editWord(bearer, query, body) }.written().row(owner).matching(word.id).checked(expected)
    }

    suspend fun softDelete(owner: UUID, id: UUID, expected: Long, at: Instant) = client.run(owner) {
        val query = patch(expected) + mapOf("select" to WORD_FIELDS, "id" to "eq.$id")
        // The stamp trigger replaces every non-null marker with server time.
        request {
            api.deleteWord(bearer, query, DeleteWord(at.micros().toString()))
        }.written().row(owner).matching(id).checked(expected, deleted = true)
    }
}

class ProgressRemoteSource(private val client: RemoteClient) {
    suspend fun changes(owner: UUID, after: Long = 0, limit: Int = 50) =
        client.run(owner) { progressPage(after, limit) }

    suspend fun get(owner: UUID, wordId: UUID) = client.run(owner) {
        request {
            api.readProgress(bearer, filter() + mapOf("select" to PROGRESS_FIELDS, "word_id" to "eq.$wordId"))
        }.oneOrNull()?.row(owner)?.also { if (it.value.wordId != wordId) invalid() }
    }
}
