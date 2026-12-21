package com.madruga665.pdfreader.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.madruga665.pdfreader.core.annotations.NormalizedPoint
import com.madruga665.pdfreader.core.annotations.ShapeKind
import com.madruga665.pdfreader.core.annotations.StrokeKind
import com.madruga665.pdfreader.core.annotations.StylusInputPolicy
import com.madruga665.pdfreader.core.engine.AutoScrollEngine
import com.madruga665.pdfreader.core.model.PdfDocument
import com.madruga665.pdfreader.core.repository.PdfDocumentRepository
import com.madruga665.pdfreader.ui.reader.ReaderAnnotationState
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
fun PdfDocumentViewport(
    document: PdfDocument,
    repository: PdfDocumentRepository,
    autoScrollEngine: AutoScrollEngine,
    isAutoScrolling: Boolean,
    initialPageIndex: Int = 0,
    initialZoomScale: Float = 1.0f,
    onPageChanged: (Int) -> Unit,
    onScrollProgressChanged: (Float) -> Unit,
    onZoomScaleChanged: (Float) -> Unit = {},
    onViewportGeometryChanged: (widthPx: Float, heightPx: Float, spacingPx: Float) -> Unit = { _, _, _ -> },
    onTap: () -> Unit,
    onEndOfDocument: () -> Unit,
    onUserTouchPause: () -> Unit = {},
    annotationState: ReaderAnnotationState = ReaderAnnotationState(),
    onAnnotationInteractionStart: () -> Unit = {},
    onCommitStroke: (pageIndex: Int, kind: StrokeKind, points: List<NormalizedPoint>) -> Unit = { _, _, _ -> },
    onCommitShape: (pageIndex: Int, kind: ShapeKind, start: NormalizedPoint, end: NormalizedPoint) -> Unit = { _, _, _, _ -> },
    onEraseAt: (pageIndex: Int, previousPoint: NormalizedPoint?, currentPoint: NormalizedPoint, pageAspectRatio: Float) -> Unit = { _, _, _, _ -> },
    onFinishEraseGesture: () -> Unit = {},
    onCancelEraseGesture: () -> Unit = {},
    onCreateTextNote: (pageIndex: Int, position: NormalizedPoint) -> Unit = { _, _ -> },
    onEditTextNote: (annotationId: String) -> Unit = {},
    onMoveTextNote: (annotationId: String, newPosition: NormalizedPoint) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val docKey = document.uri.toString()
    val clampedInitialPage = initialPageIndex.coerceIn(0, (document.pageCount - 1).coerceAtLeast(0))
    val listState = remember(docKey) {
        LazyListState(firstVisibleItemIndex = clampedInitialPage)
    }
    val gestureCoordinator = remember(docKey) {
        AnnotationGestureCoordinatorState()
    }
    var zoomScale by remember(docKey) {
        mutableFloatStateOf(initialZoomScale.coerceIn(0.5f, 4.0f))
    }
    var lastReportedPage by remember(docKey) {
        mutableIntStateOf(clampedInitialPage)
    }

    val latestFingerDrawingEnabled by rememberUpdatedState(annotationState.isFingerDrawingEnabled)
    val latestOnTap by rememberUpdatedState(onTap)
    val latestOnViewportGeometryChanged by rememberUpdatedState(onViewportGeometryChanged)
    val pageSpacingPx = with(LocalDensity.current) { PAGE_SPACING.toPx() }

    // Track active page index only when it actually changes after initial restoration
    val firstVisibleItemIndex by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex }
    }
    LaunchedEffect(docKey, firstVisibleItemIndex) {
        if (firstVisibleItemIndex != lastReportedPage) {
            lastReportedPage = firstVisibleItemIndex
            onPageChanged(firstVisibleItemIndex)
            if (document.pageCount > 0) {
                onScrollProgressChanged(firstVisibleItemIndex.toFloat() / document.pageCount.toFloat())
            }
        }
    }

    // Auto-scroll loop using frame-synced dispatchRawDelta.
    // Pauses automatically upon annotation interaction (RN-05, RF-05) or explicit user action.
    LaunchedEffect(isAutoScrolling, listState) {
        if (!isAutoScrolling) return@LaunchedEffect
        var lastFrameNanos = 0L
        while (isAutoScrolling) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != 0L) {
                    val deltaNanos = frameNanos - lastFrameNanos
                    val pixelsToScroll = autoScrollEngine.onFrame(deltaNanos)
                    if (pixelsToScroll > 0 && !listState.isScrollInProgress) {
                        val consumed = listState.dispatchRawDelta(pixelsToScroll)
                        val isLastPageVisible =
                            listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index == document.pageCount - 1
                        if (consumed <= 0.001f && !listState.canScrollForward && isLastPageVisible) {
                            onEndOfDocument()
                        }
                    }
                }
                lastFrameNanos = frameNanos
            }
        }
    }

    // Reactive palm-cooldown window (RN-03, CA-02): clears isInPalmCooldown after PALM_COOLDOWN_MS
    // so LazyColumn userScrollEnabled unlocks automatically without intermediate pointer events.
    LaunchedEffect(
        gestureCoordinator,
        gestureCoordinator.lastStylusUpTimeMs,
        gestureCoordinator.stylusUpEventToken,
        gestureCoordinator.isInPalmCooldown
    ) {
        if (gestureCoordinator.isInPalmCooldown) {
            val expectedToken = gestureCoordinator.stylusUpEventToken
            delay(StylusInputPolicy.PALM_COOLDOWN_MS)
            gestureCoordinator.clearPalmCooldown(expectedToken = expectedToken)
        }
    }

    val isUserScrollEnabled = !gestureCoordinator.shouldBlockViewportScroll(
        isFingerDrawingEnabled = annotationState.isFingerDrawingEnabled
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                latestOnViewportGeometryChanged(size.width.toFloat(), size.height.toFloat(), pageSpacingPx)
            }
            .pointerInput(docKey, gestureCoordinator) {
                // Track all pressed Touch pointers across the entire viewport (including margins at
                // zoom < 1.0x and 8.dp page spacers) at Initial pass before child pages consume input
                // so 1->2 finger transitions cancel active single-finger drawing immediately (RN-04).
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            syncViewportTouchPointers(
                                coordinator = gestureCoordinator,
                                changes = event.changes
                            )
                        }
                    }
                } finally {
                    gestureCoordinator.clearViewportTouchPointers()
                }
            }
            .pointerInput(docKey, gestureCoordinator) {
                detectTapGestures(
                    onTap = {
                        if (shouldToggleViewportOverlayOnTap(
                                gestureCoordinator = gestureCoordinator,
                                isFingerDrawingEnabled = latestFingerDrawingEnabled
                            )
                        ) {
                            latestOnTap()
                        }
                    }
                )
            }
            .pointerInput(docKey, gestureCoordinator) {
                // Two-finger pinch-to-zoom (and 2-finger scroll when finger-draw mode is active)
                // without interfering with single-finger scrolling or active stylus strokes (RN-01..RN-04).
                awaitEachGesture {
                    var gestureZoomChanged = false
                    do {
                        val event = awaitPointerEvent()
                        val touchChanges = event.changes.filter { it.type == PointerType.Touch }
                        val hasStylus = event.changes.any {
                            it.type == PointerType.Stylus || it.type == PointerType.Eraser
                        }

                        if (!hasStylus &&
                            !gestureCoordinator.isStylusStrokeActive &&
                            !gestureCoordinator.isInPalmCooldown &&
                            touchChanges.size >= 2
                        ) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            var handled = false

                            if (abs(zoom - 1.0f) > 0.001f) {
                                zoomScale = (zoomScale * zoom).coerceIn(0.5f, 4.0f)
                                gestureZoomChanged = true
                                handled = true
                            }

                            if (latestFingerDrawingEnabled && abs(pan.y) > 0.25f) {
                                listState.dispatchRawDelta(-pan.y / zoomScale.coerceAtLeast(0.5f))
                                handled = true
                            }

                            if (handled) {
                                touchChanges.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (gestureZoomChanged) {
                        onZoomScaleChanged(zoomScale)
                    }
                }
            }
    ) {
        LazyColumn(
            state = listState,
            userScrollEnabled = isUserScrollEnabled,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = zoomScale,
                    scaleY = zoomScale
                )
        ) {
            items(
                count = document.pageCount,
                key = { pageIndex -> "${document.uri}_page_$pageIndex" }
            ) { pageIndex ->
                val ratio = document.pageAspectRatios.getOrElse(pageIndex) { 0.75f }
                PdfPageItem(
                    pageIndex = pageIndex,
                    aspectRatio = ratio,
                    repository = repository,
                    annotations = annotationState.annotationsForPage(pageIndex),
                    selectedTool = annotationState.selectedTool,
                    toolPreferences = annotationState.toolPreferences,
                    isFingerDrawingEnabled = annotationState.isFingerDrawingEnabled,
                    gestureCoordinator = gestureCoordinator,
                    zoomScale = zoomScale,
                    onAnnotationInteractionStart = {
                        onUserTouchPause()
                        onAnnotationInteractionStart()
                    },
                    onCommitStroke = onCommitStroke,
                    onCommitShape = onCommitShape,
                    onEraseAt = onEraseAt,
                    onFinishEraseGesture = onFinishEraseGesture,
                    onCancelEraseGesture = onCancelEraseGesture,
                    onCreateTextNote = onCreateTextNote,
                    onEditTextNote = onEditTextNote,
                    onMoveTextNote = onMoveTextNote
                )
                Spacer(modifier = Modifier.height(PAGE_SPACING))
            }
        }
    }
}

private val PAGE_SPACING = 8.dp

internal fun syncViewportTouchPointers(
    coordinator: AnnotationGestureCoordinatorState,
    changes: List<PointerInputChange>
): Int {
    val pressedTouchIds = changes
        .asSequence()
        .filter { it.type == PointerType.Touch && it.pressed }
        .mapTo(HashSet()) { it.id }
    val hasStylus = changes.any {
        it.type == PointerType.Stylus || it.type == PointerType.Eraser
    }
    return if (hasStylus && pressedTouchIds.isEmpty()) {
        coordinator.clearAllTouchPointers()
    } else {
        coordinator.updateViewportActiveTouchPointers(pressedTouchIds)
    }
}

internal fun shouldToggleViewportOverlayOnTap(
    gestureCoordinator: AnnotationGestureCoordinatorState,
    isFingerDrawingEnabled: Boolean
): Boolean = !gestureCoordinator.isAnnotationGestureActive &&
    !gestureCoordinator.isStylusStrokeActive &&
    !gestureCoordinator.isInPalmCooldown &&
    !isFingerDrawingEnabled
