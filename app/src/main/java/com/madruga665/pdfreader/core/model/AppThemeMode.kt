package com.madruga665.pdfreader.core.model

import java.util.Locale

enum class AppThemeMode(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    fun resolveDarkTheme(isSystemInDarkTheme: Boolean): Boolean = when (this) {
        SYSTEM -> isSystemInDarkTheme
        LIGHT -> false
        DARK -> true
    }

    companion object {
        val DEFAULT: AppThemeMode = SYSTEM

        fun fromStorageValue(raw: String?): AppThemeMode {
            val normalized = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
            return entries.firstOrNull { it.storageValue == normalized } ?: DEFAULT
        }
    }
}
