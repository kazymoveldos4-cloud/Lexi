package kz.lexi.core.designsystem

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

data class XpColumn(val label: String, val xp: Long) {
    init { require(xp >= 0) }
}

fun chartFractions(columns: List<XpColumn>): List<Float> {
    val maximum = columns.maxOfOrNull { it.xp }?.coerceAtLeast(1L) ?: return emptyList()
    return columns.map { (it.xp.toDouble() / maximum).toFloat() }
}

@Composable
fun LexiProgressChart(columns: List<XpColumn>, modifier: Modifier = Modifier,
                      animate: Boolean = android.animation.ValueAnimator.areAnimatorsEnabled()) {
    if (columns.isEmpty()) return
    require(columns.size == 3)
    val colors = listOf(Adaptive.Lime, LocalCompanion.current.type.accent, Adaptive.action)
    val fractions = chartFractions(columns)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        columns.forEachIndexed { index, bar ->
            val barLabel = stringResource(R.string.v4_lexi_progress_chart_bar, bar.label, bar.xp)
            val growth = remember(columns, animate) { Animatable(if (animate) 0f else 1f) }
            LaunchedEffect(growth) {
                if (animate) growth.animateTo(1f, tween(LexiMotion.ChartStart + index * 75))
            }
            Column(Modifier.weight(1f).clearAndSetSemantics {
                contentDescription = barLabel
            }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(156.dp), contentAlignment = Alignment.BottomCenter) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.fillMaxWidth().height(152.dp * fractions[index] * growth.value)
                            .background(colors[index], LexiShapes.large))
                    }
                }
                Text(stringResource(R.string.v4_lexi_progress_chart_xp, bar.xp), Modifier.padding(top = 8.dp), style = LexiType.button)
                Text(bar.label, style = LexiType.label)
            }
        }
    }
}

@Composable
fun LexiAchievementsPanel() {
    Surface(shape = LexiShapes.large, color = Adaptive.White) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.v4_lexi_progress_chart_achievements), style = LexiType.button)
            Text(stringResource(R.string.v4_lexi_progress_chart_coming), color = Adaptive.Muted)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf(Sticker.Speech, Sticker.Book, Sticker.Owl, Sticker.Drop).forEach {
                    LexiSticker(it, Modifier.weight(1f), size = 56.dp, description = null)
                }
            }
        }
    }
}

@Composable
fun LexiMetric(value: String, label: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Surface(modifier, shape = LexiShapes.large, color = color, contentColor = Adaptive.Ink) {
        Column(Modifier.padding(16.dp)) {
            AnimatedContent(value, transitionSpec = {
                fadeIn(tween(LexiMotion.Micro)) togetherWith fadeOut(tween(LexiMotion.Press))
            }, label = "metric") { Text(it, style = LexiType.heading) }
            Text(label, style = LexiType.label)
        }
    }
}
