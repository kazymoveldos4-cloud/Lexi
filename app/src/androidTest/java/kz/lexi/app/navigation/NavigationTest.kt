package kz.lexi.app.navigation

import androidx.compose.material3.MaterialTheme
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
        var root by mutableStateOf<Root>(Root.Startup)
        val form = androidx.compose.runtime.mutableStateOf(kz.lexi.feature.auth.AuthUiState())
        ui.setContent {
            MaterialTheme {
                LexiHost(root, { root = Root.Auth }, form = form.value, send = {
                    if (it is kz.lexi.feature.auth.AuthUiAction.Open) form.value = form.value.copy(step = it.step)
                })
            }
        }
        text(R.string.next_step).performClick()
        ui.waitForIdle()
        tap(R.string.english)
        tap(R.string.next_step)
        tap(R.string.sign_up)
        text(R.string.sign_up).assertIsDisplayed()
        tap(R.string.sign_in)
        text(R.string.sign_in).assertIsDisplayed()
        text(R.string.home).assertDoesNotExist()
    }

    @Test fun accountChangeAndLogoutDiscardProtectedScreens() {
        fun scope() = Root.Main(AuthState.Confirmed(UUID.randomUUID(), UUID.randomUUID()))
        var root by mutableStateOf<Root>(scope())
        ui.setContent { MaterialTheme { LexiHost(root, {}) } }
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
            MaterialTheme {
                LexiHost(root, {}, lesson = { _, finish ->
                    Page(R.string.learning) {
                        Action(R.string.next_step) { finish(UUID.randomUUID()) }
                    }
                })
            }
        }
        tap(R.string.english)
        text(R.string.profile).assertDoesNotExist()
        tap(R.string.next_step)
        text(R.string.result).assertIsDisplayed()
        tap(R.string.to_home)
        text(R.string.search).assertExists()
        text(R.string.result).assertDoesNotExist()
    }
}
