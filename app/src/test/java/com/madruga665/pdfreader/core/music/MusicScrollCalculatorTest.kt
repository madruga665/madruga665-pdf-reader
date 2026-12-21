package com.madruga665.pdfreader.core.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MusicScrollCalculatorTest {

    private fun config(
        activeMode: MusicScrollMode = MusicScrollMode.BPM,
        bpm: Double? = 120.0,
        beatsPerBar: Double? = 4.0,
        measureInputMode: MeasureInputMode? = MeasureInputMode.TOTAL_BARS,
        totalBars: Int? = 90,
        barsPerPage: Double? = null,
        durationSeconds: Int? = null
    ) = PdfMusicConfig(
        documentId = "doc-1",
        activeMode = activeMode,
        bpm = bpm,
        beatsPerBar = beatsPerBar,
        timeSignatureLabel = "4/4",
        measureInputMode = measureInputMode,
        totalBars = totalBars,
        barsPerPage = barsPerPage,
        durationSeconds = durationSeconds,
        createdAt = 1L,
        updatedAt = 1L
    )

    private val perPage = config(measureInputMode = MeasureInputMode.BARS_PER_PAGE, totalBars = null, barsPerPage = 16.0)

    @Test
    fun `ca02 total bars at 120 bpm gives 180 s and 26_67 px per s`() {
        val c = config()
        assertEquals(90.0, MusicScrollCalculator.effectiveTotalBars(c, 3)!!, 1e-9)
        assertEquals(180.0, MusicScrollCalculator.durationSeconds(c, MusicScrollMode.BPM, 3)!!, 1e-9)
        val result = MusicScrollCalculator.compute(c, MusicScrollMode.BPM, 3, 4800.0)!!
        assertEquals(180.0, result.durationSeconds, 1e-9)
        assertEquals(4800.0, result.scrollableDistancePx, 1e-9)
        assertEquals(26.67, result.rawSpeedPxPerSec!!, 0.1)
        assertEquals(26.67f, result.appliedSpeedPxPerSec!!, 0.1f)
        assertEquals(MusicScrollWarning.NONE, result.warning)
    }

    @Test
    fun `ca03 bars per page multiplies by page count`() {
        assertEquals(48.0, MusicScrollCalculator.effectiveTotalBars(perPage, 3)!!, 1e-9)
        assertEquals(96.0, MusicScrollCalculator.durationSeconds(perPage, MusicScrollMode.BPM, 3)!!, 1e-9)
        val result = MusicScrollCalculator.compute(perPage, MusicScrollMode.BPM, 3, 3600.0)!!
        assertEquals(48.0, result.effectiveTotalBars!!, 1e-9)
        assertEquals(37.5f, result.appliedSpeedPxPerSec!!, 1e-4f)
    }

    @Test
    fun `ca05 duration mode`() {
        val c = config(activeMode = MusicScrollMode.DURATION, durationSeconds = 180)
        assertEquals(180.0, MusicScrollCalculator.durationSeconds(c, MusicScrollMode.DURATION, 3)!!, 1e-9)
        val result = MusicScrollCalculator.compute(c, MusicScrollMode.DURATION, 3, 5400.0)!!
        assertEquals(30.0f, result.appliedSpeedPxPerSec!!, 1e-4f)
        assertNull(result.effectiveTotalBars)
        assertEquals(MusicScrollWarning.NONE, result.warning)
    }

    @Test
    fun `ca08 halving bpm halves speed`() {
        val fast = MusicScrollCalculator.compute(config(bpm = 120.0), MusicScrollMode.BPM, 3, 4800.0)!!
        val slow = MusicScrollCalculator.compute(config(bpm = 60.0), MusicScrollMode.BPM, 3, 4800.0)!!
        assertEquals(fast.appliedSpeedPxPerSec!! / 2f, slow.appliedSpeedPxPerSec!!, 1e-4f)
    }

    @Test
    fun `clamps to minimum speed`() {
        val c = config(activeMode = MusicScrollMode.DURATION, durationSeconds = 10800)
        val result = MusicScrollCalculator.compute(c, MusicScrollMode.DURATION, 1, 100.0)!!
        assertEquals(100.0 / 10800.0, result.rawSpeedPxPerSec!!, 1e-9)
        assertEquals(1.0f, result.appliedSpeedPxPerSec!!, 0f)
        assertEquals(MusicScrollWarning.CLAMPED_MIN, result.warning)
    }

    @Test
    fun `clamps to maximum speed`() {
        val c = config(activeMode = MusicScrollMode.DURATION, durationSeconds = 5)
        val result = MusicScrollCalculator.compute(c, MusicScrollMode.DURATION, 1, 100000.0)!!
        assertEquals(20000.0, result.rawSpeedPxPerSec!!, 1e-9)
        assertEquals(500.0f, result.appliedSpeedPxPerSec!!, 0f)
        assertEquals(MusicScrollWarning.CLAMPED_MAX, result.warning)
    }

    @Test
    fun `zero distance yields no applied speed`() {
        val result = MusicScrollCalculator.compute(config(), MusicScrollMode.BPM, 1, 0.0)!!
        assertNull(result.appliedSpeedPxPerSec)
        assertNull(result.rawSpeedPxPerSec)
        assertEquals(180.0, result.durationSeconds, 1e-9)
        assertEquals(MusicScrollWarning.NO_SCROLL_NEEDED, result.warning)
    }

    @Test
    fun `manual mode yields null`() {
        assertNull(MusicScrollCalculator.durationSeconds(config(), MusicScrollMode.MANUAL, 3))
        assertNull(MusicScrollCalculator.compute(config(), MusicScrollMode.MANUAL, 3, 4800.0))
    }

    @Test
    fun `missing parameters yield null`() {
        val durationOnly = config(
            activeMode = MusicScrollMode.DURATION,
            bpm = null,
            beatsPerBar = null,
            measureInputMode = null,
            totalBars = null,
            durationSeconds = 120
        )
        assertNull(MusicScrollCalculator.effectiveTotalBars(durationOnly, 3))
        assertNull(MusicScrollCalculator.compute(durationOnly, MusicScrollMode.BPM, 3, 4800.0))
        assertNull(MusicScrollCalculator.compute(config(), MusicScrollMode.DURATION, 3, 4800.0))
    }

    @Test
    fun `fractional bars per page`() {
        val c = config(measureInputMode = MeasureInputMode.BARS_PER_PAGE, totalBars = null, barsPerPage = 12.5)
        assertEquals(50.0, MusicScrollCalculator.effectiveTotalBars(c, 4)!!, 1e-9)
        assertEquals(100.0, MusicScrollCalculator.durationSeconds(c, MusicScrollMode.BPM, 4)!!, 1e-9)
    }

    @Test
    fun `ca10 new page count after relink recalculates`() {
        val before = MusicScrollCalculator.compute(perPage, MusicScrollMode.BPM, 3, 3600.0)!!
        val after = MusicScrollCalculator.compute(perPage, MusicScrollMode.BPM, 6, 3600.0)!!
        assertEquals(96.0, before.durationSeconds, 1e-9)
        assertEquals(192.0, after.durationSeconds, 1e-9)
        assertEquals(96.0, after.effectiveTotalBars!!, 1e-9)
        assertEquals(18.75f, after.appliedSpeedPxPerSec!!, 1e-4f)
    }

    @Test
    fun `bars per page with zero pages yields null`() {
        assertNull(MusicScrollCalculator.effectiveTotalBars(perPage, 0))
        assertNull(MusicScrollCalculator.compute(perPage, MusicScrollMode.BPM, 0, 3600.0))
        assertNotNull(MusicScrollCalculator.compute(config(), MusicScrollMode.BPM, 0, 3600.0))
    }
}
