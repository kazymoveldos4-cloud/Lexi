package kz.lexi.feature.learning

import androidx.compose.ui.res.stringResource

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

@Composable
private fun Duration.label() = if (toDays() > 0) stringResource(R.string.v4_learning_content_days, toDays()) else stringResource(R.string.v4_learning_content_minutes, toMinutes())

@Composable
private fun Ratings(state: LearningUiState, enabled: Boolean, send: (LearningUiAction) -> Unit) {
    Text(stringResource(R.string.v4_learning_content_prompt), Modifier.padding(vertical = 16.dp), style = LexiType.button)
    val labels = listOf(stringResource(R.string.v4_learning_content_again), stringResource(R.string.v4_learning_content_hard), stringResource(R.string.v4_learning_content_good), stringResource(R.string.v4_learning_content_easy))
    val colors = listOf(Adaptive.Rose, Adaptive.Peach, Adaptive.Sky, Adaptive.Lime)
    val ratings = listOf(ReviewRating.AGAIN, ReviewRating.HARD, ReviewRating.GOOD, ReviewRating.EASY)
    for (base in listOf(0, 2)) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in base..base + 1) {
                val rating = ratings[i]
                Surface(onClick = { send(LearningUiAction.Rate(rating)) }, enabled = enabled,
                    modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 72.dp),
                    shape = LexiShapes.card, color = colors[i], contentColor = Adaptive.Ink) {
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
            val exitLabel = stringResource(R.string.v4_learning_content_exit)
            IconButton(exit, Modifier.align(Alignment.CenterStart).semantics { contentDescription = exitLabel },
                enabled = !state.busy) { Text("×", style = LexiType.heading) }
            Box(Modifier.align(Alignment.CenterEnd)) { companion() }
            if (word != null) Text("${state.position} / ${state.total}", style = LexiType.label)
        }
        if (word != null) {
            LexiProgressBar(state.position.toFloat() / state.total.coerceAtLeast(1), stringResource(R.string.v4_learning_content_progress))
            Text(stringResource(R.string.v4_learning_content_title), Modifier.padding(vertical = 20.dp).semantics { heading() }, style = LexiType.heading)
            key(word.id) {
                LexiFlipCard(word.id, state.revealed, ready, { send(LearningUiAction.Reveal) },
                    controls = { settled, flip ->
                        if (state.pending == null && error == null) {
                            if (state.revealed && settled) Ratings(state, ready, send)
                            else {
                                Spacer(Modifier.height(24.dp))
                                LexiPrimaryButton(stringResource(R.string.v4_learning_content_reveal), flip, enabled = ready && settled)
                            }
                        }
                    }) { back ->
                    Surface(Modifier.fillMaxWidth(), shape = LexiShapes.hero,
                        color = if (back) Adaptive.Lilac else Adaptive.Lime, contentColor = Adaptive.Ink) {
                        Column(Modifier.heightIn(min = 290.dp).padding(24.dp), verticalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.padding(top = 16.dp)) {
                                val title = if (back) word.translation else word.text
                                Text(title, style = if (title.length > 14) LexiType.heading
                                    else LexiType.display.copy(fontSize = 48.sp, lineHeight = 56.sp))
                                val subtitle = listOfNotNull(word.text.takeIf { back }, word.transcription).joinToString(" · ")
                                if (subtitle.isNotEmpty()) Text(subtitle, style = LexiType.button)
                            }
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(if (back) stringResource(R.string.v4_learning_content_translation) else stringResource(R.string.v4_learning_content_flip), Modifier.weight(1f), style = LexiType.label)
                            }
                        }
                    }
                }
            }
        }
        when {
            state.empty -> LexiEmptyState(stringResource(R.string.v4_learning_content_empty)) { LexiPrimaryButton(stringResource(R.string.v4_learning_content_home), exit) }
            error != null -> LexiErrorState(error, { send(LearningUiAction.Retry) })
            state.busy || state.completed != null || word == null -> LexiLoadingState()
            state.pending != null -> LexiPrimaryButton(stringResource(R.string.v4_learning_content_retry), { send(LearningUiAction.RetryPending) })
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
                Text(stringResource(R.string.v4_learning_content_praise), Modifier.semantics { heading() }, style = LexiType.display)
                Text(stringResource(R.string.v4_learning_content_finished), color = Adaptive.Muted)
            }
            companion()
        }
        Surface(shape = LexiShapes.hero, color = Adaptive.Lime) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.v4_learning_content_xp, xp), style = LexiType.display)
            }
        }
        Row(Modifier.graphicsLayer { alpha = fade.value }.height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("$count" to stringResource(R.string.v4_learning_content_reviewed), "$percent%" to stringResource(R.string.v4_learning_content_goal)).forEachIndexed { index, pair ->
                Surface(Modifier.weight(1f).fillMaxHeight(), shape = LexiShapes.large,
                    color = if (index == 0) Adaptive.Lilac else Adaptive.Sky) {
                    Column(Modifier.padding(16.dp)) {
                        Text(pair.first, style = LexiType.heading)
                        Text(pair.second, style = LexiType.label)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        LexiPrimaryButton(stringResource(R.string.v4_learning_content_home), home)
    }
}
