package com.madruga665.pdfreader.core.database

object PdfReaderDatabaseSchema {
    const val DATABASE_NAME = "pdf_reader.db"
    const val SCHEMA_VERSION = 3

    const val TABLE_PDF_DOCUMENTS = "pdf_documents"
    const val TABLE_FAVORITE_FOLDERS = "favorite_folders"
    const val TABLE_APP_SETTINGS = "app_settings"
    const val TABLE_PDF_ANNOTATIONS = "pdf_annotations"
    const val TABLE_PDF_MUSIC_CONFIGS = "pdf_music_configs"

    const val SETTING_GLOBAL_DEFAULT_SPEED = "global_default_speed"
    const val SETTING_DATASTORE_MIGRATION_COMPLETED = "datastore_migration_completed"
    const val SETTING_DATASTORE_MIGRATION_AT = "datastore_migration_at"
    const val SETTING_APP_VERSION = "app_version"
    const val SETTING_LAST_BACKUP_EXPORTED_AT = "last_backup_exported_at"
    const val SETTING_ANNOTATION_TOOL_PREFS = "annotation_tool_prefs"
    const val SETTING_THEME_MODE = "theme_mode"

    const val MIGRATION_COMPLETED_VALUE = "1"

    val SQLITE_MAGIC_HEADER: ByteArray = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    val REQUIRED_V1_TABLES: Set<String> = setOf(
        TABLE_PDF_DOCUMENTS,
        TABLE_FAVORITE_FOLDERS,
        TABLE_APP_SETTINGS
    )

    val REQUIRED_V2_TABLES: Set<String> = REQUIRED_V1_TABLES + TABLE_PDF_ANNOTATIONS

    val REQUIRED_TABLES: Set<String> = REQUIRED_V2_TABLES + TABLE_PDF_MUSIC_CONFIGS

    fun requiredTablesForVersion(schemaVersion: Int): Set<String> = when {
        schemaVersion >= 3 -> REQUIRED_TABLES
        schemaVersion >= 2 -> REQUIRED_V2_TABLES
        else -> REQUIRED_V1_TABLES
    }

    val REQUIRED_PDF_DOCUMENTS_COLUMNS: Set<String> = setOf(
        "id",
        "document_uri",
        "file_name",
        "page_count",
        "current_page_index",
        "normalized_scroll_ratio",
        "zoom_scale",
        "preferred_speed_px_per_sec",
        "custom_default_speed_px_per_sec",
        "last_accessed_at",
        "is_in_recents",
        "is_available",
        "created_at",
        "updated_at"
    )

    val REQUIRED_FAVORITE_FOLDERS_COLUMNS: Set<String> = setOf(
        "tree_uri",
        "display_name",
        "path_summary",
        "pinned_timestamp",
        "cached_file_count"
    )

    val REQUIRED_APP_SETTINGS_COLUMNS: Set<String> = setOf(
        "key",
        "value"
    )

    val REQUIRED_PDF_ANNOTATIONS_COLUMNS: Set<String> = setOf(
        "id",
        "document_id",
        "page_index",
        "annotation_type",
        "color_argb",
        "stroke_width_ratio",
        "opacity",
        "payload_json",
        "z_order",
        "created_at",
        "updated_at"
    )

    val REQUIRED_PDF_MUSIC_CONFIGS_COLUMNS: Set<String> = setOf(
        "document_id",
        "active_mode",
        "bpm",
        "beats_per_bar",
        "time_signature_label",
        "measure_input_mode",
        "total_bars",
        "bars_per_page",
        "duration_seconds",
        "created_at",
        "updated_at"
    )

    val V1_DDL_STATEMENTS: List<String> = listOf(
        """
        CREATE TABLE IF NOT EXISTS $TABLE_PDF_DOCUMENTS (
            id TEXT PRIMARY KEY NOT NULL,
            document_uri TEXT NOT NULL UNIQUE,
            file_name TEXT NOT NULL,
            page_count INTEGER NOT NULL DEFAULT 1 CHECK (page_count >= 1),
            current_page_index INTEGER NOT NULL DEFAULT 0 CHECK (current_page_index >= 0),
            normalized_scroll_ratio REAL NOT NULL DEFAULT 0.0 CHECK (normalized_scroll_ratio >= 0.0 AND normalized_scroll_ratio <= 1.0),
            zoom_scale REAL NOT NULL DEFAULT 1.0 CHECK (zoom_scale >= 0.5 AND zoom_scale <= 4.0),
            preferred_speed_px_per_sec REAL NOT NULL DEFAULT 90.0 CHECK (preferred_speed_px_per_sec >= 10.0 AND preferred_speed_px_per_sec <= 500.0),
            custom_default_speed_px_per_sec REAL NULL CHECK (custom_default_speed_px_per_sec IS NULL OR (custom_default_speed_px_per_sec >= 10.0 AND custom_default_speed_px_per_sec <= 500.0)),
            last_accessed_at INTEGER NOT NULL,
            is_in_recents INTEGER NOT NULL DEFAULT 1 CHECK (is_in_recents IN (0, 1)),
            is_available INTEGER NOT NULL DEFAULT 1 CHECK (is_available IN (0, 1)),
            created_at INTEGER NOT NULL,
            updated_at INTEGER NOT NULL
        )
        """.trimIndent(),
        """
        CREATE INDEX IF NOT EXISTS idx_pdf_documents_recents
            ON $TABLE_PDF_DOCUMENTS (is_in_recents, last_accessed_at DESC)
        """.trimIndent(),
        """
        CREATE INDEX IF NOT EXISTS idx_pdf_documents_file_name
            ON $TABLE_PDF_DOCUMENTS (file_name COLLATE NOCASE)
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS $TABLE_FAVORITE_FOLDERS (
            tree_uri TEXT PRIMARY KEY NOT NULL,
            display_name TEXT NOT NULL,
            path_summary TEXT NOT NULL DEFAULT '',
            pinned_timestamp INTEGER NOT NULL,
            cached_file_count INTEGER NOT NULL DEFAULT 0 CHECK (cached_file_count >= 0)
        )
        """.trimIndent(),
        """
        CREATE INDEX IF NOT EXISTS idx_favorite_folders_pinned
            ON $TABLE_FAVORITE_FOLDERS (pinned_timestamp DESC)
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS $TABLE_APP_SETTINGS (
            key TEXT PRIMARY KEY NOT NULL,
            value TEXT NOT NULL
        )
        """.trimIndent()
    )

