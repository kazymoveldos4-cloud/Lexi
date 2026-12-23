package kz.lexi.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import kz.lexi.core.designsystem.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class StickerTest {
    @get:Rule val ui = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("lexiCapture") != "true") return
        val bitmap = ui.onRoot().captureToImage().asAndroidBitmap()
        context.openFileOutput("$name.png", 0).use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    @Test fun catalogDecodesWithoutDensityScaling() {
        assertEquals(9, Sticker.entries.size)
        assertEquals(9, Sticker.entries.map { it.id }.distinct().size)
        assertEquals(9, Sticker.entries.map { it.image }.distinct().size)
        for (item in Sticker.entries) {
            assertEquals("sticker_${item.id}", context.resources.getResourceEntryName(item.image))
            assertTrue(context.getString(item.title).isNotBlank())
            val bitmap = checkNotNull(BitmapFactory.decodeResource(context.resources, item.image))
            assertEquals(600, bitmap.width)
            assertEquals(600, bitmap.height)
            assertTrue(bitmap.hasAlpha())
            assertEquals(0, bitmap.getPixel(0, 0) ushr 24)
            assertTrue(bitmap.allocationByteCount <= 600 * 600 * 4)
            bitmap.recycle()
        }
    }

    @Test fun cardSelectionDoesNotUnlockAndTabsAreAccessible() {
        ui.setContent {
            var selected by remember { mutableStateOf(Sticker.Speech) }
            var tab by remember { mutableIntStateOf(0) }
            LexiTheme {
                Surface(color = LexiColors.Canvas) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding(), verticalArrangement = Arrangement.Center) {
                        Column(Modifier.selectableGroup().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Sticker.entries.chunked(3).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    row.forEach { item ->
                                        LexiStickerCard(item, item.ordinal >= 4, selected == item,
                                            { selected = item }, Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                        LexiBottomNavigation(
                            listOf(
                                LexiTab("Басты", Sticker.Speech), LexiTab("Сөздік", Sticker.Book),
                                LexiTab("Статистика", Sticker.Star), LexiTab("Профиль", Sticker.Owl),
                            ),
                            tab, { tab = it },
                        )
                    }
                }
            }
        }
        val speech = ui.onNodeWithText("Сөз бастауы")
        speech.assertIsSelected().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Ашылды"))
        capture("stickers")
        val star = ui.onNodeWithText("Жетістік")
        star.performClick()
        star.assertIsSelected().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Жабық"))
        speech.assertIsNotSelected()
        listOf("Сөздік", "Статистика", "Профиль", "Басты").forEach {
            ui.onNodeWithText(it).performClick().assertIsSelected()
        }
        ui.onNodeWithText("Статистика").performClick()
        capture("selection")
    }

    @Test fun focusAndRewardSettle() {
        ui.setContent {
            LexiTheme {
                Surface(color = LexiColors.Canvas) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp)) {
                        LexiStickerPreview(Sticker.Globe, locked = false, animate = true)
                        LexiRewardCard(Sticker.Trophy, "Жетістіктер",
                            Modifier.fillMaxWidth(), animate = true)
                    }
                }
            }
        }
        ui.waitForIdle()
        ui.onNodeWithText("Жаһангер").assertIsDisplayed()
        ui.onNodeWithText("Чемпион").assertIsDisplayed()
        capture("focus")
    }
}
