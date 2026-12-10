package com.madruga665.pdfreader.core.annotations

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0.0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0.0f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    fun contains(x: Float, y: Float, paddingX: Float = 0.0f, paddingY: Float = 0.0f): Boolean =
        x >= left - paddingX && x <= right + paddingX && y >= top - paddingY && y <= bottom + paddingY
}

data class ArrowHeadGeometry(
    val tip: PagePointPx,
    val leftWing: PagePointPx,
    val rightWing: PagePointPx
)

data class NormalizedArrowHead(
    val tip: NormalizedPoint,
    val leftWing: NormalizedPoint,
    val rightWing: NormalizedPoint
)

/**
 * Pure shape & text-box geometry helpers shared by Compose Canvas, PDF export Canvas,
 * and eraser hit-testing so rendering and collision match identically.
 */
object AnnotationGeometry {

    private const val ARROW_WING_ANGLE_RAD: Double = 30.0 * PI / 180.0
    private const val AVERAGE_CHAR_WIDTH_FACTOR: Float = 0.58f
    private const val LINE_HEIGHT_FACTOR: Float = 1.35f
    private const val TEXT_BOX_HORIZONTAL_PADDING_FACTOR: Float = 0.55f
    private const val TEXT_BOX_VERTICAL_PADDING_FACTOR: Float = 0.45f

    fun normalizedBounds(start: NormalizedPoint, end: NormalizedPoint): NormalizedRect =
        NormalizedRect(
            left = min(start.x, end.x),
            top = min(start.y, end.y),
            right = max(start.x, end.x),
            bottom = max(start.y, end.y)
        )

    fun computeArrowHeadPx(
        start: PagePointPx,
        end: PagePointPx,
        strokeWidthPx: Float
    ): ArrowHeadGeometry {
        val dx = end.x - start.x
        val dy = end.y - start.y
        val shaftLength = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (shaftLength <= 0.001f) {
            return ArrowHeadGeometry(tip = end, leftWing = end, rightWing = end)
        }

        val safeStroke = strokeWidthPx.coerceAtLeast(1.0f)
        val idealLength = safeStroke * 4.0f
        val wingLength = idealLength
            .coerceAtLeast(safeStroke * 2.5f)
            .coerceAtMost(shaftLength * 0.45f)

        val angle = atan2(dy.toDouble(), dx.toDouble())
        val leftAngle = angle + PI - ARROW_WING_ANGLE_RAD
        val rightAngle = angle + PI + ARROW_WING_ANGLE_RAD

        val leftWing = PagePointPx(
            x = end.x + (wingLength * cos(leftAngle)).toFloat(),
            y = end.y + (wingLength * sin(leftAngle)).toFloat()
        )
        val rightWing = PagePointPx(
            x = end.x + (wingLength * cos(rightAngle)).toFloat(),
            y = end.y + (wingLength * sin(rightAngle)).toFloat()
        )
        return ArrowHeadGeometry(tip = end, leftWing = leftWing, rightWing = rightWing)
    }

    fun computeArrowHeadNormalized(
        start: NormalizedPoint,
        end: NormalizedPoint,
        strokeWidthRatio: Float,
        pageAspectRatio: Float
    ): NormalizedArrowHead {
        val safeAspect = sanitizeAspectRatio(pageAspectRatio)
        val virtualWidth = 1000.0f
        val virtualHeight = virtualWidth / safeAspect
        val startPx = AnnotationCoordinateMapper.toPagePixels(start, virtualWidth, virtualHeight)
        val endPx = AnnotationCoordinateMapper.toPagePixels(end, virtualWidth, virtualHeight)
        val strokePx = AnnotationCoordinateMapper.strokeWidthToPixels(strokeWidthRatio, virtualWidth)
        val arrowPx = computeArrowHeadPx(startPx, endPx, strokePx)
        return NormalizedArrowHead(
            tip = AnnotationCoordinateMapper.toNormalized(arrowPx.tip.x, arrowPx.tip.y, virtualWidth, virtualHeight),
            leftWing = AnnotationCoordinateMapper.toNormalized(arrowPx.leftWing.x, arrowPx.leftWing.y, virtualWidth, virtualHeight),
            rightWing = AnnotationCoordinateMapper.toNormalized(arrowPx.rightWing.x, arrowPx.rightWing.y, virtualWidth, virtualHeight)
        )
    }

    /**
     * Estimates the normalized bounding box of a [PdfAnnotation.TextNote], confined strictly
     * inside [0.0, 1.0] while honoring the page aspect ratio (width / height).
     */
    fun estimateTextNoteBounds(
        note: PdfAnnotation.TextNote,
        pageAspectRatio: Float
    ): NormalizedRect {
        val safeAspect = sanitizeAspectRatio(pageAspectRatio)
        val left = note.position.x.coerceIn(0.0f, 1.0f)
        val top = note.position.y.coerceIn(0.0f, 1.0f)
        val availableWidth = (1.0f - left).coerceAtLeast(0.05f)
        val maxBoxWidth = min(note.maxWidthRatio, availableWidth).coerceAtLeast(0.0f)
        val minWidth = (note.fontSizeRatio * 2.0f).coerceIn(0.0f, maxBoxWidth)

        val avgCharWidth = (note.fontSizeRatio * AVERAGE_CHAR_WIDTH_FACTOR).coerceAtLeast(0.004f)
        val padX = note.fontSizeRatio * TEXT_BOX_HORIZONTAL_PADDING_FACTOR
        val innerMaxWidth = (maxBoxWidth - padX * 2f).coerceAtLeast(avgCharWidth * 2f)
        val charsPerLine = max(1, (innerMaxWidth / avgCharWidth).toInt())

        val paragraphs = note.text.split('\n')
        var totalLines = 0
        var longestLineChars = 0
        for (paragraph in paragraphs) {
            val len = paragraph.length
            if (len == 0) {
                totalLines += 1
            } else {
                val wrapped = ceil(len.toDouble() / charsPerLine.toDouble()).toInt().coerceAtLeast(1)
                totalLines += wrapped
                longestLineChars = max(longestLineChars, min(len, charsPerLine))
            }
        }
        totalLines = totalLines.coerceAtLeast(1)

        val estimatedWidth = (longestLineChars * avgCharWidth + padX * 2f)
            .coerceIn(minWidth, maxBoxWidth)

        // fontSizeRatio is relative to pageWidth; multiplying by aspectRatio (width/height)
        // converts width-relative height into height-normalized coordinates.
        val lineHeightNormY = note.fontSizeRatio * LINE_HEIGHT_FACTOR * safeAspect
        val padY = note.fontSizeRatio * TEXT_BOX_VERTICAL_PADDING_FACTOR * safeAspect
        val estimatedHeight = (totalLines * lineHeightNormY + padY * 2f).coerceAtLeast(lineHeightNormY)

        val right = (left + estimatedWidth).coerceIn(left, 1.0f)
        val bottom = (top + estimatedHeight).coerceIn(top, 1.0f)

        return NormalizedRect(left = left, top = top, right = right, bottom = bottom)
    }

    private fun sanitizeAspectRatio(pageAspectRatio: Float): Float =
        if (pageAspectRatio.isFinite() && pageAspectRatio > 0.0f) {
            pageAspectRatio.coerceIn(0.2f, 5.0f)
        } else {
            0.75f
        }
}
