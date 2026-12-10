package com.madruga665.pdfreader.core.annotations

data class PagePointPx(
    val x: Float,
    val y: Float
)

/**
 * Pure coordinate converter between page pixel/point space and normalized [0.0, 1.0] coordinates.
 *
 * `strokeWidthRatio` and `fontSizeRatio` use `pageWidthPx` (or `pageWidthPt` during PDF export)
 * as the canonical reference dimension so Compose Canvas and PDF export match identically (RN-06, RNF-03).
 */
object AnnotationCoordinateMapper {

    fun toNormalized(
        pxX: Float,
        pxY: Float,
        pageWidthPx: Float,
        pageHeightPx: Float,
        pressure: Float? = null
    ): NormalizedPoint {
        if (!pageWidthPx.isFinite() || !pageHeightPx.isFinite() || pageWidthPx <= 0.0f || pageHeightPx <= 0.0f) {
            return NormalizedPoint.clamped(0.0f, 0.0f, pressure)
        }
        return NormalizedPoint.clamped(
            x = pxX / pageWidthPx,
            y = pxY / pageHeightPx,
            pressure = pressure
        )
    }

    fun toPagePixels(
        point: NormalizedPoint,
        pageWidthPx: Float,
        pageHeightPx: Float
    ): PagePointPx {
        val safeW = if (pageWidthPx.isFinite() && pageWidthPx > 0.0f) pageWidthPx else 0.0f
        val safeH = if (pageHeightPx.isFinite() && pageHeightPx > 0.0f) pageHeightPx else 0.0f
        return PagePointPx(
            x = point.x * safeW,
            y = point.y * safeH
        )
    }

    fun strokeWidthToPixels(
        strokeWidthRatio: Float,
        pageWidthPx: Float
    ): Float {
        if (!pageWidthPx.isFinite() || pageWidthPx <= 0.0f) return 0.0f
        val safeRatio = AnnotationConstraints.sanitizeStrokeWidthRatio(strokeWidthRatio)
        return safeRatio * pageWidthPx
    }

    fun fontSizeToPixels(
        fontSizeRatio: Float,
        pageWidthPx: Float
    ): Float {
        if (!pageWidthPx.isFinite() || pageWidthPx <= 0.0f) return 0.0f
        val safeRatio = AnnotationConstraints.sanitizeFontSizeRatio(fontSizeRatio)
        return safeRatio * pageWidthPx
    }
}
