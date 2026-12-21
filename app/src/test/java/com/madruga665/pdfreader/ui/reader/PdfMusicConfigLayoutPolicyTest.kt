package com.madruga665.pdfreader.ui.reader

import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfMusicConfigLayoutPolicyTest {

    @Test
    fun metricsFor_compact_usesFullWidthAnd16DpPadding() {
        val metrics = PdfMusicConfigLayoutSpec.metricsFor(WindowWidthSizeClass.Compact)

        assertEquals(Dp.Unspecified, metrics.maxContentWidth)
        assertEquals(16.dp, metrics.horizontalPadding)
        assertTrue(metrics.tapTempoMinHeight >= 56.dp)
    }

    @Test
    fun metricsFor_medium_uses560DpMaxWidthAnd24DpPadding() {
        val metrics = PdfMusicConfigLayoutSpec.metricsFor(WindowWidthSizeClass.Medium)

        assertEquals(560.dp, metrics.maxContentWidth)
        assertEquals(24.dp, metrics.horizontalPadding)
        assertTrue(metrics.tapTempoMinHeight >= 56.dp)
    }

    @Test
    fun metricsFor_expanded_uses560DpMaxWidthAnd24DpPadding() {
        val metrics = PdfMusicConfigLayoutSpec.metricsFor(WindowWidthSizeClass.Expanded)

        assertEquals(560.dp, metrics.maxContentWidth)
        assertEquals(24.dp, metrics.horizontalPadding)
        assertTrue(metrics.tapTempoMinHeight >= 56.dp)
    }
}
