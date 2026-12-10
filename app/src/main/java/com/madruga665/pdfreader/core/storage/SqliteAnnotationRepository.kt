package com.madruga665.pdfreader.core.storage

import com.madruga665.pdfreader.core.annotations.AnnotationPayloadCodec
import com.madruga665.pdfreader.core.annotations.AnnotationRepository
import com.madruga665.pdfreader.core.annotations.AnnotationToolPreferences
import com.madruga665.pdfreader.core.annotations.PdfAnnotation
import com.madruga665.pdfreader.core.database.PdfReaderDatabaseSchema
import com.madruga665.pdfreader.core.database.SqliteAppDatabase
import com.madruga665.pdfreader.core.database.SqliteConnection
import com.madruga665.pdfreader.core.database.SqliteCursor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class SqliteAnnotationRepository(
    private val database: SqliteAppDatabase,
    private val awaitReady: suspend () -> Unit = {},
    private val changeSignal: MutableStateFlow<Long> = MutableStateFlow(0L)
) : AnnotationRepository {

    private fun notifyChanged() {
        changeSignal.update { it + 1L }
    }

    override fun observeAnnotationsForDocument(documentId: String): Flow<Map<Int, List<PdfAnnotation>>> =
        changeSignal.map { getAnnotationsForDocument(documentId) }

    override suspend fun getAnnotationsForDocument(documentId: String): Map<Int, List<PdfAnnotation>> {
        if (documentId.isBlank()) return emptyMap()
        awaitReady()
        return database.withConnection(readOnly = true) { conn ->
            val rows = queryAnnotations(
                conn = conn,
                sql = """
                    SELECT $ANNOTATION_COLUMNS
                    FROM ${PdfReaderDatabaseSchema.TABLE_PDF_ANNOTATIONS}
                    WHERE document_id = ?
                    ORDER BY page_index ASC, z_order ASC, created_at ASC, id ASC
                """.trimIndent(),
                args = arrayOf(documentId)
            )
            groupByPage(rows)
        }
    }

    override suspend fun getAllAnnotationsSnapshot(): List<PdfAnnotation> {
        awaitReady()
        return database.withConnection(readOnly = true) { conn ->
            queryAllAnnotations(conn)
        }
    }

    override suspend fun upsertAnnotation(annotation: PdfAnnotation) {
        upsertAnnotations(listOf(annotation))
    }

    override suspend fun upsertAnnotations(annotations: List<PdfAnnotation>) {
        if (annotations.isEmpty()) return
        awaitReady()
        database.withConnection { conn ->
            conn.inTransaction { tx ->
                annotations.forEach { annotation ->
                    upsertAnnotationRow(tx, annotation)
                }
            }
        }
        notifyChanged()
    }

    override suspend fun deleteAnnotations(annotationIds: List<String>) {
        val validIds = annotationIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (validIds.isEmpty()) return
        awaitReady()
        database.withConnection { conn ->
            conn.inTransaction { tx ->
                validIds.chunked(DELETE_CHUNK_SIZE).forEach { chunk ->
                    val placeholders = chunk.joinToString(",") { "?" }
                    tx.execSQL(
                        "DELETE FROM ${PdfReaderDatabaseSchema.TABLE_PDF_ANNOTATIONS} WHERE id IN ($placeholders)",
                        chunk.toTypedArray<Any?>()
                    )
                }
            }
        }
        notifyChanged()
    }

    override suspend fun deletePageAnnotations(documentId: String, pageIndex: Int): List<PdfAnnotation> {
        if (documentId.isBlank() || pageIndex < 0) return emptyList()
        awaitReady()
        val removed = database.withConnection { conn ->
            conn.inTransaction { tx ->
                val existing = queryAnnotations(
                    conn = tx,
                    sql = """
                        SELECT $ANNOTATION_COLUMNS
                        FROM ${PdfReaderDatabaseSchema.TABLE_PDF_ANNOTATIONS}
                        WHERE document_id = ? AND page_index = ?
                        ORDER BY z_order ASC, created_at ASC, id ASC
                    """.trimIndent(),
                    args = arrayOf(documentId, pageIndex.toString())
                )
                if (existing.isNotEmpty()) {
                    tx.execSQL(
                        "DELETE FROM ${PdfReaderDatabaseSchema.TABLE_PDF_ANNOTATIONS} WHERE document_id = ? AND page_index = ?",
                        arrayOf(documentId, pageIndex)
                    )
                }
                existing
            }
        }
        if (removed.isNotEmpty()) {
            notifyChanged()
        }
        return removed
    }

    override suspend fun getToolPreferences(): AnnotationToolPreferences {
        awaitReady()
        val raw = database.withConnection(readOnly = true) { conn ->
            conn.rawQuery(
                "SELECT value FROM ${PdfReaderDatabaseSchema.TABLE_APP_SETTINGS} WHERE key = ? LIMIT 1",
                arrayOf(PdfReaderDatabaseSchema.SETTING_ANNOTATION_TOOL_PREFS)
            ).use { cursor ->
                if (cursor.moveToNext()) cursor.getString(0) else null
            }
        }
        return AnnotationPayloadCodec.decodeToolPreferences(raw)
    }

    override suspend fun saveToolPreferences(preferences: AnnotationToolPreferences) {
        awaitReady()
        val encoded = AnnotationPayloadCodec.encodeToolPreferences(preferences)
        database.withConnection { conn ->
            conn.execSQL(
                """
                INSERT INTO ${PdfReaderDatabaseSchema.TABLE_APP_SETTINGS} (key, value)
                VALUES (?, ?)
                ON CONFLICT(key) DO UPDATE SET value = excluded.value
                """.trimIndent(),
                arrayOf(PdfReaderDatabaseSchema.SETTING_ANNOTATION_TOOL_PREFS, encoded)
            )
        }
    }

    private fun groupByPage(rows: List<PdfAnnotation>): Map<Int, List<PdfAnnotation>> {
        if (rows.isEmpty()) return emptyMap()
        val grouped = LinkedHashMap<Int, MutableList<PdfAnnotation>>()
        rows.forEach { annotation ->
            grouped.getOrPut(annotation.pageIndex) { mutableListOf() }.add(annotation)
        }
        return grouped
    }

    companion object {
        private const val DELETE_CHUNK_SIZE = 200

        internal const val ANNOTATION_COLUMNS = """
            id,
            document_id,
            page_index,
            annotation_type,
            color_argb,
            stroke_width_ratio,
            opacity,
            payload_json,
            z_order,
            created_at,
            updated_at
        """

        internal fun queryAllAnnotations(conn: SqliteConnection): List<PdfAnnotation> =
            queryAnnotations(
                conn = conn,
                sql = """
                    SELECT $ANNOTATION_COLUMNS
                    FROM ${PdfReaderDatabaseSchema.TABLE_PDF_ANNOTATIONS}
                    ORDER BY document_id ASC, page_index ASC, z_order ASC, created_at ASC, id ASC
                """.trimIndent()
            )

        internal fun queryAnnotations(
            conn: SqliteConnection,
            sql: String,
            args: Array<String?> = emptyArray()
        ): List<PdfAnnotation> {
            val result = mutableListOf<PdfAnnotation>()
            conn.rawQuery(sql, args).use { cursor ->
                while (cursor.moveToNext()) {
                    cursor.toPdfAnnotationOrNull()?.let(result::add)
                }
            }
            return result
        }

        internal fun upsertAnnotationRow(conn: SqliteConnection, annotation: PdfAnnotation) {
            val payloadJson = AnnotationPayloadCodec.encodePayload(annotation)
            conn.execSQL(
                """
                INSERT INTO ${PdfReaderDatabaseSchema.TABLE_PDF_ANNOTATIONS} (
                    $ANNOTATION_COLUMNS
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    document_id = excluded.document_id,
                    page_index = excluded.page_index,
                    annotation_type = excluded.annotation_type,
                    color_argb = excluded.color_argb,
                    stroke_width_ratio = excluded.stroke_width_ratio,
                    opacity = excluded.opacity,
                    payload_json = excluded.payload_json,
                    z_order = excluded.z_order,
                    created_at = excluded.created_at,
                    updated_at = excluded.updated_at
                """.trimIndent(),
                arrayOf(
                    annotation.id,
                    annotation.documentId,
                    annotation.pageIndex,
                    annotation.annotationType.name,
                    annotation.colorArgb,
                    annotation.strokeWidthRatio.toDouble(),
                    annotation.opacity.toDouble(),
                    payloadJson,
                    annotation.zOrder,
                    annotation.createdAt,
                    annotation.updatedAt
                )
            )
        }

        private fun SqliteCursor.toPdfAnnotationOrNull(): PdfAnnotation? =
            AnnotationPayloadCodec.decodeAnnotation(
                id = getString(0),
                documentId = getString(1),
                pageIndex = getInt(2),
                annotationTypeName = getString(3),
                colorArgb = getInt(4),
                strokeWidthRatio = getDouble(5).toFloat(),
                opacity = getDouble(6).toFloat(),
                payloadJson = getString(7),
                zOrder = getInt(8),
                createdAt = getLong(9),
                updatedAt = getLong(10)
            ).getOrNull()
    }
}
