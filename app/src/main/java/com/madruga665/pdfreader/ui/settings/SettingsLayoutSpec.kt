package com.madruga665.pdfreader.ui.settings

import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.madruga665.pdfreader.core.model.AppThemeMode

enum class SettingsSection {
    APPEARANCE,
    DATA_AND_BACKUP
}

data class SettingsThemeOption(
    val mode: AppThemeMode,
    val title: String,
    val description: String
)

data class SettingsLayoutMetrics(
    val horizontalPadding: Dp,
    val topPadding: Dp,
    val bottomPadding: Dp,
    val sectionSpacing: Dp,
    val itemSpacing: Dp,
    val maxContentWidth: Dp,
    val useHorizontalThemeOptions: Boolean
)

object SettingsLayoutPolicy {

    val sections: List<SettingsSection> = listOf(
        SettingsSection.APPEARANCE,
        SettingsSection.DATA_AND_BACKUP
    )

    val themeOptions: List<SettingsThemeOption> = listOf(
        SettingsThemeOption(
            mode = AppThemeMode.SYSTEM,
            title = "Seguir o sistema",
            description = "Acompanha automaticamente o tema do Android"
        ),
        SettingsThemeOption(
            mode = AppThemeMode.LIGHT,
            title = "Claro",
            description = "Tema Neo-Brutalism claro"
        ),
        SettingsThemeOption(
            mode = AppThemeMode.DARK,
            title = "Escuro",
            description = "Tema Catppuccin Mocha escuro"
        )
    )

    fun metricsFor(windowWidthSizeClass: WindowWidthSizeClass): SettingsLayoutMetrics {
        val isCompact = windowWidthSizeClass == WindowWidthSizeClass.Compact
        return SettingsLayoutMetrics(
            horizontalPadding = if (isCompact) 16.dp else 24.dp,
            topPadding = 16.dp,
            bottomPadding = 32.dp,
            sectionSpacing = if (isCompact) 20.dp else 24.dp,
            itemSpacing = if (isCompact) 10.dp else 12.dp,
            maxContentWidth = if (isCompact) Dp.Unspecified else 720.dp,
            useHorizontalThemeOptions = !isCompact
        )
    }

    fun titleFor(mode: AppThemeMode): String =
        themeOptions.first { it.mode == mode }.title
}
