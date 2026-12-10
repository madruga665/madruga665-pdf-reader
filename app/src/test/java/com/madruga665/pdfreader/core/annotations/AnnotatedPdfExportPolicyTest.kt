package com.madruga665.pdfreader.core.annotations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AnnotatedPdfExportPolicyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `hasExportableAnnotations returns false for empty map or pages with empty lists and true when annotations exist`() {
        assertFalse(AnnotatedPdfExportPolicy.hasExportableAnnotations(emptyMap()))
        assertFalse(AnnotatedPdfExportPolicy.hasExportableAnnotations(mapOf(0 to emptyList(), 1 to emptyList())))

        val stroke = sampleStroke(id = "a-1", pageIndex = 0)
        assertTrue(AnnotatedPdfExportPolicy.hasExportableAnnotations(mapOf(0 to listOf(stroke))))
        assertTrue(AnnotatedPdfExportPolicy.hasExportableAnnotations(mapOf(0 to emptyList(), 2 to listOf(stroke))))

        // With explicit pageCount: annotations only beyond pageCount are not exportable
        assertFalse(AnnotatedPdfExportPolicy.hasExportableAnnotations(mapOf(3 to listOf(sampleStroke("a-3", pageIndex = 3))), pageCount = 3))
        assertTrue(AnnotatedPdfExportPolicy.hasExportableAnnotations(mapOf(2 to listOf(sampleStroke("a-2", pageIndex = 2))), pageCount = 3))
        assertFalse(AnnotatedPdfExportPolicy.hasExportableAnnotations(mapOf(0 to listOf(stroke)), pageCount = 0))
    }

    @Test
    fun `suggestedFileName appends -anotado pdf handling extension casing paths blank and duplicates`() {
        assertEquals("apostila-anotado.pdf", AnnotatedPdfExportPolicy.suggestedFileName("apostila.pdf"))
        assertEquals("APOSTILA-anotado.pdf", AnnotatedPdfExportPolicy.suggestedFileName("APOSTILA.PDF"))
        assertEquals("artigo.v2-anotado.pdf", AnnotatedPdfExportPolicy.suggestedFileName("artigo.v2.pdf"))
        assertEquals("manual-anotado.pdf", AnnotatedPdfExportPolicy.suggestedFileName("manual"))
        assertEquals("livro-anotado.pdf", AnnotatedPdfExportPolicy.suggestedFileName("pasta/subpasta/livro.pdf"))
        assertEquals("relatorio-anotado.pdf", AnnotatedPdfExportPolicy.suggestedFileName("relatorio-anotado.pdf"))
        assertEquals("documento-anotado.pdf", AnnotatedPdfExportPolicy.suggestedFileName(null))
        assertEquals("documento-anotado.pdf", AnnotatedPdfExportPolicy.suggestedFileName(""))
        assertEquals("documento-anotado.pdf", AnnotatedPdfExportPolicy.suggestedFileName("   "))
        assertEquals("documento-anotado.pdf", AnnotatedPdfExportPolicy.suggestedFileName(".pdf"))
        assertEquals("nota_1_final-anotado.pdf", AnnotatedPdfExportPolicy.suggestedFileName("nota:1*final?.pdf"))
    }

    @Test
    fun `filterValidAnnotationsByPage drops out-of-range page indices and orders each page by zOrder then createdAt`() {
        val lateZ0 = sampleStroke(id = "late-z0", pageIndex = 0, zOrder = 0, createdAt = 200L)
        val earlyZ0 = sampleStroke(id = "early-z0", pageIndex = 0, zOrder = 0, createdAt = 100L)
        val highZ = sampleStroke(id = "high-z", pageIndex = 0, zOrder = 3, createdAt = 50L)
        val page1 = sampleStroke(id = "p1", pageIndex = 1, zOrder = 0, createdAt = 10L)
        val outOfBounds = sampleStroke(id = "p5", pageIndex = 5, zOrder = 0, createdAt = 10L)

        val filtered = AnnotatedPdfExportPolicy.filterValidAnnotationsByPage(
            annotationsByPage = mapOf(
                -1 to listOf(sampleStroke(id = "neg", pageIndex = 0)),
                0 to listOf(highZ, lateZ0, earlyZ0),
                1 to listOf(page1),
                2 to emptyList(),
                5 to listOf(outOfBounds)
            ),
            pageCount = 3
        )

        assertEquals(setOf(0, 1), filtered.keys)
        assertEquals(listOf("early-z0", "late-z0", "high-z"), filtered[0]?.map { it.id })
        assertEquals(listOf("p1"), filtered[1]?.map { it.id })
        assertEquals(emptyMap<Int, List<PdfAnnotation>>(), AnnotatedPdfExportPolicy.filterValidAnnotationsByPage(mapOf(0 to listOf(earlyZ0)), pageCount = 0))
    }

    @Test
    fun `computeRenderDimensions scales pages up to 2x while capping longest side at 2480px preserving aspect ratio`() {
        // Standard A4 portrait (595 x 842 pt) at 2.0x stays below 2480px
        val a4 = AnnotatedPdfExportPolicy.computeRenderDimensions(pageWidthPt = 595, pageHeightPt = 842)
        assertEquals(1190, a4.widthPx)
        assertEquals(1684, a4.heightPx)

        // Large portrait poster (2000 x 3000 pt) capped at 2480px on height
        val largePortrait = AnnotatedPdfExportPolicy.computeRenderDimensions(pageWidthPt = 2000, pageHeightPt = 3000)
        assertEquals(2480, largePortrait.heightPx)
        assertEquals(1653, largePortrait.widthPx)
        assertEquals(2000f / 3000f, largePortrait.widthPx.toFloat() / largePortrait.heightPx.toFloat(), 0.002f)

        // Large landscape poster (3600 x 1800 pt) capped at 2480px on width
        val largeLandscape = AnnotatedPdfExportPolicy.computeRenderDimensions(pageWidthPt = 3600, pageHeightPt = 1800)
        assertEquals(2480, largeLandscape.widthPx)
        assertEquals(1240, largeLandscape.heightPx)

        // Degenerate / non-positive inputs stay >= 1px
        val degenerate = AnnotatedPdfExportPolicy.computeRenderDimensions(pageWidthPt = 0, pageHeightPt = -50)
        assertTrue(degenerate.widthPx >= 1)
        assertTrue(degenerate.heightPx >= 1)
    }

    @Test
    fun `hasValidPdfHeader and isValidPdfFile validate PDF header signature strictly`() {
        assertTrue(AnnotatedPdfExportPolicy.hasValidPdfHeader("%PDF-1.4\n...".toByteArray(Charsets.US_ASCII)))
        assertTrue(AnnotatedPdfExportPolicy.hasValidPdfHeader("%PDF-".toByteArray(Charsets.US_ASCII)))
        assertFalse(AnnotatedPdfExportPolicy.hasValidPdfHeader("%PDF".toByteArray(Charsets.US_ASCII)))
        assertFalse(AnnotatedPdfExportPolicy.hasValidPdfHeader(byteArrayOf()))
        assertFalse(AnnotatedPdfExportPolicy.hasValidPdfHeader("SQLite format 3".toByteArray(Charsets.US_ASCII)))

        val validFile = tempFolder.newFile("valid.pdf").apply {
            writeBytes("%PDF-1.7\n1 0 obj\n<<>>\nendobj\n".toByteArray(Charsets.US_ASCII))
        }
        val emptyFile = tempFolder.newFile("empty.pdf")
        val corruptFile = tempFolder.newFile("corrupt.pdf").apply {
            writeText("<html>not a pdf</html>")
        }
        val missingFile = tempFolder.root.resolve("does-not-exist.pdf")

        assertTrue(AnnotatedPdfExportPolicy.isValidPdfFile(validFile))
        assertFalse(AnnotatedPdfExportPolicy.isValidPdfFile(emptyFile))
        assertFalse(AnnotatedPdfExportPolicy.isValidPdfFile(corruptFile))
        assertFalse(AnnotatedPdfExportPolicy.isValidPdfFile(missingFile))
    }

    private fun sampleStroke(
        id: String,
        pageIndex: Int,
        zOrder: Int = 0,
        createdAt: Long = 1000L
    ): PdfAnnotation.Stroke = PdfAnnotation.Stroke(
        id = id,
        documentId = "doc-1",
        pageIndex = pageIndex,
        kind = StrokeKind.PEN,
        points = listOf(NormalizedPoint(0.2f, 0.3f), NormalizedPoint(0.4f, 0.5f)),
        colorArgb = AnnotationPalette.INK_BLACK,
        strokeWidthRatio = AnnotationPalette.DEFAULT_PEN_STROKE_WIDTH,
        zOrder = zOrder,
        createdAt = createdAt,
        updatedAt = createdAt
    )
}
