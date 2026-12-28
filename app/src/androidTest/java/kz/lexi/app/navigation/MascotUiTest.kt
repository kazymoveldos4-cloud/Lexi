package kz.lexi.app.navigation

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import java.time.*
import kz.lexi.core.model.*
import kz.lexi.feature.home.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kz.lexi.core.designsystem.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class MascotUiTest {
    @get:Rule val ui = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("lexiCapture") != "true") return
        if (ui.mainClock.autoAdvance) ui.mainClock.advanceTimeBy(1000)
        ui.waitForIdle()
        val bitmap = ui.onRoot().captureToImage().asAndroidBitmap()
        context.openFileOutput("$name.png", 0).use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    @Test fun fiveCharactersAndThemeSelection() {
        var saved: MascotChoice? = null
        ui.setContent { LexiTheme { MascotPicker(MascotChoice(), { saved = it }, {}) } }
        ui.onNodeWithText("Ocean").assertIsDisplayed()
        capture("Ocean")
        ui.onNodeWithTag("mascot-pager").performTouchInput {
            swipe(Offset(width * .8f, centerY), Offset(width * .28f, centerY), 400)
        }
        ui.mainClock.advanceTimeBy(1200)
        capture("FirstSwipe")
        ui.onNodeWithText("Bloom").assertIsDisplayed()
        ui.onNodeWithTag("mascot-pager").performTouchInput {
            swipe(Offset(width * .25f, centerY), Offset(width * .77f, centerY), 400)
        }
        ui.mainClock.advanceTimeBy(1200)
        ui.onNodeWithText("Ocean").assertIsDisplayed()
        ui.onNode(hasContentDescription("Bloom") and isNotSelected()).performClick()
        capture("Bloom")
        for (type in listOf(MascotType.Mint, MascotType.Sunny, MascotType.Luna)) {
            ui.onNode(hasContentDescription(type.name) and isNotSelected()).performClick()
            ui.onNodeWithText(type.name).assertIsDisplayed()
            capture(type.name)
        }
        ui.onNodeWithText("Қараңғы").performScrollTo().performClick()
        capture("Dark")
        ui.onNodeWithText("Таңдауды сақтау").performScrollTo().performClick()
        ui.runOnIdle { assertEquals(MascotChoice(MascotType.Luna, MascotTheme.Dark), saved) }
        ui.onNodeWithText("Ашық").performScrollTo().performClick()
        ui.onNodeWithText("Ашық").assertIsSelected()
    }

    @Test fun neighboursWrapAndAllPalettesRender() {
        ui.setContent { LexiTheme { MascotPicker(MascotChoice(), {}, {}) } }
        fun neighbour(x: Float, expected: String) {
            ui.onNodeWithTag("mascot-pager").performTouchInput { click(Offset(width * x, centerY)) }
            ui.mainClock.advanceTimeBy(1200)
            ui.onNodeWithText(expected).assertIsDisplayed()
        }
        neighbour(.08f, "Luna")
        neighbour(.92f, "Ocean")
        for ((mode, label) in listOf("System" to "Жүйе", "Light" to "Ашық", "Dark" to "Қараңғы")) {
            ui.onNodeWithText(label).performScrollTo().performClick().assertIsSelected()
            for (type in MascotType.entries) {
                ui.onNode(hasContentDescription(type.name) and (isSelected() or isNotSelected())).performClick()
                ui.mainClock.advanceTimeBy(1000)
                ui.onNodeWithText(type.name).assertIsDisplayed()
                capture("$mode-$type")
            }
        }
    }

    @Test fun reactionsCompleteOnTheAnimationClock() {
        val actor = MascotAnimationController()
        ui.mainClock.autoAdvance = false
        ui.setContent { LexiTheme { LexiMascot(MascotType.Ocean, Modifier.size(200.dp), actor) } }
        ui.mainClock.advanceTimeBy(100)
        for (event in listOf(MascotEvent.Correct, MascotEvent.Incorrect, MascotEvent.Welcome,
            MascotEvent.Selected, MascotEvent.Tap, MascotEvent.Blink)) {
            ui.runOnUiThread { actor.send(event) }
            ui.mainClock.advanceTimeBy(event.target.durationMs / 2L)
            assertEquals(event.target, actor.state)
            ui.runOnUiThread { actor.send(event) }
            ui.mainClock.advanceTimeBy(event.target.durationMs / 2L + 100L)
            assertEquals(MascotState.Idle, actor.state)
        }
        ui.mainClock.autoAdvance = true
    }

    @Test fun pausedOwnerAndReducedMotion() {
        val actor = MascotAnimationController()
        val owner = object : LifecycleOwner { override val lifecycle = LifecycleRegistry(this) }
        ui.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        ui.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                LexiMascot(MascotType.Sunny, Modifier.size(200.dp), actor, reducedMotion = true)
            }
        }
        ui.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.CREATED }
        ui.runOnIdle { actor.send(MascotEvent.Correct) }
        ui.mainClock.advanceTimeBy(1200)
        assertEquals(MascotState.Happy, actor.state)
        ui.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        ui.mainClock.advanceTimeBy(1100)
        ui.waitForIdle()
        assertEquals(MascotState.Idle, actor.state)
        ui.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.DESTROYED }
    }

    @Test fun storedChoiceSurvivesReopenAndRejectsStaleOwner() = runBlocking {
        val file = File(context.cacheDir, "mascot-${UUID.randomUUID()}.preferences_pb")
        val a = AuthState.Confirmed(UUID.randomUUID(), UUID.randomUUID())
        val b = AuthState.Confirmed(UUID.randomUUID(), UUID.randomUUID())
        val source = MutableStateFlow<AuthState>(a)
        val screen = ScreenSession(a, source)
        val choice = MascotChoice(MascotType.Bloom, MascotTheme.Light)
        suspend fun open(block: suspend (MascotPreferences) -> Unit) {
            val job = SupervisorJob()
            try {
                val prefs = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
                block(MascotPreferences(prefs))
            } finally { job.cancelAndJoin() }
        }
        try {
            open { assertTrue(it.save(screen, choice)) }
            open {
                assertEquals(choice, it.observe(a.owner).first())
                source.value = b
                assertFalse(it.save(screen, MascotChoice()))
                assertEquals(MascotChoice(), it.observe(b.owner).first())
                assertTrue(it.save(ScreenSession(b, source), MascotChoice(MascotType.Mint)))
                source.value = a.copy(epoch = UUID.randomUUID())
                assertFalse(it.save(screen, MascotChoice()))
                assertEquals(choice, it.observe(a.owner).first())
            }
        } finally { file.delete() }
    }

    @Test fun darkHomeInvokesPicker() {
        val choice = MascotChoice(MascotType.Mint, MascotTheme.Dark)
        val id = UUID.randomUUID()
        var opened = false
        ui.setContent {
            LexiTheme {
                MascotAtmosphere(choice) {
                    HomeContent(HomeUiState(loading = false, dailyGoal = 10, totalXp = 40,
                        profile = UserProfile(id, "Аяла", RecordMeta(Instant.EPOCH, Instant.EPOCH)),
                        dailyStats = DailyStats(id, LocalDate.of(2026, 12, 24), ZoneOffset.UTC, 4, 30, 2),
                        dueWordsCount = 1, canLearn = true), {}, {}, {}, null, choice, { opened = true })
                }
            }
        }
        capture("HomeDark")
        ui.onNodeWithText("Серік · Mint  ›").performClick()
        ui.runOnIdle { assertTrue(opened) }
    }

    @Test fun showcaseAllStates() {
        ui.setContent { MascotShowcase() }
        if (InstrumentationRegistry.getArguments().getString("lexiCapture") == "true") {
            ui.mainClock.autoAdvance = false
            for ((event, name) in listOf("Correct" to "Happy", "Incorrect" to "Sad", "Sleep" to "Sleep")) {
                ui.onNodeWithText(event).performClick()
                ui.mainClock.advanceTimeBy(420)
                capture(name)
            }
            ui.mainClock.autoAdvance = true
        }
        for (event in listOf("Thinking", "Sleep", "Reset")) {
            ui.onNodeWithText(event).performScrollTo().performClick()
            ui.onNodeWithText("Ocean · " + if (event == "Reset") "Idle" else event).assertExists()
        }
        capture("Showcase")
    }
}
