package kz.lexi.feature.statistics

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
        Text("Статистика", Modifier.semantics { heading() }, style = LexiType.heading)
        if (offline) Text("Офлайн режим")
        if (error != null) {
            LexiErrorState(error, { send(StatisticsUiAction.Refresh) })
            return@Column
        }
        if (state.today == null || state.dailyStats is LoadState.Loading) {
            LexiLoadingState()
            return@Column
        }
        val day = state.today
        Text("Үш кезеңдегі XP · ${day.day} дейін", color = LexiColors.Muted)
        Row(Modifier.fillMaxWidth().background(LexiColors.White, LexiShapes.large).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf(1, 7, 30).forEach { days ->
                LexiChip("$days күн", state.periodDays == days, { send(StatisticsUiAction.Period(days)) })
            }
        }
        if (state.periods.size == 3) {
            val names = listOf("Алдыңғы", "Өткен", "Қазіргі")
            LexiProgressChart(state.periods.mapIndexed { i, xp -> XpColumn(names[i], xp) })
        }
        if (state.sessions.isEmpty() && state.language == null && state.totalXp == 0L && day.reviewCount == 0)
            Text("Әзірге аяқталған сабақ жоқ.")
        LexiAchievementsPanel()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LexiMetric("${state.totalXp} XP", "Барлығы", LexiColors.Lime, Modifier.weight(1f))
            LexiMetric("${day.streakDays} күн", "Үздіксіз оқу", LexiColors.Peach, Modifier.weight(1f))
        }
        val goal = state.goal ?: return@Column
        Text("Күндік мақсат · ${day.reviewCount} / $goal", style = LexiType.button)
        LexiProgressBar(day.reviewCount.toFloat() / goal, "Күндік мақсат")
        Text("Бүгін +${day.earnedXp} XP")
        Text("Сөздер мен сабақтар", style = LexiType.heading)
        filter()
        state.vocabulary?.let {
            Text("Сақталған сөздер · ${it.total}\nҚайталанған · ${it.reviewed}\nТолық меңгерілген · ${it.mastered}")
            Text("Қайталауға дайын · ${it.due}\nОрташа меңгеру · ${"%.1f".format(java.util.Locale.forLanguageTag("kk"), it.averageMastery)}%")
        }
        Text("Аяқталған сабақтар · ${state.sessions.size}", style = LexiType.button)
        history()
    }
}
