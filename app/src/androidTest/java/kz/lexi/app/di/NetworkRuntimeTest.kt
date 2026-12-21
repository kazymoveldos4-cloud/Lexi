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
        val next = ui.activity.getString(R.string.next_step)
        ui.waitUntil(10_000) { ui.onAllNodesWithText(next).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(next).assertIsDisplayed().performClick()
        ui.onNodeWithText(ui.activity.getString(R.string.english)).performScrollTo().assertIsDisplayed()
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
