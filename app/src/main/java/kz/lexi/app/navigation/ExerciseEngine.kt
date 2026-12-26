package kz.lexi.app.navigation

import java.text.BreakIterator
import java.text.Normalizer
import java.util.Locale
import kotlin.random.Random

internal enum class ExerciseType(val label: String) {
    Flashcards("Карточкалар"), Writing("Жазу"), Quiz("Тест"), Listening("Тыңдау"),
    Dictation("Диктант"), Blank("Бос орынды толтыру")
}

internal object AnswerValidator {
    fun normalize(value: String, language: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFC).trim()
            .split(Regex("[\\p{Z}\\s]+")).joinToString(" ").lowercase(Locale.forLanguageTag(language))
    fun matches(value: String, expected: String, language: String) =
        normalize(value, language) == normalize(expected, language)
}

internal data class GeneratedExercise(val prompt: String, val expected: String,
    val options: List<String> = emptyList(), val mask: String = "")

internal object ExerciseGenerator {
    fun generate(type: ExerciseType, source: String, translation: String, language: String,
                 distractors: List<String>, random: Random): GeneratedExercise {
        if (type == ExerciseType.Quiz || type == ExerciseType.Listening) {
            val key = AnswerValidator.normalize(translation,"kk")
            val choices = distractors.distinctBy { AnswerValidator.normalize(it,"kk") }
                .filter { AnswerValidator.normalize(it,"kk") != key }.shuffled(random).take(3)
            return GeneratedExercise(source, translation, (choices + translation).shuffled(random))
        }
        if (type == ExerciseType.Flashcards) return GeneratedExercise(source,translation)
        val mask = if (type == ExerciseType.Blank) {
            val iterator = BreakIterator.getCharacterInstance(Locale.forLanguageTag(language))
            iterator.setText(source)
            val boundaries = generateSequence(iterator.first()) { iterator.next().takeUnless { i -> i == BreakIterator.DONE } }.toList()
            val letters = boundaries.zipWithNext().filter { (a,_) -> Character.isLetter(source.codePointAt(a)) }
            val gap = letters.getOrNull(letters.size / 2)
            if (gap == null) "" else source.replaceRange(gap.first,gap.second,"＿")
        } else ""
        return GeneratedExercise(translation,source,mask = mask)
    }
}
