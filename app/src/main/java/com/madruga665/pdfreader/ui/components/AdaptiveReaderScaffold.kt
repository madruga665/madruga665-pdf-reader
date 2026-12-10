package com.madruga665.pdfreader.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.madruga665.pdfreader.core.engine.AutoScrollEngine
import com.madruga665.pdfreader.core.repository.PdfDocumentRepository
import com.madruga665.pdfreader.ui.reader.ReaderIntent
import com.madruga665.pdfreader.ui.reader.ReaderViewState
import com.madruga665.pdfreader.ui.theme.NeobrutalismMetrics
import com.madruga665.pdfreader.ui.theme.NeobrutalismTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdaptiveReaderScaffold(
    viewState: ReaderViewState,
    windowWidthSizeClass: WindowWidthSizeClass,
    repository: PdfDocumentRepository,
    autoScrollEngine: AutoScrollEngine,
    onIntent: (ReaderIntent) -> Unit,
    onOpenFilePicker: () -> Unit,
    onNavigateBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = NeobrutalismTheme.colors
    val isExpanded = windowWidthSizeClass == WindowWidthSizeClass.Expanded
    val annotations = viewState.annotations

    Scaffold(
        containerColor = colors.readerViewportBackground,
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                TopAppBar(
                    navigationIcon = {
                        if (onNavigateBack != null) {
                            NeobrutalistIconButton(
                                onClick = onNavigateBack,
                                containerColor = colors.surface,
                                contentColor = colors.onSurface,
                                modifier = Modifier.padding(start = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back to library",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    },
                    title = {
                        Text(
                            text = viewState.document?.fileName ?: "PDF Reader",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    actions = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            if (viewState.document != null && annotations.isFingerDrawingEnabled) {
                                NeobrutalistBadge(
                                    text = "Modo dedo",
                                    containerColor = colors.accentOrange,
                                    contentColor = colors.onAccent,
                                    leadingIcon = Icons.Default.TouchApp,
                                    modifier = Modifier.testTag("reader_finger_mode_badge")
                                )
                            }
                            if (viewState.totalPages > 0) {
                                NeobrutalistBadge(
                                    text = "Page ${viewState.currentPageIndex + 1} of ${viewState.totalPages}",
                                    containerColor = colors.accentBlue,
                                    contentColor = colors.onAccent
                                )
                            }
                            if (viewState.document != null) {
                                NeobrutalistIconButton(
                                    onClick = { onIntent(ReaderIntent.ToggleAnnotationToolbar) },
                                    containerColor = if (annotations.isToolbarVisible) {
                                        colors.accentPurple
                                    } else {
                                        colors.surface
                                    },
                                    contentColor = if (annotations.isToolbarVisible) {
                                        colors.onAccent
                                    } else {
                                        colors.onSurface
                                    },
                                    modifier = Modifier.testTag("reader_annotation_toolbar_toggle")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = if (annotations.isToolbarVisible) {
                                            "Ocultar barra de desenho"
                                        } else {
                                            "Abrir barra de desenho"
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            NeobrutalistIconButton(
                                onClick = onOpenFilePicker,
                                containerColor = colors.accentYellow,
                                contentColor = colors.onAccent
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FileOpen,
                                    contentDescription = "Open PDF",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = colors.surface,
                        titleContentColor = colors.onSurface,
                        navigationIconContentColor = colors.onSurface,
                        actionIconContentColor = colors.onSurface
                    )
                )
                HorizontalDivider(
                    thickness = NeobrutalismMetrics.BorderWidth,
                    color = colors.border
                )
            }
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(colors.readerViewportBackground)
        ) {
            if (viewState.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    NeobrutalistCard(
                        modifier = Modifier
                            .padding(24.dp)
                            .widthIn(max = 140.dp),
                        containerColor = colors.surface,
                        shape = RoundedCornerShape(NeobrutalismMetrics.CornerRadiusLarge)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            } else if (viewState.document != null) {
                val toolbarContent: @Composable (Boolean) -> Unit = { expandedLayout ->
                    AnimatedVisibility(
                        visible = annotations.isToolbarVisible,
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            AnnotationToolbar(
                                selectedTool = annotations.selectedTool,
                                toolPreferences = annotations.toolPreferences,
                                isFingerDrawingEnabled = annotations.isFingerDrawingEnabled,
                                canUndo = annotations.canUndo,
                                canRedo = annotations.canRedo,
                                hasAnnotationsOnCurrentPage = annotations.hasAnnotationsOnPage(viewState.currentPageIndex),
                                hasAnyAnnotations = annotations.hasAnyAnnotations,
                                isExportingAnnotatedPdf = annotations.isExportingAnnotatedPdf,
                                isExpanded = expandedLayout,
                                onSelectTool = { onIntent(ReaderIntent.SelectAnnotationTool(it)) },
                                onSelectColor = { onIntent(ReaderIntent.SelectAnnotationColor(it)) },
                                onSelectStrokeWidthRatio = { onIntent(ReaderIntent.SelectStrokeWidthRatio(it)) },
                                onSelectFontSizeRatio = { onIntent(ReaderIntent.SelectTextFontSizeRatio(it)) },
                                onToggleFingerDrawing = { onIntent(ReaderIntent.SetFingerDrawingEnabled(it)) },
                                onUndo = { onIntent(ReaderIntent.UndoAnnotation) },
                                onRedo = { onIntent(ReaderIntent.RedoAnnotation) },
                                onRequestClearPage = { onIntent(ReaderIntent.RequestClearCurrentPage) },
                                onRequestExportAnnotatedPdf = { onIntent(ReaderIntent.RequestExportAnnotatedPdf) },
                                onClose = { onIntent(ReaderIntent.ToggleAnnotationToolbar) }
                            )
                            HorizontalDivider(
                                thickness = NeobrutalismMetrics.BorderWidth,
                                color = colors.border
                            )
                        }
                    }
                }

                if (isExpanded) {
                    // Tablet / Desktop layout with dedicated opaque Neo-Brutalism side panel
                    Row(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .width(NeobrutalismMetrics.ExpandedReaderRailWidth)
                                .fillMaxHeight()
                                .background(colors.surface)
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            NeobrutalistIconButton(
                                onClick = { onIntent(ReaderIntent.ToggleAutoScroll) },
                                containerColor = if (viewState.isAutoScrolling) colors.accentOrange else colors.accentYellow,
                                contentColor = colors.onAccent,
                                size = 56.dp,
                                borderWidth = NeobrutalismMetrics.BorderWidth,
                                shadowOffset = NeobrutalismMetrics.ShadowOffset,
                                shape = RoundedCornerShape(NeobrutalismMetrics.CornerRadiusMedium)
                            ) {
                                Icon(
                                    imageVector = if (viewState.isAutoScrolling) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "Toggle Auto-Scroll",
                                    modifier = Modifier.size(28.dp)
                                )
                            }

                            SpeedSelectorControl(
                                currentSpeedPxPerSec = viewState.currentSpeedPxPerSec,
                                activePreset = viewState.activePreset,
                                onSpeedChange = { onIntent(ReaderIntent.SetSpeed(it)) },
                                onPresetSelect = { onIntent(ReaderIntent.SelectPreset(it)) },
                                savedSpeedPxPerSec = viewState.documentSavedSpeedPxPerSec,
                                onSaveCurrentSpeedAsDefault = { onIntent(ReaderIntent.SaveCurrentSpeedAsDocumentDefault) },
                                onResetSpeedToDefault = { onIntent(ReaderIntent.ResetDocumentSpeedToDefault) }
                            )
                        }

                        // Solid vertical divider separating controls from PDF viewport
                        Box(
                            modifier = Modifier
                                .width(NeobrutalismMetrics.BorderWidth)
                                .fillMaxHeight()
                                .background(colors.border)
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(colors.readerViewportBackground)
                        ) {
                            toolbarContent(true)

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .background(colors.readerViewportBackground),
                                contentAlignment = Alignment.Center
                            ) {
                                PdfDocumentViewport(
                                    document = viewState.document,
                                    repository = repository,
                                    autoScrollEngine = autoScrollEngine,
                                    isAutoScrolling = viewState.isAutoScrolling,
                                    initialPageIndex = viewState.currentPageIndex,
                                    initialZoomScale = viewState.zoomScale,
                                    onPageChanged = { onIntent(ReaderIntent.PageChanged(it)) },
                                    onScrollProgressChanged = { onIntent(ReaderIntent.ScrollProgressChanged(it)) },
                                    onZoomScaleChanged = { onIntent(ReaderIntent.SetZoomScale(it)) },
                                    onTap = { onIntent(ReaderIntent.ToggleOverlayVisibility) },
                                    onEndOfDocument = { onIntent(ReaderIntent.EndOfDocumentReached) },
                                    annotationState = annotations,
                                    onAnnotationInteractionStart = {
                                        onIntent(ReaderIntent.AnnotationInteractionStarted)
                                    },
                                    onCommitStroke = { pageIdx, kind, points ->
                                        onIntent(ReaderIntent.CommitStrokeAnnotation(pageIdx, kind, points))
                                    },
                                    onCommitShape = { pageIdx, kind, start, end ->
                                        onIntent(ReaderIntent.CommitShapeAnnotation(pageIdx, kind, start, end))
                                    },
                                    onEraseAt = { pageIdx, prev, curr, aspect ->
                                        onIntent(ReaderIntent.EraseAnnotationsAt(pageIdx, prev, curr, aspect))
                                    },
                                    onFinishEraseGesture = {
                                        onIntent(ReaderIntent.FinishEraseGesture)
                                    },
                                    onCancelEraseGesture = {
                                        onIntent(ReaderIntent.CancelEraseGesture)
                                    },
                                    onCreateTextNote = { pageIdx, pos ->
                                        onIntent(ReaderIntent.OpenNewTextNoteEditor(pageIdx, pos))
                                    },
                                    onEditTextNote = { annotationId ->
                                        onIntent(ReaderIntent.OpenEditTextNoteEditor(annotationId))
                                    },
                                    onMoveTextNote = { annotationId, newPos ->
                                        onIntent(ReaderIntent.MoveTextNote(annotationId, newPos))
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                } else {
                    // Phone / Compact layout: annotation toolbar docked at top, auto-scroll overlay at bottom
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colors.readerViewportBackground)
                    ) {
                        toolbarContent(false)

                        BoxWithConstraints(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .background(colors.readerViewportBackground)
                        ) {
                            PdfDocumentViewport(
                                document = viewState.document,
                                repository = repository,
                                autoScrollEngine = autoScrollEngine,
                                isAutoScrolling = viewState.isAutoScrolling,
                                initialPageIndex = viewState.currentPageIndex,
                                initialZoomScale = viewState.zoomScale,
                                onPageChanged = { onIntent(ReaderIntent.PageChanged(it)) },
                                onScrollProgressChanged = { onIntent(ReaderIntent.ScrollProgressChanged(it)) },
                                onZoomScaleChanged = { onIntent(ReaderIntent.SetZoomScale(it)) },
                                onTap = { onIntent(ReaderIntent.ToggleOverlayVisibility) },
                                onEndOfDocument = { onIntent(ReaderIntent.EndOfDocumentReached) },
                                annotationState = annotations,
                                onAnnotationInteractionStart = {
                                    onIntent(ReaderIntent.AnnotationInteractionStarted)
                                },
                                onCommitStroke = { pageIdx, kind, points ->
                                    onIntent(ReaderIntent.CommitStrokeAnnotation(pageIdx, kind, points))
                                },
                                onCommitShape = { pageIdx, kind, start, end ->
                                    onIntent(ReaderIntent.CommitShapeAnnotation(pageIdx, kind, start, end))
                                },
                                onEraseAt = { pageIdx, prev, curr, aspect ->
                                    onIntent(ReaderIntent.EraseAnnotationsAt(pageIdx, prev, curr, aspect))
                                },
                                onFinishEraseGesture = {
                                    onIntent(ReaderIntent.FinishEraseGesture)
                                },
                                onCancelEraseGesture = {
                                    onIntent(ReaderIntent.CancelEraseGesture)
                                },
                                onCreateTextNote = { pageIdx, pos ->
                                    onIntent(ReaderIntent.OpenNewTextNoteEditor(pageIdx, pos))
                                },
                                onEditTextNote = { annotationId ->
                                    onIntent(ReaderIntent.OpenEditTextNoteEditor(annotationId))
                                },
                                onMoveTextNote = { annotationId, newPos ->
                                    onIntent(ReaderIntent.MoveTextNote(annotationId, newPos))
                                },
                                modifier = Modifier.fillMaxSize()
                            )

                            FloatingAutoScrollOverlay(
                                isVisible = viewState.isOverlayControlsVisible,
                                isAutoScrolling = viewState.isAutoScrolling,
                                currentSpeedPxPerSec = viewState.currentSpeedPxPerSec,
                                activePreset = viewState.activePreset,
                                onToggleAutoScroll = { onIntent(ReaderIntent.ToggleAutoScroll) },
                                onSpeedChange = { onIntent(ReaderIntent.SetSpeed(it)) },
                                onPresetSelect = { onIntent(ReaderIntent.SelectPreset(it)) },
                                savedSpeedPxPerSec = viewState.documentSavedSpeedPxPerSec,
                                onSaveCurrentSpeedAsDefault = { onIntent(ReaderIntent.SaveCurrentSpeedAsDocumentDefault) },
                                onResetSpeedToDefault = { onIntent(ReaderIntent.ResetDocumentSpeedToDefault) },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .widthIn(max = 480.dp)
                                    .heightIn(max = maxHeight * 0.62f)
                            )
                        }
                    }
                }
            } else {
                // Empty state in Neo-Brutalism card
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    NeobrutalistCard(
                        modifier = Modifier
                            .widthIn(max = 380.dp)
                            .fillMaxWidth()
                            .testTag("reader_empty_state_card"),
                        containerColor = colors.surface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "No PDF document opened",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Tap the folder icon above to open a PDF",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.subtext,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            // Annotation dialogs (Text note editor, Clear page confirmation, Export progress)
            annotations.editingTextNote?.let { draft ->
                TextNoteEditorDialog(
                    initialText = draft.initialText,
                    initialColorArgb = draft.colorArgb,
                    initialFontSizeRatio = draft.fontSizeRatio,
                    isEditingExisting = draft.isEditing,
                    onConfirm = { text, colorArgb, fontSizeRatio ->
                        onIntent(ReaderIntent.ConfirmTextNote(text, colorArgb, fontSizeRatio))
                    },
                    onDismiss = {
                        onIntent(ReaderIntent.DismissTextNoteEditor)
                    },
                    onDelete = draft.existingAnnotationId?.let { existingId ->
                        { onIntent(ReaderIntent.DeleteTextNote(existingId)) }
                    }
                )
            }

            annotations.pendingClearPageIndex?.let { pageIdx ->
                ClearPageConfirmationDialog(
                    pageNumber = pageIdx + 1,
                    annotationCount = annotations.annotationsForPage(pageIdx).size,
                    onConfirm = { onIntent(ReaderIntent.ConfirmClearCurrentPage) },
                    onDismiss = { onIntent(ReaderIntent.DismissClearCurrentPage) }
                )
            }

            if (annotations.isExportingAnnotatedPdf) {
                AnnotatedPdfExportProgressDialog(
                    progressFraction = annotations.exportProgressFraction
                )
            }

            ErrorDialog(
                errorState = viewState.error,
                onDismiss = {
                    onIntent(ReaderIntent.DismissError)
                    if (viewState.document == null) {
                        onNavigateBack?.invoke()
                    }
                },
                onRetry = onOpenFilePicker,
                onRelinkPdf = if (viewState.unavailableDocumentId != null) {
                    { onIntent(ReaderIntent.RequestRelinkCurrentDocument) }
                } else {
                    null
                }
            )
        }
    }
}
