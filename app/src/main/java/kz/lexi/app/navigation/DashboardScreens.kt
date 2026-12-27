package kz.lexi.app.navigation

import androidx.compose.foundation.layout.*
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.UUID
import kz.lexi.app.R
import kz.lexi.feature.home.HomeContent
import kz.lexi.core.designsystem.*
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
internal fun HomeScreen(vm: HomeViewModel, study: Language, search: () -> Unit, learn: (Language) -> Unit,
                        companion: MascotChoice, daily: @Composable () -> Unit, picker: () -> Unit) {
    val state by vm.state.collectUiState()
    OnceResumed(vm, vm::refresh)
    var choose by remember { mutableStateOf(false) }
    MascotAtmosphere(companion) {
        HomeContent(state.copy(dailyStats=state.dailyStats?.let { it.copy(streakDays=LocalAwards.current?.activity?.current ?: it.streakDays) }), search, companion = companion, choose = picker, daily = daily, start = {
            val only = state.available.singleOrNull()
            if (only != null) learn(only) else choose = true
        }, retry = vm::refresh, errorText = state.error?.let { stringResource(it.messageRes()) })
    }
    if (choose) kz.lexi.core.designsystem.LexiDialog(onDismissRequest = { choose = false },
        title = { Text(stringResource(R.string.v4_dashboard_screens_language)) },
        text = {
            Column {
                state.available.sortedBy { it != study }.forEach { language ->
                    TextButton(onClick = { choose = false; learn(language) }) {
                        Text(stringResource(labels.getValue(language)))
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { choose = false }) { Text(stringResource(R.string.v4_dashboard_screens_cancel)) } })
}

@Composable
internal fun LessonScreen(vm: LearningViewModel, companion: MascotChoice, finish: (UUID, ReviewRating?) -> Unit, home: () -> Unit) {
    val state by vm.state.collectUiState()
    val actor = remember(vm) { MascotAnimationController() }
    LaunchedEffect(state.lastEvent) {
        state.lastRating?.let { actor.send(if (it.isCorrect) MascotEvent.Correct else MascotEvent.Incorrect) }
    }
    OnceResumed(state.completed) { state.completed?.let { finish(it, state.lastRating) } }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val exit = {
        if (!state.busy && state.completed == null) {
            if (state.session == null) home() else confirm = true
        }
    }
    BackHandler(onBack = exit)
    LearningContent(state, state.error?.let { stringResource(it.messageRes()) }, exit, { LexiMascot(companion.type, Modifier.size(62.dp), actor) }, vm::onAction)
    if (confirm) ExitLessonDialog({ confirm = false }, home)
}

@Composable
internal fun ExitLessonDialog(cancel: () -> Unit, leave: () -> Unit) {
    kz.lexi.core.designsystem.LexiDialog(onDismissRequest = cancel, title = { Text(stringResource(R.string.v4_dashboard_screens_exit)) },
        text = { Text(stringResource(R.string.v4_dashboard_screens_keep)) },
        confirmButton = { TextButton(onClick = leave) { Text(stringResource(R.string.v4_dashboard_screens_leave)) } },
        dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.v4_dashboard_screens_resume)) } })
}

@Composable
internal fun ResultScreen(vm: LearningResultViewModel, companion: MascotChoice, rating: ReviewRating?,
                          consumed: () -> Unit, home: () -> Unit) {
    val state by vm.state.collectUiState()
    Loaded(state.result, vm::retry) { summary ->
        val feedback = remember { rating }
        val actor = remember { MascotAnimationController() }
        LaunchedEffect(Unit) {
            feedback?.let { actor.send(if (it.isCorrect) MascotEvent.Correct else MascotEvent.Incorrect) }
            consumed()
        }
        LearningReward(summary.count, summary.xp, summary.dailyPercent, home) {
            LexiMascot(companion.type, Modifier.size(76.dp), actor)
        }
    }
}

@Composable
internal fun StatsScreen(vm: StatisticsViewModel, offline: Boolean, awards: () -> Unit = {}, result: (UUID) -> Unit) {
    val state by vm.state.collectUiState()
    OnceResumed(vm) { vm.onAction(StatisticsUiAction.Refresh) }
    val error = (state.dailyStats as? LoadState.Error)?.error
    StatisticsContent(state.copy(today=state.today?.let { it.copy(streakDays=LocalAwards.current?.activity?.current ?: it.streakDays) }), offline, error?.let { stringResource(it.messageRes()) }, vm::onAction, filter = {
        AwardSummary("stats",awards)
        ChooseLanguage(state.language, all = true) { vm.onAction(StatisticsUiAction.Filter(it)) }
    }) {
        state.sessions.forEach { lesson ->
            TextButton(onClick = { result(lesson.id) }) {
                Text(stringResource(labels.getValue(lesson.language)) + " · " +
                    DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").format(lesson.startedAt.atZone(
                        state.today?.zoneId ?: ZoneId.systemDefault())))
            }
        }
        Text(stringResource(R.string.v4_dashboard_screens_days), style = kz.lexi.core.designsystem.LexiType.button)
        (state.dailyStats as? LoadState.Success)?.data?.asReversed()?.forEach {
            Text(stringResource(R.string.activity_day, it.day.toString(), it.reviewCount, it.earnedXp))
        }
    }
}

@Composable
internal fun ProfileScreen(vm: ProfileViewModel, root: Root.Main, picker: () -> Unit, plan: () -> Unit, awards: () -> Unit = {}, settings: () -> Unit) {
    val state by vm.state.collectUiState()
    ProfileContent(state.copy(streak=LocalAwards.current?.activity?.current ?: state.streak), root.study.localName(), root.session.offline,
        state.error?.let { stringResource(it.messageRes()) }, vm::onAction, settings, picker, plan, rewards = { AwardSummary("profile",awards) })
}

@Composable
internal fun SettingsScreen(vm: SettingsViewModel, root: Root.Main, back: () -> Unit, logout: () -> Unit, reminder: Boolean = false) {
    val state by vm.state.collectUiState()
    SettingsContent(state, root.study, { it.localName() }, root.session.offline,
        state.error?.let { stringResource(it.messageRes()) }, vm::onAction, back, logout, reminder)
}
