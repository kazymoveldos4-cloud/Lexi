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

class MainScreensTest {
    @get:Rule val ui = createComposeRule()
    private val names = listOf("Home", "Library", "Learning", "Statistics", "Leaderboard", "Profile")
    private val word = VocabularyEntry("test", "Discover", "Ашу", Language.ENGLISH, VocabularyTopic.Technology, ProficiencyLevel.A1)
    private val lesson = LearningLesson("lesson", word.topic, word.level, listOf(word), LessonProgress(0,1), LessonStatus.Available)
    private val day = LocalDate.of(2026,12,25)
    private val plan = LearningPlan(LearningPath(listOf(LearningUnit(word.topic,listOf(lesson)))),
        DailyLearningPlan(day,10,0,1,0,word), emptyMap(), word.language, word.level)
    private val owner = UUID.randomUUID()
    private val week = listOf(10L,25L,15L,40L,30L).mapIndexed { i, xp ->
        DailyStats(owner, day.minusDays(4L-i), ZoneOffset.UTC, 3, xp, 3)
    }
    private val stats = StatisticsUiState(today = week.last(), dailyStats = LoadState.Success(week), streak = 3,
        vocabulary = VocabularyStats(30,20,12,2,.5))
    private val tabs = listOf(LexiTab("Басты",Sticker.Speech), LexiTab("Кітапхана",Sticker.Book),
        LexiTab("Оқу",Sticker.Pencil), LexiTab("Статистика",Sticker.Star), LexiTab("Профиль",Sticker.Owl))
    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("lexiCapture") != "true") return
        val bmp = ui.onRoot().captureToImage().asAndroidBitmap()
        InstrumentationRegistry.getInstrumentation().targetContext.openFileOutput("ui4-$name.png",0).use {
            check(bmp.compress(Bitmap.CompressFormat.PNG,100,it))
        }
    }

    @Test fun matrix() {
        var page by mutableIntStateOf(0)
        var choice by mutableStateOf(MascotChoice())
        val awards = AwardsState(Award.entries.associateWith { if (it == Award.Lessons) 3L else 0L },
            Streak(3,3,3,emptyList()), mapOf(Award.First to 1L,Award.Words to 1L))
        ui.setContent {
            CompositionLocalProvider(LocalAwards provides awards) {
                LexiScaffold(choice, ScaffoldDefaults.contentWindowInsets, {
                    LexiBottomNavigation(tabs, listOf(0,1,2,3,3,4)[page], {})
                }) { pad ->
                    Box(Modifier.padding(pad).consumeWindowInsets(pad)) {
                        key(page) {
                            when (page) {
                                0 -> MainHome(HomeUiState(dailyGoal=10,dueWordsCount=0),plan,{}, {}, {}, {}) { IconButton({}) { Text("♪", style = LexiType.heading) } }
                                1 -> LibraryMain(0L, {}, {}, {})
                                2 -> StudyMain(plan, {}, {}, {}, {})
                                3 -> StatsMain(stats, {}, {}, {})
                                4 -> RankingMain(emptyList()) {}
                                else -> ProfileMain("Елдос", {}, {}, {}, {}, {})
                            }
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
                ui.onNodeWithText(listOf("Күндік мақсат","Тақырыптар","Жаттығулар","Жетістіктер",
                    "Рейтинг әзірге қолжетімсіз","Жеке мәліметтер")[i]).assertExists()
                capture("${names[i]}-$type-$theme")
            }
        }
    }

    @Test fun rankedRowsOnlyWhenProvided() {
        var returned = false
        ui.setContent {
            LexiTheme {
                RankingMain((4..11).map {
                    RankedLearner(it,"Тест $it",MascotType.entries[it % 5],(12L-it)*30,it==6)
                }) { returned = true }
            }
        }
        ui.onNodeWithText("Сен").assertExists()
        ui.onNodeWithText("Тест 11").assertExists()
        capture("sample-ranking")
        ui.onNodeWithContentDescription("Статистикаға оралу").performClick()
        ui.runOnIdle { assertTrue(returned) }
    }

    @Test fun compactLargeFontAllModesAndTopics() {
        val modes = mutableSetOf<ExerciseType>()
        val topics = mutableSetOf<VocabularyTopic?>()
        var study by mutableStateOf(true)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density,1.5f)) {
                LexiTheme {
                    Box(Modifier.width(320.dp).height(520.dp)) {
                        if (study) StudyMain(plan, {}, {}, {}, { modes.add(it) })
                        else LibraryMain(0, {}, {}, { topics.add(it) })
                    }
                }
            }
        }
        for (mode in ExerciseType.entries) ui.onNodeWithText(mode.label).performScrollTo().performClick()
        ui.runOnIdle { assertEquals(6,modes.size); study = false }
        for (topic in listOf("Технология","Саяхат","Күнделікті өмір","Білім","Жұмыс","Мәдениет","Барлық сөздер"))
            ui.onNodeWithText(topic).performScrollTo().performClick()
        ui.runOnIdle { assertEquals(7,topics.size); assertTrue(null in topics) }
    }

    @Test fun weekStartsMondayAndDoesNotInventActivity() {
        assertEquals(listOf(10L,25L,15L,40L,30L,0L,0L),weekXp(stats))
        assertEquals(List(7) { 0L },weekXp(stats.copy(dailyStats = LoadState.Empty)))
    }
}
