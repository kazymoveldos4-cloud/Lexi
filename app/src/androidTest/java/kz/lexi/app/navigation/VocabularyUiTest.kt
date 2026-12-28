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
import kz.lexi.core.common.NetworkError
import kz.lexi.core.designsystem.*
import kz.lexi.core.model.*
import kz.lexi.core.presentation.LoadState
import kz.lexi.domain.repository.DictionaryEntry
import kz.lexi.feature.home.*
import kz.lexi.feature.dictionary.*
import kz.lexi.feature.search.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class VocabularyUiTest {
    @get:Rule val ui = createComposeRule()
    private val owner = UUID.randomUUID()
    private val meta = RecordMeta(Instant.EPOCH, Instant.EPOCH)
    private val words = listOf("River" to "Өзен", "Mountain" to "Тау", "Forest" to "Орман").map {
        Word(UUID.randomUUID(), owner, Language.ENGLISH, it.first, it.second, meta)
    }
    private val entry = DictionaryEntry("river", Language.ENGLISH, Language.KAZAKH,
        "Өзен", "A natural stream of water flowing towards a lake, sea or another river.", "/ˈrɪvə/", null)

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("lexiCapture") != "true") return
        ui.mainClock.advanceTimeBy(1700)
        ui.waitForIdle()
        val bitmap = ui.onRoot().captureToImage().asAndroidBitmap()
        InstrumentationRegistry.getInstrumentation().targetContext.openFileOutput("$name.png", 0).use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    @Test fun vocabularyStates() {
        var screen by mutableStateOf("")
        var opened = -1
        ui.setContent {
            LexiTheme {
                val home = screen.startsWith("home")
                val search = screen.startsWith("search")
                val empty = screen.endsWith("empty")
                val details = screen == "details"
                val manual = screen == "manual"
                Scaffold(bottomBar = {
                    if (!search && !details && !manual) LexiBottomNavigation(
                        listOf(LexiTab("Басты", Sticker.Speech), LexiTab("Сөздік", Sticker.Book),
                            LexiTab("Статистика", Sticker.Star), LexiTab("Профиль", Sticker.Owl)),
                        if (home) 0 else 1, {},
                    )
                }) { padding ->
                    Box(Modifier.padding(padding).consumeWindowInsets(padding)) {
                        key(screen) {
                            when {
                                home -> HomeContent(HomeUiState(
                                    loading = false, profile = UserProfile(owner, "Аяла", meta), dailyGoal = 10,
                                    dailyStats = DailyStats(owner, LocalDate.of(2026, 12, 23), ZoneOffset.UTC,
                                        if (empty) 0 else 6, if (empty) 0L else 60L, if (empty) 0 else 3),
                                    totalXp = if (empty) 0 else 120, dueWordsCount = if (empty) 0 else 3,
                                    canLearn = !empty,
                                ), {}, {}, {}, null)
                                search -> SearchContent(SearchUiState(
                                    query = if (screen == "search-initial") "" else "river",
                                    selectedLanguage = Language.ENGLISH,
                                    results = when (screen) {
                                        "search-success" -> LoadState.Success(listOf(entry))
                                        "search-error" -> LoadState.Error(NetworkError.Offline, null)
                                        "search-loading" -> LoadState.Loading(null)
                                        else -> LoadState.Idle
                                    },
                                ), {}, {}, { opened = it })
                                details -> LookupContent(SearchUiState(results = LoadState.Success(listOf(entry))),
                                    0, {}, {}, {})
                                else -> DictionaryContent(DictionaryUiState(
                                    savedWords = if (empty) LoadState.Empty else LoadState.Success(words),
                                    summary = if (empty) VocabularyStats(0,0,0,0,0.0) else VocabularyStats(3,2,0,2,15.0),
                                    offline = screen == "offline",
                                ), Language.ENGLISH, {}, {}, {}, {}, { 15 })
                            }
                        }
                    }
                }
            }
        }
        for (name in listOf("home", "home-empty", "search-initial", "search-success", "search-loading",
            "search-error", "dictionary", "dictionary-empty", "details", "manual", "offline")) {
            ui.runOnIdle { screen = name }
            ui.waitForIdle()
            if (name == "manual") {
                ui.onNodeWithContentDescription("Сөз қосу").performClick()
                ui.onNodeWithText("Сөздікке сақтау").assertIsNotEnabled()
            }
            capture(name)
            when (name) {
                "home" -> ui.onNodeWithText("6 / 10").assertExists()
                "home-empty" -> ui.onNodeWithText("Сөз іздеу").assertIsEnabled()
                "search-success" -> ui.onNode(hasText(entry.text) and hasClickAction() and !hasSetTextAction()).performClick()
                "search-error" -> ui.onNodeWithText("Қайталау").assertIsEnabled()
                "dictionary" -> ui.onNodeWithText("Өзен").assertIsDisplayed()
                "offline" -> ui.onNodeWithText("Офлайн режим").assertIsDisplayed()
                "details" -> ui.onNodeWithText("/ˈrɪvə/").assertExists()
            }
        }
        assertEquals(0, opened)
    }

    @Test fun largeTypeAndOptionalDetails() {
        var scale by mutableFloatStateOf(1f)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(
                if (scale == 1f) 1.5f else LocalDensity.current.density, scale,
            )) {
                LexiTheme {
                    Box(Modifier.size(if (scale == 1f) 640.dp else 320.dp, 500.dp)) {
                        WordPage({}) {
                            WordHero("Öğreniyorum한국어".repeat(4), "Қазақша".repeat(12), null,
                                if (scale > 1f) "Ұзақ анықтама. ".repeat(35) else null)
                            LexiPrimaryButton("Сөздікке сақтау", {})
                        }
                    }
                }
            }
        }
        ui.onNodeWithText("Анықтамасы").assertDoesNotExist()
        for (factor in listOf(1f, 1.3f, 1.5f)) {
            ui.runOnIdle { scale = factor }
            ui.onNodeWithText("Сөздікке сақтау").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
    }
}
