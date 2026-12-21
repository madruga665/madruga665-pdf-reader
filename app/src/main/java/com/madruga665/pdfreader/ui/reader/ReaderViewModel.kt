package com.madruga665.pdfreader.ui.reader

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.madruga665.pdfreader.core.annotations.AnnotatedPdfExportPolicy
import com.madruga665.pdfreader.core.annotations.AnnotatedPdfExportRequest
import com.madruga665.pdfreader.core.annotations.AnnotatedPdfExporter
import com.madruga665.pdfreader.core.annotations.AnnotationCommand
import com.madruga665.pdfreader.core.annotations.AnnotationConstraints
import com.madruga665.pdfreader.core.annotations.AnnotationHitTester
import com.madruga665.pdfreader.core.annotations.AnnotationHistoryManager
import com.madruga665.pdfreader.core.annotations.AnnotationRepository
import com.madruga665.pdfreader.core.annotations.AnnotationTool
import com.madruga665.pdfreader.core.annotations.AnnotationToolPreferences
import com.madruga665.pdfreader.core.annotations.NormalizedPoint
import com.madruga665.pdfreader.core.annotations.PdfAnnotation
import com.madruga665.pdfreader.core.annotations.ShapeKind
import com.madruga665.pdfreader.core.annotations.StrokeKind
import com.madruga665.pdfreader.core.engine.AutoScrollEngine
import com.madruga665.pdfreader.core.engine.DefaultAutoScrollEngine
import com.madruga665.pdfreader.core.home.RecentsRepository
import com.madruga665.pdfreader.core.model.PdfDocumentRecord
import com.madruga665.pdfreader.core.model.ReaderErrorState
import com.madruga665.pdfreader.core.model.ReadingSession
import com.madruga665.pdfreader.core.model.RecentDocument
import com.madruga665.pdfreader.core.model.SpeedPreset
import com.madruga665.pdfreader.core.music.MeasureInputMode
import com.madruga665.pdfreader.core.music.MusicConfigDraft
import com.madruga665.pdfreader.core.music.MusicConfigFormatter
import com.madruga665.pdfreader.core.music.MusicConfigRepository
import com.madruga665.pdfreader.core.music.MusicConfigValidator
import com.madruga665.pdfreader.core.music.MusicScrollCalculator
import com.madruga665.pdfreader.core.music.MusicScrollMode
import com.madruga665.pdfreader.core.music.MusicScrollResult
import com.madruga665.pdfreader.core.music.PdfMusicConfig
import com.madruga665.pdfreader.core.music.ScrollGeometry
import com.madruga665.pdfreader.core.music.ScrollableDistanceCalculator
import com.madruga665.pdfreader.core.music.TapTempoCalculator
import com.madruga665.pdfreader.core.music.TapTempoState
import com.madruga665.pdfreader.core.repository.PdfDocumentRepository
import com.madruga665.pdfreader.core.storage.PdfDocumentStore
import com.madruga665.pdfreader.core.storage.ReadingSessionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class ReaderViewModel(
    val repository: PdfDocumentRepository,
    private val sessionStore: ReadingSessionStore,
    private val recentsRepository: RecentsRepository? = null,
    val autoScrollEngine: AutoScrollEngine = DefaultAutoScrollEngine(),
    private val annotationRepository: AnnotationRepository? = null,
    private val annotatedPdfExporter: AnnotatedPdfExporter? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
    private val annotationPersistenceDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val musicConfigRepository: MusicConfigRepository? = null
) : ViewModel() {

    private val _viewState = MutableStateFlow(ReaderViewState())
    val viewState: StateFlow<ReaderViewState> = _viewState.asStateFlow()

    private val _sideEffects = Channel<ReaderSideEffect>(Channel.BUFFERED)
    val sideEffects = _sideEffects.receiveAsFlow()

    private val annotationHistory = AnnotationHistoryManager()
    private val pendingErasedAnnotations = mutableListOf<PdfAnnotation>()
    private val annotationPersistenceQueue = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val annotationPersistenceJob: Job?

    private var autoHideOverlayJob: Job? = null
    private var openDocumentJob: Job? = null
    private val openDocumentGeneration = AtomicLong(0L)
    private var exportAnnotatedPdfJob: Job? = null
    private val exportGeneration = AtomicLong(0L)
    private val suppressOverlayRevealOnAutoScrollPause = AtomicBoolean(false)
    private var lastLoadedUri: Uri? = null
    private var musicPersistJob: Job? = null
    private var manualSpeedRevision = 0L

    init {
        annotationPersistenceJob = if (annotationRepository != null) {
            viewModelScope.launch(annotationPersistenceDispatcher) {
                for (operation in annotationPersistenceQueue) {
                    runCatchingNonCancellable {
                        operation()
                    }
                }
            }
        } else {
            null
        }

        viewModelScope.launch {
            var wasScrolling = autoScrollEngine.scrollConfig.value.isScrolling
            autoScrollEngine.scrollConfig.collect { config ->
                val transitionedToPaused = wasScrolling && !config.isScrolling
                wasScrolling = config.isScrolling

                if (config.isScrolling) {
                    suppressOverlayRevealOnAutoScrollPause.set(false)
                    _viewState.update { current ->
                        current.copy(
                            isAutoScrolling = true,
                            currentSpeedPxPerSec = config.velocityPxPerSec,
                            activePreset = config.activePreset
                        )
                    }
                    resetAutoHideTimer()
                } else {
                    val suppressReveal = suppressOverlayRevealOnAutoScrollPause.getAndSet(false)
                    autoHideOverlayJob?.cancel()
                    _viewState.update { current ->
                        current.copy(
                            isAutoScrolling = false,
                            currentSpeedPxPerSec = config.velocityPxPerSec,
                            activePreset = config.activePreset,
                            isOverlayControlsVisible = if (transitionedToPaused && !suppressReveal) {
                                true
                            } else {
                                current.isOverlayControlsVisible
                            }
                        )
                    }
                }
            }
        }
    }

    fun onIntent(intent: ReaderIntent) {
        when (intent) {
            is ReaderIntent.OpenDocument -> openDocument(intent.uri)
            is ReaderIntent.ToggleAutoScroll -> {
                suppressOverlayRevealOnAutoScrollPause.set(false)
                autoScrollEngine.toggle()
            }
            is ReaderIntent.PauseAutoScroll -> {
                suppressOverlayRevealOnAutoScrollPause.set(false)
                autoScrollEngine.pause()
            }
            is ReaderIntent.ResumeAutoScroll -> {
                suppressOverlayRevealOnAutoScrollPause.set(false)
                autoScrollEngine.start()
            }
            is ReaderIntent.SetSpeed -> setSpeed(intent.speedPxPerSec)
            is ReaderIntent.SelectPreset -> selectPreset(intent.preset)
            is ReaderIntent.ScrollProgressChanged -> onScrollProgressChanged(intent.offsetFraction)
            is ReaderIntent.PageChanged -> onPageChanged(intent.pageIndex)
            is ReaderIntent.SetZoomScale -> setZoomScale(intent.scale)
            is ReaderIntent.ToggleOverlayVisibility -> toggleOverlay()
            is ReaderIntent.RetryLoadDocument -> lastLoadedUri?.let { openDocument(it) }
            is ReaderIntent.EndOfDocumentReached -> onEndOfDocumentReached()
            is ReaderIntent.SaveCurrentSpeedAsDocumentDefault -> saveCurrentSpeedAsDocumentDefault()
            is ReaderIntent.ResetDocumentSpeedToDefault -> resetDocumentSpeedToDefault()
            is ReaderIntent.DismissError -> _viewState.update {
                it.copy(error = ReaderErrorState.None, unavailableDocumentId = null)
            }
            is ReaderIntent.RequestRelinkCurrentDocument -> requestRelinkCurrentDocument()

            // Annotation intents
            is ReaderIntent.ToggleAnnotationToolbar -> toggleAnnotationToolbar()
            is ReaderIntent.SelectAnnotationTool -> selectAnnotationTool(intent.tool)
            is ReaderIntent.SelectAnnotationColor -> selectAnnotationColor(intent.colorArgb)
            is ReaderIntent.SelectStrokeWidthRatio -> selectStrokeWidthRatio(intent.ratio)
            is ReaderIntent.SelectTextFontSizeRatio -> selectTextFontSizeRatio(intent.ratio)
            is ReaderIntent.SetFingerDrawingEnabled -> setFingerDrawingEnabled(intent.enabled)
            is ReaderIntent.AnnotationInteractionStarted -> onAnnotationInteractionStarted()
            is ReaderIntent.CommitStrokeAnnotation -> commitStrokeAnnotation(
                pageIndex = intent.pageIndex,
                kind = intent.kind,
                points = intent.points
            )
            is ReaderIntent.CommitShapeAnnotation -> commitShapeAnnotation(
                pageIndex = intent.pageIndex,
                kind = intent.kind,
                start = intent.start,
                end = intent.end
            )
            is ReaderIntent.EraseAnnotationsAt -> eraseAnnotationsAt(
                pageIndex = intent.pageIndex,
                previousPoint = intent.previousPoint,
                currentPoint = intent.currentPoint,
                pageAspectRatio = intent.pageAspectRatio
            )
            is ReaderIntent.FinishEraseGesture -> finishEraseGesture()
            is ReaderIntent.CancelEraseGesture -> cancelEraseGesture()
            is ReaderIntent.OpenNewTextNoteEditor -> openNewTextNoteEditor(intent.pageIndex, intent.position)
            is ReaderIntent.OpenEditTextNoteEditor -> openEditTextNoteEditor(intent.annotationId)
            is ReaderIntent.DismissTextNoteEditor -> dismissTextNoteEditor()
            is ReaderIntent.ConfirmTextNote -> confirmTextNote(
                text = intent.text,
                colorArgb = intent.colorArgb,
                fontSizeRatio = intent.fontSizeRatio
            )
            is ReaderIntent.DeleteTextNote -> deleteTextNote(intent.annotationId)
            is ReaderIntent.MoveTextNote -> moveTextNote(intent.annotationId, intent.newPosition)
            is ReaderIntent.UndoAnnotation -> undoAnnotation()
            is ReaderIntent.RedoAnnotation -> redoAnnotation()
            is ReaderIntent.RequestClearCurrentPage -> requestClearCurrentPage()
            is ReaderIntent.ConfirmClearCurrentPage -> confirmClearCurrentPage()
            is ReaderIntent.DismissClearCurrentPage -> dismissClearCurrentPage()
            is ReaderIntent.RequestExportAnnotatedPdf -> requestExportAnnotatedPdf()
            is ReaderIntent.ExportAnnotatedPdfToUri -> exportAnnotatedPdfToUri(intent.targetUri)
            is ReaderIntent.OpenMusicConfig -> openMusicConfig()
            is ReaderIntent.DismissMusicConfig -> dismissMusicConfig()
            is ReaderIntent.UpdateMusicConfigDraft -> updateMusicConfigDraft(intent.draft)
            is ReaderIntent.TapTempo -> tapTempo()
            is ReaderIntent.SaveMusicConfig -> saveMusicConfig()
            is ReaderIntent.ReactivateMusicMode -> reactivateMusicMode(intent.mode)
            is ReaderIntent.ClearMusicConfig -> clearMusicConfig()
            is ReaderIntent.ViewportGeometryChanged ->
                onViewportGeometryChanged(intent.widthPx, intent.heightPx, intent.pageSpacingPx)
        }
    }

    private fun openDocument(uri: Uri) {
        lastLoadedUri = uri
        val generation = openDocumentGeneration.incrementAndGet()
        val previousOpenJob = openDocumentJob
        openDocumentJob = null
        previousOpenJob?.cancel()

        exportGeneration.incrementAndGet()
        val activeExport = exportAnnotatedPdfJob
        exportAnnotatedPdfJob = null
        activeExport?.cancel()
        if (activeExport != null || _viewState.value.annotations.isExportingAnnotatedPdf) {
            _viewState.update { current ->
                current.copy(
                    annotations = current.annotations.copy(
                        isExportingAnnotatedPdf = false,
                        exportProgressFraction = 0.0f
                    )
                )
            }
        }
        pendingErasedAnnotations.clear()
        annotationHistory.clear()

        val job = viewModelScope.launch {
            if (openDocumentGeneration.get() != generation) return@launch

            _viewState.update { current ->
                current.copy(
                    isLoading = true,
                    activeDocumentId = null,
                    unavailableDocumentId = null,
                    document = null,
                    totalPages = 0,
                    currentPageIndex = 0,
                    scrollProgressRatio = 0.0f,
                    zoomScale = 1.0f,
                    documentSavedSpeedPxPerSec = null,
                    error = ReaderErrorState.None,
                    musicConfig = ReaderMusicConfigState(geometry = current.musicConfig.geometry),
                    annotations = current.annotations.copy(
                        isFingerDrawingEnabled = false,
                        annotationsByPage = emptyMap(),
                        canUndo = false,
                        canRedo = false,
                        editingTextNote = null,
                        pendingClearPageIndex = null,
                        isExportingAnnotatedPdf = false,
                        exportProgressFraction = 0.0f
                    )
                )
            }

            try {
                val result = try {
                    repository.openDocument(uri)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Result.failure(e)
                }

                result.exceptionOrNull()?.let { error ->
                    if (error is CancellationException) throw error
                }
                currentCoroutineContext().ensureActive()
                if (openDocumentGeneration.get() != generation) return@launch

                result.fold(
                    onSuccess = { doc ->
                        val uriString = uri.toString()
                        val resolvedFileName = doc.fileName.ifBlank { uri.lastPathSegment ?: PdfDocumentRecord.DEFAULT_FILE_NAME }
                        val safePageCount = doc.pageCount.coerceAtLeast(1)

                        val resolvedActiveDocumentId: String?
                        val resolvedCurrentPageIndex: Int
                        val resolvedScrollRatio: Float
                        val resolvedZoomScale: Float
                        val initialSpeed: Float
                        val resolvedCustomSpeed: Float?

                        if (sessionStore is PdfDocumentStore) {
                            val record = sessionStore.registerOrOpenDocument(
                                uri = uriString,
                                fileName = resolvedFileName,
                                pageCount = safePageCount
                            )
                            initialSpeed = record.customDefaultSpeedPxPerSec
                                ?: record.preferredSpeedPxPerSec
                            resolvedActiveDocumentId = record.id
                            resolvedCurrentPageIndex = record.currentPageIndex.coerceIn(0, safePageCount - 1)
                            resolvedScrollRatio = record.normalizedScrollRatio.coerceIn(0.0f, 1.0f)
                            resolvedZoomScale = record.zoomScale.coerceIn(0.5f, 4.0f)
                            resolvedCustomSpeed = record.customDefaultSpeedPxPerSec
                        } else {
                            if (doc.fileName.isNotBlank()) {
                                sessionStore.saveDocumentFileName(uriString, doc.fileName)
                            }
                            val savedSession = sessionStore.getSession(uriString).firstOrNull()
                            val savedCustomSpeed = sessionStore.getCustomDocumentSpeed(uriString).firstOrNull()
                                ?: savedSession?.customDefaultSpeedPxPerSec

                            initialSpeed = savedCustomSpeed
                                ?: savedSession?.preferredSpeedPxPerSec
                                ?: sessionStore.getGlobalDefaultSpeed().firstOrNull()
                                ?: SpeedPreset.MEDIUM.speedPxPerSec

                            resolvedActiveDocumentId = savedSession?.documentId?.takeIf { id -> id.isNotBlank() }
                            resolvedCurrentPageIndex = (savedSession?.currentPageIndex ?: 0).coerceIn(0, safePageCount - 1)
                            resolvedScrollRatio = (savedSession?.normalizedScrollRatio ?: 0.0f).coerceIn(0.0f, 1.0f)
                            resolvedZoomScale = (savedSession?.zoomScale ?: 1.0f).coerceIn(0.5f, 4.0f)
                            resolvedCustomSpeed = savedCustomSpeed

                            recentsRepository?.recordDocumentAccess(
                                RecentDocument(
                                    uri = uriString,
                                    fileName = resolvedFileName,
                                    pageCount = safePageCount,
                                    lastReadPageIndex = resolvedCurrentPageIndex,
                                    progressRatio = resolvedScrollRatio,
                                    lastAccessedTimestamp = clock()
                                )
                            )
                        }

                        currentCoroutineContext().ensureActive()
                        if (openDocumentGeneration.get() != generation) return@launch

                        awaitAnnotationPersistenceBarrier()
                        currentCoroutineContext().ensureActive()
                        if (openDocumentGeneration.get() != generation) return@launch

                        val loadedToolPreferences = loadToolPreferencesSafely()
                        currentCoroutineContext().ensureActive()
                        if (openDocumentGeneration.get() != generation) return@launch

                        val loadedAnnotations = loadAnnotationsSafely(resolvedActiveDocumentId)
                        currentCoroutineContext().ensureActive()
                        if (openDocumentGeneration.get() != generation) return@launch

                        musicPersistJob?.join()
                        currentCoroutineContext().ensureActive()
                        if (openDocumentGeneration.get() != generation) return@launch

                        val loadedMusicConfig = loadMusicConfigSafely(resolvedActiveDocumentId)
                        currentCoroutineContext().ensureActive()
                        if (openDocumentGeneration.get() != generation) return@launch

                        autoScrollEngine.setVelocity(initialSpeed)

                        _viewState.update { current ->
                            current.copy(
                                isLoading = false,
                                activeDocumentId = resolvedActiveDocumentId,
                                unavailableDocumentId = null,
                                document = doc,
                                totalPages = doc.pageCount,
                                currentPageIndex = resolvedCurrentPageIndex,
                                scrollProgressRatio = resolvedScrollRatio,
                                zoomScale = resolvedZoomScale,
                                currentSpeedPxPerSec = initialSpeed,
                                documentSavedSpeedPxPerSec = resolvedCustomSpeed,
                                error = ReaderErrorState.None,
                                musicConfig = ReaderMusicConfigState(
                                    savedConfig = loadedMusicConfig,
                                    geometry = current.musicConfig.geometry?.copy(pageAspectRatios = doc.pageAspectRatios)
                                ),
                                annotations = current.annotations.copy(
                                    toolPreferences = loadedToolPreferences,
                                    isFingerDrawingEnabled = false,
                                    annotationsByPage = loadedAnnotations,
                                    canUndo = false,
                                    canRedo = false,
                                    editingTextNote = null,
                                    pendingClearPageIndex = null,
                                    isExportingAnnotatedPdf = false,
                                    exportProgressFraction = 0.0f
                                )
                            )
                        }
                        recalculateMusicSpeed()
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        currentCoroutineContext().ensureActive()
                        if (openDocumentGeneration.get() != generation) return@launch

                        val uriString = uri.toString()
                        val isAvailabilityError = error is java.io.FileNotFoundException || error is SecurityException
                        var unavailableDocId: String? = null

                        if (isAvailabilityError) {
                            if (sessionStore is PdfDocumentStore) {
                                sessionStore.setDocumentAvailability(uriString, false)
                                unavailableDocId = sessionStore.getByUri(uriString)?.id
                            } else {
                                recentsRepository?.updateAvailability(uriString, false)
                                unavailableDocId = recentsRepository?.getByUri(uriString)?.id?.takeIf { it.isNotBlank() }
                            }
                        }

                        currentCoroutineContext().ensureActive()
                        if (openDocumentGeneration.get() != generation) return@launch

                        val errorState = when {
                            error is java.io.FileNotFoundException ->
                                ReaderErrorState.FileNotFound(error.message ?: "Arquivo não encontrado ou movido.")
                            error is SecurityException ->
                                ReaderErrorState.FileNotFound("Permissão de acesso ao arquivo expirada ou indisponível. Selecione o PDF novamente.")
                            error.message?.contains("password", ignoreCase = true) == true ->
                                ReaderErrorState.PasswordRequired()
                            error is OutOfMemoryError ->
                                ReaderErrorState.OutOfMemory("Device ran out of memory. Try closing background applications.")
                            else ->
                                ReaderErrorState.CorruptedDocument(error.localizedMessage ?: "Unknown parsing error")
                        }
                        if (autoScrollEngine.scrollConfig.value.isScrolling) {
                            autoScrollEngine.pause()
                        }
                        pendingErasedAnnotations.clear()
                        annotationHistory.clear()
                        _viewState.update { current ->
                            current.copy(
                                isLoading = false,
                                activeDocumentId = null,
                                document = null,
                                totalPages = 0,
                                currentPageIndex = 0,
                                scrollProgressRatio = 0.0f,
                                zoomScale = 1.0f,
                                documentSavedSpeedPxPerSec = null,
                                error = errorState,
                                unavailableDocumentId = unavailableDocId,
                                annotations = current.annotations.copy(
                                    isFingerDrawingEnabled = false,
                                    annotationsByPage = emptyMap(),
                                    canUndo = false,
                                    canRedo = false,
                                    editingTextNote = null,
                                    pendingClearPageIndex = null,
                                    isExportingAnnotatedPdf = false,
                                    exportProgressFraction = 0.0f
                                )
                            )
                        }
                    }
                )
            } finally {
                if (openDocumentGeneration.get() == generation) {
                    openDocumentJob = null
                    _viewState.update { current ->
                        if (current.isLoading) current.copy(isLoading = false) else current
                    }
                }
            }
        }
        if (openDocumentGeneration.get() == generation && job.isActive) {
            openDocumentJob = job
        }
    }

    private suspend fun loadToolPreferencesSafely(): AnnotationToolPreferences {
        val repo = annotationRepository ?: return _viewState.value.annotations.toolPreferences
        return try {
            repo.getToolPreferences()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            _viewState.value.annotations.toolPreferences
        }
    }

    private suspend fun loadAnnotationsSafely(documentId: String?): Map<Int, List<PdfAnnotation>> {
        val repo = annotationRepository ?: return emptyMap()
        if (documentId.isNullOrBlank()) return emptyMap()
        return try {
            normalizeAnnotationsByPage(repo.getAnnotationsForDocument(documentId))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    private fun toggleAnnotationToolbar() {
        _viewState.update { current ->
            current.copy(
                annotations = current.annotations.copy(
                    isToolbarVisible = !current.annotations.isToolbarVisible
                )
            )
        }
    }

    private fun selectAnnotationTool(tool: AnnotationTool) {
        _viewState.update { current ->
            current.copy(
                annotations = current.annotations.copy(selectedTool = tool)
            )
        }
    }

    private fun selectAnnotationColor(colorArgb: Int) {
        val selectedTool = _viewState.value.annotations.selectedTool
        if (!selectedTool.usesColor) return
        val updatedPrefs = _viewState.value.annotations.toolPreferences.withColor(selectedTool, colorArgb)
        updateAndPersistToolPreferences(updatedPrefs)
    }

    private fun selectStrokeWidthRatio(ratio: Float) {
        val selectedTool = _viewState.value.annotations.selectedTool
        if (!selectedTool.usesStrokeWidth) return
        val updatedPrefs = _viewState.value.annotations.toolPreferences.withStrokeWidth(selectedTool, ratio)
        updateAndPersistToolPreferences(updatedPrefs)
    }

    private fun selectTextFontSizeRatio(ratio: Float) {
        val updatedPrefs = _viewState.value.annotations.toolPreferences.withFontSize(AnnotationTool.TEXT, ratio)
        updateAndPersistToolPreferences(updatedPrefs)
    }

    private fun updateAndPersistToolPreferences(updatedPrefs: AnnotationToolPreferences) {
        _viewState.update { current ->
            current.copy(
                annotations = current.annotations.copy(toolPreferences = updatedPrefs)
            )
        }
        enqueueAnnotationPersistence { repo ->
            repo.saveToolPreferences(updatedPrefs)
        }
    }

    private fun setFingerDrawingEnabled(enabled: Boolean) {
        if (enabled) {
            autoHideOverlayJob?.cancel()
        }
        _viewState.update { current ->
            current.copy(
                isOverlayControlsVisible = if (enabled) false else current.isOverlayControlsVisible,
                annotations = current.annotations.copy(isFingerDrawingEnabled = enabled)
            )
        }
    }

    private fun onAnnotationInteractionStarted() {
        pauseAutoScrollIfActive()
        if (_viewState.value.isOverlayControlsVisible) {
            autoHideOverlayJob?.cancel()
            _viewState.update { it.copy(isOverlayControlsVisible = false) }
        }
    }

    private fun pauseAutoScrollIfActive() {
        if (autoScrollEngine.scrollConfig.value.isScrolling || _viewState.value.isAutoScrolling) {
            suppressOverlayRevealOnAutoScrollPause.set(true)
            autoHideOverlayJob?.cancel()
            if (_viewState.value.isOverlayControlsVisible) {
                _viewState.update { it.copy(isOverlayControlsVisible = false) }
            }
            autoScrollEngine.pause()
        }
    }

    private fun commitStrokeAnnotation(
        pageIndex: Int,
        kind: StrokeKind,
        points: List<NormalizedPoint>
    ) {
        if (points.isEmpty()) return
        val docId = resolveActiveAnnotationDocumentId() ?: return
        if (!isValidPageIndex(pageIndex)) return

        pauseAutoScrollIfActive()
        finishEraseGesture()

        val annState = _viewState.value.annotations
        val tool = when (kind) {
            StrokeKind.PEN -> AnnotationTool.PEN
            StrokeKind.HIGHLIGHTER -> AnnotationTool.HIGHLIGHTER
        }
        val style = annState.toolPreferences.forTool(tool)
        val opacity = when (kind) {
            StrokeKind.PEN -> AnnotationConstraints.PEN_DEFAULT_OPACITY
            StrokeKind.HIGHLIGHTER -> AnnotationConstraints.HIGHLIGHTER_DEFAULT_OPACITY
        }
        val now = clock()
        val stroke = PdfAnnotation.Stroke(
            id = idGenerator(),
            documentId = docId,
            pageIndex = pageIndex,
            kind = kind,
            points = points.map { NormalizedPoint.clamped(it.x, it.y, it.pressure) },
            colorArgb = style.colorArgb,
            strokeWidthRatio = style.strokeWidthRatio,
            opacity = opacity,
            zOrder = nextZOrderForPage(annState.annotationsByPage, pageIndex),
            createdAt = now,
            updatedAt = now
        )

        recordAddedAnnotation(stroke)
    }

    private fun commitShapeAnnotation(
        pageIndex: Int,
        kind: ShapeKind,
        start: NormalizedPoint,
        end: NormalizedPoint
    ) {
        val docId = resolveActiveAnnotationDocumentId() ?: return
        if (!isValidPageIndex(pageIndex)) return

        pauseAutoScrollIfActive()
        finishEraseGesture()

        val annState = _viewState.value.annotations
        val tool = when (kind) {
            ShapeKind.LINE -> AnnotationTool.LINE
            ShapeKind.ARROW -> AnnotationTool.ARROW
            ShapeKind.RECTANGLE -> AnnotationTool.RECTANGLE
            ShapeKind.ELLIPSE -> AnnotationTool.ELLIPSE
        }
        val style = annState.toolPreferences.forTool(tool)
        val now = clock()
        val shape = PdfAnnotation.Shape(
            id = idGenerator(),
            documentId = docId,
            pageIndex = pageIndex,
            kind = kind,
            start = NormalizedPoint.clamped(start.x, start.y),
            end = NormalizedPoint.clamped(end.x, end.y),
            colorArgb = style.colorArgb,
            strokeWidthRatio = style.strokeWidthRatio,
            opacity = AnnotationConstraints.PEN_DEFAULT_OPACITY,
            zOrder = nextZOrderForPage(annState.annotationsByPage, pageIndex),
            createdAt = now,
            updatedAt = now
        )

        recordAddedAnnotation(shape)
    }

    private fun recordAddedAnnotation(annotation: PdfAnnotation) {
        annotationHistory.record(AnnotationCommand.Add(annotation))
        _viewState.update { current ->
            current.copy(
                annotations = current.annotations.copy(
                    annotationsByPage = upsertInMap(current.annotations.annotationsByPage, annotation),
                    canUndo = annotationHistory.canUndo,
                    canRedo = annotationHistory.canRedo
                )
            )
        }
        enqueueAnnotationPersistence { repo ->
            repo.upsertAnnotation(annotation)
        }
    }

    private fun eraseAnnotationsAt(
        pageIndex: Int,
        previousPoint: NormalizedPoint?,
        currentPoint: NormalizedPoint,
        pageAspectRatio: Float
    ) {
        pauseAutoScrollIfActive()
        if (pageIndex < 0) return

        val pageAnnotations = _viewState.value.annotations.annotationsByPage[pageIndex].orEmpty()
        if (pageAnnotations.isEmpty()) return

        val hits = AnnotationHitTester.findHitAnnotations(
            annotations = pageAnnotations,
            currentPoint = currentPoint,
            pageAspectRatio = pageAspectRatio,
            previousPoint = previousPoint
        )
        if (hits.isEmpty()) return

        val existingPendingIds = pendingErasedAnnotations.mapTo(HashSet()) { it.id }
        val hitIds = HashSet<String>(hits.size)
        for (hit in hits) {
            hitIds.add(hit.id)
            if (existingPendingIds.add(hit.id)) {
                pendingErasedAnnotations.add(hit)
            }
        }

        _viewState.update { current ->
            val editingId = current.annotations.editingTextNote?.existingAnnotationId
            current.copy(
                annotations = current.annotations.copy(
                    annotationsByPage = removeIdsFromMap(current.annotations.annotationsByPage, hitIds),
                    editingTextNote = if (editingId != null && editingId in hitIds) null else current.annotations.editingTextNote
                )
            )
        }
    }

    private fun finishEraseGesture() {
        if (pendingErasedAnnotations.isEmpty()) return
        val batch = pendingErasedAnnotations.toList()
        pendingErasedAnnotations.clear()

        annotationHistory.record(AnnotationCommand.Remove(batch))
        _viewState.update { current ->
            current.copy(
                annotations = current.annotations.copy(
                    canUndo = annotationHistory.canUndo,
                    canRedo = annotationHistory.canRedo
                )
            )
        }
        val idsToDelete = batch.map { it.id }
        enqueueAnnotationPersistence { repo ->
            repo.deleteAnnotations(idsToDelete)
        }
    }

    private fun cancelEraseGesture() {
        if (pendingErasedAnnotations.isEmpty()) return
        val restored = pendingErasedAnnotations.toList()
        pendingErasedAnnotations.clear()

        _viewState.update { current ->
            var restoredMap = current.annotations.annotationsByPage
            for (annotation in restored) {
                restoredMap = upsertInMap(restoredMap, annotation)
            }
            current.copy(
                annotations = current.annotations.copy(
                    annotationsByPage = restoredMap,
                    canUndo = annotationHistory.canUndo,
                    canRedo = annotationHistory.canRedo
                )
            )
        }
    }

    private fun openNewTextNoteEditor(pageIndex: Int, position: NormalizedPoint) {
        if (resolveActiveAnnotationDocumentId() == null) return
        if (!isValidPageIndex(pageIndex)) return
        pauseAutoScrollIfActive()

        val style = _viewState.value.annotations.toolPreferences.forTool(AnnotationTool.TEXT)
        _viewState.update { current ->
            current.copy(
                annotations = current.annotations.copy(
                    editingTextNote = TextNoteDraft(
                        existingAnnotationId = null,
                        pageIndex = pageIndex,
                        position = NormalizedPoint.clamped(position.x, position.y),
                        initialText = "",
                        colorArgb = style.colorArgb,
                        fontSizeRatio = style.fontSizeRatio
                    )
                )
            )
        }
    }

    private fun openEditTextNoteEditor(annotationId: String) {
        val existing = findTextNoteById(annotationId) ?: return
        pauseAutoScrollIfActive()

        _viewState.update { current ->
            current.copy(
                annotations = current.annotations.copy(
                    editingTextNote = TextNoteDraft(
                        existingAnnotationId = existing.id,
                        pageIndex = existing.pageIndex,
                        position = existing.position,
                        initialText = existing.text,
                        colorArgb = existing.colorArgb,
                        fontSizeRatio = existing.fontSizeRatio
                    )
                )
            )
        }
    }

    private fun dismissTextNoteEditor() {
        _viewState.update { current ->
            current.copy(
                annotations = current.annotations.copy(editingTextNote = null)
            )
        }
    }

    private fun confirmTextNote(text: String, colorArgb: Int, fontSizeRatio: Float) {
        val draft = _viewState.value.annotations.editingTextNote ?: return
        val cleanText = PdfAnnotation.TextNote.sanitizeTextOrNull(text)

        if (cleanText == null) {
            if (draft.existingAnnotationId == null) {
                // Blank creation never creates a ghost element (RF-11, CA-08)
                dismissTextNoteEditor()
            } else {
                // Editing existing note with blank text preserves the note and guides user to Delete
                viewModelScope.launch {
                    _sideEffects.send(
                        ReaderSideEffect.ShowToast("Digite um texto ou use Excluir para remover a nota.")
                    )
                }
            }
            return
        }

        finishEraseGesture()

        val safeFontSize = AnnotationConstraints.sanitizeFontSizeRatio(fontSizeRatio)
        val updatedPrefs = _viewState.value.annotations.toolPreferences
            .withColor(AnnotationTool.TEXT, colorArgb)
            .withFontSize(AnnotationTool.TEXT, safeFontSize)

        val existingId = draft.existingAnnotationId
        if (existingId == null) {
            val docId = resolveActiveAnnotationDocumentId() ?: return
            if (!isValidPageIndex(draft.pageIndex)) return

            val now = clock()
            val note = PdfAnnotation.TextNote(
                id = idGenerator(),
                documentId = docId,
                pageIndex = draft.pageIndex,
                position = NormalizedPoint.clamped(draft.position.x, draft.position.y),
                text = cleanText,
                colorArgb = colorArgb,
                fontSizeRatio = safeFontSize,
                zOrder = nextZOrderForPage(_viewState.value.annotations.annotationsByPage, draft.pageIndex),
                createdAt = now,
                updatedAt = now
            )

            annotationHistory.record(AnnotationCommand.Add(note))
            _viewState.update { current ->
                current.copy(
                    annotations = current.annotations.copy(
                        toolPreferences = updatedPrefs,
                        annotationsByPage = upsertInMap(current.annotations.annotationsByPage, note),
                        editingTextNote = null,
                        canUndo = annotationHistory.canUndo,
                        canRedo = annotationHistory.canRedo
                    )
                )
            }
            enqueueAnnotationPersistence { repo ->
                repo.upsertAnnotation(note)
                repo.saveToolPreferences(updatedPrefs)
            }
        } else {
            val existing = findTextNoteById(existingId)
            if (existing == null) {
                dismissTextNoteEditor()
                return
            }

            val unchanged = existing.text == cleanText &&
                existing.colorArgb == colorArgb &&
                existing.fontSizeRatio == safeFontSize
            if (unchanged) {
                dismissTextNoteEditor()
                return
            }

            val now = maxOf(clock(), existing.createdAt)
            val updated = existing.copy(
                text = cleanText,
                colorArgb = colorArgb,
                fontSizeRatio = safeFontSize,
                updatedAt = now
            )

            annotationHistory.record(AnnotationCommand.Update(before = existing, after = updated))
            _viewState.update { current ->
                current.copy(
                    annotations = current.annotations.copy(
                        toolPreferences = updatedPrefs,
                        annotationsByPage = upsertInMap(current.annotations.annotationsByPage, updated),
                        editingTextNote = null,
                        canUndo = annotationHistory.canUndo,
                        canRedo = annotationHistory.canRedo
                    )
                )
            }
            enqueueAnnotationPersistence { repo ->
                repo.upsertAnnotation(updated)
                repo.saveToolPreferences(updatedPrefs)
            }
        }
    }

    private fun deleteTextNote(annotationId: String) {
        finishEraseGesture()
        val existing = findTextNoteById(annotationId)
        if (existing == null) {
            if (_viewState.value.annotations.editingTextNote?.existingAnnotationId == annotationId) {
                dismissTextNoteEditor()
            }
            return
        }

        annotationHistory.record(AnnotationCommand.Remove(listOf(existing)))
        _viewState.update { current ->
            val clearDraft = current.annotations.editingTextNote?.existingAnnotationId == annotationId
            current.copy(
                annotations = current.annotations.copy(
                    annotationsByPage = removeIdsFromMap(current.annotations.annotationsByPage, setOf(existing.id)),
                    editingTextNote = if (clearDraft) null else current.annotations.editingTextNote,
                    canUndo = annotationHistory.canUndo,
                    canRedo = annotationHistory.canRedo
                )
            )
        }
        enqueueAnnotationPersistence { repo ->
            repo.deleteAnnotations(listOf(existing.id))
        }
    }

    private fun moveTextNote(annotationId: String, newPosition: NormalizedPoint) {
        pauseAutoScrollIfActive()
        finishEraseGesture()

        val existing = findTextNoteById(annotationId) ?: return
        val clampedPos = NormalizedPoint.clamped(newPosition.x, newPosition.y)
        if (existing.position.x == clampedPos.x && existing.position.y == clampedPos.y) return

        val now = maxOf(clock(), existing.createdAt)
        val updated = existing.copy(position = clampedPos, updatedAt = now)

        annotationHistory.record(AnnotationCommand.Update(before = existing, after = updated))
        _viewState.update { current ->
            val currentDraft = current.annotations.editingTextNote
            val updatedDraft = if (currentDraft?.existingAnnotationId == annotationId) {
                currentDraft.copy(position = clampedPos)
            } else {
                currentDraft
            }
            current.copy(
                annotations = current.annotations.copy(
                    annotationsByPage = upsertInMap(current.annotations.annotationsByPage, updated),
                    editingTextNote = updatedDraft,
                    canUndo = annotationHistory.canUndo,
                    canRedo = annotationHistory.canRedo
                )
            )
        }
        enqueueAnnotationPersistence { repo ->
            repo.upsertAnnotation(updated)
        }
    }

    private fun undoAnnotation() {
        finishEraseGesture()
        val effect = annotationHistory.undoEffect() ?: return
        applyHistoryEffect(effect)
    }

    private fun redoAnnotation() {
        finishEraseGesture()
        val effect = annotationHistory.redoEffect() ?: return
        applyHistoryEffect(effect)
    }

    private fun applyHistoryEffect(effect: com.madruga665.pdfreader.core.annotations.AnnotationHistoryEffect) {
        val deletedIds = effect.annotationIdsToDelete.toSet()
        _viewState.update { current ->
            val editingId = current.annotations.editingTextNote?.existingAnnotationId
            current.copy(
                annotations = current.annotations.copy(
                    annotationsByPage = effect.applyTo(current.annotations.annotationsByPage),
                    editingTextNote = if (editingId != null && editingId in deletedIds) null else current.annotations.editingTextNote,
                    canUndo = annotationHistory.canUndo,
                    canRedo = annotationHistory.canRedo
                )
            )
        }
        enqueueAnnotationPersistence { repo ->
            if (effect.annotationsToUpsert.isNotEmpty()) {
                repo.upsertAnnotations(effect.annotationsToUpsert)
            }
            if (effect.annotationIdsToDelete.isNotEmpty()) {
                repo.deleteAnnotations(effect.annotationIdsToDelete)
            }
        }
    }

    private fun requestClearCurrentPage() {
        finishEraseGesture()
        val state = _viewState.value
        val pageIndex = state.currentPageIndex
        if (!state.annotations.hasAnnotationsOnPage(pageIndex)) {
            viewModelScope.launch {
                _sideEffects.send(ReaderSideEffect.ShowToast("Não há anotações nesta página para limpar."))
            }
            return
        }
        _viewState.update { current ->
            current.copy(
                annotations = current.annotations.copy(pendingClearPageIndex = pageIndex)
            )
        }
    }

    private fun dismissClearCurrentPage() {
        _viewState.update { current ->
            current.copy(
                annotations = current.annotations.copy(pendingClearPageIndex = null)
            )
        }
    }

    private fun confirmClearCurrentPage() {
        val state = _viewState.value
        val pageIndex = state.annotations.pendingClearPageIndex ?: return
        val pageAnnotations = state.annotations.annotationsByPage[pageIndex].orEmpty()

        if (pageAnnotations.isEmpty()) {
            dismissClearCurrentPage()
            return
        }

        annotationHistory.record(AnnotationCommand.Remove(pageAnnotations))
        _viewState.update { current ->
            val updatedMap = current.annotations.annotationsByPage - pageIndex
            val clearDraft = current.annotations.editingTextNote?.pageIndex == pageIndex
            current.copy(
                annotations = current.annotations.copy(
                    annotationsByPage = updatedMap,
                    pendingClearPageIndex = null,
                    editingTextNote = if (clearDraft) null else current.annotations.editingTextNote,
                    canUndo = annotationHistory.canUndo,
                    canRedo = annotationHistory.canRedo
                )
            )
        }

        val docId = resolveActiveAnnotationDocumentId() ?: return
        enqueueAnnotationPersistence { repo ->
            repo.deletePageAnnotations(docId, pageIndex)
        }
    }

    private fun requestExportAnnotatedPdf() {
        finishEraseGesture()
        val state = _viewState.value
        if (state.annotations.isExportingAnnotatedPdf) return
        val doc = state.document ?: return

        val hasExportable = AnnotatedPdfExportPolicy.hasExportableAnnotations(
            annotationsByPage = state.annotations.annotationsByPage,
            pageCount = state.totalPages.takeIf { it > 0 }
        )
        if (!hasExportable) {
            viewModelScope.launch {
                _sideEffects.send(ReaderSideEffect.ShowToast(AnnotatedPdfExportPolicy.NO_ANNOTATIONS_MESSAGE))
            }
            return
        }

        val suggestedFileName = AnnotatedPdfExportPolicy.suggestedFileName(
            doc.fileName.ifBlank { doc.uri.lastPathSegment }
        )
        viewModelScope.launch {
            _sideEffects.send(ReaderSideEffect.LaunchAnnotatedPdfExportPicker(suggestedFileName))
        }
    }

    private fun exportAnnotatedPdfToUri(targetUri: Uri) {
        finishEraseGesture()
        val state = _viewState.value
        if (state.annotations.isExportingAnnotatedPdf) return
        val doc = state.document ?: return

        val hasExportable = AnnotatedPdfExportPolicy.hasExportableAnnotations(
            annotationsByPage = state.annotations.annotationsByPage,
            pageCount = state.totalPages.takeIf { it > 0 }
        )
        if (!hasExportable) {
            viewModelScope.launch {
                _sideEffects.send(ReaderSideEffect.ShowToast(AnnotatedPdfExportPolicy.NO_ANNOTATIONS_MESSAGE))
            }
            return
        }

        val exporter = annotatedPdfExporter
        if (exporter == null) {
            viewModelScope.launch {
                _sideEffects.send(ReaderSideEffect.ShowToast("Exportação de PDF anotado indisponível no momento."))
            }
            return
        }

        val request = AnnotatedPdfExportRequest(
            sourceDocumentUri = doc.uri.toString(),
            targetUri = targetUri.toString(),
            annotationsByPage = state.annotations.annotationsByPage
        )

        val generation = exportGeneration.incrementAndGet()
        val job = viewModelScope.launch {
            _viewState.update { current ->
                current.copy(
                    annotations = current.annotations.copy(
                        isExportingAnnotatedPdf = true,
                        exportProgressFraction = 0.0f
                    )
                )
            }

            try {
                val result = try {
                    exporter.exportAnnotatedPdf(request) { fraction ->
                        if (exportGeneration.get() == generation) {
                            val safeFraction = if (fraction.isFinite()) fraction.coerceIn(0.0f, 1.0f) else 0.0f
                            _viewState.update { current ->
                                current.copy(
                                    annotations = current.annotations.copy(exportProgressFraction = safeFraction)
                                )
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Result.failure(e)
                }

                currentCoroutineContext().ensureActive()

                result.fold(
                    onSuccess = { exportResult ->
                        val count = exportResult.renderedAnnotationCount
                        val label = if (count == 1) "1 anotação" else "$count anotações"
                        _sideEffects.send(
                            ReaderSideEffect.ShowToast("PDF anotado exportado com sucesso ($label).")
                        )
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        val reason = error.message?.takeIf { it.isNotBlank() }
                        val message = if (reason != null) {
                            "Não foi possível exportar o PDF anotado: $reason"
                        } else {
                            "Não foi possível exportar o PDF anotado."
                        }
                        _sideEffects.send(ReaderSideEffect.ShowToast(message))
                    }
                )
            } finally {
                if (exportGeneration.get() == generation) {
                    exportAnnotatedPdfJob = null
                    _viewState.update { current ->
                        current.copy(
                            annotations = current.annotations.copy(
                                isExportingAnnotatedPdf = false,
                                exportProgressFraction = 0.0f
                            )
                        )
                    }
                }
            }
        }
        if (exportGeneration.get() == generation && job.isActive) {
            exportAnnotatedPdfJob = job
        }
    }

    private fun enqueueAnnotationPersistence(operation: suspend (AnnotationRepository) -> Unit) {
        val repo = annotationRepository ?: return
        annotationPersistenceQueue.trySend {
            operation(repo)
        }
    }

    private suspend fun awaitAnnotationPersistenceBarrier() {
        val workerJob = annotationPersistenceJob ?: return
        if (!workerJob.isActive) return
        val barrier = CompletableDeferred<Unit>()
        val completionHandle = workerJob.invokeOnCompletion {
            barrier.complete(Unit)
        }
        try {
            if (annotationPersistenceQueue.trySend { barrier.complete(Unit) }.isSuccess) {
                barrier.await()
            }
        } finally {
            completionHandle.dispose()
        }
    }

    private fun resolveActiveAnnotationDocumentId(): String? {
        val state = _viewState.value
        val activeId = state.activeDocumentId?.takeIf { it.isNotBlank() }
        if (activeId != null) return activeId
        return state.document?.uri?.toString()?.takeIf { it.isNotBlank() }
    }

    private fun isValidPageIndex(pageIndex: Int): Boolean {
        if (pageIndex < 0) return false
        val totalPages = _viewState.value.totalPages
        return totalPages <= 0 || pageIndex < totalPages
    }

    private fun findTextNoteById(annotationId: String): PdfAnnotation.TextNote? {
        for (pageList in _viewState.value.annotations.annotationsByPage.values) {
            for (annotation in pageList) {
                if (annotation.id == annotationId && annotation is PdfAnnotation.TextNote) {
                    return annotation
                }
            }
        }
        return null
    }

    private fun nextZOrderForPage(
        annotationsByPage: Map<Int, List<PdfAnnotation>>,
        pageIndex: Int
    ): Int {
        val currentMax = annotationsByPage[pageIndex]?.maxOfOrNull { it.zOrder } ?: -1
        return currentMax + 1
    }

    private fun normalizeAnnotationsByPage(
        raw: Map<Int, List<PdfAnnotation>>
    ): Map<Int, List<PdfAnnotation>> {
        if (raw.isEmpty()) return emptyMap()
        val result = LinkedHashMap<Int, List<PdfAnnotation>>(raw.size)
        raw.entries
            .sortedBy { it.key }
            .forEach { (pageIndex, list) ->
                if (pageIndex >= 0 && list.isNotEmpty()) {
                    result[pageIndex] = list.sortedWith(ANNOTATION_COMPARATOR)
                }
            }
        return result
    }

    private fun upsertInMap(
        annotationsByPage: Map<Int, List<PdfAnnotation>>,
        annotation: PdfAnnotation
    ): Map<Int, List<PdfAnnotation>> {
        val result = LinkedHashMap<Int, List<PdfAnnotation>>(annotationsByPage.size + 1)
        for ((page, list) in annotationsByPage) {
            val withoutSameId = list.filterNot { it.id == annotation.id }
            if (withoutSameId.isNotEmpty()) {
                result[page] = withoutSameId
            }
        }
        val targetList = (result[annotation.pageIndex].orEmpty() + annotation)
            .sortedWith(ANNOTATION_COMPARATOR)
        result[annotation.pageIndex] = targetList
        return result
    }

    private fun removeIdsFromMap(
        annotationsByPage: Map<Int, List<PdfAnnotation>>,
        idsToRemove: Set<String>
    ): Map<Int, List<PdfAnnotation>> {
        if (idsToRemove.isEmpty() || annotationsByPage.isEmpty()) return annotationsByPage
        val result = LinkedHashMap<Int, List<PdfAnnotation>>(annotationsByPage.size)
        for ((page, list) in annotationsByPage) {
            val remaining = list.filterNot { it.id in idsToRemove }
            if (remaining.isNotEmpty()) {
                result[page] = remaining
            }
        }
        return result
    }

    private suspend inline fun runCatchingNonCancellable(block: () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Keep UI responsive and resilient if storage fails transiently (RNF-06)
        }
    }

    private fun requestRelinkCurrentDocument() {
        val docId = _viewState.value.unavailableDocumentId ?: return
        viewModelScope.launch {
            _sideEffects.send(ReaderSideEffect.LaunchRelinkPdfPicker(docId))
        }
    }

    private fun setSpeed(speedPxPerSec: Float) {
        manualSpeedRevision++
        switchToManualIfMusical()
        autoScrollEngine.setVelocity(speedPxPerSec)
        persistSpeed(speedPxPerSec)
    }

    private fun selectPreset(preset: SpeedPreset) {
        manualSpeedRevision++
        switchToManualIfMusical()
        autoScrollEngine.setPreset(preset)
        if (preset != SpeedPreset.CUSTOM) {
            persistSpeed(preset.speedPxPerSec)
        }
    }

    private fun persistSpeed(speedPxPerSec: Float) {
        viewModelScope.launch {
            val clampedSpeed = PdfDocumentRecord.sanitizeSpeed(speedPxPerSec)
            sessionStore.setGlobalDefaultSpeed(clampedSpeed)
            val state = _viewState.value
            val doc = state.document ?: return@launch
            val docId = state.activeDocumentId
            if (sessionStore is PdfDocumentStore && !docId.isNullOrBlank()) {
                sessionStore.updateReadingProgress(
                    documentId = docId,
                    currentPageIndex = state.currentPageIndex,
                    normalizedScrollRatio = state.scrollProgressRatio,
                    zoomScale = state.zoomScale,
                    preferredSpeedPxPerSec = clampedSpeed
                )
            } else {
                val session = ReadingSession(
                    documentId = docId.orEmpty(),
                    documentUri = doc.uri.toString(),
                    currentPageIndex = state.currentPageIndex,
                    normalizedScrollRatio = state.scrollProgressRatio,
                    zoomScale = state.zoomScale,
                    preferredSpeedPxPerSec = clampedSpeed,
                    fileName = doc.fileName
                )
                sessionStore.saveSession(session)
            }
        }
    }

    private fun onScrollProgressChanged(offsetFraction: Float) {
        val clamped = offsetFraction.coerceIn(0.0f, 1.0f)
        _viewState.update { it.copy(scrollProgressRatio = clamped) }
        saveCurrentProgress()
    }

    private fun onPageChanged(pageIndex: Int) {
        val maxIndex = (_viewState.value.totalPages - 1).coerceAtLeast(0)
        val safePage = if (_viewState.value.totalPages > 0) {
            pageIndex.coerceIn(0, maxIndex)
        } else {
            pageIndex.coerceAtLeast(0)
        }
        _viewState.update { it.copy(currentPageIndex = safePage) }
        saveCurrentProgress()
    }

    private fun onEndOfDocumentReached() {
        if (_viewState.value.isAutoScrolling) {
            suppressOverlayRevealOnAutoScrollPause.set(false)
            autoScrollEngine.pause()
            viewModelScope.launch {
                _sideEffects.send(ReaderSideEffect.ReachedEndOfDocument)
            }
        }
    }

    private fun setZoomScale(scale: Float) {
        _viewState.update { it.copy(zoomScale = scale.coerceIn(0.5f, 4.0f)) }
        saveCurrentProgress()
        recalculateMusicSpeed()
    }

    private suspend fun loadMusicConfigSafely(documentId: String?): PdfMusicConfig? {
        val repo = musicConfigRepository ?: return null
        if (documentId.isNullOrBlank()) return null
        return try {
            repo.get(documentId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun updateMusicState(transform: (ReaderMusicConfigState) -> ReaderMusicConfigState) {
        _viewState.update { it.copy(musicConfig = transform(it.musicConfig)) }
    }

    private fun currentScrollableDistance(): Double? {
        val geometry = _viewState.value.musicConfig.geometry ?: return null
        if (!geometry.isMeasured) return null
        return ScrollableDistanceCalculator.scrollableDistancePx(geometry)
    }

    private fun recalculateMusicSpeed() {
        val state = _viewState.value
        val config = state.musicConfig.savedConfig
        val distance = currentScrollableDistance()
        val result: MusicScrollResult? =
            if (config == null || config.activeMode == MusicScrollMode.MANUAL || distance == null) {
                null
            } else {
                MusicScrollCalculator.compute(config, config.activeMode, state.totalPages, distance)
            }
        updateMusicState { it.copy(appliedResult = result) }
        result?.appliedSpeedPxPerSec?.let(autoScrollEngine::setComputedVelocity)
    }

    private fun refreshMusicPreview() {
        val state = _viewState.value
        val music = state.musicConfig
        val distance = currentScrollableDistance()
        val config = MusicConfigValidator.toConfig(
            draft = music.draft,
            documentId = state.activeDocumentId?.takeIf { it.isNotBlank() } ?: PREVIEW_DOCUMENT_ID,
            existing = music.savedConfig,
            nowMillis = clock().coerceAtLeast(1L)
        )
        val preview = if (config == null || distance == null) {
            null
        } else {
            MusicScrollCalculator.compute(config, music.draft.selectedMode, state.totalPages, distance)
        }
        updateMusicState { it.copy(preview = preview) }
    }

    private fun onViewportGeometryChanged(widthPx: Float, heightPx: Float, pageSpacingPx: Float) {
        val ratios = _viewState.value.document?.pageAspectRatios.orEmpty()
        val geometry = ScrollGeometry(widthPx, heightPx, pageSpacingPx, ratios)
        if (geometry == _viewState.value.musicConfig.geometry) return
        updateMusicState { it.copy(geometry = geometry) }
        recalculateMusicSpeed()
        if (_viewState.value.musicConfig.isSheetOpen) refreshMusicPreview()
    }

    private fun openMusicConfig() {
        if (_viewState.value.document == null) return
        updateMusicState {
            it.copy(
                isSheetOpen = true,
                draft = draftFrom(it.savedConfig),
                fieldErrors = emptyMap(),
                tapTempo = TapTempoState()
            )
        }
        refreshMusicPreview()
    }

    private fun dismissMusicConfig() {
        updateMusicState {
            it.copy(isSheetOpen = false, fieldErrors = emptyMap(), preview = null, tapTempo = TapTempoState())
        }
    }

    private fun updateMusicConfigDraft(draft: MusicConfigDraft) {
        updateMusicState { it.copy(draft = draft, fieldErrors = MusicConfigValidator.validate(draft)) }
        refreshMusicPreview()
    }

    private fun tapTempo() {
        val tapState = TapTempoCalculator.tap(_viewState.value.musicConfig.tapTempo, clock())
        updateMusicState { music ->
            val draft = tapState.bpm?.let { music.draft.copy(bpmText = it.toString()) } ?: music.draft
            music.copy(
                tapTempo = tapState,
                draft = draft,
                fieldErrors = if (tapState.bpm != null) MusicConfigValidator.validate(draft) else music.fieldErrors
            )
        }
        refreshMusicPreview()
    }

    private fun saveMusicConfig() {
        val state = _viewState.value
        val docId = state.activeDocumentId?.takeIf { it.isNotBlank() } ?: return
        val draft = state.musicConfig.draft
        val errors = MusicConfigValidator.validate(draft)
        if (errors.isNotEmpty()) {
            updateMusicState { it.copy(fieldErrors = errors) }
            return
        }
        val config = MusicConfigValidator.toConfig(draft, docId, state.musicConfig.savedConfig, clock()) ?: return
        updateMusicState {
            it.copy(
                savedConfig = config,
                isSheetOpen = false,
                fieldErrors = emptyMap(),
                preview = null,
                tapTempo = TapTempoState()
            )
        }
        recalculateMusicSpeed()
        persistMusicChange(ReaderSideEffect.MusicConfigSaved) { it.upsert(config) }
    }

    private fun reactivateMusicMode(mode: MusicScrollMode) {
        val config = _viewState.value.musicConfig.savedConfig ?: return
        val hasParameters = when (mode) {
            MusicScrollMode.BPM -> config.hasBpmParameters
            MusicScrollMode.DURATION -> config.hasDurationParameters
            MusicScrollMode.MANUAL -> false
        }
        if (!hasParameters) return
        val now = clock()
        updateMusicState {
            it.copy(
                savedConfig = config.copy(activeMode = mode, updatedAt = now),
                isSheetOpen = false,
                preview = null,
                tapTempo = TapTempoState()
            )
        }
        recalculateMusicSpeed()
        persistMusicChange(null) { it.setActiveMode(config.documentId, mode, now) }
    }

    private fun clearMusicConfig() {
        val state = _viewState.value
        val config = state.musicConfig.savedConfig
        updateMusicState { ReaderMusicConfigState(geometry = it.geometry) }
        val generation = openDocumentGeneration.get()
        val docId = state.activeDocumentId
        val revision = manualSpeedRevision
        viewModelScope.launch {
            val fallback = state.documentSavedSpeedPxPerSec
                ?: sessionStore.getGlobalDefaultSpeed().firstOrNull()
                ?: SpeedPreset.MEDIUM.speedPxPerSec
            val current = _viewState.value
            if (openDocumentGeneration.get() != generation) return@launch
            if (current.activeDocumentId != docId) return@launch
            if (current.musicConfig.savedConfig != null) return@launch
            if (manualSpeedRevision != revision) return@launch
            autoScrollEngine.setVelocity(fallback)
        }
        if (config != null) {
            persistMusicChange(
                ReaderSideEffect.MusicConfigCleared,
                errorMessage = "Não foi possível limpar a configuração musical."
            ) { it.delete(config.documentId) }
        }
    }

    private fun switchToManualIfMusical() {
        val config = _viewState.value.musicConfig.savedConfig ?: return
        if (config.activeMode == MusicScrollMode.MANUAL) return
        val now = clock()
        updateMusicState { it.copy(savedConfig = config.copy(activeMode = MusicScrollMode.MANUAL, updatedAt = now), appliedResult = null) }
        persistMusicChange(null) { it.setActiveMode(config.documentId, MusicScrollMode.MANUAL, now) }
    }

    private fun persistMusicChange(
        successEffect: ReaderSideEffect?,
        errorMessage: String = "Não foi possível salvar a configuração musical.",
        operation: suspend (MusicConfigRepository) -> Unit
    ) {
        val repo = musicConfigRepository ?: return
        val previous = musicPersistJob
        musicPersistJob = viewModelScope.launch {
            previous?.join()
            try {
                operation(repo)
                successEffect?.let { _sideEffects.send(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _sideEffects.send(ReaderSideEffect.ShowToast(errorMessage))
            }
        }
    }

    private fun draftFrom(config: PdfMusicConfig?): MusicConfigDraft {
        if (config == null) return MusicConfigDraft()
        val selectedMode = when {
            config.activeMode != MusicScrollMode.MANUAL -> config.activeMode
            config.hasBpmParameters -> MusicScrollMode.BPM
            config.hasDurationParameters -> MusicScrollMode.DURATION
            else -> MusicScrollMode.BPM
        }
        val defaults = MusicConfigDraft()
        return MusicConfigDraft(
            selectedMode = selectedMode,
            bpmText = config.bpm?.let(MusicConfigFormatter::formatNumber).orEmpty(),
            beatsPerBarText = config.beatsPerBar?.let(MusicConfigFormatter::formatNumber) ?: defaults.beatsPerBarText,
            timeSignatureLabel = if (config.beatsPerBar == null) defaults.timeSignatureLabel else config.timeSignatureLabel,
            measureInputMode = config.measureInputMode ?: MeasureInputMode.TOTAL_BARS,
            totalBarsText = config.totalBars?.toString().orEmpty(),
            barsPerPageText = config.barsPerPage?.let(MusicConfigFormatter::formatNumber).orEmpty(),
            durationMinutesText = config.durationSeconds?.let { (it / 60).toString() }.orEmpty(),
            durationSecondsText = config.durationSeconds?.let { (it % 60).toString() }.orEmpty()
        )
    }

    private fun toggleOverlay() {
        _viewState.update { it.copy(isOverlayControlsVisible = !it.isOverlayControlsVisible) }
        if (_viewState.value.isOverlayControlsVisible && _viewState.value.isAutoScrolling) {
            resetAutoHideTimer()
        }
    }

    private fun resetAutoHideTimer() {
        autoHideOverlayJob?.cancel()
        autoHideOverlayJob = viewModelScope.launch {
            delay(2500)
            if (_viewState.value.isAutoScrolling) {
                _viewState.update { it.copy(isOverlayControlsVisible = false) }
            }
        }
    }

    private fun saveCurrentProgress() {
        val state = _viewState.value
        val doc = state.document ?: return
        val docUri = doc.uri.toString()
        val docId = state.activeDocumentId
        viewModelScope.launch {
            if (sessionStore is PdfDocumentStore && !docId.isNullOrBlank()) {
                sessionStore.updateReadingProgress(
                    documentId = docId,
                    currentPageIndex = state.currentPageIndex,
                    normalizedScrollRatio = state.scrollProgressRatio,
                    zoomScale = state.zoomScale,
                    preferredSpeedPxPerSec = state.currentSpeedPxPerSec.coerceIn(10f, 500f)
                )
            } else {
                val session = ReadingSession(
                    documentId = docId.orEmpty(),
                    documentUri = docUri,
                    currentPageIndex = state.currentPageIndex,
                    normalizedScrollRatio = state.scrollProgressRatio,
                    zoomScale = state.zoomScale,
                    preferredSpeedPxPerSec = state.currentSpeedPxPerSec.coerceIn(10f, 500f),
                    fileName = doc.fileName
                )
                sessionStore.saveSession(session)
                recentsRepository?.recordDocumentAccess(
                    RecentDocument(
                        id = docId.orEmpty(),
                        uri = docUri,
                        fileName = doc.fileName.ifBlank { doc.uri.lastPathSegment ?: PdfDocumentRecord.DEFAULT_FILE_NAME },
                        pageCount = doc.pageCount.coerceAtLeast(1),
                        lastReadPageIndex = state.currentPageIndex.coerceIn(0, (doc.pageCount - 1).coerceAtLeast(0)),
                        progressRatio = state.scrollProgressRatio.coerceIn(0.0f, 1.0f),
                        lastAccessedTimestamp = clock()
                    )
                )
            }
        }
    }

    private fun saveCurrentSpeedAsDocumentDefault() {
        val doc = _viewState.value.document ?: return
        val docUri = doc.uri.toString()
        val speed = PdfDocumentRecord.sanitizeSpeed(_viewState.value.currentSpeedPxPerSec)
        viewModelScope.launch {
            sessionStore.saveCustomDocumentSpeed(docUri, speed)
            if (doc.fileName.isNotBlank()) {
                sessionStore.saveDocumentFileName(docUri, doc.fileName)
            }
            _viewState.update { it.copy(documentSavedSpeedPxPerSec = speed) }
            _sideEffects.send(ReaderSideEffect.SpeedSavedForDocument(speed))
        }
    }

    private fun resetDocumentSpeedToDefault() {
        val docUri = _viewState.value.document?.uri?.toString() ?: return
        switchToManualIfMusical()
        viewModelScope.launch {
            sessionStore.clearCustomDocumentSpeed(docUri)
            val globalDefault = sessionStore.getGlobalDefaultSpeed().firstOrNull()
                ?: SpeedPreset.MEDIUM.speedPxPerSec
            autoScrollEngine.setVelocity(globalDefault)
            _viewState.update {
                it.copy(
                    documentSavedSpeedPxPerSec = null,
                    currentSpeedPxPerSec = globalDefault
                )
            }
            _sideEffects.send(ReaderSideEffect.SpeedResetToDefault)
        }
    }

    override fun onCleared() {
        super.onCleared()
        openDocumentGeneration.incrementAndGet()
        openDocumentJob?.cancel()
        openDocumentJob = null
        exportGeneration.incrementAndGet()
        exportAnnotatedPdfJob?.cancel()
        exportAnnotatedPdfJob = null
        annotationPersistenceQueue.close()
        autoScrollEngine.pause()
        repository.closeCurrentDocument()
    }

    companion object {
        private const val PREVIEW_DOCUMENT_ID = "preview"
        private val ANNOTATION_COMPARATOR: Comparator<PdfAnnotation> =
            compareBy<PdfAnnotation> { it.zOrder }
                .thenBy { it.createdAt }
                .thenBy { it.id }
    }
}
