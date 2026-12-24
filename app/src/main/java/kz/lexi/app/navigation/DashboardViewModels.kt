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
    private var range: ClosedRange<LocalDate>? = null
    init { onAction(StatisticsUiAction.Refresh) }

    fun onAction(action: StatisticsUiAction) {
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
                        val days = range?.let { stats.period(owner, it.start, it.endInclusive, zone) }
                            ?: stats.week(owner, today, zone)
                        val rows = days.get()
                        val completed = learning.completed(owner, filter).get()
                        StatisticsUiState(vocabulary = counts, language = filter, goal = prefs.dailyReviewGoal,
                            sessions = completed, totalXp = xp, streak = day.streakDays, today = day,
                            dateRange = range ?: (today.minusDays(6)..today),
                            dailyStats = if (rows.isEmpty()) LoadState.Empty else LoadState.Success(rows))
                    }
                }.buffer(0).collect { data -> change { data } }
        }
    }
}

internal class ProfileViewModel(
    session: ScreenSession, private val users: UserRepository, private val logout: (UUID) -> Unit,
) : AccountViewModel<ProfileUiState>(session, ProfileUiState()) {
    private var job: Job? = null
    init { refresh() }
    private fun refresh() {
        job?.cancel()
        change { ProfileUiState() }
        job = task({ e -> change { it.copy(loading = false, error = e) } }) {
            val user = users.activeUser().get()
            users.observeProfile(owner).collect { row ->
                val profile = row.get()
                change { it.copy(user = user, profile = profile, loading = false) }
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
                    users.updateProfile(owner, action.name).get()
                    change { it.copy(saving = false) }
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
    fun onAction(action: ProfileUiAction) {
        if (state.value.saving) return
        if (action == ProfileUiAction.Retry) return refresh()
        change { it.copy(saving = true, error = null) }
        task({ e -> change { it.copy(saving = false, error = e) } }) {
            when (action) {
                is ProfileUiAction.UpdateGoal -> UpdateDailyGoalUseCase(settings)(owner, action.reviews)
                is ProfileUiAction.UpdateReminder -> UpdateReminderUseCase(settings)(owner, action.time)
                is ProfileUiAction.ChangeTranslation -> settings.updateTranslationLanguage(owner, action.language)
                is ProfileUiAction.Zone -> {
                    val zone = try { ZoneId.of(action.zone.trim()) } catch (_: DateTimeException) { invalidField("zone") }
                    settings.updateZone(owner, zone)
                }
                else -> invalidField("settings")
            }.get()
            change { it.copy(saving = false) }
        }
    }
}
