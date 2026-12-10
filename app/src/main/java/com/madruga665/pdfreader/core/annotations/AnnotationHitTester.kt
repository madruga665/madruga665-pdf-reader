package com.madruga665.pdfreader.core.annotations

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure whole-element eraser hit-tester operating in aspect-ratio-corrected normalized
 * page space so circular tolerance matches physical screen/PDF proportions (RN-08, RF-08, CA-06).
 */
object AnnotationHitTester {

    const val MIN_TOLERANCE_RATIO: Float = 0.025f
    const val STROKE_TOLERANCE_MULTIPLIER: Float = 1.5f

    private const val ELLIPSE_SEGMENTS: Int = 64
    private const val DEGENERATE_EPSILON: Float = 1e-5f
    private const val INTERSECT_EPSILON: Double = 1e-9

    fun toleranceFor(
        annotation: PdfAnnotation,
        minToleranceRatio: Float = MIN_TOLERANCE_RATIO
    ): Float {
        val safeMin = if (minToleranceRatio.isFinite() && minToleranceRatio > 0.0f) {
            minToleranceRatio
        } else {
            MIN_TOLERANCE_RATIO
        }
        return max(safeMin, annotation.strokeWidthRatio * STROKE_TOLERANCE_MULTIPLIER)
    }

    fun isHit(
        annotation: PdfAnnotation,
        point: NormalizedPoint,
        pageAspectRatio: Float,
        previousPoint: NormalizedPoint? = null,
        minToleranceRatio: Float = MIN_TOLERANCE_RATIO
    ): Boolean {
        val safeAspect = sanitizeAspectRatio(pageAspectRatio)
        val tolerance = toleranceFor(annotation, minToleranceRatio)

        val startProbe = previousPoint ?: point
        val e1x = startProbe.x
        val e1y = startProbe.y / safeAspect
        val e2x = point.x
        val e2y = point.y / safeAspect

        return when (annotation) {
            is PdfAnnotation.Stroke -> isStrokeHit(annotation, e1x, e1y, e2x, e2y, safeAspect, tolerance)
            is PdfAnnotation.Shape -> isShapeHit(annotation, e1x, e1y, e2x, e2y, safeAspect, tolerance)
            is PdfAnnotation.TextNote -> isTextNoteHit(annotation, e1x, e1y, e2x, e2y, safeAspect, tolerance)
        }
    }

    fun findHitAnnotations(
        annotations: List<PdfAnnotation>,
        currentPoint: NormalizedPoint,
        pageAspectRatio: Float,
        previousPoint: NormalizedPoint? = null,
        minToleranceRatio: Float = MIN_TOLERANCE_RATIO
    ): List<PdfAnnotation> {
        if (annotations.isEmpty()) return emptyList()
        return annotations.filter { annotation ->
            isHit(
                annotation = annotation,
                point = currentPoint,
                pageAspectRatio = pageAspectRatio,
                previousPoint = previousPoint,
                minToleranceRatio = minToleranceRatio
            )
        }
    }

    fun findTopmostTextNoteAt(
        annotations: List<PdfAnnotation>,
        point: NormalizedPoint,
        pageAspectRatio: Float,
        paddingRatio: Float = 0.01f
    ): PdfAnnotation.TextNote? {
        if (annotations.isEmpty()) return null
        val safeAspect = sanitizeAspectRatio(pageAspectRatio)
        val safePaddingX = if (paddingRatio.isFinite() && paddingRatio >= 0.0f) paddingRatio else 0.0f
        val safePaddingY = safePaddingX * safeAspect

        var best: PdfAnnotation.TextNote? = null
        for (annotation in annotations) {
            if (annotation !is PdfAnnotation.TextNote) continue
            val bounds = AnnotationGeometry.estimateTextNoteBounds(annotation, safeAspect)
            if (!bounds.contains(point.x, point.y, paddingX = safePaddingX, paddingY = safePaddingY)) {
                continue
            }
            val currentBest = best
            if (currentBest == null ||
                annotation.zOrder > currentBest.zOrder ||
                (annotation.zOrder == currentBest.zOrder && annotation.createdAt >= currentBest.createdAt)
            ) {
                best = annotation
            }
        }
        return best
    }

    private fun isStrokeHit(
        stroke: PdfAnnotation.Stroke,
        e1x: Float,
        e1y: Float,
        e2x: Float,
        e2y: Float,
        safeAspect: Float,
        tolerance: Float
    ): Boolean {
        val points = stroke.points
        if (points.size == 1) {
            val p0 = points[0]
            return pointToSegmentDistance(p0.x, p0.y / safeAspect, e1x, e1y, e2x, e2y) <= tolerance
        }

        var prev = points[0]
        var prevY = prev.y / safeAspect
        for (i in 1 until points.size) {
            val curr = points[i]
            val currY = curr.y / safeAspect
            if (segmentToSegmentDistance(e1x, e1y, e2x, e2y, prev.x, prevY, curr.x, currY) <= tolerance) {
                return true
            }
            prev = curr
            prevY = currY
        }
        return false
    }

