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
    val languageFilter: Language? = null,
    val searchQuery: String = "",
    val progress: Map<UUID, WordProgress> = emptyMap(),
    val deleteError: AppError? = null,
) : UiState

sealed interface DictionaryUiAction : UiAction {
    data class Filter(val language: Language?) : DictionaryUiAction
    data class Search(val query: String) : DictionaryUiAction
    data class DeleteWord(val wordId: UUID) : DictionaryUiAction
}
