package com.madruga665.pdfreader.core.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ScrollableDistanceCalculatorTest {

    private fun geometry(
        width: Float = 600f,
        height: Float = 800f,
        spacing: Float = 0f,
        ratios: List<Float> = listOf(0.75f, 0.75f, 0.75f)
    ) = ScrollGeometry(width, height, spacing, ratios)

    @Test
    fun `content height sums page heights`() {
        assertEquals(2400.0, ScrollableDistanceCalculator.contentHeightPx(geometry()), 1e-6)
    }

    @Test
    fun `content height adds spacing per page`() {
        assertEquals(2424.0, ScrollableDistanceCalculator.contentHeightPx(geometry(spacing = 8f)), 1e-6)
    }

    @Test
    fun `ratio is clamped between 0_2 and 5_0`() {
        val content = ScrollableDistanceCalculator.contentHeightPx(geometry(ratios = listOf(0.1f, 10f)))
        assertEquals(600.0 / 0.2 + 600.0 / 5.0, content, 1e-6)
    }

    @Test
    fun `non finite ratio falls back to 0_75`() {
        val content = ScrollableDistanceCalculator.contentHeightPx(
            geometry(ratios = listOf(Float.NaN, Float.POSITIVE_INFINITY))
        )
        assertEquals(1600.0, content, 1e-6)
    }

    @Test
    fun `distance subtracts viewport height`() {
        assertEquals(1600.0, ScrollableDistanceCalculator.scrollableDistancePx(geometry()), 1e-6)
    }

    @Test
    fun `distance is zero when content fits viewport`() {
        assertEquals(0.0, ScrollableDistanceCalculator.scrollableDistancePx(geometry(height = 2400f)), 0.0)
        assertEquals(0.0, ScrollableDistanceCalculator.scrollableDistancePx(geometry(height = 5000f)), 0.0)
    }

    @Test
    fun `unmeasured viewport yields zero distance`() {
        assertEquals(0.0, ScrollableDistanceCalculator.scrollableDistancePx(geometry(width = 0f, height = 0f)), 0.0)
        assertEquals(0.0, ScrollableDistanceCalculator.scrollableDistancePx(geometry(height = 0f)), 0.0)
    }

    @Test
    fun `rotation changes distance`() {
        val portrait = ScrollableDistanceCalculator.scrollableDistancePx(geometry(width = 600f, height = 1000f))
        val landscape = ScrollableDistanceCalculator.scrollableDistancePx(geometry(width = 1000f, height = 600f))
        assertEquals(1400.0, portrait, 1e-6)
        assertEquals(3400.0, landscape, 1e-6)
        assertNotEquals(portrait, landscape, 1e-6)
    }
}
