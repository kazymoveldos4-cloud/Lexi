package kz.lexi.feature.home

import kz.lexi.core.common.AppError
import kz.lexi.core.model.DailyStats
import kz.lexi.core.model.UserProfile
import kz.lexi.core.presentation.UiAction
import kz.lexi.core.presentation.UiState
import kz.lexi.domain.repository.SyncState

data class HomeUiState(
    val loading: Boolean = true,
    val totalXp: Long = 0,
    val offline: Boolean = false,
    val newWords: Long = 0,
    val activeLanguage: kz.lexi.core.model.Language? = null,
    val available: List<kz.lexi.core.model.Language> = emptyList(),
    val canLearn: Boolean = false,
    val profile: UserProfile? = null,
    val dailyStats: DailyStats? = null,
    val dailyGoal: Int? = null,
    val dueWordsCount: Int? = null,
    val syncState: SyncState? = null,
    val error: AppError? = null,
) : UiState

sealed interface HomeUiAction : UiAction {
    data object Refresh : HomeUiAction

}
