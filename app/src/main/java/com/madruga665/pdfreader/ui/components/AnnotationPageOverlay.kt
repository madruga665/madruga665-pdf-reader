package com.madruga665.pdfreader.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.madruga665.pdfreader.core.annotations.AnnotationConstraints
import com.madruga665.pdfreader.core.annotations.AnnotationCoordinateMapper
import com.madruga665.pdfreader.core.annotations.AnnotationGeometry
import com.madruga665.pdfreader.core.annotations.AnnotationTool
import com.madruga665.pdfreader.core.annotations.AnnotationToolPreferences
import com.madruga665.pdfreader.core.annotations.InputPointerType
import com.madruga665.pdfreader.core.annotations.NormalizedPoint
import com.madruga665.pdfreader.core.annotations.PdfAnnotation
import com.madruga665.pdfreader.core.annotations.PointerRoutingDecision
import com.madruga665.pdfreader.core.annotations.PressureStrokeCalculator
import com.madruga665.pdfreader.core.annotations.ShapeKind
import com.madruga665.pdfreader.core.annotations.StrokeKind
import com.madruga665.pdfreader.core.annotations.StylusInputPolicy
import com.madruga665.pdfreader.core.annotations.StylusInputSnapshot
import com.madruga665.pdfreader.ui.theme.NeobrutalismTheme
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Shared stylus/palm/finger gesture state that can be hoisted in the document viewport
 * so palm rejection and scroll blocking coordinate seamlessly across visible pages (RN-01..RN-04).
 */
@Stable
class AnnotationGestureCoordinatorState {
    var isStylusStrokeActive by mutableStateOf(false)
        private set

    var lastStylusUpTimeMs by mutableLongStateOf(0L)
        private set

    var isFingerGestureActive by mutableStateOf(false)
        private set

    var activeTouchPointerCount by mutableIntStateOf(0)
        private set

    val isAnnotationGestureActive: Boolean
        get() = isStylusStrokeActive || isFingerGestureActive

    fun onStylusDown() {
        isStylusStrokeActive = true
    }

    fun onStylusUp(nowMs: Long) {
        isStylusStrokeActive = false
        lastStylusUpTimeMs = nowMs
    }

    fun updateFingerGestureActive(active: Boolean) {
        isFingerGestureActive = active
    }

    fun updateActiveTouchCount(count: Int) {
        activeTouchPointerCount = count.coerceAtLeast(0)
    }

    fun millisSinceLastStylusUp(nowMs: Long): Long {
        if (lastStylusUpTimeMs <= 0L) return Long.MAX_VALUE
        return (nowMs - lastStylusUpTimeMs).coerceAtLeast(0L)
    }

    fun shouldBlockViewportScroll(
        isFingerDrawingEnabled: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean = StylusInputPolicy.shouldBlockViewportScroll(
        isFingerDrawingEnabled = isFingerDrawingEnabled,
        isStylusStrokeActive = isStylusStrokeActive,
        millisSinceLastStylusUp = millisSinceLastStylusUp(nowMs),
        activeTouchPointerCount = activeTouchPointerCount
    )
}

@Composable
fun rememberAnnotationGestureCoordinatorState(): AnnotationGestureCoordinatorState =
    remember { AnnotationGestureCoordinatorState() }

private data class LiveStrokeDraft(
    val kind: StrokeKind,
    val colorArgb: Int,
    val strokeWidthRatio: Float,
    val opacity: Float,
    val points: List<NormalizedPoint>
)

private data class LiveShapeDraft(
    val kind: ShapeKind,
    val colorArgb: Int,
    val strokeWidthRatio: Float,
    val start: NormalizedPoint,
    val end: NormalizedPoint
)

private data class DraggingTextNoteDraft(
    val annotationId: String,
    val position: NormalizedPoint
)

private data class HoverIndicatorState(
    val positionPx: Offset,
    val isEraserPreview: Boolean
)

private sealed interface ActivePageGesture {
    val pointerId: PointerId
    val isFinger: Boolean

    data class DrawingStroke(
        override val pointerId: PointerId,
        override val isFinger: Boolean,
        val kind: StrokeKind,
        val colorArgb: Int,
        val strokeWidthRatio: Float,
        val opacity: Float,
        val points: MutableList<NormalizedPoint>
    ) : ActivePageGesture

    data class DrawingShape(
        override val pointerId: PointerId,
        override val isFinger: Boolean,
        val kind: ShapeKind,
        val colorArgb: Int,
        val strokeWidthRatio: Float,
        val start: NormalizedPoint,
        var end: NormalizedPoint,
        val startPx: Offset,
        var endPx: Offset
    ) : ActivePageGesture

    data class Erasing(
        override val pointerId: PointerId,
        override val isFinger: Boolean,
        val isTemporaryEraser: Boolean,
        var lastPoint: NormalizedPoint
    ) : ActivePageGesture

