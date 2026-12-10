package com.madruga665.pdfreader.core.annotations

/**
 * Interactive annotation tools selectable in the reader toolbar.
 */
enum class AnnotationTool {
    PEN,
    HIGHLIGHTER,
    ERASER,
    LINE,
    ARROW,
    RECTANGLE,
    ELLIPSE,
    TEXT;

    val isShapeTool: Boolean
        get() = this == LINE || this == ARROW || this == RECTANGLE || this == ELLIPSE

    val usesStrokeWidth: Boolean
        get() = this != ERASER && this != TEXT

    val usesFontSize: Boolean
        get() = this == TEXT

    val usesColor: Boolean
        get() = this != ERASER

    fun toShapeKindOrNull(): ShapeKind? = when (this) {
        LINE -> ShapeKind.LINE
        ARROW -> ShapeKind.ARROW
        RECTANGLE -> ShapeKind.RECTANGLE
        ELLIPSE -> ShapeKind.ELLIPSE
        else -> null
    }
}

enum class StrokeKind {
    PEN,
    HIGHLIGHTER
}

enum class ShapeKind {
    LINE,
    ARROW,
    RECTANGLE,
    ELLIPSE
}

/**
 * Persisted annotation discriminator stored in `pdf_annotations.annotation_type`.
 */
enum class AnnotationType {
    PEN,
    HIGHLIGHTER,
    LINE,
    ARROW,
    RECTANGLE,
    ELLIPSE,
    TEXT;

    companion object {
        fun fromStorageName(value: String): AnnotationType? =
            entries.firstOrNull { it.name.equals(value.trim(), ignoreCase = false) }
    }
}

object AnnotationConstraints {
    const val MIN_NORMALIZED_COORD: Float = 0.0f
    const val MAX_NORMALIZED_COORD: Float = 1.0f

    const val MIN_STROKE_WIDTH_RATIO: Float = 0.0005f
    const val MAX_STROKE_WIDTH_RATIO: Float = 0.15f

    const val MIN_OPACITY: Float = 0.01f
    const val MAX_OPACITY: Float = 1.0f
    const val PEN_DEFAULT_OPACITY: Float = 1.0f
    const val HIGHLIGHTER_DEFAULT_OPACITY: Float = 0.35f

    const val MIN_FONT_SIZE_RATIO: Float = 0.014f
    const val MAX_FONT_SIZE_RATIO: Float = 0.080f

    const val MIN_TEXT_MAX_WIDTH_RATIO: Float = 0.15f
    const val MAX_TEXT_MAX_WIDTH_RATIO: Float = 0.95f
    const val DEFAULT_TEXT_MAX_WIDTH_RATIO: Float = 0.45f

    fun sanitizeStrokeWidthRatio(
        value: Float,
        fallback: Float = AnnotationPalette.DEFAULT_PEN_STROKE_WIDTH
    ): Float {
        if (!value.isFinite() || value <= 0.0f) return fallback
        return value.coerceIn(MIN_STROKE_WIDTH_RATIO, MAX_STROKE_WIDTH_RATIO)
    }

    fun sanitizeOpacity(
        value: Float,
        fallback: Float = PEN_DEFAULT_OPACITY
    ): Float {
        if (!value.isFinite() || value <= 0.0f) return fallback
        return value.coerceIn(MIN_OPACITY, MAX_OPACITY)
    }

    fun sanitizeFontSizeRatio(
        value: Float,
        fallback: Float = AnnotationPalette.DEFAULT_FONT_SIZE_RATIO
    ): Float {
        if (!value.isFinite() || value <= 0.0f) return fallback
        return value.coerceIn(MIN_FONT_SIZE_RATIO, MAX_FONT_SIZE_RATIO)
    }

    fun sanitizeTextMaxWidthRatio(
        value: Float,
        fallback: Float = DEFAULT_TEXT_MAX_WIDTH_RATIO
    ): Float {
        if (!value.isFinite() || value <= 0.0f) return fallback
        return value.coerceIn(MIN_TEXT_MAX_WIDTH_RATIO, MAX_TEXT_MAX_WIDTH_RATIO)
    }

