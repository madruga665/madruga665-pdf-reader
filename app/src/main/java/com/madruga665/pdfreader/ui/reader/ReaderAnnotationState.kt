package com.madruga665.pdfreader.ui.reader

import com.madruga665.pdfreader.core.annotations.AnnotationPalette
import com.madruga665.pdfreader.core.annotations.AnnotationTool
import com.madruga665.pdfreader.core.annotations.AnnotationToolPreferences
import com.madruga665.pdfreader.core.annotations.NormalizedPoint
import com.madruga665.pdfreader.core.annotations.PdfAnnotation
import com.madruga665.pdfreader.core.annotations.ToolStylePreference

/**
 * Draft state for creating or editing a [PdfAnnotation.TextNote] via `TextNoteEditorDialog` (RF-11).
 */
data class TextNoteDraft(
    val existingAnnotationId: String? = null,
    val pageIndex: Int,
    val position: NormalizedPoint,
    val initialText: String = "",
    val colorArgb: Int = AnnotationPalette.INK_BLACK,
    val fontSizeRatio: Float = AnnotationPalette.DEFAULT_FONT_SIZE_RATIO
) {
    val isEditing: Boolean
        get() = existingAnnotationId != null
}

/**
 * Immutable annotation sub-state embedded in [ReaderViewState] (RN-02, RN-04, RF-12, RF-13, RF-17).
 */
data class ReaderAnnotationState(
    val isToolbarVisible: Boolean = false,
    val selectedTool: AnnotationTool = AnnotationTool.PEN,
    val toolPreferences: AnnotationToolPreferences = AnnotationToolPreferences.default(),
    val isFingerDrawingEnabled: Boolean = false,
    val annotationsByPage: Map<Int, List<PdfAnnotation>> = emptyMap(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val editingTextNote: TextNoteDraft? = null,
    val pendingClearPageIndex: Int? = null,
    val isExportingAnnotatedPdf: Boolean = false,
    val exportProgressFraction: Float = 0.0f
) {
    val activeToolPreference: ToolStylePreference
        get() = toolPreferences.forTool(selectedTool)

    val hasAnyAnnotations: Boolean
        get() = annotationsByPage.values.any { it.isNotEmpty() }

    fun annotationsForPage(pageIndex: Int): List<PdfAnnotation> =
        annotationsByPage[pageIndex].orEmpty()

    fun hasAnnotationsOnPage(pageIndex: Int): Boolean =
        annotationsByPage[pageIndex]?.isNotEmpty() == true
}
