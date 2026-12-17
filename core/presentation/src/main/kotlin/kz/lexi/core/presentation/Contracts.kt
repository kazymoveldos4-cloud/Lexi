package kz.lexi.core.presentation

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import kz.lexi.core.common.AppError

interface UiState
interface UiAction
interface UiEffect

@Composable
fun <S : UiState> StateFlow<S>.collectUiState() = collectAsStateWithLifecycle()

sealed interface LoadState<out T> {
    data object Idle : LoadState<Nothing>
    data class Loading<T>(val previous: T?) : LoadState<T>
    data class Success<T>(val data: T) : LoadState<T>
    data object Empty : LoadState<Nothing>
    data class Error<T>(val error: AppError, val previous: T?) : LoadState<T>
}
