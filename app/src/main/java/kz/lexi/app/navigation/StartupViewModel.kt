package kz.lexi.app.navigation

import android.content.Context
import kz.lexi.feature.onboarding.OnboardingDraft
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import kz.lexi.domain.repository.AuthRepository
import kz.lexi.data.repository.auth.SessionManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kz.lexi.core.model.Language

internal val Context.startupStore by preferencesDataStore("lexi_startup")
internal val languageKey = stringPreferencesKey("onboarding_language")

@HiltViewModel
internal class StartupViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val sessions: SessionManager,
    private val repository: AuthRepository,
    private val settings: kz.lexi.domain.repository.SettingsRepository,
) : ViewModel(), SessionSource {
    private val store = context.startupStore
    private val companions = MascotPreferences(store)
    private val auth = MutableStateFlow<AuthState>(AuthState.Checking)
    override val state = auth.asStateFlow()
    private val onboarded = MutableStateFlow(false)
    var resumeDraft = false
        private set
    fun plans(session: ScreenSession? = null, root: Root.Main? = null) =
        PlanStore(store, session, root?.study, root?.companion ?: kz.lexi.core.designsystem.MascotChoice())
    private val ready = MutableStateFlow(false)
    private val failure = MutableStateFlow(false)
    val failed = failure.asStateFlow()
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val root = combine(ready, onboarded, state) { loaded, known, session ->
        rootFor(loaded, known, session)
    }.flatMapLatest { destination ->
        if (destination !is Root.Main) flowOf(destination)
        else combine(
            settings.studyLanguage(destination.session.owner).catch { emit(null) },
            companions.observe(destination.session.owner).catch { emit(destination.companion) },
        ) { language, companion ->
            destination.copy(study = language ?: destination.study, companion = companion)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Root.Loading)

    private var work: Job? = null

    init {
        retry()
        viewModelScope.launch {
            repository.restoreSession()
            launch {
                while (isActive) {
                    delay(30_000)
                    sessions.maintain()
                }
            }
            sessions.active.collect { account ->
                val prior = auth.value as? AuthState.Confirmed
                if (account != null && (account.epoch != prior?.epoch || account.user.id != prior.owner)) {
                    auth.value = AuthState.Checking
                    try {
                        store.attachPlan(account.user.id) { sessions.active.value?.epoch == account.epoch }
                        if (sessions.active.value?.epoch != account.epoch) return@collect
                        onboarded.value = true
                    } catch (_: IOException) {
                        failure.value = true
                        return@collect
                    }
                }
                auth.value = when {
                    account != null -> AuthState.Confirmed(account.user.id, account.epoch, account.offline)
                    auth.value is AuthState.Confirmed -> AuthState.LoggedOut
                    else -> AuthState.SignedOut
                }
            }
        }
    }

    suspend fun selectCompanion(session: ScreenSession, choice: kz.lexi.core.designsystem.MascotChoice) =
        try { companions.save(session, choice) } catch (_: IOException) { false }

    fun logout(owner: java.util.UUID) {
        viewModelScope.launch { repository.signOut(owner) }
    }

    fun complete() { onboarded.value = true }

    fun retry() {
        if (work?.isActive == true) return
        failure.value = false
        work = viewModelScope.launch {
            try {
                val account = sessions.active.value
                if (account != null && auth.value !is AuthState.Confirmed) {
                    store.attachPlan(account.user.id) { sessions.active.value?.epoch == account.epoch }
                    if (sessions.active.value?.epoch == account.epoch)
                        auth.value = AuthState.Confirmed(account.user.id, account.epoch, account.offline)
                }
                val prefs = store.data.first()
                resumeDraft = OnboardingDraft.decode(prefs[guestDraft]) != null
                onboarded.value = prefs[returning] == true || prefs[pendingPlan] == true || prefs[languageKey] != null
                ready.value = true
            } catch (_: IOException) { failure.value = true }
        }
    }
}
