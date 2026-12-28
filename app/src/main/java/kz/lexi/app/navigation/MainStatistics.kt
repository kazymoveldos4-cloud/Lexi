package kz.lexi.app.navigation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kz.lexi.app.R
import kz.lexi.core.designsystem.*
import kz.lexi.core.presentation.LoadState
import kz.lexi.feature.statistics.StatisticsUiState

internal fun weekXp(state: StatisticsUiState): List<Long> {
    val today = state.today?.day ?: return List(7) { 0L }
    val monday = today.minusDays(today.dayOfWeek.value - 1L)
    val totals = (state.dailyStats as? LoadState.Success)?.data.orEmpty().associate { it.day to it.earnedXp }
    return List(7) { totals[monday.plusDays(it.toLong())] ?: 0L }
}

@Composable private fun Bars(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp), content = content)
}

@Composable private fun Bar(type: MascotType, height: Int, width: Dp, content: @Composable ColumnScope.() -> Unit) {
    val color = type.accent
    Column(Modifier.width(width), horizontalAlignment = Alignment.CenterHorizontally) {
        if (height > 26) LexiMascot(type, Modifier.size(width.coerceAtMost(66.dp)), onTap = null)
        Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(
            color.copy(alpha = .85f), color.copy(alpha = .02f))), RoundedCornerShape(28.dp))
            .heightIn(min = height.dp).padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

@Composable internal fun StatsMain(state: StatisticsUiState, ranking: () -> Unit, history: () -> Unit, awards: () -> Unit) {
    val data = LocalAwards.current
    val xp = weekXp(state)
    val days = listOf("Дс","Сс","Ср","Бс","Жм","Сб","Жс")
    val type = LocalCompanion.current.type
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 14.dp, bottom = 12.dp)) {
        Column(Modifier.padding(horizontal = 24.dp)) {
            MainTitle("Статистика", R.drawable.main_ranking, "Рейтинг", ranking)
            Text("Осы апта", style = LexiType.button)
            Text("${xp.sum()} XP", style = LexiType.display)
            Text("${data?.activity?.current ?: state.streak ?: 0} күн қатарынан", style = LexiType.label)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 19.dp, vertical = 12.dp)) {
            val width = ((maxWidth - 24.dp) / 7).coerceAtLeast(36.dp)
            Bars {
                xp.forEachIndexed { i, value ->
                    Column(Modifier.width(width).heightIn(min = 300.dp)
                        .semantics(mergeDescendants = true) { contentDescription = "${days[i]} · $value XP" },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                        val h = if (value == 0L) 26 else 65 + (160.0 * value / xp.max()).toInt()
                        Bar(type, h, width) {
                            if (value > 0) Text(value.toString(), style = LexiType.button, color = Color.White)
                        }
                        Text(days[i], style = LexiType.label)
                    }
                }
            }
        }
        Column(Modifier.padding(horizontal = 24.dp)) {
            Panel(70, click = history) {
                Row {
                    listOf("${state.vocabulary?.mastered ?: 0} сөз" to "Үйренген",
                        "${data?.values?.get(Award.Lessons) ?: 0} сабақ" to "Аяқталған").forEach { (count, label) ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(count, style = LexiType.section)
                            Text(label, style = LexiType.caption, color = Adaptive.supporting)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Panel(122, radius = 24, click = awards) {
                Row {
                    Text("Жетістіктер", Modifier.weight(1f), style = LexiType.section)
                    Text("${data?.detected?.size ?: 0} / ${Award.entries.size}", color = type.accent, style = LexiType.label)
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    MascotType.entries.forEach { mascot ->
                        LexiMascot(mascot, Modifier.weight(1f).height(54.dp), active = false, onTap = null)
                    }
                }
            }
        }
    }
}

internal data class RankedLearner(val rank: Int, val name: String, val type: MascotType, val xp: Long, val mine: Boolean)

@Composable internal fun RankingMain(rows: List<RankedLearner>, back: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 14.dp)) {
        Box(Modifier.padding(horizontal = 24.dp)) { MainTitle("Рейтинг", R.drawable.main_chart, "Статистикаға оралу", back) }
        if (rows.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 90.dp)) {
                Panel(92, click = back) {
                    Text("Рейтинг әзірге қолжетімсіз", style = LexiType.button)
                    Text("Статистикаға оралу", color = Adaptive.action, style = LexiType.label)
                }
            }
            return@Column
        }
        val sorted = rows.sortedBy { it.rank }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 16.dp)) {
            val width = ((maxWidth - 16.dp) / 5).coerceAtLeast(58.dp)
            Bars {
                sorted.take(5).asReversed().forEachIndexed { i, row ->
                    Bar(row.type, 160 + i * 34, width) {
                        Text(if (row.mine) "Сен" else row.name, Modifier.background(
                            if (row.mine) row.type.accent else Adaptive.panel, CircleShape).padding(5.dp),
                            color = if (row.mine) Color.White else Adaptive.text, style = LexiType.caption)
                        Text(row.rank.toString(), style = LexiType.display)
                        Text("${row.xp} XP", style = LexiType.label)
                    }
                }
            }
        }
        if (sorted.size > 5) Box(Modifier.padding(horizontal = 24.dp)) {
            Panel(48, radius = 24) {
                sorted.drop(5).forEach { row ->
                    Row(Modifier.fillMaxWidth().background(if (row.mine) Adaptive.selected else Color.Transparent,
                        CircleShape).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(row.rank.toString(), style = LexiType.label)
                        LexiMascot(row.type, Modifier.size(34.dp), active = false, onTap = null)
                        Text(if (row.mine) "Сен" else row.name, Modifier.weight(1f))
                        Text("${row.xp} XP", style = LexiType.label)
                    }
                }
            }
        }
    }
}
