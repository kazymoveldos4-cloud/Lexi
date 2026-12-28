package kz.lexi.app.navigation

import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.core.presentation.*
import kz.lexi.domain.*
import kz.lexi.domain.repository.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import javax.inject.Inject

/** Hilt supplies dependencies. Each destination owns its ViewModel and SavedStateHandle. */
internal class ScreenModels @Inject constructor(
    val users: UserRepository,
    val settings: SettingsRepository,
    val dictionary: DictionaryRepository,
    val words: WordRepository,
    val learning: LearningRepository,
    val statistics: StatisticsRepository,
    val clock: ClockProvider,
    val ids: IdGenerator,
    val database: kz.lexi.data.database.LexiDatabase,
    val paths: PathStorage,
    val catalog: kz.lexi.data.repository.CatalogRepository,
)

internal class ScreenSession(val key: AuthState.Confirmed, val source: StateFlow<AuthState>) {
    fun valid(): Boolean {
        val now = source.value as? AuthState.Confirmed ?: return false
        return now.owner == key.owner && now.epoch == key.epoch
    }
}

internal class ActionFailure(val problem: AppError) : RuntimeException()

internal fun <T> AppResult<T>.get(): T = when (this) {
    is AppResult.Success -> value
    is AppResult.Failure -> throw ActionFailure(error)
}

internal fun invalidField(field: String): Nothing =
    throw ActionFailure(ValidationError(field, ValidationError.Reason.INVALID_FORMAT))

internal fun Exception.problem(): AppError = when (this) {
    is CancellationException -> throw this
    is ActionFailure -> problem
    is StatisticsObservationException -> error
    is WordObservationException -> error
    is SettingsObservationException -> error
    else -> UnknownError
}

internal abstract class AccountViewModel<S : UiState>(
    protected val session: ScreenSession, private val initial: S,
) : ViewModel() {
    protected val owner = session.key.owner
    private val mutable = MutableStateFlow(initial)
    val state = mutable.asStateFlow()
    protected val work = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext.job))

    init {
        viewModelScope.launch {
            session.source.first { !session.valid() }
            work.cancel()
            mutable.value = initial
        }
    }

    protected fun change(transform: (S) -> S) {
        if (session.valid() && work.isActive) mutable.update(transform)
    }

    protected fun task(failed: (AppError) -> Unit, action: suspend () -> Unit) = work.launch {
        if (!session.valid()) return@launch
        try {
            action()
        } catch (e: Exception) {
            ensureActive()
            failed(e.problem())
        }
    }

    override fun onCleared() {
        mutable.value = initial
    }
}
