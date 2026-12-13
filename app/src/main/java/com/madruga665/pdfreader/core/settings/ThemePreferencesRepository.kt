package com.madruga665.pdfreader.core.settings

import com.madruga665.pdfreader.core.model.AppThemeMode
import kotlinx.coroutines.flow.Flow

interface ThemePreferencesRepository {
    fun observeThemeMode(): Flow<AppThemeMode>
    suspend fun getThemeModeSnapshot(): AppThemeMode
    suspend fun setThemeMode(mode: AppThemeMode)
}
