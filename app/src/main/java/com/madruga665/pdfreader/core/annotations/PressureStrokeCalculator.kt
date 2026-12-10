package com.madruga665.pdfreader.core.annotations

import kotlin.math.pow

data class StrokeRenderSegment(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val widthPx: Float
)

/**
 * Pure stylus pressure width calculator with exponential moving average smoothing
 * and deterministic uniform fallback when hardware does not report valid pressure (RF-06, CA-05).
 */
object PressureStrokeCalculator {

    const val EMA_ALPHA: Float = 0.35f
    const val MIN_WIDTH_MULTIPLIER: Float = 0.45f
    const val MAX_WIDTH_MULTIPLIER: Float = 1.65f
    const val PRESSURE_EXPONENT: Float = 0.85f
    const val MIN_VALID_PRESSURE: Float = 0.001f
    const val PRESSURE_VARIATION_EPSILON: Float = 0.02f
    private const val CONSTANT_FULL_PRESSURE_THRESHOLD: Float = 0.99f

    fun hasMeaningfulPressure(points: List<NormalizedPoint>): Boolean {
        if (points.isEmpty()) return false
        var minP = Float.POSITIVE_INFINITY
        var maxP = Float.NEGATIVE_INFINITY
        var validCount = 0

        for (pt in points) {
            val p = pt.pressure ?: continue
            if (!p.isFinite() || p <= MIN_VALID_PRESSURE) continue
            val clamped = p.coerceIn(0.0f, 1.0f)
            if (clamped < minP) minP = clamped
            if (clamped > maxP) maxP = clamped
            validCount++
        }

        if (validCount == 0) return false
        if ((maxP - minP) > PRESSURE_VARIATION_EPSILON) return true
        // Single or uniform stylus tap with an actual non-default pressure value (< 0.99f)
        return maxP < CONSTANT_FULL_PRESSURE_THRESHOLD
    }

    fun pressureToWidthMultiplier(smoothedPressure: Float): Float {
        if (!smoothedPressure.isFinite()) return 1.0f
        val clamped = smoothedPressure.coerceIn(0.0f, 1.0f)
        val curved = clamped.toDouble().pow(PRESSURE_EXPONENT.toDouble()).toFloat()
        return (MIN_WIDTH_MULTIPLIER + (MAX_WIDTH_MULTIPLIER - MIN_WIDTH_MULTIPLIER) * curved)
            .coerceIn(MIN_WIDTH_MULTIPLIER, MAX_WIDTH_MULTIPLIER)
    }

    fun computePointWidthsPx(
        points: List<NormalizedPoint>,
        baseWidthPx: Float,
        isPressureSensitive: Boolean
    ): List<Float> {
        if (points.isEmpty()) return emptyList()
        val safeBase = if (baseWidthPx.isFinite() && baseWidthPx > 0.0f) baseWidthPx else 1.0f
        if (!isPressureSensitive || !hasMeaningfulPressure(points)) {
            return List(points.size) { safeBase }
        }

        val widths = ArrayList<Float>(points.size)
        var smoothed: Float? = null

        for (pt in points) {
            val raw = pt.pressure?.takeIf { it.isFinite() && it > MIN_VALID_PRESSURE }?.coerceIn(0.0f, 1.0f)
            val currentSmoothed = when {
                raw == null -> smoothed ?: 0.5f
                smoothed == null -> raw
                else -> EMA_ALPHA * raw + (1.0f - EMA_ALPHA) * smoothed
            }
            smoothed = currentSmoothed
            widths.add(safeBase * pressureToWidthMultiplier(currentSmoothed))
        }
        return widths
    }

    fun buildSegments(
        points: List<NormalizedPoint>,
        pageWidthPx: Float,
        pageHeightPx: Float,
        strokeWidthRatio: Float,
        isPressureSensitive: Boolean
    ): List<StrokeRenderSegment> {
        if (points.isEmpty()) return emptyList()
        val baseWidthPx = AnnotationCoordinateMapper.strokeWidthToPixels(strokeWidthRatio, pageWidthPx)
            .coerceAtLeast(0.5f)
        val widths = computePointWidthsPx(points, baseWidthPx, isPressureSensitive)

        if (points.size == 1) {
            val ptPx = AnnotationCoordinateMapper.toPagePixels(points[0], pageWidthPx, pageHeightPx)
            return listOf(
                StrokeRenderSegment(
                    startX = ptPx.x,
                    startY = ptPx.y,
                    endX = ptPx.x,
                    endY = ptPx.y,
                    widthPx = widths[0]
                )
            )
        }

        val segments = ArrayList<StrokeRenderSegment>(points.size - 1)
        var prevPx = AnnotationCoordinateMapper.toPagePixels(points[0], pageWidthPx, pageHeightPx)
        for (i in 1 until points.size) {
            val currPx = AnnotationCoordinateMapper.toPagePixels(points[i], pageWidthPx, pageHeightPx)
            val segWidth = (widths[i - 1] + widths[i]) * 0.5f
            segments.add(
                StrokeRenderSegment(
                    startX = prevPx.x,
                    startY = prevPx.y,
                    endX = currPx.x,
                    endY = currPx.y,
                    widthPx = segWidth
                )
            )
            prevPx = currPx
        }
        return segments
    }
}
