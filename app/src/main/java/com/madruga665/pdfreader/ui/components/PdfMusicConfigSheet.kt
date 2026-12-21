package com.madruga665.pdfreader.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.madruga665.pdfreader.core.music.MeasureInputMode
import com.madruga665.pdfreader.core.music.MusicConfigDraft
import com.madruga665.pdfreader.core.music.MusicConfigError
import com.madruga665.pdfreader.core.music.MusicConfigField
import com.madruga665.pdfreader.core.music.MusicConfigFormatter
import com.madruga665.pdfreader.core.music.MusicScrollLimits
import com.madruga665.pdfreader.core.music.MusicScrollMode
import com.madruga665.pdfreader.core.music.MusicScrollWarning
import com.madruga665.pdfreader.core.music.PdfMusicConfig
import com.madruga665.pdfreader.core.music.ScrollableDistanceCalculator
import com.madruga665.pdfreader.core.music.TimeSignaturePreset
import com.madruga665.pdfreader.ui.reader.PdfMusicConfigLayoutMetrics
import com.madruga665.pdfreader.ui.reader.ReaderIntent
import com.madruga665.pdfreader.ui.reader.ReaderMusicConfigState
import com.madruga665.pdfreader.ui.theme.NeobrutalismMetrics
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PdfMusicConfigSheet(
    state: ReaderMusicConfigState,
    fileName: String,
    pageCount: Int,
    metrics: PdfMusicConfigLayoutMetrics,
    onIntent: (ReaderIntent) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val draft = state.draft
    val errors = state.fieldErrors
    val update: (MusicConfigDraft) -> Unit = { onIntent(ReaderIntent.UpdateMusicConfigDraft(it)) }

    Dialog(
        onDismissRequest = { onIntent(ReaderIntent.DismissMusicConfig) },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = metrics.horizontalPadding, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            NeobrutalistCard(
                modifier = Modifier
                    .widthIn(max = metrics.maxContentWidth)
                    .fillMaxWidth()
                    .testTag("pdf_music_config_sheet"),
                containerColor = scheme.surface,
                borderColor = scheme.outline,
                shadowColor = scheme.outline
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Configurações do PDF",
                        style = MaterialTheme.typography.headlineSmall,
                        color = scheme.onSurface
                    )
                    Text(
                        text = fileName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface
                    )
                    val distance = (state.preview ?: state.appliedResult)?.scrollableDistancePx
                        ?: state.geometry?.takeIf { it.isMeasured }?.let(ScrollableDistanceCalculator::scrollableDistancePx)
                    Text(
                        text = buildString {
                            append("$pageCount páginas")
                            if (distance != null) append(" · distância ${distance.roundToInt()} px")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant
                    )
                    Text(
                        text = "Modo ativo: ${modeLabel(state.activeMode)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant
                    )
                    HorizontalDivider(thickness = NeobrutalismMetrics.BorderWidthCompact, color = scheme.outline)

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SheetChip(
                            text = "BPM",
                            selected = draft.selectedMode == MusicScrollMode.BPM,
                            tag = "music_mode_bpm",
                            onClick = { update(draft.copy(selectedMode = MusicScrollMode.BPM)) }
                        )
                        SheetChip(
                            text = "Duração",
                            selected = draft.selectedMode == MusicScrollMode.DURATION,
                            tag = "music_mode_duration",
                            onClick = { update(draft.copy(selectedMode = MusicScrollMode.DURATION)) }
                        )
                    }

                    if (draft.selectedMode == MusicScrollMode.DURATION) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MusicField(
                                label = "Minutos",
                                value = draft.durationMinutesText,
                                error = errors[MusicConfigField.DURATION_MINUTES],
                                keyboardType = KeyboardType.Number,
                                modifier = Modifier.weight(1f),
                                onValueChange = { update(draft.copy(durationMinutesText = it)) }
                            )
                            MusicField(
                                label = "Segundos",
                                value = draft.durationSecondsText,
                                error = errors[MusicConfigField.DURATION_SECONDS],
                                keyboardType = KeyboardType.Number,
                                modifier = Modifier.weight(1f),
                                onValueChange = { update(draft.copy(durationSecondsText = it)) }
                            )
                        }
                    } else {
                        MusicField(
                            label = "BPM",
                            value = draft.bpmText,
                            error = errors[MusicConfigField.BPM],
                            keyboardType = KeyboardType.Decimal,
                            modifier = Modifier.fillMaxWidth().testTag("music_bpm_field"),
                            onValueChange = { update(draft.copy(bpmText = it)) }
                        )
                        SheetButton(
                            text = "Tap Tempo",
                            containerColor = scheme.tertiary,
                            contentColor = scheme.onTertiary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = metrics.tapTempoMinHeight)
                                .testTag("music_tap_tempo"),
                            onClick = { onIntent(ReaderIntent.TapTempo) }
                        )
                        Text(
                            text = "Fórmula de compasso",
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.onSurface
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TimeSignaturePreset.entries.forEach { preset ->
                                SheetChip(
                                    text = preset.label,
                                    selected = draft.timeSignatureLabel == preset.label,
                                    onClick = {
                                        update(
                                            draft.copy(
                                                timeSignatureLabel = preset.label,
                                                beatsPerBarText = MusicConfigFormatter.formatNumber(preset.beatsPerBar)
                                            )
                                        )
                                    }
                                )
                            }
                        }
                        MusicField(
                            label = "Tempos por compasso",
                            value = draft.beatsPerBarText,
                            error = errors[MusicConfigField.BEATS_PER_BAR],
                            keyboardType = KeyboardType.Decimal,
                            modifier = Modifier.fillMaxWidth(),
                            onValueChange = { update(draft.copy(beatsPerBarText = it, timeSignatureLabel = null)) }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SheetChip(
                                text = "Total",
                                selected = draft.measureInputMode == MeasureInputMode.TOTAL_BARS,
                                onClick = { update(draft.copy(measureInputMode = MeasureInputMode.TOTAL_BARS)) }
                            )
                            SheetChip(
                                text = "Por página",
                                selected = draft.measureInputMode == MeasureInputMode.BARS_PER_PAGE,
                                onClick = { update(draft.copy(measureInputMode = MeasureInputMode.BARS_PER_PAGE)) }
                            )
                        }
                        if (draft.measureInputMode == MeasureInputMode.TOTAL_BARS) {
                            MusicField(
                                label = "Total de compassos",
                                value = draft.totalBarsText,
                                error = errors[MusicConfigField.TOTAL_BARS],
                                keyboardType = KeyboardType.Number,
                                modifier = Modifier.fillMaxWidth(),
                                onValueChange = { update(draft.copy(totalBarsText = it)) }
                            )
                        } else {
                            MusicField(
                                label = "Compassos por página",
                                value = draft.barsPerPageText,
                                error = errors[MusicConfigField.BARS_PER_PAGE],
                                keyboardType = KeyboardType.Decimal,
                                modifier = Modifier.fillMaxWidth(),
                                onValueChange = { update(draft.copy(barsPerPageText = it)) }
                            )
                        }
                    }

                    HorizontalDivider(thickness = NeobrutalismMetrics.BorderWidthCompact, color = scheme.outline)

                    val preview = state.preview
                    Text(
                        text = if (preview == null) {
                            "Prévia indisponível"
                        } else {
                            buildString {
                                append("Duração ${MusicConfigFormatter.formatDuration(preview.durationSeconds)}")
                                preview.appliedSpeedPxPerSec?.let { append(" · ${MusicConfigFormatter.formatPreviewSpeed(it)}") }
                                if (draft.selectedMode == MusicScrollMode.BPM) {
                                    preview.effectiveTotalBars?.let {
                                        append(" · ${MusicConfigFormatter.formatEffectiveBars(it)} compassos")
                                    }
                                }
                            }
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                        modifier = Modifier.testTag("music_preview_speed")
                    )
                    val warning = preview?.warning?.let(::warningText)
                    if (warning != null) {
                        Text(
                            text = warning,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.error,
                            modifier = Modifier.testTag("music_warning")
                        )
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val saved = state.savedConfig
                        if (saved != null) {
                            SheetButton(
                                text = "Limpar configuração musical",
                                containerColor = scheme.errorContainer,
                                contentColor = scheme.onErrorContainer,
                                modifier = Modifier.testTag("music_clear"),
                                onClick = { onIntent(ReaderIntent.ClearMusicConfig) }
                            )
                        }
                        val reactivateMode = saved?.let { reactivatableMode(it, draft.selectedMode) }
                        if (reactivateMode != null) {
                            SheetButton(
                                text = "Reativar ${modeLabel(reactivateMode)}",
                                containerColor = scheme.secondaryContainer,
                                contentColor = scheme.onSecondaryContainer,
                                modifier = Modifier.testTag("music_reactivate"),
                                onClick = { onIntent(ReaderIntent.ReactivateMusicMode(reactivateMode)) }
                            )
                        }
                        SheetButton(
                            text = "Cancelar",
                            containerColor = scheme.surface,
                            contentColor = scheme.onSurface,
                            onClick = { onIntent(ReaderIntent.DismissMusicConfig) }
                        )
                        SheetButton(
                            text = "Salvar",
                            containerColor = scheme.primaryContainer,
                            contentColor = scheme.onPrimaryContainer,
                            enabled = errors.isEmpty(),
                            modifier = Modifier.testTag("music_save"),
                            onClick = { onIntent(ReaderIntent.SaveMusicConfig) }
                        )
                    }
                }
            }
        }
    }
}

