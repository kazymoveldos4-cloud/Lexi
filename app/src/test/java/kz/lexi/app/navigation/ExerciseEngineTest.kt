package kz.lexi.app.navigation

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class ExerciseEngineTest {
    @Test fun intervalPreviewAndUnicodeCloze() {
        val next = kz.lexi.domain.SpacedRepetition
        val ratings = kz.lexi.core.model.ReviewRating.entries
        assertEquals(listOf(10L,1440L,4320L,10080L),ratings.map { next.nextInterval(null,it).toMinutes() })
        assertEquals(listOf(10L,20160L,20160L,20160L),ratings.map { next.nextInterval(java.time.Duration.ofDays(7),it).toMinutes() })
        assertTrue(AnswerValidator.matches("학교",java.text.Normalizer.normalize("학교",java.text.Normalizer.Form.NFD),"ko"))
        val q = ExerciseGenerator.cloze("학교","мектеп","ko",listOf("학교","집","책","물","물"),Random(7))
        assertEquals(4,q.options.toSet().size)
        assertEquals("학교",q.expected)
        assertTrue(q.mask.contains("___") && !q.mask.contains(q.expected))
    }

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
