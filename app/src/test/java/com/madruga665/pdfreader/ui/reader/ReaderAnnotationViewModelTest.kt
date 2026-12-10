package com.madruga665.pdfreader.ui.reader

import android.net.Uri
import app.cash.turbine.test
import com.madruga665.pdfreader.core.annotations.AnnotatedPdfExportPolicy
import com.madruga665.pdfreader.core.annotations.AnnotatedPdfExportRequest
import com.madruga665.pdfreader.core.annotations.AnnotatedPdfExporter
import com.madruga665.pdfreader.core.annotations.AnnotationConstraints
import com.madruga665.pdfreader.core.annotations.AnnotationPalette
import com.madruga665.pdfreader.core.annotations.AnnotationRepository
import com.madruga665.pdfreader.core.annotations.AnnotationTool
import com.madruga665.pdfreader.core.annotations.AnnotationToolPreferences
import com.madruga665.pdfreader.core.annotations.ExportAnnotatedPdfResult
import com.madruga665.pdfreader.core.annotations.NormalizedPoint
import com.madruga665.pdfreader.core.annotations.PdfAnnotation
import com.madruga665.pdfreader.core.annotations.ShapeKind
import com.madruga665.pdfreader.core.annotations.StrokeKind
import com.madruga665.pdfreader.core.engine.DefaultAutoScrollEngine
import com.madruga665.pdfreader.core.model.PdfDocument
import com.madruga665.pdfreader.core.model.PdfDocumentRecord
import com.madruga665.pdfreader.core.repository.PdfDocumentRepository
import com.madruga665.pdfreader.core.storage.PdfDocumentStore
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderAnnotationViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var pdfRepository: PdfDocumentRepository
    private lateinit var documentStore: PdfDocumentStore
    private lateinit var autoScrollEngine: DefaultAutoScrollEngine
    private lateinit var annotationRepository: FakeAnnotationRepository
    private lateinit var exporter: FakeAnnotatedPdfExporter
    private lateinit var viewModel: ReaderViewModel

    private var currentTimeMillis: Long = 10_000L
    private var nextGeneratedId: Int = 1

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        pdfRepository = mockk(relaxed = true)
        documentStore = mockk(relaxed = true)
        autoScrollEngine = DefaultAutoScrollEngine()
        annotationRepository = FakeAnnotationRepository()
        exporter = FakeAnnotatedPdfExporter()
        currentTimeMillis = 10_000L
        nextGeneratedId = 1

        viewModel = ReaderViewModel(
            repository = pdfRepository,
            sessionStore = documentStore,
            autoScrollEngine = autoScrollEngine,
            annotationRepository = annotationRepository,
            annotatedPdfExporter = exporter,
            clock = { currentTimeMillis++ },
            idGenerator = { "ann-${nextGeneratedId++}" }
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun stubDocument(
        docId: String = "doc-uuid-1",
        uriString: String = "content://docs/relatorio.pdf",
        fileName: String = "relatorio.pdf",
        pageCount: Int = 5
    ): Uri {
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns uriString
        every { uri.lastPathSegment } returns fileName

        val doc = PdfDocument(
            uri = uri,
            fileName = fileName,
            pageCount = pageCount,
            fileSizeBytes = 4096L,
            pageAspectRatios = List(pageCount) { 0.75f }
        )
        val record = PdfDocumentRecord.createSanitized(
            id = docId,
            documentUri = uriString,
            fileName = fileName,
            pageCount = pageCount,
            lastAccessedAt = 1000L
        )
        coEvery { pdfRepository.openDocument(uri) } returns Result.success(doc)
        coEvery { documentStore.registerOrOpenDocument(uriString, fileName, pageCount, any()) } returns record
        return uri
    }

    private fun openStubDocument(
        docId: String = "doc-uuid-1",
        uriString: String = "content://docs/relatorio.pdf",
        fileName: String = "relatorio.pdf",
        pageCount: Int = 5
    ): Uri {
        val uri = stubDocument(docId, uriString, fileName, pageCount)
        viewModel.onIntent(ReaderIntent.OpenDocument(uri))
        testDispatcher.scheduler.advanceUntilIdle()
        return uri
    }

    @Test
    fun openDocument_loadsPersistedAnnotationsAndToolPreferences_andResetsFingerDrawing() = runTest {
        val existingStroke = PdfAnnotation.Stroke(
            id = "saved-1",
            documentId = "doc-uuid-1",
            pageIndex = 1,
            kind = StrokeKind.PEN,
            points = listOf(NormalizedPoint(0.2f, 0.3f, 0.5f), NormalizedPoint(0.4f, 0.5f, 0.7f)),
            colorArgb = AnnotationPalette.PEN_BLUE,
            strokeWidthRatio = 0.0075f,
            zOrder = 0,
            createdAt = 500L,
            updatedAt = 500L
        )
        annotationRepository.seed(existingStroke)
        val savedPrefs = AnnotationToolPreferences.default()
            .withColor(AnnotationTool.PEN, AnnotationPalette.PEN_BLUE)
            .withStrokeWidth(AnnotationTool.PEN, 0.0075f)
        annotationRepository.toolPreferences = savedPrefs

        // Simulate finger drawing enabled before opening another document (RN-04)
        viewModel.onIntent(ReaderIntent.SetFingerDrawingEnabled(true))
        assertTrue(viewModel.viewState.value.annotations.isFingerDrawingEnabled)

        openStubDocument(docId = "doc-uuid-1")

        val annState = viewModel.viewState.value.annotations
        assertFalse(annState.isFingerDrawingEnabled)
        assertFalse(annState.isToolbarVisible)
        assertEquals(AnnotationTool.PEN, annState.selectedTool)
        assertEquals(savedPrefs, annState.toolPreferences)
        assertEquals(listOf(existingStroke), annState.annotationsForPage(1))
        assertTrue(annState.hasAnyAnnotations)
        assertFalse(annState.canUndo)
        assertFalse(annState.canRedo)
    }

    @Test
    fun annotationInteractionStarted_pausesAutoScrollImmediatelyAndKeepsPaused() = runTest {
        openStubDocument()
        viewModel.onIntent(ReaderIntent.ResumeAutoScroll)
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(viewModel.viewState.value.isAutoScrolling)
        assertTrue(autoScrollEngine.scrollConfig.value.isScrolling)

        viewModel.onIntent(ReaderIntent.AnnotationInteractionStarted)

        // Must pause synchronously before any coroutine tick (RN-05, CA-04)
        assertFalse(autoScrollEngine.scrollConfig.value.isScrolling)
        testDispatcher.scheduler.advanceUntilIdle()
        assertFalse(viewModel.viewState.value.isAutoScrolling)
    }

    @Test
    fun toolPreferences_rememberColorStrokeWidthAndFontSizePerToolAndPersist() = runTest {
        openStubDocument()

        viewModel.onIntent(ReaderIntent.ToggleAnnotationToolbar)
        assertTrue(viewModel.viewState.value.annotations.isToolbarVisible)

        viewModel.onIntent(ReaderIntent.SelectAnnotationTool(AnnotationTool.PEN))
        viewModel.onIntent(ReaderIntent.SelectAnnotationColor(AnnotationPalette.STUDY_GREEN))
        viewModel.onIntent(ReaderIntent.SelectStrokeWidthRatio(0.0115f))

        viewModel.onIntent(ReaderIntent.SelectAnnotationTool(AnnotationTool.HIGHLIGHTER))
        viewModel.onIntent(ReaderIntent.SelectAnnotationColor(AnnotationPalette.HIGHLIGHT_ORANGE))
        viewModel.onIntent(ReaderIntent.SelectStrokeWidthRatio(0.042f))

        viewModel.onIntent(ReaderIntent.SelectAnnotationTool(AnnotationTool.TEXT))
        viewModel.onIntent(ReaderIntent.SelectAnnotationColor(AnnotationPalette.NOTE_PURPLE))
        viewModel.onIntent(ReaderIntent.SelectTextFontSizeRatio(0.038f))

        testDispatcher.scheduler.advanceUntilIdle()

        val prefs = viewModel.viewState.value.annotations.toolPreferences
        assertEquals(AnnotationPalette.STUDY_GREEN, prefs.forTool(AnnotationTool.PEN).colorArgb)
        assertEquals(0.0115f, prefs.forTool(AnnotationTool.PEN).strokeWidthRatio, 0.0001f)
        assertEquals(AnnotationPalette.HIGHLIGHT_ORANGE, prefs.forTool(AnnotationTool.HIGHLIGHTER).colorArgb)
        assertEquals(0.042f, prefs.forTool(AnnotationTool.HIGHLIGHTER).strokeWidthRatio, 0.0001f)
        assertEquals(AnnotationPalette.NOTE_PURPLE, prefs.forTool(AnnotationTool.TEXT).colorArgb)
        assertEquals(0.038f, prefs.forTool(AnnotationTool.TEXT).fontSizeRatio, 0.0001f)
        assertEquals(prefs, annotationRepository.toolPreferences)
        assertTrue(annotationRepository.savePreferencesCallCount >= 6)

        // Switching back to PEN restores PEN's remembered color & stroke width
        viewModel.onIntent(ReaderIntent.SelectAnnotationTool(AnnotationTool.PEN))
        assertEquals(AnnotationPalette.STUDY_GREEN, viewModel.viewState.value.annotations.activeToolPreference.colorArgb)
        assertEquals(0.0115f, viewModel.viewState.value.annotations.activeToolPreference.strokeWidthRatio, 0.0001f)
    }

    @Test
    fun setFingerDrawingEnabled_doesNotPersistToRepository() = runTest {
        openStubDocument()
        val initialSaves = annotationRepository.savePreferencesCallCount

        viewModel.onIntent(ReaderIntent.SetFingerDrawingEnabled(true))
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.viewState.value.annotations.isFingerDrawingEnabled)
        assertEquals(initialSaves, annotationRepository.savePreferencesCallCount)
    }

    @Test
    fun commitStrokeAnnotation_penAndHighlighter_persistWithCorrectOpacityAndStyle() = runTest {
        openStubDocument()
        // Toolbar remains collapsed (RN-02)
        assertFalse(viewModel.viewState.value.annotations.isToolbarVisible)

        viewModel.onIntent(ReaderIntent.SelectAnnotationTool(AnnotationTool.PEN))
        viewModel.onIntent(ReaderIntent.SelectAnnotationColor(AnnotationPalette.PEN_BLUE))
        viewModel.onIntent(ReaderIntent.SelectStrokeWidthRatio(0.0075f))
        viewModel.onIntent(
            ReaderIntent.CommitStrokeAnnotation(
                pageIndex = 0,
                kind = StrokeKind.PEN,
                points = listOf(NormalizedPoint(0.1f, 0.2f, 0.6f), NormalizedPoint(0.3f, 0.4f, 0.8f))
            )
        )

        viewModel.onIntent(ReaderIntent.SelectAnnotationTool(AnnotationTool.HIGHLIGHTER))
        viewModel.onIntent(
            ReaderIntent.CommitStrokeAnnotation(
                pageIndex = 0,
                kind = StrokeKind.HIGHLIGHTER,
                points = listOf(NormalizedPoint(0.2f, 0.5f), NormalizedPoint(0.8f, 0.5f))
            )
        )
        // Empty stroke is ignored safely
        viewModel.onIntent(
            ReaderIntent.CommitStrokeAnnotation(
                pageIndex = 0,
                kind = StrokeKind.PEN,
                points = emptyList()
            )
        )
        testDispatcher.scheduler.advanceUntilIdle()

        val page0 = viewModel.viewState.value.annotations.annotationsForPage(0)
        assertEquals(2, page0.size)

        val pen = page0[0] as PdfAnnotation.Stroke
        assertEquals(StrokeKind.PEN, pen.kind)
        assertEquals(AnnotationPalette.PEN_BLUE, pen.colorArgb)
        assertEquals(0.0075f, pen.strokeWidthRatio, 0.0001f)
        assertEquals(AnnotationConstraints.PEN_DEFAULT_OPACITY, pen.opacity, 0.0001f)
        assertEquals(0, pen.zOrder)

        val highlighter = page0[1] as PdfAnnotation.Stroke
        assertEquals(StrokeKind.HIGHLIGHTER, highlighter.kind)
        assertEquals(AnnotationConstraints.HIGHLIGHTER_DEFAULT_OPACITY, highlighter.opacity, 0.0001f)
        assertEquals(1, highlighter.zOrder)

        assertEquals(2, annotationRepository.storedById.size)
        assertTrue(viewModel.viewState.value.annotations.canUndo)
        assertFalse(viewModel.viewState.value.annotations.canRedo)
    }

    @Test
    fun commitShapeAnnotation_commitsAllFourGeometricShapesAndPersists() = runTest {
        openStubDocument()

        val kinds = listOf(ShapeKind.LINE, ShapeKind.ARROW, ShapeKind.RECTANGLE, ShapeKind.ELLIPSE)
        kinds.forEachIndexed { index, kind ->
            viewModel.onIntent(
                ReaderIntent.CommitShapeAnnotation(
                    pageIndex = 2,
                    kind = kind,
                    start = NormalizedPoint(0.1f + index * 0.1f, 0.2f),
                    end = NormalizedPoint(0.2f + index * 0.1f, 0.4f)
                )
            )
        }
        testDispatcher.scheduler.advanceUntilIdle()

        val shapes = viewModel.viewState.value.annotations.annotationsForPage(2).filterIsInstance<PdfAnnotation.Shape>()
        assertEquals(kinds, shapes.map { it.kind })
        assertEquals(4, annotationRepository.storedById.size)
    }

    @Test
    fun textNoteLifecycle_rejectsBlankCreation_supportsCreateEditMoveDeleteAndUndo() = runTest {
        openStubDocument()

        // 1. Blank creation must NOT create a ghost annotation (RF-11, CA-08)
        viewModel.onIntent(ReaderIntent.OpenNewTextNoteEditor(pageIndex = 1, position = NormalizedPoint(0.25f, 0.30f)))
        assertNotNull(viewModel.viewState.value.annotations.editingTextNote)
        assertFalse(viewModel.viewState.value.annotations.editingTextNote!!.isEditing)

        viewModel.onIntent(
            ReaderIntent.ConfirmTextNote(
                text = "    ",
                colorArgb = AnnotationPalette.INK_BLACK,
                fontSizeRatio = 0.028f
            )
        )
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(viewModel.viewState.value.annotations.editingTextNote)
        assertTrue(viewModel.viewState.value.annotations.annotationsForPage(1).isEmpty())
        assertTrue(annotationRepository.storedById.isEmpty())
        assertFalse(viewModel.viewState.value.annotations.canUndo)

        // 2. Valid creation
        viewModel.onIntent(ReaderIntent.OpenNewTextNoteEditor(pageIndex = 1, position = NormalizedPoint(0.25f, 0.30f)))
        viewModel.onIntent(
            ReaderIntent.ConfirmTextNote(
                text = "  Revisar teorema 3  ",
                colorArgb = AnnotationPalette.REVIEW_RED,
                fontSizeRatio = 0.038f
            )
        )
        testDispatcher.scheduler.advanceUntilIdle()

        val created = viewModel.viewState.value.annotations.annotationsForPage(1).single() as PdfAnnotation.TextNote
        assertEquals("Revisar teorema 3", created.text)
        assertEquals(AnnotationPalette.REVIEW_RED, created.colorArgb)
        assertEquals(0.038f, created.fontSizeRatio, 0.0001f)
        assertNull(viewModel.viewState.value.annotations.editingTextNote)

        // 3. Blank edit must keep original note untouched and emit warning toast
        viewModel.sideEffects.test {
            viewModel.onIntent(ReaderIntent.OpenEditTextNoteEditor(created.id))
            assertTrue(viewModel.viewState.value.annotations.editingTextNote!!.isEditing)

            viewModel.onIntent(
                ReaderIntent.ConfirmTextNote(
                    text = "   ",
                    colorArgb = AnnotationPalette.INK_BLACK,
                    fontSizeRatio = 0.020f
                )
            )
            testDispatcher.scheduler.advanceUntilIdle()

            val toast = awaitItem() as ReaderSideEffect.ShowToast
            assertTrue(toast.message.contains("Excluir", ignoreCase = true))
        }
        val stillOriginal = viewModel.viewState.value.annotations.annotationsForPage(1).single() as PdfAnnotation.TextNote
        assertEquals("Revisar teorema 3", stillOriginal.text)

        // 4. Valid edit
        viewModel.onIntent(
            ReaderIntent.ConfirmTextNote(
                text = "Teorema 3 verificado",
                colorArgb = AnnotationPalette.STUDY_GREEN,
                fontSizeRatio = 0.052f
            )
        )
        testDispatcher.scheduler.advanceUntilIdle()
        val edited = viewModel.viewState.value.annotations.annotationsForPage(1).single() as PdfAnnotation.TextNote
        assertEquals("Teorema 3 verificado", edited.text)
        assertEquals(AnnotationPalette.STUDY_GREEN, edited.colorArgb)
        assertEquals(0.052f, edited.fontSizeRatio, 0.0001f)

        // 5. Move note
        viewModel.onIntent(ReaderIntent.MoveTextNote(created.id, NormalizedPoint(0.60f, 0.70f)))
        testDispatcher.scheduler.advanceUntilIdle()
        val moved = viewModel.viewState.value.annotations.annotationsForPage(1).single() as PdfAnnotation.TextNote
        assertEquals(NormalizedPoint(0.60f, 0.70f), moved.position)

        // Undo move -> reverts to (0.25, 0.30)
        viewModel.onIntent(ReaderIntent.UndoAnnotation)
        testDispatcher.scheduler.advanceUntilIdle()
        val undoneMove = viewModel.viewState.value.annotations.annotationsForPage(1).single() as PdfAnnotation.TextNote
        assertEquals(NormalizedPoint(0.25f, 0.30f), undoneMove.position)
        assertEquals(NormalizedPoint(0.25f, 0.30f), (annotationRepository.storedById[created.id] as PdfAnnotation.TextNote).position)

        // 6. Delete note + Undo restores it
        viewModel.onIntent(ReaderIntent.DeleteTextNote(created.id))
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(viewModel.viewState.value.annotations.annotationsForPage(1).isEmpty())
        assertTrue(annotationRepository.storedById.isEmpty())

        viewModel.onIntent(ReaderIntent.UndoAnnotation)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, viewModel.viewState.value.annotations.annotationsForPage(1).size)
        assertTrue(annotationRepository.storedById.containsKey(created.id))
    }

    @Test
    fun eraseGesture_removesImmediatelyDuringDrag_andCommitsSingleAtomicUndoCommand() = runTest {
        openStubDocument()

        // Add 3 horizontal strokes on page 0 at y = 0.2, 0.5, 0.8
        viewModel.onIntent(
            ReaderIntent.CommitStrokeAnnotation(
                pageIndex = 0,
                kind = StrokeKind.PEN,
                points = listOf(NormalizedPoint(0.2f, 0.2f), NormalizedPoint(0.8f, 0.2f))
            )
        )
        viewModel.onIntent(
            ReaderIntent.CommitStrokeAnnotation(
                pageIndex = 0,
                kind = StrokeKind.PEN,
                points = listOf(NormalizedPoint(0.2f, 0.5f), NormalizedPoint(0.8f, 0.5f))
            )
        )
        viewModel.onIntent(
            ReaderIntent.CommitStrokeAnnotation(
                pageIndex = 0,
                kind = StrokeKind.PEN,
                points = listOf(NormalizedPoint(0.2f, 0.8f), NormalizedPoint(0.8f, 0.8f))
            )
        )
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(3, viewModel.viewState.value.annotations.annotationsForPage(0).size)

        // Single erase gesture hitting stroke 1 and stroke 2, leaving stroke 3 intact
        viewModel.onIntent(
            ReaderIntent.EraseAnnotationsAt(
                pageIndex = 0,
                previousPoint = null,
                currentPoint = NormalizedPoint(0.5f, 0.2f),
                pageAspectRatio = 0.75f
            )
        )
        // Immediately removed from screen, not yet deleted from SQLite
        assertEquals(2, viewModel.viewState.value.annotations.annotationsForPage(0).size)
        assertEquals(0, annotationRepository.deleteCalls.size)

        viewModel.onIntent(
            ReaderIntent.EraseAnnotationsAt(
                pageIndex = 0,
                previousPoint = NormalizedPoint(0.5f, 0.2f),
                currentPoint = NormalizedPoint(0.5f, 0.5f),
                pageAspectRatio = 0.75f
            )
        )
        assertEquals(1, viewModel.viewState.value.annotations.annotationsForPage(0).size)
        assertEquals(0, annotationRepository.deleteCalls.size)

        viewModel.onIntent(ReaderIntent.FinishEraseGesture)
        testDispatcher.scheduler.advanceUntilIdle()

        // Persisted in ONE batch delete
        assertEquals(1, annotationRepository.deleteCalls.size)
        assertEquals(2, annotationRepository.deleteCalls.single().size)
        assertEquals(1, annotationRepository.storedById.size)

        // ONE single Undo restores BOTH erased strokes!
        viewModel.onIntent(ReaderIntent.UndoAnnotation)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(3, viewModel.viewState.value.annotations.annotationsForPage(0).size)
        assertEquals(3, annotationRepository.storedById.size)
        assertTrue(viewModel.viewState.value.annotations.canRedo)

        // ONE single Redo removes BOTH again
        viewModel.onIntent(ReaderIntent.RedoAnnotation)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, viewModel.viewState.value.annotations.annotationsForPage(0).size)
        assertEquals(1, annotationRepository.storedById.size)
    }

    @Test
    fun undoRedo_synchronizesSqliteAndClearsRedoOnNewMutation() = runTest {
        openStubDocument()

        viewModel.onIntent(
            ReaderIntent.CommitStrokeAnnotation(
                pageIndex = 0,
                kind = StrokeKind.PEN,
                points = listOf(NormalizedPoint(0.1f, 0.1f))
            )
        )
        viewModel.onIntent(
            ReaderIntent.CommitShapeAnnotation(
                pageIndex = 0,
                kind = ShapeKind.RECTANGLE,
                start = NormalizedPoint(0.2f, 0.2f),
                end = NormalizedPoint(0.5f, 0.5f)
            )
        )
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(2, viewModel.viewState.value.annotations.annotationsForPage(0).size)

        viewModel.onIntent(ReaderIntent.UndoAnnotation)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, viewModel.viewState.value.annotations.annotationsForPage(0).size)
        assertEquals(1, annotationRepository.storedById.size)
        assertTrue(viewModel.viewState.value.annotations.canUndo)
        assertTrue(viewModel.viewState.value.annotations.canRedo)

        // New mutation clears redo stack
        viewModel.onIntent(
            ReaderIntent.CommitShapeAnnotation(
                pageIndex = 0,
                kind = ShapeKind.ELLIPSE,
                start = NormalizedPoint(0.3f, 0.3f),
                end = NormalizedPoint(0.6f, 0.6f)
            )
        )
        testDispatcher.scheduler.advanceUntilIdle()
        assertFalse(viewModel.viewState.value.annotations.canRedo)
        assertEquals(2, viewModel.viewState.value.annotations.annotationsForPage(0).size)
        assertTrue(viewModel.viewState.value.annotations.annotationsForPage(0)[1] is PdfAnnotation.Shape)
        assertEquals(
            ShapeKind.ELLIPSE,
            (viewModel.viewState.value.annotations.annotationsForPage(0)[1] as PdfAnnotation.Shape).kind
        )
    }

    @Test
    fun clearCurrentPage_requiresConfirmation_preservesOtherPages_andRevertsViaUndo() = runTest {
        openStubDocument()

        // Requesting clear on empty page emits toast without opening confirmation dialog
        viewModel.sideEffects.test {
            viewModel.onIntent(ReaderIntent.RequestClearCurrentPage)
            testDispatcher.scheduler.advanceUntilIdle()
            assertNull(viewModel.viewState.value.annotations.pendingClearPageIndex)
            val toast = awaitItem() as ReaderSideEffect.ShowToast
            assertTrue(toast.message.isNotBlank())
        }

        // Annotate page 0 (2 items) and page 1 (1 item)
        viewModel.onIntent(
            ReaderIntent.CommitStrokeAnnotation(0, StrokeKind.PEN, listOf(NormalizedPoint(0.1f, 0.1f)))
        )
        viewModel.onIntent(
            ReaderIntent.CommitShapeAnnotation(0, ShapeKind.LINE, NormalizedPoint(0.2f, 0.2f), NormalizedPoint(0.4f, 0.4f))
        )
        viewModel.onIntent(
            ReaderIntent.CommitStrokeAnnotation(1, StrokeKind.HIGHLIGHTER, listOf(NormalizedPoint(0.3f, 0.3f)))
        )
        testDispatcher.scheduler.advanceUntilIdle()

        // Request clear on page 0 -> dismiss cancels safely
        viewModel.onIntent(ReaderIntent.RequestClearCurrentPage)
        assertEquals(0, viewModel.viewState.value.annotations.pendingClearPageIndex)
        viewModel.onIntent(ReaderIntent.DismissClearCurrentPage)
        assertNull(viewModel.viewState.value.annotations.pendingClearPageIndex)
        assertEquals(2, viewModel.viewState.value.annotations.annotationsForPage(0).size)

        // Confirm clear on page 0 -> removes only page 0, preserves page 1
        viewModel.onIntent(ReaderIntent.RequestClearCurrentPage)
        viewModel.onIntent(ReaderIntent.ConfirmClearCurrentPage)
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(viewModel.viewState.value.annotations.pendingClearPageIndex)
        assertTrue(viewModel.viewState.value.annotations.annotationsForPage(0).isEmpty())
        assertEquals(1, viewModel.viewState.value.annotations.annotationsForPage(1).size)
        assertEquals(listOf("doc-uuid-1" to 0), annotationRepository.deletedPages)
        assertEquals(1, annotationRepository.storedById.size)

        // Undo restores all page 0 annotations cleanly
        viewModel.onIntent(ReaderIntent.UndoAnnotation)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(2, viewModel.viewState.value.annotations.annotationsForPage(0).size)
        assertEquals(1, viewModel.viewState.value.annotations.annotationsForPage(1).size)
        assertEquals(3, annotationRepository.storedById.size)
    }

    @Test
    fun requestExportAnnotatedPdf_withoutAnnotations_emitsWarningWithoutLaunchingPicker() = runTest {
        openStubDocument(fileName = "apostila.pdf")

        viewModel.sideEffects.test {
            viewModel.onIntent(ReaderIntent.RequestExportAnnotatedPdf)
            testDispatcher.scheduler.advanceUntilIdle()

            val effect = awaitItem()
            assertTrue(effect is ReaderSideEffect.ShowToast)
            assertEquals(AnnotatedPdfExportPolicy.NO_ANNOTATIONS_MESSAGE, (effect as ReaderSideEffect.ShowToast).message)
            expectNoEvents()
        }
    }

    @Test
    fun requestAndExportAnnotatedPdf_success_launchesPickerReportsProgressAndEmitsSuccessToast() = runTest {
        openStubDocument(fileName = "apostila.pdf")
        viewModel.onIntent(
            ReaderIntent.CommitStrokeAnnotation(0, StrokeKind.PEN, listOf(NormalizedPoint(0.2f, 0.2f)))
        )
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.sideEffects.test {
            viewModel.onIntent(ReaderIntent.RequestExportAnnotatedPdf)
            testDispatcher.scheduler.advanceUntilIdle()

            val picker = awaitItem() as ReaderSideEffect.LaunchAnnotatedPdfExportPicker
            assertEquals("apostila-anotado.pdf", picker.suggestedFileName)

            val targetUri = mockk<Uri>(relaxed = true)
            every { targetUri.toString() } returns "content://exports/apostila-anotado.pdf"
            exporter.progressSteps = listOf(0.25f, 0.75f, 1.0f)
            exporter.nextResult = Result.success(
                ExportAnnotatedPdfResult(
                    exportedPageCount = 5,
                    renderedAnnotationCount = 1,
                    outputBytes = 12_345L
                )
            )

            viewModel.onIntent(ReaderIntent.ExportAnnotatedPdfToUri(targetUri))
            testDispatcher.scheduler.advanceUntilIdle()

            val toast = awaitItem() as ReaderSideEffect.ShowToast
            assertTrue(toast.message.contains("sucesso", ignoreCase = true))
        }

        val state = viewModel.viewState.value.annotations
        assertFalse(state.isExportingAnnotatedPdf)
        assertEquals(0.0f, state.exportProgressFraction, 0.0001f)
        assertEquals("content://docs/relatorio.pdf", exporter.lastRequest?.sourceDocumentUri)
        assertEquals("content://exports/apostila-anotado.pdf", exporter.lastRequest?.targetUri)
        assertEquals(1, exporter.lastRequest?.annotationsByPage?.get(0)?.size)
    }

    @Test
    fun exportAnnotatedPdf_failure_resetsProgressEmitsErrorToastAndPreservesAnnotations() = runTest {
        openStubDocument(fileName = "apostila.pdf")
        viewModel.onIntent(
            ReaderIntent.CommitStrokeAnnotation(0, StrokeKind.PEN, listOf(NormalizedPoint(0.2f, 0.2f)))
        )
        testDispatcher.scheduler.advanceUntilIdle()

        val targetUri = mockk<Uri>(relaxed = true)
        every { targetUri.toString() } returns "content://exports/fail.pdf"
        exporter.nextResult = Result.failure(IOException("Espaço insuficiente"))

        viewModel.sideEffects.test {
            viewModel.onIntent(ReaderIntent.ExportAnnotatedPdfToUri(targetUri))
            testDispatcher.scheduler.advanceUntilIdle()

            val toast = awaitItem() as ReaderSideEffect.ShowToast
            assertTrue(toast.message.contains("Espaço insuficiente"))
        }

        val state = viewModel.viewState.value.annotations
        assertFalse(state.isExportingAnnotatedPdf)
        assertEquals(0.0f, state.exportProgressFraction, 0.0001f)
        // Annotations remain intact locally (RNF-06)
        assertEquals(1, state.annotationsForPage(0).size)
        assertEquals(1, annotationRepository.storedById.size)
    }

    @Test
    fun exportAnnotatedPdf_emitsInFlightProgressStateBeforeCompleting() = runTest {
        openStubDocument(fileName = "longo.pdf")
        viewModel.onIntent(
            ReaderIntent.CommitStrokeAnnotation(0, StrokeKind.PEN, listOf(NormalizedPoint(0.2f, 0.2f)))
        )
        testDispatcher.scheduler.advanceUntilIdle()

        val gate = CompletableDeferred<Unit>()
        exporter.beforeComplete = { onProgress ->
            onProgress(0.4f)
            gate.await()
            onProgress(1.0f)
        }
        val targetUri = mockk<Uri>(relaxed = true)
        every { targetUri.toString() } returns "content://exports/longo-anotado.pdf"

        viewModel.onIntent(ReaderIntent.ExportAnnotatedPdfToUri(targetUri))
        testDispatcher.scheduler.runCurrent()

        val inFlight = viewModel.viewState.value.annotations
        assertTrue(inFlight.isExportingAnnotatedPdf)
        assertEquals(0.4f, inFlight.exportProgressFraction, 0.0001f)

        gate.complete(Unit)
        testDispatcher.scheduler.advanceUntilIdle()

        val done = viewModel.viewState.value.annotations
        assertFalse(done.isExportingAnnotatedPdf)
        assertEquals(0.0f, done.exportProgressFraction, 0.0001f)
    }

    @Test
    fun requestExportAnnotatedPdf_withOnlyOutOfRangePagesAfterRelink_emitsNoAnnotationsWarning() = runTest {
        val outOfRange = PdfAnnotation.Stroke(
            id = "old-page-9",
            documentId = "doc-short",
            pageIndex = 9,
            kind = StrokeKind.PEN,
            points = listOf(NormalizedPoint(0.3f, 0.3f)),
            colorArgb = AnnotationPalette.INK_BLACK,
            strokeWidthRatio = 0.0045f,
            zOrder = 0,
            createdAt = 100L,
            updatedAt = 100L
        )
        annotationRepository.seed(outOfRange)
        openStubDocument(docId = "doc-short", fileName = "curto.pdf", pageCount = 3)

        viewModel.sideEffects.test {
            viewModel.onIntent(ReaderIntent.RequestExportAnnotatedPdf)
            testDispatcher.scheduler.advanceUntilIdle()

            val effect = awaitItem() as ReaderSideEffect.ShowToast
            assertEquals(AnnotatedPdfExportPolicy.NO_ANNOTATIONS_MESSAGE, effect.message)
            expectNoEvents()
        }
    }

    @Test
    fun openSecondDocument_clearsHistoryDialogsAndFingerMode_andLoadsNewAnnotations() = runTest {
        openStubDocument(docId = "doc-1", uriString = "content://docs/one.pdf", fileName = "one.pdf")
        viewModel.onIntent(ReaderIntent.SetFingerDrawingEnabled(true))
        viewModel.onIntent(
            ReaderIntent.CommitStrokeAnnotation(0, StrokeKind.PEN, listOf(NormalizedPoint(0.1f, 0.1f)))
        )
        viewModel.onIntent(ReaderIntent.OpenNewTextNoteEditor(0, NormalizedPoint(0.5f, 0.5f)))
        viewModel.onIntent(ReaderIntent.RequestClearCurrentPage)
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.viewState.value.annotations.canUndo)
        assertTrue(viewModel.viewState.value.annotations.isFingerDrawingEnabled)
        assertNotNull(viewModel.viewState.value.annotations.editingTextNote)
        assertNotNull(viewModel.viewState.value.annotations.pendingClearPageIndex)

        val secondDocNote = PdfAnnotation.TextNote(
            id = "doc2-note",
            documentId = "doc-2",
            pageIndex = 0,
            position = NormalizedPoint(0.2f, 0.2f),
            text = "Nota do segundo PDF",
            colorArgb = AnnotationPalette.INK_BLACK,
            fontSizeRatio = 0.028f,
            zOrder = 0,
            createdAt = 200L,
            updatedAt = 200L
        )
        annotationRepository.seed(secondDocNote)

        openStubDocument(docId = "doc-2", uriString = "content://docs/two.pdf", fileName = "two.pdf")

        val state = viewModel.viewState.value.annotations
        assertFalse(state.isFingerDrawingEnabled)
        assertFalse(state.canUndo)
        assertFalse(state.canRedo)
        assertNull(state.editingTextNote)
        assertNull(state.pendingClearPageIndex)
        assertEquals(listOf(secondDocNote), state.annotationsForPage(0))
    }

    @Test
    fun withoutExporterOrRepository_actionsFailGracefullyWithoutCrash() = runTest {
        val standaloneVm = ReaderViewModel(
            repository = pdfRepository,
            sessionStore = documentStore,
            autoScrollEngine = autoScrollEngine
        )
        val uri = stubDocument(docId = "doc-noop", uriString = "content://docs/noop.pdf", fileName = "noop.pdf")
        standaloneVm.onIntent(ReaderIntent.OpenDocument(uri))
        testDispatcher.scheduler.advanceUntilIdle()

        standaloneVm.onIntent(
            ReaderIntent.CommitStrokeAnnotation(0, StrokeKind.PEN, listOf(NormalizedPoint(0.4f, 0.4f)))
        )
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, standaloneVm.viewState.value.annotations.annotationsForPage(0).size)

        val targetUri = mockk<Uri>(relaxed = true)
        every { targetUri.toString() } returns "content://exports/noop.pdf"
        standaloneVm.sideEffects.test {
            standaloneVm.onIntent(ReaderIntent.ExportAnnotatedPdfToUri(targetUri))
            testDispatcher.scheduler.advanceUntilIdle()
            val toast = awaitItem() as ReaderSideEffect.ShowToast
            assertTrue(toast.message.contains("indisponível", ignoreCase = true))
        }
        assertFalse(standaloneVm.viewState.value.annotations.isExportingAnnotatedPdf)
    }

    private class FakeAnnotationRepository : AnnotationRepository {
        val storedById = LinkedHashMap<String, PdfAnnotation>()
        val deleteCalls = mutableListOf<List<String>>()
        val deletedPages = mutableListOf<Pair<String, Int>>()
        var toolPreferences: AnnotationToolPreferences = AnnotationToolPreferences.default()
        var savePreferencesCallCount: Int = 0
        private val updates = MutableStateFlow(0L)

        fun seed(vararg annotations: PdfAnnotation) {
            annotations.forEach { storedById[it.id] = it }
            updates.value++
        }

        override fun observeAnnotationsForDocument(documentId: String): Flow<Map<Int, List<PdfAnnotation>>> =
            updates.map { groupedFor(documentId) }

        override suspend fun getAnnotationsForDocument(documentId: String): Map<Int, List<PdfAnnotation>> =
            groupedFor(documentId)

        override suspend fun getAllAnnotationsSnapshot(): List<PdfAnnotation> =
            storedById.values.toList()

        override suspend fun upsertAnnotation(annotation: PdfAnnotation) {
            storedById[annotation.id] = annotation
            updates.value++
        }

        override suspend fun upsertAnnotations(annotations: List<PdfAnnotation>) {
            annotations.forEach { storedById[it.id] = it }
            updates.value++
        }

        override suspend fun deleteAnnotations(annotationIds: List<String>) {
            deleteCalls.add(annotationIds)
            annotationIds.forEach { storedById.remove(it) }
            updates.value++
        }

        override suspend fun deletePageAnnotations(documentId: String, pageIndex: Int): List<PdfAnnotation> {
            deletedPages.add(documentId to pageIndex)
            val removed = storedById.values
                .filter { it.documentId == documentId && it.pageIndex == pageIndex }
                .sortedWith(compareBy<PdfAnnotation> { it.zOrder }.thenBy { it.createdAt }.thenBy { it.id })
            removed.forEach { storedById.remove(it.id) }
            updates.value++
            return removed
        }

        override suspend fun getToolPreferences(): AnnotationToolPreferences = toolPreferences

        override suspend fun saveToolPreferences(preferences: AnnotationToolPreferences) {
            toolPreferences = preferences
            savePreferencesCallCount++
        }

        private fun groupedFor(documentId: String): Map<Int, List<PdfAnnotation>> =
            storedById.values
                .filter { it.documentId == documentId }
                .sortedWith(compareBy<PdfAnnotation> { it.pageIndex }.thenBy { it.zOrder }.thenBy { it.createdAt }.thenBy { it.id })
                .groupBy { it.pageIndex }
    }

    private class FakeAnnotatedPdfExporter : AnnotatedPdfExporter {
        var lastRequest: AnnotatedPdfExportRequest? = null
        var progressSteps: List<Float> = emptyList()
        var beforeComplete: (suspend ((Float) -> Unit) -> Unit)? = null
        var nextResult: Result<ExportAnnotatedPdfResult> = Result.success(
            ExportAnnotatedPdfResult(exportedPageCount = 1, renderedAnnotationCount = 1, outputBytes = 1024L)
        )

        override suspend fun exportAnnotatedPdf(
            request: AnnotatedPdfExportRequest,
            onProgress: (Float) -> Unit
        ): Result<ExportAnnotatedPdfResult> {
            lastRequest = request
            progressSteps.forEach(onProgress)
            beforeComplete?.invoke(onProgress)
            return nextResult
        }
    }
}
