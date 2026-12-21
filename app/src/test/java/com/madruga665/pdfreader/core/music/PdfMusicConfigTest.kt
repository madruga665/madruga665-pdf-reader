package com.madruga665.pdfreader.core.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PdfMusicConfigTest {

    private fun bpmConfig(
        bpm: Double? = 120.0,
        beatsPerBar: Double? = 4.0,
        measureInputMode: MeasureInputMode? = MeasureInputMode.TOTAL_BARS,
        totalBars: Int? = 90,
        barsPerPage: Double? = null,
        durationSeconds: Int? = null,
        activeMode: MusicScrollMode = MusicScrollMode.BPM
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
        createdAt = 1000L,
        updatedAt = 2000L
    )

    @Test
    fun `accepts valid bpm configuration with total bars`() {
        val config = bpmConfig()
        assertEquals(MusicScrollMode.BPM, config.activeMode)
        assertEquals(90, config.totalBars)
    }

    @Test
    fun `accepts valid bpm configuration with bars per page`() {
        val config = bpmConfig(
            measureInputMode = MeasureInputMode.BARS_PER_PAGE,
            totalBars = null,
            barsPerPage = 12.5
        )
        assertEquals(12.5, config.barsPerPage!!, 0.0)
    }

    @Test
    fun `accepts range boundaries`() {
        bpmConfig(bpm = 20.0, beatsPerBar = 1.0, totalBars = 1)
        bpmConfig(bpm = 300.0, beatsPerBar = 16.0, totalBars = 9999)
        bpmConfig(measureInputMode = MeasureInputMode.BARS_PER_PAGE, totalBars = null, barsPerPage = 500.0)
        PdfMusicConfig(documentId = "d", activeMode = MusicScrollMode.DURATION, durationSeconds = 5, createdAt = 1L, updatedAt = 1L)
        PdfMusicConfig(documentId = "d", activeMode = MusicScrollMode.DURATION, durationSeconds = 10800, createdAt = 1L, updatedAt = 1L)
    }

    @Test
    fun `rejects values outside RN-03 ranges`() {
        assertThrows(IllegalArgumentException::class.java) { bpmConfig(bpm = 10.0) }
        assertThrows(IllegalArgumentException::class.java) { bpmConfig(bpm = 300.5) }
        assertThrows(IllegalArgumentException::class.java) { bpmConfig(beatsPerBar = 0.5) }
        assertThrows(IllegalArgumentException::class.java) { bpmConfig(beatsPerBar = 17.0) }
        assertThrows(IllegalArgumentException::class.java) { bpmConfig(totalBars = 0) }
        assertThrows(IllegalArgumentException::class.java) { bpmConfig(totalBars = 10000) }
        assertThrows(IllegalArgumentException::class.java) {
            bpmConfig(measureInputMode = MeasureInputMode.BARS_PER_PAGE, totalBars = null, barsPerPage = 0.0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            bpmConfig(measureInputMode = MeasureInputMode.BARS_PER_PAGE, totalBars = null, barsPerPage = 500.1)
        }
        assertThrows(IllegalArgumentException::class.java) { bpmConfig(durationSeconds = 4) }
        assertThrows(IllegalArgumentException::class.java) { bpmConfig(durationSeconds = 10801) }
        assertThrows(IllegalArgumentException::class.java) { bpmConfig(bpm = Double.NaN) }
    }

    @Test
    fun `rejects blank id and non positive timestamps`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfMusicConfig(documentId = " ", createdAt = 1L, updatedAt = 1L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PdfMusicConfig(documentId = "d", createdAt = 0L, updatedAt = 1L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PdfMusicConfig(documentId = "d", createdAt = 1L, updatedAt = 0L)
        }
    }

    @Test
    fun `bpm mode requires bpm beats measure mode and matching measure field`() {
        assertThrows(IllegalArgumentException::class.java) { bpmConfig(bpm = null) }
        assertThrows(IllegalArgumentException::class.java) { bpmConfig(beatsPerBar = null) }
        assertThrows(IllegalArgumentException::class.java) { bpmConfig(measureInputMode = null) }
        assertThrows(IllegalArgumentException::class.java) { bpmConfig(totalBars = null) }
        assertThrows(IllegalArgumentException::class.java) {
            bpmConfig(measureInputMode = MeasureInputMode.BARS_PER_PAGE, totalBars = 90, barsPerPage = null)
        }
    }

    @Test
    fun `duration mode requires duration`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfMusicConfig(documentId = "d", activeMode = MusicScrollMode.DURATION, createdAt = 1L, updatedAt = 1L)
        }
    }

    @Test
    fun `manual mode keeps parameters without requiring them`() {
        PdfMusicConfig(documentId = "d", activeMode = MusicScrollMode.MANUAL, createdAt = 1L, updatedAt = 1L)
        val manual = bpmConfig(activeMode = MusicScrollMode.MANUAL, durationSeconds = 180)
        assertEquals(120.0, manual.bpm!!, 0.0)
        assertEquals(180, manual.durationSeconds)
    }

    @Test
    fun `sanitizeOrNull returns config for valid values`() {
        val config = PdfMusicConfig.sanitizeOrNull(
            documentId = "doc-1",
            activeMode = "BPM",
            bpm = 120.0,
            beatsPerBar = 4.0,
            timeSignatureLabel = "4/4",
            measureInputMode = "TOTAL_BARS",
            totalBars = 90,
            barsPerPage = null,
            durationSeconds = null,
            createdAt = 1L,
            updatedAt = 2L
        )
        assertNotNull(config)
        assertEquals(MusicScrollMode.BPM, config!!.activeMode)
        assertEquals(MeasureInputMode.TOTAL_BARS, config.measureInputMode)
    }

    @Test
    fun `sanitizeOrNull returns null for invalid values without throwing`() {
        assertNull(
            PdfMusicConfig.sanitizeOrNull(
                documentId = "doc-1",
                activeMode = "BPM",
                bpm = 10.0,
                beatsPerBar = 4.0,
                timeSignatureLabel = null,
                measureInputMode = "TOTAL_BARS",
                totalBars = 90,
                barsPerPage = null,
                durationSeconds = null,
                createdAt = 1L,
                updatedAt = 2L
            )
        )
        assertNull(
            PdfMusicConfig.sanitizeOrNull(
                documentId = "",
                activeMode = "MANUAL",
                bpm = null,
                beatsPerBar = null,
                timeSignatureLabel = null,
                measureInputMode = null,
                totalBars = null,
                barsPerPage = null,
                durationSeconds = null,
                createdAt = 1L,
                updatedAt = 2L
            )
        )
    }

    @Test
    fun `unknown enum storage values fall back safely`() {
        assertEquals(MusicScrollMode.MANUAL, MusicScrollMode.fromStorageValue("WHATEVER"))
        assertEquals(MusicScrollMode.MANUAL, MusicScrollMode.fromStorageValue(null))
        assertEquals(MusicScrollMode.DURATION, MusicScrollMode.fromStorageValue("DURATION"))
        assertEquals(MeasureInputMode.TOTAL_BARS, MeasureInputMode.fromStorageValue("??"))
        assertEquals(MeasureInputMode.BARS_PER_PAGE, MeasureInputMode.fromStorageValue("BARS_PER_PAGE"))

        val config = PdfMusicConfig.sanitizeOrNull(
            documentId = "doc-1",
            activeMode = "GARBAGE",
            bpm = 120.0,
            beatsPerBar = 4.0,
            timeSignatureLabel = null,
            measureInputMode = null,
            totalBars = null,
            barsPerPage = null,
            durationSeconds = null,
            createdAt = 1L,
            updatedAt = 2L
        )
        assertEquals(MusicScrollMode.MANUAL, config!!.activeMode)
    }

    @Test
    fun `time signature presets map to beats per bar`() {
        assertEquals(
            listOf("2/4", "3/4", "4/4", "5/4", "6/8", "12/8"),
            TimeSignaturePreset.entries.map { it.label }
        )
        assertEquals(listOf(2.0, 3.0, 4.0, 5.0, 6.0, 12.0), TimeSignaturePreset.entries.map { it.beatsPerBar })
        assertEquals(4.0, MusicScrollLimits.DEFAULT_BEATS_PER_BAR, 0.0)
    }

    @Test
    fun `scroll geometry is measured only with positive viewport`() {
        assertEquals(false, ScrollGeometry(0f, 100f, 8f, listOf(0.75f)).isMeasured)
        assertEquals(false, ScrollGeometry(100f, 0f, 8f, listOf(0.75f)).isMeasured)
        assertEquals(true, ScrollGeometry(100f, 100f, 8f, listOf(0.75f)).isMeasured)
    }

    private fun sanitizeLabel(label: String?) = PdfMusicConfig.sanitizeOrNull(
        documentId = "doc-1",
        activeMode = "MANUAL",
        bpm = null,
        beatsPerBar = null,
        timeSignatureLabel = label,
        measureInputMode = null,
        totalBars = null,
        barsPerPage = null,
        durationSeconds = null,
        createdAt = 1L,
        updatedAt = 2L
    )!!.timeSignatureLabel

    @Test
    fun `sanitizeOrNull keeps only allowlisted time signature labels`() {
        assertEquals("4/4", sanitizeLabel("4/4"))
        assertEquals("6/8", sanitizeLabel(" 6/8 "))
        assertNull(sanitizeLabel("7/9"))
        assertNull(sanitizeLabel("<script>"))
        assertNull(sanitizeLabel("x".repeat(100_000)))
        assertNull(sanitizeLabel(null))
    }
}
