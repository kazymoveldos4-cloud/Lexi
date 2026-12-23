package kz.lexi.core.designsystem

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview

@Preview(locale = "kk", widthDp = 393, heightDp = 1120)
@Preview(locale = "kk", widthDp = 320, heightDp = 1450, fontScale = 1.4f)
@Composable
private fun ComponentsPreview() {
    LexiTheme {
        Surface(color = LexiColors.background) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(LexiSpace.s12)) {
                LexiTopBar("Сөздік", actions = {
                    LexiIconButton("Сөз қосу", {}) { Text("+", style = LexiType.heading) }
                })
                Column(Modifier.padding(horizontal = LexiSpace.screen), verticalArrangement = Arrangement.spacedBy(LexiSpace.s12)) {
                    Text("lexi.", style = LexiType.display)
                    LexiTextField("Ә Ғ Қ Ң Ө Ұ Ү Һ І", {}, "Сөз")
                    LexiPasswordField("", {}, false, {})
                    LexiPrimaryButton("Кіру", {})
                    LexiSecondaryButton("Бастау", {})
                    LexiCard(Modifier.fillMaxWidth(), LexiColors.Sky) {
                        Text("Water", style = LexiType.button)
                        Text("Су", style = LexiType.body)
                    }
                    LexiProgressBar(.6f, "Күндік мақсат")
                    Row(horizontalArrangement = Arrangement.spacedBy(LexiSpace.s8)) {
                        LexiChip("Бүгін", true, {})
                        LexiChip("Апта", false, {})
                    }
                }
                LexiBottomNavigation(listOf(
                    LexiTab("Басты", Sticker.Speech), LexiTab("Сөздік", Sticker.Book),
                    LexiTab("Статистика", Sticker.Star), LexiTab("Профиль", Sticker.Owl),
                ), 1, {})
                LexiLoadingState()
                LexiEmptyState("Сөздік бос")
                LexiErrorState("Желіге қосылу мүмкін болмады", {})
            }
        }
    }
}

@Preview(locale = "kk", widthDp = 393, heightDp = 800)
@Composable
private fun StickersPreview() {
    LexiTheme {
        Surface(color = LexiColors.Canvas) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(LexiSpace.s16),
                verticalArrangement = Arrangement.spacedBy(LexiSpace.s12)) {
                Sticker.entries.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(LexiSpace.s8)) {
                        row.forEach { item ->
                            LexiStickerCard(item, item.ordinal >= 4, item == Sticker.Book, {}, Modifier.weight(1f))
                        }
                    }
                }
                LexiStickerPreview(Sticker.Globe, locked = true)
                LexiRewardCard(Sticker.Trophy, "Жетістіктер", Modifier.fillMaxWidth())
            }
        }
    }
}
