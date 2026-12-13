package com.madruga665.pdfreader.core.storage

import com.madruga665.pdfreader.core.model.AppThemeMode
import com.madruga665.pdfreader.core.settings.ThemePreferencesRepository
import kotlinx.coroutines.flow.Flow

class SqliteThemePreferencesRepository(
    private val documentStore: PdfDocumentStore
) : ThemePreferencesRepository {

    override fun observeThemeMode(): Flow<AppThemeMode> =
        documentStore.observeThemeMode()

    override suspend fun getThemeModeSnapshot(): AppThemeMode =
        documentStore.getThemeModeSnapshot()

    override suspend fun setThemeMode(mode: AppThemeMode) {
        documentStore.setThemeMode(mode)
    }
}
