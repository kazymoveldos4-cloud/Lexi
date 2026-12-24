package kz.lexi.app

import android.graphics.Paint
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import kz.lexi.core.designsystem.*
import kz.lexi.core.designsystem.R as DesignR
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class DesignSystemTest {
    @get:Rule val ui = createComposeRule()

    @Test fun kazakhFontsAndTheme() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val letters = "ӘҒҚҢӨҰҮҺІәғқңөұүһі"
        for (id in listOf(DesignR.font.lexi_regular, DesignR.font.lexi_bold, DesignR.font.lexi_extrabold)) {
            val paint = Paint().apply { typeface = resources.getFont(id) }
            letters.forEach { assertTrue(it.toString(), paint.hasGlyph(it.toString())) }
        }
        ui.setContent {
            LexiTheme {
                val dark = androidx.compose.foundation.isSystemInDarkTheme()
                assertEquals(MascotPalette.of(MascotType.Ocean, dark).background, MaterialTheme.colorScheme.background)
                assertEquals(LexiType.family, MaterialTheme.typography.bodyLarge.fontFamily)
                Text(letters)
            }
        }
        ui.onNodeWithText(letters).assertIsDisplayed()
    }

    @Test fun busyButtonBlocksSecondClickAndChipIsHoisted() {
        var clicks = 0
        ui.setContent {
            var busy by remember { mutableStateOf(false) }
            var selected by remember { mutableStateOf(false) }
            LexiTheme {
                Column {
                    LexiPrimaryButton("Кіру", { clicks++; busy = true }, loading = busy)
                    LexiSecondaryButton("Бастау", {}, enabled = false)
                    LexiChip("Бүгін", selected, { selected = !selected })
                }
            }
        }
        ui.onNodeWithText("Кіру").assertHeightIsAtLeast(48.dp).performClick()
        ui.onNodeWithText("Кіру").assertIsNotEnabled()
        ui.onNodeWithText("Бастау").assertIsNotEnabled()
        ui.onNodeWithText("Бүгін").assertIsNotSelected().performClick()
        ui.onNodeWithText("Бүгін").assertIsSelected()
        assertEquals(1, clicks)
    }

    @Test fun fieldsAndRetryExposeActions() {
        var retries = 0
        ui.setContent {
            var visible by remember { mutableStateOf(false) }
            LexiTheme {
                Column {
                    LexiTextField("", {}, "Сөз", errorMessage = "Сөзді енгізіңіз")
                    LexiPasswordField("", {}, visible, { visible = it })
                    LexiErrorState("Қате", { retries++ })
                }
            }
        }
        ui.onNodeWithText("Сөзді енгізіңіз").assertIsDisplayed()
        ui.onNodeWithText("Көрсету").performClick()
        ui.onNodeWithText("Жасыру").assertIsDisplayed()
        ui.onNodeWithText("Қайталау").performClick()
        assertEquals(1, retries)
    }

    @Test fun compactNavigationSupportsLargeText() {
        ui.setContent {
            var index by remember { mutableIntStateOf(0) }
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                LexiTheme {
                    LexiBottomNavigation(
                        listOf(
                            LexiTab("Басты", Sticker.Speech), LexiTab("Сөздік", Sticker.Book),
                            LexiTab("Статистика", Sticker.Star), LexiTab("Профиль", Sticker.Owl),
                        ),
                        index, { index = it }, Modifier.width(320.dp),
                    )
                }
            }
        }
        ui.onNodeWithText("Басты").assertIsSelected()
        ui.onNodeWithText("Статистика").assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        ui.onNodeWithText("Статистика").assertIsSelected()
    }
}
