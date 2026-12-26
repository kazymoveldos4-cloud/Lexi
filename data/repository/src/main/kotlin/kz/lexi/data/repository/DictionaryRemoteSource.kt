package kz.lexi.data.repository

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kz.lexi.core.common.AppResult
import kz.lexi.core.model.Language
import kz.lexi.data.network.datasource.EnglishSource
import kz.lexi.data.network.datasource.TranslationSource
import kz.lexi.domain.repository.DictionaryEntry

/** Remote part of DictionaryRepository.lookup. No caching or persistence. */
class DictionaryRemoteSource(
    private val translation: TranslationSource,
    private val english: EnglishSource,
) {
    suspend fun lookup(query: String, language: Language, target: Language): AppResult<List<DictionaryEntry>> {
        val text = query.trim()
        // The services are independent, so a slow or unavailable one does not delay or hide the other.
        val (translated, details) = coroutineScope {
            val senses = if (language == Language.ENGLISH && target == Language.KAZAKH) async { english.lookup(text) } else null
            translation.translate(text, language, target) to senses?.await()
        }
        val meaning = (translated as? AppResult.Success)?.value
        val base = DictionaryEntry(text, language, target, meaning, null, null, null)
        val entries = (details as? AppResult.Success)?.value.orEmpty().map {
            base.copy(definition = it.definition, transcription = it.transcription, audioUrl = it.audio)
        }.distinct()
        // Without a translation only real definitions are worth showing. The missing part stays null.
        if (translated is AppResult.Failure) {
            val defined = entries.filter { it.definition != null }
            return if (defined.isEmpty()) translated else AppResult.Success(defined)
        }
        return AppResult.Success(entries.ifEmpty { listOf(base) })
    }
}
