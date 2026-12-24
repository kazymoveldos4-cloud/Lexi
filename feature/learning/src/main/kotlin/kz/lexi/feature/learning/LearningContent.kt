package kz.lexi.feature.learning

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Duration
import kz.lexi.core.designsystem.*
import kz.lexi.core.model.*

private fun Duration.label() = if (toDays() > 0) "${toDays()} күн" else "${toMinutes()} мин"

@Composable
private fun Ratings(state: LearningUiState, enabled: Boolean, send: (LearningUiAction) -> Unit) {
    Text("Қаншалықты оңай болды?", Modifier.padding(vertical = 16.dp), style = LexiType.button)
    val labels = listOf("Қайта", "Қиын", "Жақсы", "Оңай")
    val colors = listOf(LexiColors.Rose, LexiColors.Peach, LexiColors.Sky, LexiColors.Lime)
    val ratings = listOf(ReviewRating.AGAIN, ReviewRating.HARD, ReviewRating.GOOD, ReviewRating.EASY)
    for (base in listOf(0, 2)) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in base..base + 1) {
                val rating = ratings[i]
                Surface(onClick = { send(LearningUiAction.Rate(rating)) }, enabled = enabled,
                    modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 72.dp),
                    shape = LexiShapes.card, color = colors[i], contentColor = LexiColors.Ink) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(labels[i], style = LexiType.button)
                        state.intervals[rating]?.let { Text(it.label(), style = LexiType.label) }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
fun LearningContent(
    state: LearningUiState, error: String?, exit: () -> Unit,
    companion: @Composable () -> Unit = {}, send: (LearningUiAction) -> Unit,
) {
    val word = state.currentWord
    val ready = !state.busy && state.pending == null && error == null && state.completed == null
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = LexiSpace.screen, vertical = 16.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            IconButton(exit, Modifier.align(Alignment.CenterStart).semantics { contentDescription = "Сабақтан шығу" },
                enabled = !state.busy) { Text("×", style = LexiType.heading) }
            Box(Modifier.align(Alignment.CenterEnd)) { companion() }
            if (word != null) Text("${state.position} / ${state.total}", style = LexiType.label)
        }
        if (word != null) {
            LexiProgressBar(state.position.toFloat() / state.total.coerceAtLeast(1), "Сабақ барысы")
            Text("Сөзді қайталау", Modifier.padding(vertical = 20.dp).semantics { heading() }, style = LexiType.heading)
            key(word.id) {
                LexiFlipCard(word.id, state.revealed, ready, { send(LearningUiAction.Reveal) },
                    controls = { settled, flip ->
                        if (state.pending == null && error == null) {
                            if (state.revealed && settled) Ratings(state, ready, send)
                            else {
                                Spacer(Modifier.height(24.dp))
                                LexiPrimaryButton("Жауабын көру", flip, enabled = ready && settled)
                            }
                        }
                    }) { back ->
                    Surface(Modifier.fillMaxWidth(), shape = LexiShapes.hero,
                        color = if (back) LexiColors.Lilac else LexiColors.Lime, contentColor = LexiColors.Ink) {
                        Column(Modifier.heightIn(min = 290.dp).padding(24.dp), verticalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.padding(top = 16.dp)) {
                                val title = if (back) word.translation else word.text
                                Text(title, style = if (title.length > 14) LexiType.heading
                                    else LexiType.display.copy(fontSize = 48.sp, lineHeight = 56.sp))
                                val subtitle = listOfNotNull(word.text.takeIf { back }, word.transcription).joinToString(" · ")
                                if (subtitle.isNotEmpty()) Text(subtitle, style = LexiType.button)
                            }
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(if (back) "Қазақша" else "Аудармасын көру", Modifier.weight(1f), style = LexiType.label)
                                LexiSticker(Sticker.Pencil, size = 88.dp, description = null)
                            }
                        }
                    }
                }
            }
        }
        when {
            state.empty -> LexiEmptyState("Қазір қайталайтын сөз жоқ") { LexiPrimaryButton("Басты бетке", exit) }
            error != null -> LexiErrorState(error, { send(LearningUiAction.Retry) })
            state.busy || state.completed != null || word == null -> LexiLoadingState()
            state.pending != null -> LexiPrimaryButton("Қайта көру", { send(LearningUiAction.RetryPending) })
        }
    }
}

@Composable
fun LearningReward(count: Int, xp: Long, percent: Int, home: () -> Unit, companion: @Composable () -> Unit = {}) {
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) { fade.animateTo(1f, tween(LexiMotion.Screen, delayMillis = 250)) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(LexiSpace.screen),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Керемет!", Modifier.semantics { heading() }, style = LexiType.display)
                Text("Бүгінгі жаттығу аяқталды.", color = LexiColors.Muted)
            }
            companion()
        }
        Surface(shape = LexiShapes.hero, color = LexiColors.Lime) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                LexiAnimatedSticker(Sticker.Star, StickerMotion.RewardPop, size = 172.dp, description = null)
                Text("+$xp XP", style = LexiType.display)
            }
        }
        Row(Modifier.graphicsLayer { alpha = fade.value }.height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("$count" to "Қайталанған сөз", "$percent%" to "Күндік мақсат").forEachIndexed { index, pair ->
                Surface(Modifier.weight(1f).fillMaxHeight(), shape = LexiShapes.large,
                    color = if (index == 0) LexiColors.Lilac else LexiColors.Sky) {
                    Column(Modifier.padding(16.dp)) {
                        Text(pair.first, style = LexiType.heading)
                        Text(pair.second, style = LexiType.label)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        LexiPrimaryButton("Басты бетке", home)
    }
}
