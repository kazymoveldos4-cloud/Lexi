package kz.lexi.app.navigation

import androidx.compose.foundation.layout.*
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
    Page(R.string.home) {
        if (state.loading) CircularProgressIndicator()
        state.profile?.let { Text(it.displayName, style = MaterialTheme.typography.headlineSmall) }
        if (state.offline) Text(stringResource(R.string.offline_mode))
        Daily(state.dailyStats, state.dailyGoal, state.totalXp)
        state.dueWordsCount?.let { Text(stringResource(R.string.due_summary, it, state.newWords)) }
        Failure(state.error, vm::refresh)
        Action(R.string.search, search)
        if (state.canLearn) {
            Text(stringResource(R.string.learning))
            (state.activeLanguage?.let { listOf(it) } ?: Language.studyLanguages).forEach { lang ->
                Action(labels.getValue(lang)) { learn(lang) }
            }
        } else if (!state.loading && state.error == null) Text(stringResource(R.string.no_cards))
    }
}

@Composable
internal fun LessonScreen(vm: LearningViewModel, finish: (UUID) -> Unit) {
    val state by vm.state.collectUiState()
    OnceResumed(state.completed) { state.completed?.let(finish) }
    Page(R.string.learning) {
        if (state.busy) CircularProgressIndicator()
        if (state.empty) Text(stringResource(R.string.no_cards))
        state.session?.let { Text(stringResource(labels.getValue(it.language))) }
        state.currentWord?.let { word ->
            Text(stringResource(R.string.card_number, state.position, state.total, state.earnedXp ?: 0L))
            Text(word.text, style = MaterialTheme.typography.headlineMedium)
            state.progress?.let { Text(stringResource(R.string.review_progress, it.masteryPercent)) }
            if (state.revealed) Text(word.translation)
            if (!state.busy && state.pending == null && state.error == null) {
                Action(if (state.revealed) R.string.hide_answer else R.string.show_answer) {
                    vm.onAction(LearningUiAction.Reveal)
                }
                if (state.revealed) ReviewRating.entries.forEach { rating ->
                    Action(when (rating) {
                        ReviewRating.AGAIN -> R.string.again
                        ReviewRating.HARD -> R.string.hard
                        ReviewRating.GOOD -> R.string.good
                        ReviewRating.EASY -> R.string.easy
                    }) { vm.onAction(LearningUiAction.Rate(rating)) }
                }
            }
        }
        if (state.pending != null && !state.busy) Action(R.string.try_again) { vm.onAction(LearningUiAction.RetryPending) }
        if (state.pending == null) Failure(state.error) { vm.onAction(LearningUiAction.Retry) }
        else Failure(state.error)
        if (!state.busy && state.pending == null && state.session != null && state.completed == null)
            Action(R.string.finish) { vm.onAction(LearningUiAction.Finish) }
    }
}

@Composable
internal fun ResultScreen(vm: LearningResultViewModel, home: () -> Unit, next: (Language) -> Unit) {
    val state by vm.state.collectUiState()
    Page(R.string.result) {
        Loaded(state.result, vm::retry) { summary ->
            Text(stringResource(R.string.lesson_score, summary.count, summary.correct, summary.xp, summary.duration.seconds))
            if (summary.progress.isNotEmpty()) Text(stringResource(R.string.review_progress,
                summary.progress.map { it.masteryPercent }.average().toInt()))
            Action(R.string.next_lesson) { next(summary.lesson.language) }
        }
        Action(R.string.to_home, home)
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
