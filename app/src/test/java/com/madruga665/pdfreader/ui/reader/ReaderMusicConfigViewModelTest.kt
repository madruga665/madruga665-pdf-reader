package com.madruga665.pdfreader.ui.reader

import android.net.Uri
import com.madruga665.pdfreader.core.engine.DefaultAutoScrollEngine
import com.madruga665.pdfreader.core.model.PdfDocument
import com.madruga665.pdfreader.core.model.PdfDocumentRecord
import com.madruga665.pdfreader.core.model.SpeedPreset
import com.madruga665.pdfreader.core.music.MeasureInputMode
import com.madruga665.pdfreader.core.music.MusicConfigDraft
import com.madruga665.pdfreader.core.music.MusicConfigField
import com.madruga665.pdfreader.core.music.MusicConfigFormatter
import com.madruga665.pdfreader.core.music.MusicConfigRepository
import com.madruga665.pdfreader.core.music.MusicScrollMode
import com.madruga665.pdfreader.core.music.MusicScrollWarning
import com.madruga665.pdfreader.core.music.PdfMusicConfig
import com.madruga665.pdfreader.core.repository.PdfDocumentRepository
import com.madruga665.pdfreader.core.storage.PdfDocumentStore
import app.cash.turbine.test
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderMusicConfigViewModelTest {

    private class FakeMusicConfigRepository : MusicConfigRepository {
        val configs = mutableMapOf<String, PdfMusicConfig>()
        val getCalls = mutableListOf<String>()
        var upsertGate: CompletableDeferred<Unit>? = null
        var deleteGate: CompletableDeferred<Unit>? = null
        var deleteError: Exception? = null

        override suspend fun get(documentId: String): PdfMusicConfig? {
            getCalls += documentId
            return configs[documentId]
        }

        override suspend fun upsert(config: PdfMusicConfig) {
            upsertGate?.await()
            configs[config.documentId] = config
        }

        override suspend fun setActiveMode(documentId: String, mode: MusicScrollMode, nowMillis: Long) {
            val existing = configs[documentId] ?: return
            runCatching { existing.copy(activeMode = mode, updatedAt = nowMillis) }
                .onSuccess { configs[documentId] = it }
        }

        override suspend fun delete(documentId: String) {
            deleteGate?.await()
            deleteError?.let { throw it }
            configs.remove(documentId)
        }

        override suspend fun getAllSnapshot(): List<PdfMusicConfig> = configs.values.toList()
    }

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repository: PdfDocumentRepository
    private lateinit var pdfStore: PdfDocumentStore
    private lateinit var engine: DefaultAutoScrollEngine
    private lateinit var musicRepo: FakeMusicConfigRepository
    private lateinit var viewModel: ReaderViewModel
    private var now = 10_000L

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = mockk(relaxed = true)
        pdfStore = mockk(relaxed = true)
        engine = DefaultAutoScrollEngine()
        musicRepo = FakeMusicConfigRepository()
        coEvery { pdfStore.getGlobalDefaultSpeed() } returns flowOf(90.0f)
        viewModel = ReaderViewModel(
            repository = repository,
            sessionStore = pdfStore,
            autoScrollEngine = engine,
            clock = { now },
            musicConfigRepository = musicRepo
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun bpmConfig(
        documentId: String = "doc-a",
        bpm: Double = 120.0,
        beats: Double = 4.0,
        totalBars: Int = 90
    ) = PdfMusicConfig(
        documentId = documentId,
        activeMode = MusicScrollMode.BPM,
        bpm = bpm,
        beatsPerBar = beats,
        timeSignatureLabel = "4/4",
        measureInputMode = MeasureInputMode.TOTAL_BARS,
        totalBars = totalBars,
        createdAt = 1_000L,
        updatedAt = 1_000L
    )

    private fun openDocument(id: String = "doc-a", pageCount: Int = 5, customSpeed: Float? = null) {
        val uriString = "content://docs/$id.pdf"
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns uriString
        every { uri.lastPathSegment } returns "$id.pdf"
        val doc = PdfDocument(
            uri = uri,
            fileName = "$id.pdf",
            pageCount = pageCount,
            fileSizeBytes = 1024,
            pageAspectRatios = List(pageCount) { 0.75f }
        )
        val record = PdfDocumentRecord.createSanitized(
            id = id,
            documentUri = uriString,
            fileName = "$id.pdf",
            pageCount = pageCount,
            preferredSpeedPxPerSec = 90f,
            customDefaultSpeedPxPerSec = customSpeed,
            lastAccessedAt = 5_000L
        )
        coEvery { repository.openDocument(uri) } returns Result.success(doc)
        coEvery { pdfStore.registerOrOpenDocument(uriString, "$id.pdf", pageCount, any()) } returns record
        viewModel.onIntent(ReaderIntent.OpenDocument(uri))
        testDispatcher.scheduler.advanceUntilIdle()
    }

    private fun geometry(widthPx: Float = 900f, heightPx: Float = 1200f, spacingPx: Float = 0f) {
        viewModel.onIntent(ReaderIntent.ViewportGeometryChanged(widthPx, heightPx, spacingPx))
        testDispatcher.scheduler.advanceUntilIdle()
    }

    private fun send(intent: ReaderIntent) {
        viewModel.onIntent(intent)
        testDispatcher.scheduler.advanceUntilIdle()
    }

    private val speed: Float get() = engine.scrollConfig.value.velocityPxPerSec
    private val music: ReaderMusicConfigState get() = viewModel.viewState.value.musicConfig

    @Test
    fun `opening document with saved bpm config applies computed speed after geometry is measured CA-07`() = runTest {
        musicRepo.configs["doc-a"] = bpmConfig(bpm = 100.0, beats = 3.0, totalBars = 64)
        openDocument()

        assertEquals(MusicScrollMode.BPM, music.activeMode)
        assertEquals(90f, speed, 0.001f)

        geometry()

        assertEquals(4800f / (64f * 3f / 100f * 60f), speed, 0.01f)
        assertNotNull(music.appliedResult)
        assertEquals("100 BPM · 42 px/s", MusicConfigFormatter.badgeText(music.savedConfig!!, music.appliedResult?.appliedSpeedPxPerSec))
    }

    @Test
    fun `document without config stays manual CA-07`() = runTest {
        musicRepo.configs["doc-a"] = bpmConfig()
        openDocument(id = "doc-b")
        geometry()

        assertEquals(MusicScrollMode.MANUAL, music.activeMode)
        assertNull(music.savedConfig)
        assertEquals(90f, speed, 0.001f)
    }

    @Test
    fun `geometry change recalculates without pausing scroll CA-08`() = runTest {
        musicRepo.configs["doc-a"] = bpmConfig()
        openDocument()
        geometry()
        assertEquals(26.67f, speed, 0.01f)

        send(ReaderIntent.ToggleAutoScroll)
        assertTrue(engine.scrollConfig.value.isScrolling)

        geometry(widthPx = 1200f, heightPx = 900f)

        assertEquals((5 * 1600f - 900f) / 180f, speed, 0.01f)
        assertTrue(engine.scrollConfig.value.isScrolling)
        assertTrue(viewModel.viewState.value.isAutoScrolling)
    }

    @Test
    fun `zoom change triggers recalculation RN-05`() = runTest {
        musicRepo.configs["doc-a"] = bpmConfig()
        openDocument()
        geometry()
        engine.setVelocity(200f)

        send(ReaderIntent.SetZoomScale(2.0f))

        assertEquals(26.67f, speed, 0.01f)
    }

    @Test
    fun `draft update refreshes preview without touching engine`() = runTest {
        openDocument()
        geometry()
        send(ReaderIntent.OpenMusicConfig)
        assertTrue(music.isSheetOpen)

        send(ReaderIntent.UpdateMusicConfigDraft(MusicConfigDraft(bpmText = "120", beatsPerBarText = "4", totalBarsText = "90")))

        assertEquals(180.0, music.preview!!.durationSeconds, 0.001)
        assertEquals(26.67f, music.preview!!.appliedSpeedPxPerSec!!, 0.01f)
        assertEquals(90f, speed, 0.001f)
        assertTrue(musicRepo.configs.isEmpty())
    }

    @Test
    fun `tap tempo four taps at 500ms sets bpm 120 CA-04`() = runTest {
        openDocument()
        geometry()
        send(ReaderIntent.OpenMusicConfig)
        send(ReaderIntent.UpdateMusicConfigDraft(MusicConfigDraft(beatsPerBarText = "4", totalBarsText = "90")))

        repeat(4) {
            send(ReaderIntent.TapTempo)
            now += 500L
        }

        assertEquals("120", music.draft.bpmText)
        assertEquals(26.67f, music.preview!!.appliedSpeedPxPerSec!!, 0.01f)

        now += 5_000L
        send(ReaderIntent.TapTempo)
        assertEquals("120", music.draft.bpmText)
        assertNull(music.tapTempo.bpm)
    }

    @Test
    fun `invalid draft blocks save CA-06`() = runTest {
        openDocument()
        geometry()
        send(ReaderIntent.OpenMusicConfig)
        send(ReaderIntent.UpdateMusicConfigDraft(MusicConfigDraft(bpmText = "10", beatsPerBarText = "4", totalBarsText = "90")))

        send(ReaderIntent.SaveMusicConfig)

        assertTrue(music.isSheetOpen)
        assertTrue(music.fieldErrors.containsKey(MusicConfigField.BPM))
        assertTrue(musicRepo.configs.isEmpty())
        assertEquals(90f, speed, 0.001f)
    }

    @Test
    fun `saving bpm config persists and applies speed CA-02`() = runTest {
        openDocument()
        geometry()
        send(ReaderIntent.OpenMusicConfig)
        send(ReaderIntent.UpdateMusicConfigDraft(MusicConfigDraft(bpmText = "120", beatsPerBarText = "4", totalBarsText = "90")))

        send(ReaderIntent.SaveMusicConfig)

        assertFalse(music.isSheetOpen)
        assertEquals(MusicScrollMode.BPM, musicRepo.configs["doc-a"]!!.activeMode)
        assertEquals(MusicScrollMode.BPM, music.activeMode)
        assertEquals(26.67f, speed, 0.01f)
    }

    @Test
    fun `saving bars per page config uses page count CA-03`() = runTest {
        openDocument(pageCount = 3)
        geometry(widthPx = 1200f, heightPx = 1200f)
        send(ReaderIntent.OpenMusicConfig)
        send(
            ReaderIntent.UpdateMusicConfigDraft(
                MusicConfigDraft(
                    bpmText = "120",
                    beatsPerBarText = "4",
                    measureInputMode = MeasureInputMode.BARS_PER_PAGE,
                    barsPerPageText = "16"
                )
            )
        )

        assertEquals(48.0, music.preview!!.effectiveTotalBars!!, 0.001)
        assertEquals(96.0, music.preview!!.durationSeconds, 0.001)
        send(ReaderIntent.SaveMusicConfig)
        assertEquals(37.5f, speed, 0.01f)
    }

    @Test
    fun `saving duration config applies speed CA-05`() = runTest {
        openDocument()
        geometry(heightPx = 600f)
        send(ReaderIntent.OpenMusicConfig)
        send(
            ReaderIntent.UpdateMusicConfigDraft(
                MusicConfigDraft(selectedMode = MusicScrollMode.DURATION, durationMinutesText = "3", durationSecondsText = "0")
            )
        )

        send(ReaderIntent.SaveMusicConfig)

        assertEquals(MusicScrollMode.DURATION, music.activeMode)
        assertEquals(30.0f, speed, 0.01f)
    }

    @Test
    fun `halving bpm halves speed CA-08`() = runTest {
        musicRepo.configs["doc-a"] = bpmConfig()
        openDocument()
        geometry()
        val before = speed

        send(ReaderIntent.OpenMusicConfig)
        assertEquals("120", music.draft.bpmText)
        send(ReaderIntent.UpdateMusicConfigDraft(music.draft.copy(bpmText = "60")))
        send(ReaderIntent.SaveMusicConfig)

        assertEquals(before / 2f, speed, 0.01f)
    }

    @Test
    fun `fast preset switches to manual preserving parameters CA-09`() = runTest {
        musicRepo.configs["doc-a"] = bpmConfig()
        openDocument()
        geometry()

        send(ReaderIntent.SelectPreset(SpeedPreset.FAST))

        assertEquals(180f, speed, 0.001f)
        assertEquals(MusicScrollMode.MANUAL, music.activeMode)
        assertEquals(MusicScrollMode.MANUAL, musicRepo.configs["doc-a"]!!.activeMode)
        assertEquals(120.0, musicRepo.configs["doc-a"]!!.bpm!!, 0.0)
        assertNull(MusicConfigFormatter.badgeText(music.savedConfig!!, music.appliedResult?.appliedSpeedPxPerSec))

        geometry(heightPx = 900f)
        assertEquals(180f, speed, 0.001f)
    }

    @Test
    fun `set speed and reset to default switch to manual CA-09`() = runTest {
        musicRepo.configs["doc-a"] = bpmConfig()
        openDocument()
        geometry()

        send(ReaderIntent.SetSpeed(70f))
        assertEquals(MusicScrollMode.MANUAL, musicRepo.configs["doc-a"]!!.activeMode)
        assertEquals(70f, speed, 0.001f)

        send(ReaderIntent.ReactivateMusicMode(MusicScrollMode.BPM))
        assertEquals(MusicScrollMode.BPM, musicRepo.configs["doc-a"]!!.activeMode)
        assertEquals(26.67f, speed, 0.01f)

        send(ReaderIntent.ResetDocumentSpeedToDefault)
        assertEquals(MusicScrollMode.MANUAL, musicRepo.configs["doc-a"]!!.activeMode)
        assertEquals(90f, speed, 0.001f)
    }

    @Test
    fun `clear music config deletes and restores saved speed CA-09`() = runTest {
        musicRepo.configs["doc-a"] = bpmConfig()
        openDocument(customSpeed = 150f)
        geometry()
        assertEquals(26.67f, speed, 0.01f)

        send(ReaderIntent.OpenMusicConfig)
        send(ReaderIntent.ClearMusicConfig)

        assertTrue(musicRepo.configs.isEmpty())
        assertNull(music.savedConfig)
        assertEquals(MusicScrollMode.MANUAL, music.activeMode)
        assertEquals(150f, speed, 0.001f)
    }

    @Test
    fun `computed speed never touches global default speed RN-07`() = runTest {
        musicRepo.configs["doc-a"] = bpmConfig()
        openDocument()
        geometry()
        geometry(heightPx = 900f)
        send(ReaderIntent.SetZoomScale(1.5f))
        send(ReaderIntent.OpenMusicConfig)
        send(ReaderIntent.UpdateMusicConfigDraft(music.draft.copy(bpmText = "90")))
        send(ReaderIntent.SaveMusicConfig)

        coVerify(exactly = 0) { pdfStore.setGlobalDefaultSpeed(any()) }
        coVerify(exactly = 0) { pdfStore.saveCustomDocumentSpeed(any(), any()) }
    }

    @Test
    fun `document fitting the screen shows warning and keeps speed CA-06`() = runTest {
        musicRepo.configs["doc-a"] = bpmConfig()
        openDocument(pageCount = 1)
        geometry(widthPx = 900f, heightPx = 1200f)

        assertEquals(MusicScrollWarning.NO_SCROLL_NEEDED, music.appliedResult!!.warning)
        assertEquals(90f, speed, 0.001f)
    }

    @Test
    fun `dismiss closes without changing page`() = runTest {
        openDocument()
        send(ReaderIntent.PageChanged(3))
        send(ReaderIntent.OpenMusicConfig)
        send(ReaderIntent.UpdateMusicConfigDraft(MusicConfigDraft(bpmText = "120", beatsPerBarText = "4", totalBarsText = "90")))

        send(ReaderIntent.DismissMusicConfig)

        assertFalse(music.isSheetOpen)
        assertEquals(3, viewModel.viewState.value.currentPageIndex)
        assertTrue(musicRepo.configs.isEmpty())
    }

    private fun saveBpmDraft() {
        send(ReaderIntent.OpenMusicConfig)
        send(ReaderIntent.UpdateMusicConfigDraft(MusicConfigDraft(bpmText = "120", beatsPerBarText = "4", totalBarsText = "90")))
        viewModel.onIntent(ReaderIntent.SaveMusicConfig)
    }

    @Test
    fun `suspended bpm upsert followed by fast preset persists in order ending manual`() = runTest {
        openDocument()
        geometry()
        val gate = CompletableDeferred<Unit>()
        musicRepo.upsertGate = gate

        saveBpmDraft()
        send(ReaderIntent.SelectPreset(SpeedPreset.FAST))
        assertTrue(musicRepo.configs.isEmpty())

        gate.complete(Unit)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(MusicScrollMode.MANUAL, musicRepo.configs["doc-a"]!!.activeMode)
        assertEquals(MusicScrollMode.MANUAL, music.activeMode)
    }

    @Test
    fun `open document waits for pending upsert before reading music config`() = runTest {
        openDocument()
        geometry()
        val gate = CompletableDeferred<Unit>()
        musicRepo.upsertGate = gate
        saveBpmDraft()
        testDispatcher.scheduler.advanceUntilIdle()
        musicRepo.getCalls.clear()

        openDocument()
        assertTrue(musicRepo.getCalls.isEmpty())

        gate.complete(Unit)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("doc-a"), musicRepo.getCalls)
        assertEquals(MusicScrollMode.BPM, music.savedConfig!!.activeMode)
    }

    @Test
    fun `open document waits for pending delete before reading music config`() = runTest {
        musicRepo.configs["doc-a"] = bpmConfig()
        openDocument()
        geometry()
        val gate = CompletableDeferred<Unit>()
        musicRepo.deleteGate = gate
        viewModel.onIntent(ReaderIntent.ClearMusicConfig)
        testDispatcher.scheduler.advanceUntilIdle()
        musicRepo.getCalls.clear()

        openDocument()
        assertTrue(musicRepo.getCalls.isEmpty())

        gate.complete(Unit)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("doc-a"), musicRepo.getCalls)
        assertNull(music.savedConfig)
    }

    @Test
    fun `clear with pending global default does not override speed of newly opened document`() = runTest {
        musicRepo.configs["doc-a"] = bpmConfig()
        openDocument()
        geometry()
        val gate = CompletableDeferred<Unit>()
        coEvery { pdfStore.getGlobalDefaultSpeed() } returns flow {
            gate.await()
            emit(55f)
        }

        send(ReaderIntent.ClearMusicConfig)
        openDocument(id = "doc-b", customSpeed = 150f)
        assertEquals(150f, speed, 0.001f)

        gate.complete(Unit)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(150f, speed, 0.001f)
    }

    @Test
    fun `save current musical speed as document default clamps to minimum`() = runTest {
        musicRepo.configs["doc-a"] = bpmConfig(bpm = 60.0, beats = 4.0, totalBars = 300)
        openDocument()
        geometry()
        assertEquals(4.0f, viewModel.viewState.value.currentSpeedPxPerSec, 0.001f)

        viewModel.sideEffects.test {
            send(ReaderIntent.SaveCurrentSpeedAsDocumentDefault)

            coVerify { pdfStore.saveCustomDocumentSpeed("content://docs/doc-a.pdf", 10.0f) }
            assertEquals(10.0f, viewModel.viewState.value.documentSavedSpeedPxPerSec!!, 0.001f)
            assertEquals(ReaderSideEffect.SpeedSavedForDocument(10.0f), awaitItem())
        }
    }

    @Test
    fun `delete failure on clear emits clear error message`() = runTest {
        musicRepo.configs["doc-a"] = bpmConfig()
        musicRepo.deleteError = IllegalStateException("boom")
        openDocument()
        geometry()

        viewModel.sideEffects.test {
            send(ReaderIntent.ClearMusicConfig)

            assertEquals(ReaderSideEffect.ShowToast("Não foi possível limpar a configuração musical."), awaitItem())
        }
    }
}