    fun sanitizeTimestamp(value: Long): Long = if (value < 0L) 0L else value
}

/**
 * Page-relative normalized coordinate strictly confined to [0.0, 1.0] (RN-06, RN-07).
 */
data class NormalizedPoint(
    val x: Float,
    val y: Float,
    val pressure: Float? = null
) {
    init {
        require(x.isFinite() && x in AnnotationConstraints.MIN_NORMALIZED_COORD..AnnotationConstraints.MAX_NORMALIZED_COORD) {
            "x must be finite in [0.0, 1.0], was $x"
        }
        require(y.isFinite() && y in AnnotationConstraints.MIN_NORMALIZED_COORD..AnnotationConstraints.MAX_NORMALIZED_COORD) {
            "y must be finite in [0.0, 1.0], was $y"
        }
        if (pressure != null) {
            require(pressure.isFinite() && pressure in 0.0f..1.0f) {
                "pressure must be finite in [0.0, 1.0], was $pressure"
            }
        }
    }

    companion object {
        fun clamped(x: Float, y: Float, pressure: Float? = null): NormalizedPoint {
            val safeX = if (x.isFinite()) {
                x.coerceIn(AnnotationConstraints.MIN_NORMALIZED_COORD, AnnotationConstraints.MAX_NORMALIZED_COORD)
            } else {
                0.0f
            }
            val safeY = if (y.isFinite()) {
                y.coerceIn(AnnotationConstraints.MIN_NORMALIZED_COORD, AnnotationConstraints.MAX_NORMALIZED_COORD)
            } else {
                0.0f
            }
            val safePressure = pressure?.takeIf { it.isFinite() }?.coerceIn(0.0f, 1.0f)
            return NormalizedPoint(safeX, safeY, safePressure)
        }
    }
}

/**
 * Persisted annotation bound to a stable `pdf_documents.id` and specific `pageIndex`.
 */
sealed interface PdfAnnotation {
    val id: String
    val documentId: String
    val pageIndex: Int
    val annotationType: AnnotationType
    val colorArgb: Int
    val strokeWidthRatio: Float
    val opacity: Float
    val zOrder: Int
    val createdAt: Long
    val updatedAt: Long

    fun withDocumentId(newDocumentId: String): PdfAnnotation

    data class Stroke(
        override val id: String,
        override val documentId: String,
        override val pageIndex: Int,
        val kind: StrokeKind,
        val points: List<NormalizedPoint>,
        override val colorArgb: Int,
        override val strokeWidthRatio: Float,
        override val opacity: Float = when (kind) {
            StrokeKind.PEN -> AnnotationConstraints.PEN_DEFAULT_OPACITY
            StrokeKind.HIGHLIGHTER -> AnnotationConstraints.HIGHLIGHTER_DEFAULT_OPACITY
        },
        override val zOrder: Int,
        override val createdAt: Long,
        override val updatedAt: Long
    ) : PdfAnnotation {
        override val annotationType: AnnotationType
            get() = when (kind) {
                StrokeKind.PEN -> AnnotationType.PEN
                StrokeKind.HIGHLIGHTER -> AnnotationType.HIGHLIGHTER
            }

        init {
            validateCommon(id, documentId, pageIndex, strokeWidthRatio, opacity, zOrder, createdAt, updatedAt)
            require(points.isNotEmpty()) { "Stroke must contain at least 1 normalized point" }
        }

        override fun withDocumentId(newDocumentId: String): Stroke = copy(documentId = newDocumentId)
    }

