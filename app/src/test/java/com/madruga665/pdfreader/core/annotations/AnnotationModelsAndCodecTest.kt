package com.madruga665.pdfreader.core.annotations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AnnotationModelsAndCodecTest {

    @Test
    fun `NormalizedPoint clamped restricts coordinates and pressure to 0 to 1 and handles non-finite values`() {
        val clamped = NormalizedPoint.clamped(x = -0.4f, y = 1.8f, pressure = 1.5f)
        assertEquals(0.0f, clamped.x, 0.0001f)
        assertEquals(1.0f, clamped.y, 0.0001f)
        assertEquals(1.0f, clamped.pressure!!, 0.0001f)

        val negativePressure = NormalizedPoint.clamped(x = 0.5f, y = 0.5f, pressure = -0.2f)
        assertEquals(0.0f, negativePressure.pressure!!, 0.0001f)

        val nonFinite = NormalizedPoint.clamped(x = Float.NaN, y = Float.POSITIVE_INFINITY, pressure = Float.NaN)
        assertEquals(0.0f, nonFinite.x, 0.0001f)
        assertEquals(0.0f, nonFinite.y, 0.0001f)
        assertNull(nonFinite.pressure)
    }

    @Test
    fun `NormalizedPoint direct constructor rejects out-of-range coordinates or pressure`() {
        assertFailsWithIllegalArgument { NormalizedPoint(-0.01f, 0.5f) }
        assertFailsWithIllegalArgument { NormalizedPoint(0.5f, 1.01f) }
        assertFailsWithIllegalArgument { NormalizedPoint(0.5f, 0.5f, pressure = 1.2f) }
        assertFailsWithIllegalArgument { NormalizedPoint(Float.NaN, 0.5f) }
    }

    @Test
    fun `PdfAnnotation Stroke validates invariants and accepts single-point tap`() {
        val dot = PdfAnnotation.Stroke(
            id = "ann-dot",
            documentId = "doc-1",
            pageIndex = 0,
            kind = StrokeKind.PEN,
            points = listOf(NormalizedPoint(0.25f, 0.75f, 0.6f)),
            colorArgb = AnnotationPalette.INK_BLACK,
            strokeWidthRatio = 0.0045f,
            opacity = AnnotationConstraints.PEN_DEFAULT_OPACITY,
            zOrder = 0,
            createdAt = 1000L,
            updatedAt = 1000L
        )
        assertEquals(AnnotationType.PEN, dot.annotationType)
        assertEquals(1, dot.points.size)

        assertFailsWithIllegalArgument {
            dot.copy(points = emptyList())
        }
        assertFailsWithIllegalArgument {
            dot.copy(pageIndex = -1)
        }
        assertFailsWithIllegalArgument {
            dot.copy(strokeWidthRatio = 0.0f)
        }
        assertFailsWithIllegalArgument {
            dot.copy(strokeWidthRatio = 0.16f)
        }
        assertFailsWithIllegalArgument {
            dot.copy(opacity = 0.0f)
        }
        assertFailsWithIllegalArgument {
            dot.copy(opacity = 1.05f)
        }
        assertFailsWithIllegalArgument {
            dot.copy(updatedAt = 999L)
        }
    }

    @Test
    fun `PdfAnnotation TextNote rejects blank text and enforces fontSize and maxWidth bounds`() {
        assertNull(PdfAnnotation.TextNote.sanitizeTextOrNull(""))
        assertNull(PdfAnnotation.TextNote.sanitizeTextOrNull("   \n\t  "))
        assertEquals("Revisar capítulo 3", PdfAnnotation.TextNote.sanitizeTextOrNull("  Revisar capítulo 3  "))

        val valid = PdfAnnotation.TextNote(
            id = "ann-text-1",
            documentId = "doc-1",
            pageIndex = 2,
            position = NormalizedPoint(0.1f, 0.2f),
            text = "Observação importante",
            colorArgb = AnnotationPalette.NOTE_PURPLE,
            fontSizeRatio = 0.028f,
            maxWidthRatio = 0.45f,
            zOrder = 3,
            createdAt = 2000L,
            updatedAt = 2100L
        )
        assertEquals(AnnotationType.TEXT, valid.annotationType)

        assertFailsWithIllegalArgument { valid.copy(text = "   ") }
        assertFailsWithIllegalArgument { valid.copy(fontSizeRatio = 0.01f) }
        assertFailsWithIllegalArgument { valid.copy(fontSizeRatio = 0.09f) }
        assertFailsWithIllegalArgument { valid.copy(maxWidthRatio = 0.10f) }
        assertFailsWithIllegalArgument { valid.copy(maxWidthRatio = 0.99f) }
    }

    @Test
    fun `AnnotationPalette provides 8 curated colors and defaults per tool`() {
        assertEquals(8, AnnotationPalette.COLORS.size)
        assertEquals(8, AnnotationPalette.COLORS.map { it.argb }.distinct().size)

        val prefs = AnnotationToolPreferences.default()
        assertEquals(AnnotationPalette.INK_BLACK, prefs.forTool(AnnotationTool.PEN).colorArgb)
        assertEquals(AnnotationPalette.HIGHLIGHT_YELLOW, prefs.forTool(AnnotationTool.HIGHLIGHTER).colorArgb)
        assertEquals(AnnotationPalette.REVIEW_RED, prefs.forTool(AnnotationTool.ARROW).colorArgb)
        assertEquals(AnnotationPalette.DEFAULT_HIGHLIGHTER_STROKE_WIDTH, prefs.forTool(AnnotationTool.HIGHLIGHTER).strokeWidthRatio, 0.0001f)
        assertEquals(AnnotationPalette.DEFAULT_FONT_SIZE_RATIO, prefs.forTool(AnnotationTool.TEXT).fontSizeRatio, 0.0001f)

        val updated = prefs
            .withColor(AnnotationTool.PEN, AnnotationPalette.PEN_BLUE)
            .withStrokeWidth(AnnotationTool.PEN, 0.0075f)
            .withFontSize(AnnotationTool.TEXT, 0.038f)

        assertEquals(AnnotationPalette.PEN_BLUE, updated.forTool(AnnotationTool.PEN).colorArgb)
        assertEquals(0.0075f, updated.forTool(AnnotationTool.PEN).strokeWidthRatio, 0.0001f)
        assertEquals(AnnotationPalette.HIGHLIGHT_YELLOW, updated.forTool(AnnotationTool.HIGHLIGHTER).colorArgb)
        assertEquals(0.038f, updated.forTool(AnnotationTool.TEXT).fontSizeRatio, 0.0001f)
    }

    @Test
    fun `AnnotationPayloadCodec round-trips Stroke Shape and TextNote faithfully`() {
        val stroke = PdfAnnotation.Stroke(
            id = "s-1",
            documentId = "doc-1",
            pageIndex = 0,
            kind = StrokeKind.HIGHLIGHTER,
            points = listOf(
                NormalizedPoint(0.1f, 0.2f, 0.45f),
                NormalizedPoint(0.35f, 0.22f, null),
                NormalizedPoint(0.8f, 0.25f, 0.9f)
            ),
            colorArgb = AnnotationPalette.HIGHLIGHT_YELLOW,
            strokeWidthRatio = 0.028f,
            opacity = AnnotationConstraints.HIGHLIGHTER_DEFAULT_OPACITY,
            zOrder = 1,
            createdAt = 100L,
            updatedAt = 200L
        )

        val strokeJson = AnnotationPayloadCodec.encodePayload(stroke)
        val decodedStroke = AnnotationPayloadCodec.decodeAnnotation(
            id = stroke.id,
            documentId = stroke.documentId,
            pageIndex = stroke.pageIndex,
            annotationTypeName = stroke.annotationType.name,
            colorArgb = stroke.colorArgb,
            strokeWidthRatio = stroke.strokeWidthRatio,
            opacity = stroke.opacity,
            payloadJson = strokeJson,
            zOrder = stroke.zOrder,
            createdAt = stroke.createdAt,
            updatedAt = stroke.updatedAt
        ).getOrThrow() as PdfAnnotation.Stroke

        assertEquals(stroke.kind, decodedStroke.kind)
        assertEquals(3, decodedStroke.points.size)
        assertEquals(0.1f, decodedStroke.points[0].x, 0.0001f)
        assertEquals(0.45f, decodedStroke.points[0].pressure!!, 0.0001f)
        assertNull(decodedStroke.points[1].pressure)
        assertEquals(0.35f, decodedStroke.opacity, 0.0001f)

        val shape = PdfAnnotation.Shape(
            id = "sh-1",
            documentId = "doc-1",
            pageIndex = 1,
            kind = ShapeKind.ARROW,
            start = NormalizedPoint(0.15f, 0.3f),
            end = NormalizedPoint(0.75f, 0.65f),
            colorArgb = AnnotationPalette.REVIEW_RED,
            strokeWidthRatio = 0.005f,
            opacity = 1.0f,
            zOrder = 2,
            createdAt = 300L,
            updatedAt = 300L
        )
        val shapeJson = AnnotationPayloadCodec.encodePayload(shape)
        val decodedShape = AnnotationPayloadCodec.decodeAnnotation(
            id = shape.id,
            documentId = shape.documentId,
            pageIndex = shape.pageIndex,
            annotationTypeName = shape.annotationType.name,
            colorArgb = shape.colorArgb,
            strokeWidthRatio = shape.strokeWidthRatio,
            opacity = shape.opacity,
            payloadJson = shapeJson,
            zOrder = shape.zOrder,
            createdAt = shape.createdAt,
            updatedAt = shape.updatedAt
        ).getOrThrow() as PdfAnnotation.Shape

        assertEquals(ShapeKind.ARROW, decodedShape.kind)
        assertEquals(0.15f, decodedShape.start.x, 0.0001f)
        assertEquals(0.65f, decodedShape.end.y, 0.0001f)

        val text = PdfAnnotation.TextNote(
            id = "tx-1",
            documentId = "doc-1",
            pageIndex = 3,
            position = NormalizedPoint(0.2f, 0.4f),
            text = "Linha 1\nLinha 2 com \"aspas\"",
            colorArgb = AnnotationPalette.STUDY_GREEN,
            fontSizeRatio = 0.038f,
            maxWidthRatio = 0.5f,
            zOrder = 4,
            createdAt = 400L,
            updatedAt = 450L
        )
        val textJson = AnnotationPayloadCodec.encodePayload(text)
        val decodedText = AnnotationPayloadCodec.decodeAnnotation(
            id = text.id,
            documentId = text.documentId,
            pageIndex = text.pageIndex,
            annotationTypeName = text.annotationType.name,
            colorArgb = text.colorArgb,
            strokeWidthRatio = text.strokeWidthRatio,
            opacity = text.opacity,
            payloadJson = textJson,
            zOrder = text.zOrder,
            createdAt = text.createdAt,
            updatedAt = text.updatedAt
        ).getOrThrow() as PdfAnnotation.TextNote

        assertEquals(text.text, decodedText.text)
        assertEquals(text.fontSizeRatio, decodedText.fontSizeRatio, 0.0001f)
        assertEquals(text.maxWidthRatio, decodedText.maxWidthRatio, 0.0001f)
    }

    @Test
    fun `AnnotationPayloadCodec returns failure on corrupt payload or invalid type`() {
        val badJson = AnnotationPayloadCodec.decodeAnnotation(
            id = "x",
            documentId = "doc-1",
            pageIndex = 0,
            annotationTypeName = "PEN",
            colorArgb = AnnotationPalette.INK_BLACK,
            strokeWidthRatio = 0.005f,
            opacity = 1.0f,
            payloadJson = "{not valid json",
            zOrder = 0,
            createdAt = 1L,
            updatedAt = 1L
        )
        assertTrue(badJson.isFailure)

        val unknownType = AnnotationPayloadCodec.decodeAnnotation(
            id = "x",
            documentId = "doc-1",
            pageIndex = 0,
            annotationTypeName = "STAMP",
            colorArgb = AnnotationPalette.INK_BLACK,
            strokeWidthRatio = 0.005f,
            opacity = 1.0f,
            payloadJson = "{}",
            zOrder = 0,
            createdAt = 1L,
            updatedAt = 1L
        )
        assertTrue(unknownType.isFailure)

        val blankText = AnnotationPayloadCodec.decodeAnnotation(
            id = "x",
            documentId = "doc-1",
            pageIndex = 0,
            annotationTypeName = "TEXT",
            colorArgb = AnnotationPalette.INK_BLACK,
            strokeWidthRatio = 0.005f,
            opacity = 1.0f,
            payloadJson = """{"position":[0.1,0.2],"text":"   ","fontSizeRatio":0.028}""",
            zOrder = 0,
            createdAt = 1L,
            updatedAt = 1L
        )
        assertTrue(blankText.isFailure)
    }

    @Test
    fun `AnnotationPayloadCodec round-trips tool preferences and falls back gracefully on corrupt JSON`() {
        val custom = AnnotationToolPreferences.default()
            .withColor(AnnotationTool.PEN, AnnotationPalette.MARKER_PINK)
            .withStrokeWidth(AnnotationTool.HIGHLIGHTER, 0.042f)
            .withFontSize(AnnotationTool.TEXT, 0.052f)

        val encoded = AnnotationPayloadCodec.encodeToolPreferences(custom)
        val decoded = AnnotationPayloadCodec.decodeToolPreferences(encoded)

        assertEquals(AnnotationPalette.MARKER_PINK, decoded.forTool(AnnotationTool.PEN).colorArgb)
        assertEquals(0.042f, decoded.forTool(AnnotationTool.HIGHLIGHTER).strokeWidthRatio, 0.0001f)
        assertEquals(0.052f, decoded.forTool(AnnotationTool.TEXT).fontSizeRatio, 0.0001f)

        val fallback = AnnotationPayloadCodec.decodeToolPreferences("corrupt-json")
        assertNotNull(fallback.forTool(AnnotationTool.PEN))
        assertEquals(AnnotationPalette.INK_BLACK, fallback.forTool(AnnotationTool.PEN).colorArgb)
    }

    @Test
    fun `withDocumentId updates target documentId while preserving annotation payload`() {
        val original = PdfAnnotation.Shape(
            id = "sh-9",
            documentId = "doc-old",
            pageIndex = 0,
            kind = ShapeKind.RECTANGLE,
            start = NormalizedPoint(0.1f, 0.1f),
            end = NormalizedPoint(0.5f, 0.5f),
            colorArgb = AnnotationPalette.PEN_BLUE,
            strokeWidthRatio = 0.005f,
            opacity = 1.0f,
            zOrder = 0,
            createdAt = 10L,
            updatedAt = 20L
        )
        val remapped = original.withDocumentId("doc-new")
        assertEquals("doc-new", remapped.documentId)
        assertEquals(original.id, remapped.id)
        assertFalse(remapped.documentId == original.documentId)
    }

    private fun assertFailsWithIllegalArgument(block: () -> Unit) {
        try {
            block()
            fail("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
    }
}
