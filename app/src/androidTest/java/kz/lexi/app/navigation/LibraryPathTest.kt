package kz.lexi.app.navigation

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.*
import androidx.test.platform.app.InstrumentationRegistry
import java.time.*
import java.util.UUID
import kz.lexi.core.designsystem.*
import kz.lexi.core.model.*
import kz.lexi.core.presentation.LoadState
import kz.lexi.feature.home.HomeUiState
import kz.lexi.feature.onboarding.ProficiencyLevel
import kz.lexi.feature.statistics.StatisticsUiState
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

import kz.lexi.feature.dictionary.DictionaryUiState
import kz.lexi.feature.search.SearchUiState
import kz.lexi.domain.repository.DictionaryEntry

class LibraryPathTest {
    @get:Rule val ui = createComposeRule()
    private val names = listOf("Saved", "Topic", "Search", "Detail", "Path", "Preview")
    private val word = VocabularyEntry("test", "Discover", "Ашу", Language.ENGLISH, VocabularyTopic.Technology, ProficiencyLevel.A1)
    private val lesson = LearningLesson("lesson", word.topic, word.level, listOf(word), LessonProgress(0,1), LessonStatus.Available)
    private val day = LocalDate.of(2026,12,25)
    private val plan = LearningPlan(LearningPath(listOf(LearningUnit(word.topic,listOf(lesson)))),
        DailyLearningPlan(day,10,0,1,0,word), emptyMap(), word.language, word.level)
    private val owner = UUID.randomUUID()
    private val meta = RecordMeta(Instant.EPOCH, Instant.EPOCH)
    private val words = listOf("River" to "Өзен", "Mountain" to "Тау", "Forest" to "Орман").map {
        Word(UUID.randomUUID(), owner, Language.ENGLISH, it.first, it.second, meta)
    }
    private val entry = DictionaryEntry("river", Language.ENGLISH, Language.KAZAKH,
        "Өзен", "A natural stream of water flowing towards a lake, sea or another river.", "/ˈrɪvə/", null)

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("lexiCapture") != "true") return
        val bmp = ui.onRoot().captureToImage().asAndroidBitmap()
        InstrumentationRegistry.getInstrumentation().targetContext.openFileOutput("ui5-$name.png",0).use {
            check(bmp.compress(Bitmap.CompressFormat.PNG,100,it))
        }
    }

    @Test fun allTopicsOpenTheirOwnWords() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val catalog = context.assets.open("vocabulary_v1.psv").bufferedReader().use { VocabularyCatalog.parse(it.readLines()) }
        assertEquals(648, catalog.size)
        val groups = catalog.filter { it.language == Language.ENGLISH }.groupBy { it.topic }
        assertEquals(12, groups.size)
        val units = groups.map { (topic, entries) ->
            LearningUnit(topic, listOf(LearningLesson(topic.name, topic, word.level, entries,
                LessonProgress(0,entries.size), LessonStatus.Available)))
        }
        val full = LearningPlan(LearningPath(units), plan.day, emptyMap(), word.language, word.level)
        val labels = context.resources.getStringArray(kz.lexi.app.R.array.path_topics)
        ui.setContent {
            LexiScaffold(MascotChoice(), ScaffoldDefaults.contentWindowInsets, {}) { pad ->
                Box(Modifier.padding(pad)) { TopicContent(full,null,"",false,{}, {}, {}, {}) }
            }
        }
        for ((topic, entries) in groups) {
            val title = labels[topic.ordinal]
            ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(title))
            ui.onNodeWithText(title).performClick()
            ui.onNodeWithText(entries[1].text).performClick()
            ui.onNodeWithText(entries[1].translation).assertExists()
            repeat(2) { ui.onNodeWithContentDescription("Артқа").performClick() }
        }
    }

    @Test fun matrix() {
        var page by mutableIntStateOf(0)
        var choice by mutableStateOf(MascotChoice())
        val results = SearchUiState(query = entry.text, results = LoadState.Success(listOf(entry)))
        ui.setContent {
            LexiScaffold(choice, ScaffoldDefaults.contentWindowInsets, {}) { pad ->
                Box(Modifier.padding(pad)) {
                    key(page) {
                        when (page) {
                            0 -> DictionaryContent(DictionaryUiState(savedWords = LoadState.Success(words)),
                                word.language, {}, {}, {}, {}, { null })
                            1 -> TopicContent(plan, word.topic, "", false, {}, {}, {}, {})
                            2 -> SearchContent(results, {}, {}, {})
                            3 -> LookupContent(results, 0, {}, {}, {})
                            4 -> PathContent(plan, {}, {})
                            else -> LessonPreview(plan, lesson, {}, false, {}, {})
                        }
                    }
                }
            }
        }
        for (theme in listOf(MascotTheme.Light,MascotTheme.Dark)) for (type in MascotType.entries) {
            for (i in names.indices) {
                ui.runOnIdle { choice = MascotChoice(type,theme); page = i }
                ui.mainClock.advanceTimeBy(650)
                ui.waitForIdle()
                ui.onRoot().assertExists()
                capture("${names[i]}-$type-$theme")
            }
        }
    }
}
