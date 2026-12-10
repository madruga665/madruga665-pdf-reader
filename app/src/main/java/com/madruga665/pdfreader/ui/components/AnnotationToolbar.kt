package com.madruga665.pdfreader.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixNormal
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.madruga665.pdfreader.core.annotations.AnnotationPalette
import com.madruga665.pdfreader.core.annotations.AnnotationTool
import com.madruga665.pdfreader.core.annotations.AnnotationToolPreferences
import com.madruga665.pdfreader.ui.theme.NeobrutalismColors
import com.madruga665.pdfreader.ui.theme.NeobrutalismMetrics
import com.madruga665.pdfreader.ui.theme.NeobrutalismTheme
import com.madruga665.pdfreader.ui.theme.neobrutalistShadow
import kotlin.math.abs

enum class AnnotationStyleControlKind {
    NONE,
    STROKE_WIDTH,
    FONT_SIZE
}

enum class AnnotationHighlightTone {
    NEUTRAL,
    ACTIVE_TOOL,
    ACTIVE_FINGER_MODE,
    DESTRUCTIVE,
    EXPORT_READY,
    EXPORT_BUSY
}

data class AnnotationToolOption(
    val tool: AnnotationTool,
    val label: String,
    val contentDescription: String,
    val isSelected: Boolean
)

data class AnnotationColorOption(
    val label: String,
    val argb: Int,
    val contentDescription: String,
    val isSelected: Boolean
)

data class AnnotationSizeOption(
    val label: String,
    val ratio: Float,
    val contentDescription: String,
    val isSelected: Boolean
)

data class AnnotationToolbarPresentation(
    val toolOptions: List<AnnotationToolOption>,
    val showColorPalette: Boolean,
    val colorOptions: List<AnnotationColorOption>,
    val styleControlKind: AnnotationStyleControlKind,
    val strokeWidthOptions: List<AnnotationSizeOption>,
    val fontSizeOptions: List<AnnotationSizeOption>,
    val eraserHint: String?,
    val undoEnabled: Boolean,
    val undoContentDescription: String,
    val redoEnabled: Boolean,
    val redoContentDescription: String,
    val clearPageEnabled: Boolean,
    val clearPageLabel: String,
    val clearPageContentDescription: String,
    val fingerDrawingEnabled: Boolean,
    val fingerDrawingLabel: String,
    val fingerDrawingContentDescription: String,
    val fingerDrawingTone: AnnotationHighlightTone,
    val exportEnabled: Boolean,
    val exportLabel: String,
    val exportContentDescription: String,
    val exportTone: AnnotationHighlightTone,
    val isExpandedLayout: Boolean
)

/**
 * Pure presentation policy for [AnnotationToolbar], testable on the JVM without Compose runtime
 * (RF-03, RF-04, RF-12, RF-13, RF-14, RF-17, RNF-05).
 */
object AnnotationToolbarStatePolicy {

    fun toolLabel(tool: AnnotationTool): String = when (tool) {
        AnnotationTool.PEN -> "Caneta"
        AnnotationTool.HIGHLIGHTER -> "Marca-texto"
        AnnotationTool.ERASER -> "Borracha"
        AnnotationTool.LINE -> "Linha reta"
        AnnotationTool.ARROW -> "Seta"
        AnnotationTool.RECTANGLE -> "Retângulo"
        AnnotationTool.ELLIPSE -> "Elipse"
        AnnotationTool.TEXT -> "Texto"
    }

    fun styleControlKindFor(tool: AnnotationTool): AnnotationStyleControlKind = when {
        tool.usesFontSize -> AnnotationStyleControlKind.FONT_SIZE
        tool.usesStrokeWidth -> AnnotationStyleControlKind.STROKE_WIDTH
        else -> AnnotationStyleControlKind.NONE
    }

    fun colorsForTone(
        tone: AnnotationHighlightTone,
        colors: NeobrutalismColors
    ): Pair<Color, Color> = when (tone) {
        AnnotationHighlightTone.NEUTRAL -> colors.surface to colors.onSurface
        AnnotationHighlightTone.ACTIVE_TOOL -> colors.accentYellow to colors.onAccent
        AnnotationHighlightTone.ACTIVE_FINGER_MODE -> colors.accentOrange to colors.onAccent
        AnnotationHighlightTone.DESTRUCTIVE -> colors.accentRed to colors.onAccent
        AnnotationHighlightTone.EXPORT_READY -> colors.accentGreen to colors.onAccent
        AnnotationHighlightTone.EXPORT_BUSY -> colors.progressTrack to colors.subtext
    }

