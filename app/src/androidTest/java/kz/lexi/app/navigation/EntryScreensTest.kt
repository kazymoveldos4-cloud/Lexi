package kz.lexi.app.navigation

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import kz.lexi.core.common.NetworkError
import kz.lexi.core.designsystem.LexiTheme
import java.util.UUID
import kz.lexi.feature.onboarding.OnboardingRepository
import kz.lexi.feature.onboarding.OnboardingDraft
import kz.lexi.feature.auth.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class EntryScreensTest {
    @get:Rule val ui = createComposeRule()
    private fun tap(label: String) {
        ui.onNodeWithText(label).performScrollTo().performClick()
        ui.waitForIdle()
    }

    // Only the controlled, empty form fixtures below can be captured.
    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("lexiCapture") != "true") return
        ui.mainClock.advanceTimeBy(600)
        ui.waitForIdle()
        val bitmap = ui.onRoot().captureToImage().asAndroidBitmap()
        InstrumentationRegistry.getInstrumentation().targetContext.openFileOutput("$name.png", 0).use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private fun finishPlan() {
        tap("Жалғастыру")
        capture("LevelLight")
        tap("Деңгейімді білмеймін")
        tap("Жалғастыру")
        capture("Goals")
        tap("Оқу")
        tap("Жалғастыру")
        capture("Interests")
        tap("Кино және музыка")
        tap("Спорт және ойындар")
        tap("Жалғастыру")
        capture("Time")
        tap("10 минут")
        tap("Жалғастыру")
        capture("Companion")
        tap("Қараңғы")
        tap("Таңдауды сақтау")
        capture("PlanDark")
        tap("Оқуды бастау")
    }

    @Test fun largeTypeCanSkipInterestsAndGoBack() {
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                Box(Modifier.size(320.dp, 520.dp)) {
                    val session = remember { AuthState.Confirmed(UUID.randomUUID(), UUID.randomUUID()) }
                    LexiHost(Root.Setup(session))
                }
            }
        }
        tap("Ағылшын тілі")
        tap("Жалғастыру")
        tap("Деңгейімді білмеймін")
        tap("Жалғастыру")
        tap("Оқу")
        tap("Жалғастыру")
        tap("Өткізіп жіберу")
        tap("15 минут")
        ui.onNodeWithContentDescription("Артқа").performScrollTo().performClick()
        tap("Жалғастыру")
        ui.onNodeWithText("15 минут").performScrollTo().assertIsSelected().assertHeightIsAtLeast(48.dp)
    }

    @Test fun entryFlowAndAuthStates() {
        var root by mutableStateOf<Root>(Root.Auth)
        var form by mutableStateOf(AuthUiState())
        val session = AuthState.Confirmed(UUID.randomUUID(), UUID.randomUUID())
        val plans = object : OnboardingRepository {
            override suspend fun load(): OnboardingDraft? = null
            override suspend fun save(draft: OnboardingDraft, submit: Boolean): Boolean {
                if (submit && draft.ready) root = Root.Main(session)
                return true
            }
        }
        var submitted = false
        val digits = CharArray(8) { ('0'..'9').random() }
        ui.setContent {
            LexiTheme {
                LexiHost(root, form, { action ->
                    when (action) {
                        is AuthUiAction.Open -> form = AuthUiState(step = action.step)
                        is AuthUiAction.Verify -> submitted = action.code.contentEquals(digits)
                        else -> Unit
                    }
                    action.wipe()
                }, setupRepository = plans)
            }
        }
        ui.waitForIdle()
        ui.onNodeWithText("Бастау").assertExists()
        capture("welcome")
        tap("Бастау")
        ui.onNodeWithText("Құпиясөзді растау").assertExists()
        tap("Кіру")
        ui.onNodeWithText("Ағылшын тілі").assertDoesNotExist()
        capture("signin")
        tap("Тіркелу")
        capture("signup")
        androidx.test.espresso.Espresso.pressBack()
        ui.waitForIdle()
        tap("Кіру")
        ui.onNodeWithText("Қош келдің!").assertExists()
        tap("Құпиясөзді ұмыттың ба?")
        capture("recovery")
        androidx.test.espresso.Espresso.pressBack()
        ui.waitForIdle()
        ui.onNodeWithText("Қош келдің!").assertExists()
        fun show(state: AuthUiState, name: String) {
            ui.runOnIdle { form = state }
            ui.waitForIdle()
            capture(name)
        }
        show(AuthUiState(step = AuthStep.Reset), "reset")
        ui.onNodeWithContentDescription("Растау коды").performTextInput(digits.concatToString())
        tap("Растау")
        ui.onNodeWithText("Сақтау").assertExists()
        capture("new-password")
        show(AuthUiState(step = AuthStep.Login, loading = true), "loading")
        ui.onNodeWithText("Кіру").assertIsNotEnabled()
        show(AuthUiState(step = AuthStep.Login, error = NetworkError.Offline), "error")
        ui.onNodeWithText("Интернет байланысын тексеріңіз.").assertExists()
        show(AuthUiState(step = AuthStep.Verify), "otp")
        ui.onNodeWithContentDescription("Растау коды").performTextInput(digits.concatToString())
        tap("Растау")
        assertTrue(submitted)
        ui.onNodeWithText("Ағылшын тілі").assertDoesNotExist()
        ui.runOnIdle { root = rootFor(true, session) }
        ui.onNodeWithText("Жалғастыру").assertIsNotEnabled()
        for (name in listOf("Ағылшын тілі", "Неміс тілі", "Француз тілі", "Түрік тілі", "Корей тілі", "Испан тілі", "Ағылшын тілі")) {
            tap(name)
            ui.onNodeWithText(name).assertIsSelected().assertHeightIsAtLeast(48.dp)
        }
        capture("onboarding")
        finishPlan()
        ui.onNodeWithText("Басты").assertExists()
        ui.onNodeWithText("Оқуды бастау").assertDoesNotExist()
        ui.onNodeWithText("Растау").assertDoesNotExist()
        digits.fill('\u0000')
    }

    @Test fun darkFormsAndWidePhone() {
        var step by mutableStateOf(AuthStep.Welcome)
        ui.setContent {
            val config = android.content.res.Configuration(androidx.compose.ui.platform.LocalConfiguration.current)
            config.uiMode = (config.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            CompositionLocalProvider(androidx.compose.ui.platform.LocalConfiguration provides config,
                LocalDensity provides Density(2.4f, 1f)) {
                Box(Modifier.width(430.dp)) {
                    LexiTheme { AuthPanel(AuthUiState(step = step), "Кіру", "Тіркелу", {}) }
                }
            }
        }
        for (target in AuthStep.entries) {
            ui.runOnIdle { step = target }
            ui.waitForIdle()
            ui.onAllNodes(hasClickAction()).onFirst().assertExists()
            capture("night-$target")
        }
    }

    @Test fun compactAndWideLayoutsKeepActionsReachable() {
        var scale by mutableFloatStateOf(1f)
        var form by mutableStateOf(AuthUiState(step = AuthStep.Login))
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(
                if (scale == 1f) 1.5f else LocalDensity.current.density, scale,
            )) {
                LexiTheme {
                    Box(Modifier.size(if (scale == 1f) 650.dp else 320.dp, 540.dp)) {
                        LexiHost(Root.Auth, form, { action ->
                            if (action is AuthUiAction.Open) form = AuthUiState(step = action.step)
                        })
                    }
                }
            }
        }
        for (factor in listOf(1f, 1.3f, 1.5f)) {
            ui.runOnIdle { scale = factor }
            tap("Тіркелу")
            ui.onNode(hasText("Тіркелу") and hasClickAction()).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            tap("Кіру")
            ui.onNodeWithText("Қош келдің!").performScrollTo().assertIsDisplayed()
        }
    }
}
