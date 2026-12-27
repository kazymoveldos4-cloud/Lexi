package kz.lexi.core.designsystem

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class CarouselTest {
    @Test fun rapidSelectionTakesShortestRouteAcrossBothEnds() {
        var page = 5000
        repeat(1000) { i ->
            val index = listOf(4, 0, 2, 1, 3)[i % 5]
            val next = nearestMascotPage(page, index, MascotType.entries.size)
            assertEquals(index, next % 5)
            assertTrue(abs(next - page) <= 2)
            page = next
        }
    }
}
