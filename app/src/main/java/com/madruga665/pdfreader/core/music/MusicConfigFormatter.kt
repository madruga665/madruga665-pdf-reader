package com.madruga665.pdfreader.core.music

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

    fun formatNumber(value: Double): String =
        if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
}
