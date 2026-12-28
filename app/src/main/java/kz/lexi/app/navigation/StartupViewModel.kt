package kz.lexi.app.navigation

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import kz.lexi.domain.repository.AuthRepository
import kz.lexi.data.repository.auth.SessionManager
import kz.lexi.data.repository.sync.SyncRunner
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import javax.inject.Inject
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

internal val Context.startupStore by preferencesDataStore("lexi_startup")

@HiltViewModel
internal class StartupViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val sessions: SessionManager,
    private val synchronization: SyncRunner,
    private val repository: AuthRepository,
    private val settings: kz.lexi.domain.repository.SettingsRepository,
) : ViewModel(), SessionSource {
    private val store = context.startupStore
    private val companions = MascotPreferences(store)
    private val auth = MutableStateFlow<AuthState>(AuthState.Checking)
    override val state = auth.asStateFlow()
    suspend fun profileEmail(session: ScreenSession) =
        sessions.profileEmail(session.key.owner, session.key.epoch)?.takeIf { session.valid() }

    fun plans(session: ScreenSession, editing: Boolean = false) = PlanStore(store, session, editing)

    private val failure = MutableStateFlow(false)
    val failed = failure.asStateFlow()
    private val retrySignal = MutableStateFlow(0)
    private val rootState = MutableStateFlow<Root>(Root.Loading)
    val root = rootState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.restoreSession()
            launch {
                while (isActive) {
                    delay(30_000)
                    sessions.maintain()
                }
            }
            launch { synchronization.run() }
            sessions.active.collect { account ->
                val previous = auth.value as? AuthState.Confirmed
                if (previous != null && (account?.user?.id != previous.owner || account.epoch != previous.epoch)) {
                    rootState.value = Root.Loading
                }
                auth.value = when {
                    account != null -> AuthState.Confirmed(account.user.id, account.epoch, account.offline)
                    previous != null -> AuthState.LoggedOut
                    else -> AuthState.SignedOut
                }
            }
        }
        viewModelScope.launch {
            combine(state, retrySignal) { session, _ -> session }.collectLatest { session ->
                try {
                    store.data.map { prefs ->
                        rootFor(true, session, session is AuthState.Confirmed && prefs.completedPlan(session.owner))
                    }.distinctUntilChanged().collectLatest { destination ->
                        if (destination is Root.Main) {
                            combine(
                                settings.studyLanguage(destination.session.owner).catch { emit(null) },
                                companions.observe(destination.session.owner),
                            ) { language, choice ->
                                destination.copy(study = language ?: destination.study, companion = choice)
                            }.collect { if (state.value == session) rootState.value = it }
                        } else if (state.value == session) rootState.value = destination
                    }
                } catch (_: IOException) { failure.value = true }
            }
        }
    }

    suspend fun selectCompanion(session: ScreenSession, choice: kz.lexi.core.designsystem.MascotChoice) =
        try { companions.save(session, choice) } catch (_: IOException) { false }

    fun logout(owner: java.util.UUID) {
        if ((state.value as? AuthState.Confirmed)?.owner == owner)
            viewModelScope.launch { repository.signOut(owner) }
    }

    fun retry() {
        failure.value = false
        retrySignal.update { it + 1 }
    }
}