    data class Shape(
        override val id: String,
        override val documentId: String,
        override val pageIndex: Int,
        val kind: ShapeKind,
        val start: NormalizedPoint,
        val end: NormalizedPoint,
        override val colorArgb: Int,
        override val strokeWidthRatio: Float,
        override val opacity: Float = AnnotationConstraints.PEN_DEFAULT_OPACITY,
        override val zOrder: Int,
        override val createdAt: Long,
        override val updatedAt: Long
    ) : PdfAnnotation {
        override val annotationType: AnnotationType
            get() = when (kind) {
                ShapeKind.LINE -> AnnotationType.LINE
                ShapeKind.ARROW -> AnnotationType.ARROW
                ShapeKind.RECTANGLE -> AnnotationType.RECTANGLE
                ShapeKind.ELLIPSE -> AnnotationType.ELLIPSE
            }

        init {
            validateCommon(id, documentId, pageIndex, strokeWidthRatio, opacity, zOrder, createdAt, updatedAt)
        }

        override fun withDocumentId(newDocumentId: String): Shape = copy(documentId = newDocumentId)
    }

    data class TextNote(
        override val id: String,
        override val documentId: String,
        override val pageIndex: Int,
        val position: NormalizedPoint,
        val text: String,
        override val colorArgb: Int,
        val fontSizeRatio: Float,
        val maxWidthRatio: Float = AnnotationConstraints.DEFAULT_TEXT_MAX_WIDTH_RATIO,
        override val strokeWidthRatio: Float = AnnotationPalette.DEFAULT_PEN_STROKE_WIDTH,
        override val opacity: Float = AnnotationConstraints.PEN_DEFAULT_OPACITY,
        override val zOrder: Int,
        override val createdAt: Long,
        override val updatedAt: Long
    ) : PdfAnnotation {
        override val annotationType: AnnotationType
            get() = AnnotationType.TEXT

        init {
            validateCommon(id, documentId, pageIndex, strokeWidthRatio, opacity, zOrder, createdAt, updatedAt)
            require(text.isNotBlank()) { "TextNote text cannot be blank" }
            require(
                fontSizeRatio.isFinite() &&
                    fontSizeRatio in AnnotationConstraints.MIN_FONT_SIZE_RATIO..AnnotationConstraints.MAX_FONT_SIZE_RATIO
            ) {
                "fontSizeRatio must be finite in [${AnnotationConstraints.MIN_FONT_SIZE_RATIO}, ${AnnotationConstraints.MAX_FONT_SIZE_RATIO}], was $fontSizeRatio"
            }
            require(
                maxWidthRatio.isFinite() &&
                    maxWidthRatio in AnnotationConstraints.MIN_TEXT_MAX_WIDTH_RATIO..AnnotationConstraints.MAX_TEXT_MAX_WIDTH_RATIO
            ) {
                "maxWidthRatio must be finite in [${AnnotationConstraints.MIN_TEXT_MAX_WIDTH_RATIO}, ${AnnotationConstraints.MAX_TEXT_MAX_WIDTH_RATIO}], was $maxWidthRatio"
            }
        }

        override fun withDocumentId(newDocumentId: String): TextNote = copy(documentId = newDocumentId)

        companion object {
            fun sanitizeTextOrNull(raw: String): String? = raw.trim().takeIf { it.isNotEmpty() }
        }
    }

    companion object {
        private fun validateCommon(
            id: String,
            documentId: String,
            pageIndex: Int,
            strokeWidthRatio: Float,
            opacity: Float,
            zOrder: Int,
            createdAt: Long,
            updatedAt: Long
        ) {
            require(id.isNotBlank()) { "Annotation id cannot be blank" }
            require(documentId.isNotBlank()) { "Annotation documentId cannot be blank" }
            require(pageIndex >= 0) { "pageIndex must be >= 0, was $pageIndex" }
            require(
                strokeWidthRatio.isFinite() &&
                    strokeWidthRatio > 0.0f &&
                    strokeWidthRatio <= AnnotationConstraints.MAX_STROKE_WIDTH_RATIO
            ) {
                "strokeWidthRatio must be finite in (0.0, ${AnnotationConstraints.MAX_STROKE_WIDTH_RATIO}], was $strokeWidthRatio"
            }
            require(opacity.isFinite() && opacity > 0.0f && opacity <= AnnotationConstraints.MAX_OPACITY) {
                "opacity must be finite in (0.0, 1.0], was $opacity"
            }
            require(zOrder >= 0) { "zOrder must be >= 0, was $zOrder" }
            require(createdAt >= 0L) { "createdAt must be >= 0, was $createdAt" }
            require(updatedAt >= createdAt) { "updatedAt ($updatedAt) must be >= createdAt ($createdAt)" }
        }
    }
}

