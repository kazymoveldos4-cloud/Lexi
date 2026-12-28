package kz.lexi.app.navigation

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kz.lexi.data.database.*
import kz.lexi.data.database.entity.*
import kz.lexi.core.model.Language
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class NotebookTest {
    @get:Rule val ui = createComposeRule()
    @Test fun practiceOffline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "notebook-"+UUID.randomUUID()
        val owner = UUID.randomUUID()
        val word = UUID.randomUUID()
        val session = UUID.randomUUID()
        val question = UUID.randomUUID()
        val practice = UUID.randomUUID()
        val time = Instant.now()
        val meta = RecordMetaColumns(time,time)
        val phase = InstrumentationRegistry.getArguments().getString("notebookPhase","both")
        val database = if(phase=="both") name else "notebook-process.db"
        val db = Room.databaseBuilder(context,LexiDatabase::class.java,database).build()
        val store = ExerciseStore(db)
        val prefs = context.getSharedPreferences("notebook-test",0)
        try {
            if(phase=="read") {
                runBlocking {
                    val restored = UUID.fromString(prefs.getString("owner",null))
                    assertEquals(1,analyze(store.facts(restored).first(),time,false).resolved)
                }
                return
            }
            val state = runBlocking {
                db.userDao().insert(owner,UserEntity(owner,meta))
                db.wordDao().insert(owner,WordEntity(word,owner,Language.ENGLISH,"house","үй",meta=meta))
                store.create(ExerciseSessionEntity(session,owner,"test","en",1,null,null,0,null,"open"),
                    listOf(ExerciseQuestionEntity(question,owner,session,0,word,"Writing","үй","house","[]","","","open")))
                store.answer(owner,session,"test",question,0,"hose",false,time,{true}) { _,_ -> error("XP") }
                assertTrue(store.facts(UUID.randomUUID()).first().isEmpty())
                analyze(store.facts(owner).first(),time,false)
            }
            var selected = emptyList<MistakeEntry>()
            ui.setContent { NotebookContent(state,{},{ selected=it }) }
            ui.onNodeWithText("house").performScrollTo().performClick()
            ui.onNodeWithText("Сенің жауабың: hose").performScrollTo().assertIsDisplayed()
            InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let { dir ->
                File(dir,"notebook.png").outputStream().use {
                    ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
                }
            }
            ui.onNodeWithText("Қайталау").performClick()
            ui.waitForIdle()
            runBlocking {
                store.practice(owner,"test",selected.map { it.last.question },practice,1)
                val q = store.read(owner,practice,"test")!!.current!!
                store.answer(owner,practice,"test",q.id,0,"house",true,time.plusSeconds(1),{true}) { _,_ -> error("XP") }
                assertEquals(0L,store.read(owner,practice,"test")!!.earnedXp)
                assertTrue(db.reviewHistoryDao().forWord(owner,word).isEmpty())
                assertEquals(1,analyze(store.facts(owner).first(),time,false).resolved)
                if(phase=="write") prefs.edit().putString("owner",owner.toString()).commit()
            }
        } finally { db.close(); if(phase!="write") context.deleteDatabase(database) }
    }
}
