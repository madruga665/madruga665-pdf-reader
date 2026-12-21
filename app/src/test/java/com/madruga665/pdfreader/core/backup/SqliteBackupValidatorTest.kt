package com.madruga665.pdfreader.core.backup

import com.madruga665.pdfreader.core.annotations.AnnotationPalette
import com.madruga665.pdfreader.core.annotations.NormalizedPoint
import com.madruga665.pdfreader.core.annotations.PdfAnnotation
import com.madruga665.pdfreader.core.annotations.StrokeKind
import com.madruga665.pdfreader.core.database.JdbcSqliteDriver
import com.madruga665.pdfreader.core.database.PdfReaderDatabaseSchema
import com.madruga665.pdfreader.core.database.SqliteAppDatabase
import com.madruga665.pdfreader.core.model.AppThemeMode
import com.madruga665.pdfreader.core.model.FavoriteFolder
import com.madruga665.pdfreader.core.music.MeasureInputMode
import com.madruga665.pdfreader.core.music.MusicScrollMode
import com.madruga665.pdfreader.core.music.PdfMusicConfig
import com.madruga665.pdfreader.core.storage.SqliteAnnotationRepository
import com.madruga665.pdfreader.core.storage.SqliteMusicConfigRepository
import com.madruga665.pdfreader.core.storage.SqlitePdfDocumentStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.sql.DriverManager

class SqliteBackupValidatorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createValidator(dbFileName: String = "host.db"): Pair<SqliteAppDatabase, SqliteBackupValidator> {
        val hostFile = tempFolder.newFile(dbFileName)
        val db = SqliteAppDatabase(JdbcSqliteDriver(hostFile))
        return db to SqliteBackupValidator(db)
    }

    @Test
    fun `rejects empty file with EMPTY_FILE`() = runTest {
        val (db, validator) = createValidator("host_empty.db")
        db.use {
            val emptyFile = tempFolder.newFile("empty.db")
            val result = validator.validateAndRead(emptyFile)
            assertTrue(result is BackupParseResult.Failure)
            val failure = result as BackupParseResult.Failure
            assertEquals(BackupErrorReason.EMPTY_FILE, failure.reason)
            assertFalse(failure.message.contains("json", ignoreCase = true))
        }
    }

    @Test
    fun `rejects non-sqlite json or text file with INVALID_SQLITE_FILE`() = runTest {
        val (db, validator) = createValidator("host_text.db")
        db.use {
            val jsonFile = tempFolder.newFile("legacy_backup.json").apply {
                writeText("""{"schemaVersion":1,"appVersion":"1.0.0"}""")
            }
            val resultJson = validator.validateAndRead(jsonFile)
            assertTrue(resultJson is BackupParseResult.Failure)
            val failureJson = resultJson as BackupParseResult.Failure
            assertEquals(BackupErrorReason.INVALID_SQLITE_FILE, failureJson.reason)
            assertFalse(failureJson.message.contains("json", ignoreCase = true))

            val txtFile = tempFolder.newFile("notes.txt").apply {
                writeText("just plain text")
            }
            val resultTxt = validator.validateAndRead(txtFile)
            assertTrue(resultTxt is BackupParseResult.Failure)
            assertEquals(BackupErrorReason.INVALID_SQLITE_FILE, (resultTxt as BackupParseResult.Failure).reason)
        }
    }

    @Test
    fun `rejects corrupted sqlite file with CORRUPTED_DATABASE`() = runTest {
        val (db, validator) = createValidator("host_corrupt.db")
        db.use {
            val corruptFile = tempFolder.newFile("corrupt.db")
            val header = PdfReaderDatabaseSchema.SQLITE_MAGIC_HEADER
            val garbage = ByteArray(4096) { 0x5A }
            corruptFile.writeBytes(header + garbage)

            val result = validator.validateAndRead(corruptFile)
            assertTrue(result is BackupParseResult.Failure)
            assertEquals(BackupErrorReason.CORRUPTED_DATABASE, (result as BackupParseResult.Failure).reason)
        }
    }

    @Test
    fun `rejects sqlite database missing required tables with INVALID_STRUCTURE`() = runTest {
        val (db, validator) = createValidator("host_schema.db")
        db.use {
            val wrongSchemaFile = tempFolder.newFile("other_app.db")
            DriverManager.getConnection("jdbc:sqlite:${wrongSchemaFile.absolutePath}").use { conn ->
                conn.createStatement().use { st ->
                    st.execute("PRAGMA user_version = 1")
                    st.execute("CREATE TABLE notes (id INTEGER PRIMARY KEY, body TEXT)")
                }
            }

            val result = validator.validateAndRead(wrongSchemaFile)
            assertTrue(result is BackupParseResult.Failure)
            assertEquals(BackupErrorReason.INVALID_STRUCTURE, (result as BackupParseResult.Failure).reason)
        }
    }

    @Test
    fun `rejects unsupported schema version with UNSUPPORTED_SCHEMA_VERSION`() = runTest {
        val (db, validator) = createValidator("host_ver.db")
        db.use {
            val futureFile = tempFolder.newFile("future_v99.db")
            JdbcSqliteDriver(futureFile).use { futureDriver ->
                futureDriver.withConnection { conn ->
                    conn.execSQL("PRAGMA user_version = 99")
                }
            }

            val result = validator.validateAndRead(futureFile)
            assertTrue(result is BackupParseResult.Failure)
            assertEquals(BackupErrorReason.UNSUPPORTED_SCHEMA_VERSION, (result as BackupParseResult.Failure).reason)
        }
    }

    @Test
    fun `reads valid sqlite backup file and returns exact summary counts`() = runTest {
        val (db, validator) = createValidator("host_valid.db")
        db.use {
            val backupFile = tempFolder.newFile("valid_backup.db")
            SqliteAppDatabase(JdbcSqliteDriver(backupFile)).use { backupDb ->
                val store = SqlitePdfDocumentStore(backupDb)
                store.setGlobalDefaultSpeed(135.0f)
                store.setAppSetting(PdfReaderDatabaseSchema.SETTING_APP_VERSION, "1.0.0")
                store.setAppSetting(PdfReaderDatabaseSchema.SETTING_LAST_BACKUP_EXPORTED_AT, "1764100000000")

                val doc1 = store.registerOrOpenDocument("content://pdf/1.pdf", "1.pdf", 10, 1000L)
                store.saveCustomDocumentSpeed(doc1.documentUri, 160.0f)
                val doc2 = store.registerOrOpenDocument("content://pdf/2.pdf", "2.pdf", 5, 2000L)
                store.removeFromRecents(doc2.documentUri, deleteIfUnavailable = false) // isInRecents = false
                store.upsertFavoriteFolder(
                    FavoriteFolder("content://tree/books", "Books", "primary:Books", 3000L, 4)
                )
            }

            val result = validator.validateAndRead(backupFile)
            assertTrue(result is BackupParseResult.Success)
            val success = result as BackupParseResult.Success
            assertEquals(135.0f, success.summary.globalDefaultSpeedPxPerSec, 0.001f)
            assertEquals(2, success.summary.sessionsCount)
            assertEquals(1, success.summary.customSpeedsCount)
            assertEquals(1, success.summary.recentsCount)
            assertEquals(1, success.summary.favoriteFoldersCount)
            assertEquals(0, success.summary.annotationsCount)
            assertEquals(1764100000000L, success.summary.exportedAt)
            assertEquals("1.0.0", success.summary.appVersion)
        }
    }

    @Test
    fun `accepts legacy v1 backup without pdf_annotations table with zero annotationsCount`() = runTest {
        val (db, validator) = createValidator("host_v1.db")
        db.use {
            val v1File = tempFolder.newFile("legacy_v1_backup.db")
            JdbcSqliteDriver(v1File, initializeSchema = false).use { v1Driver ->
                v1Driver.withConnection { conn ->
                    PdfReaderDatabaseSchema.V1_DDL_STATEMENTS.forEach { sql -> conn.execSQL(sql) }
                    conn.execSQL("PRAGMA user_version = 1")
                    conn.execSQL(
                        """
                        INSERT INTO pdf_documents (
                            id, document_uri, file_name, page_count, current_page_index,
                            normalized_scroll_ratio, zoom_scale, preferred_speed_px_per_sec,
                            custom_default_speed_px_per_sec, last_accessed_at,
                            is_in_recents, is_available, created_at, updated_at
                        ) VALUES ('v1-doc', 'content://pdf/v1.pdf', 'v1.pdf', 8, 2, 0.25, 1.0, 90.0, NULL, 1000, 1, 1, 1000, 1000)
                        """.trimIndent()
                    )
                }
            }

            val result = validator.validateAndRead(v1File)
            assertTrue(result is BackupParseResult.Success)
            val success = result as BackupParseResult.Success
            assertEquals(1, success.payload.schemaVersion)
            assertEquals(1, success.summary.sessionsCount)
            assertEquals(0, success.summary.annotationsCount)
            assertTrue(success.payload.annotations.isEmpty())
        }
    }

    @Test
    fun `reads v2 backup annotations and returns accurate annotationsCount`() = runTest {
        val (db, validator) = createValidator("host_v2.db")
        db.use {
            val v2File = tempFolder.newFile("v2_with_annotations.db")
            SqliteAppDatabase(JdbcSqliteDriver(v2File)).use { backupDb ->
                val store = SqlitePdfDocumentStore(backupDb)
                val annRepo = SqliteAnnotationRepository(backupDb)
                val doc = store.registerOrOpenDocument("content://pdf/notes.pdf", "notes.pdf", 6, 1000L)
                annRepo.upsertAnnotations(
                    listOf(
                        PdfAnnotation.Stroke(
                            id = "ann-1",
                            documentId = doc.id,
                            pageIndex = 0,
                            kind = StrokeKind.PEN,
                            points = listOf(NormalizedPoint(0.1f, 0.2f, 0.6f)),
                            colorArgb = AnnotationPalette.INK_BLACK,
                            strokeWidthRatio = 0.0045f,
                            zOrder = 0,
                            createdAt = 1000L,
                            updatedAt = 1000L
                        ),
                        PdfAnnotation.TextNote(
                            id = "ann-2",
                            documentId = doc.id,
                            pageIndex = 1,
                            position = NormalizedPoint(0.4f, 0.5f),
                            text = "Ponto importante",
                            colorArgb = AnnotationPalette.REVIEW_RED,
                            fontSizeRatio = 0.028f,
                            zOrder = 0,
                            createdAt = 1010L,
                            updatedAt = 1010L
                        )
                    )
                )
            }

            val result = validator.validateAndRead(v2File)
            assertTrue(result is BackupParseResult.Success)
            val success = result as BackupParseResult.Success
            assertEquals(PdfReaderDatabaseSchema.SCHEMA_VERSION, success.payload.schemaVersion)
            assertEquals(2, success.summary.annotationsCount)
            assertEquals(2, success.payload.annotations.size)
            assertEquals(setOf("ann-1", "ann-2"), success.payload.annotations.map { it.id }.toSet())
        }
    }

    @Test
    fun `rejects v2 backup missing pdf_annotations table or required columns with INVALID_STRUCTURE`() = runTest {
        val (db, validator) = createValidator("host_v2_invalid.db")
        db.use {
            // Case 1: user_version = 2 but pdf_annotations table does not exist
            val missingTableFile = tempFolder.newFile("v2_missing_table.db")
            JdbcSqliteDriver(missingTableFile, initializeSchema = false).use { d ->
                d.withConnection { conn ->
                    PdfReaderDatabaseSchema.V1_DDL_STATEMENTS.forEach { sql -> conn.execSQL(sql) }
                    conn.execSQL("PRAGMA user_version = 2")
                }
            }
            val missingTableResult = validator.validateAndRead(missingTableFile)
            assertTrue(missingTableResult is BackupParseResult.Failure)
            assertEquals(BackupErrorReason.INVALID_STRUCTURE, (missingTableResult as BackupParseResult.Failure).reason)

            // Case 2: user_version = 2 with pdf_annotations missing required columns (e.g. payload_json)
            val missingColsFile = tempFolder.newFile("v2_missing_cols.db")
            JdbcSqliteDriver(missingColsFile, initializeSchema = false).use { d ->
                d.withConnection { conn ->
                    PdfReaderDatabaseSchema.V1_DDL_STATEMENTS.forEach { sql -> conn.execSQL(sql) }
                    conn.execSQL("CREATE TABLE pdf_annotations (id TEXT PRIMARY KEY NOT NULL, document_id TEXT NOT NULL)")
                    conn.execSQL("PRAGMA user_version = 2")
                }
            }
            val missingColsResult = validator.validateAndRead(missingColsFile)
            assertTrue(missingColsResult is BackupParseResult.Failure)
            assertEquals(BackupErrorReason.INVALID_STRUCTURE, (missingColsResult as BackupParseResult.Failure).reason)
        }
    }

    @Test
    fun `reads valid themeMode from backup app_settings into payload and summary`() = runTest {
        val (db, validator) = createValidator("host_theme_valid.db")
        db.use {
            val darkFile = tempFolder.newFile("backup_dark.db")
            SqliteAppDatabase(JdbcSqliteDriver(darkFile)).use { backupDb ->
                val store = SqlitePdfDocumentStore(backupDb)
                store.setThemeMode(AppThemeMode.DARK)
            }
            val darkResult = validator.validateAndRead(darkFile)
            assertTrue(darkResult is BackupParseResult.Success)
            val darkSuccess = darkResult as BackupParseResult.Success
            assertEquals(AppThemeMode.DARK, darkSuccess.payload.themeMode)
            assertEquals(AppThemeMode.DARK, darkSuccess.summary.themeMode)

            val lightFile = tempFolder.newFile("backup_light.db")
            SqliteAppDatabase(JdbcSqliteDriver(lightFile)).use { backupDb ->
                val store = SqlitePdfDocumentStore(backupDb)
                store.setAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE, "  LiGhT ")
            }
            val lightResult = validator.validateAndRead(lightFile)
            assertTrue(lightResult is BackupParseResult.Success)
            val lightSuccess = lightResult as BackupParseResult.Success
            assertEquals(AppThemeMode.LIGHT, lightSuccess.payload.themeMode)
            assertEquals(AppThemeMode.LIGHT, lightSuccess.summary.themeMode)
        }
    }

    @Test
    fun `accepts legacy v1 and v2 backups without theme_mode key defaulting to SYSTEM`() = runTest {
        val (db, validator) = createValidator("host_theme_legacy.db")
        db.use {
            val v1File = tempFolder.newFile("legacy_v1_no_theme.db")
            JdbcSqliteDriver(v1File, initializeSchema = false).use { d ->
                d.withConnection { conn ->
                    PdfReaderDatabaseSchema.V1_DDL_STATEMENTS.forEach { sql -> conn.execSQL(sql) }
                    conn.execSQL("PRAGMA user_version = 1")
                }
            }
            val v1Result = validator.validateAndRead(v1File)
            assertTrue(v1Result is BackupParseResult.Success)
            val v1Success = v1Result as BackupParseResult.Success
            assertEquals(AppThemeMode.SYSTEM, v1Success.payload.themeMode)
            assertEquals(AppThemeMode.SYSTEM, v1Success.summary.themeMode)

            val v2File = tempFolder.newFile("legacy_v2_no_theme.db")
            SqliteAppDatabase(JdbcSqliteDriver(v2File)).use { backupDb ->
                val store = SqlitePdfDocumentStore(backupDb)
                store.setGlobalDefaultSpeed(125.0f)
            }
            val v2Result = validator.validateAndRead(v2File)
            assertTrue(v2Result is BackupParseResult.Success)
            val v2Success = v2Result as BackupParseResult.Success
            assertEquals(AppThemeMode.SYSTEM, v2Success.payload.themeMode)
            assertEquals(AppThemeMode.SYSTEM, v2Success.summary.themeMode)
        }
    }

    @Test
    fun `accepts backup with empty or corrupted theme_mode value defaulting to SYSTEM`() = runTest {
        val (db, validator) = createValidator("host_theme_corrupt.db")
        db.use {
            val emptyThemeFile = tempFolder.newFile("backup_empty_theme.db")
            SqliteAppDatabase(JdbcSqliteDriver(emptyThemeFile)).use { backupDb ->
                val store = SqlitePdfDocumentStore(backupDb)
                store.setAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE, "   ")
            }
            val emptyResult = validator.validateAndRead(emptyThemeFile)
            assertTrue(emptyResult is BackupParseResult.Success)
            assertEquals(AppThemeMode.SYSTEM, (emptyResult as BackupParseResult.Success).payload.themeMode)
            assertEquals(AppThemeMode.SYSTEM, emptyResult.summary.themeMode)

            val invalidThemeFile = tempFolder.newFile("backup_invalid_theme.db")
            SqliteAppDatabase(JdbcSqliteDriver(invalidThemeFile)).use { backupDb ->
                val store = SqlitePdfDocumentStore(backupDb)
                store.setAppSetting(PdfReaderDatabaseSchema.SETTING_THEME_MODE, "corrupted_theme_xyz")
            }
            val invalidResult = validator.validateAndRead(invalidThemeFile)
            assertTrue(invalidResult is BackupParseResult.Success)
            assertEquals(AppThemeMode.SYSTEM, (invalidResult as BackupParseResult.Success).payload.themeMode)
            assertEquals(AppThemeMode.SYSTEM, invalidResult.summary.themeMode)
        }
    }

    private val v3DocumentInsert = """
        INSERT INTO pdf_documents (
            id, document_uri, file_name, page_count, current_page_index,
            normalized_scroll_ratio, zoom_scale, preferred_speed_px_per_sec,
            custom_default_speed_px_per_sec, last_accessed_at,
            is_in_recents, is_available, created_at, updated_at
        ) VALUES (?, ?, 'doc.pdf', 8, 0, 0.0, 1.0, 90.0, NULL, 1000, 1, 1, 1000, 1000)
    """.trimIndent()

    @Test
    fun `reads v3 backup music configs into payload and summary`() = runTest {
        val (db, validator) = createValidator("host_v3.db")
        db.use {
            val v3File = tempFolder.newFile("v3_with_music.db")
            val expected = mutableListOf<PdfMusicConfig>()
            SqliteAppDatabase(JdbcSqliteDriver(v3File)).use { backupDb ->
                val store = SqlitePdfDocumentStore(backupDb)
                val musicRepo = SqliteMusicConfigRepository(backupDb)
                val docA = store.registerOrOpenDocument("content://pdf/a.pdf", "a.pdf", 4, 1000L)
                val docB = store.registerOrOpenDocument("content://pdf/b.pdf", "b.pdf", 4, 1000L)
                expected += PdfMusicConfig(
                    documentId = docA.id,
                    activeMode = MusicScrollMode.BPM,
                    bpm = 96.5,
                    beatsPerBar = 3.0,
                    timeSignatureLabel = "3/4",
                    measureInputMode = MeasureInputMode.TOTAL_BARS,
                    totalBars = 64,
                    createdAt = 1000L,
                    updatedAt = 2000L
                )
                expected += PdfMusicConfig(
                    documentId = docB.id,
                    activeMode = MusicScrollMode.MANUAL,
                    durationSeconds = 225,
                    createdAt = 1000L,
                    updatedAt = 3000L
                )
                expected.forEach { musicRepo.upsert(it) }
            }

            val result = validator.validateAndRead(v3File)
            assertTrue(result is BackupParseResult.Success)
            val success = result as BackupParseResult.Success
            assertEquals(3, success.payload.schemaVersion)
            assertEquals(expected.toSet(), success.payload.musicConfigs.toSet())
            assertEquals(2, success.summary.musicConfigsCount)
        }
    }

    @Test
    fun `accepts v1 and v2 backups without music table with empty musicConfigs`() = runTest {
        val (db, validator) = createValidator("host_v1_v2_music.db")
        db.use {
            listOf(1, 2).forEach { version ->
                val legacyFile = tempFolder.newFile("legacy_v${version}_music.db")
                JdbcSqliteDriver(legacyFile, initializeSchema = false).use { d ->
                    d.withConnection { conn ->
                        PdfReaderDatabaseSchema.V1_DDL_STATEMENTS.forEach { sql -> conn.execSQL(sql) }
                        if (version >= 2) PdfReaderDatabaseSchema.V2_DDL_STATEMENTS.forEach { sql -> conn.execSQL(sql) }
                        conn.execSQL("PRAGMA user_version = $version")
                        conn.execSQL(v3DocumentInsert, arrayOf("legacy-doc", "content://pdf/legacy.pdf"))
                    }
                }

                val result = validator.validateAndRead(legacyFile)
                assertTrue("v$version should be accepted", result is BackupParseResult.Success)
                val success = result as BackupParseResult.Success
                assertEquals(version, success.payload.schemaVersion)
                assertTrue(success.payload.musicConfigs.isEmpty())
                assertEquals(0, success.summary.musicConfigsCount)
                assertEquals(1, success.summary.sessionsCount)
            }
        }
    }

    @Test
    fun `rejects user_version 4 with UNSUPPORTED_SCHEMA_VERSION`() = runTest {
        val (db, validator) = createValidator("host_v4.db")
        db.use {
            val v4File = tempFolder.newFile("future_v4.db")
            JdbcSqliteDriver(v4File).use { d ->
                d.withConnection { conn -> conn.execSQL("PRAGMA user_version = 4") }
            }

            val result = validator.validateAndRead(v4File)
            assertTrue(result is BackupParseResult.Failure)
            assertEquals(BackupErrorReason.UNSUPPORTED_SCHEMA_VERSION, (result as BackupParseResult.Failure).reason)
        }
    }

    @Test
    fun `rejects v3 backup missing music table or required columns with INVALID_STRUCTURE`() = runTest {
        val (db, validator) = createValidator("host_v3_invalid.db")
        db.use {
            val missingTableFile = tempFolder.newFile("v3_missing_music_table.db")
            JdbcSqliteDriver(missingTableFile, initializeSchema = false).use { d ->
                d.withConnection { conn ->
                    PdfReaderDatabaseSchema.V1_DDL_STATEMENTS.forEach { sql -> conn.execSQL(sql) }
                    PdfReaderDatabaseSchema.V2_DDL_STATEMENTS.forEach { sql -> conn.execSQL(sql) }
                    conn.execSQL("PRAGMA user_version = 3")
                }
            }
            val missingTableResult = validator.validateAndRead(missingTableFile)
            assertTrue(missingTableResult is BackupParseResult.Failure)
            assertEquals(BackupErrorReason.INVALID_STRUCTURE, (missingTableResult as BackupParseResult.Failure).reason)

            val missingColsFile = tempFolder.newFile("v3_missing_music_cols.db")
            JdbcSqliteDriver(missingColsFile, initializeSchema = false).use { d ->
                d.withConnection { conn ->
                    PdfReaderDatabaseSchema.V1_DDL_STATEMENTS.forEach { sql -> conn.execSQL(sql) }
                    PdfReaderDatabaseSchema.V2_DDL_STATEMENTS.forEach { sql -> conn.execSQL(sql) }
                    conn.execSQL("CREATE TABLE pdf_music_configs (document_id TEXT PRIMARY KEY NOT NULL, active_mode TEXT)")
                    conn.execSQL("PRAGMA user_version = 3")
                }
            }
            val missingColsResult = validator.validateAndRead(missingColsFile)
            assertTrue(missingColsResult is BackupParseResult.Failure)
            assertEquals(BackupErrorReason.INVALID_STRUCTURE, (missingColsResult as BackupParseResult.Failure).reason)
        }
    }

    @Test
    fun `drops out of range or inconsistent music config rows from v3 backup`() = runTest {
        val (db, validator) = createValidator("host_v3_rows.db")
        db.use {
            val v3File = tempFolder.newFile("v3_bad_rows.db")
            JdbcSqliteDriver(v3File, initializeSchema = false).use { d ->
                d.withConnection { conn ->
                    PdfReaderDatabaseSchema.V1_DDL_STATEMENTS.forEach { sql -> conn.execSQL(sql) }
                    PdfReaderDatabaseSchema.V2_DDL_STATEMENTS.forEach { sql -> conn.execSQL(sql) }
                    conn.execSQL(
                        """
                        CREATE TABLE pdf_music_configs (
                            document_id TEXT PRIMARY KEY NOT NULL,
                            active_mode TEXT NOT NULL,
                            bpm REAL NULL,
                            beats_per_bar REAL NULL,
                            time_signature_label TEXT NULL,
                            measure_input_mode TEXT NULL,
                            total_bars INTEGER NULL,
                            bars_per_page REAL NULL,
                            duration_seconds INTEGER NULL,
                            created_at INTEGER NOT NULL,
                            updated_at INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    conn.execSQL("PRAGMA user_version = 3")
                    listOf("good", "slow", "incomplete").forEach { id ->
                        conn.execSQL(v3DocumentInsert, arrayOf(id, "content://pdf/$id.pdf"))
                    }
                    conn.execSQL(
                        "INSERT INTO pdf_music_configs (document_id, active_mode, duration_seconds, created_at, updated_at) " +
                            "VALUES ('good', 'DURATION', 120, 1000, 2000)"
                    )
                    conn.execSQL(
                        "INSERT INTO pdf_music_configs (document_id, active_mode, bpm, created_at, updated_at) " +
                            "VALUES ('slow', 'MANUAL', 10.0, 1000, 2000)"
                    )
                    conn.execSQL(
                        "INSERT INTO pdf_music_configs (document_id, active_mode, created_at, updated_at) " +
                            "VALUES ('incomplete', 'BPM', 1000, 2000)"
                    )
                }
            }

            val result = validator.validateAndRead(v3File)
            assertTrue(result is BackupParseResult.Success)
            val success = result as BackupParseResult.Success
            assertEquals(
                listOf(
                    PdfMusicConfig(
                        documentId = "good",
                        activeMode = MusicScrollMode.DURATION,
                        durationSeconds = 120,
                        createdAt = 1000L,
                        updatedAt = 2000L
                    )
                ),
                success.payload.musicConfigs
            )
            assertEquals(3, success.summary.sessionsCount)
        }
    }
}
