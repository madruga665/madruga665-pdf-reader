package com.madruga665.pdfreader.core.storage

import com.madruga665.pdfreader.core.database.JdbcSqliteDriver
import com.madruga665.pdfreader.core.database.PdfReaderDatabaseSchema
import com.madruga665.pdfreader.core.database.SqliteAppDatabase
import com.madruga665.pdfreader.core.music.MeasureInputMode
import com.madruga665.pdfreader.core.music.MusicScrollMode
import com.madruga665.pdfreader.core.music.PdfMusicConfig
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SqliteMusicConfigRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: SqliteAppDatabase
    private lateinit var store: SqlitePdfDocumentStore
    private lateinit var repository: SqliteMusicConfigRepository

    @Before
    fun setUp() {
        database = SqliteAppDatabase(JdbcSqliteDriver(tempFolder.newFile("music_repo_test.db")))
        store = SqlitePdfDocumentStore(database)
        repository = SqliteMusicConfigRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun bpmConfig(documentId: String, updatedAt: Long = 2000L) = PdfMusicConfig(
        documentId = documentId,
        activeMode = MusicScrollMode.BPM,
        bpm = 120.5,
        beatsPerBar = 4.0,
        timeSignatureLabel = "4/4",
        measureInputMode = MeasureInputMode.BARS_PER_PAGE,
        barsPerPage = 12.5,
        durationSeconds = 225,
        createdAt = 1000L,
        updatedAt = updatedAt
    )

    @Test
    fun `upsert and get round-trip all fields and upsert updates existing row`() = runTest {
        val doc = store.registerOrOpenDocument("content://pdf/song.pdf", "song.pdf", 3, 1000L)
        val config = bpmConfig(doc.id)

        repository.upsert(config)
        assertEquals(config, repository.get(doc.id))

        val updated = config.copy(activeMode = MusicScrollMode.DURATION, durationSeconds = 180, updatedAt = 3000L)
        repository.upsert(updated)
        assertEquals(updated, repository.get(doc.id))
        assertEquals(listOf(updated), repository.getAllSnapshot())
    }

    @Test
    fun `get returns null when document has no music config`() = runTest {
        val doc = store.registerOrOpenDocument("content://pdf/empty.pdf", "empty.pdf", 3, 1000L)
        assertNull(repository.get(doc.id))
        assertNull(repository.get(""))
    }

    @Test
    fun `upsert for unknown document propagates foreign key failure`() = runTest {
        val failure = runCatching { repository.upsert(bpmConfig("missing-doc")) }.exceptionOrNull()
        assertTrue(failure != null)
        assertTrue(repository.getAllSnapshot().isEmpty())
    }

    @Test
    fun `setActiveMode MANUAL preserves parameters and updates updatedAt`() = runTest {
        val doc = store.registerOrOpenDocument("content://pdf/song.pdf", "song.pdf", 3, 1000L)
        val config = bpmConfig(doc.id)
        repository.upsert(config)

        repository.setActiveMode(doc.id, MusicScrollMode.MANUAL, nowMillis = 5000L)

        assertEquals(
            config.copy(activeMode = MusicScrollMode.MANUAL, updatedAt = 5000L),
            repository.get(doc.id)
        )

        repository.setActiveMode(doc.id, MusicScrollMode.BPM, nowMillis = 6000L)
        assertEquals(config.copy(updatedAt = 6000L), repository.get(doc.id))
    }

    @Test
    fun `setActiveMode without required mode parameters or without row is a no-op`() = runTest {
        val doc = store.registerOrOpenDocument("content://pdf/song.pdf", "song.pdf", 3, 1000L)
        val durationOnly = PdfMusicConfig(
            documentId = doc.id,
            activeMode = MusicScrollMode.DURATION,
            durationSeconds = 180,
            createdAt = 1000L,
            updatedAt = 2000L
        )
        repository.upsert(durationOnly)

        repository.setActiveMode(doc.id, MusicScrollMode.BPM, nowMillis = 5000L)
        assertEquals(durationOnly, repository.get(doc.id))

        val other = store.registerOrOpenDocument("content://pdf/other.pdf", "other.pdf", 3, 1000L)
        repository.setActiveMode(other.id, MusicScrollMode.MANUAL, nowMillis = 5000L)
        assertNull(repository.get(other.id))
    }

    @Test
    fun `delete removes only the target document config`() = runTest {
        val docA = store.registerOrOpenDocument("content://pdf/a.pdf", "a.pdf", 3, 1000L)
        val docB = store.registerOrOpenDocument("content://pdf/b.pdf", "b.pdf", 3, 1000L)
        repository.upsert(bpmConfig(docA.id))
        repository.upsert(bpmConfig(docB.id))

        repository.delete(docA.id)

        assertNull(repository.get(docA.id))
        assertEquals(bpmConfig(docB.id), repository.get(docB.id))
    }

    @Test
    fun `configs are isolated between documents`() = runTest {
        val docA = store.registerOrOpenDocument("content://pdf/a.pdf", "a.pdf", 3, 1000L)
        val docB = store.registerOrOpenDocument("content://pdf/b.pdf", "b.pdf", 3, 1000L)
        val configA = bpmConfig(docA.id)
        val configB = PdfMusicConfig(
            documentId = docB.id,
            activeMode = MusicScrollMode.DURATION,
            durationSeconds = 90,
            createdAt = 1000L,
            updatedAt = 1500L
        )
        repository.upsert(configA)
        repository.upsert(configB)

        repository.setActiveMode(docA.id, MusicScrollMode.MANUAL, nowMillis = 9000L)

        assertEquals(configB, repository.get(docB.id))
        assertEquals(MusicScrollMode.MANUAL, repository.get(docA.id)?.activeMode)
        assertEquals(setOf(docA.id, docB.id), repository.getAllSnapshot().map { it.documentId }.toSet())
    }

    @Test
    fun `invalid row inserted via raw SQL is ignored on read`() = runTest {
        val doc = store.registerOrOpenDocument("content://pdf/bad.pdf", "bad.pdf", 3, 1000L)
        database.withConnection { conn ->
            conn.execSQL(
                "INSERT INTO ${PdfReaderDatabaseSchema.TABLE_PDF_MUSIC_CONFIGS} " +
                    "(document_id, active_mode, created_at, updated_at) VALUES (?, 'BPM', 1000, 1000)",
                arrayOf(doc.id)
            )
        }

        assertNull(repository.get(doc.id))
        assertTrue(repository.getAllSnapshot().isEmpty())
    }
}
