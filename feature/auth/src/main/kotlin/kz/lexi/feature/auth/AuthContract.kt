package kz.lexi.feature.auth

import kz.lexi.core.common.AppError
import kz.lexi.core.common.ValidationError
import kz.lexi.core.presentation.UiAction
import kz.lexi.core.presentation.UiState

data class AuthUiState(
    val email: String = "",
    val loading: Boolean = false,
    val validation: ValidationError? = null,
    val error: AppError? = null,
) : UiState

sealed interface AuthUiAction : UiAction {
    data class EmailChanged(val email: String) : AuthUiAction

    // Transient, never enqueue or persist. Clear the buffer in finally after submission.
    class SignIn(val password: CharArray) : AuthUiAction
    class SignUp(val password: CharArray) : AuthUiAction
}
