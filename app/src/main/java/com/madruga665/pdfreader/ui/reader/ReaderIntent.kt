package com.madruga665.pdfreader.ui.reader

import android.net.Uri
import com.madruga665.pdfreader.core.annotations.AnnotationTool
import com.madruga665.pdfreader.core.annotations.NormalizedPoint
import com.madruga665.pdfreader.core.annotations.ShapeKind
import com.madruga665.pdfreader.core.annotations.StrokeKind
import com.madruga665.pdfreader.core.model.SpeedPreset
import com.madruga665.pdfreader.core.music.MusicConfigDraft
import com.madruga665.pdfreader.core.music.MusicScrollMode

sealed interface ReaderIntent {
    data class OpenDocument(val uri: Uri) : ReaderIntent
    data object ToggleAutoScroll : ReaderIntent
    data object PauseAutoScroll : ReaderIntent
    data object ResumeAutoScroll : ReaderIntent
    data class SetSpeed(val speedPxPerSec: Float) : ReaderIntent
    data class SelectPreset(val preset: SpeedPreset) : ReaderIntent
    data class ScrollProgressChanged(val offsetFraction: Float) : ReaderIntent
    data class PageChanged(val pageIndex: Int) : ReaderIntent
    data class SetZoomScale(val scale: Float) : ReaderIntent
    data object ToggleOverlayVisibility : ReaderIntent
    data object RetryLoadDocument : ReaderIntent
    data object EndOfDocumentReached : ReaderIntent
    data object SaveCurrentSpeedAsDocumentDefault : ReaderIntent
    data object ResetDocumentSpeedToDefault : ReaderIntent
    data object DismissError : ReaderIntent
    data object RequestRelinkCurrentDocument : ReaderIntent

    // Annotation toolbar, tool preferences and input modes
    data object ToggleAnnotationToolbar : ReaderIntent
    data class SelectAnnotationTool(val tool: AnnotationTool) : ReaderIntent
    data class SelectAnnotationColor(val colorArgb: Int) : ReaderIntent
    data class SelectStrokeWidthRatio(val ratio: Float) : ReaderIntent
    data class SelectTextFontSizeRatio(val ratio: Float) : ReaderIntent
    data class SetFingerDrawingEnabled(val enabled: Boolean) : ReaderIntent
    data object AnnotationInteractionStarted : ReaderIntent

    // Drawing, shapes, eraser and text notes
    data class CommitStrokeAnnotation(
        val pageIndex: Int,
        val kind: StrokeKind,
        val points: List<NormalizedPoint>
    ) : ReaderIntent

    data class CommitShapeAnnotation(
        val pageIndex: Int,
        val kind: ShapeKind,
        val start: NormalizedPoint,
        val end: NormalizedPoint
    ) : ReaderIntent

    data class EraseAnnotationsAt(
        val pageIndex: Int,
        val previousPoint: NormalizedPoint?,
        val currentPoint: NormalizedPoint,
        val pageAspectRatio: Float
    ) : ReaderIntent

    data object FinishEraseGesture : ReaderIntent
    data object CancelEraseGesture : ReaderIntent
    data class OpenNewTextNoteEditor(val pageIndex: Int, val position: NormalizedPoint) : ReaderIntent
    data class OpenEditTextNoteEditor(val annotationId: String) : ReaderIntent
    data object DismissTextNoteEditor : ReaderIntent
    data class ConfirmTextNote(val text: String, val colorArgb: Int, val fontSizeRatio: Float) : ReaderIntent
    data class DeleteTextNote(val annotationId: String) : ReaderIntent
    data class MoveTextNote(val annotationId: String, val newPosition: NormalizedPoint) : ReaderIntent

    // Session history, clear page and offline PDF export
    data object UndoAnnotation : ReaderIntent
    data object RedoAnnotation : ReaderIntent
    data object RequestClearCurrentPage : ReaderIntent
    data object ConfirmClearCurrentPage : ReaderIntent
    data object DismissClearCurrentPage : ReaderIntent
    data object RequestExportAnnotatedPdf : ReaderIntent
    data class ExportAnnotatedPdfToUri(val targetUri: Uri) : ReaderIntent

    data object OpenMusicConfig : ReaderIntent
    data object DismissMusicConfig : ReaderIntent
    data class UpdateMusicConfigDraft(val draft: MusicConfigDraft) : ReaderIntent
    data object TapTempo : ReaderIntent
    data object SaveMusicConfig : ReaderIntent
    data class ReactivateMusicMode(val mode: MusicScrollMode) : ReaderIntent
    data object ClearMusicConfig : ReaderIntent
    data class ViewportGeometryChanged(
        val widthPx: Float,
        val heightPx: Float,
        val pageSpacingPx: Float
    ) : ReaderIntent
}
