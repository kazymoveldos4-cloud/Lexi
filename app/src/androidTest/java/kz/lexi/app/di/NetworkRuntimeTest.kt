package kz.lexi.app.di

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import kz.lexi.app.MainActivity
import kz.lexi.app.R
import kz.lexi.core.common.AppResult
import kz.lexi.core.common.UnknownError
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Url

class NetworkRuntimeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    interface Probe {
        @GET suspend fun load(@Url url: String): Response<List<String>>
    }

    @Test fun launchRespectsExistingOnboarding() {
        val app = ui.activity.application
        val onboarded = java.io.File(app.filesDir, "datastore/lexi_startup.preferences_pb").exists()
        val hasSession = java.io.File(app.noBackupFilesDir, "lexi-session-v1").exists()
        if (onboarded || hasSession) {
            val expected = app.getString(if (hasSession) R.string.home else R.string.sign_in)
            ui.waitUntil(30_000) { ui.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty() }
            ui.onAllNodesWithText(expected).onFirst().assertIsDisplayed()
            return
        }
        val next = ui.activity.getString(kz.lexi.feature.onboarding.R.string.start)
        ui.waitUntil(10_000) { ui.onAllNodesWithText(next).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(next).performScrollTo().assertIsDisplayed().performClick()
        ui.onNodeWithText("English").performScrollTo().assertIsDisplayed()
    }

    @Test fun signupStepAndEmailSurviveRecreation() {
        val app = ui.activity.application
        // This test may complete onboarding only in the dedicated instrumentation package.
        org.junit.Assume.assumeTrue(app.packageName.endsWith(".instrumentation"))
        fun has(text: String) = ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        fun tap(text: String) {
            ui.onNodeWithText(text).performScrollTo().performClick()
            ui.waitForIdle()
        }
        ui.waitUntil(15_000) { has("Бастау") || has("Қош келдің!") }
        if (has("Бастау")) {
            tap("Бастау")
            tap("Español")
            ui.activityRule.scenario.recreate()
            ui.waitUntil(15_000) { has("Español") }
            ui.onNodeWithText("Español").assertIsSelected()
            tap("Жалғастыру")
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
            tap("Оқуды бастау")
        }
        ui.waitUntil(15_000) { has("Қош келдің!") }
        tap("Тіркелу")
        val address = "recreate@example.invalid"
        ui.onNodeWithContentDescription("Электрондық пошта").performTextInput(address)
        ui.activityRule.scenario.recreate()
        ui.waitUntil(15_000) { has("Тіркелгіні жасау") }
        ui.onNodeWithContentDescription("Электрондық пошта").assertTextContains(address)
        ui.onNodeWithText("Тіркелгіні жасау").performScrollTo().assertIsDisplayed()
    }

    @Test fun publicGraphRejectsOriginChangeBeforeTransport() {
        val graph = EntryPointAccessors.fromApplication(ui.activity.application, DebugGraph::class.java)
        assertSame(graph.supabase(), graph.supabase())
        assertSame(graph.userRemoteSource(), graph.userRemoteSource())
        assertSame(graph.settingsRemoteSource(), graph.settingsRemoteSource())
        assertSame(graph.wordRemoteSource(), graph.wordRemoteSource())
        assertSame(graph.progressRemoteSource(), graph.progressRemoteSource())
        assertSame(graph.sessionRemoteSource(), graph.sessionRemoteSource())
        assertSame(graph.reviewRemoteSource(), graph.reviewRemoteSource())
        assertSame(graph.remoteChanges(), graph.remoteChanges())
        assertSame(graph.dictionaryRemote(), graph.dictionaryRemote())
        assertNotSame(graph.dictionaryRetrofit(), graph.translationRetrofit())
        assertEquals("https://api.dictionaryapi.dev/", graph.dictionaryRetrofit().baseUrl().toString())
        assertEquals("https://api.mymemory.translated.net/", graph.translationRetrofit().baseUrl().toString())
        val client = graph.publicClient()
        assertSame(client, graph.publicClient())
        assertSame(graph.networkExecutor(), graph.networkExecutor())
        assertSame(graph.retrofitFactory(), graph.retrofitFactory())
        assertSame(graph.json(), graph.json())
        assertFalse(client.followRedirects)
        assertFalse(client.retryOnConnectionFailure)
        assertEquals(25_000, client.callTimeoutMillis)
        val probe = graph.retrofitFactory().create("https://127.0.0.1:8443/").create(Probe::class.java)
        val result = runBlocking {
            graph.networkExecutor().execute { probe.load("https://127.0.0.1:8444/") }
        }
        assertEquals(AppResult.Failure(UnknownError), result)
    }
}