    private fun isShapeHit(
        shape: PdfAnnotation.Shape,
        e1x: Float,
        e1y: Float,
        e2x: Float,
        e2y: Float,
        safeAspect: Float,
        tolerance: Float
    ): Boolean = when (shape.kind) {
        ShapeKind.LINE -> {
            segmentToSegmentDistance(
                e1x, e1y, e2x, e2y,
                shape.start.x, shape.start.y / safeAspect,
                shape.end.x, shape.end.y / safeAspect
            ) <= tolerance
        }

        ShapeKind.ARROW -> {
            val hitShaft = segmentToSegmentDistance(
                e1x, e1y, e2x, e2y,
                shape.start.x, shape.start.y / safeAspect,
                shape.end.x, shape.end.y / safeAspect
            ) <= tolerance
            if (hitShaft) {
                true
            } else {
                val head = AnnotationGeometry.computeArrowHeadNormalized(
                    start = shape.start,
                    end = shape.end,
                    strokeWidthRatio = shape.strokeWidthRatio,
                    pageAspectRatio = safeAspect
                )
                val tipX = head.tip.x
                val tipY = head.tip.y / safeAspect
                segmentToSegmentDistance(
                    e1x, e1y, e2x, e2y,
                    tipX, tipY,
                    head.leftWing.x, head.leftWing.y / safeAspect
                ) <= tolerance ||
                    segmentToSegmentDistance(
                        e1x, e1y, e2x, e2y,
                        tipX, tipY,
                        head.rightWing.x, head.rightWing.y / safeAspect
                    ) <= tolerance
            }
        }

        ShapeKind.RECTANGLE -> {
            val bounds = AnnotationGeometry.normalizedBounds(shape.start, shape.end)
            val left = bounds.left
            val right = bounds.right
            val top = bounds.top / safeAspect
            val bottom = bounds.bottom / safeAspect

            segmentToSegmentDistance(e1x, e1y, e2x, e2y, left, top, right, top) <= tolerance ||
                segmentToSegmentDistance(e1x, e1y, e2x, e2y, right, top, right, bottom) <= tolerance ||
                segmentToSegmentDistance(e1x, e1y, e2x, e2y, right, bottom, left, bottom) <= tolerance ||
                segmentToSegmentDistance(e1x, e1y, e2x, e2y, left, bottom, left, top) <= tolerance
        }

        ShapeKind.ELLIPSE -> {
            isEllipsePerimeterHit(shape, e1x, e1y, e2x, e2y, safeAspect, tolerance)
        }
    }

    private fun isEllipsePerimeterHit(
        shape: PdfAnnotation.Shape,
        e1x: Float,
        e1y: Float,
        e2x: Float,
        e2y: Float,
        safeAspect: Float,
        tolerance: Float
    ): Boolean {
        val bounds = AnnotationGeometry.normalizedBounds(shape.start, shape.end)
        val cx = bounds.centerX
        val cy = bounds.centerY / safeAspect
        val rx = bounds.width * 0.5f
        val ry = (bounds.height * 0.5f) / safeAspect

        if (rx <= DEGENERATE_EPSILON && ry <= DEGENERATE_EPSILON) {
            return pointToSegmentDistance(cx, cy, e1x, e1y, e2x, e2y) <= tolerance
        }
        if (rx <= DEGENERATE_EPSILON) {
            return segmentToSegmentDistance(e1x, e1y, e2x, e2y, cx, cy - ry, cx, cy + ry) <= tolerance
        }
        if (ry <= DEGENERATE_EPSILON) {
            return segmentToSegmentDistance(e1x, e1y, e2x, e2y, cx - rx, cy, cx + rx, cy) <= tolerance
        }

        val step = (2.0 * PI) / ELLIPSE_SEGMENTS
        var prevX = cx + rx
        var prevY = cy
        for (i in 1..ELLIPSE_SEGMENTS) {
            val angle = i * step
            val currX = cx + (rx * cos(angle)).toFloat()
            val currY = cy + (ry * sin(angle)).toFloat()
            if (segmentToSegmentDistance(e1x, e1y, e2x, e2y, prevX, prevY, currX, currY) <= tolerance) {
                return true
            }
            prevX = currX
            prevY = currY
        }
        return false
    }

    private fun isTextNoteHit(
        note: PdfAnnotation.TextNote,
        e1x: Float,
        e1y: Float,
        e2x: Float,
        e2y: Float,
        safeAspect: Float,
        tolerance: Float
    ): Boolean {
        val bounds = AnnotationGeometry.estimateTextNoteBounds(note, safeAspect)
        val left = bounds.left
        val right = bounds.right
        val top = bounds.top / safeAspect
        val bottom = bounds.bottom / safeAspect
        return segmentToFilledRectDistance(e1x, e1y, e2x, e2y, left, top, right, bottom) <= tolerance
    }

