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
        tap("Білмеймін")
        tap("Жалғастыру")
        tap("Оқу")
        tap("Жалғастыру")
        tap("Музыка")
        tap("Спорт")
        tap("Жалғастыру")
        tap("10 минут")
        tap("Жалғастыру")
        tap("Жалғастыру")
        tap("Қараңғы")
        tap("Жалғастыру")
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
        tap("English")
        tap("Жалғастыру")
        tap("Білмеймін")
        tap("Жалғастыру")
        tap("Оқу")
        tap("Жалғастыру")
        tap("Өткізіп жіберу")
        tap("15 минут")
        tap("Артқа")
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
        ui.onNodeWithText("Бастау").assertDoesNotExist()
        ui.onNodeWithText("English").assertDoesNotExist()
        capture("signin")
        tap("Тіркелу")
        capture("signup")
        androidx.test.espresso.Espresso.pressBack()
        ui.waitForIdle()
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
        show(AuthUiState(loading = true), "loading")
        ui.onNodeWithText("Кіру").assertIsNotEnabled()
        show(AuthUiState(error = NetworkError.Offline), "error")
        ui.onNodeWithText("Интернет байланысын тексеріңіз.").assertExists()
        show(AuthUiState(step = AuthStep.Verify), "otp")
        ui.onNodeWithContentDescription("Растау коды").performTextInput(digits.concatToString())
        tap("Растау")
        assertTrue(submitted)
        ui.onNodeWithText("English").assertDoesNotExist()
        ui.runOnIdle { root = rootFor(true, session) }
        ui.onNodeWithText("Жалғастыру").assertIsNotEnabled()
        for (name in listOf("English", "Deutsch", "Français", "Türkçe", "한국어", "Español", "English")) {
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

    @Test fun compactAndWideLayoutsKeepActionsReachable() {
        var scale by mutableFloatStateOf(1f)
        var form by mutableStateOf(AuthUiState())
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
            ui.onNodeWithText("Тіркелгіні жасау").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            tap("Кіру")
            ui.onNodeWithText("Қош келдің!").performScrollTo().assertIsDisplayed()
        }
    }
}
