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

    @Test fun signedOutLaunchOpensLoginDirectly() {
        ui.waitUntil(15_000) { ui.onAllNodesWithText("Қош келдің!").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Кіру").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Бастау").assertDoesNotExist()
        ui.onNodeWithText("English").assertDoesNotExist()
    }

    @Test fun signupStepAndEmailSurviveRecreation() {
        val app = ui.activity.application
        // Only type into the dedicated test installation.
        org.junit.Assume.assumeTrue(app.packageName.endsWith(".instrumentation"))
        fun has(text: String) = ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        fun tap(text: String) {
            ui.onNodeWithText(text).performScrollTo().performClick()
            ui.waitForIdle()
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
