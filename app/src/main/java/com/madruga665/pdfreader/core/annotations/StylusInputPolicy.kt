package com.madruga665.pdfreader.core.annotations

enum class InputPointerType {
    STYLUS,
    ERASER,
    TOUCH,
    MOUSE,
    UNKNOWN
}

data class StylusInputSnapshot(
    val pointerType: InputPointerType,
    val isPrimaryPressed: Boolean,
    val isStylusSideButtonPressed: Boolean = false,
    val activeTouchPointerCount: Int = 0,
    val isFingerDrawingEnabled: Boolean = false,
    val isStylusStrokeActive: Boolean = false,
    val millisSinceLastStylusUp: Long = Long.MAX_VALUE,
    val selectedTool: AnnotationTool = AnnotationTool.PEN
)

sealed interface PointerRoutingDecision {
    data class Annotate(
        val effectiveTool: AnnotationTool,
        val isTemporaryEraser: Boolean
    ) : PointerRoutingDecision

    data object RejectPalm : PointerRoutingDecision

    data object PassToViewportNavigation : PointerRoutingDecision

    data class Hover(val isEraserPreview: Boolean) : PointerRoutingDecision
}

/**
 * Pure pointer routing and palm-rejection policy shared by the page overlay and viewport
 * (RN-01, RN-02, RN-03, RN-04, RN-05, RN-08, RF-09, RF-18).
 */
object StylusInputPolicy {

    const val PALM_COOLDOWN_MS: Long = 150L

    fun decide(snapshot: StylusInputSnapshot): PointerRoutingDecision {
        return when (snapshot.pointerType) {
            InputPointerType.ERASER -> {
                if (snapshot.isPrimaryPressed) {
                    PointerRoutingDecision.Annotate(
                        effectiveTool = AnnotationTool.ERASER,
                        isTemporaryEraser = snapshot.selectedTool != AnnotationTool.ERASER
                    )
                } else {
                    PointerRoutingDecision.Hover(isEraserPreview = true)
                }
            }

            InputPointerType.STYLUS -> {
                if (snapshot.isStylusSideButtonPressed) {
                    if (snapshot.isPrimaryPressed) {
                        PointerRoutingDecision.Annotate(
                            effectiveTool = AnnotationTool.ERASER,
                            isTemporaryEraser = snapshot.selectedTool != AnnotationTool.ERASER
                        )
                    } else {
                        PointerRoutingDecision.Hover(isEraserPreview = true)
                    }
                } else {
                    if (snapshot.isPrimaryPressed) {
                        PointerRoutingDecision.Annotate(
                            effectiveTool = snapshot.selectedTool,
                            isTemporaryEraser = false
                        )
                    } else {
                        PointerRoutingDecision.Hover(
                            isEraserPreview = snapshot.selectedTool == AnnotationTool.ERASER
                        )
                    }
                }
            }

            InputPointerType.TOUCH -> {
                if (isPalmRejectionActive(snapshot.isStylusStrokeActive, snapshot.millisSinceLastStylusUp)) {
                    PointerRoutingDecision.RejectPalm
                } else if (!snapshot.isFingerDrawingEnabled) {
                    PointerRoutingDecision.PassToViewportNavigation
                } else if (snapshot.activeTouchPointerCount >= 2) {
                    PointerRoutingDecision.PassToViewportNavigation
                } else if (snapshot.isPrimaryPressed) {
                    PointerRoutingDecision.Annotate(
                        effectiveTool = snapshot.selectedTool,
                        isTemporaryEraser = false
                    )
                } else {
                    PointerRoutingDecision.PassToViewportNavigation
                }
            }

            InputPointerType.MOUSE,
            InputPointerType.UNKNOWN -> PointerRoutingDecision.PassToViewportNavigation
        }
    }

    fun isPalmRejectionActive(
        isStylusStrokeActive: Boolean,
        millisSinceLastStylusUp: Long
    ): Boolean = isStylusStrokeActive || millisSinceLastStylusUp < PALM_COOLDOWN_MS

    fun shouldCancelActiveFingerStroke(
        isFingerDrawingEnabled: Boolean,
        activeTouchPointerCount: Int,
        isStylusPresent: Boolean
    ): Boolean = !isFingerDrawingEnabled || isStylusPresent || activeTouchPointerCount >= 2

    fun shouldBlockViewportScroll(
        isFingerDrawingEnabled: Boolean,
        isStylusStrokeActive: Boolean,
        millisSinceLastStylusUp: Long,
        activeTouchPointerCount: Int
    ): Boolean {
        if (isPalmRejectionActive(isStylusStrokeActive, millisSinceLastStylusUp)) {
            return true
        }
        return isFingerDrawingEnabled && activeTouchPointerCount <= 1
    }

    fun shouldPauseAutoScroll(decision: PointerRoutingDecision): Boolean =
        decision is PointerRoutingDecision.Annotate
}
