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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.isPrimaryPressed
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
import com.madruga665.pdfreader.core.annotations.AnnotationHitTester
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
    private val activeTouchPointersByPage = mutableMapOf<Int, Set<PointerId>>()
    private var activeViewportTouchPointers: Set<PointerId> = emptySet()

    var isStylusStrokeActive by mutableStateOf(false)
        private set

    var lastStylusUpTimeMs by mutableLongStateOf(0L)
        private set

    var isInPalmCooldown by mutableStateOf(false)
        private set

    var stylusUpEventToken by mutableLongStateOf(0L)
        private set

    var isFingerGestureActive by mutableStateOf(false)
        private set

    var activeTouchPointerCount by mutableIntStateOf(0)
        private set

    val isAnnotationGestureActive: Boolean
        get() = isStylusStrokeActive || isFingerGestureActive

    fun onStylusDown() {
        isStylusStrokeActive = true
        isInPalmCooldown = false
    }

    fun onStylusUp(nowMs: Long) {
        isStylusStrokeActive = false
        lastStylusUpTimeMs = nowMs
        isInPalmCooldown = true
        stylusUpEventToken += 1L
    }

    fun clearPalmCooldown(expectedToken: Long? = null) {
        if (expectedToken == null || stylusUpEventToken == expectedToken) {
            isInPalmCooldown = false
        }
    }

    fun cancelActiveStylusStroke() {
        isStylusStrokeActive = false
        isInPalmCooldown = false
    }

    fun updateFingerGestureActive(active: Boolean) {
        isFingerGestureActive = active
    }

    fun updatePageActiveTouchPointers(
        pageIndex: Int,
        pressedTouchPointerIds: Set<PointerId>
    ): Int {
        if (pressedTouchPointerIds.isEmpty()) {
            activeTouchPointersByPage.remove(pageIndex)
        } else {
            activeTouchPointersByPage[pageIndex] = pressedTouchPointerIds
        }
        return recalculateActiveTouchCount()
    }

    fun clearTouchPointersForPage(pageIndex: Int): Int {
        activeTouchPointersByPage.remove(pageIndex)
        return recalculateActiveTouchCount()
    }

    fun updateViewportActiveTouchPointers(
        pressedTouchPointerIds: Set<PointerId>
    ): Int {
        activeViewportTouchPointers = if (pressedTouchPointerIds.isEmpty()) {
            emptySet()
        } else {
            HashSet(pressedTouchPointerIds)
        }
        return recalculateActiveTouchCount()
    }

    fun clearViewportTouchPointers(): Int {
        activeViewportTouchPointers = emptySet()
        return recalculateActiveTouchCount()
    }

    fun clearAllTouchPointers(): Int {
        activeTouchPointersByPage.clear()
        activeViewportTouchPointers = emptySet()
        activeTouchPointerCount = 0
        return 0
    }

    fun updateActiveTouchCount(count: Int) {
        activeTouchPointersByPage.clear()
        activeViewportTouchPointers = emptySet()
        activeTouchPointerCount = count.coerceAtLeast(0)
    }

    fun millisSinceLastStylusUp(nowMs: Long): Long {
        if (lastStylusUpTimeMs <= 0L) return Long.MAX_VALUE
        return (nowMs - lastStylusUpTimeMs).coerceAtLeast(0L)
    }

    /**
     * Reactive Compose-safe check that reads only SnapshotState fields without calling
     * [System.currentTimeMillis] during composition.
     */
    fun shouldBlockViewportScroll(
        isFingerDrawingEnabled: Boolean
    ): Boolean = StylusInputPolicy.shouldBlockViewportScroll(
        isFingerDrawingEnabled = isFingerDrawingEnabled,
        isStylusStrokeActive = isStylusStrokeActive,
        millisSinceLastStylusUp = if (isInPalmCooldown) 0L else StylusInputPolicy.PALM_COOLDOWN_MS,
        activeTouchPointerCount = activeTouchPointerCount
    )

    /**
     * Deterministic clock-based overload for unit tests and non-composable callers.
     */
    fun shouldBlockViewportScroll(
        isFingerDrawingEnabled: Boolean,
        nowMs: Long
    ): Boolean = StylusInputPolicy.shouldBlockViewportScroll(
        isFingerDrawingEnabled = isFingerDrawingEnabled,
        isStylusStrokeActive = isStylusStrokeActive,
        millisSinceLastStylusUp = if (isInPalmCooldown) {
            millisSinceLastStylusUp(nowMs)
        } else {
            StylusInputPolicy.PALM_COOLDOWN_MS
        },
        activeTouchPointerCount = activeTouchPointerCount
    )

    private fun recalculateActiveTouchCount(): Int {
        val union = HashSet<PointerId>(activeViewportTouchPointers)
        for (ids in activeTouchPointersByPage.values) {
            union.addAll(ids)
        }
        activeTouchPointerCount = union.size
        return activeTouchPointerCount
    }
}

@Composable
fun rememberAnnotationGestureCoordinatorState(): AnnotationGestureCoordinatorState =
    remember { AnnotationGestureCoordinatorState() }

internal data class LiveStrokeDraft(
    val kind: StrokeKind,
    val colorArgb: Int,
    val strokeWidthRatio: Float,
    val opacity: Float,
    val points: List<NormalizedPoint>
)

internal data class LiveShapeDraft(
    val kind: ShapeKind,
    val colorArgb: Int,
    val strokeWidthRatio: Float,
    val start: NormalizedPoint,
    val end: NormalizedPoint
)

internal data class DraggingTextNoteDraft(
    val annotationId: String,
    val position: NormalizedPoint
)

