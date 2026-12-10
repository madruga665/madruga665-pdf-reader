package com.madruga665.pdfreader.core.annotations

import org.json.JSONArray
import org.json.JSONObject

/**
 * Compact JSON codec for `pdf_annotations.payload_json` and `app_settings.annotation_tool_prefs`.
 */
object AnnotationPayloadCodec {

    private const val KEY_POINTS = "points"
    private const val KEY_START = "start"
    private const val KEY_END = "end"
    private const val KEY_POSITION = "position"
    private const val KEY_TEXT = "text"
    private const val KEY_FONT_SIZE_RATIO = "fontSizeRatio"
    private const val KEY_MAX_WIDTH_RATIO = "maxWidthRatio"

    private const val KEY_COLOR_ARGB = "colorArgb"
    private const val KEY_STROKE_WIDTH_RATIO = "strokeWidthRatio"

    fun encodePayload(annotation: PdfAnnotation): String = when (annotation) {
        is PdfAnnotation.Stroke -> {
            val pointsArray = JSONArray()
            annotation.points.forEach { pt ->
                val tuple = JSONArray()
                tuple.put(pt.x.toDouble())
                tuple.put(pt.y.toDouble())
                pt.pressure?.let { tuple.put(it.toDouble()) }
                pointsArray.put(tuple)
            }
            JSONObject().put(KEY_POINTS, pointsArray).toString()
        }

        is PdfAnnotation.Shape -> {
            JSONObject()
                .put(KEY_START, encodePointXY(annotation.start))
                .put(KEY_END, encodePointXY(annotation.end))
                .toString()
        }

        is PdfAnnotation.TextNote -> {
            JSONObject()
                .put(KEY_POSITION, encodePointXY(annotation.position))
                .put(KEY_TEXT, annotation.text)
                .put(KEY_FONT_SIZE_RATIO, annotation.fontSizeRatio.toDouble())
                .put(KEY_MAX_WIDTH_RATIO, annotation.maxWidthRatio.toDouble())
                .toString()
        }
    }

    fun decodeAnnotation(
        id: String,
        documentId: String,
        pageIndex: Int,
        annotationTypeName: String,
        colorArgb: Int,
        strokeWidthRatio: Float,
        opacity: Float,
        payloadJson: String,
        zOrder: Int,
        createdAt: Long,
        updatedAt: Long
    ): Result<PdfAnnotation> = runCatching {
        val type = AnnotationType.fromStorageName(annotationTypeName)
            ?: throw IllegalArgumentException("Unknown annotation type: $annotationTypeName")

        val safeCreatedAt = AnnotationConstraints.sanitizeTimestamp(createdAt)
        val safeUpdatedAt = maxOf(safeCreatedAt, AnnotationConstraints.sanitizeTimestamp(updatedAt))
        val safeStroke = AnnotationConstraints.sanitizeStrokeWidthRatio(strokeWidthRatio)
        val safeOpacity = AnnotationConstraints.sanitizeOpacity(opacity)
        val root = JSONObject(payloadJson)

        when (type) {
            AnnotationType.PEN,
            AnnotationType.HIGHLIGHTER -> {
                val pointsJson = root.getJSONArray(KEY_POINTS)
                require(pointsJson.length() > 0) { "Stroke payload must contain at least 1 point" }
                val points = ArrayList<NormalizedPoint>(pointsJson.length())
                for (i in 0 until pointsJson.length()) {
                    val tuple = pointsJson.getJSONArray(i)
                    require(tuple.length() >= 2) { "Stroke point tuple must have at least 2 elements" }
                    val x = tuple.getDouble(0).toFloat()
                    val y = tuple.getDouble(1).toFloat()
                    val pressure = if (tuple.length() >= 3 && !tuple.isNull(2)) {
                        tuple.getDouble(2).toFloat()
                    } else {
                        null
                    }
                    points.add(NormalizedPoint.clamped(x, y, pressure))
                }
                PdfAnnotation.Stroke(
                    id = id,
                    documentId = documentId,
                    pageIndex = pageIndex,
                    kind = if (type == AnnotationType.PEN) StrokeKind.PEN else StrokeKind.HIGHLIGHTER,
                    points = points,
                    colorArgb = colorArgb,
                    strokeWidthRatio = safeStroke,
                    opacity = safeOpacity,
                    zOrder = zOrder.coerceAtLeast(0),
                    createdAt = safeCreatedAt,
                    updatedAt = safeUpdatedAt
                )
            }

            AnnotationType.LINE,
            AnnotationType.ARROW,
            AnnotationType.RECTANGLE,
            AnnotationType.ELLIPSE -> {
                val start = decodePointXY(root.getJSONArray(KEY_START))
                val end = decodePointXY(root.getJSONArray(KEY_END))
                val kind = when (type) {
                    AnnotationType.LINE -> ShapeKind.LINE
                    AnnotationType.ARROW -> ShapeKind.ARROW
                    AnnotationType.RECTANGLE -> ShapeKind.RECTANGLE
                    AnnotationType.ELLIPSE -> ShapeKind.ELLIPSE
                }
                PdfAnnotation.Shape(
                    id = id,
                    documentId = documentId,
                    pageIndex = pageIndex,
                    kind = kind,
                    start = start,
                    end = end,
                    colorArgb = colorArgb,
                    strokeWidthRatio = safeStroke,
                    opacity = safeOpacity,
                    zOrder = zOrder.coerceAtLeast(0),
                    createdAt = safeCreatedAt,
                    updatedAt = safeUpdatedAt
                )
            }

            AnnotationType.TEXT -> {
                val position = decodePointXY(root.getJSONArray(KEY_POSITION))
                val rawText = root.getString(KEY_TEXT)
                val sanitizedText = PdfAnnotation.TextNote.sanitizeTextOrNull(rawText)
                    ?: throw IllegalArgumentException("TextNote payload text cannot be blank")
                val fontSizeRatio = AnnotationConstraints.sanitizeFontSizeRatio(
                    root.optDouble(KEY_FONT_SIZE_RATIO, AnnotationPalette.DEFAULT_FONT_SIZE_RATIO.toDouble()).toFloat()
                )
                val maxWidthRatio = AnnotationConstraints.sanitizeTextMaxWidthRatio(
                    root.optDouble(KEY_MAX_WIDTH_RATIO, AnnotationConstraints.DEFAULT_TEXT_MAX_WIDTH_RATIO.toDouble()).toFloat()
                )
                PdfAnnotation.TextNote(
                    id = id,
                    documentId = documentId,
                    pageIndex = pageIndex,
                    position = position,
                    text = sanitizedText,
                    colorArgb = colorArgb,
                    fontSizeRatio = fontSizeRatio,
                    maxWidthRatio = maxWidthRatio,
                    strokeWidthRatio = safeStroke,
                    opacity = safeOpacity,
                    zOrder = zOrder.coerceAtLeast(0),
                    createdAt = safeCreatedAt,
                    updatedAt = safeUpdatedAt
                )
            }
        }
    }

