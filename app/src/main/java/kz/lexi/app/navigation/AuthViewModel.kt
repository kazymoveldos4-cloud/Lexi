package kz.lexi.app.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kz.lexi.core.common.*
import kz.lexi.domain.*
import kz.lexi.domain.repository.AuthRepository
import kz.lexi.feature.auth.*

@HiltViewModel
internal class AuthViewModel @Inject constructor(private val auth: AuthRepository) : ViewModel() {
    private val mutable = MutableStateFlow(AuthUiState())
    val state = mutable.asStateFlow()

    fun clearForm() {
        mutable.value = AuthUiState()
    }

    fun submit(action: AuthUiAction) {
        val old = state.value
        if (old.loading) {
            action.wipe()
            return
        }
        if (action is AuthUiAction.EmailChanged) {
            mutable.value = old.copy(email = action.email, error = null, notice = null)
            return
        }
        if (action is AuthUiAction.Open) {
            mutable.value = AuthUiState(email = old.email, step = action.step)
            return
        }
        val email = old.email.trim()
        mutable.value = old.copy(email = email, loading = true, error = null, notice = null)
        viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            try {
                val result = when (action) {
                    is AuthUiAction.SignIn -> SignInUseCase(auth)(email, action.password.concatToString())
                    is AuthUiAction.SignUp -> SignUpUseCase(auth)(email, action.password.concatToString())
                    is AuthUiAction.Verify -> auth.confirmEmail(email, action.code.concatToString())
                    is AuthUiAction.Reset -> auth.finishRecovery(email, action.code.concatToString(), action.password.concatToString())
                    AuthUiAction.SendRecovery -> auth.resetPassword(email)
                    AuthUiAction.Resend -> auth.resendCode(email)
                    else -> return@launch
                }
                val error = (result as? AppResult.Failure)?.error
                val next = AuthUiState(email = email)
                if (!mutable.value.loading) return@launch
                mutable.value = when {
                    error == AuthenticationError.FORBIDDEN && action is AuthUiAction.SignIn ->
                        next.copy(step = AuthStep.Verify, notice = "Электрондық поштаңызды растаңыз.")
                    error != null -> old.copy(loading = false, error = error, notice = null)
                    action is AuthUiAction.SignUp || action == AuthUiAction.Resend ->
                        next.copy(step = AuthStep.Verify, notice = "Хат келсе, растау кодын енгізіңіз.")
                    action == AuthUiAction.SendRecovery ->
                        next.copy(step = AuthStep.Reset, notice = "Хат келсе, кодты және жаңа құпиясөзді енгізіңіз.")
                    action is AuthUiAction.Reset ->
                        next.copy(notice = "Құпиясөз өзгертілді. Қайта кіріңіз.")
                    else -> AuthUiState()
                }
            } finally {
                action.wipe()
                mutable.update { it.copy(loading = false) }
            }
        }
    }
}
