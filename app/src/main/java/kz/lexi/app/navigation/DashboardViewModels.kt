package kz.lexi.app.navigation

import java.time.*
import kz.lexi.feature.onboarding.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.core.presentation.*
import kz.lexi.domain.*
import kz.lexi.domain.repository.*
import kz.lexi.feature.home.*
import kz.lexi.feature.statistics.*
import kz.lexi.feature.profile.*

internal fun ticks(clock: ClockProvider) = flow {
    while (currentCoroutineContext().isActive) {
        val now = clock.now()
        emit(now)
        delay(60_000L - Math.floorMod(now.toEpochMilli(), 60_000L))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal class HomeViewModel(
    session: ScreenSession, private val users: UserRepository, private val settings: SettingsRepository,
    private val learning: LearningRepository, private val stats: StatisticsRepository, private val clock: ClockProvider,
) : AccountViewModel<HomeUiState>(session, HomeUiState()) {
    private var job: Job? = null
    init { refresh() }
    fun refresh() {
        job?.cancel()
        job = task({ error -> change { HomeUiState(loading = false, error = error) } }) {
            val report = combine(ObserveSettingsUseCase(settings)(owner), ticks(clock)) { prefs, now -> prefs to now }
                .flatMapLatest { (prefs, now) ->
                    val zone = prefs.zoneId
                    combine(ObserveDailyStatsUseCase(stats)(owner, now.atZone(zone).toLocalDate(), zone),
                        stats.vocabulary(owner, now), ObserveTotalXpUseCase(stats)(owner)) { day, words, xp ->
                        val active = learning.active(owner).get()
                        val available = when {
                            active != null -> listOf(active.language)
                            words.due == 0L -> emptyList()
                            else -> Language.studyLanguages.filter { stats.vocabulary(owner, now, it).first().due > 0 }
                        }
                        HomeUiState(available = available, loading = false, totalXp = xp, newWords = words.total - words.reviewed,
                            activeLanguage = active?.language, canLearn = active != null || words.due > 0,
                            dailyStats = day, dailyGoal = prefs.dailyReviewGoal, dueWordsCount = words.due.toInt())
                    }
                }.buffer(0)
            combine(report, users.observeProfile(owner), session.source) { home, profile, auth ->
                home.copy(profile = profile.get(), offline = (auth as? AuthState.Confirmed)?.offline == true)
            }.collect { data -> change { data } }
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal class StatisticsViewModel(
    session: ScreenSession, private val stats: StatisticsRepository, private val learning: LearningRepository,
    private val settings: SettingsRepository, private val clock: ClockProvider,
) : AccountViewModel<StatisticsUiState>(session, StatisticsUiState()) {
    private var job: Job? = null
    private var span = 7
    private var range: ClosedRange<LocalDate>? = null
    init { onAction(StatisticsUiAction.Refresh) }

    fun onAction(action: StatisticsUiAction) {
        if (action is StatisticsUiAction.Period && action.days in listOf(1, 7, 30)) {
            span = action.days
            range = null
        }
        if (action is StatisticsUiAction.SelectRange) range = action.range
        val filter = if (action is StatisticsUiAction.Filter) action.language else state.value.language
        job?.cancel()
        change { it.copy(dailyStats = LoadState.Loading(null), language = filter) }
        job = task({ e -> change { StatisticsUiState(language = filter, dailyStats = LoadState.Error(e, null)) } }) {
            combine(ObserveSettingsUseCase(settings)(owner), ticks(clock)) { prefs, now -> prefs to now }
                .flatMapLatest { (prefs, now) ->
                    val zone = prefs.zoneId
                    val today = now.atZone(zone).toLocalDate()
                    combine(stats.vocabulary(owner, now, filter), ObserveTotalXpUseCase(stats)(owner),
                        ObserveDailyStatsUseCase(stats)(owner, today, zone)) { counts, xp, day ->
                        val start = today.minusDays(span * 3L - 1)
                        val history = stats.period(owner, start, today, zone).get()
                        val periods = (2 downTo 0).map { offset ->
                            val end = today.minusDays(offset.toLong() * span)
                            history.filter { it.day in end.minusDays(span - 1L)..end }.sumOf { it.earnedXp }
                        }
                        val rows = range?.let { stats.period(owner, it.start, it.endInclusive, zone).get() }
                            ?: history.takeLast(span)
                        val completed = learning.completed(owner, filter).get()
                        StatisticsUiState(vocabulary = counts, language = filter, goal = prefs.dailyReviewGoal,
                            sessions = completed, totalXp = xp, streak = day.streakDays, today = day,
                            periodDays = span, periods = periods, dateRange = range ?: (today.minusDays(span - 1L)..today),
                            dailyStats = if (rows.isEmpty()) LoadState.Empty else LoadState.Success(rows))
                    }
                }.buffer(0).collect { data -> change { data } }
        }
    }
}

internal class ProfileViewModel(
    session: ScreenSession, private val users: UserRepository,
    private val models: ScreenModels? = null, private val logout: (UUID) -> Unit,
) : AccountViewModel<ProfileUiState>(session, ProfileUiState()) {
    private var job: Job? = null
    init { refresh() }
    private fun refresh() {
        job?.cancel()
        change { ProfileUiState() }
        job = task({ e -> change { it.copy(loading = false, error = e) } }) {
            val user = users.activeUser().get()
            coroutineScope {
                models?.let { data ->
                    launch {
                        combine(data.settings.observe(owner), ticks(data.clock)) { prefs, now -> prefs to now }
                            .collectLatest { (prefs, now) ->
                                val day = now.atZone(prefs.zoneId).toLocalDate()
                                combine(data.statistics.totalXp(owner), data.statistics.daily(owner, day, prefs.zoneId),
                                    data.statistics.vocabulary(owner, now)) { xp, daily, words -> Triple(xp, daily, words) }
                                    .collect { (xp, daily, words) ->
                                        change { it.copy(totalXp = xp, streak = daily.streakDays, wordCount = words.total) }
                                    }
                            }
                    }
                }
                users.observeProfile(owner).collect { row ->
                    val profile = row.get()
                    if (user.id != owner || profile.userId != owner) throw ActionFailure(AuthenticationError.FORBIDDEN)
                    change { it.copy(user = user, profile = profile, loading = false) }
                }
            }
        }
    }

    fun onAction(action: ProfileUiAction) {
        if (!session.valid() || (state.value.saving && action != ProfileUiAction.SignOut)) return
        when (action) {
            ProfileUiAction.Retry -> refresh()
            ProfileUiAction.SignOut -> logout(owner)
            is ProfileUiAction.Rename -> {
                change { it.copy(saving = true, error = null) }
                task({ e -> change { it.copy(saving = false, error = e) } }) {
                    val name = action.name.trim()
                    if (name.isEmpty() || name.codePointCount(0, name.length) > 80) invalidField("displayName")
                    users.updateProfile(owner, name).get()
                    change { it.copy(saving = false, savedVersion = it.savedVersion + 1) }
                }
            }
            else -> Unit
        }
    }
}

internal class SettingsViewModel(
    session: ScreenSession, private val settings: SettingsRepository,
) : AccountViewModel<ProfileUiState>(session, ProfileUiState()) {
    private var job: Job? = null
    init { refresh() }
    private fun refresh() {
        job?.cancel()
        change { ProfileUiState() }
        job = task({ e -> change { it.copy(loading = false, error = e) } }) {
            ObserveSettingsUseCase(settings)(owner).collect { prefs ->
                change { it.copy(settings = prefs, loading = false) }
            }
        }
    }
    fun saveLearning(store: PlanStore, preferences: LearningPreferences, goal: Int) {
        val before = state.value.settings ?: return
        if (state.value.saving || !session.valid()) return
        change { it.copy(saving=true,error=null) }
        task({ error -> change { it.copy(saving=false,error=error) } }) {
            if (!preferences.valid || goal <= 0) invalidField("learning")
            if (before.dailyReviewGoal != goal) UpdateDailyGoalUseCase(settings)(owner,goal).get()
            if (!store.save(OnboardingDraft(OnboardingStep.Plan,preferences),true)) {
                throw ActionFailure(StorageError.WRITE)
            }
            change { it.copy(saving=false,savedVersion=it.savedVersion+1) }
        }
    }

    fun onAction(action: ProfileUiAction) {
        if (!session.valid() || state.value.saving) return
        if (action == ProfileUiAction.Retry) return refresh()
        change { it.copy(saving = true, error = null) }
        task({ e -> change { it.copy(saving = false, error = e) } }) {
            when (action) {
                is ProfileUiAction.Study -> settings.updateStudyLanguage(owner, action.language)
                is ProfileUiAction.UpdateGoal -> UpdateDailyGoalUseCase(settings)(owner, action.reviews)
                is ProfileUiAction.UpdateReminder -> UpdateReminderUseCase(settings)(owner, action.time)
                is ProfileUiAction.ChangeTranslation -> settings.updateTranslationLanguage(owner, action.language)
                is ProfileUiAction.Zone -> {
                    val zone = try { ZoneId.of(action.zone.trim()) } catch (_: DateTimeException) { invalidField("zone") }
                    settings.updateZone(owner, zone)
                }
                else -> invalidField("settings")
            }.get()
            change { it.copy(saving = false, savedVersion = it.savedVersion + 1) }
        }
    }
}
