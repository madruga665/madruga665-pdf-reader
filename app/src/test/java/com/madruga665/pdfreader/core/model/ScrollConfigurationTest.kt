package com.madruga665.pdfreader.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ScrollConfigurationTest {

    @Test
    fun stepVelocity_increasesByExactlyOnePxPerClick() {
        assertEquals(91.0f, ScrollConfiguration.stepVelocity(90.0f, +1), 0.0001f)
        assertEquals(41.0f, ScrollConfiguration.stepVelocity(40.0f, +1), 0.0001f)
    }

    @Test
    fun stepVelocity_decreasesByExactlyOnePxPerClick() {
        assertEquals(89.0f, ScrollConfiguration.stepVelocity(90.0f, -1), 0.0001f)
        assertEquals(39.0f, ScrollConfiguration.stepVelocity(40.0f, -1), 0.0001f)
    }

    @Test
    fun stepVelocity_clampsWithinValidBounds() {
        assertEquals(
            ScrollConfiguration.MIN_VELOCITY_PX_PER_SEC,
            ScrollConfiguration.stepVelocity(ScrollConfiguration.MIN_VELOCITY_PX_PER_SEC, -1),
            0.0001f
        )
        assertEquals(
            ScrollConfiguration.MAX_VELOCITY_PX_PER_SEC,
            ScrollConfiguration.stepVelocity(ScrollConfiguration.MAX_VELOCITY_PX_PER_SEC, +1),
            0.0001f
        )
    }

    @Test
    fun stepVelocity_snapsFractionalSliderValuesToDisplayedIntegerBeforeStepping() {
        assertEquals(91.0f, ScrollConfiguration.stepVelocity(90.4f, +1), 0.0001f)
        assertEquals(89.0f, ScrollConfiguration.stepVelocity(90.4f, -1), 0.0001f)
        assertEquals(92.0f, ScrollConfiguration.stepVelocity(90.6f, +1), 0.0001f)
        assertEquals(90.0f, ScrollConfiguration.stepVelocity(90.6f, -1), 0.0001f)
    }

    @Test
    fun computedVelocityFloorIsOnePxPerSecond() {
        assertEquals(1.0f, ScrollConfiguration.MIN_COMPUTED_VELOCITY_PX_PER_SEC, 0.0001f)
        assertEquals(3.0f, ScrollConfiguration(velocityPxPerSec = 3.0f).velocityPxPerSec, 0.0001f)
        assertEquals(1.0f, ScrollConfiguration(velocityPxPerSec = 1.0f).velocityPxPerSec, 0.0001f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsVelocityBelowComputedFloor() {
        ScrollConfiguration(velocityPxPerSec = 0.5f)
    }

    @Test
    fun stepVelocity_keepsManualFloorOf10EvenFromComputedSpeed() {
        assertEquals(10.0f, ScrollConfiguration.stepVelocity(3.0f, -1), 0.0001f)
        assertEquals(10.0f, ScrollConfiguration.stepVelocity(3.0f, +1), 0.0001f)
    }
}
