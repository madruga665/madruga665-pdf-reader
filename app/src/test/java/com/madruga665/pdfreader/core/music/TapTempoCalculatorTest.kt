package com.madruga665.pdfreader.core.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TapTempoCalculatorTest {

    private fun tapAll(vararg times: Long): TapTempoState =
        times.fold(TapTempoState()) { state, t -> TapTempoCalculator.tap(state, t) }

    @Test
    fun `ca04 four taps every 500 ms give 120 bpm`() {
        assertEquals(120, tapAll(0, 500, 1000, 1500).bpm)
    }

    @Test
    fun `single tap has no bpm`() {
        val state = tapAll(1000)
        assertNull(state.bpm)
        assertEquals(listOf(1000L), state.tapTimestampsMillis)
    }

    @Test
    fun `pause longer than 3000 ms restarts`() {
        val state = tapAll(0, 500, 1000, 1500, 4501)
        assertNull(state.bpm)
        assertEquals(listOf(4501L), state.tapTimestampsMillis)
        assertEquals(60, TapTempoCalculator.tap(state, 5501).bpm)
    }

    @Test
    fun `pause of exactly 3000 ms does not restart`() {
        val state = tapAll(0, 3000)
        assertEquals(listOf(0L, 3000L), state.tapTimestampsMillis)
        assertEquals(20, state.bpm)
    }

    @Test
    fun `uses only last eight intervals`() {
        val times = longArrayOf(0, 1000, 2000, 3000, 3500, 4000, 4500, 5000, 5500, 6000, 6500, 7000)
        val state = tapAll(*times)
        assertEquals(9, state.tapTimestampsMillis.size)
        assertEquals(3000L, state.tapTimestampsMillis.first())
        assertEquals(120, state.bpm)
    }

    @Test
    fun `clamps to 300 bpm`() {
        assertEquals(300, tapAll(0, 60).bpm)
    }

    @Test
    fun `rounds and keeps 21 bpm`() {
        assertEquals(21, tapAll(0, 2900).bpm)
    }

    @Test
    fun `backwards clock restarts`() {
        val state = tapAll(5000, 5500, 4000)
        assertNull(state.bpm)
        assertEquals(listOf(4000L), state.tapTimestampsMillis)
    }
}
