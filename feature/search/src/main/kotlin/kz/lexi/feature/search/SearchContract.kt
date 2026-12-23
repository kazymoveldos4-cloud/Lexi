package kz.lexi.feature.search

import kz.lexi.core.common.AppError
import kz.lexi.core.model.Language
import kz.lexi.core.presentation.LoadState
import kz.lexi.core.presentation.UiAction
import kz.lexi.core.presentation.UiState
import kz.lexi.domain.repository.DictionaryEntry

data class SearchUiState(
    val query: String = "",
    val selectedLanguage: Language? = null,
    val results: LoadState<List<DictionaryEntry>> = LoadState.Idle,
    val saving: Boolean = false,
    val saved: kz.lexi.domain.repository.SaveOutcome? = null,
    val saveError: AppError? = null,
) : UiState

sealed interface SearchUiAction : UiAction {
    data class QueryChanged(val query: String) : SearchUiAction
    data class SelectLanguage(val language: Language) : SearchUiAction
    data object Submit : SearchUiAction
    data object Retry : SearchUiAction
    data class SaveWord(val entry: DictionaryEntry, val translation: String) : SearchUiAction
}
