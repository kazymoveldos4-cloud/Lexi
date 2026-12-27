package kz.lexi.app.navigation

import kz.lexi.core.designsystem.LexiTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kz.lexi.app.R
import org.junit.Rule
import org.junit.Test

class NavigationTest {
    @get:Rule val ui = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(id: Int) = ui.onNodeWithText(context.getString(id))
    private fun tap(id: Int) {
        text(id).performScrollTo().performClick()
        ui.waitForIdle()
    }

    @Test fun onboardingAndAuthNeverExposeHome() {
        var root by mutableStateOf<Root>(Root.Auth)
        val form = androidx.compose.runtime.mutableStateOf(kz.lexi.feature.auth.AuthUiState())
        ui.setContent {
            LexiTheme {
                LexiHost(root, form = form.value, send = {
                    if (it is kz.lexi.feature.auth.AuthUiAction.Open) form.value = form.value.copy(step = it.step)
                })
            }
        }
        ui.onNodeWithText("Бастау").assertExists()
        tap(R.string.sign_in)
        ui.waitForIdle()
        ui.onNodeWithText("Ағылшын тілі").assertDoesNotExist()
        ui.onNodeWithText("Қош келдің!").assertExists()
        tap(R.string.sign_up)
        ui.onNodeWithText("Құпиясөзді растау").performScrollTo().assertIsDisplayed()
        tap(R.string.sign_in)
        text(R.string.sign_in).performScrollTo().assertIsDisplayed()
        text(R.string.home).assertDoesNotExist()
    }

    @Test fun exitOrExpiryRemovesUnfinishedSetup() {
        val session = AuthState.Confirmed(UUID.randomUUID(), UUID.randomUUID())
        var root by mutableStateOf<Root>(Root.Setup(session))
        ui.setContent { LexiHost(root, logout = { root = Root.Auth }) }
        ui.onNodeWithText("Ағылшын тілі").performScrollTo().performClick()
        ui.onNodeWithText("Жалғастыру").performScrollTo().performClick()
        ui.onNodeWithText("Деңгейімді білмеймін").assertExists()
        text(R.string.logout).performClick()
        ui.onAllNodesWithText(context.getString(R.string.logout)).onLast().performClick()
        ui.waitForIdle()
        text(R.string.sign_in).assertExists()
        ui.onNodeWithText("Деңгейімді білмеймін").assertDoesNotExist()
        ui.runOnIdle { root = Root.Setup(session.copy(owner = UUID.randomUUID())) }
        ui.onNodeWithText("Ағылшын тілі").assertIsNotSelected()
        ui.runOnIdle { root = rootFor(true, AuthState.LoggedOut) }
        text(R.string.sign_in).assertExists()
        ui.onNodeWithText("Ағылшын тілі").assertDoesNotExist()
    }

    @Test fun accountChangeAndLogoutDiscardProtectedScreens() {
        fun scope() = Root.Main(AuthState.Confirmed(UUID.randomUUID(), UUID.randomUUID()))
        var root by mutableStateOf<Root>(scope())
        ui.setContent { LexiTheme { LexiHost(root) } }
        text(R.string.profile).performClick()
        ui.waitForIdle()
        tap(R.string.settings)
        text(R.string.settings).assertIsDisplayed()
        ui.runOnIdle { root = scope() }
        text(R.string.settings).assertDoesNotExist()
        text(R.string.search).assertExists()
        ui.runOnIdle { root = Root.Auth }
        text(R.string.search).assertDoesNotExist()
        text(R.string.sign_in).assertIsDisplayed()
    }

    @Test fun completedLessonReturnsHomeWithoutActiveSession() {
        val root = Root.Main(AuthState.Confirmed(UUID.randomUUID(), UUID.randomUUID()))
        ui.setContent {
            LexiTheme {
                LexiHost(root, lesson = { _, finish ->
                    Page(R.string.learning) {
                        Action(kz.lexi.feature.onboarding.R.string.proceed) { finish(UUID.randomUUID()) }
                    }
                })
            }
        }
        tap(R.string.english)
        text(R.string.profile).assertDoesNotExist()
        tap(kz.lexi.feature.onboarding.R.string.proceed)
        text(R.string.result).assertIsDisplayed()
        tap(R.string.to_home)
        text(R.string.search).assertExists()
        text(R.string.result).assertDoesNotExist()
    }
}
