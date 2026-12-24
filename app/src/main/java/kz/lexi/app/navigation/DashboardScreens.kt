package kz.lexi.app.navigation

import androidx.compose.foundation.layout.*
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.UUID
import kz.lexi.app.R
import kz.lexi.feature.home.HomeContent
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.core.presentation.*
import kz.lexi.domain.repository.SaveOutcome
import kz.lexi.feature.dictionary.*
import kz.lexi.feature.learning.*
import kz.lexi.feature.profile.*
import kz.lexi.feature.search.*
import kz.lexi.feature.statistics.*

@Composable
private fun Daily(day: DailyStats?, goal: Int?, total: Long?) {
    if (day != null && goal != null && total != null) {
        Text(stringResource(R.string.daily_summary, day.reviewCount, goal, day.earnedXp))
        if (GoalProgress(day.reviewCount, goal).reached) Text(stringResource(R.string.goal_met))
        Text(stringResource(R.string.xp_summary, total, day.streakDays))
    }
}

@Composable
internal fun HomeScreen(vm: HomeViewModel, search: () -> Unit, learn: (Language) -> Unit) {
    val state by vm.state.collectUiState()
    OnceResumed(vm, vm::refresh)
    var choose by remember { mutableStateOf(false) }
    HomeContent(state, search, start = {
        val only = state.available.singleOrNull()
        if (only != null) learn(only) else choose = true
    }, retry = vm::refresh, errorText = state.error?.let { stringResource(it.messageRes()) })
    if (choose) AlertDialog(onDismissRequest = { choose = false },
        title = { Text("Оқу тілін таңдаңыз") },
        text = {
            Column {
                state.available.forEach { language ->
                    TextButton(onClick = { choose = false; learn(language) }) {
                        Text(stringResource(labels.getValue(language)))
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { choose = false }) { Text("Бас тарту") } })
}

@Composable
internal fun LessonScreen(vm: LearningViewModel, finish: (UUID) -> Unit, home: () -> Unit) {
    val state by vm.state.collectUiState()
    OnceResumed(state.completed) { state.completed?.let(finish) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val exit = {
        if (!state.busy && state.completed == null) {
            if (state.session == null) home() else confirm = true
        }
    }
    BackHandler(onBack = exit)
    LearningContent(state, state.error?.let { stringResource(it.messageRes()) }, exit, vm::onAction)
    if (confirm) ExitLessonDialog({ confirm = false }, home)
}

@Composable
internal fun ExitLessonDialog(cancel: () -> Unit, leave: () -> Unit) {
    AlertDialog(onDismissRequest = cancel, title = { Text("Сабақтан шығасыз ба?") },
        text = { Text("Жауаптарыңыз сақталады. Сабақты кейін жалғастыра аласыз.") },
        confirmButton = { TextButton(onClick = leave) { Text("Шығу") } },
        dismissButton = { TextButton(onClick = cancel) { Text("Жалғастыру") } })
}

@Composable
internal fun ResultScreen(vm: LearningResultViewModel, home: () -> Unit) {
    val state by vm.state.collectUiState()
    Loaded(state.result, vm::retry) { summary ->
        LearningReward(summary.count, summary.xp, summary.dailyPercent, home)
    }
}

@Composable
internal fun StatsScreen(vm: StatisticsViewModel, result: (UUID) -> Unit) {
    val state by vm.state.collectUiState()
    OnceResumed(vm) { vm.onAction(StatisticsUiAction.Refresh) }
    Page(R.string.statistics) {
        Daily(state.today, state.goal, state.totalXp)
        ChooseLanguage(state.language, all = true) { vm.onAction(StatisticsUiAction.Filter(it)) }
        state.vocabulary?.let {
            Text(stringResource(R.string.words_summary, it.total, it.reviewed, it.mastered))
            Text(stringResource(R.string.word_stats, it.due, it.averageMastery))
        }
        Text(stringResource(R.string.week_activity))
        Loaded(state.dailyStats, { vm.onAction(StatisticsUiAction.Refresh) }) { days ->
            days.forEach { Text(stringResource(R.string.activity_day, it.day.toString(), it.reviewCount, it.earnedXp)) }
        }
        Text(stringResource(R.string.session_history))
        if (state.sessions.isEmpty() && state.dailyStats is LoadState.Success) Text(stringResource(R.string.empty_list))
        state.sessions.forEach { lesson ->
            TextButton(onClick = { result(lesson.id) }) {
                Text(stringResource(labels.getValue(lesson.language)) + " · " +
                    DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").format(lesson.startedAt.atZone(
                        state.today?.zoneId ?: ZoneId.systemDefault())))
            }
        }
    }
}

@Composable
internal fun ProfileScreen(vm: ProfileViewModel, settings: () -> Unit) {
    val state by vm.state.collectUiState()
    Page(R.string.profile) {
        if (state.loading || state.saving) CircularProgressIndicator()
        state.profile?.let { profile ->
            var name by remember(profile) { mutableStateOf(profile.displayName) }
            Field(R.string.display_name, name) { name = it }
            Action(R.string.save) { vm.onAction(ProfileUiAction.Rename(name)) }
        }
        Failure(state.error) { vm.onAction(ProfileUiAction.Retry) }
        Action(R.string.settings, settings)
        Action(R.string.logout) { vm.onAction(ProfileUiAction.SignOut) }
    }
}

@Composable
internal fun SettingsScreen(vm: SettingsViewModel) {
    val state by vm.state.collectUiState()
    Page(R.string.settings) {
        if (state.loading || state.saving) CircularProgressIndicator()
        Failure(state.error) { vm.onAction(ProfileUiAction.Retry) }
        state.settings?.let { prefs ->
            var goal by remember(prefs.dailyReviewGoal) { mutableStateOf(prefs.dailyReviewGoal.toString()) }
            var time by remember(prefs.reminderTime) { mutableStateOf(prefs.reminderTime?.toString().orEmpty()) }
            var zone by remember(prefs.zoneId) { mutableStateOf(prefs.zoneId.id) }
            var invalid by remember { mutableStateOf(false) }
            Field(R.string.daily_goal, goal) { goal = it }
            Action(R.string.save) { vm.onAction(ProfileUiAction.UpdateGoal(goal.toIntOrNull() ?: 0)) }
            Text(stringResource(R.string.target_language))
            ChooseLanguage(prefs.translationLanguage, target = true) { it?.let { vm.onAction(ProfileUiAction.ChangeTranslation(it)) } }
            Field(R.string.reminder, time) { time = it; invalid = false }
            if (invalid) Text(stringResource(R.string.invalid_time))
            Action(R.string.save) {
                val parsed = runCatching { LocalTime.parse(time.trim()) }.getOrNull()
                invalid = parsed == null
                if (parsed != null) vm.onAction(ProfileUiAction.UpdateReminder(parsed))
            }
            Action(R.string.clear_reminder) { time = ""; invalid = false; vm.onAction(ProfileUiAction.UpdateReminder(null)) }
            Field(R.string.time_zone, zone) { zone = it }
            Action(R.string.save) { vm.onAction(ProfileUiAction.Zone(zone)) }
        }
    }
}
