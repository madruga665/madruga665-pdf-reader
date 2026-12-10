package com.madruga665.pdfreader.core.annotations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StylusInputPolicyTest {

    @Test
    fun `stylus draws immediately with selected tool even when finger drawing is disabled (RN-02)`() {
        val decision = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.STYLUS,
                isPrimaryPressed = true,
                isStylusSideButtonPressed = false,
                activeTouchPointerCount = 0,
                isFingerDrawingEnabled = false,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = Long.MAX_VALUE,
                selectedTool = AnnotationTool.PEN
            )
        )

        assertEquals(
            PointerRoutingDecision.Annotate(
                effectiveTool = AnnotationTool.PEN,
                isTemporaryEraser = false
            ),
            decision
        )
        assertTrue(StylusInputPolicy.shouldPauseAutoScroll(decision))
    }

    @Test
    fun `finger touch passes to viewport navigation when finger drawing is disabled (RN-01)`() {
        val decision = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.TOUCH,
                isPrimaryPressed = true,
                isStylusSideButtonPressed = false,
                activeTouchPointerCount = 1,
                isFingerDrawingEnabled = false,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = 500L,
                selectedTool = AnnotationTool.PEN
            )
        )

        assertEquals(PointerRoutingDecision.PassToViewportNavigation, decision)
        assertFalse(StylusInputPolicy.shouldPauseAutoScroll(decision))
    }

    @Test
    fun `palm touch is rejected during active stylus stroke and within 150ms cooldown (RN-03)`() {
        assertEquals(150L, StylusInputPolicy.PALM_COOLDOWN_MS)

        // Touch while stylus stroke is active -> RejectPalm (even if finger drawing is enabled)
        val duringStylus = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.TOUCH,
                isPrimaryPressed = true,
                isStylusSideButtonPressed = false,
                activeTouchPointerCount = 1,
                isFingerDrawingEnabled = true,
                isStylusStrokeActive = true,
                millisSinceLastStylusUp = 0L,
                selectedTool = AnnotationTool.PEN
            )
        )
        assertEquals(PointerRoutingDecision.RejectPalm, duringStylus)

        // Touch 149ms after stylus lift -> still within cooldown -> RejectPalm
        val insideCooldown = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.TOUCH,
                isPrimaryPressed = true,
                isStylusSideButtonPressed = false,
                activeTouchPointerCount = 1,
                isFingerDrawingEnabled = false,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = 149L,
                selectedTool = AnnotationTool.PEN
            )
        )
        assertEquals(PointerRoutingDecision.RejectPalm, insideCooldown)

        // Touch at exactly 150ms after stylus lift -> cooldown expired -> navigation resumes
        val afterCooldown = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.TOUCH,
                isPrimaryPressed = true,
                isStylusSideButtonPressed = false,
                activeTouchPointerCount = 1,
                isFingerDrawingEnabled = false,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = 150L,
                selectedTool = AnnotationTool.PEN
            )
        )
        assertEquals(PointerRoutingDecision.PassToViewportNavigation, afterCooldown)
    }

    @Test
    fun `finger drawing mode annotates with 1 finger and yields to navigation with 2 or more fingers (RN-04)`() {
        val singleFinger = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.TOUCH,
                isPrimaryPressed = true,
                isStylusSideButtonPressed = false,
                activeTouchPointerCount = 1,
                isFingerDrawingEnabled = true,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = 1000L,
                selectedTool = AnnotationTool.HIGHLIGHTER
            )
        )
        assertEquals(
            PointerRoutingDecision.Annotate(
                effectiveTool = AnnotationTool.HIGHLIGHTER,
                isTemporaryEraser = false
            ),
            singleFinger
        )

        val twoFingers = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.TOUCH,
                isPrimaryPressed = true,
                isStylusSideButtonPressed = false,
                activeTouchPointerCount = 2,
                isFingerDrawingEnabled = true,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = 1000L,
                selectedTool = AnnotationTool.HIGHLIGHTER
            )
        )
        assertEquals(PointerRoutingDecision.PassToViewportNavigation, twoFingers)

        // Transitioning from 1 to 2 fingers cancels unfinished finger stroke
        assertTrue(
            StylusInputPolicy.shouldCancelActiveFingerStroke(
                isFingerDrawingEnabled = true,
                activeTouchPointerCount = 2,
                isStylusPresent = false
            )
        )
        assertFalse(
            StylusInputPolicy.shouldCancelActiveFingerStroke(
                isFingerDrawingEnabled = true,
                activeTouchPointerCount = 1,
                isStylusPresent = false
            )
        )
        // Stylus arriving cancels active finger stroke
        assertTrue(
            StylusInputPolicy.shouldCancelActiveFingerStroke(
                isFingerDrawingEnabled = true,
                activeTouchPointerCount = 1,
                isStylusPresent = true
            )
        )
    }

    @Test
    fun `stylus side button and eraser tail activate temporary eraser without changing selectedTool (RN-08 RF-09)`() {
        // S Pen side button held while PEN is selected -> temporary eraser
        val sideButtonWithPen = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.STYLUS,
                isPrimaryPressed = true,
                isStylusSideButtonPressed = true,
                activeTouchPointerCount = 0,
                isFingerDrawingEnabled = false,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = Long.MAX_VALUE,
                selectedTool = AnnotationTool.PEN
            )
        )
        assertEquals(
            PointerRoutingDecision.Annotate(
                effectiveTool = AnnotationTool.ERASER,
                isTemporaryEraser = true
            ),
            sideButtonWithPen
        )

        // Stylus eraser tail while HIGHLIGHTER is selected -> temporary eraser
        val eraserTailWithHighlighter = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.ERASER,
                isPrimaryPressed = true,
                isStylusSideButtonPressed = false,
                activeTouchPointerCount = 0,
                isFingerDrawingEnabled = false,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = Long.MAX_VALUE,
                selectedTool = AnnotationTool.HIGHLIGHTER
            )
        )
        assertEquals(
            PointerRoutingDecision.Annotate(
                effectiveTool = AnnotationTool.ERASER,
                isTemporaryEraser = true
            ),
            eraserTailWithHighlighter
        )

        // When ERASER is already the selected tool, isTemporaryEraser is false
        val sideButtonWithEraser = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.STYLUS,
                isPrimaryPressed = true,
                isStylusSideButtonPressed = true,
                activeTouchPointerCount = 0,
                isFingerDrawingEnabled = false,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = Long.MAX_VALUE,
                selectedTool = AnnotationTool.ERASER
            )
        )
        assertEquals(
            PointerRoutingDecision.Annotate(
                effectiveTool = AnnotationTool.ERASER,
                isTemporaryEraser = false
            ),
            sideButtonWithEraser
        )

        // Releasing side button returns immediately to selected tool (PEN)
        val releasedSideButton = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.STYLUS,
                isPrimaryPressed = true,
                isStylusSideButtonPressed = false,
                activeTouchPointerCount = 0,
                isFingerDrawingEnabled = false,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = Long.MAX_VALUE,
                selectedTool = AnnotationTool.PEN
            )
        )
        assertEquals(
            PointerRoutingDecision.Annotate(
                effectiveTool = AnnotationTool.PEN,
                isTemporaryEraser = false
            ),
            releasedSideButton
        )
    }

    @Test
    fun `hover reports draw vs eraser cursor preview without triggering annotation (RF-18)`() {
        // Stylus hovering with PEN -> draw preview
        val hoverDraw = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.STYLUS,
                isPrimaryPressed = false,
                isStylusSideButtonPressed = false,
                activeTouchPointerCount = 0,
                isFingerDrawingEnabled = false,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = Long.MAX_VALUE,
                selectedTool = AnnotationTool.PEN
            )
        )
        assertEquals(PointerRoutingDecision.Hover(isEraserPreview = false), hoverDraw)
        assertFalse(StylusInputPolicy.shouldPauseAutoScroll(hoverDraw))

        // Stylus hovering with side button pressed -> eraser preview
        val hoverSideButton = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.STYLUS,
                isPrimaryPressed = false,
                isStylusSideButtonPressed = true,
                activeTouchPointerCount = 0,
                isFingerDrawingEnabled = false,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = Long.MAX_VALUE,
                selectedTool = AnnotationTool.PEN
            )
        )
        assertEquals(PointerRoutingDecision.Hover(isEraserPreview = true), hoverSideButton)

        // Stylus eraser tail hovering -> eraser preview
        val hoverEraserTail = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.ERASER,
                isPrimaryPressed = false,
                isStylusSideButtonPressed = false,
                activeTouchPointerCount = 0,
                isFingerDrawingEnabled = false,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = Long.MAX_VALUE,
                selectedTool = AnnotationTool.RECTANGLE
            )
        )
        assertEquals(PointerRoutingDecision.Hover(isEraserPreview = true), hoverEraserTail)

        // Stylus hovering when ERASER tool is selected -> eraser preview
        val hoverEraserSelected = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.STYLUS,
                isPrimaryPressed = false,
                isStylusSideButtonPressed = false,
                activeTouchPointerCount = 0,
                isFingerDrawingEnabled = false,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = Long.MAX_VALUE,
                selectedTool = AnnotationTool.ERASER
            )
        )
        assertEquals(PointerRoutingDecision.Hover(isEraserPreview = true), hoverEraserSelected)
    }

    @Test
    fun `mouse unknown and viewport scroll blocking behave safely`() {
        val mouse = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.MOUSE,
                isPrimaryPressed = true,
                isStylusSideButtonPressed = false,
                activeTouchPointerCount = 0,
                isFingerDrawingEnabled = false,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = Long.MAX_VALUE,
                selectedTool = AnnotationTool.PEN
            )
        )
        assertEquals(PointerRoutingDecision.PassToViewportNavigation, mouse)

        val unknown = StylusInputPolicy.decide(
            StylusInputSnapshot(
                pointerType = InputPointerType.UNKNOWN,
                isPrimaryPressed = true,
                isStylusSideButtonPressed = false,
                activeTouchPointerCount = 0,
                isFingerDrawingEnabled = true,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = Long.MAX_VALUE,
                selectedTool = AnnotationTool.PEN
            )
        )
        assertEquals(PointerRoutingDecision.PassToViewportNavigation, unknown)

        // Viewport scroll blocked during stylus stroke, during palm cooldown, or 1-finger draw mode
        assertTrue(
            StylusInputPolicy.shouldBlockViewportScroll(
                isFingerDrawingEnabled = false,
                isStylusStrokeActive = true,
                millisSinceLastStylusUp = 0L,
                activeTouchPointerCount = 1
            )
        )
        assertTrue(
            StylusInputPolicy.shouldBlockViewportScroll(
                isFingerDrawingEnabled = false,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = 80L,
                activeTouchPointerCount = 1
            )
        )
        assertTrue(
            StylusInputPolicy.shouldBlockViewportScroll(
                isFingerDrawingEnabled = true,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = 500L,
                activeTouchPointerCount = 1
            )
        )
        // 2-finger navigation allowed in finger-drawing mode
        assertFalse(
            StylusInputPolicy.shouldBlockViewportScroll(
                isFingerDrawingEnabled = true,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = 500L,
                activeTouchPointerCount = 2
            )
        )
        // Normal finger scrolling allowed when finger-drawing mode is off and no stylus activity
        assertFalse(
            StylusInputPolicy.shouldBlockViewportScroll(
                isFingerDrawingEnabled = false,
                isStylusStrokeActive = false,
                millisSinceLastStylusUp = 500L,
                activeTouchPointerCount = 1
            )
        )
    }
}
