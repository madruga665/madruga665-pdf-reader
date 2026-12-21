package com.madruga665.pdfreader.core.music

object MusicConfigValidator {

    private sealed interface Parsed<out T> {
        data class Ok<T>(val value: T) : Parsed<T>
        data class Err(val error: MusicConfigError) : Parsed<Nothing>
    }

    private fun parseDouble(text: String, range: (Double) -> Boolean): Parsed<Double> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return Parsed.Err(MusicConfigError.REQUIRED)
        val value = trimmed.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
            ?: return Parsed.Err(MusicConfigError.NOT_A_NUMBER)
        return if (range(value)) Parsed.Ok(value) else Parsed.Err(MusicConfigError.OUT_OF_RANGE)
    }

    private fun parseInt(text: String, range: IntRange): Parsed<Int> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return Parsed.Err(MusicConfigError.REQUIRED)
        val value = trimmed.toIntOrNull() ?: return Parsed.Err(MusicConfigError.NOT_A_NUMBER)
        return if (value in range) Parsed.Ok(value) else Parsed.Err(MusicConfigError.OUT_OF_RANGE)
    }

    private fun bpm(draft: MusicConfigDraft) =
        parseDouble(draft.bpmText) { it in MusicScrollLimits.MIN_BPM..MusicScrollLimits.MAX_BPM }

    private fun beatsPerBar(draft: MusicConfigDraft) =
        parseDouble(draft.beatsPerBarText) { it in MusicScrollLimits.MIN_BEATS_PER_BAR..MusicScrollLimits.MAX_BEATS_PER_BAR }

    private fun totalBars(draft: MusicConfigDraft) =
        parseInt(draft.totalBarsText, MusicScrollLimits.MIN_TOTAL_BARS..MusicScrollLimits.MAX_TOTAL_BARS)

    private fun barsPerPage(draft: MusicConfigDraft) =
        parseDouble(draft.barsPerPageText) { it > 0.0 && it <= MusicScrollLimits.MAX_BARS_PER_PAGE }

    private fun validateDuration(draft: MusicConfigDraft): Pair<Map<MusicConfigField, MusicConfigError>, Int?> {
        val minutesText = draft.durationMinutesText.trim()
        val secondsText = draft.durationSecondsText.trim()
        if (minutesText.isEmpty() && secondsText.isEmpty()) {
            return mapOf(
                MusicConfigField.DURATION_MINUTES to MusicConfigError.REQUIRED,
                MusicConfigField.DURATION_SECONDS to MusicConfigError.REQUIRED
            ) to null
        }
        val minutes = parseInt(minutesText.ifEmpty { "0" }, 0..Int.MAX_VALUE / 60)
        val seconds = parseInt(secondsText.ifEmpty { "0" }, 0..59)
        val errors = buildMap {
            if (minutes is Parsed.Err) put(MusicConfigField.DURATION_MINUTES, minutes.error)
            if (seconds is Parsed.Err) put(MusicConfigField.DURATION_SECONDS, seconds.error)
        }
        if (minutes !is Parsed.Ok || seconds !is Parsed.Ok) return errors to null
        val total = minutes.value * 60 + seconds.value
        return when {
            total < MusicScrollLimits.MIN_DURATION_SECONDS ->
                mapOf(MusicConfigField.DURATION_SECONDS to MusicConfigError.OUT_OF_RANGE) to null
            total > MusicScrollLimits.MAX_DURATION_SECONDS ->
                mapOf(MusicConfigField.DURATION_MINUTES to MusicConfigError.OUT_OF_RANGE) to null
            else -> emptyMap<MusicConfigField, MusicConfigError>() to total
        }
    }

    fun validate(draft: MusicConfigDraft): Map<MusicConfigField, MusicConfigError> = when (draft.selectedMode) {
        MusicScrollMode.MANUAL -> emptyMap()
        MusicScrollMode.DURATION -> validateDuration(draft).first
        MusicScrollMode.BPM -> buildMap {
            (bpm(draft) as? Parsed.Err)?.let { put(MusicConfigField.BPM, it.error) }
            (beatsPerBar(draft) as? Parsed.Err)?.let { put(MusicConfigField.BEATS_PER_BAR, it.error) }
            when (draft.measureInputMode) {
                MeasureInputMode.TOTAL_BARS ->
                    (totalBars(draft) as? Parsed.Err)?.let { put(MusicConfigField.TOTAL_BARS, it.error) }
                MeasureInputMode.BARS_PER_PAGE ->
                    (barsPerPage(draft) as? Parsed.Err)?.let { put(MusicConfigField.BARS_PER_PAGE, it.error) }
            }
        }
    }

    fun toConfig(
        draft: MusicConfigDraft,
        documentId: String,
        existing: PdfMusicConfig?,
        nowMillis: Long
    ): PdfMusicConfig? {
        if (validate(draft).isNotEmpty()) return null
        val base = existing ?: PdfMusicConfig(documentId = documentId, createdAt = nowMillis, updatedAt = nowMillis)
        return runCatching {
            when (draft.selectedMode) {
                MusicScrollMode.MANUAL -> base.copy(documentId = documentId, activeMode = MusicScrollMode.MANUAL, updatedAt = nowMillis)
                MusicScrollMode.DURATION -> base.copy(
                    documentId = documentId,
                    activeMode = MusicScrollMode.DURATION,
                    durationSeconds = validateDuration(draft).second,
                    updatedAt = nowMillis
                )
                MusicScrollMode.BPM -> base.copy(
                    documentId = documentId,
                    activeMode = MusicScrollMode.BPM,
                    bpm = (bpm(draft) as Parsed.Ok).value,
                    beatsPerBar = (beatsPerBar(draft) as Parsed.Ok).value,
                    timeSignatureLabel = draft.timeSignatureLabel,
                    measureInputMode = draft.measureInputMode,
                    totalBars = if (draft.measureInputMode == MeasureInputMode.TOTAL_BARS) {
                        (totalBars(draft) as Parsed.Ok).value
                    } else {
                        base.totalBars
                    },
                    barsPerPage = if (draft.measureInputMode == MeasureInputMode.BARS_PER_PAGE) {
                        (barsPerPage(draft) as Parsed.Ok).value
                    } else {
                        base.barsPerPage
                    },
                    updatedAt = nowMillis
                )
            }
        }.getOrNull()
    }
}
