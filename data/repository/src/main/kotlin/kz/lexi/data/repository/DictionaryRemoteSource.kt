package kz.lexi.data.repository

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
        val translated = when (val result = translation.translate(text, language, target)) {
            is AppResult.Failure -> return result
            is AppResult.Success -> result.value
        }
        val base = DictionaryEntry(text, language, target, translated, null, null, null)
        if (language != Language.ENGLISH) return AppResult.Success(listOf(base))
        val entries = when (val details = english.lookup(text)) {
            is AppResult.Failure -> listOf(base)
            is AppResult.Success -> details.value.map {
                base.copy(definition = it.definition, transcription = it.transcription, audioUrl = it.audio,
                    partOfSpeech = it.partOfSpeech, example = it.example)
            }.distinct()
        }
        return AppResult.Success(entries)
    }
}