    data class InteractingText(
        override val pointerId: PointerId,
        override val isFinger: Boolean,
        val existingNote: PdfAnnotation.TextNote?,
        val grabOffsetNormX: Float,
        val grabOffsetNormY: Float,
        val downPx: Offset,
        var currentPosition: NormalizedPoint,
        var isDragging: Boolean
    ) : ActivePageGesture
}

/**
 * Standalone per-page annotation overlay rendered directly inside each PDF page item.
 *
 * Uses normalized [0.0, 1.0] page coordinates with strict [clipToBounds] confinement (RN-06, RN-07),
 * routes stylus/eraser/touch events via [StylusInputPolicy] at [PointerEventPass.Initial]
 * (RN-01..RN-05, RN-08, RF-09), renders live previews and hover indicators in local state without
 * recomposing the parent list (RNF-01, RF-18), and matches [AndroidCanvasAnnotationRenderer]
 * geometry and highlighter translucency (RN-14).
 */
@Composable
fun AnnotationPageOverlay(
    pageIndex: Int,
    annotations: List<PdfAnnotation>,
    selectedTool: AnnotationTool,
    toolPreferences: AnnotationToolPreferences,
    isFingerDrawingEnabled: Boolean,
    onAnnotationInteractionStart: () -> Unit,
    onCommitStroke: (pageIndex: Int, kind: StrokeKind, points: List<NormalizedPoint>) -> Unit,
    onCommitShape: (pageIndex: Int, kind: ShapeKind, start: NormalizedPoint, end: NormalizedPoint) -> Unit,
    onEraseAt: (pageIndex: Int, previousPoint: NormalizedPoint?, currentPoint: NormalizedPoint, pageAspectRatio: Float) -> Unit,
    onFinishEraseGesture: () -> Unit,
    onCreateTextNote: (pageIndex: Int, position: NormalizedPoint) -> Unit,
    onEditTextNote: (annotationId: String) -> Unit,
    onMoveTextNote: (annotationId: String, newPosition: NormalizedPoint) -> Unit,
    modifier: Modifier = Modifier,
    coordinatorState: AnnotationGestureCoordinatorState = rememberAnnotationGestureCoordinatorState(),
    clockMs: () -> Long = { System.currentTimeMillis() }
) {
    val density = LocalDensity.current
    val neoColors = NeobrutalismTheme.colors

    val latestAnnotations by rememberUpdatedState(annotations)
    val latestSelectedTool by rememberUpdatedState(selectedTool)
    val latestToolPreferences by rememberUpdatedState(toolPreferences)
    val latestFingerEnabled by rememberUpdatedState(isFingerDrawingEnabled)
    val latestOnInteractionStart by rememberUpdatedState(onAnnotationInteractionStart)
    val latestOnCommitStroke by rememberUpdatedState(onCommitStroke)
    val latestOnCommitShape by rememberUpdatedState(onCommitShape)
    val latestOnEraseAt by rememberUpdatedState(onEraseAt)
    val latestOnFinishErase by rememberUpdatedState(onFinishEraseGesture)
    val latestOnCreateText by rememberUpdatedState(onCreateTextNote)
    val latestOnEditText by rememberUpdatedState(onEditTextNote)
    val latestOnMoveText by rememberUpdatedState(onMoveTextNote)
    val latestClockMs by rememberUpdatedState(clockMs)

    var overlaySize by remember(pageIndex) { mutableStateOf(IntSize.Zero) }
    var liveStrokeDraft by remember(pageIndex) { mutableStateOf<LiveStrokeDraft?>(null) }
    var liveShapeDraft by remember(pageIndex) { mutableStateOf<LiveShapeDraft?>(null) }
    var draggingTextDraft by remember(pageIndex) { mutableStateOf<DraggingTextNoteDraft?>(null) }
    var hoverIndicator by remember(pageIndex) { mutableStateOf<HoverIndicatorState?>(null) }

    val orderedAnnotations = remember(annotations) {
        annotations.sortedWith(ANNOTATION_RENDER_ORDER)
    }
    val canvasAnnotations = remember(orderedAnnotations) {
        orderedAnnotations.filter { it !is PdfAnnotation.TextNote }
    }
    val textNotes = remember(orderedAnnotations) {
        orderedAnnotations.filterIsInstance<PdfAnnotation.TextNote>()
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .testTag("annotation_page_overlay_$pageIndex")
            .onSizeChanged { measured -> overlaySize = measured }
            .pointerInput(pageIndex, coordinatorState) {
                var activeGesture: ActivePageGesture? = null
                val touchSlop = viewConfiguration.touchSlop

                fun currentWidthPx(): Float =
                    if (overlaySize.width > 0) overlaySize.width.toFloat() else size.width.toFloat()

                fun currentHeightPx(): Float =
                    if (overlaySize.height > 0) overlaySize.height.toFloat() else size.height.toFloat()

                fun currentAspectRatio(): Float {
                    val w = currentWidthPx()
                    val h = currentHeightPx()
                    return if (w > 0f && h > 0f) w / h else 0.75f
                }

                fun toNormalized(position: Offset, pressure: Float?): NormalizedPoint =
                    AnnotationCoordinateMapper.toNormalized(
                        pxX = position.x,
                        pxY = position.y,
                        pageWidthPx = currentWidthPx(),
                        pageHeightPx = currentHeightPx(),
                        pressure = pressure
                    )

                fun clearVisualDrafts() {
                    liveStrokeDraft = null
                    liveShapeDraft = null
                    draggingTextDraft = null
                }

                fun cancelActiveGesture(wasErasingNeedsFinish: Boolean = true) {
                    val gesture = activeGesture ?: return
                    if (gesture is ActivePageGesture.Erasing && wasErasingNeedsFinish) {
                        latestOnFinishErase()
                    }
                    if (gesture.isFinger) {
                        coordinatorState.updateFingerGestureActive(false)
                    } else {
                        coordinatorState.onStylusUp(latestClockMs())
                    }
                    activeGesture = null
                    clearVisualDrafts()
                }

                fun commitActiveGesture() {
                    val gesture = activeGesture ?: return
                    when (gesture) {
                        is ActivePageGesture.DrawingStroke -> {
                            if (gesture.points.isNotEmpty()) {
                                latestOnCommitStroke(pageIndex, gesture.kind, gesture.points.toList())
                            }
                        }

                        is ActivePageGesture.DrawingShape -> {
                            val dragDist = hypot(
                                (gesture.endPx.x - gesture.startPx.x).toDouble(),
                                (gesture.endPx.y - gesture.startPx.y).toDouble()
                            ).toFloat()
                            if (dragDist >= MIN_SHAPE_DRAG_PX) {
                                latestOnCommitShape(pageIndex, gesture.kind, gesture.start, gesture.end)
                            }
                        }

                        is ActivePageGesture.Erasing -> {
                            latestOnFinishErase()
                        }

                        is ActivePageGesture.InteractingText -> {
                            val existing = gesture.existingNote
                            if (existing != null) {
                                if (gesture.isDragging) {
                                    latestOnMoveText(existing.id, gesture.currentPosition)
                                } else {
                                    latestOnEditText(existing.id)
                                }
                            } else {
                                latestOnCreateText(pageIndex, gesture.currentPosition)
                            }
                        }
                    }

                    if (gesture.isFinger) {
                        coordinatorState.updateFingerGestureActive(false)
                    } else {
                        coordinatorState.onStylusUp(latestClockMs())
                    }
                    activeGesture = null
                    clearVisualDrafts()
                }

                fun startGesture(
                    pointerId: PointerId,
                    isFinger: Boolean,
                    effectiveTool: AnnotationTool,
                    isTemporaryEraser: Boolean,
                    position: Offset,
                    pressure: Float?
                ) {
                    latestOnInteractionStart()
                    if (isFinger) {
                        coordinatorState.updateFingerGestureActive(true)
                    } else {
                        coordinatorState.onStylusDown()
                    }

                    val normPoint = toNormalized(position, pressure)
                    val style = latestToolPreferences.forTool(effectiveTool)

                    activeGesture = when (effectiveTool) {
                        AnnotationTool.PEN -> {
                            val pts = mutableListOf(normPoint)
                            liveStrokeDraft = LiveStrokeDraft(
                                kind = StrokeKind.PEN,
                                colorArgb = style.colorArgb,
                                strokeWidthRatio = style.strokeWidthRatio,
                                opacity = AnnotationConstraints.PEN_DEFAULT_OPACITY,
                                points = pts.toList()
                            )
                            ActivePageGesture.DrawingStroke(
                                pointerId = pointerId,
                                isFinger = isFinger,
                                kind = StrokeKind.PEN,
                                colorArgb = style.colorArgb,
                                strokeWidthRatio = style.strokeWidthRatio,
                                opacity = AnnotationConstraints.PEN_DEFAULT_OPACITY,
                                points = pts
                            )
                        }

                        AnnotationTool.HIGHLIGHTER -> {
                            val pts = mutableListOf(normPoint.copy(pressure = null))
                            liveStrokeDraft = LiveStrokeDraft(
                                kind = StrokeKind.HIGHLIGHTER,
                                colorArgb = style.colorArgb,
                                strokeWidthRatio = style.strokeWidthRatio,
                                opacity = AnnotationConstraints.HIGHLIGHTER_DEFAULT_OPACITY,
                                points = pts.toList()
                            )
                            ActivePageGesture.DrawingStroke(
                                pointerId = pointerId,
                                isFinger = isFinger,
                                kind = StrokeKind.HIGHLIGHTER,
                                colorArgb = style.colorArgb,
                                strokeWidthRatio = style.strokeWidthRatio,
                                opacity = AnnotationConstraints.HIGHLIGHTER_DEFAULT_OPACITY,
                                points = pts
                            )
                        }

                        AnnotationTool.LINE,
                        AnnotationTool.ARROW,
                        AnnotationTool.RECTANGLE,
                        AnnotationTool.ELLIPSE -> {
                            val shapeKind = effectiveTool.toShapeKindOrNull() ?: ShapeKind.LINE
                            val cleanNorm = normPoint.copy(pressure = null)
                            liveShapeDraft = LiveShapeDraft(
                                kind = shapeKind,
                                colorArgb = style.colorArgb,
                                strokeWidthRatio = style.strokeWidthRatio,
                                start = cleanNorm,
                                end = cleanNorm
                            )
                            ActivePageGesture.DrawingShape(
                                pointerId = pointerId,
                                isFinger = isFinger,
                                kind = shapeKind,
                                colorArgb = style.colorArgb,
                                strokeWidthRatio = style.strokeWidthRatio,
                                start = cleanNorm,
                                end = cleanNorm,
                                startPx = position,
                                endPx = position
                            )
                        }

                        AnnotationTool.ERASER -> {
                            val cleanNorm = normPoint.copy(pressure = null)
                            latestOnEraseAt(pageIndex, null, cleanNorm, currentAspectRatio())
                            ActivePageGesture.Erasing(
                                pointerId = pointerId,
                                isFinger = isFinger,
                                isTemporaryEraser = isTemporaryEraser,
                                lastPoint = cleanNorm
                            )
                        }

                        AnnotationTool.TEXT -> {
                            val cleanNorm = normPoint.copy(pressure = null)
                            val hitNote = findTopmostTextNoteAt(
                                annotations = latestAnnotations,
                                point = cleanNorm,
                                pageAspectRatio = currentAspectRatio()
                            )
                            ActivePageGesture.InteractingText(
                                pointerId = pointerId,
                                isFinger = isFinger,
                                existingNote = hitNote,
                                grabOffsetNormX = if (hitNote != null) cleanNorm.x - hitNote.position.x else 0f,
                                grabOffsetNormY = if (hitNote != null) cleanNorm.y - hitNote.position.y else 0f,
                                downPx = position,
                                currentPosition = hitNote?.position ?: cleanNorm,
                                isDragging = false
                            )
                        }
                    }
                }

                fun updateActiveGesture(position: Offset, pressure: Float?) {
                    val gesture = activeGesture ?: return
                    when (gesture) {
                        is ActivePageGesture.DrawingStroke -> {
                            val nextPoint = toNormalized(
                                position = position,
                                pressure = if (gesture.kind == StrokeKind.PEN) pressure else null
                            )
                            val last = gesture.points.lastOrNull()
                            if (last == null ||
                                abs(nextPoint.x - last.x) >= MIN_NORM_POINT_DELTA ||
                                abs(nextPoint.y - last.y) >= MIN_NORM_POINT_DELTA
                            ) {
                                gesture.points.add(nextPoint)
                                liveStrokeDraft = LiveStrokeDraft(
                                    kind = gesture.kind,
                                    colorArgb = gesture.colorArgb,
                                    strokeWidthRatio = gesture.strokeWidthRatio,
                                    opacity = gesture.opacity,
                                    points = gesture.points.toList()
                                )
                            }
                        }

                        is ActivePageGesture.DrawingShape -> {
                            val nextNorm = toNormalized(position, pressure = null)
                            gesture.end = nextNorm
                            gesture.endPx = position
                            liveShapeDraft = LiveShapeDraft(
                                kind = gesture.kind,
                                colorArgb = gesture.colorArgb,
                                strokeWidthRatio = gesture.strokeWidthRatio,
                                start = gesture.start,
                                end = nextNorm
                            )
                        }

                        is ActivePageGesture.Erasing -> {
                            val nextNorm = toNormalized(position, pressure = null)
                            latestOnEraseAt(pageIndex, gesture.lastPoint, nextNorm, currentAspectRatio())
                            gesture.lastPoint = nextNorm
                        }

                        is ActivePageGesture.InteractingText -> {
                            val existing = gesture.existingNote ?: return
                            val dist = hypot(
                                (position.x - gesture.downPx.x).toDouble(),
                                (position.y - gesture.downPx.y).toDouble()
                            ).toFloat()
                            if (!gesture.isDragging && dist >= touchSlop) {
                                gesture.isDragging = true
                            }
                            if (gesture.isDragging) {
                                val pointerNorm = toNormalized(position, pressure = null)
                                val clampedPos = NormalizedPoint.clamped(
                                    x = pointerNorm.x - gesture.grabOffsetNormX,
                                    y = pointerNorm.y - gesture.grabOffsetNormY,
                                    pressure = null
                                )
                                gesture.currentPosition = clampedPos
                                draggingTextDraft = DraggingTextNoteDraft(
                                    annotationId = existing.id,
                                    position = clampedPos
                                )
                            }
                        }
                    }
                }

                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val changes = event.changes
                        val isStylusSideButtonPressed =
                            event.buttons.isSecondaryPressed || event.buttons.isTertiaryPressed
                        val pressedTouchChanges =
                            changes.filter { it.type == PointerType.Touch && it.pressed }
                        coordinatorState.updateActiveTouchCount(pressedTouchChanges.size)

                        val stylusChange = changes.firstOrNull {
                            it.type == PointerType.Stylus || it.type == PointerType.Eraser
                        }

                        if (stylusChange != null) {
                            val inputType = toInputPointerType(stylusChange.type)
                            val nowMs = latestClockMs()
                            val decision = StylusInputPolicy.decide(
                                StylusInputSnapshot(
                                    pointerType = inputType,
                                    isPrimaryPressed = stylusChange.pressed,
                                    isStylusSideButtonPressed = isStylusSideButtonPressed,
                                    activeTouchPointerCount = pressedTouchChanges.size,
                                    isFingerDrawingEnabled = latestFingerEnabled,
                                    isStylusStrokeActive = coordinatorState.isStylusStrokeActive,
                                    millisSinceLastStylusUp = coordinatorState.millisSinceLastStylusUp(nowMs),
                                    selectedTool = latestSelectedTool
                                )
                            )

                            when (decision) {
                                is PointerRoutingDecision.Hover -> {
                                    // If a stylus gesture was active and just lifted (Release / Exit), finalize it.
                                    val current = activeGesture
                                    if (current != null && !current.isFinger) {
                                        commitActiveGesture()
                                    }
                                    hoverIndicator = if (event.type == PointerEventType.Exit) {
                                        null
                                    } else {
                                        HoverIndicatorState(
                                            positionPx = stylusChange.position,
                                            isEraserPreview = decision.isEraserPreview
                                        )
                                    }
                                }

                                is PointerRoutingDecision.Annotate -> {
                                    hoverIndicator = null

                                    // Reject concurrent palm / finger touches while stylus is down (RN-03).
                                    changes.forEach { change ->
                                        if (change.type == PointerType.Touch) {
                                            change.consume()
                                        }
                                    }

                                    val current = activeGesture
                                    if (current != null && current.isFinger &&
                                        StylusInputPolicy.shouldCancelActiveFingerStroke(
                                            isFingerDrawingEnabled = latestFingerEnabled,
                                            activeTouchPointerCount = pressedTouchChanges.size,
                                            isStylusPresent = true
                                        )
                                    ) {
                                        cancelActiveGesture()
                                    }

                                    val stylusPressure = extractStylusPressure(stylusChange.pressure)
                                    val postCancel = activeGesture
                                    if (postCancel == null) {
                                        startGesture(
                                            pointerId = stylusChange.id,
                                            isFinger = false,
                                            effectiveTool = decision.effectiveTool,
                                            isTemporaryEraser = decision.isTemporaryEraser,
                                            position = stylusChange.position,
                                            pressure = stylusPressure
                                        )
                                    } else if (postCancel.pointerId == stylusChange.id) {
                                        // Handle mid-gesture side-button switch to temporary eraser (RN-08).
                                        if (decision.effectiveTool == AnnotationTool.ERASER &&
                                            postCancel !is ActivePageGesture.Erasing
                                        ) {
                                            commitActiveGesture()
                                            startGesture(
                                                pointerId = stylusChange.id,
                                                isFinger = false,
                                                effectiveTool = AnnotationTool.ERASER,
                                                isTemporaryEraser = decision.isTemporaryEraser,
                                                position = stylusChange.position,
                                                pressure = null
                                            )
                                        } else {
                                            updateActiveGesture(stylusChange.position, stylusPressure)
                                        }
                                    }
                                    stylusChange.consume()
                                }

                                PointerRoutingDecision.RejectPalm,
                                PointerRoutingDecision.PassToViewportNavigation -> Unit
                            }
                            continue
                        }

                        // Clear hover on exit when no stylus pointer is in the event
                        if (event.type == PointerEventType.Exit) {
                            hoverIndicator = null
                        }

                        // Touch-only handling
                        val touchChanges = changes.filter { it.type == PointerType.Touch }
                        if (touchChanges.isEmpty()) continue

                        val current = activeGesture
                        if (current != null && !current.isFinger) {
                            // Stylus is active; consume any lingering touch/palm changes without touching stylus gesture.
                            touchChanges.forEach { it.consume() }
                            continue
                        }

                        if (current != null && current.isFinger) {
                            if (StylusInputPolicy.shouldCancelActiveFingerStroke(
                                    isFingerDrawingEnabled = latestFingerEnabled,
                                    activeTouchPointerCount = pressedTouchChanges.size,
                                    isStylusPresent = false
                                )
                            ) {
                                // Transition from 1 finger to 2+ fingers (or disabled finger mode):
                                // discard draft and let viewport handle pinch/scroll (RN-04).
                                cancelActiveGesture()
                                continue
                            }

                            val tracked = touchChanges.firstOrNull { it.id == current.pointerId }
                            if (tracked != null) {
                                if (tracked.pressed) {
                                    updateActiveGesture(tracked.position, pressure = null)
                                } else {
                                    commitActiveGesture()
                                }
                                tracked.consume()
                            } else if (pressedTouchChanges.isEmpty()) {
                                commitActiveGesture()
                            }
                            continue
                        }

                        // No active gesture yet — route touch via StylusInputPolicy.
                        val nowMs = latestClockMs()
                        val decision = StylusInputPolicy.decide(
                            StylusInputSnapshot(
                                pointerType = InputPointerType.TOUCH,
                                isPrimaryPressed = pressedTouchChanges.isNotEmpty(),
                                isStylusSideButtonPressed = false,
                                activeTouchPointerCount = pressedTouchChanges.size,
                                isFingerDrawingEnabled = latestFingerEnabled,
                                isStylusStrokeActive = coordinatorState.isStylusStrokeActive,
                                millisSinceLastStylusUp = coordinatorState.millisSinceLastStylusUp(nowMs),
                                selectedTool = latestSelectedTool
                            )
                        )

                        when (decision) {
                            PointerRoutingDecision.RejectPalm -> {
                                touchChanges.forEach { it.consume() }
                            }

                            PointerRoutingDecision.PassToViewportNavigation -> {
                                // Leave unconsumed so LazyColumn scroll, pinch-to-zoom, and tap toggle work natively.
                            }

                            is PointerRoutingDecision.Annotate -> {
                                val primaryTouch = pressedTouchChanges.firstOrNull()
                                if (primaryTouch != null &&
                                    (primaryTouch.changedToDownIgnoreConsumed() || event.type == PointerEventType.Press)
                                ) {
                                    startGesture(
                                        pointerId = primaryTouch.id,
                                        isFinger = true,
                                        effectiveTool = decision.effectiveTool,
                                        isTemporaryEraser = false,
                                        position = primaryTouch.position,
                                        pressure = null
                                    )
                                    primaryTouch.consume()
                                }
                            }

                            is PointerRoutingDecision.Hover -> Unit
                        }
                    }
                }
            }
    ) {
        val fallbackWidthPx = with(density) { maxWidth.toPx() }
        val fallbackHeightPx = with(density) { maxHeight.toPx() }
        val pageWidthPx = if (overlaySize.width > 0) overlaySize.width.toFloat() else fallbackWidthPx
        val pageHeightPx = if (overlaySize.height > 0) overlaySize.height.toFloat() else fallbackHeightPx

        // Layer 1: Persisted strokes and shapes (redrawn only when persisted list or page size changes)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
        ) {
            for (annotation in canvasAnnotations) {
                when (annotation) {
                    is PdfAnnotation.Stroke -> drawStrokeAnnotation(
                        kind = annotation.kind,
                        points = annotation.points,
                        colorArgb = annotation.colorArgb,
                        strokeWidthRatio = annotation.strokeWidthRatio,
                        opacity = annotation.opacity
                    )

                    is PdfAnnotation.Shape -> drawShapeAnnotation(
                        kind = annotation.kind,
                        start = annotation.start,
                        end = annotation.end,
                        colorArgb = annotation.colorArgb,
                        strokeWidthRatio = annotation.strokeWidthRatio,
                        opacity = annotation.opacity
                    )

                    is PdfAnnotation.TextNote -> Unit
                }
            }
        }

        // Layer 2: Persisted TextNote annotations (interactive via Text tool; live offset while dragging)
        if (textNotes.isNotEmpty() && pageWidthPx > 0f && pageHeightPx > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
            ) {
                val showEditHints = selectedTool == AnnotationTool.TEXT
                val dragging = draggingTextDraft

                for (note in textNotes) {
                    val effectivePos = if (dragging != null && dragging.annotationId == note.id) {
                        dragging.position
                    } else {
                        note.position
                    }
                    val isBeingDragged = dragging != null && dragging.annotationId == note.id
                    val posPx = AnnotationCoordinateMapper.toPagePixels(effectivePos, pageWidthPx, pageHeightPx)
                    val fontSizePx = AnnotationCoordinateMapper.fontSizeToPixels(note.fontSizeRatio, pageWidthPx)
                        .coerceAtLeast(8f)
                    val availableWidthPx = (pageWidthPx - posPx.x).coerceAtLeast(fontSizePx * 2f)
                    val maxBoxWidthPx = min(note.maxWidthRatio * pageWidthPx, availableWidthPx)
                    val maxBoxWidthDp = with(density) { maxBoxWidthPx.toDp() }
                    val fontSizeSp = with(density) { fontSizePx.toSp() }
                    val lineHeightSp = with(density) { (fontSizePx * TEXT_LINE_SPACING_MULTIPLIER).toSp() }

                    val noteColor = Color(note.colorArgb).copy(
                        alpha = AnnotationConstraints.sanitizeOpacity(note.opacity)
                    )

                    Box(
                        modifier = Modifier
                            .offset { IntOffset(posPx.x.roundToInt(), posPx.y.roundToInt()) }
                            .widthIn(max = maxBoxWidthDp)
                            .then(
                                if (isBeingDragged || showEditHints) {
                                    Modifier
                                        .border(
                                            width = if (isBeingDragged) 2.dp else 1.dp,
                                            color = if (isBeingDragged) neoColors.accentOrange else neoColors.accentBlue,
                                            shape = RoundedCornerShape(4.dp)
                                        )
                                        .padding(horizontal = 3.dp, vertical = 1.dp)
                                } else {
                                    Modifier
                                }
                            )
                            .testTag("annotation_text_note_${note.id}")
                    ) {
                        Text(
                            text = note.text,
                            color = noteColor,
                            fontSize = fontSizeSp,
                            lineHeight = lineHeightSp
                        )
                    }
                }
            }
        }

        // Layer 3: Live active stroke/shape preview + stylus hover cursor (60fps local state)
        val draftStroke = liveStrokeDraft
        val draftShape = liveShapeDraft
        val hover = hoverIndicator
        val eraserRingColor = neoColors.accentRed
        val drawRingColor = neoColors.accentBlue
        val cursorOutlineColor = neoColors.border

        if (draftStroke != null || draftShape != null || hover != null) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
            ) {
                if (draftStroke != null) {
                    drawStrokeAnnotation(
                        kind = draftStroke.kind,
                        points = draftStroke.points,
                        colorArgb = draftStroke.colorArgb,
                        strokeWidthRatio = draftStroke.strokeWidthRatio,
                        opacity = draftStroke.opacity
                    )
                }
                if (draftShape != null) {
                    drawShapeAnnotation(
                        kind = draftShape.kind,
                        start = draftShape.start,
                        end = draftShape.end,
                        colorArgb = draftShape.colorArgb,
                        strokeWidthRatio = draftShape.strokeWidthRatio,
                        opacity = AnnotationConstraints.PEN_DEFAULT_OPACITY
                    )
                }
                if (hover != null) {
                    drawHoverCursor(
                        hover = hover,
                        eraserRingColor = eraserRingColor,
                        drawRingColor = drawRingColor,
                        outlineColor = cursorOutlineColor
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawStrokeAnnotation(
    kind: StrokeKind,
    points: List<NormalizedPoint>,
    colorArgb: Int,
    strokeWidthRatio: Float,
    opacity: Float
) {
    if (points.isEmpty() || size.width <= 0f || size.height <= 0f) return

    when (kind) {
        StrokeKind.PEN -> {
            val segments = PressureStrokeCalculator.buildSegments(
                points = points,
                pageWidthPx = size.width,
                pageHeightPx = size.height,
                strokeWidthRatio = strokeWidthRatio,
                isPressureSensitive = true
            )
            val color = Color(colorArgb).copy(alpha = AnnotationConstraints.sanitizeOpacity(opacity))
            for (segment in segments) {
                if (isZeroLength(segment.startX, segment.startY, segment.endX, segment.endY)) {
                    drawCircle(
                        color = color,
                        radius = segment.widthPx * 0.5f,
                        center = Offset(segment.startX, segment.startY)
                    )
                } else {
                    drawLine(
                        color = color,
                        start = Offset(segment.startX, segment.startY),
                        end = Offset(segment.endX, segment.endY),
                        strokeWidth = segment.widthPx,
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        StrokeKind.HIGHLIGHTER -> {
            val strokeWidthPx = AnnotationCoordinateMapper.strokeWidthToPixels(
                strokeWidthRatio = strokeWidthRatio,
                pageWidthPx = size.width
            ).coerceAtLeast(1.0f)
            val effectiveAlpha = AnnotationConstraints.sanitizeOpacity(opacity)
                .coerceAtMost(AnnotationConstraints.HIGHLIGHTER_DEFAULT_OPACITY)
            val color = Color(colorArgb).copy(alpha = effectiveAlpha)

            val mapped = points.map { pt ->
                AnnotationCoordinateMapper.toPagePixels(pt, size.width, size.height)
            }
            val first = mapped.first()
            val hasMovement = mapped.any { !isZeroLength(first.x, first.y, it.x, it.y) }
            if (!hasMovement) {
                drawCircle(
                    color = color,
                    radius = strokeWidthPx * 0.5f,
                    center = Offset(first.x, first.y),
                    blendMode = BlendMode.SrcOver
                )
            } else {
                val path = Path().apply {
                    moveTo(first.x, first.y)
                    for (i in 1 until mapped.size) {
                        lineTo(mapped[i].x, mapped[i].y)
                    }
                }
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(
                        width = strokeWidthPx,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    ),
                    blendMode = BlendMode.SrcOver
                )
            }
        }
    }
}

private fun DrawScope.drawShapeAnnotation(
    kind: ShapeKind,
    start: NormalizedPoint,
    end: NormalizedPoint,
    colorArgb: Int,
    strokeWidthRatio: Float,
    opacity: Float
) {
    if (size.width <= 0f || size.height <= 0f) return

    val strokeWidthPx = AnnotationCoordinateMapper.strokeWidthToPixels(
        strokeWidthRatio = strokeWidthRatio,
        pageWidthPx = size.width
    ).coerceAtLeast(0.5f)
    val color = Color(colorArgb).copy(alpha = AnnotationConstraints.sanitizeOpacity(opacity))
    val startPx = AnnotationCoordinateMapper.toPagePixels(start, size.width, size.height)
    val endPx = AnnotationCoordinateMapper.toPagePixels(end, size.width, size.height)

    when (kind) {
        ShapeKind.LINE -> {
            if (isZeroLength(startPx.x, startPx.y, endPx.x, endPx.y)) {
                drawCircle(color = color, radius = strokeWidthPx * 0.5f, center = Offset(startPx.x, startPx.y))
            } else {
                drawLine(
                    color = color,
                    start = Offset(startPx.x, startPx.y),
                    end = Offset(endPx.x, endPx.y),
                    strokeWidth = strokeWidthPx,
                    cap = StrokeCap.Round
                )
            }
        }

        ShapeKind.ARROW -> {
            if (isZeroLength(startPx.x, startPx.y, endPx.x, endPx.y)) {
                drawCircle(color = color, radius = strokeWidthPx * 0.5f, center = Offset(startPx.x, startPx.y))
            } else {
                drawLine(
                    color = color,
                    start = Offset(startPx.x, startPx.y),
                    end = Offset(endPx.x, endPx.y),
                    strokeWidth = strokeWidthPx,
                    cap = StrokeCap.Round
                )
                val head = AnnotationGeometry.computeArrowHeadPx(startPx, endPx, strokeWidthPx)
                drawLine(
                    color = color,
                    start = Offset(head.tip.x, head.tip.y),
                    end = Offset(head.leftWing.x, head.leftWing.y),
                    strokeWidth = strokeWidthPx,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = color,
                    start = Offset(head.tip.x, head.tip.y),
                    end = Offset(head.rightWing.x, head.rightWing.y),
                    strokeWidth = strokeWidthPx,
                    cap = StrokeCap.Round
                )
            }
        }

        ShapeKind.RECTANGLE -> {
            val bounds = AnnotationGeometry.normalizedBounds(start, end)
            val left = bounds.left * size.width
            val top = bounds.top * size.height
            val width = bounds.width * size.width
            val height = bounds.height * size.height
            if (width < 0.001f && height < 0.001f) {
                drawCircle(color = color, radius = strokeWidthPx * 0.5f, center = Offset(left, top))
            } else {
                drawRect(
                    color = color,
                    topLeft = Offset(left, top),
                    size = Size(width, height),
                    style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }

        ShapeKind.ELLIPSE -> {
            val bounds = AnnotationGeometry.normalizedBounds(start, end)
            val left = bounds.left * size.width
            val top = bounds.top * size.height
            val width = bounds.width * size.width
            val height = bounds.height * size.height
            if (width < 0.001f && height < 0.001f) {
                drawCircle(color = color, radius = strokeWidthPx * 0.5f, center = Offset(left, top))
            } else {
                drawOval(
                    color = color,
                    topLeft = Offset(left, top),
                    size = Size(width, height),
                    style = Stroke(width = strokeWidthPx)
                )
            }
        }
    }
}

private fun DrawScope.drawHoverCursor(
    hover: HoverIndicatorState,
    eraserRingColor: Color,
    drawRingColor: Color,
    outlineColor: Color
) {
    val center = hover.positionPx
    if (hover.isEraserPreview) {
        val radius = 12.dp.toPx()
        drawCircle(
            color = eraserRingColor.copy(alpha = 0.22f),
            radius = radius,
            center = center
        )
        drawCircle(
            color = eraserRingColor,
            radius = radius,
            center = center,
            style = Stroke(
                width = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f), 0f)
            )
        )
        val cross = 4.dp.toPx()
        drawLine(
            color = eraserRingColor,
            start = Offset(center.x - cross, center.y - cross),
            end = Offset(center.x + cross, center.y + cross),
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = eraserRingColor,
            start = Offset(center.x - cross, center.y + cross),
            end = Offset(center.x + cross, center.y - cross),
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round
        )
    } else {
        val outerRadius = 7.dp.toPx()
        drawCircle(
            color = outlineColor.copy(alpha = 0.45f),
            radius = outerRadius,
            center = center,
            style = Stroke(width = 1.5.dp.toPx())
        )
        drawCircle(
            color = drawRingColor,
            radius = 2.5.dp.toPx(),
            center = center
        )
    }
}

private fun findTopmostTextNoteAt(
    annotations: List<PdfAnnotation>,
    point: NormalizedPoint,
    pageAspectRatio: Float
): PdfAnnotation.TextNote? {
    val orderedDescending = annotations
        .filterIsInstance<PdfAnnotation.TextNote>()
        .sortedWith(ANNOTATION_RENDER_ORDER.reversed())
    return orderedDescending.firstOrNull { note ->
        val bounds = AnnotationGeometry.estimateTextNoteBounds(note, pageAspectRatio)
        bounds.contains(
            x = point.x,
            y = point.y,
            paddingX = TEXT_NOTE_HIT_PADDING,
            paddingY = TEXT_NOTE_HIT_PADDING
        )
    }
}

internal fun toInputPointerType(pointerType: PointerType): InputPointerType = when (pointerType) {
    PointerType.Stylus -> InputPointerType.STYLUS
    PointerType.Eraser -> InputPointerType.ERASER
    PointerType.Touch -> InputPointerType.TOUCH
    PointerType.Mouse -> InputPointerType.MOUSE
    else -> InputPointerType.UNKNOWN
}

private fun extractStylusPressure(rawPressure: Float): Float? =
    rawPressure.takeIf { it.isFinite() && it > 0.0f }?.coerceIn(0.0f, 1.0f)

private fun isZeroLength(x1: Float, y1: Float, x2: Float, y2: Float): Boolean =
    abs(x2 - x1) < 0.001f && abs(y2 - y1) < 0.001f

private val ANNOTATION_RENDER_ORDER: Comparator<PdfAnnotation> =
    compareBy<PdfAnnotation>({ it.zOrder }, { it.createdAt })

private const val MIN_NORM_POINT_DELTA: Float = 0.0005f
private const val MIN_SHAPE_DRAG_PX: Float = 2.0f
private const val TEXT_NOTE_HIT_PADDING: Float = 0.015f
private const val TEXT_LINE_SPACING_MULTIPLIER: Float = 1.15f
