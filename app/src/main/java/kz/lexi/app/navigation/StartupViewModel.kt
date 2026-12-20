package kz.lexi.app.navigation

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.util.Optional
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kz.lexi.core.model.Language

private val Context.startupStore by preferencesDataStore("lexi_startup")
private val languageKey = stringPreferencesKey("onboarding_language")

@Module
@InstallIn(SingletonComponent::class)
internal interface SessionModule {
    @BindsOptionalOf fun session(): SessionSource
}

@HiltViewModel
internal class StartupViewModel @Inject constructor(
    @ApplicationContext context: Context,
    source: Optional<SessionSource>,
) : ViewModel() {
    private val store = context.startupStore
    private val auth = source.orElse(null)?.state ?: MutableStateFlow<AuthState>(AuthState.Unavailable)
    private val local = MutableStateFlow<Language?>(null)
    private val ready = MutableStateFlow(false)
    private val failure = MutableStateFlow(false)
    val failed = failure.asStateFlow()
    val root = combine(ready, local, auth) { loaded, language, session ->
        rootFor(loaded, language != null, session)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Root.Loading)

    private var work: Job? = null
    private var pending: Language? = null

    init { retry() }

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
