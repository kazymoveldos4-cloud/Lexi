package kz.lexi.core.designsystem

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.*
import org.junit.Test

class FoundationTest {
    @Test fun foregroundContrast() {
        with(LexiColors) {
            for (fill in listOf(Lime, Canvas, Peach, Sky, Lilac, Rose, Sun, White)) {
                assertTrue((fill.luminance() + .05) / (text.luminance() + .05) >= 4.5)
            }
            assertTrue((Canvas.luminance() + .05) / (Muted.luminance() + .05) >= 4.5)
        }
    }

    @Test fun scaleAndTouchMinimum() {
        assertEquals(48.dp, LexiSpace.touch)
        assertEquals(24.dp, LexiSpace.screen)
        assertEquals(40.sp, LexiType.display.fontSize)
        assertEquals(FontWeight.ExtraBold, LexiType.display.fontWeight)
        assertEquals(28.sp, LexiType.heading.fontSize)
        assertEquals(16.sp, LexiType.body.fontSize)
        assertEquals(12.sp, LexiType.caption.fontSize)
    }
}
