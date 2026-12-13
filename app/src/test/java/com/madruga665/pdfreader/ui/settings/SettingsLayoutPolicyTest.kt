package com.madruga665.pdfreader.ui.settings

import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.madruga665.pdfreader.core.model.AppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsLayoutPolicyTest {

    @Test
    fun sections_returnsAppearanceBeforeDataAndBackup() {
        assertEquals(
            listOf(
                SettingsSection.APPEARANCE,
                SettingsSection.DATA_AND_BACKUP
            ),
            SettingsLayoutPolicy.sections
        )
    }

    @Test
    fun themeOptions_exposesAllThreeCanonicalModesWithLabelsAndDescriptions() {
        val options = SettingsLayoutPolicy.themeOptions

        assertEquals(3, options.size)
        assertEquals(
            listOf(AppThemeMode.SYSTEM, AppThemeMode.LIGHT, AppThemeMode.DARK),
            options.map { it.mode }
        )
        assertEquals(AppThemeMode.entries.toSet(), options.map { it.mode }.toSet())

        assertEquals("Seguir o sistema", options[0].title)
        assertEquals("Acompanha automaticamente o tema do Android", options[0].description)

        assertEquals("Claro", options[1].title)
        assertEquals("Tema Neo-Brutalism claro", options[1].description)

        assertEquals("Escuro", options[2].title)
        assertEquals("Tema Catppuccin Mocha escuro", options[2].description)
    }

    @Test
    fun titleFor_returnsCanonicalDisplayLabelsForAllThemeModes() {
        assertEquals("Seguir o sistema", SettingsLayoutPolicy.titleFor(AppThemeMode.SYSTEM))
        assertEquals("Claro", SettingsLayoutPolicy.titleFor(AppThemeMode.LIGHT))
        assertEquals("Escuro", SettingsLayoutPolicy.titleFor(AppThemeMode.DARK))
    }

    @Test
    fun metricsFor_compact_usesVerticalThemeStackAndFullWidth() {
        val metrics = SettingsLayoutPolicy.metricsFor(WindowWidthSizeClass.Compact)

        assertEquals(16.dp, metrics.horizontalPadding)
        assertEquals(Dp.Unspecified, metrics.maxContentWidth)
        assertFalse(metrics.useHorizontalThemeOptions)
        assertTrue(metrics.topPadding > 0.dp)
        assertTrue(metrics.bottomPadding >= 24.dp)
        assertTrue(metrics.sectionSpacing > 0.dp)
        assertTrue(metrics.itemSpacing > 0.dp)
    }

    @Test
    fun metricsFor_medium_usesHorizontalThemeRowAndMaxContentWidth720Dp() {
        val metrics = SettingsLayoutPolicy.metricsFor(WindowWidthSizeClass.Medium)

        assertEquals(24.dp, metrics.horizontalPadding)
        assertEquals(720.dp, metrics.maxContentWidth)
        assertTrue(metrics.useHorizontalThemeOptions)
        assertTrue(metrics.topPadding > 0.dp)
        assertTrue(metrics.bottomPadding >= 24.dp)
        assertTrue(metrics.sectionSpacing > 0.dp)
        assertTrue(metrics.itemSpacing > 0.dp)
    }

    @Test
    fun metricsFor_expanded_usesHorizontalThemeRowAndMaxContentWidth720Dp() {
        val metrics = SettingsLayoutPolicy.metricsFor(WindowWidthSizeClass.Expanded)

        assertEquals(24.dp, metrics.horizontalPadding)
        assertEquals(720.dp, metrics.maxContentWidth)
        assertTrue(metrics.useHorizontalThemeOptions)
        assertTrue(metrics.topPadding > 0.dp)
        assertTrue(metrics.bottomPadding >= 24.dp)
        assertTrue(metrics.sectionSpacing > 0.dp)
        assertTrue(metrics.itemSpacing > 0.dp)
    }
}