private fun reactivatableMode(config: PdfMusicConfig, selectedMode: MusicScrollMode): MusicScrollMode? {
    if (config.activeMode != MusicScrollMode.MANUAL) return null
    val available = listOfNotNull(
        MusicScrollMode.BPM.takeIf { config.hasBpmParameters },
        MusicScrollMode.DURATION.takeIf { config.hasDurationParameters }
    )
    return selectedMode.takeIf { it in available } ?: available.firstOrNull()
}

private fun modeLabel(mode: MusicScrollMode): String = when (mode) {
    MusicScrollMode.MANUAL -> "Manual"
    MusicScrollMode.BPM -> "BPM"
    MusicScrollMode.DURATION -> "Duração"
}

private fun warningText(warning: MusicScrollWarning): String? = when (warning) {
    MusicScrollWarning.NONE -> null
    MusicScrollWarning.NO_SCROLL_NEEDED -> "O documento cabe inteiro na tela; não há rolagem."
    MusicScrollWarning.CLAMPED_MIN ->
        "Velocidade abaixo do mínimo; limitada a ${MusicScrollLimits.MIN_SPEED_PX_PER_SEC.roundToInt()} px/s."
    MusicScrollWarning.CLAMPED_MAX ->
        "Velocidade acima do máximo; limitada a ${MusicScrollLimits.MAX_SPEED_PX_PER_SEC.roundToInt()} px/s."
}

private fun errorText(error: MusicConfigError): String = when (error) {
    MusicConfigError.REQUIRED -> "Campo obrigatório"
    MusicConfigError.NOT_A_NUMBER -> "Informe um número válido"
    MusicConfigError.OUT_OF_RANGE -> "Valor fora do intervalo permitido"
}

@Composable
private fun MusicField(
    label: String,
    value: String,
    error: MusicConfigError?,
    keyboardType: KeyboardType,
    modifier: Modifier,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(errorText(it)) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier
    )
}

@Composable
private fun SheetChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String? = null
) {
    val scheme = MaterialTheme.colorScheme
    SheetButton(
        text = text,
        containerColor = if (selected) scheme.primaryContainer else scheme.surface,
        contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
        selected = selected,
        modifier = if (tag != null) Modifier.testTag(tag) else Modifier,
        onClick = onClick
    )
}

@Composable
private fun SheetButton(
    text: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean? = null
) {
    val scheme = MaterialTheme.colorScheme
    NeobrutalistButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        containerColor = containerColor,
        contentColor = contentColor,
        borderColor = scheme.outline,
        shadowColor = scheme.outline,
        enabled = enabled,
        selected = selected
    )
}
