package com.madruga665.pdfreader.core.annotations

import android.graphics.Canvas
import android.text.Layout
import android.text.StaticLayout
import com.madruga665.pdfreader.core.backup.BackupFileGateway
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

@OptIn(ExperimentalCoroutinesApi::class)
class AndroidAnnotatedPdfExporterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var stagingDir: File
    private lateinit var safOutputDir: File
    private lateinit var sourceFile: File
    private lateinit var originalSourceBytes: ByteArray

    @Before
    fun setUp() {
        stagingDir = tempFolder.newFolder("staging")
        safOutputDir = tempFolder.newFolder("saf_out")
        originalSourceBytes = "%PDF-1.4\n%original-read-only-content\n".toByteArray(Charsets.US_ASCII)
        sourceFile = tempFolder.newFile("original.pdf").apply {
            writeBytes(originalSourceBytes)
        }
    }

    @Test
    fun `exportAnnotatedPdf succeeds reports monotonic 0f to 1f progress writes valid PDF and cleans staging`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val generatedPdfBytes = "%PDF-1.7\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF\n".toByteArray(Charsets.US_ASCII)
        val gateway = FakeSafFileGateway(safOutputDir)
        var capturedSourceUri: String? = null

        val exporter = AndroidAnnotatedPdfExporter(
            stagingRenderer = AnnotatedPdfStagingRenderer { sourceUri, _, stagingFile, onProgress ->
                capturedSourceUri = sourceUri
                // Confirm source file is strictly read-only and never mutated
                assertArrayEquals(originalSourceBytes, sourceFile.readBytes())
                onProgress(0.5f)
                stagingFile.writeBytes(generatedPdfBytes)
                onProgress(1.0f)
                StagedAnnotatedPdfStats(exportedPageCount = 2, renderedAnnotationCount = 3)
            },
            fileGateway = gateway,
            stagingDirectory = stagingDir,
            ioDispatcher = dispatcher
        )

        val request = AnnotatedPdfExportRequest(
            sourceDocumentUri = sourceFile.toURI().toString(),
            targetUri = "content://saf/documents/apostila-anotado.pdf",
            annotationsByPage = mapOf(
                0 to listOf(sampleStroke("s1", 0), sampleStroke("s2", 0)),
                1 to listOf(sampleStroke("s3", 1))
            )
        )

        val progressUpdates = mutableListOf<Float>()
        val result = exporter.exportAnnotatedPdf(request) { progressUpdates.add(it) }

        assertTrue(result.isSuccess)
        val exportResult = result.getOrThrow()
        assertEquals(2, exportResult.exportedPageCount)
        assertEquals(3, exportResult.renderedAnnotationCount)
        assertEquals(generatedPdfBytes.size.toLong(), exportResult.outputBytes)
        assertEquals(sourceFile.toURI().toString(), capturedSourceUri)

        // Progress starts at 0f, ends at 1f, and is monotonically non-decreasing in [0f, 1f]
        assertTrue(progressUpdates.isNotEmpty())
        assertEquals(0.0f, progressUpdates.first(), 0.0001f)
        assertEquals(1.0f, progressUpdates.last(), 0.0001f)
        for (i in 1 until progressUpdates.size) {
            assertTrue(progressUpdates[i] >= progressUpdates[i - 1])
            assertTrue(progressUpdates[i] in 0.0f..1.0f)
        }

        // Written SAF file is valid PDF matching staged output
        val exportedFile = gateway.writtenFiles["content://saf/documents/apostila-anotado.pdf"]!!
        assertTrue(AnnotatedPdfExportPolicy.isValidPdfFile(exportedFile))
        assertArrayEquals(generatedPdfBytes, exportedFile.readBytes())

        // Original PDF untouched (RN-09) and staging directory completely cleaned up
        assertArrayEquals(originalSourceBytes, sourceFile.readBytes())
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `exportAnnotatedPdf fails fast when document has no annotations without invoking renderer or SAF`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val gateway = FakeSafFileGateway(safOutputDir)
        var rendererCalled = false

        val exporter = AndroidAnnotatedPdfExporter(
            stagingRenderer = AnnotatedPdfStagingRenderer { _, _, _, _ ->
                rendererCalled = true
                StagedAnnotatedPdfStats(1, 0)
            },
            fileGateway = gateway,
            stagingDirectory = stagingDir,
            ioDispatcher = dispatcher
        )

        val result = exporter.exportAnnotatedPdf(
            AnnotatedPdfExportRequest(
                sourceDocumentUri = "content://pdf/source.pdf",
                targetUri = "content://saf/source-anotado.pdf",
                annotationsByPage = mapOf(0 to emptyList())
            )
        )

        assertTrue(result.isFailure)
        assertEquals(AnnotatedPdfExportPolicy.NO_ANNOTATIONS_MESSAGE, result.exceptionOrNull()?.message)
        assertFalse(rendererCalled)
        assertEquals(0, gateway.writeCallCount)
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `exportAnnotatedPdf refuses to overwrite original source URI preserving source read-only`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val gateway = FakeSafFileGateway(safOutputDir)
        var rendererCalled = false

        val exporter = AndroidAnnotatedPdfExporter(
            stagingRenderer = AnnotatedPdfStagingRenderer { _, _, _, _ ->
                rendererCalled = true
                StagedAnnotatedPdfStats(1, 1)
            },
            fileGateway = gateway,
            stagingDirectory = stagingDir,
            ioDispatcher = dispatcher
        )

        val sameUri = "content://pdf/original.pdf"
        val result = exporter.exportAnnotatedPdf(
            AnnotatedPdfExportRequest(
                sourceDocumentUri = sameUri,
                targetUri = sameUri,
                annotationsByPage = mapOf(0 to listOf(sampleStroke("s1", 0)))
            )
        )

        assertTrue(result.isFailure)
        assertFalse(rendererCalled)
        assertEquals(0, gateway.writeCallCount)
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `exportAnnotatedPdf rejects empty or non-PDF staging file and always cleans temporary file`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)

        // Case 1: Empty 0-byte staging file
        val emptyGateway = FakeSafFileGateway(safOutputDir)
        val emptyExporter = AndroidAnnotatedPdfExporter(
            stagingRenderer = AnnotatedPdfStagingRenderer { _, _, stagingFile, _ ->
                stagingFile.writeBytes(byteArrayOf())
                StagedAnnotatedPdfStats(1, 1)
            },
            fileGateway = emptyGateway,
            stagingDirectory = stagingDir,
            ioDispatcher = dispatcher
        )
        val emptyResult = emptyExporter.exportAnnotatedPdf(validRequest())
        assertTrue(emptyResult.isFailure)
        assertEquals(0, emptyGateway.writeCallCount)
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())

        // Case 2: Invalid header (not %PDF-)
        val invalidGateway = FakeSafFileGateway(safOutputDir)
        val invalidExporter = AndroidAnnotatedPdfExporter(
            stagingRenderer = AnnotatedPdfStagingRenderer { _, _, stagingFile, _ ->
                stagingFile.writeText("INVALID_HEADER_CONTENT")
                StagedAnnotatedPdfStats(1, 1)
            },
            fileGateway = invalidGateway,
            stagingDirectory = stagingDir,
            ioDispatcher = dispatcher
        )
        val invalidResult = invalidExporter.exportAnnotatedPdf(validRequest())
        assertTrue(invalidResult.isFailure)
        assertEquals(0, invalidGateway.writeCallCount)
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())

        // Case 3: Renderer does not create staging file
        val missingGateway = FakeSafFileGateway(safOutputDir)
        val missingExporter = AndroidAnnotatedPdfExporter(
            stagingRenderer = AnnotatedPdfStagingRenderer { _, _, _, _ ->
                StagedAnnotatedPdfStats(1, 1)
            },
            fileGateway = missingGateway,
            stagingDirectory = stagingDir,
            ioDispatcher = dispatcher
        )
        val missingResult = missingExporter.exportAnnotatedPdf(validRequest())
        assertTrue(missingResult.isFailure)
        assertEquals(0, missingGateway.writeCallCount)
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `exportAnnotatedPdf cleans staging file when renderer throws IO or security error`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val gateway = FakeSafFileGateway(safOutputDir)

        val exporter = AndroidAnnotatedPdfExporter(
            stagingRenderer = AnnotatedPdfStagingRenderer { _, _, stagingFile, _ ->
                stagingFile.writeBytes("%PDF-1.4\npartial".toByteArray(Charsets.US_ASCII))
                throw SecurityException("PDF protegido por senha ou permissão revogada")
            },
            fileGateway = gateway,
            stagingDirectory = stagingDir,
            ioDispatcher = dispatcher
        )

        val result = exporter.exportAnnotatedPdf(validRequest())
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is SecurityException)
        assertEquals(0, gateway.writeCallCount)
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())
        assertArrayEquals(originalSourceBytes, sourceFile.readBytes())
    }

    @Test
    fun `exportAnnotatedPdf cleans staging file and returns failure when SAF write fails`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val failingGateway = FakeSafFileGateway(
            outputDir = safOutputDir,
            writeFailure = IOException("Espaço insuficiente no armazenamento")
        )

        val exporter = AndroidAnnotatedPdfExporter(
            stagingRenderer = AnnotatedPdfStagingRenderer { _, _, stagingFile, _ ->
                stagingFile.writeBytes("%PDF-1.5\nvalid-content\n".toByteArray(Charsets.US_ASCII))
                StagedAnnotatedPdfStats(exportedPageCount = 1, renderedAnnotationCount = 1)
            },
            fileGateway = failingGateway,
            stagingDirectory = stagingDir,
            ioDispatcher = dispatcher
        )

        val result = exporter.exportAnnotatedPdf(validRequest())
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IOException)
        assertEquals(1, failingGateway.writeCallCount)
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())
        assertArrayEquals(originalSourceBytes, sourceFile.readBytes())
    }

    @Test
    fun `exportAnnotatedPdf propagates cooperative cancellation while cleaning staging and skipping SAF write`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val gateway = FakeSafFileGateway(safOutputDir)

        val exporter = AndroidAnnotatedPdfExporter(
            stagingRenderer = AnnotatedPdfStagingRenderer { _, _, stagingFile, _ ->
                stagingFile.writeBytes("%PDF-1.4\npartial".toByteArray(Charsets.US_ASCII))
                throw CancellationException("Exportação cancelada pelo usuário")
            },
            fileGateway = gateway,
            stagingDirectory = stagingDir,
            ioDispatcher = dispatcher
        )

        var thrown: CancellationException? = null
        try {
            exporter.exportAnnotatedPdf(validRequest())
        } catch (e: CancellationException) {
            thrown = e
        }

        assertNotNull(thrown)
        assertEquals("Exportação cancelada pelo usuário", thrown?.message)
        assertEquals(0, gateway.writeCallCount)
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `exportAnnotatedPdf rejects blank URIs and zero exported pages safely`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val gateway = FakeSafFileGateway(safOutputDir)

        val exporter = AndroidAnnotatedPdfExporter(
            stagingRenderer = AnnotatedPdfStagingRenderer { _, _, stagingFile, _ ->
                stagingFile.writeBytes("%PDF-1.4\nempty-pages".toByteArray(Charsets.US_ASCII))
                StagedAnnotatedPdfStats(exportedPageCount = 0, renderedAnnotationCount = 0)
            },
            fileGateway = gateway,
            stagingDirectory = stagingDir,
            ioDispatcher = dispatcher
        )

        assertTrue(
            exporter.exportAnnotatedPdf(
                AnnotatedPdfExportRequest(
                    sourceDocumentUri = "   ",
                    targetUri = "content://saf/out.pdf",
                    annotationsByPage = mapOf(0 to listOf(sampleStroke("s1", 0)))
                )
            ).isFailure
        )
        assertTrue(
            exporter.exportAnnotatedPdf(
                AnnotatedPdfExportRequest(
                    sourceDocumentUri = "content://pdf/source.pdf",
                    targetUri = "",
                    annotationsByPage = mapOf(0 to listOf(sampleStroke("s1", 0)))
                )
            ).isFailure
        )
        assertTrue(exporter.exportAnnotatedPdf(validRequest()).isFailure)
        assertEquals(0, gateway.writeCallCount)
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `AndroidCanvasAnnotationRenderer enforces translucent highlighter alpha cap and preserves RGB`() {
        val yellowRgb = AnnotationPalette.HIGHLIGHT_YELLOW and 0x00FFFFFF
        val highlighterArgb = AndroidCanvasAnnotationRenderer.computeEffectiveColorArgb(
            colorArgb = AnnotationPalette.HIGHLIGHT_YELLOW,
            opacity = 1.0f,
            maxOpacity = AnnotationConstraints.HIGHLIGHTER_DEFAULT_OPACITY
        )
        val highlighterAlpha = (highlighterArgb ushr 24) and 0xFF
        assertEquals(89, highlighterAlpha) // round(255 * 0.35)
        assertEquals(yellowRgb, highlighterArgb and 0x00FFFFFF)

        val penArgb = AndroidCanvasAnnotationRenderer.computeEffectiveColorArgb(
            colorArgb = AnnotationPalette.INK_BLACK,
            opacity = 1.0f
        )
        assertEquals(AnnotationPalette.INK_BLACK, penArgb)
    }

    @Test
    fun `AndroidCanvasAnnotationRenderer clips page bounds and draws pen highlighter and all 4 shapes`() {
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.save() } returns 7

        val renderer = AndroidCanvasAnnotationRenderer()
        val annotations = listOf(
            sampleStroke("pen-1", 0),
            PdfAnnotation.Stroke(
                id = "pen-dot",
                documentId = "doc-1",
                pageIndex = 0,
                kind = StrokeKind.PEN,
                points = listOf(NormalizedPoint(0.5f, 0.5f, 0.6f)),
                colorArgb = AnnotationPalette.PEN_BLUE,
                strokeWidthRatio = AnnotationPalette.DEFAULT_PEN_STROKE_WIDTH,
                zOrder = 1,
                createdAt = 1001L,
                updatedAt = 1001L
            ),
            PdfAnnotation.Stroke(
                id = "hl-1",
                documentId = "doc-1",
                pageIndex = 0,
                kind = StrokeKind.HIGHLIGHTER,
                points = listOf(NormalizedPoint(0.1f, 0.2f), NormalizedPoint(0.7f, 0.2f)),
                colorArgb = AnnotationPalette.HIGHLIGHT_YELLOW,
                strokeWidthRatio = AnnotationPalette.DEFAULT_HIGHLIGHTER_STROKE_WIDTH,
                zOrder = 2,
                createdAt = 1002L,
                updatedAt = 1002L
            ),
            PdfAnnotation.Shape(
                id = "line-1",
                documentId = "doc-1",
                pageIndex = 0,
                kind = ShapeKind.LINE,
                start = NormalizedPoint(0.1f, 0.3f),
                end = NormalizedPoint(0.9f, 0.3f),
                colorArgb = AnnotationPalette.REVIEW_RED,
                strokeWidthRatio = AnnotationPalette.DEFAULT_SHAPE_STROKE_WIDTH,
                zOrder = 3,
                createdAt = 1003L,
                updatedAt = 1003L
            ),
            PdfAnnotation.Shape(
                id = "arrow-1",
                documentId = "doc-1",
                pageIndex = 0,
                kind = ShapeKind.ARROW,
                start = NormalizedPoint(0.1f, 0.4f),
                end = NormalizedPoint(0.8f, 0.4f),
                colorArgb = AnnotationPalette.STUDY_GREEN,
                strokeWidthRatio = AnnotationPalette.DEFAULT_SHAPE_STROKE_WIDTH,
                zOrder = 4,
                createdAt = 1004L,
                updatedAt = 1004L
            ),
            PdfAnnotation.Shape(
                id = "rect-1",
                documentId = "doc-1",
                pageIndex = 0,
                kind = ShapeKind.RECTANGLE,
                start = NormalizedPoint(0.2f, 0.5f),
                end = NormalizedPoint(0.6f, 0.7f),
                colorArgb = AnnotationPalette.NOTE_PURPLE,
                strokeWidthRatio = AnnotationPalette.DEFAULT_SHAPE_STROKE_WIDTH,
                zOrder = 5,
                createdAt = 1005L,
                updatedAt = 1005L
            ),
            PdfAnnotation.Shape(
                id = "ellipse-1",
                documentId = "doc-1",
                pageIndex = 0,
                kind = ShapeKind.ELLIPSE,
                start = NormalizedPoint(0.2f, 0.75f),
                end = NormalizedPoint(0.6f, 0.95f),
                colorArgb = AnnotationPalette.MARKER_PINK,
                strokeWidthRatio = AnnotationPalette.DEFAULT_SHAPE_STROKE_WIDTH,
                zOrder = 6,
                createdAt = 1006L,
                updatedAt = 1006L
            )
        )

        renderer.renderPageAnnotations(
            canvas = canvas,
            annotations = annotations,
            pageWidthPt = 595.0f,
            pageHeightPt = 842.0f
        )

        verify(exactly = 1) { canvas.save() }
        verify(exactly = 1) { canvas.clipRect(0.0f, 0.0f, 595.0f, 842.0f) }
        verify(exactly = 1) { canvas.restoreToCount(7) }
        // pen-1 (1 line) + line-1 (1 line) + arrow-1 (shaft + 2 wings = 3 lines) = 5 drawLine calls
        verify(exactly = 5) { canvas.drawLine(any(), any(), any(), any(), any()) }
        verify(exactly = 1) { canvas.drawCircle(any(), any(), any(), any()) }
        verify(exactly = 1) { canvas.drawPath(any(), any()) }
        verify(exactly = 1) { canvas.drawRect(any(), any(), any(), any(), any()) }
        verify(exactly = 1) { canvas.drawOval(any(), any()) }
    }

    @Test
    fun `AndroidCanvasAnnotationRenderer computes exact 1_15x lineHeight and prevents right-margin 1-char collapse`() {
        val pageWidthPt = 595.0f
        val pageHeightPt = 842.0f

        // Multiline note in page interior with realistic Roboto intrinsic metric (~1.172 * fontSize)
        val interiorNote = PdfAnnotation.TextNote(
            id = "text-multiline",
            documentId = "doc-1",
            pageIndex = 0,
            position = NormalizedPoint(0.20f, 0.25f),
            text = "Linha 1 da anotação\nLinha 2 com conteúdo mais longo\nLinha 3",
            colorArgb = AnnotationPalette.INK_BLACK,
            fontSizeRatio = 0.028f,
            maxWidthRatio = 0.45f,
            zOrder = 0,
            createdAt = 100L,
            updatedAt = 100L
        )
        val expectedFontPt = 0.028f * pageWidthPt
        val robotoIntrinsicPt = expectedFontPt * 1.172f
        val interiorSpec = AndroidCanvasAnnotationRenderer.computeTextNoteLayoutSpec(
            note = interiorNote,
            pageWidthPt = pageWidthPt,
            pageHeightPt = pageHeightPt,
            intrinsicLineHeightPt = robotoIntrinsicPt
        )

        assertEquals(0.20f * pageWidthPt, interiorSpec.renderX, 0.01f)
        assertEquals(0.25f * pageHeightPt, interiorSpec.renderY, 0.01f)
        assertEquals(0.45f * pageWidthPt, interiorSpec.boxWidthPt, 0.01f)
        assertEquals(1.0f, interiorSpec.lineSpacingMultiplier, 0.0001f)
        assertEquals(expectedFontPt * 1.15f, interiorSpec.targetLineHeightPt, 0.01f)
        assertEquals(
            expectedFontPt * 1.15f,
            robotoIntrinsicPt * interiorSpec.lineSpacingMultiplier + interiorSpec.lineSpacingAddPt,
            0.001f
        )

        // Compact font metric (< 1.15x) yields positive spacingAdd hitting exact 1.15x target
        val compactIntrinsicPt = expectedFontPt * 1.05f
        val compactSpec = AndroidCanvasAnnotationRenderer.computeTextNoteLayoutSpec(
            note = interiorNote,
            pageWidthPt = pageWidthPt,
            pageHeightPt = pageHeightPt,
            intrinsicLineHeightPt = compactIntrinsicPt
        )
        assertTrue(compactSpec.lineSpacingAddPt > 0.0f)
        assertEquals(
            expectedFontPt * 1.15f,
            compactIntrinsicPt * compactSpec.lineSpacingMultiplier + compactSpec.lineSpacingAddPt,
            0.001f
        )

        // Right-margin notes across all presets maintain >= 2 * fontSizePt width and stay inside page bounds
        for (preset in AnnotationPalette.TEXT_FONT_SIZE_PRESETS) {
            for (x in listOf(0.90f, 0.95f, 0.98f, 1.0f)) {
                val edgeNote = interiorNote.copy(
                    id = "edge-${preset.label}-$x",
                    position = NormalizedPoint(x, 0.40f),
                    fontSizeRatio = preset.ratio
                )
                val fontPt = preset.ratio * pageWidthPt
                val edgeSpec = AndroidCanvasAnnotationRenderer.computeTextNoteLayoutSpec(
                    note = edgeNote,
                    pageWidthPt = pageWidthPt,
                    pageHeightPt = pageHeightPt,
                    intrinsicLineHeightPt = fontPt * 1.172f
                )
                val expectedMinWidth = minOf(fontPt * 2.0f, pageWidthPt)
                assertTrue(
                    "Expected boxWidth >= 2*fontSize for preset=${preset.label}, x=$x",
                    edgeSpec.boxWidthPt >= expectedMinWidth - 0.01f
                )
                assertTrue("renderX must be >= 0", edgeSpec.renderX >= 0.0f)
                assertTrue(
                    "Box must fit inside pageWidthPt for preset=${preset.label}, x=$x",
                    edgeSpec.renderX + edgeSpec.boxWidthPt <= pageWidthPt + 0.01f
                )
                assertEquals(edgeSpec.boxWidthPt.roundToInt().coerceAtLeast(1), edgeSpec.layoutWidthPx)
                assertTrue("layoutWidthPx must prevent 1-char collapse", edgeSpec.layoutWidthPx >= (fontPt * 2.0f).toInt())
            }
        }
    }

    @Test
    fun `AndroidCanvasAnnotationRenderer renders multiline and right-edge TextNote onto StaticLayout with aligned spacing`() {
        val pageWidthPt = 595.0f
        val pageHeightPt = 842.0f
        val note = PdfAnnotation.TextNote(
            id = "text-edge-render",
            documentId = "doc-1",
            pageIndex = 0,
            position = NormalizedPoint(0.98f, 0.50f),
            text = "Nota multilinha\nna borda direita",
            colorArgb = AnnotationPalette.PEN_BLUE,
            fontSizeRatio = 0.038f, // G preset (~22.61pt, min box width ~45.22pt)
            maxWidthRatio = 0.45f,
            zOrder = 0,
            createdAt = 100L,
            updatedAt = 100L
        )
        val fontSizePt = 0.038f * pageWidthPt
        val intrinsicHeightPt = fontSizePt * 1.172f
        val expectedSpec = AndroidCanvasAnnotationRenderer.computeTextNoteLayoutSpec(
            note = note,
            pageWidthPt = pageWidthPt,
            pageHeightPt = pageHeightPt,
            intrinsicLineHeightPt = intrinsicHeightPt
        )

        mockkStatic(StaticLayout.Builder::class)
        try {
            val builder = mockk<StaticLayout.Builder>()
            val staticLayout = mockk<StaticLayout>(relaxed = true)
            val widthSlot = slot<Int>()
            val spacingAddSlot = slot<Float>()
            val spacingMultSlot = slot<Float>()
            val includePadSlot = slot<Boolean>()

            every {
                StaticLayout.Builder.obtain(
                    note.text,
                    0,
                    note.text.length,
                    any(),
                    capture(widthSlot)
                )
            } returns builder
            every { builder.setAlignment(Layout.Alignment.ALIGN_NORMAL) } returns builder
            every { builder.setLineSpacing(capture(spacingAddSlot), capture(spacingMultSlot)) } returns builder
            every { builder.setIncludePad(capture(includePadSlot)) } returns builder
            every { builder.build() } returns staticLayout

            val canvas = mockk<Canvas>(relaxed = true)
            every { canvas.save() } returns 3

            val renderer = AndroidCanvasAnnotationRenderer { intrinsicHeightPt }
            renderer.renderPageAnnotations(
                canvas = canvas,
                annotations = listOf(note),
                pageWidthPt = pageWidthPt,
                pageHeightPt = pageHeightPt
            )

            assertEquals(expectedSpec.layoutWidthPx, widthSlot.captured)
            assertEquals(expectedSpec.lineSpacingAddPt, spacingAddSlot.captured, 0.001f)
            assertEquals(1.0f, spacingMultSlot.captured, 0.0001f)
            assertFalse(includePadSlot.captured)
            assertEquals(
                fontSizePt * 1.15f,
                intrinsicHeightPt * spacingMultSlot.captured + spacingAddSlot.captured,
                0.001f
            )

            verify(exactly = 1) { canvas.translate(expectedSpec.renderX, expectedSpec.renderY) }
            verify(exactly = 1) { staticLayout.draw(canvas) }
        } finally {
            unmockkStatic(StaticLayout.Builder::class)
        }
    }

    private fun validRequest(): AnnotatedPdfExportRequest = AnnotatedPdfExportRequest(
        sourceDocumentUri = sourceFile.toURI().toString(),
        targetUri = "content://saf/documents/export-anotado.pdf",
        annotationsByPage = mapOf(0 to listOf(sampleStroke("s1", 0)))
    )

    private fun sampleStroke(id: String, pageIndex: Int): PdfAnnotation.Stroke = PdfAnnotation.Stroke(
        id = id,
        documentId = "doc-1",
        pageIndex = pageIndex,
        kind = StrokeKind.PEN,
        points = listOf(NormalizedPoint(0.1f, 0.2f, 0.5f), NormalizedPoint(0.5f, 0.6f, 0.8f)),
        colorArgb = AnnotationPalette.INK_BLACK,
        strokeWidthRatio = AnnotationPalette.DEFAULT_PEN_STROKE_WIDTH,
        zOrder = 0,
        createdAt = 1000L,
        updatedAt = 1000L
    )

    private class FakeSafFileGateway(
        private val outputDir: File,
        private val writeFailure: Throwable? = null
    ) : BackupFileGateway {
        val writtenFiles: MutableMap<String, File> = mutableMapOf()
        var writeCallCount: Int = 0

        override suspend fun writeFileToUri(uriString: String, sourceFile: File): Result<Unit> {
            writeCallCount++
            writeFailure?.let { return Result.failure(it) }
            return runCatching {
                val dest = File(outputDir, "exported_${writeCallCount}.pdf")
                sourceFile.copyTo(dest, overwrite = true)
                writtenFiles[uriString] = dest
            }
        }

        override suspend fun copyUriToTempFile(
            uriString: String,
            destinationFile: File,
            maxBytes: Long
        ): Result<Unit> = Result.failure(UnsupportedOperationException("Not used by PDF export"))
    }
}
