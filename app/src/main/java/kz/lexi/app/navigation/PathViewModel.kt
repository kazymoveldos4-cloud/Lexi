package kz.lexi.app.navigation

import android.content.Context
import androidx.datastore.preferences.core.*
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kz.lexi.core.model.*
import kz.lexi.core.common.*
import kz.lexi.core.presentation.UiState
import kz.lexi.feature.onboarding.*

@Singleton
internal class PathStorage @Inject constructor(@ApplicationContext private val context: Context) {
    private val store = context.startupStore
    private val entries by lazy {
        context.assets.open("vocabulary_v1.psv").bufferedReader().use { VocabularyCatalog.parse(it.readLines()) }
    }
    suspend fun catalog() = withContext(Dispatchers.IO) { entries }

    fun preferences(owner: UUID) = store.data.map { prefs ->
        val draft = requireNotNull(OnboardingDraft.decode(prefs[plan(owner)]))
        val language = prefs[study(owner)]?.let(::studyLanguage) ?: draft.answers.language
        draft.answers.copy(language = language)
    }.distinctUntilChanged()

    suspend fun pin(session: ScreenSession, generated: LearningPlan): LearningPlan {
        val key = stringPreferencesKey("daily_v1_${session.key.owner}_${generated.language.code}")
        val today = generated.day.date.toString()
        val proposed = generated.day.word ?: return generated
        val data = store.edit { prefs ->
            if (session.valid() && prefs[key]?.substringBefore('|') != today)
                prefs[key] = "$today|${proposed.id}"
        }
        val fixed = catalog().find { it.language == generated.language && it.id == data[key]?.substringAfter('|') }
        return generated.copy(day = generated.day.copy(word = fixed ?: proposed))
    }

    // Only an explicitly started lesson limits the queue. An existing session always wins.
    suspend fun selection(session: ScreenSession, id: UUID, initial: Set<UUID>?): Set<UUID>? {
        val key = stringPreferencesKey("path_session_v1_${session.key.owner}")
        if (initial != null) store.edit { prefs ->
            if (session.valid()) prefs[key] = "$id|" + initial.joinToString(",")
        }
        val value = store.data.first()[key] ?: return null
        if (value.substringBefore('|') != id.toString()) return null
        return value.substringAfter('|').split(',').mapNotNull(::validId).toSet()
    }
}

internal data class PathState(
    val plan: LearningPlan? = null,
    val name: String = "",
    val busy: Boolean = false,
    val error: AppError? = null,
    val added: Int? = null,
    val launch: Learning? = null,
) : UiState

@OptIn(ExperimentalCoroutinesApi::class)
internal class PathViewModel(session: ScreenSession, private val models: ScreenModels) :
    AccountViewModel<PathState>(session, PathState()) {
    private val filter = MutableStateFlow<Language?>(null)
    private var observation: Job? = null
    init { refresh() }

    fun language(value: Language?) { filter.value = value }

    fun refresh() {
        observation?.cancel()
        observation = task({ error -> change { it.copy(error = error) } }) {
            val entries = models.paths.catalog()
            val preferences = combine(models.paths.preferences(owner), filter) { p, lang ->
                p.copy(language = lang ?: p.language)
            }
            val daily = combine(models.settings.observe(owner), ticks(models.clock)) { settings, now ->
                settings.zoneId to now
            }.flatMapLatest { (zone, now) ->
                models.statistics.daily(owner, now.atZone(zone).toLocalDate(), zone).map { Triple(zone, now, it) }
            }
            combine(preferences, daily, models.catalog.observe(owner), models.users.observeProfile(owner)) {
                answers, day, snapshot, user ->
                val (zone, now, stats) = day
                val plan = LearningPlanGenerator.generate(owner, answers, entries, snapshot.get(), now, zone, stats.reviewCount)
                models.paths.pin(session, plan) to user.get().displayName
            }.flowOn(Dispatchers.Default).collect { (plan, name) ->
                change { it.copy(plan = plan, name = name, error = null) }
            }
        }
    }

    fun add(entries: List<VocabularyEntry>, start: Boolean = false, mode: ExerciseType = ExerciseType.Flashcards) {
        val old = state.value
        val current = old.plan ?: return
        if (old.busy || old.launch != null || entries.isEmpty() || entries.any { it.language != current.language }) return
        val lesson = current.path.current
        if (start && lesson?.words != entries) return
        change { it.copy(busy = true, error = null, added = null) }
        task({ e -> change { it.copy(error = e, busy = false) } }) {
            val active = if (start) models.learning.active(owner).get() else null
            if (active != null) {
                change { it.copy(busy = false, launch = Learning(active.language.code)) }
                return@task
            }
            val now = models.clock.now()
            val count = models.catalog.add(owner, entries.map { it.word(owner, now) }).get()
            change { it.copy(added = count, busy = false,
                launch = if (start) Learning(current.language.code, lesson?.id, mode.name) else null) }
        }
    }

    fun consumed() = change { it.copy(launch = null) }
}
