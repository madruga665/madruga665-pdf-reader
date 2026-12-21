package com.madruga665.pdfreader.core.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicConfigValidatorTest {

    private val validBpm = MusicConfigDraft(
        selectedMode = MusicScrollMode.BPM,
        bpmText = "120",
        beatsPerBarText = "4",
        measureInputMode = MeasureInputMode.TOTAL_BARS,
        totalBarsText = "90"
    )

    private val validDuration = MusicConfigDraft(
        selectedMode = MusicScrollMode.DURATION,
        durationMinutesText = "3",
        durationSecondsText = "00"
    )

    private fun errors(draft: MusicConfigDraft) = MusicConfigValidator.validate(draft)

    @Test
    fun `valid drafts have no errors`() {
        assertTrue(errors(validBpm).isEmpty())
        assertTrue(errors(validDuration).isEmpty())
        assertTrue(errors(validBpm.copy(measureInputMode = MeasureInputMode.BARS_PER_PAGE, barsPerPageText = "16")).isEmpty())
    }

    @Test
    fun `bpm field errors`() {
        assertEquals(MusicConfigError.REQUIRED, errors(validBpm.copy(bpmText = " "))[MusicConfigField.BPM])
        assertEquals(MusicConfigError.NOT_A_NUMBER, errors(validBpm.copy(bpmText = "abc"))[MusicConfigField.BPM])
        assertEquals(MusicConfigError.NOT_A_NUMBER, errors(validBpm.copy(bpmText = "NaN"))[MusicConfigField.BPM])
        assertEquals(MusicConfigError.OUT_OF_RANGE, errors(validBpm.copy(bpmText = "10"))[MusicConfigField.BPM])
        assertEquals(MusicConfigError.OUT_OF_RANGE, errors(validBpm.copy(bpmText = "301"))[MusicConfigField.BPM])
    }

    @Test
    fun `beats per bar field errors`() {
        assertEquals(MusicConfigError.REQUIRED, errors(validBpm.copy(beatsPerBarText = ""))[MusicConfigField.BEATS_PER_BAR])
        assertEquals(MusicConfigError.NOT_A_NUMBER, errors(validBpm.copy(beatsPerBarText = "x"))[MusicConfigField.BEATS_PER_BAR])
        assertEquals(MusicConfigError.OUT_OF_RANGE, errors(validBpm.copy(beatsPerBarText = "0.5"))[MusicConfigField.BEATS_PER_BAR])
        assertEquals(MusicConfigError.OUT_OF_RANGE, errors(validBpm.copy(beatsPerBarText = "17"))[MusicConfigField.BEATS_PER_BAR])
    }

    @Test
    fun `total bars field errors`() {
        assertEquals(MusicConfigError.REQUIRED, errors(validBpm.copy(totalBarsText = ""))[MusicConfigField.TOTAL_BARS])
        assertEquals(MusicConfigError.NOT_A_NUMBER, errors(validBpm.copy(totalBarsText = "abc"))[MusicConfigField.TOTAL_BARS])
        assertEquals(MusicConfigError.NOT_A_NUMBER, errors(validBpm.copy(totalBarsText = "12.5"))[MusicConfigField.TOTAL_BARS])
        assertEquals(MusicConfigError.OUT_OF_RANGE, errors(validBpm.copy(totalBarsText = "0"))[MusicConfigField.TOTAL_BARS])
        assertEquals(MusicConfigError.OUT_OF_RANGE, errors(validBpm.copy(totalBarsText = "10000"))[MusicConfigField.TOTAL_BARS])
    }

    @Test
    fun `bars per page field errors`() {
        val perPage = validBpm.copy(measureInputMode = MeasureInputMode.BARS_PER_PAGE)
        assertEquals(MusicConfigError.REQUIRED, errors(perPage)[MusicConfigField.BARS_PER_PAGE])
        assertEquals(MusicConfigError.NOT_A_NUMBER, errors(perPage.copy(barsPerPageText = "abc"))[MusicConfigField.BARS_PER_PAGE])
        assertEquals(MusicConfigError.OUT_OF_RANGE, errors(perPage.copy(barsPerPageText = "0"))[MusicConfigField.BARS_PER_PAGE])
        assertEquals(MusicConfigError.OUT_OF_RANGE, errors(perPage.copy(barsPerPageText = "501"))[MusicConfigField.BARS_PER_PAGE])
        assertNull(errors(perPage.copy(barsPerPageText = "500"))[MusicConfigField.BARS_PER_PAGE])
        assertNull(errors(perPage.copy(barsPerPageText = "12,5"))[MusicConfigField.BARS_PER_PAGE])
        assertNull(errors(perPage.copy(barsPerPageText = "12,5"))[MusicConfigField.TOTAL_BARS])
    }

    @Test
    fun `comma decimal is accepted`() {
        assertTrue(errors(validBpm.copy(bpmText = "120,5", beatsPerBarText = "4,0")).isEmpty())
    }

    @Test
    fun `duration field errors`() {
        val d = validDuration
        assertEquals(MusicConfigError.REQUIRED, errors(d.copy(durationMinutesText = "", durationSecondsText = ""))[MusicConfigField.DURATION_MINUTES])
        assertEquals(MusicConfigError.NOT_A_NUMBER, errors(d.copy(durationMinutesText = "abc"))[MusicConfigField.DURATION_MINUTES])
        assertEquals(MusicConfigError.NOT_A_NUMBER, errors(d.copy(durationSecondsText = "x"))[MusicConfigField.DURATION_SECONDS])
        assertEquals(MusicConfigError.OUT_OF_RANGE, errors(d.copy(durationMinutesText = "00", durationSecondsText = "04"))[MusicConfigField.DURATION_SECONDS])
        assertEquals(MusicConfigError.OUT_OF_RANGE, errors(d.copy(durationMinutesText = "180", durationSecondsText = "01"))[MusicConfigField.DURATION_MINUTES])
        assertEquals(MusicConfigError.OUT_OF_RANGE, errors(d.copy(durationMinutesText = "2", durationSecondsText = "60"))[MusicConfigField.DURATION_SECONDS])
        assertTrue(errors(d.copy(durationMinutesText = "180", durationSecondsText = "00")).isEmpty())
        assertTrue(errors(d.copy(durationMinutesText = "00", durationSecondsText = "05")).isEmpty())
        assertTrue(errors(d.copy(durationMinutesText = "3", durationSecondsText = "")).isEmpty())
    }

    @Test
    fun `validates only selected mode`() {
        assertTrue(errors(validBpm.copy(durationMinutesText = "abc")).isEmpty())
        assertTrue(errors(validDuration.copy(bpmText = "10", totalBarsText = "0")).isEmpty())
        assertTrue(errors(validBpm.copy(measureInputMode = MeasureInputMode.BARS_PER_PAGE, barsPerPageText = "16", totalBarsText = "0")).isEmpty())
        assertTrue(errors(MusicConfigDraft(selectedMode = MusicScrollMode.MANUAL, bpmText = "abc")).isEmpty())
    }

    @Test
    fun `toConfig returns null when invalid`() {
        assertNull(MusicConfigValidator.toConfig(validBpm.copy(bpmText = "10"), "doc-1", null, 1000L))
    }

    @Test
    fun `toConfig builds bpm config`() {
        val config = MusicConfigValidator.toConfig(validBpm.copy(bpmText = "120,5"), "doc-1", null, 1000L)!!
        assertEquals("doc-1", config.documentId)
        assertEquals(MusicScrollMode.BPM, config.activeMode)
        assertEquals(120.5, config.bpm!!, 1e-9)
        assertEquals(4.0, config.beatsPerBar!!, 1e-9)
        assertEquals("4/4", config.timeSignatureLabel)
        assertEquals(MeasureInputMode.TOTAL_BARS, config.measureInputMode)
        assertEquals(90, config.totalBars)
        assertNull(config.durationSeconds)
        assertEquals(1000L, config.createdAt)
        assertEquals(1000L, config.updatedAt)
    }

    @Test
    fun `toConfig builds duration config`() {
        val config = MusicConfigValidator.toConfig(validDuration.copy(durationSecondsText = "45"), "doc-1", null, 1000L)!!
        assertEquals(MusicScrollMode.DURATION, config.activeMode)
        assertEquals(225, config.durationSeconds)
        assertNull(config.bpm)
    }

    @Test
    fun `toConfig preserves other mode parameters and createdAt`() {
        val existing = PdfMusicConfig(
            documentId = "doc-1",
            activeMode = MusicScrollMode.BPM,
            bpm = 100.0,
            beatsPerBar = 3.0,
            timeSignatureLabel = "3/4",
            measureInputMode = MeasureInputMode.TOTAL_BARS,
            totalBars = 64,
            barsPerPage = 8.0,
            durationSeconds = 200,
            createdAt = 500L,
            updatedAt = 600L
        )
        val toDuration = MusicConfigValidator.toConfig(validDuration, "doc-1", existing, 2000L)!!
        assertEquals(MusicScrollMode.DURATION, toDuration.activeMode)
        assertEquals(180, toDuration.durationSeconds)
        assertEquals(100.0, toDuration.bpm!!, 1e-9)
        assertEquals(3.0, toDuration.beatsPerBar!!, 1e-9)
        assertEquals("3/4", toDuration.timeSignatureLabel)
        assertEquals(64, toDuration.totalBars)
        assertEquals(8.0, toDuration.barsPerPage!!, 1e-9)
        assertEquals(500L, toDuration.createdAt)
        assertEquals(2000L, toDuration.updatedAt)

        val toBpm = MusicConfigValidator.toConfig(validBpm, "doc-1", existing, 3000L)!!
        assertEquals(MusicScrollMode.BPM, toBpm.activeMode)
        assertEquals(120.0, toBpm.bpm!!, 1e-9)
        assertEquals(90, toBpm.totalBars)
        assertEquals(8.0, toBpm.barsPerPage!!, 1e-9)
        assertEquals(200, toBpm.durationSeconds)
        assertEquals(500L, toBpm.createdAt)
        assertNotNull(toBpm.measureInputMode)
    }
}
