package com.madruga665.pdfreader.core.storage

import app.cash.turbine.test
import com.madruga665.pdfreader.core.annotations.AnnotationPalette
import com.madruga665.pdfreader.core.annotations.AnnotationTool
import com.madruga665.pdfreader.core.annotations.AnnotationToolPreferences
import com.madruga665.pdfreader.core.annotations.NormalizedPoint
import com.madruga665.pdfreader.core.annotations.PdfAnnotation
import com.madruga665.pdfreader.core.annotations.ShapeKind
import com.madruga665.pdfreader.core.annotations.StrokeKind
import com.madruga665.pdfreader.core.database.JdbcSqliteDriver
import com.madruga665.pdfreader.core.database.PdfReaderDatabaseSchema
import com.madruga665.pdfreader.core.database.SqliteAppDatabase
import com.madruga665.pdfreader.core.database.SqliteConnection
import com.madruga665.pdfreader.core.database.SqliteCursor
import com.madruga665.pdfreader.core.database.SqliteDriver
import com.madruga665.pdfreader.core.model.PdfDocumentRecord
import kotlinx.coroutines.flow.MutableStateFlow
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

class SqliteAnnotationRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: SqliteAppDatabase
    private lateinit var documentStore: SqlitePdfDocumentStore
    private lateinit var repository: SqliteAnnotationRepository

    @Before
    fun setUp() {
        val dbFile = tempFolder.newFile("annotations_repo.db")
        database = SqliteAppDatabase(JdbcSqliteDriver(dbFile))
        documentStore = SqlitePdfDocumentStore(database)
        repository = SqliteAnnotationRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `upsertAnnotation and getAnnotationsForDocument persist all annotation variants accurately`() = runTest {
        val doc = documentStore.registerOrOpenDocument("content://pdf/study.pdf", "study.pdf", 10, 1000L)

        val pen = PdfAnnotation.Stroke(
            id = "ann-pen",
            documentId = doc.id,
            pageIndex = 0,
            kind = StrokeKind.PEN,
            points = listOf(
                NormalizedPoint(0.1f, 0.2f, 0.3f),
                NormalizedPoint(0.4f, 0.5f, 0.8f)
            ),
            colorArgb = AnnotationPalette.INK_BLACK,
            strokeWidthRatio = 0.0045f,
            opacity = 1.0f,
            zOrder = 0,
            createdAt = 1000L,
            updatedAt = 1000L
        )
        val highlighter = PdfAnnotation.Stroke(
            id = "ann-hl",
            documentId = doc.id,
            pageIndex = 0,
            kind = StrokeKind.HIGHLIGHTER,
            points = listOf(NormalizedPoint(0.2f, 0.3f, null)),
            colorArgb = AnnotationPalette.HIGHLIGHT_YELLOW,
            strokeWidthRatio = 0.028f,
            opacity = 0.35f,
            zOrder = 1,
            createdAt = 1010L,
            updatedAt = 1010L
        )
        val arrow = PdfAnnotation.Shape(
            id = "ann-arrow",
            documentId = doc.id,
            pageIndex = 1,
            kind = ShapeKind.ARROW,
            start = NormalizedPoint(0.15f, 0.25f),
            end = NormalizedPoint(0.75f, 0.65f),
            colorArgb = AnnotationPalette.REVIEW_RED,
            strokeWidthRatio = 0.005f,
            zOrder = 0,
            createdAt = 1020L,
            updatedAt = 1020L
        )
        val note = PdfAnnotation.TextNote(
            id = "ann-text",
            documentId = doc.id,
            pageIndex = 2,
            position = NormalizedPoint(0.3f, 0.4f),
            text = "Revisar teorema",
            colorArgb = AnnotationPalette.NOTE_PURPLE,
            fontSizeRatio = 0.038f,
            maxWidthRatio = 0.55f,
            zOrder = 0,
            createdAt = 1030L,
            updatedAt = 1030L
        )

        repository.upsertAnnotation(pen)
        repository.upsertAnnotations(listOf(highlighter, arrow, note))

        val loaded = repository.getAnnotationsForDocument(doc.id)
        assertEquals(setOf(0, 1, 2), loaded.keys)
        assertEquals(listOf(pen, highlighter), loaded[0])
        assertEquals(listOf(arrow), loaded[1])
        assertEquals(listOf(note), loaded[2])

        // Update existing note via upsertAnnotation
        val updatedNote = note.copy(text = "Teorema revisado", updatedAt = 2000L)
        repository.upsertAnnotation(updatedNote)
        val afterUpdate = repository.getAnnotationsForDocument(doc.id)
        assertEquals(listOf(updatedNote), afterUpdate[2])
    }

    @Test
    fun `orders annotations strictly by z_order ASC then created_at ASC`() = runTest {
        val doc = documentStore.registerOrOpenDocument("content://pdf/order.pdf", "order.pdf", 5, 1000L)

        val a1 = sampleLine("a1", doc.id, pageIndex = 0, zOrder = 2, createdAt = 100L)
        val a2 = sampleLine("a2", doc.id, pageIndex = 0, zOrder = 0, createdAt = 300L)
        val a3 = sampleLine("a3", doc.id, pageIndex = 0, zOrder = 0, createdAt = 150L)
        val a4 = sampleLine("a4", doc.id, pageIndex = 0, zOrder = 1, createdAt = 50L)

        repository.upsertAnnotations(listOf(a1, a2, a3, a4))

        val page0 = repository.getAnnotationsForDocument(doc.id)[0].orEmpty()
        assertEquals(listOf("a3", "a2", "a4", "a1"), page0.map { it.id })
    }

    @Test
    fun `observeAnnotationsForDocument emits updates on upsert and delete`() = runTest {
        val doc = documentStore.registerOrOpenDocument("content://pdf/obs.pdf", "obs.pdf", 3, 1000L)
        val first = sampleLine("l1", doc.id, pageIndex = 0, zOrder = 0, createdAt = 100L)
        val second = sampleLine("l2", doc.id, pageIndex = 0, zOrder = 1, createdAt = 200L)

        repository.observeAnnotationsForDocument(doc.id).test {
            assertEquals(emptyMap<Int, List<PdfAnnotation>>(), awaitItem())

            repository.upsertAnnotation(first)
            assertEquals(mapOf(0 to listOf(first)), awaitItem())

            repository.upsertAnnotation(second)
            assertEquals(mapOf(0 to listOf(first, second)), awaitItem())

            repository.deleteAnnotations(listOf(first.id))
            assertEquals(mapOf(0 to listOf(second)), awaitItem())

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `deletePageAnnotations removes only target page and returns removed items in order`() = runTest {
        val doc1 = documentStore.registerOrOpenDocument("content://pdf/p1.pdf", "p1.pdf", 5, 1000L)
        val doc2 = documentStore.registerOrOpenDocument("content://pdf/p2.pdf", "p2.pdf", 5, 1001L)

        val p0Late = sampleLine("p0-late", doc1.id, pageIndex = 0, zOrder = 2, createdAt = 200L)
        val p0Early = sampleLine("p0-early", doc1.id, pageIndex = 0, zOrder = 0, createdAt = 100L)
        val p1Keep = sampleLine("p1-keep", doc1.id, pageIndex = 1, zOrder = 0, createdAt = 300L)
        val otherDoc = sampleLine("doc2-p0", doc2.id, pageIndex = 0, zOrder = 0, createdAt = 400L)

        repository.upsertAnnotations(listOf(p0Late, p0Early, p1Keep, otherDoc))

        val removed = repository.deletePageAnnotations(doc1.id, pageIndex = 0)
        assertEquals(listOf(p0Early, p0Late), removed)

        val remainingDoc1 = repository.getAnnotationsForDocument(doc1.id)
        assertEquals(setOf(1), remainingDoc1.keys)
        assertEquals(listOf(p1Keep), remainingDoc1[1])

        val remainingDoc2 = repository.getAnnotationsForDocument(doc2.id)
        assertEquals(listOf(otherDoc), remainingDoc2[0])
    }

    @Test
    fun `relinkDocument preserves annotations including pages exceeding substitute pageCount`() = runTest {
        val doc = documentStore.registerOrOpenDocument("content://pdf/old.pdf", "old.pdf", 10, 1000L)
        val page1Ann = sampleLine("ann-p1", doc.id, pageIndex = 1, zOrder = 0, createdAt = 1000L)
        val page8Ann = sampleLine("ann-p8", doc.id, pageIndex = 8, zOrder = 0, createdAt = 1001L)
        repository.upsertAnnotations(listOf(page1Ann, page8Ann))

        // Mark unavailable then relink to a shorter 4-page PDF
        documentStore.setDocumentAvailability(doc.documentUri, isAvailable = false)
        val relinked = documentStore.relinkDocument(
            targetDocumentId = doc.id,
            newUri = "content://pdf/restored.pdf",
            newFileName = "restored.pdf",
            newPageCount = 4,
            nowMillis = 2000L
        ).getOrThrow()

        assertEquals(doc.id, relinked.id)
        assertEquals(4, relinked.pageCount)

        // Both annotations survive bound to the stable document id (non-destructive RN-10)
        val afterRelink = repository.getAnnotationsForDocument(doc.id)
        assertEquals(listOf(page1Ann), afterRelink[1])
        assertEquals(listOf(page8Ann), afterRelink[8])
    }

    @Test
    fun `relinkDocument with conflict consolidation keeps target annotations and cascades conflicting doc`() = runTest {
        val target = documentStore.registerOrOpenDocument("content://pdf/missing.pdf", "missing.pdf", 10, 1000L)
        val conflicting = documentStore.registerOrOpenDocument("content://pdf/existing.pdf", "existing.pdf", 10, 2000L)

        val targetAnn = sampleLine("target-ann", target.id, pageIndex = 2, zOrder = 0, createdAt = 1000L)
        val conflictAnn = sampleLine("conflict-ann", conflicting.id, pageIndex = 0, zOrder = 0, createdAt = 2000L)
        repository.upsertAnnotations(listOf(targetAnn, conflictAnn))

        val relinked = documentStore.relinkDocument(
            targetDocumentId = target.id,
            newUri = conflicting.documentUri,
            newFileName = "existing.pdf",
            newPageCount = 10,
            consolidateConflictingDocumentId = conflicting.id,
            nowMillis = 3000L
        ).getOrThrow()

        assertEquals(target.id, relinked.id)
        assertEquals(listOf(targetAnn), repository.getAnnotationsForDocument(target.id)[2])
        assertTrue(repository.getAnnotationsForDocument(conflicting.id).isEmpty())
        assertEquals(listOf(targetAnn), repository.getAllAnnotationsSnapshot())
    }

    @Test
    fun `permanent document deletion cascades and removes all its annotations`() = runTest {
        val doc = documentStore.registerOrOpenDocument("content://pdf/delete_me.pdf", "delete_me.pdf", 4, 1000L)
        val keepDoc = documentStore.registerOrOpenDocument("content://pdf/keep_me.pdf", "keep_me.pdf", 4, 1001L)

        val doomedAnn = sampleLine("doomed", doc.id, pageIndex = 0, zOrder = 0, createdAt = 1000L)
        val keepAnn = sampleLine("keep", keepDoc.id, pageIndex = 0, zOrder = 0, createdAt = 1001L)
        repository.upsertAnnotations(listOf(doomedAnn, keepAnn))

        documentStore.setDocumentAvailability(doc.documentUri, isAvailable = false)
        documentStore.removeFromRecents(doc.id, deleteIfUnavailable = true)

        assertTrue(repository.getAnnotationsForDocument(doc.id).isEmpty())
        assertEquals(listOf(keepAnn), repository.getAllAnnotationsSnapshot())
    }

    @Test
    fun `tool preferences default when unset persist across reads and recover from corrupted json`() = runTest {
        assertEquals(AnnotationToolPreferences.default(), repository.getToolPreferences())

        val custom = AnnotationToolPreferences.default()
            .withColor(AnnotationTool.PEN, AnnotationPalette.PEN_BLUE)
            .withStrokeWidth(AnnotationTool.PEN, 0.0075f)
            .withColor(AnnotationTool.HIGHLIGHTER, AnnotationPalette.HIGHLIGHT_ORANGE)
            .withFontSize(AnnotationTool.TEXT, 0.052f)

        repository.saveToolPreferences(custom)
        assertEquals(custom, repository.getToolPreferences())

        // Corrupted JSON falls back cleanly to defaults
        documentStore.setAppSetting(PdfReaderDatabaseSchema.SETTING_ANNOTATION_TOOL_PREFS, "{not-valid-json")
        assertEquals(AnnotationToolPreferences.default(), repository.getToolPreferences())
    }

    @Test
    fun `replaceDatabaseSnapshot atomically replaces annotations and filters orphans`() = runTest {
        val initialDoc = documentStore.registerOrOpenDocument("content://pdf/init.pdf", "init.pdf", 5, 1000L)
        repository.upsertAnnotation(sampleLine("old-ann", initialDoc.id, pageIndex = 0, zOrder = 0, createdAt = 1000L))

        val restoredDoc = PdfDocumentRecord.createSanitized(
            id = "restored-doc-id",
            documentUri = "content://pdf/restored.pdf",
            fileName = "restored.pdf",
            pageCount = 6,
            lastAccessedAt = 5000L
        )
        val validAnn = sampleLine("valid-ann", restoredDoc.id, pageIndex = 1, zOrder = 0, createdAt = 5000L)
        val orphanAnn = sampleLine("orphan-ann", "non-existent-doc", pageIndex = 0, zOrder = 0, createdAt = 5001L)

        documentStore.replaceDatabaseSnapshot(
            globalDefaultSpeedPxPerSec = 120f,
            documents = listOf(restoredDoc),
            favoriteFolders = emptyList(),
            nowMillis = 6000L,
            annotations = listOf(validAnn, orphanAnn)
        )

        val snapshot = documentStore.getAllAnnotationsSnapshot()
        assertEquals(listOf(validAnn), snapshot)
        assertEquals(listOf(validAnn), repository.getAllAnnotationsSnapshot())
    }

    @Test
    fun `observeAnnotationsForDocument reacts to replaceDatabaseSnapshot when sharing change signal`() = runTest {
        val sharedSignal = MutableStateFlow(0L)
        val wiredStore = SqlitePdfDocumentStore(database, annotationChangeSignal = sharedSignal)
        val wiredRepository = SqliteAnnotationRepository(database, changeSignal = sharedSignal)

        val doc = wiredStore.registerOrOpenDocument("content://pdf/sync.pdf", "sync.pdf", 5, 1000L)
        val initialAnn = sampleLine("old-ann", doc.id, pageIndex = 0, zOrder = 0, createdAt = 1000L)
        wiredRepository.upsertAnnotation(initialAnn)

        val restoredAnn = sampleLine("restored-ann", doc.id, pageIndex = 2, zOrder = 0, createdAt = 5000L)

        wiredRepository.observeAnnotationsForDocument(doc.id).test {
            assertEquals(mapOf(0 to listOf(initialAnn)), awaitItem())

            wiredStore.replaceDatabaseSnapshot(
                globalDefaultSpeedPxPerSec = 120f,
                documents = listOf(doc),
                favoriteFolders = emptyList(),
                nowMillis = 6000L,
                annotations = listOf(restoredAnn)
            )

            assertEquals(mapOf(2 to listOf(restoredAnn)), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `observeAnnotationsForDocument reacts to permanent document deletion cascade when sharing change signal`() = runTest {
        val sharedSignal = MutableStateFlow(0L)
        val wiredStore = SqlitePdfDocumentStore(database, annotationChangeSignal = sharedSignal)
        val wiredRepository = SqliteAnnotationRepository(database, changeSignal = sharedSignal)

        val doc = wiredStore.registerOrOpenDocument("content://pdf/cascade.pdf", "cascade.pdf", 4, 1000L)
        val doomedAnn = sampleLine("doomed-ann", doc.id, pageIndex = 0, zOrder = 0, createdAt = 1000L)
        wiredRepository.upsertAnnotation(doomedAnn)

        wiredRepository.observeAnnotationsForDocument(doc.id).test {
            assertEquals(mapOf(0 to listOf(doomedAnn)), awaitItem())

            wiredStore.setDocumentAvailability(doc.documentUri, isAvailable = false)
            wiredStore.removeFromRecents(doc.id, deleteIfUnavailable = true)

            assertEquals(emptyMap<Int, List<PdfAnnotation>>(), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `upserts annotations and tool preferences cleanly without SQLite 3_24 ON CONFLICT syntax`() = runTest {
        val executedSql = mutableListOf<String>()
        val dbFile = tempFolder.newFile("compat_annotations.db")
        val recordingDriver = SqlRecordingDriver(JdbcSqliteDriver(dbFile), executedSql)
        SqliteAppDatabase(recordingDriver).use { compatDb ->
            val compatStore = SqlitePdfDocumentStore(compatDb)
            val compatRepo = SqliteAnnotationRepository(compatDb)

            val doc = compatStore.registerOrOpenDocument("content://pdf/compat.pdf", "compat.pdf", 8, 1000L)
            val initial = sampleLine("ann-compat", doc.id, pageIndex = 1, zOrder = 0, createdAt = 1000L)
            compatRepo.upsertAnnotation(initial)

            val updated = initial.copy(
                pageIndex = 2,
                colorArgb = AnnotationPalette.PEN_BLUE,
                zOrder = 3,
                updatedAt = 2500L
            )
            compatRepo.upsertAnnotation(updated)

            val loaded = compatRepo.getAnnotationsForDocument(doc.id)
            assertEquals(mapOf(2 to listOf(updated)), loaded)
            assertEquals(listOf(updated), compatRepo.getAllAnnotationsSnapshot())

            val prefs1 = AnnotationToolPreferences.default()
                .withColor(AnnotationTool.PEN, AnnotationPalette.STUDY_GREEN)
            val prefs2 = prefs1.withFontSize(AnnotationTool.TEXT, 0.052f)
            compatRepo.saveToolPreferences(prefs1)
            compatRepo.saveToolPreferences(prefs2)
            assertEquals(prefs2, compatRepo.getToolPreferences())
        }

        assertTrue(executedSql.isNotEmpty())
        assertTrue(
            "Found SQLite 3.24+ ON CONFLICT syntax incompatible with API 26-29",
            executedSql.none { it.contains("ON CONFLICT", ignoreCase = true) }
        )
    }

    @Test
    fun `SqliteAnnotationRepository source file contains no ON CONFLICT SQL clauses`() {
        val sourceFile = listOf(
            File("src/main/java/com/madruga665/pdfreader/core/storage/SqliteAnnotationRepository.kt"),
            File("app/src/main/java/com/madruga665/pdfreader/core/storage/SqliteAnnotationRepository.kt")
        ).firstOrNull { it.exists() }
        assertTrue("Expected SqliteAnnotationRepository.kt to exist", sourceFile != null)
        val content = sourceFile!!.readText()
        assertFalse(
            "SqliteAnnotationRepository.kt must not contain ON CONFLICT for minSdk 26 compatibility",
            content.contains("ON CONFLICT", ignoreCase = true)
        )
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

    private fun sampleLine(
        id: String,
        documentId: String,
        pageIndex: Int,
        zOrder: Int,
        createdAt: Long
    ): PdfAnnotation.Shape = PdfAnnotation.Shape(
        id = id,
        documentId = documentId,
        pageIndex = pageIndex,
        kind = ShapeKind.LINE,
        start = NormalizedPoint(0.1f, 0.1f),
        end = NormalizedPoint(0.8f, 0.8f),
        colorArgb = AnnotationPalette.REVIEW_RED,
        strokeWidthRatio = 0.005f,
        zOrder = zOrder,
        createdAt = createdAt,
        updatedAt = createdAt
    )
}