data class NamedColor(
    val label: String,
    val argb: Int
)

data class StrokeWidthPreset(
    val label: String,
    val ratio: Float
)

data class FontSizePreset(
    val label: String,
    val ratio: Float
)

object AnnotationPalette {
    const val INK_BLACK: Int = 0xFF11111B.toInt()
    const val PEN_BLUE: Int = 0xFF1D4ED8.toInt()
    const val REVIEW_RED: Int = 0xFFDC2626.toInt()
    const val STUDY_GREEN: Int = 0xFF15803D.toInt()
    const val HIGHLIGHT_YELLOW: Int = 0xFFFACC15.toInt()
    const val HIGHLIGHT_ORANGE: Int = 0xFFF97316.toInt()
    const val NOTE_PURPLE: Int = 0xFF7C3AED.toInt()
    const val MARKER_PINK: Int = 0xFFEC4899.toInt()

    const val DEFAULT_PEN_STROKE_WIDTH: Float = 0.0045f
    const val DEFAULT_SHAPE_STROKE_WIDTH: Float = 0.005f
    const val DEFAULT_HIGHLIGHTER_STROKE_WIDTH: Float = 0.028f
    const val DEFAULT_FONT_SIZE_RATIO: Float = 0.028f

    val COLORS: List<NamedColor> = listOf(
        NamedColor("Preto tinta", INK_BLACK),
        NamedColor("Azul caneta", PEN_BLUE),
        NamedColor("Vermelho revisão", REVIEW_RED),
        NamedColor("Verde estudo", STUDY_GREEN),
        NamedColor("Amarelo destaque", HIGHLIGHT_YELLOW),
        NamedColor("Laranja destaque", HIGHLIGHT_ORANGE),
        NamedColor("Roxo nota", NOTE_PURPLE),
        NamedColor("Rosa marcação", MARKER_PINK)
    )

    val PEN_AND_SHAPE_STROKE_PRESETS: List<StrokeWidthPreset> = listOf(
        StrokeWidthPreset("Fina", 0.0025f),
        StrokeWidthPreset("Média", 0.0045f),
        StrokeWidthPreset("Grossa", 0.0075f),
        StrokeWidthPreset("Extra", 0.0115f)
    )

    val HIGHLIGHTER_STROKE_PRESETS: List<StrokeWidthPreset> = listOf(
        StrokeWidthPreset("Fina", 0.018f),
        StrokeWidthPreset("Média", 0.028f),
        StrokeWidthPreset("Grossa", 0.042f),
        StrokeWidthPreset("Extra", 0.056f)
    )

    val TEXT_FONT_SIZE_PRESETS: List<FontSizePreset> = listOf(
        FontSizePreset("P", 0.020f),
        FontSizePreset("M", 0.028f),
        FontSizePreset("G", 0.038f),
        FontSizePreset("GG", 0.052f)
    )

    fun strokePresetsFor(tool: AnnotationTool): List<StrokeWidthPreset> = when (tool) {
        AnnotationTool.HIGHLIGHTER -> HIGHLIGHTER_STROKE_PRESETS
        else -> PEN_AND_SHAPE_STROKE_PRESETS
    }
}

data class ToolStylePreference(
    val colorArgb: Int,
    val strokeWidthRatio: Float,
    val fontSizeRatio: Float
)