    fun build(
        selectedTool: AnnotationTool,
        toolPreferences: AnnotationToolPreferences,
        isFingerDrawingEnabled: Boolean,
        canUndo: Boolean,
        canRedo: Boolean,
        hasAnnotationsOnCurrentPage: Boolean,
        hasAnyAnnotations: Boolean,
        isExportingAnnotatedPdf: Boolean,
        isExpanded: Boolean
    ): AnnotationToolbarPresentation {
        val activeStyle = toolPreferences.forTool(selectedTool)
        val styleKind = styleControlKindFor(selectedTool)
        val showColors = selectedTool.usesColor

        val toolOptions = AnnotationTool.entries.map { tool ->
            val label = toolLabel(tool)
            val isSelected = tool == selectedTool
            AnnotationToolOption(
                tool = tool,
                label = label,
                contentDescription = if (isSelected) {
                    "Ferramenta $label selecionada"
                } else {
                    "Selecionar ferramenta $label"
                },
                isSelected = isSelected
            )
        }

        val colorOptions = if (showColors) {
            AnnotationPalette.COLORS.map { namedColor ->
                val isSelected = namedColor.argb == activeStyle.colorArgb
                AnnotationColorOption(
                    label = namedColor.label,
                    argb = namedColor.argb,
                    contentDescription = if (isSelected) {
                        "Cor ${namedColor.label} selecionada"
                    } else {
                        "Selecionar cor ${namedColor.label}"
                    },
                    isSelected = isSelected
                )
            }
        } else {
            emptyList()
        }

        val strokeWidthOptions = if (styleKind == AnnotationStyleControlKind.STROKE_WIDTH) {
            val presets = AnnotationPalette.strokePresetsFor(selectedTool)
            val closestIndex = findClosestRatioIndex(presets.map { it.ratio }, activeStyle.strokeWidthRatio)
            presets.mapIndexed { index, preset ->
                val isSelected = index == closestIndex
                AnnotationSizeOption(
                    label = preset.label,
                    ratio = preset.ratio,
                    contentDescription = if (isSelected) {
                        "Espessura ${preset.label} selecionada"
                    } else {
                        "Selecionar espessura ${preset.label}"
                    },
                    isSelected = isSelected
                )
            }
        } else {
            emptyList()
        }

        val fontSizeOptions = if (styleKind == AnnotationStyleControlKind.FONT_SIZE) {
            val presets = AnnotationPalette.TEXT_FONT_SIZE_PRESETS
            val closestIndex = findClosestRatioIndex(presets.map { it.ratio }, activeStyle.fontSizeRatio)
            presets.mapIndexed { index, preset ->
                val isSelected = index == closestIndex
                AnnotationSizeOption(
                    label = preset.label,
                    ratio = preset.ratio,
                    contentDescription = if (isSelected) {
                        "Tamanho de texto ${preset.label} selecionado"
                    } else {
                        "Selecionar tamanho de texto ${preset.label}"
                    },
                    isSelected = isSelected
                )
            }
        } else {
            emptyList()
        }

        val eraserHint = if (selectedTool == AnnotationTool.ERASER) {
            "Toque ou deslize sobre um elemento para apagar. O botão lateral da caneta também apaga."
        } else {
            null
        }

        val fingerLabel = if (isFingerDrawingEnabled) {
            "Desenhar com dedo: ON"
        } else {
            "Desenhar com dedo"
        }
        val fingerDescription = if (isFingerDrawingEnabled) {
            "Modo Desenhar com dedo ativo. Toque para desativar; use dois dedos para rolar ou dar zoom."
        } else {
            "Modo Desenhar com dedo desativado. Toque para ativar desenho com um dedo."
        }

        val exportTone = when {
            isExportingAnnotatedPdf -> AnnotationHighlightTone.EXPORT_BUSY
            hasAnyAnnotations -> AnnotationHighlightTone.EXPORT_READY
            else -> AnnotationHighlightTone.NEUTRAL
        }
        val exportLabel = if (isExportingAnnotatedPdf) {
            "Exportando..."
        } else {
            "Exportar PDF anotado"
        }
        val exportDescription = when {
            isExportingAnnotatedPdf -> "Exportação de PDF anotado em andamento"
            hasAnyAnnotations -> "Exportar nova cópia PDF com as anotações salvas"
            else -> "Exportar PDF anotado (nenhuma anotação salva ainda)"
        }

        return AnnotationToolbarPresentation(
            toolOptions = toolOptions,
            showColorPalette = showColors,
            colorOptions = colorOptions,
            styleControlKind = styleKind,
            strokeWidthOptions = strokeWidthOptions,
            fontSizeOptions = fontSizeOptions,
            eraserHint = eraserHint,
            undoEnabled = canUndo,
            undoContentDescription = if (canUndo) "Desfazer última anotação" else "Nada para desfazer",
            redoEnabled = canRedo,
            redoContentDescription = if (canRedo) "Refazer anotação" else "Nada para refazer",
            clearPageEnabled = hasAnnotationsOnCurrentPage,
            clearPageLabel = "Limpar página",
            clearPageContentDescription = if (hasAnnotationsOnCurrentPage) {
                "Limpar todas as anotações da página atual"
            } else {
                "Não há anotações na página atual para limpar"
            },
            fingerDrawingEnabled = isFingerDrawingEnabled,
            fingerDrawingLabel = fingerLabel,
            fingerDrawingContentDescription = fingerDescription,
            fingerDrawingTone = if (isFingerDrawingEnabled) {
                AnnotationHighlightTone.ACTIVE_FINGER_MODE
            } else {
                AnnotationHighlightTone.NEUTRAL
            },
            exportEnabled = !isExportingAnnotatedPdf,
            exportLabel = exportLabel,
            exportContentDescription = exportDescription,
            exportTone = exportTone,
            isExpandedLayout = isExpanded
        )
    }

