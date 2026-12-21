package com.madruga665.pdfreader.core.storage

import app.cash.turbine.test
import com.madruga665.pdfreader.core.database.JdbcSqliteDriver
import com.madruga665.pdfreader.core.database.PdfReaderDatabaseSchema
import com.madruga665.pdfreader.core.database.SqliteAppDatabase
import com.madruga665.pdfreader.core.database.SqliteConnection
import com.madruga665.pdfreader.core.database.SqliteCursor
import com.madruga665.pdfreader.core.database.SqliteDriver
import com.madruga665.pdfreader.core.model.AppThemeMode
import com.madruga665.pdfreader.core.model.FavoriteFolder
import com.madruga665.pdfreader.core.model.PdfDocumentRecord
import com.madruga665.pdfreader.core.model.ReadingSession
import com.madruga665.pdfreader.core.model.SpeedPreset
import com.madruga665.pdfreader.core.music.MusicScrollMode
import com.madruga665.pdfreader.core.music.PdfMusicConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

class SqlitePdfDocumentStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: SqliteAppDatabase
    private lateinit var store: SqlitePdfDocumentStore

    @Before
    fun setUp() {
        val dbFile = tempFolder.newFile("pdf_store_test.db")
        database = SqliteAppDatabase(JdbcSqliteDriver(dbFile))
        store = SqlitePdfDocumentStore(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `registerOrOpenDocument creates unique UUID and reuses same id on reopen`() = runTest {
        val uri = "content://docs/book.pdf"
        val first = store.registerOrOpenDocument(uri = uri, fileName = "book.pdf", pageCount = 20, nowMillis = 1000L)

        // Valid UUID v4
        assertNotNull(UUID.fromString(first.id))
        assertEquals(uri, first.documentUri)
        assertEquals("book.pdf", first.fileName)
        assertEquals(20, first.pageCount)
        assertTrue(first.isAvailable)
        assertTrue(first.isInRecents)

        val second = store.registerOrOpenDocument(uri = uri, fileName = "book.pdf", pageCount = 20, nowMillis = 2000L)
        assertEquals(first.id, second.id)
        assertEquals(2000L, second.lastAccessedAt)

        val allDocs = store.observeAllDocuments().first()
        assertEquals(1, allDocs.size)
    }

    @Test
    fun `updateReadingProgress preserves customDefaultSpeedPxPerSec and clamps values per RN-02`() = runTest {
        val uri = "content://docs/study.pdf"
        val created = store.registerOrOpenDocument(uri = uri, fileName = "study.pdf", pageCount = 10, nowMillis = 1000L)

        store.saveCustomDocumentSpeed(uri, 165.0f)

        // Update reading progress with out-of-range values -> must clamp and NOT erase customDefaultSpeedPxPerSec
        store.updateReadingProgress(
            documentId = created.id,
            currentPageIndex = 99,
            normalizedScrollRatio = 2.5f,
            zoomScale = 9.0f,
            preferredSpeedPxPerSec = 999.0f,
            nowMillis = 5000L
        )

        val reloaded = store.getById(created.id)
        assertNotNull(reloaded)
        assertEquals(9, reloaded!!.currentPageIndex) // pageCount - 1
        assertEquals(1.0f, reloaded.normalizedScrollRatio, 0.001f)
        assertEquals(4.0f, reloaded.zoomScale, 0.001f)
        assertEquals(500.0f, reloaded.preferredSpeedPxPerSec, 0.001f)
        assertEquals(165.0f, reloaded.customDefaultSpeedPxPerSec ?: 0f, 0.001f)

        // Also verify saveSession(session) with customDefaultSpeedPxPerSec = null does NOT erase saved custom speed
        store.saveSession(
            ReadingSession(
                documentId = created.id,
                documentUri = uri,
                currentPageIndex = 4,
                normalizedScrollRatio = 0.4f,
                zoomScale = 1.5f,
                preferredSpeedPxPerSec = 140.0f,
                customDefaultSpeedPxPerSec = null,
                lastReadTimestamp = 6000L,
                fileName = "study.pdf"
            )
        )
        val afterSaveSession = store.getById(created.id)!!
        assertEquals(4, afterSaveSession.currentPageIndex)
        assertEquals(1.5f, afterSaveSession.zoomScale, 0.001f)
        assertEquals(165.0f, afterSaveSession.customDefaultSpeedPxPerSec ?: 0f, 0.001f)
    }

    @Test
    fun `clearCustomDocumentSpeed resets only targeted document custom speed`() = runTest {
        val docA = store.registerOrOpenDocument("content://docs/a.pdf", "same.pdf", 5, 1000L)
        val docB = store.registerOrOpenDocument("content://docs/b.pdf", "same.pdf", 5, 1000L)

        store.saveCustomDocumentSpeed(docA.documentUri, 150.0f)
        store.saveCustomDocumentSpeed(docB.documentUri, 200.0f)

        store.clearCustomDocumentSpeed(docA.documentUri)

        assertNull(store.getCustomDocumentSpeed(docA.documentUri).first())
        assertEquals(200.0f, store.getCustomDocumentSpeed(docB.documentUri).first() ?: 0f, 0.001f)
    }

    @Test
    fun `globalDefaultSpeed defaults to 90 and clamps to 10-500`() = runTest {
        assertEquals(SpeedPreset.MEDIUM.speedPxPerSec, store.getGlobalDefaultSpeed().first(), 0.001f)

        store.setGlobalDefaultSpeed(145.0f)
        assertEquals(145.0f, store.getGlobalDefaultSpeed().first(), 0.001f)

        store.setGlobalDefaultSpeed(2.0f)
        assertEquals(10.0f, store.getGlobalDefaultSpeed().first(), 0.001f)

        store.setGlobalDefaultSpeed(800.0f)
        assertEquals(500.0f, store.getGlobalDefaultSpeed().first(), 0.001f)
    }

    @Test
    fun `removeFromRecents deletes unavailable document and hides available document`() = runTest {
        val availableDoc = store.registerOrOpenDocument("content://docs/avail.pdf", "avail.pdf", 5, 1000L)
        val unavailableDoc = store.registerOrOpenDocument("content://docs/missing.pdf", "missing.pdf", 5, 2000L)
        store.setDocumentAvailability(unavailableDoc.documentUri, false)

        store.removeFromRecents(availableDoc.documentUri, deleteIfUnavailable = true)
        store.removeFromRecents(unavailableDoc.documentUri, deleteIfUnavailable = true)

        assertTrue(store.observeRecents().first().isEmpty())
        // Available doc keeps its stable id and settings with is_in_recents = 0
        val kept = store.getById(availableDoc.id)
        assertNotNull(kept)
        assertFalse(kept!!.isInRecents)
        // Unavailable doc is permanently deleted (RF-08)
        assertNull(store.getById(unavailableDoc.id))
    }

    @Test
    fun `relinkDocument preserves id and custom speed, adjusts page, and supports conflict consolidation`() = runTest {
        val target = store.registerOrOpenDocument("content://docs/old.pdf", "old.pdf", 10, 1000L)
        store.saveCustomDocumentSpeed(target.documentUri, 160.0f)
        store.updateReadingProgress(target.id, 5, 0.5f, 1.8f, 160.0f, 2000L)
        store.setDocumentAvailability(target.documentUri, false)

        val conflicting = store.registerOrOpenDocument("content://docs/new.pdf", "new.pdf", 3, 3000L)

        // Without consolidation -> fails due to URI conflict
        val conflictAttempt = store.relinkDocument(
            targetDocumentId = target.id,
            newUri = conflicting.documentUri,
            newFileName = "new.pdf",
            newPageCount = 3,
            consolidateConflictingDocumentId = null,
            nowMillis = 4000L
        )
        assertTrue(conflictAttempt.isFailure)

        // With explicit consolidation -> removes conflicting row, updates target keeping same id & settings
        val consolidated = store.relinkDocument(
            targetDocumentId = target.id,
            newUri = conflicting.documentUri,
            newFileName = "new.pdf",
            newPageCount = 3,
            consolidateConflictingDocumentId = conflicting.id,
            nowMillis = 4000L
        ).getOrThrow()

        assertEquals(target.id, consolidated.id)
        assertEquals(conflicting.documentUri, consolidated.documentUri)
        assertEquals("new.pdf", consolidated.fileName)
        assertEquals(3, consolidated.pageCount)
        assertEquals(2, consolidated.currentPageIndex) // min(5, 3 - 1)
        assertEquals(160.0f, consolidated.customDefaultSpeedPxPerSec ?: 0f, 0.001f)
        assertEquals(1.8f, consolidated.zoomScale, 0.001f)
        assertTrue(consolidated.isAvailable)
        assertTrue(consolidated.isInRecents)
        assertNull(store.getById(conflicting.id))
    }

    @Test
    fun `replaceDatabaseSnapshot ensures datastore_migration_completed is set to 1`() = runTest {
        val doc = PdfDocumentRecord.createSanitized(
            id = "11111111-1111-4111-8111-111111111111",
            documentUri = "content://backup/doc.pdf",
            fileName = "doc.pdf",
            pageCount = 12,
            currentPageIndex = 3,
            customDefaultSpeedPxPerSec = 175.0f,
            lastAccessedAt = 9000L
        )
        val folder = FavoriteFolder(
            treeUri = "content://tree/books",
            displayName = "Books",
            pathSummary = "primary:Books",
            pinnedTimestamp = 8000L,
            cachedFileCount = 4
        )

        store.replaceDatabaseSnapshot(
            globalDefaultSpeedPxPerSec = 130.0f,
            documents = listOf(doc),
            favoriteFolders = listOf(folder),
            nowMillis = 10_000L
        )

        assertTrue(store.isDataStoreMigrationCompleted())
        assertEquals(130.0f, store.getGlobalDefaultSpeed().first(), 0.001f)
        assertEquals(listOf(doc.id), store.observeAllDocuments().first().map { it.id })
        assertEquals(listOf(folder.treeUri), store.getFavoriteFoldersSnapshot().map { it.treeUri })

        val migrationFlag = store.getAppSetting(PdfReaderDatabaseSchema.SETTING_DATASTORE_MIGRATION_COMPLETED)
        assertEquals(PdfReaderDatabaseSchema.MIGRATION_COMPLETED_VALUE, migrationFlag)
    }

    @Test
    fun `findCustomSpeedByFileName always returns null per RN-01`() = runTest {
        val doc = store.registerOrOpenDocument("content://docs/a.pdf", "shared.pdf", 10, 1000L)
        store.saveCustomDocumentSpeed(doc.documentUri, 190.0f)

        assertNull(store.findCustomSpeedByFileName("shared.pdf"))
        assertNotEquals("", doc.id)
    }

    @Test
    fun `clearCustomDocumentSpeed resets preferredSpeedPxPerSec to global default speed in SQLite`() = runTest {
        store.setGlobalDefaultSpeed(115.0f)
        val uri = "content://docs/reset_speed.pdf"
        store.registerOrOpenDocument(uri, "reset_speed.pdf", 10, 1000L)
        store.saveCustomDocumentSpeed(uri, 190.0f)

        assertEquals(190.0f, store.getByUri(uri)!!.preferredSpeedPxPerSec, 0.001f)
        assertEquals(190.0f, store.getByUri(uri)!!.customDefaultSpeedPxPerSec ?: 0f, 0.001f)

        store.clearCustomDocumentSpeed(uri)

        val afterClear = store.getByUri(uri)!!
        assertNull(afterClear.customDefaultSpeedPxPerSec)
        assertEquals(115.0f, afterClear.preferredSpeedPxPerSec, 0.001f)

        val reopened = store.registerOrOpenDocument(uri, "reset_speed.pdf", 10, 2000L)
        assertNull(reopened.customDefaultSpeedPxPerSec)
        assertEquals(115.0f, reopened.preferredSpeedPxPerSec, 0.001f)
    }

    @Test
    fun `replaceDatabaseSnapshot preserves original id when newer duplicate documentUri has same id`() = runTest {
        val originalId = "11111111-1111-4111-8111-111111111111"
        val older = PdfDocumentRecord.createSanitized(
            id = originalId,
            documentUri = "content://docs/dup.pdf",
            fileName = "dup.pdf",
            pageCount = 10,
            currentPageIndex = 1,
            lastAccessedAt = 1000L
        )
        val newer = PdfDocumentRecord.createSanitized(
            id = originalId,
            documentUri = "content://docs/dup.pdf",
            fileName = "dup.pdf",
            pageCount = 10,
            currentPageIndex = 7,
            lastAccessedAt = 5000L
        )

        store.replaceDatabaseSnapshot(
            globalDefaultSpeedPxPerSec = 90.0f,
            documents = listOf(older, newer),
            favoriteFolders = emptyList(),
            nowMillis = 6000L
        )

        val stored = store.getAllDocumentsSnapshot()
        assertEquals(1, stored.size)
        assertEquals(originalId, stored[0].id)
        assertEquals(7, stored[0].currentPageIndex)
    }

    @Test
    fun `awaitReady suspends queries until legacy migration completes without deadlock`() = runTest {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val gatedDbFile = tempFolder.newFile("gated_migration.db")
        val gatedDb = SqliteAppDatabase(JdbcSqliteDriver(gatedDbFile))
        try {
            val gatedStore = SqlitePdfDocumentStore(
                database = gatedDb,
                awaitReady = { gate.await() }
            )
            val legacyReader = object : LegacyDataStoreReader {
                override suspend fun readSnapshot(): LegacyMigrationSnapshot = LegacyMigrationSnapshot(
                    hasAnyLegacyData = true,
                    globalDefaultSpeedPxPerSec = 135.0f,
                    sessions = listOf(
                        ReadingSession(
                            documentUri = "content://legacy/doc.pdf",
                            currentPageIndex = 3,
                            normalizedScrollRatio = 0.3f,
                            zoomScale = 1.25f,
                            preferredSpeedPxPerSec = 135.0f,
                            customDefaultSpeedPxPerSec = 170.0f,
                            lastReadTimestamp = 5000L,
                            fileName = "legacy.pdf"
                        )
                    ),
                    recents = listOf(
                        com.madruga665.pdfreader.core.model.RecentDocument(
                            uri = "content://legacy/doc.pdf",
                            fileName = "legacy.pdf",
                            pageCount = 10,
                            lastReadPageIndex = 3,
                            progressRatio = 0.3f,
                            lastAccessedTimestamp = 5000L
                        )
                    ),
                    favoriteFolders = emptyList()
                )
            }

            val queryDeferred = async {
                gatedStore.getAllDocumentsSnapshot()
            }
            val recentsDeferred = async {
                gatedStore.observeRecents().first()
            }
            kotlinx.coroutines.yield()
            assertFalse(queryDeferred.isCompleted)
            assertFalse(recentsDeferred.isCompleted)

            // Migration must run while gate is still incomplete (no deadlock!)
            try {
                LegacyDataStoreMigrator(legacyReader, gatedStore).migrateIfNeeded()
            } finally {
                gate.complete(Unit)
            }

            val docs = queryDeferred.await()
            val recents = recentsDeferred.await()
            assertEquals(1, docs.size)
            assertEquals("content://legacy/doc.pdf", docs[0].documentUri)
            assertEquals(170.0f, docs[0].customDefaultSpeedPxPerSec ?: 0f, 0.001f)
            assertEquals(1, recents.size)
            assertEquals("content://legacy/doc.pdf", recents[0].documentUri)
        } finally {
            gatedDb.close()
        }
    }

    @Test
    fun `upserts favorite folders and app settings cleanly without SQLite 3_24 ON CONFLICT syntax`() = runTest {
        val executedSql = mutableListOf<String>()
        val dbFile = tempFolder.newFile("compat_store.db")
        val recordingDriver = SqlRecordingDriver(JdbcSqliteDriver(dbFile), executedSql)
        SqliteAppDatabase(recordingDriver).use { compatDb ->
            val compatStore = SqlitePdfDocumentStore(compatDb)

            val folderV1 = FavoriteFolder(
                treeUri = "content://tree/study",
                displayName = "Study",
                pathSummary = "primary:Study",
                pinnedTimestamp = 1000L,
                cachedFileCount = 2
            )
            val folderV2 = folderV1.copy(
                displayName = "Study Updated",
                pathSummary = "primary:Study/2026",
                pinnedTimestamp = 2000L,
                cachedFileCount = 7
            )
            compatStore.upsertFavoriteFolder(folderV1)
            compatStore.upsertFavoriteFolder(folderV2)

            val folders = compatStore.getFavoriteFoldersSnapshot()
            assertEquals(1, folders.size)
            assertEquals(folderV2, folders.single())

            compatStore.setAppSetting("custom_key", "v1")
            compatStore.setAppSetting("custom_key", "v2")
            assertEquals("v2", compatStore.getAppSetting("custom_key"))

            compatStore.setGlobalDefaultSpeed(120.0f)
            compatStore.setGlobalDefaultSpeed(175.0f)
            assertEquals(175.0f, compatStore.getGlobalDefaultSpeed().first(), 0.001f)

            compatStore.setThemeMode(AppThemeMode.DARK)
            compatStore.setThemeMode(AppThemeMode.LIGHT)
            assertEquals(AppThemeMode.LIGHT, compatStore.getThemeModeSnapshot())

            compatStore.prepareBackupExportMetadata(appVersion = "2.0.0", exportedAtMillis = 123_456L)
            assertEquals("2.0.0", compatStore.getAppSetting(PdfReaderDatabaseSchema.SETTING_APP_VERSION))
            assertEquals("123456", compatStore.getAppSetting(PdfReaderDatabaseSchema.SETTING_LAST_BACKUP_EXPORTED_AT))
            assertEquals(AppThemeMode.LIGHT, compatStore.getThemeModeSnapshot())
        }

        assertTrue(executedSql.isNotEmpty())
        assertTrue(
            "Found SQLite 3.24+ ON CONFLICT syntax incompatible with API 26-29",
            executedSql.none { it.contains("ON CONFLICT", ignoreCase = true) }
        )
        assertTrue(
            "pdf_documents must never use INSERT OR REPLACE so ON DELETE CASCADE is preserved",
            executedSql.none { sql ->
                sql.contains("INSERT OR REPLACE", ignoreCase = true) &&
                    sql.contains(PdfReaderDatabaseSchema.TABLE_PDF_DOCUMENTS, ignoreCase = true)
            }
        )
    }

    @Test
    fun `SqlitePdfDocumentStore source file contains no ON CONFLICT SQL clauses`() {
        val sourceFile = listOf(
            File("src/main/java/com/madruga665/pdfreader/core/storage/SqlitePdfDocumentStore.kt"),
            File("app/src/main/java/com/madruga665/pdfreader/core/storage/SqlitePdfDocumentStore.kt")
        ).firstOrNull { it.exists() }
        assertTrue("Expected SqlitePdfDocumentStore.kt to exist", sourceFile != null)
        val content = sourceFile!!.readText()
        assertFalse(
            "SqlitePdfDocumentStore.kt must not contain ON CONFLICT for minSdk 26 compatibility",
            content.contains("ON CONFLICT", ignoreCase = true)
        )
    }

    @Test
    fun `themeMode defaults to SYSTEM when theme_mode setting is absent`() = runTest {
        assertNull(store.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))
        assertEquals(AppThemeMode.SYSTEM, store.getThemeModeSnapshot())
        assertEquals(AppThemeMode.SYSTEM, store.observeThemeMode().first())
    }

    @Test
    fun `setThemeMode persists LIGHT DARK and SYSTEM in app_settings and re-emits observeThemeMode`() = runTest {
        store.observeThemeMode().test {
            assertEquals(AppThemeMode.SYSTEM, awaitItem())

            store.setThemeMode(AppThemeMode.LIGHT)
            assertEquals(AppThemeMode.LIGHT, awaitItem())
            assertEquals("light", store.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))
            assertEquals(AppThemeMode.LIGHT, store.getThemeModeSnapshot())

            store.setThemeMode(AppThemeMode.DARK)
            assertEquals(AppThemeMode.DARK, awaitItem())
            assertEquals("dark", store.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))
            assertEquals(AppThemeMode.DARK, store.getThemeModeSnapshot())

            store.setThemeMode(AppThemeMode.SYSTEM)
            assertEquals(AppThemeMode.SYSTEM, awaitItem())
            assertEquals("system", store.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))
            assertEquals(AppThemeMode.SYSTEM, store.getThemeModeSnapshot())

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `themeMode falls back safely to SYSTEM for blank or corrupted app_settings values`() = runTest {
        store.setAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE, "")
        assertEquals(AppThemeMode.SYSTEM, store.getThemeModeSnapshot())
        assertEquals(AppThemeMode.SYSTEM, store.observeThemeMode().first())

        store.setAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE, "   ")
        assertEquals(AppThemeMode.SYSTEM, store.getThemeModeSnapshot())

        store.setAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE, "sepia-invalid")
        assertEquals(AppThemeMode.SYSTEM, store.getThemeModeSnapshot())
        assertEquals(AppThemeMode.SYSTEM, store.observeThemeMode().first())

        store.setAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE, "  DARK  ")
        assertEquals(AppThemeMode.DARK, store.getThemeModeSnapshot())
        assertEquals(AppThemeMode.DARK, store.observeThemeMode().first())
    }

    @Test
    fun `replaceDatabaseSnapshot updates themeMode atomically and re-emits observeThemeMode`() = runTest {
        store.setThemeMode(AppThemeMode.LIGHT)

        store.observeThemeMode().test {
            assertEquals(AppThemeMode.LIGHT, awaitItem())

            store.replaceDatabaseSnapshot(
                globalDefaultSpeedPxPerSec = 120.0f,
                documents = emptyList(),
                favoriteFolders = emptyList(),
                nowMillis = 5000L,
                themeMode = AppThemeMode.DARK
            )

            assertEquals(AppThemeMode.DARK, awaitItem())
            assertEquals("dark", store.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))
            assertEquals(AppThemeMode.DARK, store.getThemeModeSnapshot())

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `replaceDatabaseSnapshot preserves existing themeMode when themeMode parameter is null`() = runTest {
        store.setThemeMode(AppThemeMode.DARK)

        store.replaceDatabaseSnapshot(
            globalDefaultSpeedPxPerSec = 135.0f,
            documents = emptyList(),
            favoriteFolders = emptyList(),
            nowMillis = 6000L
        )

        assertEquals(AppThemeMode.DARK, store.getThemeModeSnapshot())
        assertEquals("dark", store.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))
        assertEquals(AppThemeMode.DARK, store.observeThemeMode().first())
    }

    @Test
    fun `getThemeModeSnapshot and observeThemeMode bypass awaitReady without blocking on legacy migration`() = runTest {
        val dbFile = tempFolder.newFile("theme_bypass_gate.db")
        // Pre-populate persisted theme_mode on disk before reopening with a blocked awaitReady gate.
        SqliteAppDatabase(JdbcSqliteDriver(dbFile)).use { seedDb ->
            SqlitePdfDocumentStore(seedDb).setThemeMode(AppThemeMode.DARK)
        }

        val gate = CompletableDeferred<Unit>()
        val awaitReadyCalls = AtomicInteger(0)
        SqliteAppDatabase(JdbcSqliteDriver(dbFile)).use { gatedDb ->
            val gatedStore = SqlitePdfDocumentStore(
                database = gatedDb,
                awaitReady = {
                    awaitReadyCalls.incrementAndGet()
                    gate.await()
                }
            )

            // Both snapshot and flow observation must return the persisted theme immediately without awaiting migration.
            assertEquals(AppThemeMode.DARK, gatedStore.getThemeModeSnapshot())
            assertEquals(AppThemeMode.DARK, gatedStore.observeThemeMode().first())
            assertEquals(0, awaitReadyCalls.get())

            // Non-theme queries must still respect the migration gate.
            val docsDeferred = async { gatedStore.getAllDocumentsSnapshot() }
            kotlinx.coroutines.yield()
            assertFalse(docsDeferred.isCompleted)
            assertEquals(1, awaitReadyCalls.get())

            gate.complete(Unit)
            assertTrue(docsDeferred.await().isEmpty())
        }
    }

    @Test
    fun `getThemeModeSnapshot and observeThemeMode fall back safely to SYSTEM without awaitReady when absent or corrupted`() = runTest {
        val absentFile = tempFolder.newFile("theme_bypass_absent.db")
        val corruptedFile = tempFolder.newFile("theme_bypass_corrupted.db")
        SqliteAppDatabase(JdbcSqliteDriver(corruptedFile)).use { seedDb ->
            SqlitePdfDocumentStore(seedDb).setAppSetting(
                PdfReaderDatabaseSchema.SETTING_THEME_MODE,
                "invalid-theme-value"
            )
        }

        val neverCompletedGate = CompletableDeferred<Unit>()
        val awaitReadyCalls = AtomicInteger(0)

        SqliteAppDatabase(JdbcSqliteDriver(absentFile)).use { absentDb ->
            val absentStore = SqlitePdfDocumentStore(
                database = absentDb,
                awaitReady = {
                    awaitReadyCalls.incrementAndGet()
                    neverCompletedGate.await()
                }
            )
            assertEquals(AppThemeMode.SYSTEM, absentStore.getThemeModeSnapshot())
            assertEquals(AppThemeMode.SYSTEM, absentStore.observeThemeMode().first())
        }

        SqliteAppDatabase(JdbcSqliteDriver(corruptedFile)).use { corruptedDb ->
            val corruptedStore = SqlitePdfDocumentStore(
                database = corruptedDb,
                awaitReady = {
                    awaitReadyCalls.incrementAndGet()
                    neverCompletedGate.await()
                }
            )
            assertEquals(AppThemeMode.SYSTEM, corruptedStore.getThemeModeSnapshot())
            assertEquals(AppThemeMode.SYSTEM, corruptedStore.observeThemeMode().first())
        }

        assertEquals(0, awaitReadyCalls.get())
    }

    @Test
    fun `prepareBackupExportMetadata writes export metadata atomically with single notification and preserves valid theme_mode`() = runTest {
        val executedSql = mutableListOf<String>()
        val dbFile = tempFolder.newFile("export_meta_atomic.db")
        val recordingDriver = SqlRecordingDriver(JdbcSqliteDriver(dbFile), executedSql)

        SqliteAppDatabase(recordingDriver).use { db ->
            val atomicStore = SqlitePdfDocumentStore(db)

            // 1) Absent theme_mode -> writes "system" alongside app_version and last_backup_exported_at with 1 notification
            atomicStore.observeAllDocuments().test {
                awaitItem()
                atomicStore.prepareBackupExportMetadata(appVersion = "1.2.3", exportedAtMillis = 10_000L)
                awaitItem()
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals("1.2.3", atomicStore.getAppSetting(PdfReaderDatabaseSchema.SETTING_APP_VERSION))
            assertEquals("10000", atomicStore.getAppSetting(PdfReaderDatabaseSchema.SETTING_LAST_BACKUP_EXPORTED_AT))
            assertEquals("system", atomicStore.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))

            // 2) Valid canonical theme_mode -> preserved without rewriting theme_mode
            atomicStore.setThemeMode(AppThemeMode.DARK)
            executedSql.clear()
            atomicStore.prepareBackupExportMetadata(appVersion = "1.2.4", exportedAtMillis = 20_000L)
            assertEquals("1.2.4", atomicStore.getAppSetting(PdfReaderDatabaseSchema.SETTING_APP_VERSION))
            assertEquals("20000", atomicStore.getAppSetting(PdfReaderDatabaseSchema.SETTING_LAST_BACKUP_EXPORTED_AT))
            assertEquals("dark", atomicStore.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))
            val themeUpsertsForValidCanonical = executedSql.count { sql ->
                sql.contains("INSERT OR REPLACE", ignoreCase = true) &&
                    sql.contains(PdfReaderDatabaseSchema.TABLE_APP_SETTINGS, ignoreCase = true)
            }
            // Only app_version and last_backup_exported_at were written (2 upserts, not 3)
            assertEquals(2, themeUpsertsForValidCanonical)

            // 3) Corrupted theme_mode -> repaired to "system"
            atomicStore.setAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE, "corrupted_mode")
            atomicStore.prepareBackupExportMetadata(appVersion = "1.2.5", exportedAtMillis = 30_000L)
            assertEquals("system", atomicStore.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))
        }

        assertTrue(
            "Found SQLite 3.24+ ON CONFLICT syntax incompatible with API 26-29",
            executedSql.none { it.contains("ON CONFLICT", ignoreCase = true) }
        )
    }

    private fun musicConfig(documentId: String, updatedAt: Long = 2000L) = PdfMusicConfig(
        documentId = documentId,
        activeMode = MusicScrollMode.DURATION,
        durationSeconds = 180,
        createdAt = 1000L,
        updatedAt = updatedAt
    )

    private suspend fun orphanMusicConfigCount(): Int = database.withConnection(readOnly = true) { conn ->
        conn.rawQuery(
            "SELECT COUNT(*) FROM ${PdfReaderDatabaseSchema.TABLE_PDF_MUSIC_CONFIGS} " +
                "WHERE document_id NOT IN (SELECT id FROM ${PdfReaderDatabaseSchema.TABLE_PDF_DOCUMENTS})"
        ).use { cursor -> if (cursor.moveToNext()) cursor.getInt(0) else 0 }
    }

    @Test
    fun `relinkDocument with different pageCount keeps music config row`() = runTest {
        val musicRepo = SqliteMusicConfigRepository(database)
        val doc = store.registerOrOpenDocument("content://pdf/old.pdf", "old.pdf", 3, 1000L)
        musicRepo.upsert(musicConfig(doc.id))

        store.relinkDocument(doc.id, "content://pdf/new.pdf", "new.pdf", 7, nowMillis = 5000L).getOrThrow()

        assertEquals(musicConfig(doc.id), musicRepo.get(doc.id))
        assertEquals(7, store.getById(doc.id)?.pageCount)
    }

    @Test
    fun `relinkDocument consolidation removes duplicate document music config`() = runTest {
        val musicRepo = SqliteMusicConfigRepository(database)
        val target = store.registerOrOpenDocument("content://pdf/target.pdf", "target.pdf", 3, 1000L)
        val duplicate = store.registerOrOpenDocument("content://pdf/dup.pdf", "dup.pdf", 3, 1000L)
        musicRepo.upsert(musicConfig(target.id, updatedAt = 2000L))
        musicRepo.upsert(musicConfig(duplicate.id, updatedAt = 3000L))

        store.relinkDocument(
            targetDocumentId = target.id,
            newUri = duplicate.documentUri,
            newFileName = "dup.pdf",
            newPageCount = 3,
            consolidateConflictingDocumentId = duplicate.id,
            nowMillis = 5000L
        ).getOrThrow()

        assertEquals(listOf(musicConfig(target.id, updatedAt = 2000L)), store.getAllMusicConfigsSnapshot())
        assertEquals(0, orphanMusicConfigCount())
    }

    @Test
    fun `removeFromRecents and clearAllRecents leave no orphan music configs`() = runTest {
        val musicRepo = SqliteMusicConfigRepository(database)
        val removed = store.registerOrOpenDocument("content://pdf/removed.pdf", "removed.pdf", 3, 1000L)
        val cleared = store.registerOrOpenDocument("content://pdf/cleared.pdf", "cleared.pdf", 3, 1000L)
        val kept = store.registerOrOpenDocument("content://pdf/kept.pdf", "kept.pdf", 3, 1000L)
        listOf(removed, cleared, kept).forEach { musicRepo.upsert(musicConfig(it.id)) }
        store.setDocumentAvailability(removed.documentUri, false)
        store.setDocumentAvailability(cleared.documentUri, false)

        store.removeFromRecents(removed.id, deleteIfUnavailable = true)
        assertNull(musicRepo.get(removed.id))

        store.clearAllRecents()
        assertNull(musicRepo.get(cleared.id))
        assertEquals(listOf(musicConfig(kept.id)), store.getAllMusicConfigsSnapshot())
        assertEquals(0, orphanMusicConfigCount())
    }

    @Test
    fun `replaceDatabaseSnapshot replaces all music configs and drops unknown document ids`() = runTest {
        val musicRepo = SqliteMusicConfigRepository(database)
        val oldDoc = store.registerOrOpenDocument("content://pdf/old.pdf", "old.pdf", 3, 1000L)
        musicRepo.upsert(musicConfig(oldDoc.id))

        val newDoc = PdfDocumentRecord.createSanitized(
            id = "new-doc",
            documentUri = "content://pdf/new.pdf",
            fileName = "new.pdf",
            pageCount = 4,
            lastAccessedAt = 3000L
        )
        store.replaceDatabaseSnapshot(
            globalDefaultSpeedPxPerSec = 100f,
            documents = listOf(newDoc),
            favoriteFolders = emptyList(),
            nowMillis = 4000L,
            musicConfigs = listOf(musicConfig("new-doc", updatedAt = 3500L), musicConfig("ghost-doc"))
        )

        assertEquals(listOf(musicConfig("new-doc", updatedAt = 3500L)), store.getAllMusicConfigsSnapshot())
    }

    @Test
    fun `replaceDatabaseSnapshot without musicConfigs clears existing music configs`() = runTest {
        val musicRepo = SqliteMusicConfigRepository(database)
        val doc = store.registerOrOpenDocument("content://pdf/keep.pdf", "keep.pdf", 3, 1000L)
        musicRepo.upsert(musicConfig(doc.id))

        store.replaceDatabaseSnapshot(
            globalDefaultSpeedPxPerSec = 100f,
            documents = listOf(doc),
            favoriteFolders = emptyList(),
            nowMillis = 4000L
        )

        assertTrue(store.getAllMusicConfigsSnapshot().isEmpty())
    }

    private class SqlRecordingDriver(
        private val delegate: SqliteDriver,
        private val executedSql: MutableList<String>
    ) : SqliteDriver {
        override suspend fun <T> withConnection(readOnly: Boolean, block: (SqliteConnection) -> T): T =
            delegate.withConnection(readOnly) { conn -> block(RecordingConnection(conn, executedSql)) }

        override suspend fun exportDatabaseFileTo(destinationFile: File): Result<Unit> =
            delegate.exportDatabaseFileTo(destinationFile)

        override suspend fun <T> withReadOnlyExternalDatabase(
            sourceFile: File,
            block: (SqliteConnection) -> T
        ): Result<T> = delegate.withReadOnlyExternalDatabase(sourceFile) { conn ->
            block(RecordingConnection(conn, executedSql))
        }

        override fun close() = delegate.close()
    }

    private class RecordingConnection(
        private val delegate: SqliteConnection,
        private val executedSql: MutableList<String>
    ) : SqliteConnection {
        override fun execSQL(sql: String, bindArgs: Array<Any?>) {
            executedSql.add(sql)
            delegate.execSQL(sql, bindArgs)
        }

        override fun rawQuery(sql: String, selectionArgs: Array<String?>): SqliteCursor {
            executedSql.add(sql)
            return delegate.rawQuery(sql, selectionArgs)
        }

        override fun <T> inTransaction(exclusive: Boolean, block: (SqliteConnection) -> T): T =
            delegate.inTransaction(exclusive) { tx -> block(RecordingConnection(tx, executedSql)) }

        override fun close() = delegate.close()
    }
}
