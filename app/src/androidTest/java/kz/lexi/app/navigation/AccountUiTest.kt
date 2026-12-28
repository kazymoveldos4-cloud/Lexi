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
import kz.lexi.core.designsystem.*
import kz.lexi.core.model.*
import kz.lexi.core.presentation.LoadState
import kz.lexi.feature.profile.*
import kz.lexi.feature.statistics.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AccountUiTest {
    @get:Rule val ui = createComposeRule()
    private val owner = UUID.randomUUID()
    private val meta = RecordMeta(Instant.EPOCH, Instant.EPOCH)
    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("lexiCapture") != "true") return
        ui.mainClock.advanceTimeBy(1700)
        ui.waitForIdle()
        val bitmap = ui.onRoot().captureToImage().asAndroidBitmap()
        InstrumentationRegistry.getInstrumentation().targetContext.openFileOutput("$name.png", 0).use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private val prefs = UserSettings(owner, ZoneId.of("Asia/Almaty"), 10, null, meta)
    private val profile = ProfileUiState(loading = false, profile = UserProfile(owner, "Айдана", meta),
        wordCount = 4, streak = 2, totalXp = 40, settings = prefs)

    @Test fun zeroAndLargeBarsShareScaleAndExposeExactXp() {
        val chart = listOf(XpColumn("Бірінші", 0L), XpColumn("Өткен", Long.MAX_VALUE / 2),
            XpColumn("Қазіргі", Long.MAX_VALUE))
        assertEquals(listOf(0f, .5f, 1f), chartFractions(chart))
        assertEquals(listOf(0f, 0f, 0f), chartFractions(chart.map { it.copy(xp = 0L) }))
        assertEquals(listOf(1f, 1f, 1f), chartFractions(chart.map { it.copy(xp = 10L) }))
        ui.setContent {
            LexiTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                    Box(Modifier.size(320.dp, 480.dp)) { LexiProgressChart(chart, animate = false) }
                }
            }
        }
        chart.forEach { ui.onNodeWithContentDescription("${it.label}, ${it.xp} XP").assertExists() }
    }

    @Test fun profileEditorAndEmptyStatistics() {
        var empty by mutableStateOf(false)
        ui.setContent {
            LexiTheme {
                Surface(Modifier.fillMaxSize(), color = LexiColors.Canvas) {
                    if (empty) StatisticsContent(StatisticsUiState(today = DailyStats(owner, LocalDate.of(2026,12,24),
                        prefs.zoneId, 0, 0, 0), goal = 10, totalXp = 0, periods = listOf(0L,0L,0L),
                        dailyStats = LoadState.Empty), false, null, {}, {}, {})
                    else ProfileContent(profile, "English", false, null, {}, {})
                }
            }
        }
        capture("profile")
        ui.onNodeWithText("Атымды өзгерту").performScrollTo().performClick()
        if (InstrumentationRegistry.getArguments().getString("lexiCapture") == "true") {
            ui.mainClock.advanceTimeBy(700)
            ui.waitForIdle()
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            // WindowManager dialog transitions use real time, outside Compose's test clock.
            instrumentation.uiAutomation.waitForIdle(650, 5000)
            val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
            instrumentation.targetContext.openFileOutput("edit.png", 0).use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        }
        ui.onNode(hasSetTextAction()).performTextClearance()
        ui.onNodeWithText("Сақтау").assertIsNotEnabled()
        ui.onNodeWithText("Бас тарту").performClick()
        ui.runOnIdle { empty = true }
        ui.onNodeWithText("Әзірге аяқталған сабақ жоқ.").assertExists()
        capture("statistics-empty")
    }

    @Test fun compactProfileAndScrollableSettings() {
        var scale by mutableFloatStateOf(1f)
        var settings by mutableStateOf(false)
        var loggedOut = false
        ui.setContent {
            LexiTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                    Box(Modifier.size(320.dp, 480.dp)) {
                        if (settings) SettingsContent(profile, Language.ENGLISH, { it.localName() },
                            true, null, {}, {}, { loggedOut = true })
                        else ProfileContent(profile.copy(profile = UserProfile(owner, "Әлия Ғалымқызы ".repeat(4), meta)),
                            "한국어", true, null, {}, { settings = true })
                    }
                }
            }
        }
        for (s in listOf(1f, 1.3f, 1.5f)) {
            ui.runOnIdle { scale = s; settings = false }
            ui.onNodeWithText("Баптаулар").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
            ui.onNodeWithText("Үйренетін тіл").performScrollTo().performClick()
            ui.onNode(hasText("English") and isSelected()).assertExists()
            ui.onNodeWithText("Бас тарту").performScrollTo().performClick()
            ui.onNodeWithText("Шығу").performScrollTo().assertIsDisplayed().performClick()
            assertFalse(loggedOut)
            ui.onNodeWithText("Бас тарту").performScrollTo().performClick()
        }
    }
}
