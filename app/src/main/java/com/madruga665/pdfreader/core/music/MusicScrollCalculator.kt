package com.madruga665.pdfreader.core.music

object MusicScrollCalculator {

    fun effectiveTotalBars(config: PdfMusicConfig, pageCount: Int): Double? =
        when (config.measureInputMode) {
            MeasureInputMode.TOTAL_BARS -> config.totalBars?.toDouble()
            MeasureInputMode.BARS_PER_PAGE -> config.barsPerPage?.takeIf { pageCount > 0 }?.let { it * pageCount }
            null -> null
        }

    fun durationSeconds(config: PdfMusicConfig, mode: MusicScrollMode, pageCount: Int): Double? =
        when (mode) {
            MusicScrollMode.BPM -> {
                val bpm = config.bpm
                val beats = config.beatsPerBar
                val total = effectiveTotalBars(config, pageCount)
                if (bpm == null || beats == null || total == null) null else total * beats / bpm * 60.0
            }
            MusicScrollMode.DURATION -> config.durationSeconds?.toDouble()
            MusicScrollMode.MANUAL -> null
        }?.takeIf { it.isFinite() && it > 0.0 }

    fun compute(config: PdfMusicConfig, mode: MusicScrollMode, pageCount: Int, distancePx: Double): MusicScrollResult? {
        val duration = durationSeconds(config, mode, pageCount) ?: return null
        val totalBars = if (mode == MusicScrollMode.BPM) effectiveTotalBars(config, pageCount) else null
        if (!(distancePx > 0.0)) {
            return MusicScrollResult(duration, totalBars, 0.0, null, null, MusicScrollWarning.NO_SCROLL_NEEDED)
        }
        val raw = distancePx / duration
        val applied = raw.coerceIn(MusicScrollLimits.MIN_SPEED_PX_PER_SEC, MusicScrollLimits.MAX_SPEED_PX_PER_SEC)
        val warning = when {
            raw < MusicScrollLimits.MIN_SPEED_PX_PER_SEC -> MusicScrollWarning.CLAMPED_MIN
            raw > MusicScrollLimits.MAX_SPEED_PX_PER_SEC -> MusicScrollWarning.CLAMPED_MAX
            else -> MusicScrollWarning.NONE
        }
        return MusicScrollResult(duration, totalBars, distancePx, raw, applied.toFloat(), warning)
    }
}
