package com.madruga665.pdfreader.ui.reader

import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

data class PdfMusicConfigLayoutMetrics(
    val maxContentWidth: Dp,
    val horizontalPadding: Dp,
    val tapTempoMinHeight: Dp
)

object PdfMusicConfigLayoutSpec {

    fun metricsFor(windowWidthSizeClass: WindowWidthSizeClass): PdfMusicConfigLayoutMetrics {
        val isCompact = windowWidthSizeClass == WindowWidthSizeClass.Compact
        return PdfMusicConfigLayoutMetrics(
            maxContentWidth = if (isCompact) Dp.Unspecified else 560.dp,
            horizontalPadding = if (isCompact) 16.dp else 24.dp,
            tapTempoMinHeight = 56.dp
        )
    }
}
