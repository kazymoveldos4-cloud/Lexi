package kz.lexi.feature.statistics

import androidx.compose.ui.res.stringResource

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kz.lexi.core.designsystem.*
import kz.lexi.core.presentation.LoadState

@Composable
fun StatisticsContent(
    state: StatisticsUiState, offline: Boolean, error: String?,
    send: (StatisticsUiAction) -> Unit, filter: @Composable () -> Unit, history: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(LexiSpace.screen),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.v4_statistics_content_title), Modifier.semantics { heading() }, style = LexiType.heading)
        if (offline) Text(stringResource(R.string.v4_statistics_content_offline))
        if (error != null) {
            LexiErrorState(error, { send(StatisticsUiAction.Refresh) })
            return@Column
        }
        if (state.today == null || state.dailyStats is LoadState.Loading) {
            LexiLoadingState()
            return@Column
        }
        val day = state.today
        Text(stringResource(R.string.v4_statistics_content_periods, day.day), color = Adaptive.Muted)
        Row(Modifier.fillMaxWidth().background(Adaptive.White, LexiShapes.large).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf(1, 7, 30).forEach { days ->
                LexiChip(stringResource(R.string.v4_statistics_content_days, days), state.periodDays == days, { send(StatisticsUiAction.Period(days)) })
            }
        }
        if (state.periods.size == 3) {
            val names = listOf(stringResource(R.string.v4_statistics_content_before), stringResource(R.string.v4_statistics_content_previous), stringResource(R.string.v4_statistics_content_current))
            LexiBentoCard {
                LexiProgressChart(state.periods.mapIndexed { i, xp -> XpColumn(names[i], xp) })
            }
        }
        if (state.sessions.isEmpty() && state.language == null && state.totalXp == 0L && day.reviewCount == 0)
            Text(stringResource(R.string.v4_statistics_content_empty))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LexiMetric(stringResource(R.string.v4_statistics_content_xp, state.totalXp ?: "—"), stringResource(R.string.v4_statistics_content_total), Adaptive.Lime, Modifier.weight(1f))
            LexiMetric(stringResource(R.string.v4_statistics_content_days_streak, day.streakDays), stringResource(R.string.v4_statistics_content_streak), Adaptive.Peach, Modifier.weight(1f))
        }
        val goal = state.goal ?: return@Column
        LexiProgressCard(stringResource(R.string.v4_statistics_content_goal, day.reviewCount, goal), day.reviewCount.toFloat() / goal)
        Text(stringResource(R.string.v4_statistics_content_earned, day.earnedXp))
        Text(stringResource(R.string.v4_statistics_content_words), style = LexiType.heading)
        filter()
        state.vocabulary?.let {
            Text(stringResource(R.string.v4_statistics_content_mastery, it.total, it.reviewed, it.mastered))
            Text(stringResource(R.string.v4_statistics_content_due, it.due, "%.1f".format(java.util.Locale.forLanguageTag("kk"), it.averageMastery)))
        }
        Text(stringResource(R.string.v4_statistics_content_sessions, state.sessions.size), style = LexiType.button)
        history()
    }
}
