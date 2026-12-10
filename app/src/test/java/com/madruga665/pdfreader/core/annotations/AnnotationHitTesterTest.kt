package com.madruga665.pdfreader.core.annotations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnotationHitTesterTest {

    private val portraitAspect = 0.707f // ~A4 portrait (width / height)
    private val landscapeAspect = 1.414f // ~A4 landscape (width / height)

    @Test
    fun `hits and misses PEN stroke on tap single-point dot and fast sweep crossing`() {
        val polyline = strokeAnnotation(
            id = "pen-1",
            kind = StrokeKind.PEN,
            points = listOf(
                NormalizedPoint(0.20f, 0.30f, 0.5f),
                NormalizedPoint(0.50f, 0.30f, 0.6f),
                NormalizedPoint(0.80f, 0.30f, 0.7f)
            ),
            strokeWidthRatio = 0.0045f
        )

        // Direct tap on stroke
        assertTrue(
            AnnotationHitTester.isHit(
                annotation = polyline,
                point = NormalizedPoint(0.45f, 0.30f),
                pageAspectRatio = portraitAspect
            )
        )

        // Far tap misses
        assertFalse(
            AnnotationHitTester.isHit(
                annotation = polyline,
                point = NormalizedPoint(0.45f, 0.45f),
                pageAspectRatio = portraitAspect
            )
        )

        // Fast sweep jumping across the horizontal stroke without landing directly on it
        assertTrue(
            AnnotationHitTester.isHit(
                annotation = polyline,
                previousPoint = NormalizedPoint(0.50f, 0.10f),
                point = NormalizedPoint(0.50f, 0.50f),
                pageAspectRatio = portraitAspect
            )
        )

        // Single-point tap stroke (dot)
        val dot = strokeAnnotation(
            id = "pen-dot",
            kind = StrokeKind.PEN,
            points = listOf(NormalizedPoint(0.60f, 0.60f, 0.5f)),
            strokeWidthRatio = 0.0045f
        )
        assertTrue(
            AnnotationHitTester.isHit(
                annotation = dot,
                point = NormalizedPoint(0.61f, 0.60f),
                pageAspectRatio = portraitAspect
            )
        )
        assertFalse(
            AnnotationHitTester.isHit(
                annotation = dot,
                point = NormalizedPoint(0.70f, 0.60f),
                pageAspectRatio = portraitAspect
            )
        )
    }

    @Test
    fun `HIGHLIGHTER uses wider tolerance proportional to strokeWidthRatio`() {
        val highlighter = strokeAnnotation(
            id = "hl-1",
            kind = StrokeKind.HIGHLIGHTER,
            points = listOf(
                NormalizedPoint(0.10f, 0.50f),
                NormalizedPoint(0.90f, 0.50f)
            ),
            strokeWidthRatio = 0.042f, // tolerance = max(0.025, 0.042 * 1.5) = 0.063
            opacity = AnnotationConstraints.HIGHLIGHTER_DEFAULT_OPACITY
        )
        assertEquals(0.063f, AnnotationHitTester.toleranceFor(highlighter), 0.0001f)

        // Distance in isotropic width units = 0.04 / 1.0 = 0.04 <= 0.063 (would miss a thin pen at 0.025)
        assertTrue(
            AnnotationHitTester.isHit(
                annotation = highlighter,
                point = NormalizedPoint(0.50f, 0.54f),
                pageAspectRatio = 1.0f
            )
        )
        assertFalse(
            AnnotationHitTester.isHit(
                annotation = highlighter,
                point = NormalizedPoint(0.50f, 0.60f),
                pageAspectRatio = 1.0f
            )
        )
    }

    @Test
    fun `tolerance respects pageAspectRatio for physically circular hit radius`() {
        // Horizontal line at y = 0.50 on tall portrait page (width / height = 0.5 => height = 2 * width)
        // A vertical offset dy = 0.020 corresponds to 0.020 / 0.5 = 0.040 in width-relative units > 0.025!
        // While dy = 0.010 corresponds to 0.010 / 0.5 = 0.020 in width-relative units <= 0.025!
        val thinLine = shapeAnnotation(
            id = "line-aspect",
            kind = ShapeKind.LINE,
            start = NormalizedPoint(0.20f, 0.50f),
            end = NormalizedPoint(0.80f, 0.50f),
            strokeWidthRatio = 0.0045f
        )

        assertTrue(
            AnnotationHitTester.isHit(
                annotation = thinLine,
                point = NormalizedPoint(0.50f, 0.510f),
                pageAspectRatio = 0.5f
            )
        )
        assertFalse(
            AnnotationHitTester.isHit(
                annotation = thinLine,
                point = NormalizedPoint(0.50f, 0.520f),
                pageAspectRatio = 0.5f
            )
        )

        // On wide landscape page (aspect = 2.0 => height = 0.5 * width), dy = 0.040 is 0.020 width units <= 0.025
        assertTrue(
            AnnotationHitTester.isHit(
                annotation = thinLine,
                point = NormalizedPoint(0.50f, 0.540f),
                pageAspectRatio = 2.0f
            )
        )
    }

    @Test
    fun `hits LINE and ARROW on shaft and both arrowhead wings`() {
        val line = shapeAnnotation(
            id = "line-1",
            kind = ShapeKind.LINE,
            start = NormalizedPoint(0.10f, 0.20f),
            end = NormalizedPoint(0.70f, 0.80f)
        )
        assertTrue(AnnotationHitTester.isHit(line, NormalizedPoint(0.40f, 0.50f), portraitAspect))
        assertFalse(AnnotationHitTester.isHit(line, NormalizedPoint(0.10f, 0.80f), portraitAspect))

        // Long horizontal arrow with thick stroke so wings extend significantly outside shaft
        val arrow = shapeAnnotation(
            id = "arrow-1",
            kind = ShapeKind.ARROW,
            start = NormalizedPoint(0.10f, 0.50f),
            end = NormalizedPoint(0.80f, 0.50f),
            strokeWidthRatio = 0.02f
        )
        val arrowHead = AnnotationGeometry.computeArrowHeadNormalized(
            start = arrow.start,
            end = arrow.end,
            strokeWidthRatio = arrow.strokeWidthRatio,
            pageAspectRatio = 1.0f
        )

        // Shaft hit
        assertTrue(AnnotationHitTester.isHit(arrow, NormalizedPoint(0.30f, 0.50f), 1.0f))
        // Left wing tip hit
        assertTrue(AnnotationHitTester.isHit(arrow, arrowHead.leftWing, 1.0f))
        // Right wing tip hit
        assertTrue(AnnotationHitTester.isHit(arrow, arrowHead.rightWing, 1.0f))
        // Far away misses
        assertFalse(AnnotationHitTester.isHit(arrow, NormalizedPoint(0.50f, 0.85f), 1.0f))
    }

    @Test
    fun `hits RECTANGLE on all 4 edges and misses hollow center`() {
        val rect = shapeAnnotation(
            id = "rect-1",
            kind = ShapeKind.RECTANGLE,
            start = NormalizedPoint(0.20f, 0.20f),
            end = NormalizedPoint(0.80f, 0.80f),
            strokeWidthRatio = 0.005f
        )

        // All 4 edges hit
        assertTrue(AnnotationHitTester.isHit(rect, NormalizedPoint(0.50f, 0.20f), 1.0f)) // top
        assertTrue(AnnotationHitTester.isHit(rect, NormalizedPoint(0.80f, 0.50f), 1.0f)) // right
        assertTrue(AnnotationHitTester.isHit(rect, NormalizedPoint(0.50f, 0.80f), 1.0f)) // bottom
        assertTrue(AnnotationHitTester.isHit(rect, NormalizedPoint(0.20f, 0.50f), 1.0f)) // left

        // Hollow center far from edges misses
        assertFalse(AnnotationHitTester.isHit(rect, NormalizedPoint(0.50f, 0.50f), 1.0f))
        // Outside misses
        assertFalse(AnnotationHitTester.isHit(rect, NormalizedPoint(0.05f, 0.05f), 1.0f))

        // Fast sweep crossing from center to outside crosses an edge -> hit
        assertTrue(
            AnnotationHitTester.isHit(
                annotation = rect,
                previousPoint = NormalizedPoint(0.50f, 0.50f),
                point = NormalizedPoint(0.95f, 0.50f),
                pageAspectRatio = 1.0f
            )
        )
    }

    @Test
    fun `hits ELLIPSE on perimeter misses center and handles degenerate ellipses safely`() {
        val ellipse = shapeAnnotation(
            id = "ellipse-1",
            kind = ShapeKind.ELLIPSE,
            start = NormalizedPoint(0.20f, 0.20f),
            end = NormalizedPoint(0.80f, 0.80f),
            strokeWidthRatio = 0.005f
        )

        // Cardinal points on perimeter hit
        assertTrue(AnnotationHitTester.isHit(ellipse, NormalizedPoint(0.50f, 0.20f), 1.0f))
        assertTrue(AnnotationHitTester.isHit(ellipse, NormalizedPoint(0.80f, 0.50f), 1.0f))
        assertTrue(AnnotationHitTester.isHit(ellipse, NormalizedPoint(0.50f, 0.80f), 1.0f))
        assertTrue(AnnotationHitTester.isHit(ellipse, NormalizedPoint(0.20f, 0.50f), 1.0f))

        // Center misses
        assertFalse(AnnotationHitTester.isHit(ellipse, NormalizedPoint(0.50f, 0.50f), 1.0f))
        // Corner of bounding box (outside the ellipse curve) misses: dist from (0.5, 0.5) to (0.2, 0.2) is 0.424 vs radius 0.30 (diff 0.124 > 0.025)
        assertFalse(AnnotationHitTester.isHit(ellipse, NormalizedPoint(0.20f, 0.20f), 1.0f))

        // Degenerate zero-size ellipse (single point)
        val pointEllipse = shapeAnnotation(
            id = "ellipse-point",
            kind = ShapeKind.ELLIPSE,
            start = NormalizedPoint(0.40f, 0.40f),
            end = NormalizedPoint(0.40f, 0.40f)
        )
        assertTrue(AnnotationHitTester.isHit(pointEllipse, NormalizedPoint(0.41f, 0.40f), 1.0f))
        assertFalse(AnnotationHitTester.isHit(pointEllipse, NormalizedPoint(0.60f, 0.40f), 1.0f))

        // Degenerate flat horizontal ellipse (zero height)
        val flatEllipse = shapeAnnotation(
            id = "ellipse-flat",
            kind = ShapeKind.ELLIPSE,
            start = NormalizedPoint(0.20f, 0.50f),
            end = NormalizedPoint(0.70f, 0.50f)
        )
        assertTrue(AnnotationHitTester.isHit(flatEllipse, NormalizedPoint(0.45f, 0.50f), 1.0f))
        assertFalse(AnnotationHitTester.isHit(flatEllipse, NormalizedPoint(0.45f, 0.70f), 1.0f))

        // Degenerate vertical ellipse (zero width)
        val verticalEllipse = shapeAnnotation(
            id = "ellipse-vert",
            kind = ShapeKind.ELLIPSE,
            start = NormalizedPoint(0.50f, 0.20f),
            end = NormalizedPoint(0.50f, 0.70f)
        )
        assertTrue(AnnotationHitTester.isHit(verticalEllipse, NormalizedPoint(0.50f, 0.45f), 1.0f))
        assertFalse(AnnotationHitTester.isHit(verticalEllipse, NormalizedPoint(0.75f, 0.45f), 1.0f))
    }

    @Test
    fun `hits TEXT note inside bounding box and via sweep without hitting distant notes`() {
        val note = PdfAnnotation.TextNote(
            id = "text-1",
            documentId = "doc-1",
            pageIndex = 0,
            position = NormalizedPoint(0.20f, 0.30f),
            text = "Revisar teorema principal",
            colorArgb = AnnotationPalette.INK_BLACK,
            fontSizeRatio = 0.028f,
            maxWidthRatio = 0.45f,
            zOrder = 0,
            createdAt = 100L,
            updatedAt = 100L
        )
        val bounds = AnnotationGeometry.estimateTextNoteBounds(note, portraitAspect)
        val center = NormalizedPoint(bounds.centerX, bounds.centerY)

        // Tap inside bounding box hits
        assertTrue(AnnotationHitTester.isHit(note, center, portraitAspect))

        // Sweep passing completely through the bounding box hits
        assertTrue(
            AnnotationHitTester.isHit(
                annotation = note,
                previousPoint = NormalizedPoint(0.05f, bounds.centerY),
                point = NormalizedPoint(0.95f, bounds.centerY),
                pageAspectRatio = portraitAspect
            )
        )

        // Distant point misses
        assertFalse(AnnotationHitTester.isHit(note, NormalizedPoint(0.90f, 0.90f), portraitAspect))
    }

    @Test
    fun `findHitAnnotations returns only touched elements in order during multi-element sweep`() {
        val strokeTop = strokeAnnotation(
            id = "a1",
            kind = StrokeKind.PEN,
            points = listOf(NormalizedPoint(0.10f, 0.20f), NormalizedPoint(0.90f, 0.20f))
        )
        val lineMid = shapeAnnotation(
            id = "a2",
            kind = ShapeKind.LINE,
            start = NormalizedPoint(0.10f, 0.50f),
            end = NormalizedPoint(0.90f, 0.50f)
        )
        val rectFar = shapeAnnotation(
            id = "a3",
            kind = ShapeKind.RECTANGLE,
            start = NormalizedPoint(0.10f, 0.80f),
            end = NormalizedPoint(0.90f, 0.95f)
        )

        val hits = AnnotationHitTester.findHitAnnotations(
            annotations = listOf(strokeTop, lineMid, rectFar),
            previousPoint = NormalizedPoint(0.50f, 0.10f),
            currentPoint = NormalizedPoint(0.50f, 0.60f),
            pageAspectRatio = landscapeAspect
        )

        assertEquals(listOf("a1", "a2"), hits.map { it.id })
    }

    @Test
    fun `findTopmostTextNoteAt prefers higher zOrder overlapping note and returns null outside`() {
        val noteBottom = PdfAnnotation.TextNote(
            id = "note-bottom",
            documentId = "doc-1",
            pageIndex = 0,
            position = NormalizedPoint(0.20f, 0.20f),
            text = "Nota inferior",
            colorArgb = AnnotationPalette.INK_BLACK,
            fontSizeRatio = 0.028f,
            zOrder = 1,
            createdAt = 100L,
            updatedAt = 100L
        )
        val noteTop = noteBottom.copy(id = "note-top", text = "Nota superior", zOrder = 5)
        val stroke = strokeAnnotation(
            id = "pen-overlap",
            kind = StrokeKind.PEN,
            points = listOf(NormalizedPoint(0.20f, 0.20f), NormalizedPoint(0.40f, 0.20f))
        )

        val found = AnnotationHitTester.findTopmostTextNoteAt(
            annotations = listOf(noteBottom, stroke, noteTop),
            point = NormalizedPoint(0.25f, 0.22f),
            pageAspectRatio = portraitAspect
        )
        assertNotNull(found)
        assertEquals("note-top", found!!.id)

        val none = AnnotationHitTester.findTopmostTextNoteAt(
            annotations = listOf(noteBottom, stroke, noteTop),
            point = NormalizedPoint(0.90f, 0.90f),
            pageAspectRatio = portraitAspect
        )
        assertNull(none)
    }

    @Test
    fun `hit-testing TextNote near right margin works without crashing for all font presets`() {
        val rightEdgeXs = listOf(0.90f, 0.95f, 0.99f, 1.0f)
        for (preset in AnnotationPalette.TEXT_FONT_SIZE_PRESETS) {
            for (x in rightEdgeXs) {
                val note = PdfAnnotation.TextNote(
                    id = "note-${preset.label}-$x",
                    documentId = "doc-1",
                    pageIndex = 0,
                    position = NormalizedPoint(x, 0.40f),
                    text = "Nota na margem ${preset.label}",
                    colorArgb = AnnotationPalette.INK_BLACK,
                    fontSizeRatio = preset.ratio,
                    maxWidthRatio = AnnotationConstraints.DEFAULT_TEXT_MAX_WIDTH_RATIO,
                    zOrder = 1,
                    createdAt = 100L,
                    updatedAt = 100L
                )

                val anchor = NormalizedPoint(x, 0.40f)
                assertTrue(
                    "Expected eraser hit at anchor for preset=${preset.label}, x=$x",
                    AnnotationHitTester.isHit(note, anchor, portraitAspect)
                )
                val found = AnnotationHitTester.findTopmostTextNoteAt(
                    annotations = listOf(note),
                    point = anchor,
                    pageAspectRatio = portraitAspect
                )
                assertNotNull("Expected topmost text note hit for preset=${preset.label}, x=$x", found)
                assertEquals(note.id, found!!.id)
            }
        }
    }

    private fun strokeAnnotation(
        id: String,
        kind: StrokeKind,
        points: List<NormalizedPoint>,
        strokeWidthRatio: Float = AnnotationPalette.DEFAULT_PEN_STROKE_WIDTH,
        opacity: Float = AnnotationConstraints.PEN_DEFAULT_OPACITY
    ): PdfAnnotation.Stroke = PdfAnnotation.Stroke(
        id = id,
        documentId = "doc-1",
        pageIndex = 0,
        kind = kind,
        points = points,
        colorArgb = AnnotationPalette.INK_BLACK,
        strokeWidthRatio = strokeWidthRatio,
        opacity = opacity,
        zOrder = 0,
        createdAt = 100L,
        updatedAt = 100L
    )

    private fun shapeAnnotation(
        id: String,
        kind: ShapeKind,
        start: NormalizedPoint,
        end: NormalizedPoint,
        strokeWidthRatio: Float = AnnotationPalette.DEFAULT_SHAPE_STROKE_WIDTH
    ): PdfAnnotation.Shape = PdfAnnotation.Shape(
        id = id,
        documentId = "doc-1",
        pageIndex = 0,
        kind = kind,
        start = start,
        end = end,
        colorArgb = AnnotationPalette.REVIEW_RED,
        strokeWidthRatio = strokeWidthRatio,
        opacity = AnnotationConstraints.PEN_DEFAULT_OPACITY,
        zOrder = 0,
        createdAt = 100L,
        updatedAt = 100L
    )
}
