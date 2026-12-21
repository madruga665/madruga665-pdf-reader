package com.madruga665.pdfreader.core.music

object ScrollableDistanceCalculator {
    private const val MIN_RATIO = 0.2
    private const val MAX_RATIO = 5.0
    private const val FALLBACK_RATIO = 0.75

    fun contentHeightPx(geometry: ScrollGeometry): Double {
        val width = geometry.viewportWidthPx.toDouble()
        val spacing = geometry.pageSpacingPx.toDouble()
        return geometry.pageAspectRatios.sumOf { raw ->
            val ratio = raw.toDouble().takeIf { it.isFinite() } ?: FALLBACK_RATIO
            width / ratio.coerceIn(MIN_RATIO, MAX_RATIO) + spacing
        }
    }

    fun scrollableDistancePx(geometry: ScrollGeometry): Double {
        if (!geometry.isMeasured) return 0.0
        return maxOf(0.0, contentHeightPx(geometry) - geometry.viewportHeightPx)
    }
}