internal data class HoverIndicatorState(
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

internal class AnnotationPageGestureSession(
    private val pageIndex: Int,
    private val coordinatorState: AnnotationGestureCoordinatorState,
    private val onInteractionStart: () -> Unit,
    private val onCommitStroke: (pageIndex: Int, kind: StrokeKind, points: List<NormalizedPoint>) -> Unit,
    private val onCommitShape: (pageIndex: Int, kind: ShapeKind, start: NormalizedPoint, end: NormalizedPoint) -> Unit,
    private val onEraseAt: (pageIndex: Int, previousPoint: NormalizedPoint?, currentPoint: NormalizedPoint, pageAspectRatio: Float) -> Unit,
    private val onFinishEraseGesture: () -> Unit,
    private val onCancelEraseGesture: () -> Unit = {},
    private val onCreateTextNote: (pageIndex: Int, position: NormalizedPoint) -> Unit,
    private val onEditTextNote: (annotationId: String) -> Unit,
    private val onMoveTextNote: (annotationId: String, newPosition: NormalizedPoint) -> Unit,
    private val onLiveStrokeDraftChanged: (LiveStrokeDraft?) -> Unit = {},
    private val onLiveShapeDraftChanged: (LiveShapeDraft?) -> Unit = {},
    private val onDraggingTextDraftChanged: (DraggingTextNoteDraft?) -> Unit = {},
    private val onHoverIndicatorChanged: (HoverIndicatorState?) -> Unit = {},
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private var activeGesture: ActivePageGesture? = null

    val hasActiveGesture: Boolean
        get() = activeGesture != null

    fun onCoordinatorStateChanged(isFingerDrawingEnabled: Boolean) {
        val current = activeGesture ?: return
        if (current.isFinger &&
            StylusInputPolicy.shouldCancelActiveFingerStroke(
                isFingerDrawingEnabled = isFingerDrawingEnabled,
                activeTouchPointerCount = coordinatorState.activeTouchPointerCount,
                isStylusPresent = coordinatorState.isStylusStrokeActive
            )
        ) {
            cancelActiveGesture(revertErase = true, isDisposal = false)
        }
    }

    fun dispose() {
        if (activeGesture != null) {
            cancelActiveGesture(revertErase = false, isDisposal = true)
        }
        coordinatorState.clearTouchPointersForPage(pageIndex)
        onHoverIndicatorChanged(null)
    }

    fun onPointerEvent(
        changes: List<PointerInputChange>,
        eventType: PointerEventType,
        buttons: PointerButtons,
        widthPx: Float,
        heightPx: Float,
        touchSlop: Float,
        annotations: List<PdfAnnotation>,
        selectedTool: AnnotationTool,
        toolPreferences: AnnotationToolPreferences,
        isFingerDrawingEnabled: Boolean,
        zoomScale: Float = 1.0f
    ) {
        val touchChanges = changes.filter { it.type == PointerType.Touch }
        val pressedTouchChanges = touchChanges.filter { it.pressed }
        val pressedTouchIds = if (pressedTouchChanges.isEmpty()) {
            emptySet()
        } else {
            pressedTouchChanges.mapTo(HashSet()) { it.id }
        }
        val globalTouchCount = coordinatorState.updatePageActiveTouchPointers(
            pageIndex = pageIndex,
            pressedTouchPointerIds = pressedTouchIds
        )

        val stylusChange = changes.firstOrNull {
            it.type == PointerType.Stylus || it.type == PointerType.Eraser
        }

        if (stylusChange != null) {
            val inputType = toInputPointerType(stylusChange.type)
            val nowMs = clockMs()
            val sideButtonPressed = isStylusSideButtonPressed(
                pointerType = stylusChange.type,
                buttons = buttons
            )
            val decision = StylusInputPolicy.decide(
                StylusInputSnapshot(
                    pointerType = inputType,
                    isPrimaryPressed = stylusChange.pressed,
                    isStylusSideButtonPressed = sideButtonPressed,
                    activeTouchPointerCount = globalTouchCount,
                    isFingerDrawingEnabled = isFingerDrawingEnabled,
                    isStylusStrokeActive = coordinatorState.isStylusStrokeActive,
                    millisSinceLastStylusUp = coordinatorState.millisSinceLastStylusUp(nowMs),
                    selectedTool = selectedTool
                )
            )

            when (decision) {
                is PointerRoutingDecision.Hover -> {
                    val current = activeGesture
                    if (current != null && !current.isFinger) {
                        commitActiveGesture(nowMs)
                    } else if (current != null && current.isFinger && pressedTouchChanges.isEmpty()) {
                        cancelActiveGesture(revertErase = true, isDisposal = false)
                    }
                    onHoverIndicatorChanged(
                        if (eventType == PointerEventType.Exit || eventType == PointerEventType.Release) {
                            null
                        } else {
                            HoverIndicatorState(
                                positionPx = stylusChange.position,
                                isEraserPreview = decision.isEraserPreview
                            )
                        }
                    )
                    consumeRejectedPalmTouches(
                        changes = changes,
                        isPalmRejectionActive = StylusInputPolicy.isPalmRejectionActive(
                            isStylusStrokeActive = coordinatorState.isStylusStrokeActive,
                            millisSinceLastStylusUp = coordinatorState.millisSinceLastStylusUp(nowMs)
                        )
                    )
                }

                is PointerRoutingDecision.Annotate -> {
                    onHoverIndicatorChanged(null)

                    // Reject concurrent palm / finger touches while stylus is down (RN-03).
                    consumeRejectedPalmTouches(changes = changes, isPalmRejectionActive = true)

                    val current = activeGesture
                    if (current != null && current.isFinger &&
                        StylusInputPolicy.shouldCancelActiveFingerStroke(
                            isFingerDrawingEnabled = isFingerDrawingEnabled,
                            activeTouchPointerCount = globalTouchCount,
                            isStylusPresent = true
                        )
                    ) {
                        cancelActiveGesture(revertErase = true, isDisposal = false)
                    }

                    val stylusPressure = extractStylusPressure(stylusChange.pressure)
                    val postCancel = activeGesture
                    if (postCancel != null && !postCancel.isFinger && postCancel.pointerId != stylusChange.id) {
                        // Defensive cleanup: if a previous stylus/eraser gesture missed its release/cancel,
                        // finalize/clear the stale gesture so the new PointerId starts cleanly instead of being dropped.
                        cancelActiveGesture(revertErase = false, isDisposal = false)
                    }

                    val activeAfterCleanup = activeGesture
                    if (activeAfterCleanup == null) {
                        startGesture(
                            pointerId = stylusChange.id,
                            isFinger = false,
                            effectiveTool = decision.effectiveTool,
                            isTemporaryEraser = decision.isTemporaryEraser,
                            position = stylusChange.position,
                            pressure = stylusPressure,
                            widthPx = widthPx,
                            heightPx = heightPx,
                            annotations = annotations,
                            toolPreferences = toolPreferences
                        )
                    } else if (activeAfterCleanup.pointerId == stylusChange.id) {
                        // Handle mid-gesture side-button toggle to/from temporary eraser (RN-08, RF-09).
                        if (decision.effectiveTool == AnnotationTool.ERASER &&
                            activeAfterCleanup !is ActivePageGesture.Erasing
                        ) {
                            commitActiveGesture(nowMs)
                            startGesture(
                                pointerId = stylusChange.id,
                                isFinger = false,
                                effectiveTool = AnnotationTool.ERASER,
                                isTemporaryEraser = decision.isTemporaryEraser,
                                position = stylusChange.position,
                                pressure = null,
                                widthPx = widthPx,
                                heightPx = heightPx,
                                annotations = annotations,
                                toolPreferences = toolPreferences
                            )
                        } else if (activeAfterCleanup is ActivePageGesture.Erasing &&
                            activeAfterCleanup.isTemporaryEraser &&
                            decision.effectiveTool != AnnotationTool.ERASER
                        ) {
                            commitActiveGesture(nowMs)
                            startGesture(
                                pointerId = stylusChange.id,
                                isFinger = false,
                                effectiveTool = decision.effectiveTool,
                                isTemporaryEraser = false,
                                position = stylusChange.position,
                                pressure = stylusPressure,
                                widthPx = widthPx,
                                heightPx = heightPx,
                                annotations = annotations,
                                toolPreferences = toolPreferences
                            )
                        } else {
                            updateActiveGesture(
                                position = stylusChange.position,
                                pressure = stylusPressure,
                                widthPx = widthPx,
                                heightPx = heightPx,
                                touchSlop = touchSlop,
                                zoomScale = zoomScale
                            )
                        }
                    }
                    stylusChange.consume()
                }

                PointerRoutingDecision.RejectPalm,
                PointerRoutingDecision.PassToViewportNavigation -> Unit
            }
            return
        }

        // Clear hover on exit or release when no stylus pointer is in the event
        if (eventType == PointerEventType.Exit || eventType == PointerEventType.Release) {
            onHoverIndicatorChanged(null)
        }

        val current = activeGesture
        if (current != null && !current.isFinger) {
            // In Compose UI 1.7.5, SuspendingPointerInputModifierNodeImpl.onCancelPointerInput()
            // synthesizes a PointerEvent with id = old.id, pressed = false, previousPressed = true,
            // isInitiallyConsumed = true, and default type = PointerType.Touch (not Stylus/Eraser).
            val trackedStylus = changes.firstOrNull { it.id == current.pointerId }
            if (trackedStylus != null && !trackedStylus.pressed) {
                cancelActiveGesture(revertErase = false, isDisposal = false)
                onHoverIndicatorChanged(null)
                trackedStylus.consume()
                consumeRejectedPalmTouches(changes = touchChanges, isPalmRejectionActive = true)
                return
            }
            if (touchChanges.isNotEmpty()) {
                // Stylus is active; consume any lingering touch/palm changes without touching stylus gesture.
                consumeRejectedPalmTouches(changes = touchChanges, isPalmRejectionActive = true)
            }
            return
        }

        // Touch-only handling
        if (touchChanges.isEmpty()) {
            if (current != null && current.isFinger && eventType == PointerEventType.Unknown) {
                cancelActiveGesture(revertErase = true, isDisposal = false)
            }
            return
        }

        if (current != null && current.isFinger) {
            if (StylusInputPolicy.shouldCancelActiveFingerStroke(
                    isFingerDrawingEnabled = isFingerDrawingEnabled,
                    activeTouchPointerCount = globalTouchCount,
                    isStylusPresent = false
                )
            ) {
                // Transition from 1 finger to 2+ fingers (or disabled finger mode):
                // discard draft / cancel pending erase and let viewport handle pinch/scroll (RN-04).
                cancelActiveGesture(revertErase = true, isDisposal = false)
                return
            }

            val tracked = touchChanges.firstOrNull { it.id == current.pointerId }
            if (tracked != null) {
                if (tracked.pressed) {
                    updateActiveGesture(
                        position = tracked.position,
                        pressure = null,
                        widthPx = widthPx,
                        heightPx = heightPx,
                        touchSlop = touchSlop,
                        zoomScale = zoomScale
                    )
                } else if (tracked.isConsumed || eventType == PointerEventType.Unknown) {
                    // Compose UI 1.7.5 onCancelPointerInput() synthesizes pressed = false,
                    // previousPressed = true, isInitiallyConsumed = true (and/or Unknown event type).
                    cancelActiveGesture(revertErase = true, isDisposal = false)
                } else {
                    commitActiveGesture(clockMs())
                }
                tracked.consume()
            } else if (pressedTouchChanges.isEmpty()) {
                if (eventType == PointerEventType.Unknown || touchChanges.all { it.isConsumed }) {
                    cancelActiveGesture(revertErase = true, isDisposal = false)
                } else {
                    commitActiveGesture(clockMs())
                }
            }
            return
        }

        // No active gesture yet — route touch via StylusInputPolicy.
        val nowMs = clockMs()
        val decision = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.TOUCH,
                isPrimaryPressed = pressedTouchChanges.isNotEmpty(),
                isStylusSideButtonPressed = false,
                activeTouchPointerCount = globalTouchCount,
                isFingerDrawingEnabled = isFingerDrawingEnabled,
                isStylusStrokeActive = coordinatorState.isStylusStrokeActive,
                millisSinceLastStylusUp = coordinatorState.millisSinceLastStylusUp(nowMs),
                selectedTool = selectedTool
            )
        )

        when (decision) {
            PointerRoutingDecision.RejectPalm -> {
                consumeRejectedPalmTouches(changes = touchChanges, isPalmRejectionActive = true)
            }

            PointerRoutingDecision.PassToViewportNavigation -> {
                // Leave unconsumed so LazyColumn scroll, pinch-to-zoom, and tap toggle work natively.
            }

            is PointerRoutingDecision.Annotate -> {
                val primaryTouch = pressedTouchChanges.firstOrNull()
                if (primaryTouch != null &&
                    (primaryTouch.changedToDownIgnoreConsumed() || eventType == PointerEventType.Press)
                ) {
                    startGesture(
                        pointerId = primaryTouch.id,
                        isFinger = true,
                        effectiveTool = decision.effectiveTool,
                        isTemporaryEraser = false,
                        position = primaryTouch.position,
                        pressure = null,
                        widthPx = widthPx,
                        heightPx = heightPx,
                        annotations = annotations,
                        toolPreferences = toolPreferences
                    )
                    primaryTouch.consume()
                }
            }

            is PointerRoutingDecision.Hover -> Unit
        }
    }

    private fun currentAspectRatio(widthPx: Float, heightPx: Float): Float =
        if (widthPx > 0f && heightPx > 0f) widthPx / heightPx else 0.75f

    private fun toNormalized(
        position: Offset,
        pressure: Float?,
        widthPx: Float,
        heightPx: Float
    ): NormalizedPoint = AnnotationCoordinateMapper.toNormalized(
        pxX = position.x,
        pxY = position.y,
        pageWidthPx = widthPx,
        pageHeightPx = heightPx,
        pressure = pressure
    )

    private fun clearVisualDrafts() {
        onLiveStrokeDraftChanged(null)
        onLiveShapeDraftChanged(null)
        onDraggingTextDraftChanged(null)
    }

    private fun cancelActiveGesture(revertErase: Boolean, isDisposal: Boolean) {
        val gesture = activeGesture ?: return
        if (gesture is ActivePageGesture.Erasing) {
            if (revertErase) {
                onCancelEraseGesture()
            } else {
                onFinishEraseGesture()
            }
        }
        if (gesture.isFinger) {
            coordinatorState.updateFingerGestureActive(false)
        } else if (isDisposal) {
            coordinatorState.cancelActiveStylusStroke()
        } else {
            coordinatorState.onStylusUp(clockMs())
        }
        activeGesture = null
        clearVisualDrafts()
    }

    private fun commitActiveGesture(nowMs: Long) {
        val gesture = activeGesture ?: return
        when (gesture) {
            is ActivePageGesture.DrawingStroke -> {
                if (gesture.points.isNotEmpty()) {
                    onCommitStroke(pageIndex, gesture.kind, gesture.points.toList())
                }
            }

            is ActivePageGesture.DrawingShape -> {
                val dragDist = hypot(
                    (gesture.endPx.x - gesture.startPx.x).toDouble(),
                    (gesture.endPx.y - gesture.startPx.y).toDouble()
                ).toFloat()
                if (dragDist >= MIN_SHAPE_DRAG_PX) {
                    onCommitShape(pageIndex, gesture.kind, gesture.start, gesture.end)
                }
            }

            is ActivePageGesture.Erasing -> {
                onFinishEraseGesture()
            }

            is ActivePageGesture.InteractingText -> {
                val existing = gesture.existingNote
                if (existing != null) {
                    if (gesture.isDragging) {
                        onMoveTextNote(existing.id, gesture.currentPosition)
                    } else {
                        onEditTextNote(existing.id)
                    }
                } else {
                    onCreateTextNote(pageIndex, gesture.currentPosition)
                }
            }
        }

        if (gesture.isFinger) {
            coordinatorState.updateFingerGestureActive(false)
        } else {
            coordinatorState.onStylusUp(nowMs)
        }
        activeGesture = null
        clearVisualDrafts()
    }

    private fun startGesture(
        pointerId: PointerId,
        isFinger: Boolean,
        effectiveTool: AnnotationTool,
        isTemporaryEraser: Boolean,
        position: Offset,
        pressure: Float?,
        widthPx: Float,
        heightPx: Float,
        annotations: List<PdfAnnotation>,
        toolPreferences: AnnotationToolPreferences
    ) {
        onInteractionStart()
        if (isFinger) {
            coordinatorState.updateFingerGestureActive(true)
        } else {
            coordinatorState.onStylusDown()
        }

        val normPoint = toNormalized(position, pressure, widthPx, heightPx)
        val style = toolPreferences.forTool(effectiveTool)

        activeGesture = when (effectiveTool) {
            AnnotationTool.PEN -> {
                val pts = mutableListOf(normPoint)
                onLiveStrokeDraftChanged(
                    LiveStrokeDraft(
                        kind = StrokeKind.PEN,
                        colorArgb = style.colorArgb,
                        strokeWidthRatio = style.strokeWidthRatio,
                        opacity = AnnotationConstraints.PEN_DEFAULT_OPACITY,
                        points = pts.toList()
                    )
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
                onLiveStrokeDraftChanged(
                    LiveStrokeDraft(
                        kind = StrokeKind.HIGHLIGHTER,
                        colorArgb = style.colorArgb,
                        strokeWidthRatio = style.strokeWidthRatio,
                        opacity = AnnotationConstraints.HIGHLIGHTER_DEFAULT_OPACITY,
                        points = pts.toList()
                    )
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
                onLiveShapeDraftChanged(
                    LiveShapeDraft(
                        kind = shapeKind,
                        colorArgb = style.colorArgb,
                        strokeWidthRatio = style.strokeWidthRatio,
                        start = cleanNorm,
                        end = cleanNorm
                    )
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
                onEraseAt(pageIndex, null, cleanNorm, currentAspectRatio(widthPx, heightPx))
                ActivePageGesture.Erasing(
                    pointerId = pointerId,
                    isFinger = isFinger,
                    isTemporaryEraser = isTemporaryEraser,
                    lastPoint = cleanNorm
                )
            }

            AnnotationTool.TEXT -> {
                val cleanNorm = normPoint.copy(pressure = null)
                val pageAspectRatio = currentAspectRatio(widthPx, heightPx)
                val hitNote = AnnotationHitTester.findTopmostTextNoteAt(
                    annotations = annotations,
                    point = cleanNorm,
                    pageAspectRatio = pageAspectRatio
                ) ?: findTopmostClampedTextNoteAt(
                    annotations = annotations,
                    point = cleanNorm,
                    pageAspectRatio = pageAspectRatio
                )
                val startPos = if (hitNote != null) {
                    clampExistingTextNotePosition(
                        rawX = hitNote.position.x,
                        rawY = hitNote.position.y,
                        note = hitNote,
                        pageAspectRatio = pageAspectRatio
                    )
                } else {
                    clampNewTextNotePosition(
                        rawPosition = cleanNorm,
                        fontSizeRatio = style.fontSizeRatio,
                        pageAspectRatio = pageAspectRatio
                    )
                }
                val (grabOffsetX, grabOffsetY) = if (hitNote != null) {
                    val boxSize = estimateExistingTextNoteVisibleSize(hitNote, pageAspectRatio)
                    (cleanNorm.x - startPos.x).coerceIn(0.0f, boxSize.widthNorm) to
                        (cleanNorm.y - startPos.y).coerceIn(0.0f, boxSize.heightNorm)
                } else {
                    0.0f to 0.0f
                }
                ActivePageGesture.InteractingText(
                    pointerId = pointerId,
                    isFinger = isFinger,
                    existingNote = hitNote,
                    grabOffsetNormX = grabOffsetX,
                    grabOffsetNormY = grabOffsetY,
                    downPx = position,
                    currentPosition = startPos,
                    isDragging = false
                )
            }
        }
    }

    private fun updateActiveGesture(
        position: Offset,
        pressure: Float?,
        widthPx: Float,
        heightPx: Float,
        touchSlop: Float,
        zoomScale: Float
    ) {
        val gesture = activeGesture ?: return
        when (gesture) {
            is ActivePageGesture.DrawingStroke -> {
                val nextPoint = toNormalized(
                    position = position,
                    pressure = if (gesture.kind == StrokeKind.PEN) pressure else null,
                    widthPx = widthPx,
                    heightPx = heightPx
                )
                val last = gesture.points.lastOrNull()
                if (last == null ||
                    abs(nextPoint.x - last.x) >= MIN_NORM_POINT_DELTA ||
                    abs(nextPoint.y - last.y) >= MIN_NORM_POINT_DELTA
                ) {
                    gesture.points.add(nextPoint)
                    onLiveStrokeDraftChanged(
                        LiveStrokeDraft(
                            kind = gesture.kind,
                            colorArgb = gesture.colorArgb,
                            strokeWidthRatio = gesture.strokeWidthRatio,
                            opacity = gesture.opacity,
                            points = gesture.points.toList()
                        )
                    )
                }
            }

            is ActivePageGesture.DrawingShape -> {
                val nextNorm = toNormalized(position, pressure = null, widthPx = widthPx, heightPx = heightPx)
                gesture.end = nextNorm
                gesture.endPx = position
                onLiveShapeDraftChanged(
                    LiveShapeDraft(
                        kind = gesture.kind,
                        colorArgb = gesture.colorArgb,
                        strokeWidthRatio = gesture.strokeWidthRatio,
                        start = gesture.start,
                        end = nextNorm
                    )
                )
            }

            is ActivePageGesture.Erasing -> {
                val nextNorm = toNormalized(position, pressure = null, widthPx = widthPx, heightPx = heightPx)
                onEraseAt(pageIndex, gesture.lastPoint, nextNorm, currentAspectRatio(widthPx, heightPx))
                gesture.lastPoint = nextNorm
            }

            is ActivePageGesture.InteractingText -> {
                val existing = gesture.existingNote ?: return
                val dist = hypot(
                    (position.x - gesture.downPx.x).toDouble(),
                    (position.y - gesture.downPx.y).toDouble()
                ).toFloat()
                val safeZoom = if (zoomScale.isFinite()) zoomScale.coerceAtLeast(0.5f) else 1.0f
                if (!gesture.isDragging && dist * safeZoom >= touchSlop) {
                    gesture.isDragging = true
                }
                if (gesture.isDragging) {
                    val pointerNorm = toNormalized(position, pressure = null, widthPx = widthPx, heightPx = heightPx)
                    val clampedPos = clampExistingTextNotePosition(
                        rawX = pointerNorm.x - gesture.grabOffsetNormX,
                        rawY = pointerNorm.y - gesture.grabOffsetNormY,
                        note = existing,
                        pageAspectRatio = currentAspectRatio(widthPx, heightPx)
                    )
                    gesture.currentPosition = clampedPos
                    onDraggingTextDraftChanged(
                        DraggingTextNoteDraft(
                            annotationId = existing.id,
                            position = clampedPos
                        )
                    )
                }
            }
        }
    }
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
    onCancelEraseGesture: () -> Unit = {},
    coordinatorState: AnnotationGestureCoordinatorState = rememberAnnotationGestureCoordinatorState(),
    zoomScale: Float = 1.0f,
    clockMs: () -> Long = { System.currentTimeMillis() }
) {
    val density = LocalDensity.current
    val neoColors = NeobrutalismTheme.colors

    val latestAnnotations by rememberUpdatedState(annotations)
    val latestSelectedTool by rememberUpdatedState(selectedTool)
    val latestToolPreferences by rememberUpdatedState(toolPreferences)
    val latestFingerEnabled by rememberUpdatedState(isFingerDrawingEnabled)
    val latestZoomScale by rememberUpdatedState(zoomScale)
    val latestOnInteractionStart by rememberUpdatedState(onAnnotationInteractionStart)
    val latestOnCommitStroke by rememberUpdatedState(onCommitStroke)
    val latestOnCommitShape by rememberUpdatedState(onCommitShape)
    val latestOnEraseAt by rememberUpdatedState(onEraseAt)
    val latestOnFinishErase by rememberUpdatedState(onFinishEraseGesture)
    val latestOnCancelErase by rememberUpdatedState(onCancelEraseGesture)
    val latestOnCreateText by rememberUpdatedState(onCreateTextNote)
    val latestOnEditText by rememberUpdatedState(onEditTextNote)
    val latestOnMoveText by rememberUpdatedState(onMoveTextNote)
    val latestClockMs by rememberUpdatedState(clockMs)

    var overlaySize by remember(pageIndex) { mutableStateOf(IntSize.Zero) }
    var liveStrokeDraft by remember(pageIndex) { mutableStateOf<LiveStrokeDraft?>(null) }
    var liveShapeDraft by remember(pageIndex) { mutableStateOf<LiveShapeDraft?>(null) }
    var draggingTextDraft by remember(pageIndex) { mutableStateOf<DraggingTextNoteDraft?>(null) }
    var hoverIndicator by remember(pageIndex) { mutableStateOf<HoverIndicatorState?>(null) }

    val gestureSession = remember(pageIndex, coordinatorState) {
        AnnotationPageGestureSession(
            pageIndex = pageIndex,
            coordinatorState = coordinatorState,
            onInteractionStart = { latestOnInteractionStart() },
            onCommitStroke = { page, kind, points -> latestOnCommitStroke(page, kind, points) },
            onCommitShape = { page, kind, start, end -> latestOnCommitShape(page, kind, start, end) },
            onEraseAt = { page, prev, curr, ratio -> latestOnEraseAt(page, prev, curr, ratio) },
            onFinishEraseGesture = { latestOnFinishErase() },
            onCancelEraseGesture = { latestOnCancelErase() },
            onCreateTextNote = { page, pos -> latestOnCreateText(page, pos) },
            onEditTextNote = { id -> latestOnEditText(id) },
            onMoveTextNote = { id, pos -> latestOnMoveText(id, pos) },
            onLiveStrokeDraftChanged = { liveStrokeDraft = it },
            onLiveShapeDraftChanged = { liveShapeDraft = it },
            onDraggingTextDraftChanged = { draggingTextDraft = it },
            onHoverIndicatorChanged = { hoverIndicator = it },
            clockMs = { latestClockMs() }
        )
    }

    LaunchedEffect(
        gestureSession,
        coordinatorState.activeTouchPointerCount,
        coordinatorState.isStylusStrokeActive,
        isFingerDrawingEnabled
    ) {
        gestureSession.onCoordinatorStateChanged(isFingerDrawingEnabled = latestFingerEnabled)
    }

    val renderLayers = remember(annotations) {
        buildAnnotationRenderLayers(annotations)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .testTag("annotation_page_overlay_$pageIndex")
            .onSizeChanged { measured -> overlaySize = measured }
            .pointerInput(pageIndex, coordinatorState) {
                val touchSlop = viewConfiguration.touchSlop
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            val widthPx = if (overlaySize.width > 0) {
                                overlaySize.width.toFloat()
                            } else {
                                size.width.toFloat()
                            }
                            val heightPx = if (overlaySize.height > 0) {
                                overlaySize.height.toFloat()
                            } else {
                                size.height.toFloat()
                            }
                            gestureSession.onPointerEvent(
                                changes = event.changes,
                                eventType = event.type,
                                buttons = event.buttons,
                                widthPx = widthPx,
                                heightPx = heightPx,
                                touchSlop = touchSlop,
                                annotations = latestAnnotations,
                                selectedTool = latestSelectedTool,
                                toolPreferences = latestToolPreferences,
                                isFingerDrawingEnabled = latestFingerEnabled,
                                zoomScale = latestZoomScale
                            )
                        }
                    }
                } finally {
                    gestureSession.dispose()
                }
            }
    ) {
        val fallbackWidthPx = with(density) { maxWidth.toPx() }
        val fallbackHeightPx = with(density) { maxHeight.toPx() }
        val pageWidthPx = if (overlaySize.width > 0) overlaySize.width.toFloat() else fallbackWidthPx
        val pageHeightPx = if (overlaySize.height > 0) overlaySize.height.toFloat() else fallbackHeightPx
        val pageAspectRatio = if (pageWidthPx > 0f && pageHeightPx > 0f) {
            pageWidthPx / pageHeightPx
        } else {
            0.75f
        }

        val showEditHints = selectedTool == AnnotationTool.TEXT
        val dragging = draggingTextDraft

        // Persisted annotations interleaved in strict (zOrder ASC, createdAt ASC) order
        // matching AndroidCanvasAnnotationRenderer export stacking.
        for (layer in renderLayers) {
            when (layer) {
                is AnnotationRenderLayer.CanvasBatch -> {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .clipToBounds()
                    ) {
                        for (annotation in layer.annotations) {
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
                }

                is AnnotationRenderLayer.TextNoteBatch -> {
                    if (pageWidthPx > 0f && pageHeightPx > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clipToBounds()
                        ) {
                            for (note in layer.notes) {
                                val effectivePos = if (dragging != null && dragging.annotationId == note.id) {
                                    dragging.position
                                } else {
                                    note.position
                                }
                                val safePos = clampExistingTextNotePosition(
                                    rawX = effectivePos.x,
                                    rawY = effectivePos.y,
                                    note = note,
                                    pageAspectRatio = pageAspectRatio
                                )
                                val isBeingDragged = dragging != null && dragging.annotationId == note.id
                                val posPx = AnnotationCoordinateMapper.toPagePixels(safePos, pageWidthPx, pageHeightPx)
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

/**
 * Detects whether a stylus side button (including Samsung S Pen [android.view.MotionEvent.BUTTON_STYLUS_PRIMARY]
 * mapped to [PointerButtons.isPrimaryPressed], [android.view.MotionEvent.BUTTON_STYLUS_SECONDARY] mapped to
 * [PointerButtons.isSecondaryPressed], or tertiary button) is pressed for a [PointerType.Stylus] pointer.
 * Normal tip contact without a side button reports `buttonState == 0`, returning `false`.
 */
internal fun isStylusSideButtonPressed(
    pointerType: PointerType,
    buttons: PointerButtons
): Boolean {
    if (pointerType != PointerType.Stylus) return false
    return buttons.isPrimaryPressed ||
        buttons.isSecondaryPressed ||
        buttons.isTertiaryPressed
}

internal fun consumeRejectedPalmTouches(
    changes: List<PointerInputChange>,
    isPalmRejectionActive: Boolean
): Int {
    if (!isPalmRejectionActive) return 0
    var consumedCount = 0
    for (change in changes) {
        if (change.type == PointerType.Touch) {
            change.consume()
            consumedCount++
        }
    }
    return consumedCount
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

internal sealed interface AnnotationRenderLayer {
    data class CanvasBatch(val annotations: List<PdfAnnotation>) : AnnotationRenderLayer
    data class TextNoteBatch(val notes: List<PdfAnnotation.TextNote>) : AnnotationRenderLayer
}

internal fun buildAnnotationRenderLayers(
    annotations: List<PdfAnnotation>
): List<AnnotationRenderLayer> {
    if (annotations.isEmpty()) return emptyList()
    val ordered = annotations.sortedWith(ANNOTATION_RENDER_ORDER)
    val layers = mutableListOf<AnnotationRenderLayer>()
    val currentCanvas = mutableListOf<PdfAnnotation>()
    val currentNotes = mutableListOf<PdfAnnotation.TextNote>()

    fun flushCanvas() {
        if (currentCanvas.isNotEmpty()) {
            layers += AnnotationRenderLayer.CanvasBatch(currentCanvas.toList())
            currentCanvas.clear()
        }
    }

    fun flushNotes() {
        if (currentNotes.isNotEmpty()) {
            layers += AnnotationRenderLayer.TextNoteBatch(currentNotes.toList())
            currentNotes.clear()
        }
    }

    for (annotation in ordered) {
        if (annotation is PdfAnnotation.TextNote) {
            flushCanvas()
            currentNotes += annotation
        } else {
            flushNotes()
            currentCanvas += annotation
        }
    }
    flushCanvas()
    flushNotes()
    return layers
}

internal data class TextNoteVisibleSizeNorm(
    val widthNorm: Float,
    val heightNorm: Float
)

internal fun estimateNewTextNoteVisibleSize(
    fontSizeRatio: Float,
    pageAspectRatio: Float
): TextNoteVisibleSizeNorm {
    val safeAspect = sanitizePageAspectRatio(pageAspectRatio)
    val safeFont = AnnotationConstraints.sanitizeFontSizeRatio(fontSizeRatio)
    val widthNorm = maxOf(
        safeFont * NEW_TEXT_NOTE_MIN_WIDTH_FONT_MULTIPLIER,
        AnnotationConstraints.MIN_TEXT_MAX_WIDTH_RATIO
    ).coerceIn(0.05f, 0.5f)
    val heightNorm = maxOf(
        safeFont * NEW_TEXT_NOTE_MIN_HEIGHT_FONT_MULTIPLIER * safeAspect,
        MIN_TEXT_VISIBLE_HEIGHT_NORM
    ).coerceIn(0.03f, 0.5f)
    return TextNoteVisibleSizeNorm(widthNorm = widthNorm, heightNorm = heightNorm)
}

internal fun estimateExistingTextNoteVisibleSize(
    note: PdfAnnotation.TextNote,
    pageAspectRatio: Float
): TextNoteVisibleSizeNorm {
    val safeAspect = sanitizePageAspectRatio(pageAspectRatio)
    val naturalBounds = AnnotationGeometry.estimateTextNoteBounds(
        note = note.copy(position = NormalizedPoint(0.0f, 0.0f)),
        pageAspectRatio = safeAspect
    )
    val minWidth = maxOf(
        note.fontSizeRatio * EXISTING_TEXT_NOTE_MIN_WIDTH_FONT_MULTIPLIER,
        MIN_TEXT_VISIBLE_WIDTH_NORM
    )
    val minHeight = maxOf(
        note.fontSizeRatio * EXISTING_TEXT_NOTE_MIN_HEIGHT_FONT_MULTIPLIER * safeAspect,
        MIN_TEXT_VISIBLE_HEIGHT_NORM
    )
    val widthNorm = maxOf(naturalBounds.width, minWidth).coerceIn(0.05f, 0.95f)
    val heightNorm = maxOf(naturalBounds.height, minHeight).coerceIn(0.03f, 0.95f)
    return TextNoteVisibleSizeNorm(widthNorm = widthNorm, heightNorm = heightNorm)
}

internal fun clampNewTextNotePosition(
    rawPosition: NormalizedPoint,
    fontSizeRatio: Float,
    pageAspectRatio: Float
): NormalizedPoint {
    val size = estimateNewTextNoteVisibleSize(fontSizeRatio, pageAspectRatio)
    return clampTextNotePositionToVisibleBounds(rawPosition.x, rawPosition.y, size)
}

internal fun clampExistingTextNotePosition(
    rawX: Float,
    rawY: Float,
    note: PdfAnnotation.TextNote,
    pageAspectRatio: Float
): NormalizedPoint {
    val size = estimateExistingTextNoteVisibleSize(note, pageAspectRatio)
    return clampTextNotePositionToVisibleBounds(rawX, rawY, size)
}

internal fun clampTextNotePositionToVisibleBounds(
    rawX: Float,
    rawY: Float,
    visibleSize: TextNoteVisibleSizeNorm
): NormalizedPoint {
    val maxX = (1.0f - visibleSize.widthNorm).coerceIn(0.0f, 1.0f)
    val maxY = (1.0f - visibleSize.heightNorm).coerceIn(0.0f, 1.0f)
    val safeX = if (rawX.isFinite()) rawX.coerceIn(0.0f, maxX) else 0.0f
    val safeY = if (rawY.isFinite()) rawY.coerceIn(0.0f, maxY) else 0.0f
    return NormalizedPoint(x = safeX, y = safeY, pressure = null)
}

private fun findTopmostClampedTextNoteAt(
    annotations: List<PdfAnnotation>,
    point: NormalizedPoint,
    pageAspectRatio: Float
): PdfAnnotation.TextNote? {
    val textNotes = annotations.filterIsInstance<PdfAnnotation.TextNote>()
    if (textNotes.isEmpty()) return null
    val clampedById = textNotes.associateBy { it.id }
    val clampedNotes = textNotes.map { note ->
        val clampedPos = clampExistingTextNotePosition(
            rawX = note.position.x,
            rawY = note.position.y,
            note = note,
            pageAspectRatio = pageAspectRatio
        )
        if (clampedPos == note.position) note else note.copy(position = clampedPos)
    }
    val hit = AnnotationHitTester.findTopmostTextNoteAt(
        annotations = clampedNotes,
        point = point,
        pageAspectRatio = pageAspectRatio
    ) ?: return null
    return clampedById[hit.id]
}

private fun sanitizePageAspectRatio(pageAspectRatio: Float): Float =
    if (pageAspectRatio.isFinite() && pageAspectRatio > 0.0f) {
        pageAspectRatio.coerceIn(0.2f, 5.0f)
    } else {
        0.75f
    }

private val ANNOTATION_RENDER_ORDER: Comparator<PdfAnnotation> =
    compareBy<PdfAnnotation>({ it.zOrder }, { it.createdAt })

private const val MIN_NORM_POINT_DELTA: Float = 0.0005f
private const val MIN_SHAPE_DRAG_PX: Float = 2.0f
private const val TEXT_LINE_SPACING_MULTIPLIER: Float = 1.15f
private const val NEW_TEXT_NOTE_MIN_WIDTH_FONT_MULTIPLIER: Float = 4.0f
private const val NEW_TEXT_NOTE_MIN_HEIGHT_FONT_MULTIPLIER: Float = 2.25f
private const val EXISTING_TEXT_NOTE_MIN_WIDTH_FONT_MULTIPLIER: Float = 2.5f
private const val EXISTING_TEXT_NOTE_MIN_HEIGHT_FONT_MULTIPLIER: Float = 2.0f
private const val MIN_TEXT_VISIBLE_WIDTH_NORM: Float = 0.08f
private const val MIN_TEXT_VISIBLE_HEIGHT_NORM: Float = 0.04f
