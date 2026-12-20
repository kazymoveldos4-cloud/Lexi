package kz.lexi.feature.onboarding

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kz.lexi.core.model.Language
import kz.lexi.core.presentation.UiAction
import kz.lexi.core.presentation.UiState

data class OnboardingUiState(
    val selectedLanguage: Language? = null,
    val completed: Boolean = false,
    val invalidSelection: Boolean = false,
) : UiState

sealed interface OnboardingUiAction : UiAction {
    data class Select(val code: String) : OnboardingUiAction
    data object Continue : OnboardingUiAction
}

class OnboardingViewModel(private val saved: SavedStateHandle) : ViewModel() {
    private val initial = saved.get<String>("language")?.let(Language::fromCode)
        ?.takeIf { it in Language.studyLanguages }
    private val mutable = MutableStateFlow(
        OnboardingUiState(initial, initial != null && saved.get<Boolean>("completed") == true)
    )
    val state = mutable.asStateFlow()

    fun onAction(action: OnboardingUiAction) {
        viewModelScope.launch {
            mutable.update { old ->
                if (old.completed) old else when (action) {
                    is OnboardingUiAction.Select -> {
                        val language = Language.fromCode(action.code)?.takeIf { it in Language.studyLanguages }
                        OnboardingUiState(language, invalidSelection = language == null)
                    }
                    OnboardingUiAction.Continue -> if (old.selectedLanguage == null)
                        old.copy(invalidSelection = true) else old.copy(completed = true)
                }
            }
            saved["language"] = state.value.selectedLanguage?.code
            saved["completed"] = state.value.completed
        }
    }
}
