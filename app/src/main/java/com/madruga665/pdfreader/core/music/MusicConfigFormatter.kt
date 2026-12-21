package com.madruga665.pdfreader.core.music

import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object MusicConfigFormatter {

    fun formatDuration(seconds: Double): String {
        val total = seconds.coerceAtLeast(0.0).roundToLong()
        val minutes = (total / 60).toString().padStart(2, '0')
        val secs = (total % 60).toString().padStart(2, '0')
        return "$minutes:$secs"
    }

    fun badgeText(config: PdfMusicConfig, appliedSpeedPxPerSec: Float?): String? {
        if (appliedSpeedPxPerSec == null) return null
        val speed = "${appliedSpeedPxPerSec.roundToInt()} px/s"
        return when (config.activeMode) {
            MusicScrollMode.BPM -> config.bpm?.let { "${formatNumber(it)} BPM · $speed" }
            MusicScrollMode.DURATION -> config.durationSeconds?.let { "${formatDuration(it.toDouble())} · $speed" }
            MusicScrollMode.MANUAL -> null
        }
    }

    fun formatPreviewSpeed(pxPerSec: Float): String = String.format(Locale.US, "%.1f px/s", pxPerSec)

    fun formatEffectiveBars(bars: Double): String =
        if (bars % 1.0 == 0.0) bars.toLong().toString() else String.format(Locale.US, "%.1f", bars)

    fun formatNumber(value: Double): String =
        if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
}
