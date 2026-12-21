package com.madruga665.pdfreader.core.backup

import app.cash.turbine.test
import com.madruga665.pdfreader.core.annotations.AnnotationPalette
import com.madruga665.pdfreader.core.annotations.NormalizedPoint
import com.madruga665.pdfreader.core.annotations.PdfAnnotation
import com.madruga665.pdfreader.core.annotations.ShapeKind
import com.madruga665.pdfreader.core.annotations.StrokeKind
import com.madruga665.pdfreader.core.database.JdbcSqliteDriver
import com.madruga665.pdfreader.core.database.PdfReaderDatabaseSchema
import com.madruga665.pdfreader.core.database.SqliteAppDatabase
import com.madruga665.pdfreader.core.database.SqliteConnection
import com.madruga665.pdfreader.core.database.SqliteDriver
import com.madruga665.pdfreader.core.model.AppThemeMode
import com.madruga665.pdfreader.core.model.FavoriteFolder
import com.madruga665.pdfreader.core.model.PdfDocumentRecord
import com.madruga665.pdfreader.core.music.MeasureInputMode
import com.madruga665.pdfreader.core.music.MusicScrollMode
import com.madruga665.pdfreader.core.music.PdfMusicConfig
import com.madruga665.pdfreader.core.storage.PdfDocumentStore
import com.madruga665.pdfreader.core.storage.SqliteAnnotationRepository
import com.madruga665.pdfreader.core.storage.SqliteMusicConfigRepository
import com.madruga665.pdfreader.core.storage.SqlitePdfDocumentStore
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class SqliteBackupRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: SqliteAppDatabase
    private lateinit var store: SqlitePdfDocumentStore
    private lateinit var stagingDir: File
    private lateinit var exportedFiles: MutableMap<String, File>
    private lateinit var gateway: FakeBackupFileGateway
    private lateinit var repository: SqliteBackupRepository

    @Before
    fun setUp() {
        val dbFile = tempFolder.newFile("local_app.db")
        database = SqliteAppDatabase(JdbcSqliteDriver(dbFile))
        store = SqlitePdfDocumentStore(database)
        stagingDir = tempFolder.newFolder("staging")
        exportedFiles = mutableMapOf()
        gateway = FakeBackupFileGateway(exportedFiles, tempFolder.newFolder("saf_storage"))
        repository = SqliteBackupRepository(
            database = database,
            documentStore = store,
            validator = SqliteBackupValidator(database),
            fileGateway = gateway,
            stagingDirectory = stagingDir,
            appVersion = "1.0.0"
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `exportBackup writes valid sqlite db file and returns exact summary`() = runTest {
        store.setGlobalDefaultSpeed(140.0f)
        val doc = store.registerOrOpenDocument("content://pdf/book.pdf", "book.pdf", 12, 1000L)
        store.saveCustomDocumentSpeed(doc.documentUri, 180.0f)
        store.upsertFavoriteFolder(FavoriteFolder("content://tree/books", "Books", "", 2000L, 3))

        val exportResult = repository.exportBackup("content://saf/backup.db")
        assertTrue(exportResult.isSuccess)
        val summary = exportResult.getOrThrow().summary
        assertEquals(140.0f, summary.globalDefaultSpeedPxPerSec, 0.001f)
        assertEquals(1, summary.sessionsCount)
        assertEquals(1, summary.customSpeedsCount)
        assertEquals(1, summary.recentsCount)
        assertEquals(1, summary.favoriteFoldersCount)

        val exportedFile = exportedFiles["content://saf/backup.db"]!!
        assertTrue(exportedFile.exists() && exportedFile.length() > 0L)

        // Verify exported file passes validator & PRAGMA integrity_check
        val preview = repository.previewBackup("content://saf/backup.db")
        assertTrue(preview is BackupParseResult.Success)
        assertEquals(1, (preview as BackupParseResult.Success).summary.sessionsCount)
        // Staging temp files must be cleaned up
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `restoreBackup REPLACE replaces local database and guarantees datastore_migration_completed is 1`() = runTest {
        store.setGlobalDefaultSpeed(110.0f)
        store.registerOrOpenDocument("content://pdf/local.pdf", "local.pdf", 5, 1000L)

        val incomingDoc = PdfDocumentRecord.createSanitized(
            id = "22222222-2222-4222-8222-222222222222",
            documentUri = "content://pdf/remote.pdf",
            fileName = "remote.pdf",
            pageCount = 15,
            currentPageIndex = 6,
            customDefaultSpeedPxPerSec = 175.0f,
            lastAccessedAt = 5000L
        )
        val incomingPayload = BackupPayload(
            exportedAt = 6000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 155.0f,
            documents = listOf(incomingDoc),
            favoriteFolders = listOf(FavoriteFolder("content://tree/remote", "Remote", "", 5000L, 2))
        )

        val result = repository.restoreBackup(incomingPayload, RestoreMode.REPLACE)
        assertTrue(result.isSuccess)

        assertEquals(155.0f, store.getGlobalDefaultSpeed().first(), 0.001f)
        val docs = store.getAllDocumentsSnapshot()
        assertEquals(1, docs.size)
        assertEquals("22222222-2222-4222-8222-222222222222", docs[0].id)
        assertEquals(175.0f, docs[0].customDefaultSpeedPxPerSec ?: 0f, 0.001f)
        assertEquals(listOf("content://tree/remote"), store.getFavoriteFoldersSnapshot().map { it.treeUri })
        assertTrue(store.isDataStoreMigrationCompleted())
    }

    @Test
    fun `restoreBackup MERGE preserves local records and avoids duplicating ids or uris`() = runTest {
        store.setGlobalDefaultSpeed(125.0f)
        val localShared = store.registerOrOpenDocument("content://pdf/shared.pdf", "shared.pdf", 20, 9000L)
        store.updateReadingProgress(localShared.id, 10, 0.5f, 1.4f, 125.0f, 9000L)
        store.registerOrOpenDocument("content://pdf/local_only.pdf", "local_only.pdf", 4, 3000L)

        val incomingShared = PdfDocumentRecord.createSanitized(
            id = "33333333-3333-4333-8333-333333333333",
            documentUri = "content://pdf/shared.pdf",
            fileName = "shared.pdf",
            pageCount = 20,
            currentPageIndex = 3,
            customDefaultSpeedPxPerSec = 190.0f, // older, but has custom speed
            lastAccessedAt = 5000L
        )
        val incomingNew = PdfDocumentRecord.createSanitized(
            id = "44444444-4444-4444-8444-444444444444",
            documentUri = "content://pdf/new_from_backup.pdf",
            fileName = "new_from_backup.pdf",
            pageCount = 8,
            currentPageIndex = 2,
            customDefaultSpeedPxPerSec = 165.0f,
            lastAccessedAt = 8000L
        )

        val incomingPayload = BackupPayload(
            exportedAt = 9500L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 180.0f,
            documents = listOf(incomingShared, incomingNew),
            favoriteFolders = emptyList()
        )

        val result = repository.restoreBackup(incomingPayload, RestoreMode.MERGE)
        assertTrue(result.isSuccess)

        val docs = store.getAllDocumentsSnapshot()
        assertEquals(3, docs.size)
        val shared = store.getByUri("content://pdf/shared.pdf")!!
        assertEquals(10, shared.currentPageIndex) // kept newer local progress
        assertEquals(190.0f, shared.customDefaultSpeedPxPerSec ?: 0f, 0.001f) // adopted custom speed
        assertEquals(125.0f, store.getGlobalDefaultSpeed().first(), 0.001f) // preserved customized local global speed
        assertTrue(store.isDataStoreMigrationCompleted())
    }

    @Test
    fun `previewBackup rejects invalid file without modifying local database`() = runTest {
        val original = store.registerOrOpenDocument("content://pdf/keep.pdf", "keep.pdf", 7, 1000L)
        val badFile = File(tempFolder.root, "not_db.json").apply { writeText("""{"a":1}""") }
        exportedFiles["content://saf/bad.json"] = badFile

        val result = repository.previewBackup("content://saf/bad.json")
        assertTrue(result is BackupParseResult.Failure)
        assertEquals(BackupErrorReason.INVALID_SQLITE_FILE, (result as BackupParseResult.Failure).reason)

        // Local database untouched
        assertEquals(listOf(original.id), store.getAllDocumentsSnapshot().map { it.id })
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `suggestedBackupFileName ends with db extension and contains no json`() {
        val name = SqliteBackupRepository.suggestedBackupFileName()
        assertTrue(name.startsWith("pdf-reader-backup-"))
        assertTrue(name.endsWith(".db"))
        assertFalse(name.contains("json", ignoreCase = true))
    }

    @Test
    fun `restored document with inaccessible uri can be marked unavailable and relinked preserving custom speed`() = runTest {
        val remoteDoc = PdfDocumentRecord.createSanitized(
            id = "55555555-5555-4555-8555-555555555555",
            documentUri = "content://old_device/manual.pdf",
            fileName = "manual.pdf",
            pageCount = 10,
            currentPageIndex = 6,
            normalizedScrollRatio = 0.6f,
            zoomScale = 1.5f,
            customDefaultSpeedPxPerSec = 175.0f,
            lastAccessedAt = 5000L,
            isAvailable = true
        )
        val payload = BackupPayload(
            exportedAt = 6000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 120.0f,
            documents = listOf(remoteDoc)
        )

        repository.restoreBackup(payload, RestoreMode.REPLACE).getOrThrow()

        // Device B cannot read old_device URI -> marked unavailable preserving all settings
        store.updateAvailabilityBatch(mapOf("content://old_device/manual.pdf" to false))
        val unavailable = store.getById(remoteDoc.id)!!
        assertFalse(unavailable.isAvailable)
        assertEquals(175.0f, unavailable.customDefaultSpeedPxPerSec ?: 0f, 0.001f)

        // User relinks via "Restaurar PDF" to new local URI with 4 pages
        val relinked = store.relinkDocument(
            targetDocumentId = remoteDoc.id,
            newUri = "content://new_device/manual_moved.pdf",
            newFileName = "manual_moved.pdf",
            newPageCount = 4
        ).getOrThrow()

        assertEquals(remoteDoc.id, relinked.id)
        assertTrue(relinked.isAvailable)
        assertEquals(3, relinked.currentPageIndex) // min(6, 4 - 1)
        assertEquals(175.0f, relinked.customDefaultSpeedPxPerSec ?: 0f, 0.001f)
        assertEquals(1.5f, relinked.zoomScale, 0.001f)
    }

    @Test
    fun `export preview and restore round-trip preserves annotations in REPLACE and MERGE modes`() = runTest {
        val annRepo = SqliteAnnotationRepository(database)
        val doc = store.registerOrOpenDocument("content://pdf/annotated.pdf", "annotated.pdf", 12, 1000L)
        val stroke = PdfAnnotation.Stroke(
            id = "ann-stroke-1",
            documentId = doc.id,
            pageIndex = 0,
            kind = StrokeKind.HIGHLIGHTER,
            points = listOf(NormalizedPoint(0.1f, 0.2f), NormalizedPoint(0.6f, 0.2f)),
            colorArgb = AnnotationPalette.HIGHLIGHT_YELLOW,
            strokeWidthRatio = 0.028f,
            opacity = 0.35f,
            zOrder = 0,
            createdAt = 1000L,
            updatedAt = 1000L
        )
        val note = PdfAnnotation.TextNote(
            id = "ann-note-1",
            documentId = doc.id,
            pageIndex = 2,
            position = NormalizedPoint(0.25f, 0.35f),
            text = "Resumo do capítulo",
            colorArgb = AnnotationPalette.INK_BLACK,
            fontSizeRatio = 0.028f,
            zOrder = 0,
            createdAt = 1010L,
            updatedAt = 1010L
        )
        annRepo.upsertAnnotations(listOf(stroke, note))

        // Export from local DB
        val exportResult = repository.exportBackup("content://saf/annotated_backup.db").getOrThrow()
        assertEquals(2, exportResult.summary.annotationsCount)

        // Preview exported .db file
        val preview = repository.previewBackup("content://saf/annotated_backup.db")
        assertTrue(preview is BackupParseResult.Success)
        val parsed = preview as BackupParseResult.Success
        assertEquals(2, parsed.summary.annotationsCount)
        assertEquals(listOf(stroke, note), parsed.payload.annotations)

        // Restore into a second device DB that already has the SAME URI under a different UUID + its own annotation
        val deviceBFile = tempFolder.newFile("device_b.db")
        SqliteAppDatabase(JdbcSqliteDriver(deviceBFile)).use { deviceBDb ->
            val storeB = SqlitePdfDocumentStore(deviceBDb)
            val annRepoB = SqliteAnnotationRepository(deviceBDb)
            val repoB = SqliteBackupRepository(
                database = deviceBDb,
                documentStore = storeB,
                validator = SqliteBackupValidator(deviceBDb),
                fileGateway = gateway,
                stagingDirectory = stagingDir,
                appVersion = "1.0.0"
            )

            val docB = storeB.registerOrOpenDocument("content://pdf/annotated.pdf", "annotated.pdf", 12, 2000L)
            val shapeB = PdfAnnotation.Shape(
                id = "ann-shape-b",
                documentId = docB.id,
                pageIndex = 1,
                kind = ShapeKind.RECTANGLE,
                start = NormalizedPoint(0.2f, 0.2f),
                end = NormalizedPoint(0.5f, 0.5f),
                colorArgb = AnnotationPalette.REVIEW_RED,
                strokeWidthRatio = 0.005f,
                zOrder = 0,
                createdAt = 2000L,
                updatedAt = 2000L
            )
            annRepoB.upsertAnnotation(shapeB)

            // MERGE: incoming annotations must remap to docB.id without duplication or FK errors
            val mergeResult = repoB.restoreBackup(parsed.payload, RestoreMode.MERGE).getOrThrow()
            assertEquals(3, mergeResult.summary.annotationsCount)
            val mergedDocs = storeB.getAllDocumentsSnapshot()
            assertEquals(1, mergedDocs.size)
            val survivingDocId = mergedDocs.single().id
            val mergedAnns = annRepoB.getAllAnnotationsSnapshot()
            assertEquals(3, mergedAnns.size)
            assertTrue(mergedAnns.all { it.documentId == survivingDocId })
            assertEquals(setOf("ann-stroke-1", "ann-note-1", "ann-shape-b"), mergedAnns.map { it.id }.toSet())

            // REPLACE: replaces everything with backup payload (2 annotations)
            val replaceResult = repoB.restoreBackup(parsed.payload, RestoreMode.REPLACE).getOrThrow()
            assertEquals(2, replaceResult.summary.annotationsCount)
            val replacedAnns = annRepoB.getAllAnnotationsSnapshot()
            assertEquals(listOf(stroke, note), replacedAnns)

            // MERGE with legacy v1 backup (empty annotations) preserves existing local annotations
            val legacyV1Payload = BackupPayload(
                schemaVersion = 1,
                exportedAt = 9000L,
                appVersion = "1.0.0",
                documents = emptyList(),
                favoriteFolders = emptyList(),
                annotations = emptyList()
            )
            val mergeV1Result = repoB.restoreBackup(legacyV1Payload, RestoreMode.MERGE).getOrThrow()
            assertEquals(2, mergeV1Result.summary.annotationsCount)
            assertEquals(listOf(stroke, note), annRepoB.getAllAnnotationsSnapshot())

            // REPLACE with legacy v1 backup clears local annotations to reflect backup
            val replaceV1Result = repoB.restoreBackup(legacyV1Payload, RestoreMode.REPLACE).getOrThrow()
            assertEquals(0, replaceV1Result.summary.annotationsCount)
            assertTrue(annRepoB.getAllAnnotationsSnapshot().isEmpty())
        }
    }

    @Test
    fun `exportBackup and restoreBackup rethrow CancellationException instead of swallowing it`() = runTest {
        val cancellingGateway = object : BackupFileGateway {
            override suspend fun writeFileToUri(uriString: String, sourceFile: File): Result<Unit> {
                throw CancellationException("export cancelled")
            }

            override suspend fun copyUriToTempFile(
                uriString: String,
                destinationFile: File,
                maxBytes: Long
            ): Result<Unit> {
                throw CancellationException("preview cancelled")
            }
        }
        val exportRepo = SqliteBackupRepository(
            database = database,
            documentStore = store,
            validator = SqliteBackupValidator(database),
            fileGateway = cancellingGateway,
            stagingDirectory = stagingDir,
            appVersion = "1.0.0"
        )

        var exportThrown: CancellationException? = null
        try {
            exportRepo.exportBackup("content://saf/cancel.db")
        } catch (e: CancellationException) {
            exportThrown = e
        }
        assertEquals("export cancelled", exportThrown?.message)
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())

        val cancellingStore = mockk<PdfDocumentStore>(relaxed = true)
        coEvery { cancellingStore.getAllDocumentsSnapshot() } throws CancellationException("restore cancelled")
        val restoreRepo = SqliteBackupRepository(
            database = database,
            documentStore = cancellingStore,
            validator = SqliteBackupValidator(database),
            fileGateway = gateway,
            stagingDirectory = stagingDir,
            appVersion = "1.0.0"
        )

        var restoreThrown: CancellationException? = null
        try {
            restoreRepo.restoreBackup(
                payload = BackupPayload(exportedAt = 1000L, appVersion = "1.0.0"),
                mode = RestoreMode.REPLACE
            )
        } catch (e: CancellationException) {
            restoreThrown = e
        }
        assertEquals("restore cancelled", restoreThrown?.message)
    }

    @Test
    fun `exportBackup explicitly writes theme_mode even on clean install before manual theme change`() = runTest {
        val exportResult = repository.exportBackup("content://saf/clean_theme_backup.db").getOrThrow()
        assertEquals(AppThemeMode.SYSTEM, exportResult.summary.themeMode)

        val exportedFile = exportedFiles["content://saf/clean_theme_backup.db"]!!
        JdbcSqliteDriver(exportedFile, initializeSchema = false).use { driver ->
            val rawTheme = driver.withConnection(readOnly = true) { conn ->
                conn.rawQuery(
                    "SELECT value FROM ${PdfReaderDatabaseSchema.TABLE_APP_SETTINGS} WHERE key = ? LIMIT 1",
                    arrayOf(PdfReaderDatabaseSchema.SETTING_THEME_MODE)
                ).use { cursor ->
                    if (cursor.moveToNext()) cursor.getString(0) else null
                }
            }
            assertEquals("system", rawTheme)
        }

        val preview = repository.previewBackup("content://saf/clean_theme_backup.db")
        assertTrue(preview is BackupParseResult.Success)
        assertEquals(AppThemeMode.SYSTEM, (preview as BackupParseResult.Success).summary.themeMode)
    }

    @Test
    fun `export preview and restore REPLACE round-trip updates app_settings theme_mode and re-emits observeThemeMode`() = runTest {
        store.setThemeMode(AppThemeMode.DARK)

        val exportResult = repository.exportBackup("content://saf/dark_theme_backup.db").getOrThrow()
        assertEquals(AppThemeMode.DARK, exportResult.summary.themeMode)

        store.setThemeMode(AppThemeMode.LIGHT)
        assertEquals(AppThemeMode.LIGHT, store.getThemeModeSnapshot())

        val preview = repository.previewBackup("content://saf/dark_theme_backup.db")
        assertTrue(preview is BackupParseResult.Success)
        val parsed = preview as BackupParseResult.Success
        assertEquals(AppThemeMode.DARK, parsed.payload.themeMode)
        assertEquals(AppThemeMode.DARK, parsed.summary.themeMode)

        store.observeThemeMode().test {
            assertEquals(AppThemeMode.LIGHT, awaitItem())

            val restoreResult = repository.restoreBackup(parsed.payload, RestoreMode.REPLACE).getOrThrow()
            assertEquals(AppThemeMode.DARK, restoreResult.summary.themeMode)
            assertEquals(AppThemeMode.DARK, awaitItem())

            assertEquals(AppThemeMode.DARK, store.getThemeModeSnapshot())
            assertEquals("dark", store.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `restore MERGE adopts incoming custom theme only when local is SYSTEM and preserves local custom theme`() = runTest {
        store.setThemeMode(AppThemeMode.DARK)
        repository.exportBackup("content://saf/dark_for_merge.db").getOrThrow()
        val parsed = repository.previewBackup("content://saf/dark_for_merge.db") as BackupParseResult.Success
        assertEquals(AppThemeMode.DARK, parsed.payload.themeMode)

        // Case 1: Local device in SYSTEM adopts incoming DARK and re-emits observeThemeMode
        val deviceSystemFile = tempFolder.newFile("device_system.db")
        SqliteAppDatabase(JdbcSqliteDriver(deviceSystemFile)).use { dbSystem ->
            val storeSystem = SqlitePdfDocumentStore(dbSystem)
            val repoSystem = SqliteBackupRepository(
                database = dbSystem,
                documentStore = storeSystem,
                validator = SqliteBackupValidator(dbSystem),
                fileGateway = gateway,
                stagingDirectory = stagingDir,
                appVersion = "1.0.0"
            )

            storeSystem.observeThemeMode().test {
                assertEquals(AppThemeMode.SYSTEM, awaitItem())

                val mergeResult = repoSystem.restoreBackup(parsed.payload, RestoreMode.MERGE).getOrThrow()
                assertEquals(AppThemeMode.DARK, mergeResult.summary.themeMode)
                assertEquals(AppThemeMode.DARK, awaitItem())
                assertEquals("dark", storeSystem.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))

                cancelAndIgnoreRemainingEvents()
            }
        }

        // Case 2: Local device in LIGHT preserves LIGHT when merging DARK backup
        val deviceLightFile = tempFolder.newFile("device_light.db")
        SqliteAppDatabase(JdbcSqliteDriver(deviceLightFile)).use { dbLight ->
            val storeLight = SqlitePdfDocumentStore(dbLight)
            storeLight.setThemeMode(AppThemeMode.LIGHT)
            val repoLight = SqliteBackupRepository(
                database = dbLight,
                documentStore = storeLight,
                validator = SqliteBackupValidator(dbLight),
                fileGateway = gateway,
                stagingDirectory = stagingDir,
                appVersion = "1.0.0"
            )

            val mergeResult = repoLight.restoreBackup(parsed.payload, RestoreMode.MERGE).getOrThrow()
            assertEquals(AppThemeMode.LIGHT, mergeResult.summary.themeMode)
            assertEquals(AppThemeMode.LIGHT, storeLight.getThemeModeSnapshot())
            assertEquals("light", storeLight.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))
        }
    }

    @Test
    fun `preview and restore legacy v1 backup without theme_mode works in MERGE and REPLACE modes`() = runTest {
        val legacyV1File = tempFolder.newFile("legacy_v1_no_theme_repo.db")
        JdbcSqliteDriver(legacyV1File, initializeSchema = false).use { driver ->
            driver.withConnection { conn ->
                PdfReaderDatabaseSchema.V1_DDL_STATEMENTS.forEach { sql -> conn.execSQL(sql) }
                conn.execSQL("PRAGMA user_version = 1")
                conn.execSQL(
                    """
                    INSERT INTO pdf_documents (
                        id, document_uri, file_name, page_count, current_page_index,
                        normalized_scroll_ratio, zoom_scale, preferred_speed_px_per_sec,
                        custom_default_speed_px_per_sec, last_accessed_at,
                        is_in_recents, is_available, created_at, updated_at
                    ) VALUES ('v1-legacy-id', 'content://pdf/legacy.pdf', 'legacy.pdf', 10, 1, 0.1, 1.0, 90.0, NULL, 1000, 1, 1, 1000, 1000)
                    """.trimIndent()
                )
            }
        }
        exportedFiles["content://saf/legacy_v1.db"] = legacyV1File

        val preview = repository.previewBackup("content://saf/legacy_v1.db")
        assertTrue(preview is BackupParseResult.Success)
        val parsed = preview as BackupParseResult.Success
        assertEquals(AppThemeMode.SYSTEM, parsed.payload.themeMode)
        assertEquals(AppThemeMode.SYSTEM, parsed.summary.themeMode)

        // Local theme DARK is preserved on MERGE with legacy backup without theme_mode
        store.setThemeMode(AppThemeMode.DARK)
        val mergeResult = repository.restoreBackup(parsed.payload, RestoreMode.MERGE).getOrThrow()
        assertEquals(AppThemeMode.DARK, mergeResult.summary.themeMode)
        assertEquals(AppThemeMode.DARK, store.getThemeModeSnapshot())

        // REPLACE with legacy backup without theme_mode switches local theme to SYSTEM and re-emits
        store.observeThemeMode().test {
            assertEquals(AppThemeMode.DARK, awaitItem())

            val replaceResult = repository.restoreBackup(parsed.payload, RestoreMode.REPLACE).getOrThrow()
            assertEquals(AppThemeMode.SYSTEM, replaceResult.summary.themeMode)
            assertEquals(AppThemeMode.SYSTEM, awaitItem())
            assertEquals(AppThemeMode.SYSTEM, store.getThemeModeSnapshot())
            assertEquals("system", store.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `exportBackup preserves concurrently written theme_mode without regressing to stale snapshot`() = runTest {
        val dbFile = tempFolder.newFile("concurrent_theme_export.db")
        var armed = false
        var hookFired = false
        lateinit var concurrentStore: SqlitePdfDocumentStore

        val hookedDriver = HookedSqliteDriver(
            delegate = JdbcSqliteDriver(dbFile),
            afterWithConnection = {
                if (armed && !hookFired) {
                    hookFired = true
                    // Simulates the user switching theme concurrently right after exportBackup's first DB lock release.
                    concurrentStore.setThemeMode(AppThemeMode.DARK)
                }
            }
        )

        SqliteAppDatabase(hookedDriver).use { concurrentDb ->
            concurrentStore = SqlitePdfDocumentStore(concurrentDb)
            concurrentStore.setThemeMode(AppThemeMode.LIGHT)

            val concurrentRepo = SqliteBackupRepository(
                database = concurrentDb,
                documentStore = concurrentStore,
                validator = SqliteBackupValidator(concurrentDb),
                fileGateway = gateway,
                stagingDirectory = stagingDir,
                appVersion = "1.0.0",
                clock = { 1_765_000_000_000L }
            )

            armed = true
            val exportResult = concurrentRepo.exportBackup("content://saf/concurrent_theme.db").getOrThrow()

            assertTrue("Expected concurrent theme change hook to trigger during exportBackup", hookFired)
            // Concurrent DARK theme must NEVER be overwritten by the stale LIGHT snapshot.
            assertEquals(AppThemeMode.DARK, concurrentStore.getThemeModeSnapshot())
            assertEquals("dark", concurrentStore.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))
            assertEquals(AppThemeMode.DARK, exportResult.summary.themeMode)

            val preview = concurrentRepo.previewBackup("content://saf/concurrent_theme.db")
            assertTrue(preview is BackupParseResult.Success)
            assertEquals(AppThemeMode.DARK, (preview as BackupParseResult.Success).summary.themeMode)
        }
    }

    @Test
    fun `exportBackup fires single coherent notification and exports absent default corrupted and custom theme_mode`() = runTest {
        // Case 1: Absent theme_mode -> writes "system" and fires a single store notification
        store.observeAllDocuments().test {
            awaitItem() // initial emission
            val absentExport = repository.exportBackup("content://saf/theme_absent.db").getOrThrow()
            assertEquals(AppThemeMode.SYSTEM, absentExport.summary.themeMode)
            awaitItem() // single coherent notification from atomic export metadata preparation
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals("system", store.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))
        val absentPreview = repository.previewBackup("content://saf/theme_absent.db") as BackupParseResult.Success
        assertEquals(AppThemeMode.SYSTEM, absentPreview.summary.themeMode)

        // Case 2: Explicit default SYSTEM -> preserved and exported as SYSTEM
        store.setThemeMode(AppThemeMode.SYSTEM)
        val systemExport = repository.exportBackup("content://saf/theme_system.db").getOrThrow()
        assertEquals(AppThemeMode.SYSTEM, systemExport.summary.themeMode)
        val systemPreview = repository.previewBackup("content://saf/theme_system.db") as BackupParseResult.Success
        assertEquals(AppThemeMode.SYSTEM, systemPreview.summary.themeMode)

        // Case 3: Corrupted theme_mode -> repaired to "system" atomically and exported as SYSTEM
        store.setAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE, "invalid-corrupted-mode")
        val repairedExport = repository.exportBackup("content://saf/theme_corrupted.db").getOrThrow()
        assertEquals(AppThemeMode.SYSTEM, repairedExport.summary.themeMode)
        assertEquals("system", store.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))
        val repairedPreview = repository.previewBackup("content://saf/theme_corrupted.db") as BackupParseResult.Success
        assertEquals(AppThemeMode.SYSTEM, repairedPreview.summary.themeMode)

        // Case 4: Custom DARK and LIGHT -> preserved and exported accurately
        store.setThemeMode(AppThemeMode.DARK)
        val darkExport = repository.exportBackup("content://saf/theme_dark.db").getOrThrow()
        assertEquals(AppThemeMode.DARK, darkExport.summary.themeMode)
        assertEquals("dark", store.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))
        val darkPreview = repository.previewBackup("content://saf/theme_dark.db") as BackupParseResult.Success
        assertEquals(AppThemeMode.DARK, darkPreview.summary.themeMode)

        store.setThemeMode(AppThemeMode.LIGHT)
        val lightExport = repository.exportBackup("content://saf/theme_light.db").getOrThrow()
        assertEquals(AppThemeMode.LIGHT, lightExport.summary.themeMode)
        assertEquals("light", store.getAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE))
        val lightPreview = repository.previewBackup("content://saf/theme_light.db") as BackupParseResult.Success
        assertEquals(AppThemeMode.LIGHT, lightPreview.summary.themeMode)
    }

    private class HookedSqliteDriver(
        private val delegate: SqliteDriver,
        private val afterWithConnection: suspend () -> Unit
    ) : SqliteDriver {
        override suspend fun <T> withConnection(readOnly: Boolean, block: (SqliteConnection) -> T): T {
            val result = delegate.withConnection(readOnly, block)
            afterWithConnection()
            return result
        }

        override suspend fun exportDatabaseFileTo(destinationFile: File): Result<Unit> =
            delegate.exportDatabaseFileTo(destinationFile)

        override suspend fun <T> withReadOnlyExternalDatabase(
            sourceFile: File,
            block: (SqliteConnection) -> T
        ): Result<T> = delegate.withReadOnlyExternalDatabase(sourceFile, block)

        override fun close() = delegate.close()
    }

    private fun durationConfig(documentId: String, seconds: Int, updatedAt: Long) = PdfMusicConfig(
        documentId = documentId,
        activeMode = MusicScrollMode.DURATION,
        durationSeconds = seconds,
        createdAt = 1000L,
        updatedAt = updatedAt
    )

    @Test
    fun `export alter and restore REPLACE returns music configs to backup state`() = runTest {
        val musicRepo = SqliteMusicConfigRepository(database)
        val docA = store.registerOrOpenDocument("content://pdf/a.pdf", "a.pdf", 4, 1000L)
        val docB = store.registerOrOpenDocument("content://pdf/b.pdf", "b.pdf", 4, 1000L)
        val configA = durationConfig(docA.id, 100, 2000L)
        val configB = PdfMusicConfig(
            documentId = docB.id,
            activeMode = MusicScrollMode.BPM,
            bpm = 120.0,
            beatsPerBar = 4.0,
            timeSignatureLabel = "4/4",
            measureInputMode = MeasureInputMode.BARS_PER_PAGE,
            barsPerPage = 12.5,
            createdAt = 1000L,
            updatedAt = 2000L
        )
        musicRepo.upsert(configA)
        musicRepo.upsert(configB)

        val exportResult = repository.exportBackup("content://saf/music_backup.db").getOrThrow()
        assertEquals(2, exportResult.summary.musicConfigsCount)

        musicRepo.upsert(durationConfig(docA.id, 300, 5000L))
        musicRepo.delete(docB.id)
        val docC = store.registerOrOpenDocument("content://pdf/c.pdf", "c.pdf", 4, 1000L)
        musicRepo.upsert(durationConfig(docC.id, 60, 5000L))

        val parsed = repository.previewBackup("content://saf/music_backup.db") as BackupParseResult.Success
        assertEquals(2, parsed.summary.musicConfigsCount)

        val restoreResult = repository.restoreBackup(parsed.payload, RestoreMode.REPLACE).getOrThrow()

        assertEquals(2, restoreResult.summary.musicConfigsCount)
        assertEquals(setOf(configA, configB), musicRepo.getAllSnapshot().toSet())
        assertEquals(2, musicRepo.getAllSnapshot().size)
    }

    @Test
    fun `restore MERGE incorporates missing or newer music configs without duplicating`() = runTest {
        val musicRepo = SqliteMusicConfigRepository(database)
        val docA = store.registerOrOpenDocument("content://pdf/a.pdf", "a.pdf", 4, 1000L)
        val docB = store.registerOrOpenDocument("content://pdf/b.pdf", "b.pdf", 4, 1000L)
        val docD = store.registerOrOpenDocument("content://pdf/d.pdf", "d.pdf", 4, 1000L)
        musicRepo.upsert(durationConfig(docA.id, 100, 2000L))
        musicRepo.upsert(durationConfig(docB.id, 150, 2000L))
        musicRepo.upsert(durationConfig(docD.id, 200, 2000L))
        repository.exportBackup("content://saf/merge_backup.db").getOrThrow()

        musicRepo.upsert(durationConfig(docA.id, 90, 1500L))
        musicRepo.delete(docB.id)
        val newerLocalD = durationConfig(docD.id, 250, 6000L)
        musicRepo.upsert(newerLocalD)
        val docC = store.registerOrOpenDocument("content://pdf/c.pdf", "c.pdf", 4, 1000L)
        val localOnlyC = durationConfig(docC.id, 60, 5000L)
        musicRepo.upsert(localOnlyC)

        val parsed = repository.previewBackup("content://saf/merge_backup.db") as BackupParseResult.Success
        val mergeResult = repository.restoreBackup(parsed.payload, RestoreMode.MERGE).getOrThrow()

        val expected = setOf(
            durationConfig(docA.id, 100, 2000L),
            durationConfig(docB.id, 150, 2000L),
            newerLocalD,
            localOnlyC
        )
        val restored = musicRepo.getAllSnapshot()
        assertEquals(expected, restored.toSet())
        assertEquals(4, restored.size)
        assertEquals(4, mergeResult.summary.musicConfigsCount)

        val mergedAgain = repository.restoreBackup(parsed.payload, RestoreMode.MERGE).getOrThrow()
        assertEquals(4, mergedAgain.summary.musicConfigsCount)
        assertEquals(expected, musicRepo.getAllSnapshot().toSet())
    }

    private class FakeBackupFileGateway(
        private val filesByUri: MutableMap<String, File>,
        private val storageDir: File
    ) : BackupFileGateway {
        override suspend fun writeFileToUri(uriString: String, sourceFile: File): Result<Unit> = runCatching {
            val dest = File(storageDir, "exported_${uriString.hashCode()}.db")
            sourceFile.copyTo(dest, overwrite = true)
            filesByUri[uriString] = dest
        }

        override suspend fun copyUriToTempFile(
            uriString: String,
            destinationFile: File,
            maxBytes: Long
        ): Result<Unit> = runCatching {
            val source = filesByUri[uriString] ?: throw IOException("File not found: $uriString")
            if (source.length() > maxBytes) throw IOException("File too large")
            source.copyTo(destinationFile, overwrite = true)
        }
    }
}
