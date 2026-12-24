package kz.lexi.feature.home
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.lexi.core.designsystem.*

@Composable
fun HomeContent(
    state: HomeUiState, search: () -> Unit, start: () -> Unit,
    retry: () -> Unit, errorText: String?,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = LexiSpace.screen, vertical = LexiSpace.s8),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("lexi.", Modifier.weight(1f), style = LexiType.heading)
            LexiCharacterBadge(Sticker.Speech, size = 56.dp)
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
                    Text("Бүгін жаңа сөз үйренеміз бе?", color = LexiColors.Muted)
                    if (state.offline) Text("Офлайн режим", style = LexiType.label)
                }
                Surface(shape = LexiShapes.hero, color = LexiColors.Lime) {
                    Column(Modifier.fillMaxWidth().padding(LexiSpace.s20)) {
                        Text("Күндік мақсат", style = LexiType.button)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${day.reviewCount} / $goal", style = LexiType.display)
                                val remaining = goal - day.reviewCount
                                Text(if (remaining > 0) "$remaining жауап қалды" else "Мақсат орындалды!", style = LexiType.label)
                            }
                            LexiAnimatedSticker(Sticker.Speech, StickerMotion.Bounce,
                                Modifier.fillMaxWidth(.39f), size = 108.dp, description = null)
                        }
                        LexiProgressBar(day.reviewCount.toFloat() / goal, "Күндік мақсат", track = LexiColors.White)
                    }
                }
                Surface(onClick = start, enabled = state.canLearn, shape = LexiShapes.hero, color = LexiColors.Peach) {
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
                Surface(shape = LexiShapes.large, color = LexiColors.White) {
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
                    LexiPrimaryButton(if (state.activeLanguage == null) "Оқуды бастау  →" else "Сабақты жалғастыру  →", start)
                    TextButton(onClick = search) { Text("Сөз іздеу") }
                } else LexiPrimaryButton("Сөз іздеу", search)
            }
        }
    }
}
