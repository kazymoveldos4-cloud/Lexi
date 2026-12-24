package kz.lexi.app.navigation

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.time.*
import java.util.UUID
import kz.lexi.feature.profile.*
import kz.lexi.feature.statistics.*
import kz.lexi.core.designsystem.*
import kz.lexi.core.model.*
import kz.lexi.core.presentation.LoadState
import kz.lexi.feature.home.*
import kz.lexi.feature.dictionary.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AdaptiveUiTest {
    @get:Rule val ui = createComposeRule()
    private val owner = UUID.randomUUID()
    private val meta = RecordMeta(Instant.EPOCH, Instant.EPOCH)
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val tabs = listOf("Басты", "Кітапхана", "Оқу", "Статистика", "Профиль")
        .zip(listOf(Sticker.Speech, Sticker.Book, Sticker.Pencil, Sticker.Star, Sticker.Owl), ::LexiTab)

    @Test fun protectedTabsAndStudyEntry() {
        val root = Root.Main(AuthState.Confirmed(owner, UUID.randomUUID()))
        ui.setContent { LexiHost(root, {}) }
        for (i in listOf(1, 3, 4, 0, 2)) {
            val tab = ui.onNode(hasText(tabs[i].label) and isSelectable())
            tab.assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
            ui.waitForIdle()
            tab.assertIsSelected()
        }
        ui.onNodeWithText("Қайталауды бастау").performScrollTo().performClick()
        ui.onNodeWithText("Қайталау").assertIsDisplayed()
        ui.onNode(hasText("Басты") and isSelectable()).assertDoesNotExist()
    }

    @Test fun adaptiveTabs() {
        val day = DailyStats(owner, LocalDate.of(2026,12,24), ZoneOffset.UTC, 4, 30, 2)
        val profile = UserProfile(owner, "Аяла", meta)
        val words = listOf("River" to "Өзен", "Mountain" to "Тау", "Forest" to "Орман").map {
            Word(UUID.randomUUID(), owner, Language.ENGLISH, it.first, it.second, meta)
        }
        var selected by mutableIntStateOf(0)
        var mode by mutableStateOf(MascotTheme.Light)
        var scale by mutableFloatStateOf(1f)
        ui.setContent {
            val choice = MascotChoice(MascotType.entries[selected], mode)
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                Box(Modifier.widthIn(max = if (scale > 1f) 320.dp else 760.dp)) {
                    LexiScaffold(choice, WindowInsets(0), {
                        LexiBottomNavigation(tabs, selected, { selected = it })
                    }) { padding ->
                        Box(Modifier.padding(padding)) {
                            when (selected) {
                                0 -> MascotAtmosphere(choice) {
                                    HomeContent(HomeUiState(loading = false, dailyGoal = 10, totalXp = 40,
                                        profile = profile, dailyStats = day, dueWordsCount = 1, canLearn = true),
                                        {}, {}, {}, null, choice)
                                }
                                1 -> DictionaryContent(DictionaryUiState(savedWords = LoadState.Success(words),
                                    summary = VocabularyStats(3,2,0,2,15.0), offline = true),
                                    Language.ENGLISH, {}, {}, {}, {}, { 15 })
                                2 -> StudyLanding("English") {}
                                3 -> StatisticsContent(StatisticsUiState(today = day, goal = 10, totalXp = 40,
                                    periods = listOf(0L,10L,30L), dailyStats = LoadState.Empty),
                                    false, null, {}, {}, {})
                                else -> ProfileContent(ProfileUiState(loading = false, profile = profile,
                                    wordCount = 3, streak = 2, totalXp = 40), "English", false, null, {}, {}, {})
                            }
                        }
                    }
                }
            }
        }
        for (font in listOf(1f, 1.3f, 1.5f)) {
            for (theme in if (font == 1f) MascotTheme.entries else listOf(MascotTheme.System)) {
                ui.runOnIdle { mode = theme; scale = font }
                for ((i, item) in tabs.withIndex()) {
                    val tab = ui.onNode(hasText(item.label) and isSelectable())
                    tab.performClick()
                    ui.waitForIdle()
                    tab.assertIsSelected().assertIsDisplayed().assertWidthIsAtLeast(48.dp)
                    if (font == 1f && theme != MascotTheme.System &&
                        InstrumentationRegistry.getArguments().getString("lexiCapture") == "true") {
                        ui.mainClock.advanceTimeBy(1500)
                        val image = ui.onRoot().captureToImage().asAndroidBitmap()
                        context.openFileOutput("V4$i$theme.png", 0).use {
                            check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
                        }
                    }
                }
            }
        }
    }
}
