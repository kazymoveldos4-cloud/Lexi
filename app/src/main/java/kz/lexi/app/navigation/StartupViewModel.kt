package kz.lexi.app.navigation

import android.content.Context
import androidx.datastore.preferences.core.edit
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
private val languageKey = stringPreferencesKey("onboarding_language")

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
    private val local = MutableStateFlow<Language?>(null)
    private val ready = MutableStateFlow(false)
    private val failure = MutableStateFlow(false)
    val failed = failure.asStateFlow()
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val root = combine(ready, local, state) { loaded, language, session ->
        val destination = rootFor(loaded, language != null, session)
        if (destination is Root.Main && language != null) destination.copy(study = language) else destination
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
    private var pending: Language? = null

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

    fun complete(language: Language) {
        if (language !in Language.studyLanguages || local.value != null || pending != null) return
        pending = language
        retry()
    }

    fun retry() {
        if (work?.isActive == true) return
        failure.value = false
        work = viewModelScope.launch {
            try {
                val chosen = pending
                if (chosen != null) {
                    store.edit { it[languageKey] = chosen.code }
                    local.value = chosen
                    pending = null
                } else {
                    local.value = store.data.first()[languageKey]?.let(::studyLanguage)
                }
                ready.value = true
            } catch (_: IOException) {
                failure.value = true
            }
        }
    }
}
