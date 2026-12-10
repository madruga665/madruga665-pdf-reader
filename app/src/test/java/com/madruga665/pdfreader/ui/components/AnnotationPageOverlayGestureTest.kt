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

        // Lift stylus -> finishes temporary erase and returns to draw hover when side button released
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
        pressure: Float = if (type == PointerType.Stylus && pressed) 0.5f else 0.0f
    ): PointerInputChange = PointerInputChange(
        id = PointerId(id),
        uptimeMillis = 1_000L,
        position = Offset(x, y),
        pressed = pressed,
        pressure = pressure,
        previousUptimeMillis = 990L,
        previousPosition = Offset(x, y),
        previousPressed = previousPressed,
        isInitiallyConsumed = false,
        type = type
    )
}
