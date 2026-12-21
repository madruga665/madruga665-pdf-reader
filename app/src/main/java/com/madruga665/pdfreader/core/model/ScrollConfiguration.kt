package com.madruga665.pdfreader.core.model

import kotlin.math.roundToInt

data class ScrollConfiguration(
    val isScrolling: Boolean = false,
    val velocityPxPerSec: Float = SpeedPreset.MEDIUM.speedPxPerSec,
    val activePreset: SpeedPreset = SpeedPreset.MEDIUM,
    val isOverlayVisible: Boolean = true
) {
    init {
        require(velocityPxPerSec in MIN_COMPUTED_VELOCITY_PX_PER_SEC..MAX_VELOCITY_PX_PER_SEC) {
            "velocityPxPerSec must be within $MIN_COMPUTED_VELOCITY_PX_PER_SEC and $MAX_VELOCITY_PX_PER_SEC, was $velocityPxPerSec"
        }
    }

    companion object {
        const val MIN_VELOCITY_PX_PER_SEC = 10.0f
        const val MAX_VELOCITY_PX_PER_SEC = 500.0f
        const val MIN_COMPUTED_VELOCITY_PX_PER_SEC = 1.0f
        const val FINE_ADJUST_STEP_PX_PER_SEC = 1.0f

        fun stepVelocity(currentVelocityPxPerSec: Float, deltaSteps: Int): Float {
            val baseSpeed = if (currentVelocityPxPerSec.isFinite()) {
                currentVelocityPxPerSec.roundToInt().toFloat()
            } else {
                SpeedPreset.MEDIUM.speedPxPerSec
            }
            return (baseSpeed + deltaSteps * FINE_ADJUST_STEP_PX_PER_SEC)
                .coerceIn(MIN_VELOCITY_PX_PER_SEC, MAX_VELOCITY_PX_PER_SEC)
        }
    }
}
