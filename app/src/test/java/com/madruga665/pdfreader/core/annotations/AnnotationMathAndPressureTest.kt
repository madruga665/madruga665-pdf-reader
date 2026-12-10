package com.madruga665.pdfreader.core.annotations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class AnnotationMathAndPressureTest {

    @Test
    fun `AnnotationCoordinateMapper normalizes clamps to page bounds and maps consistently across zoom and export scales`() {
        val inside = AnnotationCoordinateMapper.toNormalized(
            pxX = 300f,
            pxY = 600f,
            pageWidthPx = 1000f,
            pageHeightPx = 1500f,
            pressure = 0.65f
        )
        assertEquals(0.3f, inside.x, 0.0001f)
        assertEquals(0.4f, inside.y, 0.0001f)
        assertEquals(0.65f, inside.pressure!!, 0.0001f)

        // Points dragged beyond page boundaries must be strictly clamped to [0, 1] (RN-07)
        val outside = AnnotationCoordinateMapper.toNormalized(
            pxX = -120f,
            pxY = 2500f,
            pageWidthPx = 1000f,
            pageHeightPx = 1500f
        )
        assertEquals(0.0f, outside.x, 0.0001f)
        assertEquals(1.0f, outside.y, 0.0001f)

        // Mapping to screen at 1x, 2.5x zoom, and PDF points preserves exact relative ratio (RN-06, RNF-03)
        val screen1x = AnnotationCoordinateMapper.toPagePixels(inside, 1080f, 1528f)
        val screenZoom = AnnotationCoordinateMapper.toPagePixels(inside, 2700f, 3820f)
        val exportPt = AnnotationCoordinateMapper.toPagePixels(inside, 612f, 792f)

        assertEquals(0.3f, screen1x.x / 1080f, 0.0001f)
        assertEquals(0.3f, screenZoom.x / 2700f, 0.0001f)
        assertEquals(0.3f, exportPt.x / 612f, 0.0001f)
        assertEquals(0.4f, exportPt.y / 792f, 0.0001f)

        assertEquals(3.06f, AnnotationCoordinateMapper.strokeWidthToPixels(0.005f, 612f), 0.001f)
        assertEquals(17.136f, AnnotationCoordinateMapper.fontSizeToPixels(0.028f, 612f), 0.001f)
    }

    @Test
    fun `AnnotationCoordinateMapper handles zero or negative page dimensions safely`() {
        val safe = AnnotationCoordinateMapper.toNormalized(50f, 50f, 0f, -10f)
        assertEquals(0.0f, safe.x, 0.0001f)
        assertEquals(0.0f, safe.y, 0.0001f)
    }

    @Test
    fun `PressureStrokeCalculator varies stroke width smoothly with stylus pressure and falls back to uniform when unavailable`() {
        val stylusPoints = listOf(
            NormalizedPoint(0.1f, 0.1f, 0.15f),
            NormalizedPoint(0.2f, 0.1f, 0.50f),
            NormalizedPoint(0.3f, 0.1f, 0.95f)
        )
        assertTrue(PressureStrokeCalculator.hasMeaningfulPressure(stylusPoints))

        val baseWidth = 10f
        val variedWidths = PressureStrokeCalculator.computePointWidthsPx(
            points = stylusPoints,
            baseWidthPx = baseWidth,
            isPressureSensitive = true
        )
        assertEquals(3, variedWidths.size)
        // Smooth EMA progression: light < medium < heavy, strictly within [0.45x, 1.65x]
        assertTrue(variedWidths[0] < variedWidths[1])
        assertTrue(variedWidths[1] < variedWidths[2])
        variedWidths.forEach { w ->
            assertTrue(w >= baseWidth * PressureStrokeCalculator.MIN_WIDTH_MULTIPLIER - 0.01f)
            assertTrue(w <= baseWidth * PressureStrokeCalculator.MAX_WIDTH_MULTIPLIER + 0.01f)
        }

        // Finger / null pressure fallback -> uniform baseWidth
        val fingerPoints = listOf(
            NormalizedPoint(0.1f, 0.1f, null),
            NormalizedPoint(0.2f, 0.1f, null),
            NormalizedPoint(0.3f, 0.1f, null)
        )
        assertFalse(PressureStrokeCalculator.hasMeaningfulPressure(fingerPoints))
        val uniformFinger = PressureStrokeCalculator.computePointWidthsPx(fingerPoints, baseWidth, isPressureSensitive = true)
        assertEquals(listOf(10f, 10f, 10f), uniformFinger)

        // Constant 1.0f pressure (hardware without pressure sensor) -> uniform fallback
        val constantFull = listOf(
            NormalizedPoint(0.1f, 0.1f, 1.0f),
            NormalizedPoint(0.2f, 0.1f, 1.0f),
            NormalizedPoint(0.3f, 0.1f, 1.0f)
        )
        assertFalse(PressureStrokeCalculator.hasMeaningfulPressure(constantFull))
        val uniformConst = PressureStrokeCalculator.computePointWidthsPx(constantFull, baseWidth, isPressureSensitive = true)
        assertEquals(listOf(10f, 10f, 10f), uniformConst)

        // Highlighter (isPressureSensitive = false) -> always uniform even with stylus pressure
        val highlighterWidths = PressureStrokeCalculator.computePointWidthsPx(stylusPoints, baseWidth, isPressureSensitive = false)
        assertEquals(listOf(10f, 10f, 10f), highlighterWidths)
    }

    @Test
    fun `PressureStrokeCalculator builds single dot segment for 1-point stroke and N-1 segments for polyline`() {
        val dotSegments = PressureStrokeCalculator.buildSegments(
            points = listOf(NormalizedPoint(0.5f, 0.5f, 0.5f)),
            pageWidthPx = 1000f,
            pageHeightPx = 1000f,
            strokeWidthRatio = 0.01f,
            isPressureSensitive = true
        )
        assertEquals(1, dotSegments.size)
        assertEquals(500f, dotSegments[0].startX, 0.01f)
        assertEquals(500f, dotSegments[0].endX, 0.01f)
        assertTrue(dotSegments[0].widthPx > 0f)

        val polySegments = PressureStrokeCalculator.buildSegments(
            points = listOf(
                NormalizedPoint(0.1f, 0.2f, 0.2f),
                NormalizedPoint(0.4f, 0.2f, 0.6f),
                NormalizedPoint(0.7f, 0.5f, 0.9f)
            ),
            pageWidthPx = 1000f,
            pageHeightPx = 1000f,
            strokeWidthRatio = 0.01f,
            isPressureSensitive = true
        )
        assertEquals(2, polySegments.size)
        assertTrue(polySegments[1].widthPx > polySegments[0].widthPx)
    }

    @Test
    fun `AnnotationGeometry computes normalized bounds regardless of drag direction`() {
        val rect = AnnotationGeometry.normalizedBounds(
            start = NormalizedPoint(0.8f, 0.7f),
            end = NormalizedPoint(0.2f, 0.3f)
        )
        assertEquals(0.2f, rect.left, 0.0001f)
        assertEquals(0.3f, rect.top, 0.0001f)
        assertEquals(0.8f, rect.right, 0.0001f)
        assertEquals(0.7f, rect.bottom, 0.0001f)
        assertEquals(0.6f, rect.width, 0.0001f)
        assertEquals(0.4f, rect.height, 0.0001f)
    }

    @Test
    fun `AnnotationGeometry computes symmetric arrow wings pointing back from tip`() {
        val start = PagePointPx(100f, 200f)
        val end = PagePointPx(500f, 200f)
        val arrow = AnnotationGeometry.computeArrowHeadPx(start, end, strokeWidthPx = 8f)

        assertEquals(end, arrow.tip)
        // Both wings must lie behind the tip (x < 500) and be symmetric around y = 200
        assertTrue(arrow.leftWing.x < end.x)
        assertTrue(arrow.rightWing.x < end.x)
        assertEquals(arrow.leftWing.x, arrow.rightWing.x, 0.01f)
        assertEquals(200f - arrow.leftWing.y, arrow.rightWing.y - 200f, 0.01f)

        val leftLen = hypot(end.x - arrow.leftWing.x, end.y - arrow.leftWing.y)
        val rightLen = hypot(end.x - arrow.rightWing.x, end.y - arrow.rightWing.y)
        assertEquals(leftLen, rightLen, 0.01f)
        assertTrue(leftLen > 10f)
    }

    @Test
    fun `AnnotationGeometry estimates TextNote bounding box confined inside page bounds`() {
        val note = PdfAnnotation.TextNote(
            id = "t-1",
            documentId = "doc-1",
            pageIndex = 0,
            position = NormalizedPoint(0.85f, 0.90f),
            text = "Nota longa perto da borda inferior direita da página",
            colorArgb = AnnotationPalette.INK_BLACK,
            fontSizeRatio = 0.028f,
            maxWidthRatio = 0.45f,
            zOrder = 0,
            createdAt = 1L,
            updatedAt = 1L
        )
        val bounds = AnnotationGeometry.estimateTextNoteBounds(note, pageAspectRatio = 0.75f)
        assertTrue(bounds.left >= 0.0f)
        assertTrue(bounds.top >= 0.0f)
        assertTrue(bounds.right <= 1.0f)
        assertTrue(bounds.bottom <= 1.0f)
        assertTrue(bounds.width > 0.0f)
        assertTrue(bounds.height > 0.0f)
    }

    @Test
    fun `AnnotationGeometry estimateTextNoteBounds never crashes near right margin across all font presets`() {
        val rightEdgeXs = listOf(0.90f, 0.95f, 0.99f, 1.0f)
        val ys = listOf(0.0f, 0.50f, 0.99f, 1.0f)
        val fontRatios = AnnotationPalette.TEXT_FONT_SIZE_PRESETS.map { it.ratio } +
            listOf(AnnotationConstraints.MIN_FONT_SIZE_RATIO, AnnotationConstraints.MAX_FONT_SIZE_RATIO)

        for (x in rightEdgeXs) {
            for (y in ys) {
                for (fontSizeRatio in fontRatios) {
                    val note = PdfAnnotation.TextNote(
                        id = "t-edge-$x-$y-$fontSizeRatio",
                        documentId = "doc-1",
                        pageIndex = 0,
                        position = NormalizedPoint(x, y),
                        text = "Texto perto da borda direita\nSegunda linha",
                        colorArgb = AnnotationPalette.INK_BLACK,
                        fontSizeRatio = fontSizeRatio,
                        maxWidthRatio = AnnotationConstraints.MIN_TEXT_MAX_WIDTH_RATIO,
                        zOrder = 0,
                        createdAt = 1L,
                        updatedAt = 1L
                    )
                    val bounds = AnnotationGeometry.estimateTextNoteBounds(note, pageAspectRatio = 0.707f)
                    assertTrue("left out of [0,1] for x=$x font=$fontSizeRatio", bounds.left in 0.0f..1.0f)
                    assertTrue("right out of [0,1] for x=$x font=$fontSizeRatio", bounds.right in 0.0f..1.0f)
                    assertTrue("top out of [0,1] for y=$y font=$fontSizeRatio", bounds.top in 0.0f..1.0f)
                    assertTrue("bottom out of [0,1] for y=$y font=$fontSizeRatio", bounds.bottom in 0.0f..1.0f)
                    assertTrue("left > right for x=$x font=$fontSizeRatio", bounds.left <= bounds.right)
                    assertTrue("top > bottom for y=$y font=$fontSizeRatio", bounds.top <= bounds.bottom)
                }
            }
        }
    }
}
