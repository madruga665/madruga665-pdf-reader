package com.madruga665.pdfreader.core.database

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PdfReaderDatabaseSchemaTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `creates all required tables indices and sets user_version to 3`() = runTest {
        val dbFile = tempFolder.newFile("schema_test.db")
        JdbcSqliteDriver(dbFile).use { driver ->
            driver.withConnection { conn ->
                val userVersion = conn.rawQuery("PRAGMA user_version").use { cursor ->
                    assertTrue(cursor.moveToNext())
                    cursor.getInt(0)
                }
                assertEquals(3, PdfReaderDatabaseSchema.SCHEMA_VERSION)
                assertEquals(PdfReaderDatabaseSchema.SCHEMA_VERSION, userVersion)

                val tables = mutableSetOf<String>()
                conn.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
                    while (cursor.moveToNext()) {
                        tables.add(cursor.getString(0))
                    }
                }
                assertTrue(tables.containsAll(PdfReaderDatabaseSchema.REQUIRED_TABLES))
                assertTrue(tables.contains(PdfReaderDatabaseSchema.TABLE_PDF_ANNOTATIONS))

                val annotationColumns = mutableSetOf<String>()
                conn.rawQuery("PRAGMA table_info(${PdfReaderDatabaseSchema.TABLE_PDF_ANNOTATIONS})").use { cursor ->
                    while (cursor.moveToNext()) {
                        annotationColumns.add(cursor.getString(1))
                    }
                }
                assertTrue(annotationColumns.containsAll(PdfReaderDatabaseSchema.REQUIRED_PDF_ANNOTATIONS_COLUMNS))

                val indices = mutableSetOf<String>()
                conn.rawQuery("SELECT name FROM sqlite_master WHERE type = 'index'").use { cursor ->
                    while (cursor.moveToNext()) {
                        indices.add(cursor.getString(0))
                    }
                }
                assertTrue(indices.contains("idx_pdf_documents_recents"))
                assertTrue(indices.contains("idx_pdf_documents_file_name"))
                assertTrue(indices.contains("idx_favorite_folders_pinned"))
                assertTrue(indices.contains("idx_pdf_annotations_doc_page"))
                assertTrue(indices.contains("idx_pdf_annotations_doc"))
            }
        }
    }

    @Test
    fun `enforces unique document_uri constraint`() = runTest {
        val dbFile = tempFolder.newFile("unique_uri.db")
        JdbcSqliteDriver(dbFile).use { driver ->
            driver.withConnection { conn ->
                conn.execSQL(
                    """
                    INSERT INTO pdf_documents (
                        id, document_uri, file_name, page_count, current_page_index,
                        normalized_scroll_ratio, zoom_scale, preferred_speed_px_per_sec,
                        custom_default_speed_px_per_sec, last_accessed_at,
                        is_in_recents, is_available, created_at, updated_at
                    ) VALUES (?, ?, ?, 5, 0, 0.0, 1.0, 90.0, NULL, 1000, 1, 1, 1000, 1000)
                    """.trimIndent(),
                    arrayOf("id-1", "content://doc/a.pdf", "a.pdf")
                )

                try {
                    conn.execSQL(
                        """
                        INSERT INTO pdf_documents (
                            id, document_uri, file_name, page_count, current_page_index,
                            normalized_scroll_ratio, zoom_scale, preferred_speed_px_per_sec,
                            custom_default_speed_px_per_sec, last_accessed_at,
                            is_in_recents, is_available, created_at, updated_at
                        ) VALUES (?, ?, ?, 5, 0, 0.0, 1.0, 90.0, NULL, 1001, 1, 1, 1001, 1001)
                        """.trimIndent(),
                        arrayOf("id-2", "content://doc/a.pdf", "a.pdf")
                    )
                    fail("Expected UNIQUE constraint violation for duplicate document_uri")
                } catch (expected: Exception) {
                    assertTrue(expected.message?.contains("UNIQUE", ignoreCase = true) == true)
                }
            }
        }
    }

    @Test
    fun `enforces check constraints on speed zoom ratio page_count and boolean flags`() = runTest {
        val dbFile = tempFolder.newFile("check_constraints.db")
        JdbcSqliteDriver(dbFile).use { driver ->
            driver.withConnection { conn ->
                val invalidStatements = listOf(
                    // preferred_speed out of range (> 500)
                    """INSERT INTO pdf_documents VALUES ('id1', 'uri1', 'a.pdf', 1, 0, 0.0, 1.0, 600.0, NULL, 1, 1, 1, 1, 1)""",
                    // custom_default_speed out of range (< 10)
                    """INSERT INTO pdf_documents VALUES ('id2', 'uri2', 'a.pdf', 1, 0, 0.0, 1.0, 90.0, 5.0, 1, 1, 1, 1, 1)""",
                    // zoom_scale out of range (> 4.0)
                    """INSERT INTO pdf_documents VALUES ('id3', 'uri3', 'a.pdf', 1, 0, 0.0, 5.0, 90.0, NULL, 1, 1, 1, 1, 1)""",
                    // normalized_scroll_ratio out of range (> 1.0)
                    """INSERT INTO pdf_documents VALUES ('id4', 'uri4', 'a.pdf', 1, 0, 1.5, 1.0, 90.0, NULL, 1, 1, 1, 1, 1)""",
                    // page_count < 1
                    """INSERT INTO pdf_documents VALUES ('id5', 'uri5', 'a.pdf', 0, 0, 0.0, 1.0, 90.0, NULL, 1, 1, 1, 1, 1)""",
                    // is_available not in (0, 1)
                    """INSERT INTO pdf_documents VALUES ('id6', 'uri6', 'a.pdf', 1, 0, 0.0, 1.0, 90.0, NULL, 1, 1, 2, 1, 1)"""
                )

                invalidStatements.forEach { sql ->
                    try {
                        conn.execSQL(sql)
                        fail("Expected CHECK constraint failure for SQL: $sql")
                    } catch (expected: Exception) {
                        assertTrue(expected.message?.contains("CHECK", ignoreCase = true) == true)
                    }
                }
            }
        }
    }

    @Test
    fun `rolls back transaction on failure`() = runTest {
        val dbFile = tempFolder.newFile("rollback.db")
        JdbcSqliteDriver(dbFile).use { driver ->
            driver.withConnection { conn ->
                try {
                    conn.inTransaction { tx ->
                        tx.execSQL(
                            "INSERT INTO app_settings (key, value) VALUES (?, ?)",
                            arrayOf("k1", "v1")
                        )
                        throw IllegalStateException("Boom")
                    }
                    fail("Expected exception")
                } catch (_: IllegalStateException) {
                    // Expected
                }

                val count = conn.rawQuery("SELECT COUNT(*) FROM app_settings").use { cursor ->
                    assertTrue(cursor.moveToNext())
                    cursor.getInt(0)
                }
                assertEquals(0, count)
            }
        }
    }

    @Test
    fun `enforces check constraints on pdf_annotations columns`() = runTest {
        val dbFile = tempFolder.newFile("annotations_check_constraints.db")
        JdbcSqliteDriver(dbFile).use { driver ->
            driver.withConnection { conn ->
                conn.execSQL(
                    """
                    INSERT INTO pdf_documents (
                        id, document_uri, file_name, page_count, current_page_index,
                        normalized_scroll_ratio, zoom_scale, preferred_speed_px_per_sec,
                        custom_default_speed_px_per_sec, last_accessed_at,
                        is_in_recents, is_available, created_at, updated_at
                    ) VALUES ('doc-1', 'content://doc/check.pdf', 'check.pdf', 5, 0, 0.0, 1.0, 90.0, NULL, 1000, 1, 1, 1000, 1000)
                    """.trimIndent()
                )

                val invalidStatements = listOf(
                    // page_index < 0
                    """INSERT INTO pdf_annotations VALUES ('a1', 'doc-1', -1, 'PEN', -16777216, 0.005, 1.0, '{"points":[[0.1,0.1]]}', 0, 1000, 1000)""",
                    // invalid annotation_type
                    """INSERT INTO pdf_annotations VALUES ('a2', 'doc-1', 0, 'INVALID', -16777216, 0.005, 1.0, '{"points":[[0.1,0.1]]}', 0, 1000, 1000)""",
                    // stroke_width_ratio == 0.0 (must be > 0.0)
                    """INSERT INTO pdf_annotations VALUES ('a3', 'doc-1', 0, 'PEN', -16777216, 0.0, 1.0, '{"points":[[0.1,0.1]]}', 0, 1000, 1000)""",
                    // stroke_width_ratio > 0.15
                    """INSERT INTO pdf_annotations VALUES ('a4', 'doc-1', 0, 'PEN', -16777216, 0.20, 1.0, '{"points":[[0.1,0.1]]}', 0, 1000, 1000)""",
                    // opacity == 0.0 (must be > 0.0)
                    """INSERT INTO pdf_annotations VALUES ('a5', 'doc-1', 0, 'HIGHLIGHTER', -16777216, 0.028, 0.0, '{"points":[[0.1,0.1]]}', 0, 1000, 1000)""",
                    // opacity > 1.0
                    """INSERT INTO pdf_annotations VALUES ('a6', 'doc-1', 0, 'HIGHLIGHTER', -16777216, 0.028, 1.2, '{"points":[[0.1,0.1]]}', 0, 1000, 1000)""",
                    // z_order < 0
                    """INSERT INTO pdf_annotations VALUES ('a7', 'doc-1', 0, 'PEN', -16777216, 0.005, 1.0, '{"points":[[0.1,0.1]]}', -1, 1000, 1000)"""
                )

                invalidStatements.forEach { sql ->
                    try {
                        conn.execSQL(sql)
                        fail("Expected CHECK constraint failure for SQL: $sql")
                    } catch (expected: Exception) {
                        assertTrue(expected.message?.contains("CHECK", ignoreCase = true) == true)
                    }
                }
            }
        }
    }

    @Test
    fun `enforces foreign key ON DELETE CASCADE when deleting pdf_documents row`() = runTest {
        val dbFile = tempFolder.newFile("annotations_cascade.db")
        JdbcSqliteDriver(dbFile).use { driver ->
            driver.withConnection { conn ->
                conn.execSQL(
                    """
                    INSERT INTO pdf_documents (
                        id, document_uri, file_name, page_count, current_page_index,
                        normalized_scroll_ratio, zoom_scale, preferred_speed_px_per_sec,
                        custom_default_speed_px_per_sec, last_accessed_at,
                        is_in_recents, is_available, created_at, updated_at
                    ) VALUES ('doc-1', 'content://doc/one.pdf', 'one.pdf', 3, 0, 0.0, 1.0, 90.0, NULL, 1000, 1, 1, 1000, 1000)
                    """.trimIndent()
                )
                conn.execSQL(
                    """
                    INSERT INTO pdf_documents (
                        id, document_uri, file_name, page_count, current_page_index,
                        normalized_scroll_ratio, zoom_scale, preferred_speed_px_per_sec,
                        custom_default_speed_px_per_sec, last_accessed_at,
                        is_in_recents, is_available, created_at, updated_at
                    ) VALUES ('doc-2', 'content://doc/two.pdf', 'two.pdf', 3, 0, 0.0, 1.0, 90.0, NULL, 2000, 1, 1, 2000, 2000)
                    """.trimIndent()
                )

                // Orphan insert must fail FK constraint
                try {
                    conn.execSQL(
                        """INSERT INTO pdf_annotations VALUES ('orphan', 'missing-doc', 0, 'PEN', -16777216, 0.005, 1.0, '{"points":[[0.2,0.2]]}', 0, 1000, 1000)"""
                    )
                    fail("Expected FOREIGN KEY constraint violation for unknown document_id")
                } catch (expected: Exception) {
                    assertTrue(expected.message?.contains("FOREIGN KEY", ignoreCase = true) == true)
                }

                conn.execSQL(
                    """INSERT INTO pdf_annotations VALUES ('a1', 'doc-1', 0, 'PEN', -16777216, 0.005, 1.0, '{"points":[[0.2,0.2]]}', 0, 1000, 1000)"""
                )
                conn.execSQL(
                    """INSERT INTO pdf_annotations VALUES ('a2', 'doc-1', 1, 'TEXT', -16777216, 0.005, 1.0, '{"position":[0.1,0.2],"text":"ok","fontSizeRatio":0.028,"maxWidthRatio":0.45}', 1, 1001, 1001)"""
                )
                conn.execSQL(
                    """INSERT INTO pdf_annotations VALUES ('b1', 'doc-2', 0, 'LINE', -65536, 0.005, 1.0, '{"start":[0.1,0.1],"end":[0.9,0.9]}', 0, 1002, 1002)"""
                )

                conn.execSQL("DELETE FROM pdf_documents WHERE id = ?", arrayOf("doc-1"))

                val doc1Count = conn.rawQuery(
                    "SELECT COUNT(*) FROM pdf_annotations WHERE document_id = ?",
                    arrayOf("doc-1")
                ).use { cursor ->
                    assertTrue(cursor.moveToNext())
                    cursor.getInt(0)
                }
                val doc2Count = conn.rawQuery(
                    "SELECT COUNT(*) FROM pdf_annotations WHERE document_id = ?",
                    arrayOf("doc-2")
                ).use { cursor ->
                    assertTrue(cursor.moveToNext())
                    cursor.getInt(0)
                }

                assertEquals(0, doc1Count)
                assertEquals(1, doc2Count)
            }
        }
    }

    @Test
    fun `migrates v1 database to v2 non-destructively preserving all existing rows`() = runTest {
        val dbFile = tempFolder.newFile("migrate_v1_to_v2.db")
        JdbcSqliteDriver(dbFile, initializeSchema = false).use { driver ->
            driver.withConnection { conn ->
                // Bootstrap a pure v1 schema without pdf_annotations
                PdfReaderDatabaseSchema.V1_DDL_STATEMENTS.forEach { sql ->
                    conn.execSQL(sql)
                }
                conn.execSQL("PRAGMA user_version = 1")

                // Seed pre-existing v1 data across all 3 tables
                conn.execSQL(
                    """
                    INSERT INTO pdf_documents (
                        id, document_uri, file_name, page_count, current_page_index,
                        normalized_scroll_ratio, zoom_scale, preferred_speed_px_per_sec,
                        custom_default_speed_px_per_sec, last_accessed_at,
                        is_in_recents, is_available, created_at, updated_at
                    ) VALUES ('v1-doc-id', 'content://doc/v1.pdf', 'v1.pdf', 20, 7, 0.35, 1.5, 140.0, 165.0, 5000, 1, 1, 1000, 5000)
                    """.trimIndent()
                )
                conn.execSQL(
                    """
                    INSERT INTO favorite_folders (
                        tree_uri, display_name, path_summary, pinned_timestamp, cached_file_count
                    ) VALUES ('content://tree/study', 'Study', 'primary:Study', 4000, 12)
                    """.trimIndent()
                )
                conn.execSQL(
                    "INSERT INTO app_settings (key, value) VALUES (?, ?)",
                    arrayOf(PdfReaderDatabaseSchema.SETTING_GLOBAL_DEFAULT_SPEED, "125.0")
                )

                // Run v1 -> v2 migration
                PdfReaderDatabaseSchema.migrateSchema(conn, oldVersion = 1, newVersion = 2)

                // Running migration again must be idempotent
                PdfReaderDatabaseSchema.migrateSchema(conn, oldVersion = 1, newVersion = 2)

                val userVersion = conn.rawQuery("PRAGMA user_version").use { cursor ->
                    assertTrue(cursor.moveToNext())
                    cursor.getInt(0)
                }
                assertEquals(2, userVersion)

                // Verify all v1 data was preserved intact
                conn.rawQuery(
                    "SELECT id, document_uri, file_name, current_page_index, custom_default_speed_px_per_sec FROM pdf_documents"
                ).use { cursor ->
                    assertTrue(cursor.moveToNext())
                    assertEquals("v1-doc-id", cursor.getString(0))
                    assertEquals("content://doc/v1.pdf", cursor.getString(1))
                    assertEquals("v1.pdf", cursor.getString(2))
                    assertEquals(7, cursor.getInt(3))
                    assertEquals(165.0f, cursor.getFloatOrNull(4) ?: 0f, 0.001f)
                }

                val foldersCount = conn.rawQuery("SELECT COUNT(*) FROM favorite_folders").use { cursor ->
                    assertTrue(cursor.moveToNext())
                    cursor.getInt(0)
                }
                assertEquals(1, foldersCount)

                val globalSpeed = conn.rawQuery(
                    "SELECT value FROM app_settings WHERE key = ?",
                    arrayOf(PdfReaderDatabaseSchema.SETTING_GLOBAL_DEFAULT_SPEED)
                ).use { cursor ->
                    assertTrue(cursor.moveToNext())
                    cursor.getString(0)
                }
                assertEquals("125.0", globalSpeed)

                // Verify pdf_annotations table and indices exist and accept inserts linked to v1-doc-id
                conn.execSQL(
                    """INSERT INTO pdf_annotations VALUES ('migrated-ann', 'v1-doc-id', 3, 'ARROW', -23296, 0.005, 1.0, '{"start":[0.1,0.2],"end":[0.7,0.8]}', 0, 6000, 6000)"""
                )
                val annCount = conn.rawQuery("SELECT COUNT(*) FROM pdf_annotations").use { cursor ->
                    assertTrue(cursor.moveToNext())
                    cursor.getInt(0)
                }
                assertEquals(1, annCount)
            }
        }
    }

    @Test
    fun `migrates populated v2 database to v3 without losing data`() = runTest {
        val dbFile = tempFolder.newFile("migrate_v2_to_v3.db")
        JdbcSqliteDriver(dbFile, initializeSchema = false).use { driver ->
            driver.withConnection { conn ->
                (PdfReaderDatabaseSchema.V1_DDL_STATEMENTS + PdfReaderDatabaseSchema.V2_DDL_STATEMENTS).forEach { sql ->
                    conn.execSQL(sql)
                }
                conn.execSQL("PRAGMA user_version = 2")

                conn.execSQL(
                    """
                    INSERT INTO pdf_documents (
                        id, document_uri, file_name, page_count, current_page_index,
                        normalized_scroll_ratio, zoom_scale, preferred_speed_px_per_sec,
                        custom_default_speed_px_per_sec, last_accessed_at,
                        is_in_recents, is_available, created_at, updated_at
                    ) VALUES ('v2-doc', 'content://doc/v2.pdf', 'v2.pdf', 12, 4, 0.4, 2.0, 120.0, 150.0, 5000, 1, 1, 1000, 5000)
                    """.trimIndent()
                )
                conn.execSQL(
                    """INSERT INTO pdf_annotations VALUES ('ann-1', 'v2-doc', 2, 'PEN', -16777216, 0.01, 1.0, '{"points":[]}', 0, 6000, 6000)"""
                )
                conn.execSQL(
                    """
                    INSERT INTO favorite_folders (
                        tree_uri, display_name, path_summary, pinned_timestamp, cached_file_count
                    ) VALUES ('content://tree/scores', 'Scores', 'primary:Scores', 4000, 3)
                    """.trimIndent()
                )
                conn.execSQL(
                    "INSERT INTO app_settings (key, value) VALUES (?, ?)",
                    arrayOf(PdfReaderDatabaseSchema.SETTING_THEME_MODE, "dark")
                )

                PdfReaderDatabaseSchema.migrateSchema(conn, oldVersion = 2, newVersion = 3)
                PdfReaderDatabaseSchema.migrateSchema(conn, oldVersion = 2, newVersion = 3)

                val userVersion = conn.rawQuery("PRAGMA user_version").use { cursor ->
                    assertTrue(cursor.moveToNext())
                    cursor.getInt(0)
                }
                assertEquals(3, userVersion)

                conn.rawQuery(
                    "SELECT file_name, current_page_index, custom_default_speed_px_per_sec, zoom_scale FROM pdf_documents WHERE id = 'v2-doc'"
                ).use { cursor ->
                    assertTrue(cursor.moveToNext())
                    assertEquals("v2.pdf", cursor.getString(0))
                    assertEquals(4, cursor.getInt(1))
                    assertEquals(150.0f, cursor.getFloatOrNull(2) ?: 0f, 0.001f)
                    assertEquals(2.0, cursor.getDouble(3), 0.001)
                }
                assertEquals(1, countRows(conn, "pdf_annotations"))
                assertEquals(1, countRows(conn, "favorite_folders"))
                conn.rawQuery(
                    "SELECT value FROM app_settings WHERE key = ?",
                    arrayOf(PdfReaderDatabaseSchema.SETTING_THEME_MODE)
                ).use { cursor ->
                    assertTrue(cursor.moveToNext())
                    assertEquals("dark", cursor.getString(0))
                }

                val tables = mutableSetOf<String>()
                conn.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
                    while (cursor.moveToNext()) tables.add(cursor.getString(0))
                }
                assertTrue(tables.contains(PdfReaderDatabaseSchema.TABLE_PDF_MUSIC_CONFIGS))
                assertEquals(0, countRows(conn, PdfReaderDatabaseSchema.TABLE_PDF_MUSIC_CONFIGS))

                val musicColumns = mutableSetOf<String>()
                conn.rawQuery("PRAGMA table_info(${PdfReaderDatabaseSchema.TABLE_PDF_MUSIC_CONFIGS})").use { cursor ->
                    while (cursor.moveToNext()) musicColumns.add(cursor.getString(1))
                }
                assertEquals(PdfReaderDatabaseSchema.REQUIRED_PDF_MUSIC_CONFIGS_COLUMNS, musicColumns)
            }
        }
    }

    @Test
    fun `required tables for version 3 include pdf_music_configs`() {
        assertTrue(
            PdfReaderDatabaseSchema.requiredTablesForVersion(3)
                .contains(PdfReaderDatabaseSchema.TABLE_PDF_MUSIC_CONFIGS)
        )
        assertTrue(
            !PdfReaderDatabaseSchema.requiredTablesForVersion(2)
                .contains(PdfReaderDatabaseSchema.TABLE_PDF_MUSIC_CONFIGS)
        )
        assertTrue(PdfReaderDatabaseSchema.REQUIRED_TABLES.contains(PdfReaderDatabaseSchema.TABLE_PDF_MUSIC_CONFIGS))
    }

    @Test
    fun `pdf_music_configs cascades on document delete and enforces checks`() = runTest {
        val dbFile = tempFolder.newFile("music_configs.db")
        JdbcSqliteDriver(dbFile).use { driver ->
            driver.withConnection { conn ->
                conn.execSQL(
                    """
                    INSERT INTO pdf_documents (
                        id, document_uri, file_name, page_count, current_page_index,
                        normalized_scroll_ratio, zoom_scale, preferred_speed_px_per_sec,
                        custom_default_speed_px_per_sec, last_accessed_at,
                        is_in_recents, is_available, created_at, updated_at
                    ) VALUES ('doc-a', 'content://doc/a.pdf', 'a.pdf', 3, 0, 0.0, 1.0, 90.0, NULL, 1000, 1, 1, 1000, 1000)
                    """.trimIndent()
                )
                conn.execSQL(
                    """
                    INSERT INTO pdf_music_configs (
                        document_id, active_mode, bpm, beats_per_bar, time_signature_label,
                        measure_input_mode, total_bars, bars_per_page, duration_seconds, created_at, updated_at
                    ) VALUES ('doc-a', 'BPM', 120.0, 4.0, '4/4', 'TOTAL_BARS', 90, NULL, NULL, 1000, 1000)
                    """.trimIndent()
                )
                assertEquals(1, countRows(conn, PdfReaderDatabaseSchema.TABLE_PDF_MUSIC_CONFIGS))

                val invalidInserts = listOf(
                    "('doc-a', 'BPM', 10.0, 4.0, NULL, 'TOTAL_BARS', 90, NULL, NULL, 1, 1)",
                    "('doc-a', 'OTHER', NULL, NULL, NULL, NULL, NULL, NULL, NULL, 1, 1)",
                    "('doc-a', 'DURATION', NULL, NULL, NULL, NULL, NULL, NULL, 4, 1, 1)",
                    "('doc-a', 'BPM', 120.0, 4.0, NULL, 'BARS_PER_PAGE', NULL, 0.0, NULL, 1, 1)",
                    "('missing-doc', 'MANUAL', NULL, NULL, NULL, NULL, NULL, NULL, NULL, 1, 1)"
                )
                for (values in invalidInserts) {
                    try {
                        conn.execSQL(
                            """
                            INSERT OR REPLACE INTO pdf_music_configs (
                                document_id, active_mode, bpm, beats_per_bar, time_signature_label,
                                measure_input_mode, total_bars, bars_per_page, duration_seconds, created_at, updated_at
                            ) VALUES $values
                            """.trimIndent()
                        )
                        fail("Expected constraint failure for $values")
                    } catch (_: Exception) {
                    }
                }

                conn.execSQL("DELETE FROM pdf_documents WHERE id = 'doc-a'")
                assertEquals(0, countRows(conn, PdfReaderDatabaseSchema.TABLE_PDF_MUSIC_CONFIGS))
            }
        }
    }

    private fun countRows(conn: SqliteConnection, table: String): Int =
        conn.rawQuery("SELECT COUNT(*) FROM $table").use { cursor ->
            assertTrue(cursor.moveToNext())
            cursor.getInt(0)
        }
}
