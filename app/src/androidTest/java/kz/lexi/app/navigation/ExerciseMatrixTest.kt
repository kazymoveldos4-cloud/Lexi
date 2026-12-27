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

import androidx.compose.foundation.layout.*
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kz.lexi.core.designsystem.*

class ExerciseMatrixTest {
    @get:Rule val ui = createComposeRule()
    private val states = listOf("FlashcardQuestion","FlashcardAnswer","WritingQuestion","WritingFeedback","ListeningQuestion","ListeningFeedback","DictationQuestion","DictationFeedback","QuizQuestion","QuizCorrect","QuizIncorrect","FillBlankQuestion","FillBlankCorrect","FillBlankIncorrect","LessonComplete")
    private val owner = UUID.randomUUID()
    private val sid = UUID.randomUUID()
    private val session = ExerciseSessionEntity(sid,owner,"test","en",1,null,null,0,null,"open")

    private fun fixture(page: Int): ExerciseUiState {
        val mode = when (page) {
            0,1 -> ExerciseType.Flashcards
            2,3 -> ExerciseType.Writing
            4,5 -> ExerciseType.Listening
            6,7 -> ExerciseType.Dictation
            8,9,10 -> ExerciseType.Quiz
            else -> ExerciseType.Blank
        }
        val choice = mode == ExerciseType.Blank
        val writing = mode in listOf(ExerciseType.Writing,ExerciseType.Dictation)
        val options = when {
            choice -> listOf("fire","water","wind","earth")
            writing || mode == ExerciseType.Flashcards -> emptyList()
            else -> listOf("От","Су","Жел","Жер")
        }
        val expected = if (choice || writing) "water" else "Су"
        val complete = page == 14
        val questions = List(10) {
            ExerciseQuestionEntity(UUID.randomUUID(),owner,sid,it,UUID.randomUUID(),mode.name,
                if (writing) "Су" else "Water", expected,org.json.JSONArray(options).toString(),
                if (choice) "Please fill my glass with ___." else "", "", if(complete) "done" else "open")
        }
        val attempts = questions.take(when(page) {
            14 -> 10
            3,5,7,9,10,12,13 -> 1
            else -> 0
        }).mapIndexed { index,q ->
            val correct = page !in listOf(10,13) && index < 7
            ExerciseAttemptEntity(UUID.randomUUID(),owner,q.id,0,if(correct) expected else options.last(),
                expected,correct,1,null)
        }
        val row = if (complete) session.copy(endedAt=10000,status="done") else session
        return ExerciseUiState(ExerciseSnapshot(row,questions,attempts,if(complete) 70L else 0L),false)
    }

    @Test fun wrongChoiceRetryAndCompletion() {
        var state by mutableStateOf(fixture(8))
        val initial = checkNotNull(state.snapshot)
        val q = initial.questions.first()
        var submits = 0
        ui.setContent {
            LexiScaffold(MascotChoice(),ScaffoldDefaults.contentWindowInsets,{}) { pad ->
                Box(Modifier.padding(pad)) {
                    ExerciseContent(state,{ id,n,input ->
                        assertEquals(q.id,id)
                        assertEquals(submits++,n)
                        val s = checkNotNull(state.snapshot)
                        val attempt = ExerciseAttemptEntity(UUID.randomUUID(),owner,id,n,input,q.expected,
                            AnswerValidator.matches(input,q.expected,"kk"),1,null)
                        state = state.copy(snapshot=s.copy(attempts=s.attempts+attempt))
                    }, {
                        val s = checkNotNull(state.snapshot)
                        state = state.copy(snapshot=s.copy(session=session.copy(endedAt=1,status="done"),
                            questions=listOf(q.copy(status="done"))))
                    },{},{},{},{})
                }
            }
        }
        fun click(text: String) { ui.onNodeWithText(text).performScrollTo().performClick(); ui.waitForIdle() }
        click("Тексеру")
        ui.onNodeWithText("Жауапты таңда").assertExists()
        click("Жел")
        click("Жер")
        assertEquals(0,submits)
        click("Тексеру")
        ui.onNodeWithText("Жер").assertIsSelected().assertIsNotEnabled()
        ui.onNodeWithText("Қате. Дұрыс жауап: Су").assertExists()
        click("Қайталап көр · 0 XP")
        click("Су")
        click("Тексеру")
        click("Жалғастыру")
        ui.onNodeWithText("+0 XP").assertExists()
        ui.onNodeWithText("0%").assertExists()
        assertEquals(2,submits)
    }

    @Test fun matrix() {
        var page by mutableIntStateOf(0)
        var choice by mutableStateOf(MascotChoice())
        val capture = InstrumentationRegistry.getArguments().getString("lexiCapture") == "true"
        ui.setContent {
            LexiScaffold(choice,ScaffoldDefaults.contentWindowInsets,{}) { pad ->
                Box(Modifier.padding(pad)) {
                    key(page,choice) {
                        ExerciseContent(remember { fixture(page) }, { _,_,_ -> fail() },{},{},{},{},{})
                    }
                }
            }
        }
        for (theme in listOf(MascotTheme.Light,MascotTheme.Dark)) for (type in MascotType.entries) {
            for (i in states.indices) {
                ui.runOnIdle { choice=MascotChoice(type,theme); page=i }
                ui.waitForIdle()
                if (i==1) ui.onNodeWithText("Жауабын көру").performClick()
                if (i in 4..7) ui.waitUntil(15000) {
                    ui.onAllNodesWithText("Дауыс тексерілуде…").fetchSemanticsNodes().isEmpty()
                }
                ui.mainClock.advanceTimeBy(510)
                ui.waitForIdle()
                when (i) {
                    1 -> ui.onNodeWithText("10 мин").assertExists()
                    10,13 -> ui.onNodeWithText(if(i==10) "Жер" else "earth").assertIsSelected()
                    14 -> {
                        ui.onNodeWithText("+70 XP").assertExists()
                        ui.onNodeWithText("70%").assertExists()
                    }
                }
                if (capture) {
                    val bmp = ui.onRoot().captureToImage().asAndroidBitmap()
                    val name = "ui6-${states[i]}-$type-$theme.png"
                    InstrumentationRegistry.getInstrumentation().targetContext.openFileOutput(name,0).use {
                        check(bmp.compress(Bitmap.CompressFormat.PNG,100,it))
                    }
                }
            }
            if (!capture) return
        }
    }
}
