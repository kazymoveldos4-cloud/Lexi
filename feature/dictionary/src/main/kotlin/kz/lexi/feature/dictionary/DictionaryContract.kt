package kz.lexi.feature.dictionary

import java.util.UUID
import kz.lexi.core.common.AppError
import kz.lexi.core.model.Language
import kz.lexi.core.model.Word
import kz.lexi.core.model.WordProgress
import kz.lexi.core.presentation.LoadState
import kz.lexi.core.presentation.UiAction
import kz.lexi.core.presentation.UiState

data class DictionaryUiState(
    val savedWords: LoadState<List<Word>> = LoadState.Idle,
    val summary: kz.lexi.core.model.VocabularyStats? = null,
    val summaryError: AppError? = null,
    val offline: Boolean = false,
    val languageFilter: Language? = null,
    val searchQuery: String = "",
    val progress: Map<UUID, WordProgress> = emptyMap(),
    val confirm: UUID? = null,
    val saving: Boolean = false,
    val saved: kz.lexi.domain.repository.SaveOutcome? = null,
    val deleteError: AppError? = null,
) : UiState

sealed interface DictionaryUiAction : UiAction {
    data class Filter(val language: Language?) : DictionaryUiAction
    data class Search(val query: String) : DictionaryUiAction
    data class Add(val text: String, val translation: String, val language: Language) : DictionaryUiAction
    data object Confirm : DictionaryUiAction
    data object Cancel : DictionaryUiAction
    data object Retry : DictionaryUiAction
    data class DeleteWord(val wordId: UUID) : DictionaryUiAction
}
