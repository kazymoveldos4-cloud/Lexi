package kz.lexi.feature.home

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.lexi.core.designsystem.*

@Composable
fun HomeContent(
    state: HomeUiState, search: () -> Unit, start: () -> Unit,
    retry: () -> Unit, errorText: String?,
    companion: MascotChoice? = null, choose: () -> Unit = {}, daily: @Composable () -> Unit = {},
) {
    val ink = LocalContentColor.current
    val dark = companion != null && ink == Color.White
    val cardInk = ink
    val panel = Adaptive.panel
    val button = Adaptive.action
    val buttonText = androidx.compose.material3.MaterialTheme.colorScheme.onPrimary
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = LexiSpace.screen, vertical = LexiSpace.s8),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.v4_home_content_brand), Modifier.weight(1f), style = LexiType.heading)
            if (companion == null) LexiCharacterBadge(Sticker.Speech, size = 56.dp)
            else TextButton(choose) { Text(stringResource(R.string.v4_home_content_picker, companion.type.name), color = ink) }
        }
        when {
            state.loading -> LexiLoadingState()
            errorText != null -> LexiErrorState(errorText, retry)
            else -> {
                val day = state.dailyStats ?: return@Column
                val goal = state.dailyGoal ?: return@Column
                val due = state.dueWordsCount ?: return@Column
                Column {
                    Text(stringResource(R.string.v4_home_content_hello, state.profile?.displayName.orEmpty()), Modifier.semantics { heading() },
                        style = LexiType.heading.copy(fontSize = 32.sp))
                    Text(stringResource(R.string.v4_home_content_prompt), color = if (companion == null) Adaptive.Muted else ink)
                    if (state.offline) Text(stringResource(R.string.v4_home_content_offline), style = LexiType.label)
                }
                Surface(shape = LexiShapes.hero, color = companion?.let {
                    lerp(panel, it.type.accent, if (dark) .23f else .36f)
                } ?: Adaptive.Lime, contentColor = cardInk) {
                    Column(Modifier.fillMaxWidth().padding(LexiSpace.s20)) {
                        Text(stringResource(R.string.v4_home_content_goal), style = LexiType.button)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${day.reviewCount} / $goal", style = LexiType.display)
                                val remaining = goal - day.reviewCount
                                Text(if (remaining > 0) stringResource(R.string.v4_home_content_remaining, remaining) else stringResource(R.string.v4_home_content_completed), style = LexiType.label)
                            }
                            if (companion == null) {
                                LexiAnimatedSticker(Sticker.Speech, StickerMotion.Bounce,
                                    Modifier.fillMaxWidth(.39f), size = 108.dp, description = null)
                            } else {
                                val actor = remember(companion.type) { MascotAnimationController() }
                                LaunchedEffect(actor) { actor.send(MascotEvent.Welcome) }
                                LexiMascot(companion.type, Modifier.fillMaxWidth(.42f).height(116.dp), actor)
                            }
                        }
                        LexiProgressBar(day.reviewCount.toFloat() / goal, stringResource(R.string.v4_home_content_goal), track = panel)
                    }
                }
                Surface(onClick = start, enabled = state.canLearn, shape = LexiShapes.hero, color = if (dark) panel else Adaptive.Peach, contentColor = cardInk) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = LexiSpace.s20, vertical = LexiSpace.s8),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.v4_home_content_due, due), style = LexiType.heading)
                            Text(if (due == 0) stringResource(R.string.v4_home_content_empty) else stringResource(R.string.v4_home_content_ready), style = LexiType.label)
                            if (state.newWords > 0) Text(stringResource(R.string.v4_home_content_fresh, state.newWords), style = LexiType.caption)
                        }
                    }
                }
                Surface(shape = LexiShapes.large, color = panel, contentColor = cardInk) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.v4_home_content_achievements), style = LexiType.button)
                            Text(stringResource(R.string.v4_home_content_streak, state.totalXp ?: "—", day.streakDays), style = LexiType.label)
                            Text(stringResource(R.string.v4_home_content_today, day.earnedXp), style = LexiType.caption)
                        }
                    }
                }
                daily()
                if (state.canLearn) {
                    LexiPrimaryButton(if (state.activeLanguage == null) stringResource(R.string.v4_home_content_start) else stringResource(R.string.v4_home_content_resume), start, fill = button, foreground = buttonText)
                    TextButton(onClick = search) { Text(stringResource(R.string.v4_home_content_search), color = ink) }
                } else LexiPrimaryButton(stringResource(R.string.v4_home_content_search), search, fill = button, foreground = buttonText)
            }
        }
    }
}
