package com.madruga665.pdfreader.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.madruga665.pdfreader.core.annotations.AnnotationPalette
import com.madruga665.pdfreader.core.annotations.PdfAnnotation
import com.madruga665.pdfreader.ui.theme.NeobrutalismMetrics
import com.madruga665.pdfreader.ui.theme.NeobrutalismTheme
import kotlin.math.roundToInt

data class TextNoteValidationResult(
    val sanitizedText: String?,
    val canSave: Boolean,
    val helperMessage: String?
)

/**
 * Pure validation policy ensuring empty or whitespace-only notes can never be saved (RF-11, CA-08).
 */
object TextNoteEditorValidation {
    fun validate(rawText: String, isEditingExisting: Boolean): TextNoteValidationResult {
        val sanitized = PdfAnnotation.TextNote.sanitizeTextOrNull(rawText)
        if (sanitized == null) {
            val message = if (isEditingExisting) {
                "Para remover esta nota, toque em Excluir ou digite um texto."
            } else {
                "Digite um texto antes de salvar a nota."
            }
            return TextNoteValidationResult(
                sanitizedText = null,
                canSave = false,
                helperMessage = message
            )
        }
        return TextNoteValidationResult(
            sanitizedText = sanitized,
            canSave = true,
            helperMessage = null
        )
    }
}

/**
 * Pure copy formatter for [ClearPageConfirmationDialog] (RF-14, RN-13).
 */
object ClearPageDialogCopy {
    fun formatMessage(pageNumber: Int, annotationCount: Int): String {
        val safeCount = annotationCount.coerceAtLeast(1)
        val countLabel = if (safeCount == 1) "1 anotação" else "$safeCount anotações"
        return "Remover $countLabel da página $pageNumber? As anotações das demais páginas serão preservadas " +
            "e você ainda poderá reverter esta ação usando Desfazer nesta sessão."
    }
}

internal fun buildTextNoteDraftKey(
    existingAnnotationId: String?,
    pageIndex: Int,
    positionX: Float,
    positionY: Float
): String = if (!existingAnnotationId.isNullOrBlank()) {
    "edit:$existingAnnotationId"
} else {
    "new:$pageIndex:$positionX:$positionY"
}

/**
 * Standalone Neo-Brutalism dialog for creating or editing a [PdfAnnotation.TextNote]
 * with color selection, font-size selection, empty-text rejection, and delete support (RF-11, RF-12, CA-08).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TextNoteEditorDialog(
    initialText: String,
    initialColorArgb: Int,
    initialFontSizeRatio: Float,
    isEditingExisting: Boolean,
    onConfirm: (text: String, colorArgb: Int, fontSizeRatio: Float) -> Unit,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    noteKey: String = ""
) {
    val colors = NeobrutalismTheme.colors
    var textValue by rememberSaveable(noteKey, initialText, isEditingExisting) {
        mutableStateOf(initialText)
    }
    var selectedColorArgb by rememberSaveable(noteKey, initialColorArgb, isEditingExisting) {
        mutableIntStateOf(initialColorArgb)
    }
    var selectedFontSizeRatio by rememberSaveable(noteKey, initialFontSizeRatio, isEditingExisting) {
        mutableFloatStateOf(initialFontSizeRatio)
    }
    var hasUserEdited by rememberSaveable(noteKey, initialText, isEditingExisting) {
        mutableStateOf(false)
    }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val validation = remember(textValue, isEditingExisting) {
        TextNoteEditorValidation.validate(textValue, isEditingExisting)
    }
    val inputShape = RoundedCornerShape(NeobrutalismMetrics.CornerRadiusMedium)
    val chipShape = RoundedCornerShape(NeobrutalismMetrics.CornerRadiusSmall)
    val closestFontIndex = remember(selectedFontSizeRatio) {
        AnnotationToolbarStatePolicy.findClosestRatioIndex(
            AnnotationPalette.TEXT_FONT_SIZE_PRESETS.map { it.ratio },
            selectedFontSizeRatio
        )
    }

    NeobrutalistDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("text_note_editor_dialog"),
        icon = {
            NeobrutalistIconBox(
                icon = Icons.Default.TextFields,
                containerColor = colors.accentYellow,
                boxSize = 40.dp,
                iconSize = 22.dp,
                shape = RoundedCornerShape(10.dp)
            )
        },
        title = if (isEditingExisting) "Editar nota de texto" else "Nova nota de texto",
        actions = {
            if (isEditingExisting && onDelete != null) {
                NeobrutalistButton(
                    onClick = onDelete,
                    containerColor = colors.accentRed,
                    contentColor = colors.onAccent,
                    borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                    shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("text_note_delete_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Excluir",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            NeobrutalistButton(
                text = "Cancelar",
                onClick = onDismiss,
                containerColor = colors.surface,
                contentColor = colors.onSurface,
                borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.testTag("text_note_cancel_button")
            )

            NeobrutalistButton(
                text = "Salvar",
                onClick = {
                    val sanitized = validation.sanitizedText
                    if (sanitized != null) {
                        onConfirm(sanitized, selectedColorArgb, selectedFontSizeRatio)
                    } else {
                        hasUserEdited = true
                    }
                },
                enabled = validation.canSave,
                containerColor = colors.accentYellow,
                contentColor = colors.onAccent,
                borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                modifier = Modifier.testTag("text_note_save_button")
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Paper-backed input surface guarantees every PDF ink color (including Ink Black)
            // stays legible in both Light and Catppuccin Mocha Dark themes.
            val noteTextColor = Color(selectedColorArgb)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp, max = 180.dp)
                    .background(Color.White, inputShape)
                    .border(NeobrutalismMetrics.BorderWidthCompact, colors.border, inputShape)
                    .padding(12.dp)
            ) {
                BasicTextField(
                    value = textValue,
                    onValueChange = { updated ->
                        textValue = updated
                        hasUserEdited = true
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = noteTextColor),
                    cursorBrush = SolidColor(noteTextColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .testTag("text_note_input"),
                    decorationBox = { innerTextField ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (textValue.isEmpty()) {
                                Text(
                                    text = "Digite sua anotação...",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = Color(0xFF6B7280)
                                )
                            }
                            innerTextField()
                        }
                    }
                )
            }

            if (!validation.canSave && (hasUserEdited || isEditingExisting) && validation.helperMessage != null) {
                Text(
                    text = validation.helperMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.errorText,
                    modifier = Modifier.testTag("text_note_validation_message")
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Cor do texto",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurface
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AnnotationPalette.COLORS.forEach { namedColor ->
                        val isSelected = namedColor.argb == selectedColorArgb
                        AnnotationColorSwatch(
                            option = AnnotationColorOption(
                                label = namedColor.label,
                                argb = namedColor.argb,
                                contentDescription = if (isSelected) {
                                    "Cor ${namedColor.label} selecionada"
                                } else {
                                    "Selecionar cor ${namedColor.label}"
                                },
                                isSelected = isSelected
                            ),
                            onClick = { selectedColorArgb = namedColor.argb }
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Tamanho da fonte",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AnnotationPalette.TEXT_FONT_SIZE_PRESETS.forEachIndexed { index, preset ->
                        val isSelected = index == closestFontIndex
                        NeobrutalistButton(
                            onClick = { selectedFontSizeRatio = preset.ratio },
                            modifier = Modifier
                                .weight(1f)
                                .semantics {
                                    contentDescription = if (isSelected) {
                                        "Tamanho ${preset.label} selecionado"
                                    } else {
                                        "Selecionar tamanho ${preset.label}"
                                    }
                                },
                            containerColor = if (isSelected) colors.accentPurple else colors.background,
                            contentColor = if (isSelected) colors.onAccent else colors.onSurface,
                            borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                            shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
                            shape = chipShape,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            selected = isSelected
                        ) {
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Explicit destructive confirmation dialog before clearing all annotations on the current page
 * (RF-14, RN-13, CA-09). Highlighted with [NeobrutalismTheme.colors.accentRed].
 */
