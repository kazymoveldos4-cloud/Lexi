package kz.lexi.app.navigation

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import kz.lexi.core.designsystem.*
import kz.lexi.data.database.dao.AwardWord
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AwardsUiTest {
    @get:Rule val ui = createComposeRule()
    @Test fun collection() {
        val args = InstrumentationRegistry.getArguments()
        val phase = args.getString("awardsPhase","both")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("awards-test",0)
        val id = if(phase=="read") UUID.fromString(prefs.getString("owner",null)) else UUID.randomUUID()
        if(phase=="write") prefs.edit().putString("owner",id.toString()).commit()
        val now = Instant.now()
        val empty = evaluateAwards(emptyList(),emptyList(),emptyList(),0,ZoneOffset.UTC,now)
        val win = evaluateAwards(listOf(AwardWord(UUID.randomUUID(),"en","house",false,"kk")),emptyList(),emptyList(),0,ZoneOffset.UTC,now)
        val state = runBlocking {
            if (phase!="read") {
                val results = List(5) { async(Dispatchers.IO) { unlock(context.startupStore,id,win,now){true} } }.awaitAll()
                assertEquals(1,results.sumOf { it.fresh.size })
            }
            assertTrue(unlock(context.startupStore,UUID.randomUUID(),empty,now){true}.detected.isEmpty())
            unlock(context.startupStore,id,empty,now){true}
        }
        assertTrue(state.fresh.isEmpty())
        assertEquals(setOf(Award.First),state.detected.keys)
        var dark by mutableStateOf(false)
        var celebrate by mutableStateOf(phase!="read")
        ui.setContent {
            LexiTheme(MascotChoice(theme=if(dark) MascotTheme.Dark else MascotTheme.Light)) {
                androidx.compose.material3.Surface {
                    AwardsScreen(state){}
                    if(celebrate) AwardCelebration(listOf(Award.First)) { celebrate=false }
                }
            }
        }
        if(celebrate) ui.onNodeWithText("Керемет!").performClick()
        ui.onNodeWithText("Алғашқы сөз").assertExists()
        for (theme in listOf("light","dark")) {
            ui.runOnIdle { dark=theme=="dark" }
            ui.waitForIdle()
            args.getString("additionalTestOutputDir")?.let { dir ->
                File(dir,"awards-"+theme+".png").outputStream().use {
                    ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
                }
            }
        }
    }
}