    private fun segmentToFilledRectDistance(
        a1x: Float,
        a1y: Float,
        a2x: Float,
        a2y: Float,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ): Float {
        if ((a1x in left..right && a1y in top..bottom) || (a2x in left..right && a2y in top..bottom)) {
            return 0.0f
        }
        val dTop = segmentToSegmentDistance(a1x, a1y, a2x, a2y, left, top, right, top)
        val dRight = segmentToSegmentDistance(a1x, a1y, a2x, a2y, right, top, right, bottom)
        val dBottom = segmentToSegmentDistance(a1x, a1y, a2x, a2y, right, bottom, left, bottom)
        val dLeft = segmentToSegmentDistance(a1x, a1y, a2x, a2y, left, bottom, left, top)
        return min(min(dTop, dRight), min(dBottom, dLeft))
    }

    private fun pointToSegmentDistance(
        px: Float,
        py: Float,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float
    ): Float {
        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy
        if (lenSq <= 1e-12f) {
            return hypot((px - ax).toDouble(), (py - ay).toDouble()).toFloat()
        }
        val t = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0.0f, 1.0f)
        val projX = ax + t * dx
        val projY = ay + t * dy
        return hypot((px - projX).toDouble(), (py - projY).toDouble()).toFloat()
    }

    private fun segmentToSegmentDistance(
        a1x: Float,
        a1y: Float,
        a2x: Float,
        a2y: Float,
        b1x: Float,
        b1y: Float,
        b2x: Float,
        b2y: Float
    ): Float {
        if (segmentsIntersect(a1x, a1y, a2x, a2y, b1x, b1y, b2x, b2y)) {
            return 0.0f
        }
        val d1 = pointToSegmentDistance(a1x, a1y, b1x, b1y, b2x, b2y)
        val d2 = pointToSegmentDistance(a2x, a2y, b1x, b1y, b2x, b2y)
        val d3 = pointToSegmentDistance(b1x, b1y, a1x, a1y, a2x, a2y)
        val d4 = pointToSegmentDistance(b2x, b2y, a1x, a1y, a2x, a2y)
        return min(min(d1, d2), min(d3, d4))
    }

    private fun segmentsIntersect(
        a1x: Float,
        a1y: Float,
        a2x: Float,
        a2y: Float,
        b1x: Float,
        b1y: Float,
        b2x: Float,
        b2y: Float
    ): Boolean {
        val ax1 = a1x.toDouble()
        val ay1 = a1y.toDouble()
        val ax2 = a2x.toDouble()
        val ay2 = a2y.toDouble()
        val bx1 = b1x.toDouble()
        val by1 = b1y.toDouble()
        val bx2 = b2x.toDouble()
        val by2 = b2y.toDouble()

        val d1 = cross(ax1, ay1, ax2, ay2, bx1, by1)
        val d2 = cross(ax1, ay1, ax2, ay2, bx2, by2)
        val d3 = cross(bx1, by1, bx2, by2, ax1, ay1)
        val d4 = cross(bx1, by1, bx2, by2, ax2, ay2)

        if (((d1 > INTERSECT_EPSILON && d2 < -INTERSECT_EPSILON) || (d1 < -INTERSECT_EPSILON && d2 > INTERSECT_EPSILON)) &&
            ((d3 > INTERSECT_EPSILON && d4 < -INTERSECT_EPSILON) || (d3 < -INTERSECT_EPSILON && d4 > INTERSECT_EPSILON))
        ) {
            return true
        }

        return (abs(d1) <= INTERSECT_EPSILON && onBoundingBox(ax1, ay1, ax2, ay2, bx1, by1)) ||
            (abs(d2) <= INTERSECT_EPSILON && onBoundingBox(ax1, ay1, ax2, ay2, bx2, by2)) ||
            (abs(d3) <= INTERSECT_EPSILON && onBoundingBox(bx1, by1, bx2, by2, ax1, ay1)) ||
            (abs(d4) <= INTERSECT_EPSILON && onBoundingBox(bx1, by1, bx2, by2, ax2, ay2))
    }

    private fun cross(
        ox: Double,
        oy: Double,
        ax: Double,
        ay: Double,
        bx: Double,
        by: Double
    ): Double = (ax - ox) * (by - oy) - (ay - oy) * (bx - ox)

    private fun onBoundingBox(
        ax: Double,
        ay: Double,
        bx: Double,
        by: Double,
        px: Double,
        py: Double
    ): Boolean = px >= min(ax, bx) - INTERSECT_EPSILON &&
        px <= max(ax, bx) + INTERSECT_EPSILON &&
        py >= min(ay, by) - INTERSECT_EPSILON &&
        py <= max(ay, by) + INTERSECT_EPSILON

    private fun sanitizeAspectRatio(pageAspectRatio: Float): Float =
        if (pageAspectRatio.isFinite() && pageAspectRatio > 0.0f) {
            pageAspectRatio.coerceIn(0.2f, 5.0f)
        } else {
            0.75f
        }
}
