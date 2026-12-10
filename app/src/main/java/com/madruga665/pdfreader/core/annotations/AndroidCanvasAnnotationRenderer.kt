package com.madruga665.pdfreader.core.annotations

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Vector annotation renderer onto [android.graphics.Canvas] (used by `PdfDocument.Page.canvas`
 * during offline annotated PDF export) sharing exact normalized geometry, pressure calculation,
 * and translucency rules with the interactive reader overlay (RF-06, RF-07, RF-10, RF-11, RN-06,
 * RN-07, RN-14, RF-17).
 */
class AndroidCanvasAnnotationRenderer internal constructor(
    private val measureIntrinsicLineHeight: (TextPaint) -> Float
) {

    constructor() : this(DEFAULT_LINE_HEIGHT_MEASURER)

    fun renderPageAnnotations(
        canvas: Canvas,
        annotations: List<PdfAnnotation>,
        pageWidthPt: Float,
        pageHeightPt: Float
    ) {
        if (annotations.isEmpty()) return
        if (!pageWidthPt.isFinite() || !pageHeightPt.isFinite() || pageWidthPt <= 0.0f || pageHeightPt <= 0.0f) {
            return
        }

        val saveCount = canvas.save()
        try {
            canvas.clipRect(0.0f, 0.0f, pageWidthPt, pageHeightPt)
            val ordered = annotations.sortedWith(ANNOTATION_ORDER)
            for (annotation in ordered) {
                renderAnnotation(canvas, annotation, pageWidthPt, pageHeightPt)
            }
        } finally {
            canvas.restoreToCount(saveCount)
        }
    }

    fun renderAnnotation(
        canvas: Canvas,
        annotation: PdfAnnotation,
        pageWidthPt: Float,
        pageHeightPt: Float
    ) {
        if (!pageWidthPt.isFinite() || !pageHeightPt.isFinite() || pageWidthPt <= 0.0f || pageHeightPt <= 0.0f) {
            return
        }
        when (annotation) {
            is PdfAnnotation.Stroke -> renderStroke(canvas, annotation, pageWidthPt, pageHeightPt)
            is PdfAnnotation.Shape -> renderShape(canvas, annotation, pageWidthPt, pageHeightPt)
            is PdfAnnotation.TextNote -> renderTextNote(canvas, annotation, pageWidthPt, pageHeightPt)
        }
    }

    private fun renderStroke(
        canvas: Canvas,
        stroke: PdfAnnotation.Stroke,
        pageWidthPt: Float,
        pageHeightPt: Float
    ) {
        when (stroke.kind) {
            StrokeKind.PEN -> renderPenStroke(canvas, stroke, pageWidthPt, pageHeightPt)
            StrokeKind.HIGHLIGHTER -> renderHighlighterStroke(canvas, stroke, pageWidthPt, pageHeightPt)
        }
    }

    private fun renderPenStroke(
        canvas: Canvas,
        stroke: PdfAnnotation.Stroke,
        pageWidthPt: Float,
        pageHeightPt: Float
    ) {
        val segments = PressureStrokeCalculator.buildSegments(
            points = stroke.points,
            pageWidthPx = pageWidthPt,
            pageHeightPx = pageHeightPt,
            strokeWidthRatio = stroke.strokeWidthRatio,
            isPressureSensitive = true
        )
        if (segments.isEmpty()) return

        val effectiveColor = computeEffectiveColorArgb(stroke.colorArgb, stroke.opacity)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = effectiveColor
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = effectiveColor
        }

        for (segment in segments) {
            if (isZeroLengthSegment(segment.startX, segment.startY, segment.endX, segment.endY)) {
                canvas.drawCircle(segment.startX, segment.startY, segment.widthPx * 0.5f, dotPaint)
            } else {
                strokePaint.strokeWidth = segment.widthPx
                canvas.drawLine(
                    segment.startX,
                    segment.startY,
                    segment.endX,
                    segment.endY,
                    strokePaint
                )
            }
        }
    }

    private fun renderHighlighterStroke(
        canvas: Canvas,
        stroke: PdfAnnotation.Stroke,
        pageWidthPt: Float,
        pageHeightPt: Float
    ) {
        val points = stroke.points
        if (points.isEmpty()) return

        val strokeWidthPt = AnnotationCoordinateMapper.strokeWidthToPixels(
            strokeWidthRatio = stroke.strokeWidthRatio,
            pageWidthPx = pageWidthPt
        ).coerceAtLeast(1.0f)

        // Enforce translucent alpha <= 0.35f with SRC_OVER so underlying PDF content stays readable (RN-14).
        val effectiveColor = computeEffectiveColorArgb(
            colorArgb = stroke.colorArgb,
            opacity = stroke.opacity,
            maxOpacity = AnnotationConstraints.HIGHLIGHTER_DEFAULT_OPACITY
        )
        val srcOverMode = PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)

        val mappedPoints = points.map { point ->
            AnnotationCoordinateMapper.toPagePixels(point, pageWidthPt, pageHeightPt)
        }
        val first = mappedPoints.first()
        val hasMovement = mappedPoints.any { !isZeroLengthSegment(first.x, first.y, it.x, it.y) }

        if (!hasMovement) {
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = effectiveColor
                xfermode = srcOverMode
            }
            canvas.drawCircle(first.x, first.y, strokeWidthPt * 0.5f, dotPaint)
            return
        }

        // Draw the entire highlighter stroke as a single Path so polyline vertices never double-darken.
        val path = Path().apply {
            moveTo(first.x, first.y)
            for (i in 1 until mappedPoints.size) {
                val pt = mappedPoints[i]
                lineTo(pt.x, pt.y)
            }
        }
        val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = strokeWidthPt
            color = effectiveColor
            xfermode = srcOverMode
        }
        canvas.drawPath(path, highlightPaint)
    }

    private fun renderShape(
        canvas: Canvas,
        shape: PdfAnnotation.Shape,
        pageWidthPt: Float,
        pageHeightPt: Float
    ) {
        val strokeWidthPt = AnnotationCoordinateMapper.strokeWidthToPixels(
            strokeWidthRatio = shape.strokeWidthRatio,
            pageWidthPx = pageWidthPt
        ).coerceAtLeast(0.5f)
        val effectiveColor = computeEffectiveColorArgb(shape.colorArgb, shape.opacity)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = strokeWidthPt
            color = effectiveColor
        }

        val startPx = AnnotationCoordinateMapper.toPagePixels(shape.start, pageWidthPt, pageHeightPt)
        val endPx = AnnotationCoordinateMapper.toPagePixels(shape.end, pageWidthPt, pageHeightPt)

        when (shape.kind) {
            ShapeKind.LINE -> {
                if (isZeroLengthSegment(startPx.x, startPx.y, endPx.x, endPx.y)) {
                    drawDot(canvas, startPx.x, startPx.y, strokeWidthPt * 0.5f, effectiveColor)
                } else {
                    canvas.drawLine(startPx.x, startPx.y, endPx.x, endPx.y, strokePaint)
                }
            }

            ShapeKind.ARROW -> {
                if (isZeroLengthSegment(startPx.x, startPx.y, endPx.x, endPx.y)) {
                    drawDot(canvas, startPx.x, startPx.y, strokeWidthPt * 0.5f, effectiveColor)
                } else {
                    canvas.drawLine(startPx.x, startPx.y, endPx.x, endPx.y, strokePaint)
                    val arrowHead = AnnotationGeometry.computeArrowHeadPx(
                        start = startPx,
                        end = endPx,
                        strokeWidthPx = strokeWidthPt
                    )
                    canvas.drawLine(
                        arrowHead.tip.x,
                        arrowHead.tip.y,
                        arrowHead.leftWing.x,
                        arrowHead.leftWing.y,
                        strokePaint
                    )
                    canvas.drawLine(
                        arrowHead.tip.x,
                        arrowHead.tip.y,
                        arrowHead.rightWing.x,
                        arrowHead.rightWing.y,
                        strokePaint
                    )
                }
            }

            ShapeKind.RECTANGLE -> {
                val bounds = AnnotationGeometry.normalizedBounds(shape.start, shape.end)
                val left = bounds.left * pageWidthPt
                val top = bounds.top * pageHeightPt
                val right = bounds.right * pageWidthPt
                val bottom = bounds.bottom * pageHeightPt
                if (isZeroLengthSegment(left, top, right, bottom)) {
                    drawDot(canvas, left, top, strokeWidthPt * 0.5f, effectiveColor)
                } else {
                    canvas.drawRect(left, top, right, bottom, strokePaint)
                }
            }

            ShapeKind.ELLIPSE -> {
                val bounds = AnnotationGeometry.normalizedBounds(shape.start, shape.end)
                val left = bounds.left * pageWidthPt
                val top = bounds.top * pageHeightPt
                val right = bounds.right * pageWidthPt
                val bottom = bounds.bottom * pageHeightPt
                if (isZeroLengthSegment(left, top, right, bottom)) {
                    drawDot(canvas, left, top, strokeWidthPt * 0.5f, effectiveColor)
                } else {
                    canvas.drawOval(RectF(left, top, right, bottom), strokePaint)
                }
            }
        }
    }

    private fun renderTextNote(
        canvas: Canvas,
        note: PdfAnnotation.TextNote,
        pageWidthPt: Float,
        pageHeightPt: Float
    ) {
        val fontSizePt = AnnotationCoordinateMapper.fontSizeToPixels(
            fontSizeRatio = note.fontSizeRatio,
            pageWidthPx = pageWidthPt
        ).coerceAtLeast(1.0f)

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = computeEffectiveColorArgb(note.colorArgb, note.opacity)
            textSize = fontSizePt
            typeface = Typeface.DEFAULT
        }

        val intrinsicLineHeightPt = measureIntrinsicLineHeight(textPaint)
        val spec = computeTextNoteLayoutSpec(
            note = note,
            pageWidthPt = pageWidthPt,
            pageHeightPt = pageHeightPt,
            intrinsicLineHeightPt = intrinsicLineHeightPt
        )

        val layout = StaticLayout.Builder
            .obtain(note.text, 0, note.text.length, textPaint, spec.layoutWidthPx)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(spec.lineSpacingAddPt, spec.lineSpacingMultiplier)
            .setIncludePad(false)
            .build()

        val textSave = canvas.save()
        try {
            canvas.translate(spec.renderX, spec.renderY)
            layout.draw(canvas)
        } finally {
            canvas.restoreToCount(textSave)
        }
    }

    private fun drawDot(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        effectiveColor: Int
    ) {
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = effectiveColor
        }
        canvas.drawCircle(cx, cy, radius, dotPaint)
    }

    private fun isZeroLengthSegment(x1: Float, y1: Float, x2: Float, y2: Float): Boolean =
        kotlin.math.abs(x2 - x1) < 0.001f && kotlin.math.abs(y2 - y1) < 0.001f

    internal data class TextNoteLayoutSpec(
        val renderX: Float,
        val renderY: Float,
        val fontSizePt: Float,
        val boxWidthPt: Float,
        val layoutWidthPx: Int,
        val targetLineHeightPt: Float,
        val lineSpacingAddPt: Float,
        val lineSpacingMultiplier: Float
    )

    companion object {
        private const val TEXT_LINE_HEIGHT_MULTIPLIER: Float = 1.15f
        private const val MIN_TEXT_BOX_WIDTH_FONT_MULTIPLIER: Float = 2.0f

        private val DEFAULT_LINE_HEIGHT_MEASURER: (TextPaint) -> Float = { paint ->
            val metrics = paint.fontMetrics
            if (metrics != null) metrics.descent - metrics.ascent else 0.0f
        }

        private val ANNOTATION_ORDER: Comparator<PdfAnnotation> =
            compareBy<PdfAnnotation>({ it.zOrder }, { it.createdAt })

        /**
         * Computes Compose-aligned TextNote layout parameters for PDF Canvas export:
         * - Effective line height matches `fontSizePt * 1.15f` via exact `spacingAdd` + `spacingMult = 1f`
         * - Minimum box width is `min(fontSizePt * 2f, pageWidthPt)` with `renderX` shifted left when
         *   near the right edge so text never collapses to 1 character per line.
         */
        internal fun computeTextNoteLayoutSpec(
            note: PdfAnnotation.TextNote,
            pageWidthPt: Float,
            pageHeightPt: Float,
            intrinsicLineHeightPt: Float
        ): TextNoteLayoutSpec {
            val positionPx = AnnotationCoordinateMapper.toPagePixels(note.position, pageWidthPt, pageHeightPt)
            val fontSizePt = AnnotationCoordinateMapper.fontSizeToPixels(
                fontSizeRatio = note.fontSizeRatio,
                pageWidthPx = pageWidthPt
            ).coerceAtLeast(1.0f)

            val minBoxWidthPt = (fontSizePt * MIN_TEXT_BOX_WIDTH_FONT_MULTIPLIER).coerceAtMost(pageWidthPt)
            val availableWidthPt = (pageWidthPt - positionPx.x).coerceAtLeast(minBoxWidthPt)
            val boxWidthPt = min(note.maxWidthRatio * pageWidthPt, availableWidthPt)
                .coerceAtLeast(minBoxWidthPt)
                .coerceAtMost(pageWidthPt)
            val renderX = positionPx.x.coerceIn(0.0f, (pageWidthPt - boxWidthPt).coerceAtLeast(0.0f))
            val renderY = positionPx.y.coerceIn(0.0f, pageHeightPt)
            val layoutWidthPx = boxWidthPt.roundToInt().coerceAtLeast(1)

            val targetLineHeightPt = fontSizePt * TEXT_LINE_HEIGHT_MULTIPLIER
            val lineSpacingAddPt = if (intrinsicLineHeightPt.isFinite() && intrinsicLineHeightPt > 0.0f) {
                targetLineHeightPt - intrinsicLineHeightPt
            } else {
                0.0f
            }

            return TextNoteLayoutSpec(
                renderX = renderX,
                renderY = renderY,
                fontSizePt = fontSizePt,
                boxWidthPt = boxWidthPt,
                layoutWidthPx = layoutWidthPx,
                targetLineHeightPt = targetLineHeightPt,
                lineSpacingAddPt = lineSpacingAddPt,
                lineSpacingMultiplier = 1.0f
            )
        }

        /**
         * Combines [colorArgb] with [opacity] (optionally capped by [maxOpacity], e.g. `0.35f` for
         * highlighter) into an effective ARGB color integer.
         */
        fun computeEffectiveColorArgb(
            colorArgb: Int,
            opacity: Float,
            maxOpacity: Float = AnnotationConstraints.MAX_OPACITY
        ): Int {
            val baseAlpha = (colorArgb ushr 24) and 0xFF
            val safeMax = AnnotationConstraints.sanitizeOpacity(maxOpacity)
            val safeOpacity = AnnotationConstraints.sanitizeOpacity(opacity).coerceAtMost(safeMax)
            val effectiveAlpha = (baseAlpha * safeOpacity).roundToInt().coerceIn(1, 255)
            return (effectiveAlpha shl 24) or (colorArgb and 0x00FFFFFF)
        }
    }
}
