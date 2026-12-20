package kz.lexi.feature.home

import kz.lexi.core.common.AppError
import kz.lexi.core.model.DailyStats
import kz.lexi.core.model.UserProfile
import kz.lexi.core.presentation.UiAction
import kz.lexi.core.presentation.UiState
import kz.lexi.domain.repository.SyncState

data class HomeUiState(
    val profile: UserProfile? = null,
    val dailyStats: DailyStats? = null,
    val dailyGoal: Int? = null,
    val dueWordsCount: Int? = null,
    val syncState: SyncState? = null,
    val error: AppError? = null,
) : UiState

sealed interface HomeUiAction : UiAction {
    data object Refresh : HomeUiAction
    data object StartReview : HomeUiAction
    data object Sync : HomeUiAction
}