    fun encodeToolPreferences(preferences: AnnotationToolPreferences): String {
        val root = JSONObject()
        AnnotationTool.entries.forEach { tool ->
            val pref = preferences.forTool(tool)
            val entry = JSONObject()
                .put(KEY_COLOR_ARGB, pref.colorArgb)
                .put(KEY_STROKE_WIDTH_RATIO, pref.strokeWidthRatio.toDouble())
                .put(KEY_FONT_SIZE_RATIO, pref.fontSizeRatio.toDouble())
            root.put(tool.name, entry)
        }
        return root.toString()
    }

    fun decodeToolPreferences(rawJson: String?): AnnotationToolPreferences {
        val defaults = AnnotationToolPreferences.default()
        if (rawJson.isNullOrBlank()) return defaults
        return runCatching {
            val root = JSONObject(rawJson)
            val resolved = LinkedHashMap<AnnotationTool, ToolStylePreference>()
            AnnotationTool.entries.forEach { tool ->
                val fallback = defaults.forTool(tool)
                val entry = root.optJSONObject(tool.name)
                if (entry == null) {
                    resolved[tool] = fallback
                } else {
                    val color = entry.optInt(KEY_COLOR_ARGB, fallback.colorArgb)
                    val stroke = AnnotationConstraints.sanitizeStrokeWidthRatio(
                        entry.optDouble(KEY_STROKE_WIDTH_RATIO, fallback.strokeWidthRatio.toDouble()).toFloat(),
                        fallback = fallback.strokeWidthRatio
                    )
                    val fontSize = AnnotationConstraints.sanitizeFontSizeRatio(
                        entry.optDouble(KEY_FONT_SIZE_RATIO, fallback.fontSizeRatio.toDouble()).toFloat(),
                        fallback = fallback.fontSizeRatio
                    )
                    resolved[tool] = ToolStylePreference(
                        colorArgb = color,
                        strokeWidthRatio = stroke,
                        fontSizeRatio = fontSize
                    )
                }
            }
            AnnotationToolPreferences(resolved)
        }.getOrElse { defaults }
    }

    private fun encodePointXY(point: NormalizedPoint): JSONArray = JSONArray()
        .put(point.x.toDouble())
        .put(point.y.toDouble())

    private fun decodePointXY(tuple: JSONArray): NormalizedPoint {
        require(tuple.length() >= 2) { "Point tuple must have at least 2 elements" }
        return NormalizedPoint.clamped(
            x = tuple.getDouble(0).toFloat(),
            y = tuple.getDouble(1).toFloat()
        )
    }
}
