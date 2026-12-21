package com.madruga665.pdfreader.core.storage

import com.madruga665.pdfreader.core.database.PdfReaderDatabaseSchema
import com.madruga665.pdfreader.core.database.SqliteAppDatabase
import com.madruga665.pdfreader.core.database.SqliteConnection
import com.madruga665.pdfreader.core.music.MusicConfigRepository
import com.madruga665.pdfreader.core.music.MusicScrollMode
import com.madruga665.pdfreader.core.music.PdfMusicConfig

class SqliteMusicConfigRepository(
    private val database: SqliteAppDatabase,
    private val awaitReady: suspend () -> Unit = {}
) : MusicConfigRepository {

    override suspend fun get(documentId: String): PdfMusicConfig? {
        if (documentId.isBlank()) return null
        awaitReady()
        return database.withConnection(readOnly = true) { conn ->
            queryMusicConfigs(conn, "WHERE document_id = ?", arrayOf(documentId)).firstOrNull()
        }
    }

    override suspend fun upsert(config: PdfMusicConfig) {
        awaitReady()
        database.withConnection { conn -> upsertMusicConfigRow(conn, config) }
    }

    override suspend fun setActiveMode(documentId: String, mode: MusicScrollMode, nowMillis: Long) {
        if (documentId.isBlank()) return
        awaitReady()
        database.withConnection { conn ->
            conn.inTransaction { tx ->
                val existing = queryMusicConfigs(tx, "WHERE document_id = ?", arrayOf(documentId)).firstOrNull()
                    ?: return@inTransaction
                val canActivate = when (mode) {
                    MusicScrollMode.MANUAL -> true
                    MusicScrollMode.BPM -> existing.hasBpmParameters
                    MusicScrollMode.DURATION -> existing.hasDurationParameters
                }
                if (!canActivate) return@inTransaction
                upsertMusicConfigRow(
                    tx,
                    existing.copy(activeMode = mode, updatedAt = nowMillis.coerceAtLeast(1L))
                )
            }
        }
    }

    override suspend fun delete(documentId: String) {
        if (documentId.isBlank()) return
        awaitReady()
        database.withConnection { conn ->
            conn.execSQL(
                "DELETE FROM ${PdfReaderDatabaseSchema.TABLE_PDF_MUSIC_CONFIGS} WHERE document_id = ?",
                arrayOf(documentId)
            )
        }
    }

    override suspend fun getAllSnapshot(): List<PdfMusicConfig> {
        awaitReady()
        return database.withConnection(readOnly = true) { conn -> queryAllMusicConfigs(conn) }
    }

    companion object {
        private const val MUSIC_CONFIG_COLUMNS = """
            document_id,
            active_mode,
            bpm,
            beats_per_bar,
            time_signature_label,
            measure_input_mode,
            total_bars,
            bars_per_page,
            duration_seconds,
            created_at,
            updated_at
        """

        internal fun queryAllMusicConfigs(conn: SqliteConnection): List<PdfMusicConfig> =
            queryMusicConfigs(conn, "ORDER BY document_id ASC")

        private fun queryMusicConfigs(
            conn: SqliteConnection,
            clause: String,
            args: Array<String?> = emptyArray()
        ): List<PdfMusicConfig> {
            val result = mutableListOf<PdfMusicConfig>()
            conn.rawQuery(
                "SELECT $MUSIC_CONFIG_COLUMNS FROM ${PdfReaderDatabaseSchema.TABLE_PDF_MUSIC_CONFIGS} $clause",
                args
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    PdfMusicConfig.sanitizeOrNull(
                        documentId = cursor.getString(0),
                        activeMode = cursor.getStringOrNull(1),
                        bpm = cursor.getStringOrNull(2)?.toDoubleOrNull(),
                        beatsPerBar = cursor.getStringOrNull(3)?.toDoubleOrNull(),
                        timeSignatureLabel = cursor.getStringOrNull(4),
                        measureInputMode = cursor.getStringOrNull(5),
                        totalBars = cursor.getStringOrNull(6)?.toIntOrNull(),
                        barsPerPage = cursor.getStringOrNull(7)?.toDoubleOrNull(),
                        durationSeconds = cursor.getStringOrNull(8)?.toIntOrNull(),
                        createdAt = cursor.getLong(9),
                        updatedAt = cursor.getLong(10)
                    )?.let(result::add)
                }
            }
            return result
        }

        internal fun upsertMusicConfigRow(conn: SqliteConnection, config: PdfMusicConfig) {
            conn.execSQL(
                """
                INSERT OR REPLACE INTO ${PdfReaderDatabaseSchema.TABLE_PDF_MUSIC_CONFIGS} (
                    $MUSIC_CONFIG_COLUMNS
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf(
                    config.documentId,
                    config.activeMode.name,
                    config.bpm,
                    config.beatsPerBar,
                    config.timeSignatureLabel,
                    config.measureInputMode?.name,
                    config.totalBars,
                    config.barsPerPage,
                    config.durationSeconds,
                    config.createdAt,
                    config.updatedAt
                )
            )
        }
    }
}
