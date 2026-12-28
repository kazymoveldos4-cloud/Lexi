package kz.lexi.app.navigation

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalTime
import java.util.UUID
import kz.lexi.core.designsystem.*
import kz.lexi.core.model.Language
import kz.lexi.data.database.dao.AttemptFact
import kz.lexi.feature.onboarding.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ProfileMatrixTest {
    @get:Rule val ui = createComposeRule()
    private val names = listOf("Notebook","Achievements","Reward","Personal","Study","Companion","Appearance","Notifications")
    private val plan = LearningPreferences(Language.ENGLISH,ProficiencyLevel.A1,setOf(LearningGoal.Study),
        time=DailyStudyDuration.Ten)
    private val entries = listOf("House" to "Үй","Discover" to "Ашу","Beautiful" to "Әдемі","Enough" to "Жеткілікті",
        "River" to "Өзен","Water" to "Су").mapIndexed { i,p ->
        MistakeEntry(AttemptFact(UUID.randomUUID(),p.first,p.second,"en","Writing","test",p.first,1,false,0,
            null,0,UUID.randomUUID(),UUID.randomUUID(),false),listOf(3,2,2,1,1,1)[i],
            MistakeStatus.entries[(i-3).coerceAtLeast(0)],false,Difficulty.Normal)
    }
    private fun awards(n: Int) = AwardsState(Award.entries.associateWith { if(it.ordinal<n) it.goal else 0L },
        Streak(0,0,0,emptyList()),Award.entries.take(n).associateWith { 1L })

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("lexiCapture")!="true") return
        val bmp=ui.onRoot().captureToImage().asAndroidBitmap()
        InstrumentationRegistry.getInstrumentation().targetContext.openFileOutput("ui7-$name.png",0).use {
            check(bmp.compress(Bitmap.CompressFormat.PNG,100,it))
        }
    }

    @Test fun matrix() {
        var choice by mutableStateOf(MascotChoice())
        var page by mutableIntStateOf(0)
        ui.setContent {
            LexiScaffold(choice,ScaffoldDefaults.contentWindowInsets,{}) { pad ->
                Box(Modifier.padding(pad)) {
                    key(choice,page) {
                        when(page) {
                            0 -> NotebookContent(NotebookState(entries),{},{})
                            1 -> AwardsScreen(awards(2)) {}
                            2 -> RewardContent(Award.First,{},{})
                            3 -> PersonalInfo("Lexi","test@example.org",false,{},{})
                            4 -> StudySettings(plan,10,false,{},{}) { _,_ -> }
                            5 -> MascotPicker(choice,{},{})
                            6 -> AppearanceSettings(choice,false,{},{})
                            7 -> NotificationSettings(LocalTime.of(19,30),false,{},{})
                        }
                    }
                }
            }
        }
        for (theme in listOf(MascotTheme.Light,MascotTheme.Dark)) for (type in MascotType.entries) {
            for(i in names.indices) {
                ui.runOnIdle { choice=MascotChoice(type,theme); page=i }
                ui.waitForIdle()
                ui.mainClock.advanceTimeBy(500)
                ui.onRoot().assertExists()
                capture("${names[i]}-$type-$theme")
            }
        }
    }

    @Test fun collectionAndDetails() {
        ui.setContent { LexiTheme(MascotChoice()) { AwardsScreen(awards(9)) {} } }
        capture("all")
        for (item in Award.entries) {
            ui.onNodeWithText(item.title).performScrollTo().performClick()
            ui.onNodeWithText(item.rule).assertExists()
            ui.onNodeWithText("Жабу").performClick()
        }
    }

    @Test fun filters() {
        ui.setContent { LexiTheme(MascotChoice()) { NotebookContent(NotebookState(entries),{},{}) } }
        ui.onNodeWithText("House").assertExists()
        ui.onNodeWithText("Жаттығылған").performClick()
        ui.onNodeWithText("River").assertExists()
        ui.onNodeWithText("Меңгерілген").performClick()
        ui.onNodeWithText("Water").assertExists()
        ui.onNodeWithText("Қайталау").assertDoesNotExist()
        ui.onNode(hasSetTextAction()).performTextInput("abc")
        ui.onNodeWithText("Сәйкес сөз табылмады").assertExists()
    }

    @Test fun appearanceIsExplicit() {
        val original=MascotChoice(MascotType.Luna,MascotTheme.Dark)
        var choice=original
        ui.setContent { LexiTheme(original) { AppearanceSettings(original,false,{}) { choice=it } } }
        ui.onNodeWithText("Ашық").performClick()
        assertEquals(original,choice)
        ui.onNodeWithText("Жүйе").performClick()
        ui.onNodeWithText("Сақтау").performScrollTo().performClick()
        ui.waitForIdle()
        assertEquals(original.copy(theme=MascotTheme.System),choice)
    }
}
