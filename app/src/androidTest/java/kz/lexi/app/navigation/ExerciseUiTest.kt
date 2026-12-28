package kz.lexi.app.navigation

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kz.lexi.data.database.ExerciseSnapshot
import kz.lexi.data.database.entity.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ExerciseUiTest {
    @get:Rule val ui = createComposeRule()

    private fun runMode(mode: ExerciseType) {
        val id = UUID.randomUUID()
        val owner = UUID.randomUUID()
        val qid = UUID.randomUUID()
        val item = ExerciseGenerator.generate(mode,"computer","компьютер","en",
            listOf("телефон","интернет","кеңсе"),kotlin.random.Random(12))
        val row = ExerciseSessionEntity(id,owner,"test","en",1,null,null,0,null,"open")
        val q = ExerciseQuestionEntity(qid,owner,id,0,UUID.randomUUID(),mode.name,item.prompt,item.expected,
            org.json.JSONArray(item.options).toString(),item.mask,"","open")
        var submitted = ""
        ui.setContent {
            ExerciseContent(ExerciseUiState(ExerciseSnapshot(row,listOf(q), emptyList()),false),
                { key,ordinal,input -> assertEquals(qid,key); assertEquals(0,ordinal); submitted=input },
                {},{},{},{},{})
        }
        if (mode == ExerciseType.Listening || mode == ExerciseType.Dictation) {
            ui.waitUntil(15000) { ui.onAllNodesWithText("Дауыс тексерілуде…").fetchSemanticsNodes().isEmpty() }
            if (ui.onAllNodesWithText("Баяу").fetchSemanticsNodes().isNotEmpty()) {
                ui.onNodeWithText("Баяу").performScrollTo().performClick()
            } else ui.onNodeWithText("Жергілікті дауыс қолжетімсіз. Мәтіндік тапсырма.").assertExists()
        }
        val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        if (dir != null) {
            val file = File(dir,"exercise-"+mode.name+".png")
            file.parentFile?.mkdirs()
            file.outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it) }
        }
        when(mode) {
            ExerciseType.Flashcards -> {
                ui.onNodeWithText("Жауабын көру").performScrollTo().performClick()
                ui.onNodeWithText("Жақсы").performScrollTo().performClick()
                ui.waitForIdle()
                assertEquals("GOOD",submitted)
            }
            ExerciseType.Quiz,ExerciseType.Listening -> {
                ui.onNodeWithText("компьютер").performScrollTo().performClick()
                assertEquals("",submitted)
                ui.onNodeWithText("Тексеру").performScrollTo().performClick()
                ui.waitForIdle()
                assertEquals("компьютер",submitted)
            }
            else -> {
                ui.onNode(hasSetTextAction()).performScrollTo().performTextInput("computer")
                ui.onNodeWithText("Тексеру").performScrollTo().performClick()
                ui.waitForIdle()
                assertEquals("computer",submitted)
            }
        }
    }
    @Test fun flashcards() = runMode(ExerciseType.Flashcards)
    @Test fun writing() = runMode(ExerciseType.Writing)
    @Test fun quiz() = runMode(ExerciseType.Quiz)
    @Test fun listening() = runMode(ExerciseType.Listening)
    @Test fun dictation() = runMode(ExerciseType.Dictation)
    @Test fun blank() = runMode(ExerciseType.Blank)
}