    internal fun findClosestRatioIndex(ratios: List<Float>, selected: Float): Int {
        if (ratios.isEmpty()) return -1
        var bestIndex = 0
        var bestDiff = Float.POSITIVE_INFINITY
        for (index in ratios.indices) {
            val diff = abs(ratios[index] - selected)
            if (diff < bestDiff) {
                bestDiff = diff
                bestIndex = index
            }
        }
        return bestIndex
    }
}

/**
 * Standalone Neo-Brutalism annotation toolbar adapted for compact phones and expanded tablets
 * (Light & Catppuccin Mocha Dark themes, RF-03, RF-04, RF-12, RF-13, RF-14, RF-17, RNF-05).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnnotationToolbar(
    selectedTool: AnnotationTool,
    toolPreferences: AnnotationToolPreferences,
    isFingerDrawingEnabled: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    hasAnnotationsOnCurrentPage: Boolean,
    hasAnyAnnotations: Boolean,
    isExportingAnnotatedPdf: Boolean,
    isExpanded: Boolean,
    onSelectTool: (AnnotationTool) -> Unit,
    onSelectColor: (Int) -> Unit,
    onSelectStrokeWidthRatio: (Float) -> Unit,
    onSelectFontSizeRatio: (Float) -> Unit,
    onToggleFingerDrawing: (Boolean) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onRequestClearPage: () -> Unit,
    onRequestExportAnnotatedPdf: () -> Unit,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null
) {
    val colors = NeobrutalismTheme.colors
    val presentation = remember(
        selectedTool,
        toolPreferences,
        isFingerDrawingEnabled,
        canUndo,
        canRedo,
        hasAnnotationsOnCurrentPage,
        hasAnyAnnotations,
        isExportingAnnotatedPdf,
        isExpanded
    ) {
        AnnotationToolbarStatePolicy.build(
            selectedTool = selectedTool,
            toolPreferences = toolPreferences,
            isFingerDrawingEnabled = isFingerDrawingEnabled,
            canUndo = canUndo,
            canRedo = canRedo,
            hasAnnotationsOnCurrentPage = hasAnnotationsOnCurrentPage,
            hasAnyAnnotations = hasAnyAnnotations,
            isExportingAnnotatedPdf = isExportingAnnotatedPdf,
            isExpanded = isExpanded
        )
    }

    val chipShape = RoundedCornerShape(NeobrutalismMetrics.CornerRadiusSmall)

    NeobrutalistCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("annotation_toolbar"),
        containerColor = colors.surface,
        borderColor = colors.border,
        shadowColor = colors.shadow,
        borderWidth = NeobrutalismMetrics.BorderWidth,
        shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
        shape = RoundedCornerShape(NeobrutalismMetrics.CornerRadiusMedium)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Row 1: Tools + Undo/Redo (+ optional Close)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    presentation.toolOptions.forEach { option ->
                        val (containerColor, contentColor) = AnnotationToolbarStatePolicy.colorsForTone(
                            tone = if (option.isSelected) {
                                AnnotationHighlightTone.ACTIVE_TOOL
                            } else {
                                AnnotationHighlightTone.NEUTRAL
                            },
                            colors = colors
                        )
                        if (presentation.isExpandedLayout) {
                            NeobrutalistButton(
                                onClick = { onSelectTool(option.tool) },
                                containerColor = containerColor,
                                contentColor = contentColor,
                                borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                                shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
                                shape = chipShape,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                                selected = option.isSelected,
                                modifier = Modifier
                                    .testTag("annotation_tool_${option.tool.name}")
                                    .semantics { contentDescription = option.contentDescription }
                            ) {
                                Icon(
                                    imageVector = iconForTool(option.tool),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            NeobrutalistIconButton(
                                onClick = { onSelectTool(option.tool) },
                                containerColor = containerColor,
                                contentColor = contentColor,
                                size = 38.dp,
                                borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                                shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
                                shape = chipShape,
                                modifier = Modifier
                                    .testTag("annotation_tool_${option.tool.name}")
                                    .semantics {
                                        selected = option.isSelected
                                        contentDescription = option.contentDescription
                                    }
                            ) {
                                Icon(
                                    imageVector = iconForTool(option.tool),
                                    contentDescription = null,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }

                // Undo / Redo pinned on the right
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NeobrutalistIconButton(
                        onClick = onUndo,
                        enabled = presentation.undoEnabled,
                        containerColor = colors.background,
                        contentColor = colors.onSurface,
                        size = 36.dp,
                        borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                        shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
                        shape = chipShape,
                        modifier = Modifier.testTag("annotation_undo_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = presentation.undoContentDescription,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    NeobrutalistIconButton(
                        onClick = onRedo,
                        enabled = presentation.redoEnabled,
                        containerColor = colors.background,
                        contentColor = colors.onSurface,
                        size = 36.dp,
                        borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                        shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
                        shape = chipShape,
                        modifier = Modifier.testTag("annotation_redo_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Redo,
                            contentDescription = presentation.redoContentDescription,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (onClose != null) {
                        NeobrutalistIconButton(
                            onClick = onClose,
                            containerColor = colors.background,
                            contentColor = colors.onSurface,
                            size = 36.dp,
                            borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                            shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
                            shape = chipShape,
                            modifier = Modifier.testTag("annotation_close_toolbar_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Recolher barra de anotação",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = NeobrutalismMetrics.BorderWidthCompact,
                color = colors.border
            )

            // Row 2: Color palette + Stroke Width / Font Size (or Eraser hint)
            if (presentation.eraserHint != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.background, chipShape)
                        .border(NeobrutalismMetrics.BorderWidthCompact, colors.border, chipShape)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoFixNormal,
                        contentDescription = null,
                        tint = colors.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = presentation.eraserHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurface
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (presentation.showColorPalette) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            presentation.colorOptions.forEach { colorOption ->
                                AnnotationColorSwatch(
                                    option = colorOption,
                                    onClick = { onSelectColor(colorOption.argb) }
                                )
                            }
                        }
                    }

                    when (presentation.styleControlKind) {
                        AnnotationStyleControlKind.STROKE_WIDTH -> {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                presentation.strokeWidthOptions.forEachIndexed { index, sizeOption ->
                                    val isSelected = sizeOption.isSelected
                                    NeobrutalistButton(
                                        onClick = { onSelectStrokeWidthRatio(sizeOption.ratio) },
                                        containerColor = if (isSelected) colors.accentPurple else colors.background,
                                        contentColor = if (isSelected) colors.onAccent else colors.onSurface,
                                        borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                                        shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
                                        shape = chipShape,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                        selected = isSelected,
                                        modifier = Modifier.semantics {
                                            contentDescription = sizeOption.contentDescription
                                        }
                                    ) {
                                        val dotDp = (5 + index * 3).dp
                                        Box(
                                            modifier = Modifier
                                                .size(dotDp)
                                                .background(
                                                    color = if (isSelected) colors.onAccent else colors.onSurface,
                                                    shape = CircleShape
                                                )
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = sizeOption.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        AnnotationStyleControlKind.FONT_SIZE -> {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                presentation.fontSizeOptions.forEach { sizeOption ->
                                    val isSelected = sizeOption.isSelected
                                    NeobrutalistButton(
                                        onClick = { onSelectFontSizeRatio(sizeOption.ratio) },
                                        containerColor = if (isSelected) colors.accentPurple else colors.background,
                                        contentColor = if (isSelected) colors.onAccent else colors.onSurface,
                                        borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                                        shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
                                        shape = chipShape,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        selected = isSelected,
                                        modifier = Modifier.semantics {
                                            contentDescription = sizeOption.contentDescription
                                        }
                                    ) {
                                        Text(
                                            text = sizeOption.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        AnnotationStyleControlKind.NONE -> Unit
                    }
                }
            }

            // Row 3: Finger drawing toggle, Clear page, Export annotated PDF
            val (fingerBg, fingerFg) = AnnotationToolbarStatePolicy.colorsForTone(
                tone = presentation.fingerDrawingTone,
                colors = colors
            )
            val (clearBg, clearFg) = AnnotationToolbarStatePolicy.colorsForTone(
                tone = if (presentation.clearPageEnabled) {
                    AnnotationHighlightTone.DESTRUCTIVE
                } else {
                    AnnotationHighlightTone.NEUTRAL
                },
                colors = colors
            )
            val (exportBg, exportFg) = AnnotationToolbarStatePolicy.colorsForTone(
                tone = presentation.exportTone,
                colors = colors
            )

            val actionsContent: @Composable () -> Unit = {
                NeobrutalistButton(
                    onClick = { onToggleFingerDrawing(!presentation.fingerDrawingEnabled) },
                    containerColor = fingerBg,
                    contentColor = fingerFg,
                    borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                    shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
                    shape = chipShape,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                    selected = presentation.fingerDrawingEnabled,
                    modifier = Modifier
                        .testTag("annotation_finger_drawing_toggle")
                        .semantics { contentDescription = presentation.fingerDrawingContentDescription }
                ) {
                    Icon(
                        imageVector = Icons.Default.TouchApp,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = presentation.fingerDrawingLabel,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                NeobrutalistButton(
                    onClick = onRequestClearPage,
                    enabled = presentation.clearPageEnabled,
                    containerColor = clearBg,
                    contentColor = clearFg,
                    borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                    shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
                    shape = chipShape,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                    modifier = Modifier
                        .testTag("annotation_clear_page_button")
                        .semantics { contentDescription = presentation.clearPageContentDescription }
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = presentation.clearPageLabel,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                NeobrutalistButton(
                    onClick = onRequestExportAnnotatedPdf,
                    enabled = presentation.exportEnabled,
                    containerColor = exportBg,
                    contentColor = exportFg,
                    borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                    shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
                    shape = chipShape,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                    modifier = Modifier
                        .testTag("annotation_export_pdf_button")
                        .semantics { contentDescription = presentation.exportContentDescription }
                ) {
                    Icon(
                        imageVector = Icons.Default.PictureAsPdf,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = presentation.exportLabel,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (presentation.isExpandedLayout) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    actionsContent()
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    actionsContent()
                }
            }
        }
    }
}

@Composable
internal fun AnnotationColorSwatch(
    option: AnnotationColorOption,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NeobrutalismTheme.colors
    val swatchColor = Color(option.argb)
    val checkTint = if (swatchColor.luminance() > 0.45f) Color(0xFF11111B) else Color.White
    val shadowOffset = if (option.isSelected) NeobrutalismMetrics.ShadowOffsetCompact else 0.dp
    val borderWidth = if (option.isSelected) NeobrutalismMetrics.BorderWidth else NeobrutalismMetrics.BorderWidthCompact

    Box(
        modifier = modifier
            .padding(end = shadowOffset, bottom = shadowOffset)
            .size(30.dp)
            .neobrutalistShadow(
                shadowColor = colors.shadow,
                borderColor = colors.border,
                borderWidth = borderWidth,
                shadowOffset = shadowOffset,
                shape = CircleShape
            )
            .background(swatchColor, CircleShape)
            .semantics {
                selected = option.isSelected
                contentDescription = option.contentDescription
            }
            .clickable(role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (option.isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = checkTint,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

private fun iconForTool(tool: AnnotationTool): ImageVector = when (tool) {
    AnnotationTool.PEN -> Icons.Default.Edit
    AnnotationTool.HIGHLIGHTER -> Icons.Default.BorderColor
    AnnotationTool.ERASER -> Icons.Default.AutoFixNormal
    AnnotationTool.LINE -> Icons.Default.HorizontalRule
    AnnotationTool.ARROW -> Icons.Default.NorthEast
    AnnotationTool.RECTANGLE -> Icons.Default.CropSquare
    AnnotationTool.ELLIPSE -> Icons.Default.RadioButtonUnchecked
    AnnotationTool.TEXT -> Icons.Default.TextFields
}
