package com.madruga665.pdfreader.core.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicConfigFormatterTest {

    private fun config(
        activeMode: MusicScrollMode,
        bpm: Double? = 120.0,
        durationSeconds: Int? = 225
    ) = PdfMusicConfig(
        documentId = "doc",
        activeMode = activeMode,
        bpm = bpm,
        beatsPerBar = 4.0,
        timeSignatureLabel = "4/4",
        measureInputMode = MeasureInputMode.TOTAL_BARS,
        totalBars = 90,
        durationSeconds = durationSeconds,
        createdAt = 1L,
        updatedAt = 1L
    )

    @Test
    fun formatDuration_formatsMinutesAndSeconds() {
        assertEquals("03:00", MusicConfigFormatter.formatDuration(180.0))
        assertEquals("01:36", MusicConfigFormatter.formatDuration(96.0))
        assertEquals("180:00", MusicConfigFormatter.formatDuration(10800.0))
        assertEquals("03:45", MusicConfigFormatter.formatDuration(225.4))
    }

    @Test
    fun badgeText_bpmMode_showsBpmAndRoundedSpeed() {
        assertEquals("120 BPM · 28 px/s", MusicConfigFormatter.badgeText(config(MusicScrollMode.BPM), 27.8f))
    }

    @Test
    fun badgeText_durationMode_showsDurationAndRoundedSpeed() {
        assertEquals("03:45 · 28 px/s", MusicConfigFormatter.badgeText(config(MusicScrollMode.DURATION), 28.2f))
    }

    @Test
    fun badgeText_manualOrNullSpeed_returnsNull() {
        assertNull(MusicConfigFormatter.badgeText(config(MusicScrollMode.MANUAL), 28f))
        assertNull(MusicConfigFormatter.badgeText(config(MusicScrollMode.BPM), null))
        assertNull(MusicConfigFormatter.badgeText(config(MusicScrollMode.DURATION), null))
    }

    @Test
    fun formatPreviewSpeed_usesOneDecimal() {
        assertEquals("26.7 px/s", MusicConfigFormatter.formatPreviewSpeed(26.67f))
        assertEquals("37.5 px/s", MusicConfigFormatter.formatPreviewSpeed(37.5f))
        assertEquals("30.0 px/s", MusicConfigFormatter.formatPreviewSpeed(30.0f))
    }

    @Test
    fun formatEffectiveBars_omitsDecimalForWholeNumbers() {
        assertEquals("48", MusicConfigFormatter.formatEffectiveBars(48.0))
        assertEquals("12.5", MusicConfigFormatter.formatEffectiveBars(12.5))
    }
}
