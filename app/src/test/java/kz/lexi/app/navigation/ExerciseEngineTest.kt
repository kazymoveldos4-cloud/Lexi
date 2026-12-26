package kz.lexi.app.navigation

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class ExerciseEngineTest {
    @Test fun preservesDiacriticsAndHandlesTurkishCaseAndDecomposition() {
        assertTrue(AnswerValidator.matches("  E\u0301cole  ","école","fr"))
        assertFalse(AnswerValidator.matches("ecole","école","fr"))
        assertTrue(AnswerValidator.matches("IŞIK","ışık","tr"))
        assertTrue(AnswerValidator.matches("two   words","two words","en"))
    }
    @Test fun allModesUseOnlyProvidedWords() {
        for(mode in ExerciseType.entries) {
            val q=ExerciseGenerator.generate(mode,"computer","компьютер","en",
                listOf("кітап","кітап","КОМПЬЮТЕР"),Random(7))
            if(mode in listOf(ExerciseType.Quiz,ExerciseType.Listening)) {
                assertEquals(setOf("кітап","компьютер"),q.options.toSet())
                assertEquals(2,q.options.size)
            }
            if(mode==ExerciseType.Blank) assertTrue(q.mask.contains("＿"))
        }
    }
}
