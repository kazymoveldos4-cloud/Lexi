package kz.lexi.feature.profile

import java.time.LocalTime
import kz.lexi.core.common.AppError
import kz.lexi.core.model.Language
import kz.lexi.core.model.UserProfile
import kz.lexi.core.model.UserSettings
import kz.lexi.core.presentation.UiAction
import kz.lexi.core.presentation.UiState

data class ProfileUiState(
    val profile: UserProfile? = null,
    val settings: UserSettings? = null,
    val saving: Boolean = false,
    val error: AppError? = null,
) : UiState {
    val dailyGoal get() = settings?.dailyReviewGoal
    val reminderTime get() = settings?.reminderTime
}

sealed interface ProfileUiAction : UiAction {
    data class UpdateGoal(val reviews: Int) : ProfileUiAction
    data class UpdateReminder(val time: LocalTime?) : ProfileUiAction
    data class ChangeTranslation(val language: Language) : ProfileUiAction
    data object SignOut : ProfileUiAction
}
