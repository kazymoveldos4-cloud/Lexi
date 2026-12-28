package kz.lexi.feature.auth

import kz.lexi.core.common.AppError
import kz.lexi.core.common.ValidationError
import kz.lexi.core.presentation.UiAction
import kz.lexi.core.presentation.UiState

enum class AuthStep { Welcome, Login, Register, Forgot, Verify, Reset }

data class AuthUiState(
    val step: AuthStep = AuthStep.Welcome,
    val notice: Int? = null,
    val email: String = "",
    val resendSeconds: Int = 0,
    val loading: Boolean = false,
    val validation: ValidationError? = null,
    val error: AppError? = null,
) : UiState

sealed interface AuthUiAction : UiAction {
    data class Open(val step: AuthStep) : AuthUiAction
    class Verify(val code: CharArray) : AuthUiAction
    class Reset(val code: CharArray, val password: CharArray) : AuthUiAction
    data object Resend : AuthUiAction
    data object SendRecovery : AuthUiAction
    data class EmailChanged(val email: String) : AuthUiAction

    // Transient, never enqueue or persist. Clear the buffer in finally after submission.
    class SignIn(val password: CharArray) : AuthUiAction
    class SignUp(val password: CharArray) : AuthUiAction
}

fun AuthUiAction.wipe() {
    when (this) {
        is AuthUiAction.SignIn -> password.fill('\u0000')
        is AuthUiAction.SignUp -> password.fill('\u0000')
        is AuthUiAction.Verify -> code.fill('\u0000')
        is AuthUiAction.Reset -> {
            password.fill('\u0000')
            code.fill('\u0000')
        }
        else -> Unit
    }
}
