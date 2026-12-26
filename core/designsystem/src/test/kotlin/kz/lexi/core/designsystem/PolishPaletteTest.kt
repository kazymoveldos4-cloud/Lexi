package kz.lexi.core.designsystem

import androidx.compose.ui.graphics.Color
import org.junit.Assert.*
import org.junit.Test

class PolishPaletteTest {
    @Test fun accentsAreStableAcrossBothResolvedThemes() {
        val expected = mapOf(
            MascotType.Ocean to Color(0xFF087FFF),
            MascotType.Bloom to Color(0xFFE93D8D),
            MascotType.Mint to Color(0xFF159B58),
            MascotType.Sunny to Color(0xFFD98B00),
            MascotType.Luna to Color(0xFF8242E5),
        )
        for ((type, accent) in expected) {
            val light = MascotPalette.of(type, false)
            val dark = MascotPalette.of(type, true)
            assertEquals(accent, light.accent)
            assertEquals(accent, dark.accent)
            assertNotEquals(light.background, dark.background)
            assertNotEquals(light.top, dark.top)
        }
    }
}