data class AnnotationToolPreferences(
    val byTool: Map<AnnotationTool, ToolStylePreference>
) {
    fun forTool(tool: AnnotationTool): ToolStylePreference =
        byTool[tool] ?: defaultForTool(tool)

    fun withColor(tool: AnnotationTool, colorArgb: Int): AnnotationToolPreferences {
        val updated = forTool(tool).copy(colorArgb = colorArgb)
        return copy(byTool = byTool + (tool to updated))
    }

    fun withStrokeWidth(tool: AnnotationTool, strokeWidthRatio: Float): AnnotationToolPreferences {
        val current = forTool(tool)
        val safeWidth = AnnotationConstraints.sanitizeStrokeWidthRatio(strokeWidthRatio, current.strokeWidthRatio)
        return copy(byTool = byTool + (tool to current.copy(strokeWidthRatio = safeWidth)))
    }

    fun withFontSize(tool: AnnotationTool, fontSizeRatio: Float): AnnotationToolPreferences {
        val current = forTool(tool)
        val safeFontSize = AnnotationConstraints.sanitizeFontSizeRatio(fontSizeRatio, current.fontSizeRatio)
        return copy(byTool = byTool + (tool to current.copy(fontSizeRatio = safeFontSize)))
    }

    companion object {
        fun defaultForTool(tool: AnnotationTool): ToolStylePreference = when (tool) {
            AnnotationTool.PEN -> ToolStylePreference(
                colorArgb = AnnotationPalette.INK_BLACK,
                strokeWidthRatio = AnnotationPalette.DEFAULT_PEN_STROKE_WIDTH,
                fontSizeRatio = AnnotationPalette.DEFAULT_FONT_SIZE_RATIO
            )

            AnnotationTool.HIGHLIGHTER -> ToolStylePreference(
                colorArgb = AnnotationPalette.HIGHLIGHT_YELLOW,
                strokeWidthRatio = AnnotationPalette.DEFAULT_HIGHLIGHTER_STROKE_WIDTH,
                fontSizeRatio = AnnotationPalette.DEFAULT_FONT_SIZE_RATIO
            )

            AnnotationTool.LINE,
            AnnotationTool.ARROW,
            AnnotationTool.RECTANGLE,
            AnnotationTool.ELLIPSE -> ToolStylePreference(
                colorArgb = AnnotationPalette.REVIEW_RED,
                strokeWidthRatio = AnnotationPalette.DEFAULT_SHAPE_STROKE_WIDTH,
                fontSizeRatio = AnnotationPalette.DEFAULT_FONT_SIZE_RATIO
            )

            AnnotationTool.TEXT -> ToolStylePreference(
                colorArgb = AnnotationPalette.INK_BLACK,
                strokeWidthRatio = AnnotationPalette.DEFAULT_PEN_STROKE_WIDTH,
                fontSizeRatio = AnnotationPalette.DEFAULT_FONT_SIZE_RATIO
            )

            AnnotationTool.ERASER -> ToolStylePreference(
                colorArgb = AnnotationPalette.INK_BLACK,
                strokeWidthRatio = AnnotationPalette.DEFAULT_PEN_STROKE_WIDTH,
                fontSizeRatio = AnnotationPalette.DEFAULT_FONT_SIZE_RATIO
            )
        }

        fun default(): AnnotationToolPreferences = AnnotationToolPreferences(
            byTool = AnnotationTool.entries.associateWith { defaultForTool(it) }
        )
    }
}

/**
 * Reversible session-scoped annotation operations for Undo/Redo (RF-13, RF-14, RN-13).
 */
sealed interface AnnotationCommand {
    data class Add(val annotation: PdfAnnotation) : AnnotationCommand

    data class Remove(val annotations: List<PdfAnnotation>) : AnnotationCommand {
        init {
            require(annotations.isNotEmpty()) { "Remove command must contain at least one annotation" }
        }
    }

    data class Update(
        val before: PdfAnnotation,
        val after: PdfAnnotation
    ) : AnnotationCommand {
        init {
            require(before.id == after.id) {
                "Update command must reference the same annotation id (${before.id} != ${after.id})"
            }
        }
    }
}

data class AnnotatedPdfExportRequest(
    val sourceDocumentUri: String,
    val targetUri: String,
    val annotationsByPage: Map<Int, List<PdfAnnotation>>
)

data class ExportAnnotatedPdfResult(
    val exportedPageCount: Int,
    val renderedAnnotationCount: Int,
    val outputBytes: Long
)
