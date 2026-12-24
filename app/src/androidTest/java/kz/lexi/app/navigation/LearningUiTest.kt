package kz.lexi.app.navigation

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import kz.lexi.feature.learning.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class LearningUiTest {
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

    private val card = Word(UUID.randomUUID(), owner, Language.ENGLISH, "river", "өзен", meta)
    private val front = LearningUiState(currentWord = card, position = 1, total = 2)

    @Test fun statesAndVisibleFace() {
        var state by mutableStateOf(LearningUiState(busy = true))
        var error by mutableStateOf<String?>(null)
        ui.setContent {
            LexiTheme {
                Surface(Modifier.fillMaxSize(), color = LexiColors.Canvas) {
                    LearningContent(state, error, {}) {
                        if (it == LearningUiAction.Reveal) state = state.copy(revealed = !state.revealed)
                    }
                }
            }
        }
        ui.onNodeWithText("Жауабын көру").assertDoesNotExist()
        capture("loading")
        ui.runOnIdle { state = LearningUiState(empty = true) }
        ui.onNodeWithText("Қазір қайталайтын сөз жоқ").assertIsDisplayed()
        capture("empty")
        ui.runOnIdle { state = front.copy(revealed = true); error = "Жауап сақталмады" }
        ui.onNodeWithText("Жауап сақталмады").assertExists()
        ui.onNodeWithText("Жақсы").assertDoesNotExist()
        capture("error")
        ui.runOnIdle { state = front; error = null }
        ui.onNodeWithText("өзен").assertDoesNotExist()
        ui.onNodeWithText("Жауабын көру").performScrollTo().performClick()
        ui.onNodeWithText("өзен").assertIsDisplayed()
        for (label in listOf("Қайта", "Қиын", "Жақсы", "Оңай")) {
            ui.onNodeWithText(label).performScrollTo().assertHasClickAction().assertHeightIsAtLeast(48.dp)
        }
        ui.onNodeWithText("өзен").performScrollTo().performClick()
        ui.onNodeWithText("өзен").assertDoesNotExist()
        ui.onNodeWithText("river").assertExists()
    }

    @Test fun reducedMotionAndCardIdentity() {
        var id by mutableIntStateOf(1)
        var back by mutableStateOf(false)
        ui.setContent {
            LexiFlipCard(id, back, true, { back = !back }, motionEnabled = false) { face ->
                Text(if (face) "back" else "front")
            }
        }
        ui.mainClock.autoAdvance = false
        ui.onNodeWithText("front").performClick()
        ui.mainClock.advanceTimeBy(80)
        ui.onNodeWithText("back").assertExists()
        ui.onNodeWithText("front").assertDoesNotExist()
        ui.runOnIdle { id++; back = false }
        ui.mainClock.advanceTimeBy(80)
        ui.onNodeWithText("front").assertExists()
        ui.mainClock.autoAdvance = true
    }

    @Test fun compactWidthAndLargeTypeKeepActionsReachable() {
        var scale by mutableFloatStateOf(1f)
        val longWord = card.copy(text = "대한민국의아름다운자연환경", translation = "Табиғаттың таңғажайып көріністері")
        ui.setContent {
            LexiTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                    Box(Modifier.size(320.dp, 480.dp)) {
                        LearningContent(front.copy(currentWord = longWord, revealed = true), null, {}) {}
                    }
                }
            }
        }
        for (size in listOf(1f, 1.3f, 1.5f)) {
            ui.runOnIdle { scale = size }
            ui.onNodeWithText(longWord.translation).performScrollTo().assertIsDisplayed()
            ui.onNodeWithText(longWord.text).performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Оңай").performScrollTo().assertIsDisplayed()
        }
    }
}

/** The host supplies the revealed bit again. The card must not replay a flip on reattachment. */
class LearningRecreationTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun activityReattachesRevealedCardWithoutSubmitting() {
        val word = Word(UUID.randomUUID(), UUID.randomUUID(), Language.ENGLISH, "river", "өзен",
            RecordMeta(Instant.EPOCH, Instant.EPOCH))
        val scenario = ui.activityRule.scenario
        fun attach() {
            scenario.onActivity { activity ->
                activity.setContent {
                    LexiTheme {
                        var answer by rememberSaveable { mutableStateOf(false) }
                        LearningContent(LearningUiState(currentWord = word, position = 1, total = 1,
                            revealed = answer), null, {}) {
                            check(it == LearningUiAction.Reveal)
                            answer = !answer
                        }
                    }
                }
            }
        }
        attach()
        ui.onNodeWithText("Жауабын көру").performScrollTo().performClick()
        ui.onNodeWithText("өзен").assertExists()
        scenario.recreate()
        attach()
        ui.onNodeWithText("өзен").assertExists()
        ui.onNodeWithText("Жақсы").performScrollTo().assertIsDisplayed()
    }
}
