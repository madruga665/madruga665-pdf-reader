package com.madruga665.pdfreader.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import com.madruga665.pdfreader.core.annotations.AnnotationPalette
import com.madruga665.pdfreader.core.annotations.AnnotationTool
import com.madruga665.pdfreader.core.annotations.AnnotationToolPreferences
import com.madruga665.pdfreader.core.annotations.NormalizedPoint
import com.madruga665.pdfreader.core.annotations.PdfAnnotation
import com.madruga665.pdfreader.core.annotations.ShapeKind
import com.madruga665.pdfreader.core.annotations.StrokeKind
import com.madruga665.pdfreader.core.annotations.StylusInputPolicy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AnnotationPageOverlayGestureTest {

    // Mirrors android.view.MotionEvent button bitmask constants without depending on Android runtime.
    private companion object {
        const val BUTTON_PRIMARY = 1
        const val BUTTON_SECONDARY = 2
        const val BUTTON_TERTIARY = 4
        const val BUTTON_STYLUS_PRIMARY = 32
        const val BUTTON_STYLUS_SECONDARY = 64

        const val PAGE_WIDTH_PX = 800f
        const val PAGE_HEIGHT_PX = 1000f
        const val TOUCH_SLOP_PX = 12f
    }

    @Test
    fun `isStylusSideButtonPressed detects BUTTON_STYLUS_PRIMARY (32), SECONDARY (64), TERTIARY and ignores tip contact (0)`() {
        // Normal stylus tip contact / hover without side button
        assertFalse(isStylusSideButtonPressed(PointerType.Stylus, PointerButtons(0)))

        // Samsung S Pen side button: MotionEvent.BUTTON_STYLUS_PRIMARY (32) -> Compose isPrimaryPressed
        assertTrue(isStylusSideButtonPressed(PointerType.Stylus, PointerButtons(BUTTON_STYLUS_PRIMARY)))

        // Secondary stylus side button: MotionEvent.BUTTON_STYLUS_SECONDARY (64) -> Compose isSecondaryPressed
        assertTrue(isStylusSideButtonPressed(PointerType.Stylus, PointerButtons(BUTTON_STYLUS_SECONDARY)))

        // Tertiary button fallback
        assertTrue(isStylusSideButtonPressed(PointerType.Stylus, PointerButtons(BUTTON_TERTIARY)))

        // Combined stylus side buttons
        assertTrue(
            isStylusSideButtonPressed(
                PointerType.Stylus,
                PointerButtons(BUTTON_STYLUS_PRIMARY or BUTTON_STYLUS_SECONDARY)
            )
        )

        // Non-stylus pointers must never report stylus side button pressed
        assertFalse(isStylusSideButtonPressed(PointerType.Touch, PointerButtons(BUTTON_STYLUS_PRIMARY)))
        assertFalse(isStylusSideButtonPressed(PointerType.Mouse, PointerButtons(BUTTON_PRIMARY)))
        assertFalse(isStylusSideButtonPressed(PointerType.Mouse, PointerButtons(BUTTON_SECONDARY)))
        assertFalse(isStylusSideButtonPressed(PointerType.Eraser, PointerButtons(BUTTON_STYLUS_PRIMARY)))
        assertFalse(isStylusSideButtonPressed(PointerType.Unknown, PointerButtons(BUTTON_STYLUS_PRIMARY)))
    }

    @Test
    fun `stylus hover and contact with BUTTON_STYLUS_PRIMARY (32) show eraser preview and erase temporarily`() {
        val coordinator = AnnotationGestureCoordinatorState()
        var currentTimeMs = 1_000L
        var committedStrokes = 0
        var eraseCalls = 0
        var finishEraseCalls = 0
        var lastHover: HoverIndicatorState? = null

        val session = createSession(
            pageIndex = 0,
            coordinatorState = coordinator,
            onCommitStroke = { _, _, _ -> committedStrokes++ },
            onEraseAt = { _, _, _, _ -> eraseCalls++ },
            onFinishEraseGesture = { finishEraseCalls++ },
            onHoverIndicatorChanged = { lastHover = it },
            clockMs = { currentTimeMs }
        )

        // Hover without side button (buttonState == 0) while PEN is selected -> draw cursor preview
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 10L, type = PointerType.Stylus, pressed = false, x = 200f, y = 300f)),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertNotNull(lastHover)
        assertFalse(lastHover!!.isEraserPreview)

        // Hover with S Pen side button (BUTTON_STYLUS_PRIMARY = 32) -> eraser cursor preview (RF-18)
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 10L, type = PointerType.Stylus, pressed = false, x = 220f, y = 320f)),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(BUTTON_STYLUS_PRIMARY),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertNotNull(lastHover)
        assertTrue(lastHover!!.isEraserPreview)

        // Press with S Pen side button (32) -> temporary eraser, NOT pen stroke (RF-09, RN-08)
        val downChange = pointerChange(
            id = 10L,
            type = PointerType.Stylus,
            pressed = true,
            previousPressed = false,
            x = 220f,
            y = 320f
        )
        session.onPointerEvent(
            changes = listOf(downChange),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(BUTTON_STYLUS_PRIMARY),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertTrue(downChange.isConsumed)
        assertNull(lastHover)
        assertEquals(1, eraseCalls)
        assertEquals(0, committedStrokes)

        // Lift stylus -> finishes temporary erase and clears hover on Release (avoids residual cursor on non-hover styluses)
        currentTimeMs = 1_050L
        session.onPointerEvent(
            changes = listOf(
                pointerChange(
                    id = 10L,
                    type = PointerType.Stylus,
                    pressed = false,
                    previousPressed = true,
                    x = 240f,
                    y = 340f
                )
            ),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertEquals(1, finishEraseCalls)
        assertEquals(0, committedStrokes)
        assertNull(lastHover)

        // Subsequent hover Move with side button released immediately restores draw hover indicator
        currentTimeMs = 1_060L
        session.onPointerEvent(
            changes = listOf(
                pointerChange(
                    id = 10L,
                    type = PointerType.Stylus,
                    pressed = false,
                    previousPressed = false,
                    x = 245f,
                    y = 345f
                )
            ),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertNotNull(lastHover)
        assertFalse(lastHover!!.isEraserPreview)
    }

    @Test
    fun `reactive palm cooldown blocks viewport scroll after stylus up and unblocks automatically after 150ms`() = runTest {
        val coordinator = AnnotationGestureCoordinatorState()
        assertFalse(coordinator.isInPalmCooldown)
        assertFalse(coordinator.shouldBlockViewportScroll(isFingerDrawingEnabled = false))

        coordinator.onStylusDown()
        assertTrue(coordinator.isStylusStrokeActive)
        assertFalse(coordinator.isInPalmCooldown)
        assertTrue(coordinator.shouldBlockViewportScroll(isFingerDrawingEnabled = false))

        coordinator.onStylusUp(nowMs = 5_000L)
        assertFalse(coordinator.isStylusStrokeActive)
        assertTrue(coordinator.isInPalmCooldown)
        assertTrue(coordinator.shouldBlockViewportScroll(isFingerDrawingEnabled = false))

        // Simulate PdfDocumentViewport's LaunchedEffect palm cooldown timer
        val firstToken = coordinator.stylusUpEventToken
        val timerJob = launch {
            delay(StylusInputPolicy.PALM_COOLDOWN_MS)
            coordinator.clearPalmCooldown(expectedToken = firstToken)
        }

        advanceTimeBy(StylusInputPolicy.PALM_COOLDOWN_MS - 1L)
        runCurrent()
        assertTrue(coordinator.isInPalmCooldown)
        assertTrue(coordinator.shouldBlockViewportScroll(isFingerDrawingEnabled = false))

        advanceTimeBy(1L)
        runCurrent()
        assertFalse(coordinator.isInPalmCooldown)
        assertFalse(coordinator.shouldBlockViewportScroll(isFingerDrawingEnabled = false))
        assertTrue(timerJob.isCompleted)

        // Verify stale token from an earlier lift cannot clear a newer cooldown window
        coordinator.onStylusDown()
        coordinator.onStylusUp(nowMs = 6_000L)
        val secondToken = coordinator.stylusUpEventToken
        assertTrue(secondToken > firstToken)
        coordinator.clearPalmCooldown(expectedToken = firstToken)
        assertTrue(coordinator.isInPalmCooldown)
        assertTrue(coordinator.shouldBlockViewportScroll(isFingerDrawingEnabled = false))

        coordinator.clearPalmCooldown(expectedToken = secondToken)
        assertFalse(coordinator.isInPalmCooldown)
        assertFalse(coordinator.shouldBlockViewportScroll(isFingerDrawingEnabled = false))
    }

    @Test
    fun `global touch pointer tracking detects 2-finger gesture across distinct pages and cancels active finger stroke`() {
        val coordinator = AnnotationGestureCoordinatorState()
        var page0Committed = 0
        var page1Committed = 0

        val page0Session = createSession(
            pageIndex = 0,
            coordinatorState = coordinator,
            onCommitStroke = { _, _, _ -> page0Committed++ }
        )
        val page1Session = createSession(
            pageIndex = 1,
            coordinatorState = coordinator,
            onCommitStroke = { _, _, _ -> page1Committed++ }
        )

        // Finger 1 presses on page 0 with finger-drawing mode enabled -> starts 1-finger stroke
        val finger1Down = pointerChange(
            id = 1L,
            type = PointerType.Touch,
            pressed = true,
            previousPressed = false,
            x = 100f,
            y = 100f
        )
        page0Session.onPointerEvent(
            changes = listOf(finger1Down),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals(1, coordinator.activeTouchPointerCount)
        assertTrue(coordinator.isFingerGestureActive)
        assertTrue(coordinator.shouldBlockViewportScroll(isFingerDrawingEnabled = true))
        assertTrue(page0Session.hasActiveGesture)
        assertTrue(finger1Down.isConsumed)

        // Finger 2 presses on page 1 -> global touch count becomes 2 across pages!
        val finger2Down = pointerChange(
            id = 2L,
            type = PointerType.Touch,
            pressed = true,
            previousPressed = false,
            x = 300f,
            y = 150f
        )
        page1Session.onPointerEvent(
            changes = listOf(finger2Down),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals(2, coordinator.activeTouchPointerCount)
        assertFalse(coordinator.shouldBlockViewportScroll(isFingerDrawingEnabled = true))
        assertFalse(page1Session.hasActiveGesture)
        assertFalse(finger2Down.isConsumed)

        // Page 0 reacts to coordinator count >= 2 (via LaunchedEffect / next event) and cancels its active stroke
        page0Session.onCoordinatorStateChanged(isFingerDrawingEnabled = true)
        assertFalse(page0Session.hasActiveGesture)
        assertFalse(coordinator.isFingerGestureActive)
        assertEquals(0, page0Committed)
        assertEquals(0, page1Committed)

        // Releasing both fingers across pages returns global touch count to 0
        page0Session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 1L, type = PointerType.Touch, pressed = false, previousPressed = true, x = 100f, y = 120f)
            ),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals(1, coordinator.activeTouchPointerCount)

        page1Session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 2L, type = PointerType.Touch, pressed = false, previousPressed = true, x = 300f, y = 170f)
            ),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals(0, coordinator.activeTouchPointerCount)

        // Deduplication check: same pointer ID reported on two pages counts once
        coordinator.updatePageActiveTouchPointers(0, setOf(PointerId(7L)))
        coordinator.updatePageActiveTouchPointers(1, setOf(PointerId(7L)))
        assertEquals(1, coordinator.activeTouchPointerCount)
        coordinator.clearTouchPointersForPage(0)
        assertEquals(1, coordinator.activeTouchPointerCount)
        coordinator.clearTouchPointersForPage(1)
        assertEquals(0, coordinator.activeTouchPointerCount)
    }

    @Test
    fun `hover branch consumes concurrent Touch pointers while palm rejection is active and passes after cooldown`() {
        val coordinator = AnnotationGestureCoordinatorState()
        var currentTimeMs = 2_000L
        var committedStrokes = 0

        val session = createSession(
            pageIndex = 0,
            coordinatorState = coordinator,
            onCommitStroke = { _, _, _ -> committedStrokes++ },
            clockMs = { currentTimeMs }
        )

        // Start a stylus stroke at t = 2_000ms
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 20L, type = PointerType.Stylus, pressed = true, previousPressed = false, x = 150f, y = 150f)
            ),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertTrue(coordinator.isStylusStrokeActive)

        // Lift stylus into Hover at t = 2_050ms while a palm Touch pointer is present in event.changes
        currentTimeMs = 2_050L
        val palmOnLift = pointerChange(id = 99L, type = PointerType.Touch, pressed = true, x = 500f, y = 600f)
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 20L, type = PointerType.Stylus, pressed = false, previousPressed = true, x = 160f, y = 160f),
                palmOnLift
            ),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertEquals(1, committedStrokes)
        assertTrue("Palm touch present during stylus lift->Hover must be consumed", palmOnLift.isConsumed)

        // Subsequent Hover event 100ms after lift (inside 150ms palm cooldown) -> palm Touch still consumed
        currentTimeMs = 2_150L
        val palmDuringCooldown = pointerChange(id = 99L, type = PointerType.Touch, pressed = true, x = 505f, y = 605f)
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 20L, type = PointerType.Stylus, pressed = false, x = 165f, y = 165f),
                palmDuringCooldown
            ),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertTrue("Palm touch during 150ms cooldown Hover must be consumed", palmDuringCooldown.isConsumed)

        // Subsequent Hover event 200ms after lift (after 150ms palm cooldown) -> Touch is NOT consumed
        currentTimeMs = 2_250L
        val touchAfterCooldown = pointerChange(id = 99L, type = PointerType.Touch, pressed = true, x = 510f, y = 610f)
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 20L, type = PointerType.Stylus, pressed = false, x = 170f, y = 170f),
                touchAfterCooldown
            ),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertFalse("Touch after palm cooldown expires must not be consumed in Hover", touchAfterCooldown.isConsumed)
    }

    @Test
    fun `dispose cleans up active stylus and finger state without leaking palm lock or other pages`() {
        val coordinator = AnnotationGestureCoordinatorState()
        var finishEraseCount = 0
        var cancelEraseCount = 0
        var lastHover: HoverIndicatorState? = HoverIndicatorState(Offset(10f, 10f), isEraserPreview = false)

        val page0 = createSession(
            pageIndex = 0,
            coordinatorState = coordinator,
            onFinishEraseGesture = { finishEraseCount++ },
            onCancelEraseGesture = { cancelEraseCount++ },
            onHoverIndicatorChanged = { lastHover = it }
        )

        // Start a stylus erase gesture on page 0 and then dispose (simulates rotation / LazyColumn recycling)
        page0.onPointerEvent(
            changes = listOf(
                pointerChange(id = 30L, type = PointerType.Eraser, pressed = true, previousPressed = false, x = 200f, y = 200f)
            ),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertTrue(coordinator.isStylusStrokeActive)
        assertTrue(page0.hasActiveGesture)

        page0.dispose()
        assertFalse(coordinator.isStylusStrokeActive)
        assertFalse(coordinator.isInPalmCooldown)
        assertFalse(coordinator.isAnnotationGestureActive)
        assertFalse(coordinator.shouldBlockViewportScroll(isFingerDrawingEnabled = false))
        assertFalse(page0.hasActiveGesture)
        assertNull(lastHover)
        assertEquals(1, finishEraseCount)
        assertEquals(0, cancelEraseCount)

        // Verify disposing an idle page does not clear another page's active stylus stroke
        val page1 = createSession(pageIndex = 1, coordinatorState = coordinator)
        page1.onPointerEvent(
            changes = listOf(
                pointerChange(id = 31L, type = PointerType.Stylus, pressed = true, previousPressed = false, x = 100f, y = 100f)
            ),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertTrue(coordinator.isStylusStrokeActive)
        page0.dispose()
        assertTrue("Disposing idle page 0 must not clear page 1's active stylus stroke", coordinator.isStylusStrokeActive)
        page1.dispose()
        assertFalse(coordinator.isStylusStrokeActive)

        // Verify finger gesture + touch pointers are also cleaned up on dispose
        page0.onPointerEvent(
            changes = listOf(
                pointerChange(id = 40L, type = PointerType.Touch, pressed = true, previousPressed = false, x = 100f, y = 100f)
            ),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertTrue(coordinator.isFingerGestureActive)
        assertEquals(1, coordinator.activeTouchPointerCount)

        page0.dispose()
        assertFalse(coordinator.isFingerGestureActive)
        assertEquals(0, coordinator.activeTouchPointerCount)
    }

    @Test
    fun `single-finger erase interrupted by second finger invokes onCancelEraseGesture instead of onFinishEraseGesture`() {
        val coordinator = AnnotationGestureCoordinatorState()
        var eraseCalls = 0
        var finishEraseCalls = 0
        var cancelEraseCalls = 0

        val session = createSession(
            pageIndex = 0,
            coordinatorState = coordinator,
            onEraseAt = { _, _, _, _ -> eraseCalls++ },
            onFinishEraseGesture = { finishEraseCalls++ },
            onCancelEraseGesture = { cancelEraseCalls++ }
        )

        // Finger 1 starts erasing in finger-drawing mode
        val finger1Down = pointerChange(
            id = 50L,
            type = PointerType.Touch,
            pressed = true,
            previousPressed = false,
            x = 250f,
            y = 250f
        )
        session.onPointerEvent(
            changes = listOf(finger1Down),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.ERASER,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals(1, eraseCalls)
        assertTrue(session.hasActiveGesture)
        assertTrue(coordinator.isFingerGestureActive)

        // Finger 2 lands (transition to 2-finger pinch/scroll) -> must call onCancelEraseGesture, NOT onFinishEraseGesture
        val finger1Move = pointerChange(id = 50L, type = PointerType.Touch, pressed = true, x = 255f, y = 255f)
        val finger2Down = pointerChange(
            id = 51L,
            type = PointerType.Touch,
            pressed = true,
            previousPressed = false,
            x = 400f,
            y = 400f
        )
        session.onPointerEvent(
            changes = listOf(finger1Move, finger2Down),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.ERASER,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )

        assertEquals(1, cancelEraseCalls)
        assertEquals(0, finishEraseCalls)
        assertFalse(session.hasActiveGesture)
        assertFalse(coordinator.isFingerGestureActive)
        assertFalse(finger1Move.isConsumed)
        assertFalse(finger2Down.isConsumed)
    }

    @Test
    fun `cross-page second finger cancels active single-finger erase via onCancelEraseGesture`() {
        val coordinator = AnnotationGestureCoordinatorState()
        var finishEraseCalls = 0
        var cancelEraseCalls = 0

        val page0 = createSession(
            pageIndex = 0,
            coordinatorState = coordinator,
            onFinishEraseGesture = { finishEraseCalls++ },
            onCancelEraseGesture = { cancelEraseCalls++ }
        )
        val page1 = createSession(
            pageIndex = 1,
            coordinatorState = coordinator
        )

        page0.onPointerEvent(
            changes = listOf(
                pointerChange(id = 70L, type = PointerType.Touch, pressed = true, previousPressed = false, x = 200f, y = 200f)
            ),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.ERASER,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertTrue(page0.hasActiveGesture)

        // Second finger touches down on page 1 -> global touch count becomes 2
        val page1Touch = pointerChange(
            id = 71L,
            type = PointerType.Touch,
            pressed = true,
            previousPressed = false,
            x = 200f,
            y = 100f
        )
        page1.onPointerEvent(
            changes = listOf(page1Touch),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.ERASER,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals(2, coordinator.activeTouchPointerCount)
        assertFalse(page1Touch.isConsumed)
        assertFalse(page1.hasActiveGesture)

        // Page 0 cancels active erase without committing deletion
        page0.onCoordinatorStateChanged(isFingerDrawingEnabled = true)
        assertEquals(1, cancelEraseCalls)
        assertEquals(0, finishEraseCalls)
        assertFalse(page0.hasActiveGesture)
        assertFalse(coordinator.isFingerGestureActive)
    }

    @Test
    fun `text tool tap delegates hit testing to AnnotationHitTester respecting zOrder and pageAspectRatio`() {
        val coordinator = AnnotationGestureCoordinatorState()
        var editedNoteId: String? = null
        var createdCount = 0

        val bottomNote = PdfAnnotation.TextNote(
            id = "note-bottom",
            documentId = "doc-1",
            pageIndex = 0,
            colorArgb = AnnotationPalette.INK_BLACK,
            strokeWidthRatio = 0.0045f,
            opacity = 1.0f,
            zOrder = 1,
            createdAt = 100L,
            updatedAt = 100L,
            position = NormalizedPoint(0.2f, 0.2f),
            text = "Nota inferior",
            fontSizeRatio = 0.03f,
            maxWidthRatio = 0.45f
        )
        val topNote = bottomNote.copy(
            id = "note-top",
            zOrder = 2,
            createdAt = 200L,
            updatedAt = 200L,
            text = "Nota superior"
        )

        val session = createSession(
            pageIndex = 0,
            coordinatorState = coordinator,
            onCreateTextNote = { _, _ -> createdCount++ },
            onEditTextNote = { editedNoteId = it }
        )

        val tapX = 0.25f * PAGE_WIDTH_PX
        val tapY = 0.22f * PAGE_HEIGHT_PX
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 60L, type = PointerType.Stylus, pressed = true, previousPressed = false, x = tapX, y = tapY)
            ),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(bottomNote, topNote),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 60L, type = PointerType.Stylus, pressed = false, previousPressed = true, x = tapX, y = tapY)
            ),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(bottomNote, topNote),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )

        assertEquals("note-top", editedNoteId)
        assertEquals(0, createdCount)
    }

    @Test
    fun `onCancelPointerInput synthetic Touch release terminates active stylus stroke, unlocks scroll after 150ms cooldown, clears draft and allows next stroke`() = runTest {
        val coordinator = AnnotationGestureCoordinatorState()
        var currentTimeMs = 10_000L
        val committedStrokes = mutableListOf<List<NormalizedPoint>>()
        var liveDraft: LiveStrokeDraft? = null

        val session = createSession(
            pageIndex = 0,
            coordinatorState = coordinator,
            onCommitStroke = { _, _, points -> committedStrokes += points },
            onLiveStrokeDraftChanged = { liveDraft = it },
            clockMs = { currentTimeMs }
        )

        // Start active stylus PEN stroke with PointerId(100L)
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 100L, type = PointerType.Stylus, pressed = true, previousPressed = false, x = 120f, y = 180f)
            ),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 100L, type = PointerType.Stylus, pressed = true, previousPressed = true, x = 220f, y = 260f)
            ),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertTrue(coordinator.isStylusStrokeActive)
        assertTrue(session.hasActiveGesture)
        assertNotNull(liveDraft)
        assertEquals(2, liveDraft!!.points.size)
        assertTrue(coordinator.shouldBlockViewportScroll(isFingerDrawingEnabled = false))

        // Compose UI 1.7.5 SuspendingPointerInputModifierNodeImpl.onCancelPointerInput() synthesizes
        // a PointerInputChange with the stylus PointerId, pressed = false, previousPressed = true,
        // isInitiallyConsumed = true, and default type = PointerType.Touch.
        currentTimeMs = 10_040L
        val syntheticCancel = pointerChange(
            id = 100L,
            type = PointerType.Touch,
            pressed = false,
            previousPressed = true,
            x = 220f,
            y = 260f,
            isInitiallyConsumed = true
        )
        session.onPointerEvent(
            changes = listOf(syntheticCancel),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )

        assertTrue(syntheticCancel.isConsumed)
        assertFalse(coordinator.isStylusStrokeActive)
        assertFalse(session.hasActiveGesture)
        assertNull("Canceled stylus stroke must not leave a frozen live draft", liveDraft)
        assertEquals(0, committedStrokes.size)

        // Reactive 150ms palm cooldown must stay active immediately after cancel and unlock automatically after 150ms
        assertTrue(coordinator.isInPalmCooldown)
        assertTrue(coordinator.shouldBlockViewportScroll(isFingerDrawingEnabled = false))
        assertTrue(coordinator.shouldBlockViewportScroll(isFingerDrawingEnabled = false, nowMs = currentTimeMs + 100L))

        val cooldownToken = coordinator.stylusUpEventToken
        val cooldownJob = launch {
            delay(StylusInputPolicy.PALM_COOLDOWN_MS)
            coordinator.clearPalmCooldown(expectedToken = cooldownToken)
        }

        advanceTimeBy(StylusInputPolicy.PALM_COOLDOWN_MS - 1L)
        runCurrent()
        assertTrue(coordinator.isInPalmCooldown)
        assertTrue(coordinator.shouldBlockViewportScroll(isFingerDrawingEnabled = false))

        advanceTimeBy(1L)
        runCurrent()
        assertTrue(cooldownJob.isCompleted)
        assertFalse(coordinator.isInPalmCooldown)
        assertFalse(coordinator.shouldBlockViewportScroll(isFingerDrawingEnabled = false))
        assertFalse(
            coordinator.shouldBlockViewportScroll(
                isFingerDrawingEnabled = false,
                nowMs = currentTimeMs + StylusInputPolicy.PALM_COOLDOWN_MS
            )
        )

        // Next stylus touch with a brand-new PointerId(101L) must draw and commit normally
        currentTimeMs = 10_300L
        val nextDown = pointerChange(id = 101L, type = PointerType.Stylus, pressed = true, previousPressed = false, x = 300f, y = 400f)
        session.onPointerEvent(
            changes = listOf(nextDown),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertTrue(nextDown.isConsumed)
        assertTrue(coordinator.isStylusStrokeActive)
        assertTrue(session.hasActiveGesture)
        assertNotNull(liveDraft)
        assertEquals(1, liveDraft!!.points.size)

        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 101L, type = PointerType.Stylus, pressed = true, previousPressed = true, x = 360f, y = 460f)
            ),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertEquals(2, liveDraft!!.points.size)

        currentTimeMs = 10_350L
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 101L, type = PointerType.Stylus, pressed = false, previousPressed = true, x = 360f, y = 460f)
            ),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertNull(liveDraft)
        assertFalse(coordinator.isStylusStrokeActive)
        assertFalse(session.hasActiveGesture)
        assertEquals(1, committedStrokes.size)
        assertEquals(2, committedStrokes.first().size)
    }

    @Test
    fun `onCancelPointerInput synthetic Touch release finishes active stylus eraser gesture without leaking palm lock`() {
        val coordinator = AnnotationGestureCoordinatorState()
        var currentTimeMs = 20_000L
        var eraseCalls = 0
        var finishEraseCalls = 0
        var cancelEraseCalls = 0
        var committedStrokes = 0

        val session = createSession(
            pageIndex = 0,
            coordinatorState = coordinator,
            onCommitStroke = { _, _, _ -> committedStrokes++ },
            onEraseAt = { _, _, _, _ -> eraseCalls++ },
            onFinishEraseGesture = { finishEraseCalls++ },
            onCancelEraseGesture = { cancelEraseCalls++ },
            clockMs = { currentTimeMs }
        )

        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 110L, type = PointerType.Eraser, pressed = true, previousPressed = false, x = 200f, y = 200f)
            ),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertEquals(1, eraseCalls)
        assertTrue(coordinator.isStylusStrokeActive)
        assertTrue(session.hasActiveGesture)

        // Synthetic cancel event from Compose onCancelPointerInput() (type defaults to Touch, consumed = true)
        currentTimeMs = 20_050L
        val syntheticCancel = pointerChange(
            id = 110L,
            type = PointerType.Touch,
            pressed = false,
            previousPressed = true,
            x = 200f,
            y = 200f,
            isInitiallyConsumed = true
        )
        session.onPointerEvent(
            changes = listOf(syntheticCancel),
            eventType = PointerEventType.Unknown,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )

        assertTrue(syntheticCancel.isConsumed)
        assertEquals(1, finishEraseCalls)
        assertEquals(0, cancelEraseCalls)
        assertFalse(coordinator.isStylusStrokeActive)
        assertFalse(session.hasActiveGesture)
        assertTrue(coordinator.isInPalmCooldown)
        assertTrue(coordinator.shouldBlockViewportScroll(isFingerDrawingEnabled = false, nowMs = currentTimeMs + 50L))
        assertFalse(
            coordinator.shouldBlockViewportScroll(
                isFingerDrawingEnabled = false,
                nowMs = currentTimeMs + StylusInputPolicy.PALM_COOLDOWN_MS
            )
        )

        // Next stylus stroke with a new PointerId(111L) draws and commits normally
        currentTimeMs = 20_300L
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 111L, type = PointerType.Stylus, pressed = true, previousPressed = false, x = 150f, y = 150f)
            ),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 111L, type = PointerType.Stylus, pressed = false, previousPressed = true, x = 180f, y = 180f)
            ),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertEquals(1, committedStrokes)
        assertFalse(coordinator.isStylusStrokeActive)
        assertFalse(session.hasActiveGesture)
    }

    @Test
    fun `new stylus PointerId arriving while previous stylus gesture is still open cleans up stale gesture and starts new stroke`() {
        val coordinator = AnnotationGestureCoordinatorState()
        var currentTimeMs = 30_000L
        val committedStrokes = mutableListOf<List<NormalizedPoint>>()
        var liveDraft: LiveStrokeDraft? = null
        var finishEraseCalls = 0

        val session = createSession(
            pageIndex = 0,
            coordinatorState = coordinator,
            onCommitStroke = { _, _, points -> committedStrokes += points },
            onFinishEraseGesture = { finishEraseCalls++ },
            onLiveStrokeDraftChanged = { liveDraft = it },
            clockMs = { currentTimeMs }
        )

        // Start stylus stroke with PointerId(120L) and intentionally omit its release/cancel
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 120L, type = PointerType.Stylus, pressed = true, previousPressed = false, x = 100f, y = 100f)
            ),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 120L, type = PointerType.Stylus, pressed = true, previousPressed = true, x = 160f, y = 160f)
            ),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertEquals(2, liveDraft!!.points.size)

        // New stylus touch with PointerId(121L) arrives -> must clean up stale PointerId(120L) and start new stroke
        currentTimeMs = 30_100L
        val replacementDown = pointerChange(
            id = 121L,
            type = PointerType.Stylus,
            pressed = true,
            previousPressed = false,
            x = 400f,
            y = 500f
        )
        session.onPointerEvent(
            changes = listOf(replacementDown),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertTrue(replacementDown.isConsumed)
        assertTrue(coordinator.isStylusStrokeActive)
        assertTrue(session.hasActiveGesture)
        assertNotNull(liveDraft)
        assertEquals(1, liveDraft!!.points.size)
        assertEquals(0.5f, liveDraft!!.points.first().x, 0.001f)
        assertEquals(0.5f, liveDraft!!.points.first().y, 0.001f)

        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 121L, type = PointerType.Stylus, pressed = true, previousPressed = true, x = 480f, y = 600f)
            ),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 121L, type = PointerType.Stylus, pressed = false, previousPressed = true, x = 480f, y = 600f)
            ),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertEquals(1, committedStrokes.size)
        assertEquals(2, committedStrokes.first().size)
        assertEquals(0.5f, committedStrokes.first().first().x, 0.001f)
        assertNull(liveDraft)

        // Also verify a stale Eraser gesture is finalized via onFinishEraseGesture when a new stylus PointerId arrives
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 130L, type = PointerType.Eraser, pressed = true, previousPressed = false, x = 200f, y = 200f)
            ),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 131L, type = PointerType.Stylus, pressed = true, previousPressed = false, x = 320f, y = 400f)
            ),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertEquals(1, finishEraseCalls)
        assertNotNull(liveDraft)
        assertEquals(1, liveDraft!!.points.size)
    }

    @Test
    fun `stylus Release clears HoverIndicatorState and subsequent Enter or Move restores it`() {
        val coordinator = AnnotationGestureCoordinatorState()
        var lastHover: HoverIndicatorState? = null

        val session = createSession(
            pageIndex = 0,
            coordinatorState = coordinator,
            onHoverIndicatorChanged = { lastHover = it }
        )

        // Hover Move sets indicator
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 140L, type = PointerType.Stylus, pressed = false, x = 120f, y = 240f)
            ),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertNotNull(lastHover)
        assertEquals(Offset(120f, 240f), lastHover!!.positionPx)

        // Press hides hover indicator while drawing
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 140L, type = PointerType.Stylus, pressed = true, previousPressed = false, x = 120f, y = 240f)
            ),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertNull(lastHover)

        // Release must keep HoverIndicatorState cleared (no residual cursor on non-hover styluses)
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 140L, type = PointerType.Stylus, pressed = false, previousPressed = true, x = 150f, y = 280f)
            ),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertNull(lastHover)

        // Hover-capable hardware emits Enter/Move next, immediately restoring the hover indicator
        session.onPointerEvent(
            changes = listOf(
                pointerChange(id = 140L, type = PointerType.Stylus, pressed = false, previousPressed = false, x = 160f, y = 290f)
            ),
            eventType = PointerEventType.Enter,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false
        )
        assertNotNull(lastHover)
        assertEquals(Offset(160f, 290f), lastHover!!.positionPx)
        assertFalse(lastHover!!.isEraserPreview)
    }

    @Test
    fun `onCancelPointerInput with finger cancels stroke, shape, eraser and text gestures without committing`() {
        val coordinator = AnnotationGestureCoordinatorState()
        var committedStrokes = 0
        var committedShapes = 0
        var finishEraseCalls = 0
        var cancelEraseCalls = 0
        var createdTextNotes = 0
        var editedTextNotes = 0
        var movedTextNotes = 0
        var liveStrokeDraft: LiveStrokeDraft? = null
        var liveShapeDraft: LiveShapeDraft? = null
        var draggingTextDraft: DraggingTextNoteDraft? = null

        val existingNote = PdfAnnotation.TextNote(
            id = "note-1",
            documentId = "doc-1",
            pageIndex = 0,
            colorArgb = AnnotationPalette.INK_BLACK,
            strokeWidthRatio = 0.0045f,
            opacity = 1.0f,
            zOrder = 1,
            createdAt = 100L,
            updatedAt = 100L,
            position = NormalizedPoint(0.2f, 0.2f),
            text = "Nota existente",
            fontSizeRatio = 0.03f,
            maxWidthRatio = 0.45f
        )

        val session = createSession(
            pageIndex = 0,
            coordinatorState = coordinator,
            onCommitStroke = { _, _, _ -> committedStrokes++ },
            onCommitShape = { _, _, _, _ -> committedShapes++ },
            onFinishEraseGesture = { finishEraseCalls++ },
            onCancelEraseGesture = { cancelEraseCalls++ },
            onCreateTextNote = { _, _ -> createdTextNotes++ },
            onEditTextNote = { editedTextNotes++ },
            onMoveTextNote = { _, _ -> movedTextNotes++ },
            onLiveStrokeDraftChanged = { liveStrokeDraft = it },
            onLiveShapeDraftChanged = { liveShapeDraft = it },
            onDraggingTextDraftChanged = { draggingTextDraft = it }
        )

        // 1. Finger PEN stroke interrupted by synthetic onCancelPointerInput (isInitiallyConsumed = true)
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 201L, type = PointerType.Touch, pressed = true, previousPressed = false, x = 100f, y = 100f)),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 201L, type = PointerType.Touch, pressed = true, previousPressed = true, x = 180f, y = 180f)),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertNotNull(liveStrokeDraft)
        session.onPointerEvent(
            changes = listOf(
                pointerChange(
                    id = 201L,
                    type = PointerType.Touch,
                    pressed = false,
                    previousPressed = true,
                    x = 180f,
                    y = 180f,
                    isInitiallyConsumed = true
                )
            ),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals(0, committedStrokes)
        assertNull(liveStrokeDraft)
        assertFalse(session.hasActiveGesture)
        assertFalse(coordinator.isFingerGestureActive)

        // 2. Finger RECTANGLE shape interrupted by synthetic cancel (PointerEventType.Unknown)
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 202L, type = PointerType.Touch, pressed = true, previousPressed = false, x = 100f, y = 100f)),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.RECTANGLE,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 202L, type = PointerType.Touch, pressed = true, previousPressed = true, x = 300f, y = 300f)),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.RECTANGLE,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertNotNull(liveShapeDraft)
        session.onPointerEvent(
            changes = listOf(
                pointerChange(
                    id = 202L,
                    type = PointerType.Touch,
                    pressed = false,
                    previousPressed = true,
                    x = 300f,
                    y = 300f,
                    isInitiallyConsumed = true
                )
            ),
            eventType = PointerEventType.Unknown,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.RECTANGLE,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals(0, committedShapes)
        assertNull(liveShapeDraft)
        assertFalse(session.hasActiveGesture)

        // 3. Finger ERASER interrupted by synthetic cancel must call onCancelEraseGesture, NOT onFinishEraseGesture
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 203L, type = PointerType.Touch, pressed = true, previousPressed = false, x = 200f, y = 200f)),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.ERASER,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        session.onPointerEvent(
            changes = listOf(
                pointerChange(
                    id = 203L,
                    type = PointerType.Touch,
                    pressed = false,
                    previousPressed = true,
                    x = 220f,
                    y = 220f,
                    isInitiallyConsumed = true
                )
            ),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.ERASER,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals(1, cancelEraseCalls)
        assertEquals(0, finishEraseCalls)
        assertFalse(session.hasActiveGesture)

        // 4a. Finger TEXT creation interrupted by synthetic cancel must not create note
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 204L, type = PointerType.Touch, pressed = true, previousPressed = false, x = 500f, y = 500f)),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(existingNote),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        session.onPointerEvent(
            changes = listOf(
                pointerChange(
                    id = 204L,
                    type = PointerType.Touch,
                    pressed = false,
                    previousPressed = true,
                    x = 500f,
                    y = 500f,
                    isInitiallyConsumed = true
                )
            ),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(existingNote),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals(0, createdTextNotes)

        // 4b. Finger TEXT drag interrupted by synthetic cancel must not move or edit note and must clear drag draft
        val hitX = 0.25f * PAGE_WIDTH_PX
        val hitY = 0.22f * PAGE_HEIGHT_PX
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 205L, type = PointerType.Touch, pressed = true, previousPressed = false, x = hitX, y = hitY)),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(existingNote),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 205L, type = PointerType.Touch, pressed = true, previousPressed = true, x = hitX + 40f, y = hitY + 40f)),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(existingNote),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertNotNull(draggingTextDraft)
        session.onPointerEvent(
            changes = listOf(
                pointerChange(
                    id = 205L,
                    type = PointerType.Touch,
                    pressed = false,
                    previousPressed = true,
                    x = hitX + 40f,
                    y = hitY + 40f,
                    isInitiallyConsumed = true
                )
            ),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(existingNote),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals(0, movedTextNotes)
        assertEquals(0, editedTextNotes)
        assertNull(draggingTextDraft)
        assertFalse(session.hasActiveGesture)

        // 5. Normal finger release (isInitiallyConsumed = false, Release) still commits stroke normally
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 206L, type = PointerType.Touch, pressed = true, previousPressed = false, x = 100f, y = 100f)),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 206L, type = PointerType.Touch, pressed = false, previousPressed = true, x = 160f, y = 160f)),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals(1, committedStrokes)
        assertFalse(coordinator.isFingerGestureActive)
    }

    @Test
    fun `second finger landing outside page in viewport margin cancels active single-finger stroke and erase immediately`() {
        val coordinator = AnnotationGestureCoordinatorState()
        var committedStrokes = 0
        var liveStrokeDraft: LiveStrokeDraft? = null
        var finishEraseCalls = 0
        var cancelEraseCalls = 0

        val page0Session = createSession(
            pageIndex = 0,
            coordinatorState = coordinator,
            onCommitStroke = { _, _, _ -> committedStrokes++ },
            onLiveStrokeDraftChanged = { liveStrokeDraft = it },
            onFinishEraseGesture = { finishEraseCalls++ },
            onCancelEraseGesture = { cancelEraseCalls++ }
        )

        // Finger 1 presses on Page 0 (viewport Initial pass runs first, then Page 0 Initial pass)
        val finger1Down = pointerChange(id = 301L, type = PointerType.Touch, pressed = true, previousPressed = false, x = 120f, y = 200f)
        syncViewportTouchPointers(coordinator, listOf(finger1Down))
        page0Session.onPointerEvent(
            changes = listOf(finger1Down),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals(1, coordinator.activeTouchPointerCount)
        assertTrue(page0Session.hasActiveGesture)
        assertNotNull(liveStrokeDraft)

        // Finger 2 lands OUTSIDE Page 0 (e.g. empty viewport margin at zoom < 1.0x or 8.dp page spacer).
        // Viewport Initial pass sees both pointers; Page 0 only sees Finger 1.
        val finger1OnPage = pointerChange(id = 301L, type = PointerType.Touch, pressed = true, previousPressed = true, x = 125f, y = 205f)
        val finger2OutsidePage = pointerChange(id = 302L, type = PointerType.Touch, pressed = true, previousPressed = false, x = 20f, y = 20f)
        syncViewportTouchPointers(coordinator, listOf(finger1OnPage, finger2OutsidePage))
        assertEquals(2, coordinator.activeTouchPointerCount)
        assertFalse(coordinator.shouldBlockViewportScroll(isFingerDrawingEnabled = true))

        // Page 0 receives its pointer event with only Finger 1 and cancels active stroke immediately without consuming Finger 1
        page0Session.onPointerEvent(
            changes = listOf(finger1OnPage),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertFalse(page0Session.hasActiveGesture)
        assertFalse(coordinator.isFingerGestureActive)
        assertNull(liveStrokeDraft)
        assertEquals(0, committedStrokes)
        assertFalse("Finger 1 must remain unconsumed so viewport can perform 2-finger zoom/scroll", finger1OnPage.isConsumed)

        // Release both fingers -> viewport and page clear to 0
        syncViewportTouchPointers(
            coordinator,
            listOf(
                pointerChange(id = 301L, type = PointerType.Touch, pressed = false, previousPressed = true, x = 125f, y = 205f),
                pointerChange(id = 302L, type = PointerType.Touch, pressed = false, previousPressed = true, x = 20f, y = 20f)
            )
        )
        page0Session.onPointerEvent(
            changes = listOf(pointerChange(id = 301L, type = PointerType.Touch, pressed = false, previousPressed = true, x = 125f, y = 205f)),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals(0, coordinator.activeTouchPointerCount)

        // Same scenario for single-finger ERASER + LaunchedEffect reaction (onCoordinatorStateChanged) + finally cleanup
        val eraseFinger1 = pointerChange(id = 303L, type = PointerType.Touch, pressed = true, previousPressed = false, x = 200f, y = 200f)
        syncViewportTouchPointers(coordinator, listOf(eraseFinger1))
        page0Session.onPointerEvent(
            changes = listOf(eraseFinger1),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.ERASER,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertTrue(page0Session.hasActiveGesture)

        val eraseFinger2Outside = pointerChange(id = 304L, type = PointerType.Touch, pressed = true, previousPressed = false, x = 10f, y = 10f)
        syncViewportTouchPointers(coordinator, listOf(eraseFinger1, eraseFinger2Outside))
        assertEquals(2, coordinator.activeTouchPointerCount)

        page0Session.onCoordinatorStateChanged(isFingerDrawingEnabled = true)
        assertFalse(page0Session.hasActiveGesture)
        assertEquals(1, cancelEraseCalls)
        assertEquals(0, finishEraseCalls)

        // Verify finally cleanup in viewport never leaks viewport touch IDs
        page0Session.dispose()
        coordinator.clearViewportTouchPointers()
        assertEquals(0, coordinator.activeTouchPointerCount)
    }

    @Test
    fun `Touch to Stylus device switch without ACTION_CANCEL clears activeTouchPointersByPage without leaving orphan PointerId`() {
        val coordinator = AnnotationGestureCoordinatorState()
        var currentTimeMs = 5_000L
        var committedStrokes = 0

        val page0 = createSession(
            pageIndex = 0,
            coordinatorState = coordinator,
            onCommitStroke = { _, _, _ -> committedStrokes++ },
            clockMs = { currentTimeMs }
        )
        val page1 = createSession(
            pageIndex = 1,
            coordinatorState = coordinator,
            onCommitStroke = { _, _, _ -> committedStrokes++ },
            clockMs = { currentTimeMs }
        )

        // Finger presses on Page 0 with PointerId(401L)
        page0.onPointerEvent(
            changes = listOf(pointerChange(id = 401L, type = PointerType.Touch, pressed = true, previousPressed = false, x = 150f, y = 150f)),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals(1, coordinator.activeTouchPointerCount)
        assertTrue(page0.hasActiveGesture)

        // MotionEventAdapter.clearOnDeviceChange switches Touch -> Stylus without sending ACTION_CANCEL:
        // a Stylus event arrives with touchChanges empty.
        page0.onPointerEvent(
            changes = listOf(pointerChange(id = 402L, type = PointerType.Stylus, pressed = true, previousPressed = false, x = 300f, y = 300f)),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals("Orphan Touch PointerId must be cleared on Touch->Stylus switch", 0, coordinator.activeTouchPointerCount)

        // Stylus lifts and palm cooldown expires
        currentTimeMs = 5_050L
        page0.onPointerEvent(
            changes = listOf(pointerChange(id = 402L, type = PointerType.Stylus, pressed = false, previousPressed = true, x = 340f, y = 340f)),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals(1, committedStrokes)
        coordinator.clearPalmCooldown()

        // Subsequent single-finger draw on Page 1 with a new PointerId(403L) must see count == 1 (not 2 from orphan!)
        currentTimeMs = 5_500L
        val nextFingerDown = pointerChange(id = 403L, type = PointerType.Touch, pressed = true, previousPressed = false, x = 200f, y = 200f)
        page1.onPointerEvent(
            changes = listOf(nextFingerDown),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true
        )
        assertEquals(1, coordinator.activeTouchPointerCount)
        assertTrue(page1.hasActiveGesture)
        assertTrue(nextFingerDown.isConsumed)

        // Cross-page Touch->Stylus via viewport sync also clears all orphaned touch pointers
        syncViewportTouchPointers(
            coordinator,
            listOf(pointerChange(id = 404L, type = PointerType.Stylus, pressed = false, previousPressed = false, x = 100f, y = 100f))
        )
        assertEquals(0, coordinator.activeTouchPointerCount)
    }

    @Test
    fun `creating and dragging TextNote near right and bottom edges clamps box cleanly inside visible page bounds`() {
        val coordinator = AnnotationGestureCoordinatorState()
        val createdPositions = mutableListOf<NormalizedPoint>()
        val movedPositions = mutableListOf<Pair<String, NormalizedPoint>>()
        var draggingDraft: DraggingTextNoteDraft? = null

        val session = createSession(
            pageIndex = 0,
            coordinatorState = coordinator,
            onCreateTextNote = { _, pos -> createdPositions += pos },
            onMoveTextNote = { id, pos -> movedPositions += id to pos },
            onDraggingTextDraftChanged = { draggingDraft = it }
        )

        val prefs = AnnotationToolPreferences.default()
        val pageAspect = PAGE_WIDTH_PX / PAGE_HEIGHT_PX
        val expectedNewSize = estimateNewTextNoteVisibleSize(
            fontSizeRatio = prefs.forTool(AnnotationTool.TEXT).fontSizeRatio,
            pageAspectRatio = pageAspect
        )

        // 1. Tapping at the extreme bottom-right corner (99.5%, 99.5%) clamps new TextNote inside visible bounds
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 501L, type = PointerType.Stylus, pressed = true, previousPressed = false, x = PAGE_WIDTH_PX * 0.995f, y = PAGE_HEIGHT_PX * 0.995f)),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = prefs,
            isFingerDrawingEnabled = false
        )
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 501L, type = PointerType.Stylus, pressed = false, previousPressed = true, x = PAGE_WIDTH_PX * 0.995f, y = PAGE_HEIGHT_PX * 0.995f)),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = emptyList(),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = prefs,
            isFingerDrawingEnabled = false
        )
        assertEquals(1, createdPositions.size)
        val created = createdPositions.single()
        assertEquals(1.0f - expectedNewSize.widthNorm, created.x, 0.001f)
        assertEquals(1.0f - expectedNewSize.heightNorm, created.y, 0.001f)
        assertTrue(created.x < 0.9f)
        assertTrue(created.y < 0.98f)

        // 2. Dragging an existing TextNote to the far right/bottom corner discounts its estimated box size
        val note = PdfAnnotation.TextNote(
            id = "edge-note",
            documentId = "doc-1",
            pageIndex = 0,
            colorArgb = AnnotationPalette.INK_BLACK,
            strokeWidthRatio = 0.0045f,
            opacity = 1.0f,
            zOrder = 1,
            createdAt = 100L,
            updatedAt = 100L,
            position = NormalizedPoint(0.2f, 0.2f),
            text = "Anotação longa perto da borda",
            fontSizeRatio = 0.03f,
            maxWidthRatio = 0.45f
        )
        val expectedBox = estimateExistingTextNoteVisibleSize(note, pageAspect)
        assertTrue(expectedBox.widthNorm >= 0.08f)
        assertTrue(expectedBox.heightNorm >= 0.04f)

        // Grab slightly inside the left padding of the note (x slightly left of note.position.x)
        val grabX = (note.position.x - 0.005f) * PAGE_WIDTH_PX
        val grabY = (note.position.y + 0.01f) * PAGE_HEIGHT_PX
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 502L, type = PointerType.Stylus, pressed = true, previousPressed = false, x = grabX, y = grabY)),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(note),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = prefs,
            isFingerDrawingEnabled = false
        )
        // Drag past right/bottom edge
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 502L, type = PointerType.Stylus, pressed = true, previousPressed = true, x = PAGE_WIDTH_PX + 80f, y = PAGE_HEIGHT_PX + 80f)),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(note),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = prefs,
            isFingerDrawingEnabled = false
        )
        assertNotNull(draggingDraft)
        assertEquals(1.0f - expectedBox.widthNorm, draggingDraft!!.position.x, 0.001f)
        assertEquals(1.0f - expectedBox.heightNorm, draggingDraft!!.position.y, 0.001f)

        session.onPointerEvent(
            changes = listOf(pointerChange(id = 502L, type = PointerType.Stylus, pressed = false, previousPressed = true, x = PAGE_WIDTH_PX + 80f, y = PAGE_HEIGHT_PX + 80f)),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(note),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = prefs,
            isFingerDrawingEnabled = false
        )
        assertEquals(1, movedPositions.size)
        val movedPos = movedPositions.single().second
        assertEquals(1.0f - expectedBox.widthNorm, movedPos.x, 0.001f)
        assertEquals(1.0f - expectedBox.heightNorm, movedPos.y, 0.001f)
        assertTrue(movedPos.x + expectedBox.widthNorm <= 1.0001f)
        assertTrue(movedPos.y + expectedBox.heightNorm <= 1.0001f)
    }

    @Test
    fun `text note drag touchSlop compensates zoomScale consistently at 4_0x and 0_5x`() {
        val coordinator = AnnotationGestureCoordinatorState()
        var editedCount = 0
        var movedCount = 0
        val note = PdfAnnotation.TextNote(
            id = "zoom-note",
            documentId = "doc-1",
            pageIndex = 0,
            colorArgb = AnnotationPalette.INK_BLACK,
            strokeWidthRatio = 0.0045f,
            opacity = 1.0f,
            zOrder = 1,
            createdAt = 100L,
            updatedAt = 100L,
            position = NormalizedPoint(0.2f, 0.2f),
            text = "Nota zoom",
            fontSizeRatio = 0.03f,
            maxWidthRatio = 0.45f
        )

        val session = createSession(
            pageIndex = 0,
            coordinatorState = coordinator,
            onEditTextNote = { editedCount++ },
            onMoveTextNote = { _, _ -> movedCount++ }
        )

        val startX = 0.25f * PAGE_WIDTH_PX
        val startY = 0.22f * PAGE_HEIGHT_PX

        // At zoomScale = 4.0f (TOUCH_SLOP_PX = 12f): 4px local == 16px screen >= 12px -> MUST start drag!
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 601L, type = PointerType.Stylus, pressed = true, previousPressed = false, x = startX, y = startY)),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(note),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            zoomScale = 4.0f
        )
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 601L, type = PointerType.Stylus, pressed = true, previousPressed = true, x = startX + 4f, y = startY)),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(note),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            zoomScale = 4.0f
        )
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 601L, type = PointerType.Stylus, pressed = false, previousPressed = true, x = startX + 4f, y = startY)),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(note),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            zoomScale = 4.0f
        )
        assertEquals(1, movedCount)
        assertEquals(0, editedCount)

        // At zoomScale = 4.0f: 2px local == 8px screen < 12px -> MUST stay a tap (edit)!
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 602L, type = PointerType.Stylus, pressed = true, previousPressed = false, x = startX, y = startY)),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(note),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            zoomScale = 4.0f
        )
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 602L, type = PointerType.Stylus, pressed = true, previousPressed = true, x = startX + 2f, y = startY)),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(note),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            zoomScale = 4.0f
        )
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 602L, type = PointerType.Stylus, pressed = false, previousPressed = true, x = startX + 2f, y = startY)),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(note),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            zoomScale = 4.0f
        )
        assertEquals(1, movedCount)
        assertEquals(1, editedCount)

        // At zoomScale = 0.5f: 16px local == 8px screen < 12px -> MUST stay a tap (edit), NOT drag!
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 603L, type = PointerType.Stylus, pressed = true, previousPressed = false, x = startX, y = startY)),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(note),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            zoomScale = 0.5f
        )
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 603L, type = PointerType.Stylus, pressed = true, previousPressed = true, x = startX + 16f, y = startY)),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(note),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            zoomScale = 0.5f
        )
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 603L, type = PointerType.Stylus, pressed = false, previousPressed = true, x = startX + 16f, y = startY)),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(note),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            zoomScale = 0.5f
        )
        assertEquals(1, movedCount)
        assertEquals(2, editedCount)

        // At zoomScale = 0.5f: 26px local == 13px screen >= 12px -> MUST drag!
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 604L, type = PointerType.Stylus, pressed = true, previousPressed = false, x = startX, y = startY)),
            eventType = PointerEventType.Press,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(note),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            zoomScale = 0.5f
        )
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 604L, type = PointerType.Stylus, pressed = true, previousPressed = true, x = startX + 26f, y = startY)),
            eventType = PointerEventType.Move,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(note),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            zoomScale = 0.5f
        )
        session.onPointerEvent(
            changes = listOf(pointerChange(id = 604L, type = PointerType.Stylus, pressed = false, previousPressed = true, x = startX + 26f, y = startY)),
            eventType = PointerEventType.Release,
            buttons = PointerButtons(0),
            widthPx = PAGE_WIDTH_PX,
            heightPx = PAGE_HEIGHT_PX,
            touchSlop = TOUCH_SLOP_PX,
            annotations = listOf(note),
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            zoomScale = 0.5f
        )
        assertEquals(2, movedCount)
        assertEquals(2, editedCount)
    }

    @Test
    fun `buildAnnotationRenderLayers interleaves Canvas and TextNote layers strictly by (zOrder, createdAt)`() {
        assertTrue(buildAnnotationRenderLayers(emptyList()).isEmpty())

        val strokeEarly = PdfAnnotation.Stroke(
            id = "stroke-0",
            documentId = "doc-1",
            pageIndex = 0,
            kind = StrokeKind.PEN,
            points = listOf(NormalizedPoint(0.1f, 0.1f), NormalizedPoint(0.2f, 0.2f)),
            colorArgb = AnnotationPalette.INK_BLACK,
            strokeWidthRatio = 0.0045f,
            zOrder = 0,
            createdAt = 100L,
            updatedAt = 100L
        )
        val noteMiddleA = PdfAnnotation.TextNote(
            id = "note-1a",
            documentId = "doc-1",
            pageIndex = 0,
            position = NormalizedPoint(0.2f, 0.2f),
            text = "Primeira nota",
            colorArgb = AnnotationPalette.INK_BLACK,
            fontSizeRatio = 0.03f,
            zOrder = 1,
            createdAt = 200L,
            updatedAt = 200L
        )
        val noteMiddleB = noteMiddleA.copy(
            id = "note-1b",
            text = "Segunda nota",
            zOrder = 1,
            createdAt = 250L,
            updatedAt = 250L
        )
        val shapeAboveNote = PdfAnnotation.Shape(
            id = "shape-2",
            documentId = "doc-1",
            pageIndex = 0,
            kind = ShapeKind.RECTANGLE,
            start = NormalizedPoint(0.15f, 0.15f),
            end = NormalizedPoint(0.5f, 0.4f),
            colorArgb = AnnotationPalette.REVIEW_RED,
            strokeWidthRatio = 0.005f,
            zOrder = 2,
            createdAt = 300L,
            updatedAt = 300L
        )
        val strokeAboveShape = strokeEarly.copy(
            id = "stroke-2-later",
            zOrder = 2,
            createdAt = 350L,
            updatedAt = 350L
        )
        val noteTop = noteMiddleA.copy(
            id = "note-3",
            text = "Nota no topo",
            zOrder = 3,
            createdAt = 400L,
            updatedAt = 400L
        )

        // Feed annotations in scrambled input order to prove deterministic (zOrder ASC, createdAt ASC) sorting
        val layers = buildAnnotationRenderLayers(
            listOf(noteTop, strokeAboveShape, noteMiddleB, strokeEarly, shapeAboveNote, noteMiddleA)
        )

        assertEquals(4, layers.size)
        assertEquals(
            AnnotationRenderLayer.CanvasBatch(listOf(strokeEarly)),
            layers[0]
        )
        assertEquals(
            AnnotationRenderLayer.TextNoteBatch(listOf(noteMiddleA, noteMiddleB)),
            layers[1]
        )
        assertEquals(
            AnnotationRenderLayer.CanvasBatch(listOf(shapeAboveNote, strokeAboveShape)),
            layers[2]
        )
        assertEquals(
            AnnotationRenderLayer.TextNoteBatch(listOf(noteTop)),
            layers[3]
        )
    }

    @Test
    fun `shouldToggleViewportOverlayOnTap blocks overlay toggle during palm cooldown, active stylus or finger drawing`() {
        val coordinator = AnnotationGestureCoordinatorState()
        assertTrue(shouldToggleViewportOverlayOnTap(coordinator, isFingerDrawingEnabled = false))
        assertFalse(shouldToggleViewportOverlayOnTap(coordinator, isFingerDrawingEnabled = true))

        coordinator.onStylusDown()
        assertFalse(shouldToggleViewportOverlayOnTap(coordinator, isFingerDrawingEnabled = false))

        coordinator.onStylusUp(nowMs = 1_000L)
        assertTrue(coordinator.isInPalmCooldown)
        assertFalse(
            "Tap during palm cooldown must not toggle reader overlay controls",
            shouldToggleViewportOverlayOnTap(coordinator, isFingerDrawingEnabled = false)
        )

        coordinator.clearPalmCooldown()
        assertTrue(shouldToggleViewportOverlayOnTap(coordinator, isFingerDrawingEnabled = false))

        coordinator.updateFingerGestureActive(true)
        assertFalse(shouldToggleViewportOverlayOnTap(coordinator, isFingerDrawingEnabled = false))
        coordinator.updateFingerGestureActive(false)
        assertTrue(shouldToggleViewportOverlayOnTap(coordinator, isFingerDrawingEnabled = false))
    }

    private fun createSession(
        pageIndex: Int,
        coordinatorState: AnnotationGestureCoordinatorState,
        onInteractionStart: () -> Unit = {},
        onCommitStroke: (Int, StrokeKind, List<NormalizedPoint>) -> Unit = { _, _, _ -> },
        onCommitShape: (Int, ShapeKind, NormalizedPoint, NormalizedPoint) -> Unit = { _, _, _, _ -> },
        onEraseAt: (Int, NormalizedPoint?, NormalizedPoint, Float) -> Unit = { _, _, _, _ -> },
        onFinishEraseGesture: () -> Unit = {},
        onCancelEraseGesture: () -> Unit = {},
        onCreateTextNote: (Int, NormalizedPoint) -> Unit = { _, _ -> },
        onEditTextNote: (String) -> Unit = {},
        onMoveTextNote: (String, NormalizedPoint) -> Unit = { _, _ -> },
        onLiveStrokeDraftChanged: (LiveStrokeDraft?) -> Unit = {},
        onLiveShapeDraftChanged: (LiveShapeDraft?) -> Unit = {},
        onDraggingTextDraftChanged: (DraggingTextNoteDraft?) -> Unit = {},
        onHoverIndicatorChanged: (HoverIndicatorState?) -> Unit = {},
        clockMs: () -> Long = { 1_000L }
    ): AnnotationPageGestureSession = AnnotationPageGestureSession(
        pageIndex = pageIndex,
        coordinatorState = coordinatorState,
        onInteractionStart = onInteractionStart,
        onCommitStroke = onCommitStroke,
        onCommitShape = onCommitShape,
        onEraseAt = onEraseAt,
        onFinishEraseGesture = onFinishEraseGesture,
        onCancelEraseGesture = onCancelEraseGesture,
        onCreateTextNote = onCreateTextNote,
        onEditTextNote = onEditTextNote,
        onMoveTextNote = onMoveTextNote,
        onLiveStrokeDraftChanged = onLiveStrokeDraftChanged,
        onLiveShapeDraftChanged = onLiveShapeDraftChanged,
        onDraggingTextDraftChanged = onDraggingTextDraftChanged,
        onHoverIndicatorChanged = onHoverIndicatorChanged,
        clockMs = clockMs
    )

    private fun pointerChange(
        id: Long,
        type: PointerType,
        pressed: Boolean,
        previousPressed: Boolean = pressed,
        x: Float,
        y: Float,
        pressure: Float = if (type == PointerType.Stylus && pressed) 0.5f else 0.0f,
        isInitiallyConsumed: Boolean = false
    ): PointerInputChange = PointerInputChange(
        id = PointerId(id),
        uptimeMillis = 1_000L,
        position = Offset(x, y),
        pressed = pressed,
        pressure = pressure,
        previousUptimeMillis = 990L,
        previousPosition = Offset(x, y),
        previousPressed = previousPressed,
        isInitiallyConsumed = isInitiallyConsumed,
        type = type
    )
}
