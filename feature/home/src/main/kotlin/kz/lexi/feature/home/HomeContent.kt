package kz.lexi.feature.home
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
    companion: MascotChoice? = null, choose: () -> Unit = {},
) {
    val ink = LocalContentColor.current
    val dark = companion != null && ink == Color.White
    val cardInk = if (dark) Color.White else LexiColors.Ink
    val panel = if (dark) Color(0xFF252630) else LexiColors.White
    val button = if (dark) lerp(Color.White, companion!!.type.accent, .38f) else LexiColors.action
    val buttonText = if (dark) LexiColors.Ink else Color.White
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = LexiSpace.screen, vertical = LexiSpace.s8),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("lexi.", Modifier.weight(1f), style = LexiType.heading)
            if (companion == null) LexiCharacterBadge(Sticker.Speech, size = 56.dp)
            else TextButton(choose) { Text("Серік · ${companion.type.name}  ›", color = ink) }
        }
        when {
            state.loading -> LexiLoadingState()
            errorText != null -> LexiErrorState(errorText, retry)
            else -> {
                val day = state.dailyStats ?: return@Column
                val goal = state.dailyGoal ?: return@Column
                val due = state.dueWordsCount ?: return@Column
                Column {
                    Text("Сәлем, ${state.profile?.displayName.orEmpty()}!", Modifier.semantics { heading() },
                        style = LexiType.heading.copy(fontSize = 32.sp))
                    Text("Бүгін жаңа сөз үйренеміз бе?", color = if (companion == null) LexiColors.Muted else ink)
                    if (state.offline) Text("Офлайн режим", style = LexiType.label)
                }
                Surface(shape = LexiShapes.hero, color = companion?.let {
                    lerp(panel, it.type.accent, if (dark) .23f else .36f)
                } ?: LexiColors.Lime, contentColor = cardInk) {
                    Column(Modifier.fillMaxWidth().padding(LexiSpace.s20)) {
                        Text("Күндік мақсат", style = LexiType.button)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${day.reviewCount} / $goal", style = LexiType.display)
                                val remaining = goal - day.reviewCount
                                Text(if (remaining > 0) "$remaining жауап қалды" else "Мақсат орындалды!", style = LexiType.label)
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
                        LexiProgressBar(day.reviewCount.toFloat() / goal, "Күндік мақсат", track = if (dark) button else LexiColors.White)
                    }
                }
                Surface(onClick = start, enabled = state.canLearn, shape = LexiShapes.hero, color = if (dark) panel else LexiColors.Peach, contentColor = cardInk) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = LexiSpace.s20, vertical = LexiSpace.s8),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("$due сөз", style = LexiType.heading)
                            Text(if (due == 0) "Қазір қайталайтын сөз жоқ" else "Қайталауға дайын", style = LexiType.label)
                            if (state.newWords > 0) Text("Жаңа сөздер: ${state.newWords}", style = LexiType.caption)
                        }
                        LexiCharacterBadge(Sticker.Book, size = 80.dp)
                    }
                }
                Surface(shape = LexiShapes.large, color = panel, contentColor = cardInk) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Жетістіктер", style = LexiType.button)
                            Text("${state.totalXp} XP · ${day.streakDays} күн қатарынан", style = LexiType.label)
                            Text("Бүгін ${day.earnedXp} XP", style = LexiType.caption)
                        }
                        LexiCharacterBadge(Sticker.Owl, size = 52.dp)
                        LexiCharacterBadge(Sticker.Drop, size = 52.dp)
                    }
                }
                if (state.canLearn) {
                    LexiPrimaryButton(if (state.activeLanguage == null) "Оқуды бастау  →" else "Сабақты жалғастыру  →", start, fill = button, foreground = buttonText)
                    TextButton(onClick = search) { Text("Сөз іздеу", color = ink) }
                } else LexiPrimaryButton("Сөз іздеу", search, fill = button, foreground = buttonText)
            }
        }
    }
}