@Composable
fun ClearPageConfirmationDialog(
    pageNumber: Int,
    annotationCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = NeobrutalismTheme.colors
    val message = remember(pageNumber, annotationCount) {
        ClearPageDialogCopy.formatMessage(pageNumber, annotationCount)
    }

    NeobrutalistDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("clear_page_confirmation_dialog"),
        icon = {
            NeobrutalistIconBox(
                icon = Icons.Default.DeleteSweep,
                containerColor = colors.accentRed,
                boxSize = 40.dp,
                iconSize = 22.dp,
                shape = RoundedCornerShape(10.dp)
            )
        },
        title = "Limpar página $pageNumber?",
        actions = {
            NeobrutalistButton(
                text = "Cancelar",
                onClick = onDismiss,
                containerColor = colors.surface,
                contentColor = colors.onSurface,
                borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.testTag("clear_page_cancel_button")
            )
            NeobrutalistButton(
                text = "Limpar página",
                onClick = onConfirm,
                containerColor = colors.accentRed,
                contentColor = colors.onAccent,
                borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                modifier = Modifier.testTag("clear_page_confirm_button")
            )
        }
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface
        )
    }
}

/**
 * Non-dismissible Neo-Brutalism progress dialog displayed while generating an offline annotated
 * `.pdf` copy in background I/O (RF-17, CA-13, RNF-02, RNF-05).
 */
@Composable
fun AnnotatedPdfExportProgressDialog(
    progressFraction: Float,
    modifier: Modifier = Modifier
) {
    val colors = NeobrutalismTheme.colors
    val clampedProgress = progressFraction.coerceIn(0f, 1f)
    val percent = (clampedProgress * 100f).roundToInt()

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            NeobrutalistCard(
                modifier = modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .testTag("annotated_pdf_export_progress_dialog"),
                containerColor = colors.surface,
                borderColor = colors.border,
                shadowColor = colors.shadow,
                borderWidth = NeobrutalismMetrics.BorderWidth,
                shadowOffset = NeobrutalismMetrics.ShadowOffset,
                shape = RoundedCornerShape(NeobrutalismMetrics.CornerRadiusLarge)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        NeobrutalistIconBox(
                            icon = Icons.Default.PictureAsPdf,
                            containerColor = colors.accentBlue,
                            boxSize = 40.dp,
                            iconSize = 22.dp,
                            shape = RoundedCornerShape(10.dp)
                        )
                        Text(
                            text = "Exportando PDF anotado",
                            style = MaterialTheme.typography.headlineSmall,
                            color = colors.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(
                        thickness = NeobrutalismMetrics.BorderWidthCompact,
                        color = colors.border
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "Gerando uma nova cópia .pdf localmente sem alterar o arquivo original...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.subtext
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    NeobrutalistProgressBar(
                        progress = clampedProgress,
                        fillColor = colors.accentGreen,
                        modifier = Modifier.testTag("annotated_pdf_export_progress_bar")
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        NeobrutalistBadge(
                            text = "$percent%",
                            containerColor = colors.background,
                            contentColor = colors.onSurface,
                            borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                            shadowOffset = 0.dp
                        )
                    }
                }
            }
        }
    }
}
