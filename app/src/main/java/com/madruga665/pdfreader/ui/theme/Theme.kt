package com.madruga665.pdfreader.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.madruga665.pdfreader.core.model.AppThemeMode

val LocalNeobrutalismColors = staticCompositionLocalOf { LightNeobrutalismColors }

object NeobrutalismTheme {
    val colors: NeobrutalismColors
        @Composable
        @ReadOnlyComposable
        get() = LocalNeobrutalismColors.current

    val typography: Typography
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.typography
}

private fun NeobrutalismColors.toMaterialColorScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = if (isDark) accentYellow else accentPurple,
        onPrimary = onAccent,
        primaryContainer = accentYellow,
        onPrimaryContainer = onAccent,
        secondary = accentPurple,
        onSecondary = onAccent,
        secondaryContainer = accentBlue,
        onSecondaryContainer = onAccent,
        tertiary = accentOrange,
        onTertiary = onAccent,
        tertiaryContainer = accentGreen,
        onTertiaryContainer = onAccent,
        background = background,
        onBackground = onSurface,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = progressTrack,
        onSurfaceVariant = subtext,
        outline = border,
        outlineVariant = border,
        error = errorText,
        onError = onAccent,
        errorContainer = accentRed,
        onErrorContainer = onAccent
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

internal data class SystemBarColors(
    val decorBackgroundColor: Color,
    val statusBarColor: Color,
    val navigationBarColor: Color,
    val isLightStatusBars: Boolean,
    val isLightNavigationBars: Boolean
)

internal fun resolveNeobrutalismColors(
    themeMode: AppThemeMode,
    isSystemInDarkTheme: Boolean
): NeobrutalismColors = resolveNeobrutalismColors(
    darkTheme = themeMode.resolveDarkTheme(isSystemInDarkTheme)
)

internal fun resolveNeobrutalismColors(
    darkTheme: Boolean
): NeobrutalismColors = if (darkTheme) {
    MochaDarkNeobrutalismColors
} else {
    LightNeobrutalismColors
}

internal fun resolveSystemBarColors(
    colors: NeobrutalismColors,
    sdkInt: Int = Build.VERSION.SDK_INT
): SystemBarColors = SystemBarColors(
    decorBackgroundColor = colors.background,
    statusBarColor = colors.surface,
    navigationBarColor = if (!colors.isDark && sdkInt < Build.VERSION_CODES.O_MR1) {
        colors.border
    } else {
        colors.background
    },
    isLightStatusBars = !colors.isDark,
    isLightNavigationBars = !colors.isDark
)

@Composable
fun PdfReaderTheme(
    themeMode: AppThemeMode,
    content: @Composable () -> Unit
) {
    PdfReaderTheme(
        darkTheme = themeMode.resolveDarkTheme(isSystemInDarkTheme()),
        content = content
    )
}

@Composable
fun PdfReaderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val neoColors = resolveNeobrutalismColors(darkTheme = darkTheme)
    val colorScheme = neoColors.toMaterialColorScheme()

    val view = LocalView.current
    if (!view.isInEditMode) {
        val systemBarColors = resolveSystemBarColors(neoColors)
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            window.decorView.setBackgroundColor(systemBarColors.decorBackgroundColor.toArgb())
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                @Suppress("DEPRECATION")
                window.statusBarColor = systemBarColors.statusBarColor.toArgb()
                @Suppress("DEPRECATION")
                window.navigationBarColor = systemBarColors.navigationBarColor.toArgb()
            }
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = systemBarColors.isLightStatusBars
            insetsController.isAppearanceLightNavigationBars = systemBarColors.isLightNavigationBars
        }
    }

    CompositionLocalProvider(LocalNeobrutalismColors provides neoColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = NeobrutalismTypography,
            content = content
        )
    }
}
