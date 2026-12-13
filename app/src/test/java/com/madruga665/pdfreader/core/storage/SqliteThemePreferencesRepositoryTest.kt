package com.madruga665.pdfreader.core.storage

import app.cash.turbine.test
import com.madruga665.pdfreader.core.database.JdbcSqliteDriver
import com.madruga665.pdfreader.core.database.PdfReaderDatabaseSchema
import com.madruga665.pdfreader.core.database.SqliteAppDatabase
import com.madruga665.pdfreader.core.model.AppThemeMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SqliteThemePreferencesRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var dbFile: File
    private lateinit var database: SqliteAppDatabase
    private lateinit var store: SqlitePdfDocumentStore
    private lateinit var repository: SqliteThemePreferencesRepository

    @Before
    fun setUp() {
        dbFile = tempFolder.newFile("theme_prefs_test.db")
        database = SqliteAppDatabase(JdbcSqliteDriver(dbFile))
        store = SqlitePdfDocumentStore(database)
        repository = SqliteThemePreferencesRepository(store)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `defaults to SYSTEM when theme_mode key is absent in app_settings`() = runTest {
        assertEquals(AppThemeMode.SYSTEM, repository.getThemeModeSnapshot())
        assertEquals(AppThemeMode.SYSTEM, repository.observeThemeMode().first())
    }

    @Test
    fun `setThemeMode persists LIGHT DARK and SYSTEM and updates observeThemeMode reactively`() = runTest {
        repository.observeThemeMode().test {
            assertEquals(AppThemeMode.SYSTEM, awaitItem())

            repository.setThemeMode(AppThemeMode.LIGHT)
            assertEquals(AppThemeMode.LIGHT, awaitItem())
            assertEquals(AppThemeMode.LIGHT, repository.getThemeModeSnapshot())
            assertEquals("light", store.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))

            repository.setThemeMode(AppThemeMode.DARK)
            assertEquals(AppThemeMode.DARK, awaitItem())
            assertEquals(AppThemeMode.DARK, repository.getThemeModeSnapshot())
            assertEquals("dark", store.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))

            repository.setThemeMode(AppThemeMode.SYSTEM)
            assertEquals(AppThemeMode.SYSTEM, awaitItem())
            assertEquals(AppThemeMode.SYSTEM, repository.getThemeModeSnapshot())
            assertEquals("system", store.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `persisted theme mode survives reopening a new database and repository instance`() = runTest {
        repository.setThemeMode(AppThemeMode.DARK)
        database.close()

        SqliteAppDatabase(JdbcSqliteDriver(dbFile)).use { reopenedDb ->
            val reopenedStore = SqlitePdfDocumentStore(reopenedDb)
            val reopenedRepo = SqliteThemePreferencesRepository(reopenedStore)

            assertEquals(AppThemeMode.DARK, reopenedRepo.getThemeModeSnapshot())
            assertEquals(AppThemeMode.DARK, reopenedRepo.observeThemeMode().first())
        }
    }

    @Test
    fun `empty whitespace or corrupted theme_mode in app_settings falls back safely to SYSTEM`() = runTest {
        store.setAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE, "")
        assertEquals(AppThemeMode.SYSTEM, repository.getThemeModeSnapshot())
        assertEquals(AppThemeMode.SYSTEM, repository.observeThemeMode().first())

        store.setAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE, "   ")
        assertEquals(AppThemeMode.SYSTEM, repository.getThemeModeSnapshot())

        store.setAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE, "corrupted_value")
        assertEquals(AppThemeMode.SYSTEM, repository.getThemeModeSnapshot())
        assertEquals(AppThemeMode.SYSTEM, repository.observeThemeMode().first())
    }

    @Test
    fun `observeThemeMode re-emits immediately when replaceDatabaseSnapshot changes themeMode`() = runTest {
        repository.setThemeMode(AppThemeMode.LIGHT)

        repository.observeThemeMode().test {
            assertEquals(AppThemeMode.LIGHT, awaitItem())

            store.replaceDatabaseSnapshot(
                globalDefaultSpeedPxPerSec = 110.0f,
                documents = emptyList(),
                favoriteFolders = emptyList(),
                nowMillis = 8000L,
                themeMode = AppThemeMode.DARK
            )

            assertEquals(AppThemeMode.DARK, awaitItem())
            assertEquals(AppThemeMode.DARK, repository.getThemeModeSnapshot())

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `replaceDatabaseSnapshot with null themeMode preserves existing preference`() = runTest {
        repository.setThemeMode(AppThemeMode.DARK)

        store.replaceDatabaseSnapshot(
            globalDefaultSpeedPxPerSec = 125.0f,
            documents = emptyList(),
            favoriteFolders = emptyList(),
            nowMillis = 9000L,
            themeMode = null
        )

        assertEquals(AppThemeMode.DARK, repository.getThemeModeSnapshot())
        assertEquals(AppThemeMode.DARK, repository.observeThemeMode().first())
    }
}