    val V2_DDL_STATEMENTS: List<String> = listOf(
        """
        CREATE TABLE IF NOT EXISTS $TABLE_PDF_ANNOTATIONS (
            id TEXT PRIMARY KEY NOT NULL,
            document_id TEXT NOT NULL,
            page_index INTEGER NOT NULL CHECK (page_index >= 0),
            annotation_type TEXT NOT NULL CHECK (
                annotation_type IN ('PEN', 'HIGHLIGHTER', 'LINE', 'ARROW', 'RECTANGLE', 'ELLIPSE', 'TEXT')
            ),
            color_argb INTEGER NOT NULL,
            stroke_width_ratio REAL NOT NULL CHECK (stroke_width_ratio > 0.0 AND stroke_width_ratio <= 0.15),
            opacity REAL NOT NULL DEFAULT 1.0 CHECK (opacity > 0.0 AND opacity <= 1.0),
            payload_json TEXT NOT NULL,
            z_order INTEGER NOT NULL DEFAULT 0 CHECK (z_order >= 0),
            created_at INTEGER NOT NULL,
            updated_at INTEGER NOT NULL,
            FOREIGN KEY (document_id) REFERENCES $TABLE_PDF_DOCUMENTS(id) ON DELETE CASCADE
        )
        """.trimIndent(),
        """
        CREATE INDEX IF NOT EXISTS idx_pdf_annotations_doc_page
            ON $TABLE_PDF_ANNOTATIONS (document_id, page_index, z_order ASC, created_at ASC)
        """.trimIndent(),
        """
        CREATE INDEX IF NOT EXISTS idx_pdf_annotations_doc
            ON $TABLE_PDF_ANNOTATIONS (document_id)
        """.trimIndent()
    )

    val V3_DDL_STATEMENTS: List<String> = listOf(
        """
        CREATE TABLE IF NOT EXISTS $TABLE_PDF_MUSIC_CONFIGS (
            document_id TEXT PRIMARY KEY NOT NULL,
            active_mode TEXT NOT NULL DEFAULT 'MANUAL' CHECK (active_mode IN ('MANUAL', 'BPM', 'DURATION')),
            bpm REAL NULL CHECK (bpm IS NULL OR (bpm >= 20.0 AND bpm <= 300.0)),
            beats_per_bar REAL NULL CHECK (beats_per_bar IS NULL OR (beats_per_bar >= 1.0 AND beats_per_bar <= 16.0)),
            time_signature_label TEXT NULL,
            measure_input_mode TEXT NULL CHECK (measure_input_mode IS NULL OR measure_input_mode IN ('TOTAL_BARS', 'BARS_PER_PAGE')),
            total_bars INTEGER NULL CHECK (total_bars IS NULL OR (total_bars >= 1 AND total_bars <= 9999)),
            bars_per_page REAL NULL CHECK (bars_per_page IS NULL OR (bars_per_page > 0.0 AND bars_per_page <= 500.0)),
            duration_seconds INTEGER NULL CHECK (duration_seconds IS NULL OR (duration_seconds >= 5 AND duration_seconds <= 10800)),
            created_at INTEGER NOT NULL,
            updated_at INTEGER NOT NULL,
            FOREIGN KEY (document_id) REFERENCES $TABLE_PDF_DOCUMENTS(id) ON DELETE CASCADE
        )
        """.trimIndent()
    )

    val DDL_STATEMENTS: List<String> = V1_DDL_STATEMENTS + V2_DDL_STATEMENTS + V3_DDL_STATEMENTS

    fun createSchema(connection: SqliteConnection) {
        DDL_STATEMENTS.forEach { sql ->
            connection.execSQL(sql)
        }
        connection.execSQL("PRAGMA user_version = $SCHEMA_VERSION")
    }

    fun migrateSchema(
        connection: SqliteConnection,
        oldVersion: Int,
        newVersion: Int = SCHEMA_VERSION
    ) {
        val targetVersion = newVersion.coerceAtMost(SCHEMA_VERSION)
        connection.inTransaction { tx ->
            if (oldVersion < 1 && targetVersion >= 1) {
                V1_DDL_STATEMENTS.forEach { sql ->
                    tx.execSQL(sql)
                }
            }
            if (oldVersion < 2 && targetVersion >= 2) {
                V2_DDL_STATEMENTS.forEach { sql ->
                    tx.execSQL(sql)
                }
            }
            if (oldVersion < 3 && targetVersion >= 3) {
                V3_DDL_STATEMENTS.forEach { sql ->
                    tx.execSQL(sql)
                }
            }
            if (targetVersion > 0) {
                tx.execSQL("PRAGMA user_version = $targetVersion")
            }
        }
    }
}
