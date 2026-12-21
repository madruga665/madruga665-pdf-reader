package com.madruga665.pdfreader.core.music

enum class MusicScrollMode {
    MANUAL,
    BPM,
    DURATION;

    companion object {
        fun fromStorageValue(raw: String?): MusicScrollMode =
            entries.firstOrNull { it.name == raw?.trim() } ?: MANUAL
    }
}

enum class MeasureInputMode {
    TOTAL_BARS,
    BARS_PER_PAGE;

    companion object {
        fun fromStorageValue(raw: String?): MeasureInputMode =
            entries.firstOrNull { it.name == raw?.trim() } ?: TOTAL_BARS
    }
}

enum class MusicScrollWarning {
    NONE,
    NO_SCROLL_NEEDED,
    CLAMPED_MIN,
    CLAMPED_MAX
}

enum class TimeSignaturePreset(val label: String, val beatsPerBar: Double) {
    TWO_FOUR("2/4", 2.0),
    THREE_FOUR("3/4", 3.0),
    FOUR_FOUR("4/4", 4.0),
    FIVE_FOUR("5/4", 5.0),
    SIX_EIGHT("6/8", 6.0),
    TWELVE_EIGHT("12/8", 12.0)
}

object MusicScrollLimits {
    const val MIN_BPM = 20.0
    const val MAX_BPM = 300.0
    const val MIN_BEATS_PER_BAR = 1.0
    const val MAX_BEATS_PER_BAR = 16.0
    const val DEFAULT_BEATS_PER_BAR = 4.0
    const val MIN_TOTAL_BARS = 1
    const val MAX_TOTAL_BARS = 9999
    const val MAX_BARS_PER_PAGE = 500.0
    const val MIN_DURATION_SECONDS = 5
    const val MAX_DURATION_SECONDS = 10800
    const val MIN_SPEED_PX_PER_SEC = 1.0
    const val MAX_SPEED_PX_PER_SEC = 500.0
    const val TAP_RESET_MS = 3000L
    const val TAP_MAX_INTERVALS = 8
}

data class PdfMusicConfig(
    val documentId: String,
    val activeMode: MusicScrollMode = MusicScrollMode.MANUAL,
    val bpm: Double? = null,
    val beatsPerBar: Double? = null,
    val timeSignatureLabel: String? = null,
    val measureInputMode: MeasureInputMode? = null,
    val totalBars: Int? = null,
    val barsPerPage: Double? = null,
    val durationSeconds: Int? = null,
    val createdAt: Long,
    val updatedAt: Long
) {
    init {
        require(documentId.isNotBlank()) { "documentId cannot be blank" }
        require(createdAt > 0L) { "createdAt must be > 0" }
        require(updatedAt > 0L) { "updatedAt must be > 0" }
        if (bpm != null) {
            require(bpm.isFinite() && bpm in MusicScrollLimits.MIN_BPM..MusicScrollLimits.MAX_BPM) {
                "bpm out of range: $bpm"
            }
        }
        if (beatsPerBar != null) {
            require(
                beatsPerBar.isFinite() &&
                    beatsPerBar in MusicScrollLimits.MIN_BEATS_PER_BAR..MusicScrollLimits.MAX_BEATS_PER_BAR
            ) { "beatsPerBar out of range: $beatsPerBar" }
        }
        if (totalBars != null) {
            require(totalBars in MusicScrollLimits.MIN_TOTAL_BARS..MusicScrollLimits.MAX_TOTAL_BARS) {
                "totalBars out of range: $totalBars"
            }
        }
        if (barsPerPage != null) {
            require(barsPerPage.isFinite() && barsPerPage > 0.0 && barsPerPage <= MusicScrollLimits.MAX_BARS_PER_PAGE) {
                "barsPerPage out of range: $barsPerPage"
            }
        }
        if (durationSeconds != null) {
            require(durationSeconds in MusicScrollLimits.MIN_DURATION_SECONDS..MusicScrollLimits.MAX_DURATION_SECONDS) {
                "durationSeconds out of range: $durationSeconds"
            }
        }
        when (activeMode) {
            MusicScrollMode.BPM -> require(hasBpmParameters) { "BPM mode requires complete BPM parameters" }
            MusicScrollMode.DURATION -> require(hasDurationParameters) { "DURATION mode requires durationSeconds" }
            MusicScrollMode.MANUAL -> Unit
        }
    }

    val hasBpmParameters: Boolean
        get() = bpm != null && beatsPerBar != null && when (measureInputMode) {
            MeasureInputMode.TOTAL_BARS -> totalBars != null
            MeasureInputMode.BARS_PER_PAGE -> barsPerPage != null
            null -> false
        }

    val hasDurationParameters: Boolean
        get() = durationSeconds != null

    companion object {
        fun sanitizeOrNull(
            documentId: String,
            activeMode: String?,
            bpm: Double?,
            beatsPerBar: Double?,
            timeSignatureLabel: String?,
            measureInputMode: String?,
            totalBars: Int?,
            barsPerPage: Double?,
            durationSeconds: Int?,
            createdAt: Long,
            updatedAt: Long
        ): PdfMusicConfig? = runCatching {
            PdfMusicConfig(
                documentId = documentId,
                activeMode = MusicScrollMode.fromStorageValue(activeMode),
                bpm = bpm,
                beatsPerBar = beatsPerBar,
                timeSignatureLabel = timeSignatureLabel?.trim()
                    ?.takeIf { raw -> TimeSignaturePreset.entries.any { it.label == raw } },
                measureInputMode = measureInputMode?.let(MeasureInputMode::fromStorageValue),
                totalBars = totalBars,
                barsPerPage = barsPerPage,
                durationSeconds = durationSeconds,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }.getOrNull()
    }
}

data class ScrollGeometry(
    val viewportWidthPx: Float,
    val viewportHeightPx: Float,
    val pageSpacingPx: Float,
    val pageAspectRatios: List<Float>
) {
    val isMeasured: Boolean
        get() = viewportWidthPx > 0f && viewportHeightPx > 0f
}

data class MusicScrollResult(
    val durationSeconds: Double,
    val effectiveTotalBars: Double?,
    val scrollableDistancePx: Double,
    val rawSpeedPxPerSec: Double?,
    val appliedSpeedPxPerSec: Float?,
    val warning: MusicScrollWarning
)

data class TapTempoState(
    val tapTimestampsMillis: List<Long> = emptyList(),
    val bpm: Int? = null
)

enum class MusicConfigField {
    BPM,
    BEATS_PER_BAR,
    TOTAL_BARS,
    BARS_PER_PAGE,
    DURATION_MINUTES,
    DURATION_SECONDS
}

enum class MusicConfigError {
    REQUIRED,
    NOT_A_NUMBER,
    OUT_OF_RANGE
}

data class MusicConfigDraft(
    val selectedMode: MusicScrollMode = MusicScrollMode.BPM,
    val bpmText: String = "",
    val beatsPerBarText: String = "4",
    val timeSignatureLabel: String? = TimeSignaturePreset.FOUR_FOUR.label,
    val measureInputMode: MeasureInputMode = MeasureInputMode.TOTAL_BARS,
    val totalBarsText: String = "",
    val barsPerPageText: String = "",
    val durationMinutesText: String = "",
    val durationSecondsText: String = ""
)
