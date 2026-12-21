package com.madruga665.pdfreader.core.music

import kotlin.math.roundToInt

object TapTempoCalculator {

    fun tap(state: TapTempoState, nowMillis: Long): TapTempoState {
        val last = state.tapTimestampsMillis.lastOrNull()
        if (last == null || nowMillis < last || nowMillis - last > MusicScrollLimits.TAP_RESET_MS) {
            return TapTempoState(listOf(nowMillis), null)
        }
        val taps = (state.tapTimestampsMillis + nowMillis).takeLast(MusicScrollLimits.TAP_MAX_INTERVALS + 1)
        val averageMs = (taps.last() - taps.first()).toDouble() / (taps.size - 1)
        val bpm = if (averageMs <= 0.0) {
            MusicScrollLimits.MAX_BPM.toInt()
        } else {
            (60000.0 / averageMs).roundToInt()
                .coerceIn(MusicScrollLimits.MIN_BPM.toInt(), MusicScrollLimits.MAX_BPM.toInt())
        }
        return TapTempoState(taps, bpm)
    }
}
