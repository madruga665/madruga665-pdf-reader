package com.madruga665.pdfreader.ui.settings

import android.net.Uri
import app.cash.turbine.test
import com.madruga665.pdfreader.core.backup.BackupErrorReason
import com.madruga665.pdfreader.core.backup.BackupExportResult
import com.madruga665.pdfreader.core.backup.BackupParseResult
import com.madruga665.pdfreader.core.backup.BackupPayload
import com.madruga665.pdfreader.core.backup.BackupRepository
import com.madruga665.pdfreader.core.backup.BackupRestoreResult
import com.madruga665.pdfreader.core.backup.BackupSummary
import com.madruga665.pdfreader.core.backup.RestoreMode
import com.madruga665.pdfreader.core.documents.DocumentAvailabilityChecker
import com.madruga665.pdfreader.core.model.AppThemeMode
import com.madruga665.pdfreader.core.model.PdfDocumentRecord
import com.madruga665.pdfreader.core.settings.ThemePreferencesRepository
import com.madruga665.pdfreader.core.storage.PdfDocumentStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var themeFlow: MutableStateFlow<AppThemeMode>
    private lateinit var themePreferencesRepository: ThemePreferencesRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        themeFlow = MutableStateFlow(AppThemeMode.SYSTEM)
        themePreferencesRepository = mockk(relaxed = true)
        every { themePreferencesRepository.observeThemeMode() } returns themeFlow
        coEvery { themePreferencesRepository.getThemeModeSnapshot() } answers { themeFlow.value }
        coEvery { themePreferencesRepository.setThemeMode(any()) } answers {
            themeFlow.value = firstArg()
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialState_defaultsToSystemThemeAndIdleBackupFlags() = runTest {
        val viewModel = SettingsViewModel(themePreferencesRepository = themePreferencesRepository)

        assertEquals(AppThemeMode.SYSTEM, viewModel.viewState.value.themeMode)
        assertFalse(viewModel.viewState.value.isBackupDialogVisible)
        assertFalse(viewModel.viewState.value.isBackupInProgress)
        assertNull(viewModel.viewState.value.pendingRestorePreview)
        assertNull(viewModel.viewState.value.errorMessage)
    }

    @Test
    fun init_loadsPersistedThemeFromRepository() = runTest {
        themeFlow.value = AppThemeMode.DARK

        val viewModel = SettingsViewModel(themePreferencesRepository = themePreferencesRepository)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(AppThemeMode.DARK, viewModel.viewState.value.themeMode)
    }

    @Test
    fun selectThemeMode_updatesStateOptimisticallyAndPersistsInRepository() = runTest {
        val viewModel = SettingsViewModel(themePreferencesRepository = themePreferencesRepository)
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(SettingsIntent.SelectThemeMode(AppThemeMode.DARK))
        // Optimistic immediate update before coroutine dispatcher advances
        assertEquals(AppThemeMode.DARK, viewModel.viewState.value.themeMode)

        testDispatcher.scheduler.advanceUntilIdle()
        coVerify(exactly = 1) { themePreferencesRepository.setThemeMode(AppThemeMode.DARK) }

        viewModel.onIntent(SettingsIntent.SelectThemeMode(AppThemeMode.LIGHT))
        assertEquals(AppThemeMode.LIGHT, viewModel.viewState.value.themeMode)
        testDispatcher.scheduler.advanceUntilIdle()
        coVerify(exactly = 1) { themePreferencesRepository.setThemeMode(AppThemeMode.LIGHT) }

        viewModel.onIntent(SettingsIntent.SelectThemeMode(AppThemeMode.SYSTEM))
        assertEquals(AppThemeMode.SYSTEM, viewModel.viewState.value.themeMode)
        testDispatcher.scheduler.advanceUntilIdle()
        coVerify(exactly = 1) { themePreferencesRepository.setThemeMode(AppThemeMode.SYSTEM) }
    }

    @Test
    fun selectThemeMode_persistenceFailure_setsErrorMessageWithoutCrashing() = runTest {
        val failingRepo = mockk<ThemePreferencesRepository>(relaxed = true)
        every { failingRepo.observeThemeMode() } returns flowOf(AppThemeMode.SYSTEM)
        coEvery { failingRepo.setThemeMode(AppThemeMode.DARK) } throws IOException("Disk full")

        val viewModel = SettingsViewModel(themePreferencesRepository = failingRepo)
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(SettingsIntent.SelectThemeMode(AppThemeMode.DARK))
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.viewState.value.errorMessage?.contains("Disk full") == true)
    }

    @Test
    fun observeThemeMode_reactsImmediatelyToPostRestoreThemeEmissions() = runTest {
        themeFlow.value = AppThemeMode.LIGHT
        val viewModel = SettingsViewModel(themePreferencesRepository = themePreferencesRepository)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(AppThemeMode.LIGHT, viewModel.viewState.value.themeMode)

        // Simulates repository emitting restored theme from REPLACE or MERGE backup
        themeFlow.value = AppThemeMode.DARK
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(AppThemeMode.DARK, viewModel.viewState.value.themeMode)

        themeFlow.value = AppThemeMode.SYSTEM
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(AppThemeMode.SYSTEM, viewModel.viewState.value.themeMode)
    }

    @Test
    fun openAndDismissBackupDialog_togglesVisibility() = runTest {
        val viewModel = SettingsViewModel(themePreferencesRepository = themePreferencesRepository)

        viewModel.onIntent(SettingsIntent.OpenBackupDialog)
        assertTrue(viewModel.viewState.value.isBackupDialogVisible)

        viewModel.onIntent(SettingsIntent.DismissBackupDialog)
        assertFalse(viewModel.viewState.value.isBackupDialogVisible)
    }

    @Test
    fun exportBackup_success_emitsSummaryToastAndClearsLoading() = runTest {
        val backupRepo = mockk<BackupRepository>()
        val summary = BackupSummary(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 120f,
            sessionsCount = 4,
            customSpeedsCount = 2,
            recentsCount = 3,
            favoriteFoldersCount = 1,
            annotationsCount = 7,
            themeMode = AppThemeMode.DARK
        )
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns "content://backup/export.db"
        coEvery { backupRepo.exportBackup("content://backup/export.db") } returns
            Result.success(BackupExportResult(summary))

        val viewModel = SettingsViewModel(
            themePreferencesRepository = themePreferencesRepository,
            backupRepository = backupRepo
        )

        viewModel.onIntent(SettingsIntent.OpenBackupDialog)
        assertTrue(viewModel.viewState.value.isBackupDialogVisible)

        viewModel.sideEffects.test {
            viewModel.onIntent(SettingsIntent.ExportBackupToUri(uri))
            testDispatcher.scheduler.advanceUntilIdle()

            val effect = awaitItem()
            assertTrue(effect is SettingsSideEffect.ShowToast)
            val toast = effect as SettingsSideEffect.ShowToast
            assertTrue(toast.isLong)
            assertTrue(toast.message.contains("4 PDFs"))
            assertTrue(toast.message.contains("2 velocidades"))
            assertTrue(toast.message.contains("3 recentes"))
            assertTrue(toast.message.contains("1 pastas"))
            assertTrue(toast.message.contains("7 anotações"))
            assertFalse(viewModel.viewState.value.isBackupDialogVisible)
            assertFalse(viewModel.viewState.value.isBackupInProgress)
        }
    }

    @Test
    fun exportBackup_failure_setsErrorMessageAndClearsProgress() = runTest {
        val backupRepo = mockk<BackupRepository>()
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns "content://backup/fail.db"
        coEvery { backupRepo.exportBackup("content://backup/fail.db") } returns
            Result.failure(IOException("Storage full"))

        val viewModel = SettingsViewModel(
            themePreferencesRepository = themePreferencesRepository,
            backupRepository = backupRepo
        )

        viewModel.onIntent(SettingsIntent.ExportBackupToUri(uri))
        testDispatcher.scheduler.advanceUntilIdle()

        assertFalse(viewModel.viewState.value.isBackupInProgress)
        assertTrue(viewModel.viewState.value.errorMessage?.contains("Storage full") == true)
    }

    @Test
    fun inspectBackup_validFile_opensPreviewWithMergeDefaultAndSupportsReplaceRestore() = runTest {
        val backupRepo = mockk<BackupRepository>()
        val payload = BackupPayload(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 120f,
            themeMode = AppThemeMode.DARK
        )
        val summary = payload.toSummary()
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns "content://backup/in.db"

        coEvery { backupRepo.previewBackup("content://backup/in.db") } returns
            BackupParseResult.Success(payload, summary)
        coEvery { backupRepo.restoreBackup(payload, RestoreMode.REPLACE) } answers {
            themeFlow.value = payload.themeMode
            Result.success(BackupRestoreResult(mode = RestoreMode.REPLACE, summary = summary))
        }

        val viewModel = SettingsViewModel(
            themePreferencesRepository = themePreferencesRepository,
            backupRepository = backupRepo
        )
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(SettingsIntent.InspectBackupUri(uri))
        testDispatcher.scheduler.advanceUntilIdle()

        val preview = viewModel.viewState.value.pendingRestorePreview
        assertNotNull(preview)
        assertEquals(RestoreMode.MERGE, preview!!.selectedMode)
        assertEquals(AppThemeMode.DARK, preview.summary.themeMode)

        viewModel.onIntent(SettingsIntent.SelectRestoreMode(RestoreMode.REPLACE))
        assertEquals(RestoreMode.REPLACE, viewModel.viewState.value.pendingRestorePreview?.selectedMode)

        viewModel.sideEffects.test {
            viewModel.onIntent(SettingsIntent.ConfirmRestore)
            testDispatcher.scheduler.advanceUntilIdle()

            coVerify(exactly = 1) { backupRepo.restoreBackup(payload, RestoreMode.REPLACE) }
            assertNull(viewModel.viewState.value.pendingRestorePreview)
            assertFalse(viewModel.viewState.value.isBackupInProgress)
            assertEquals(AppThemeMode.DARK, viewModel.viewState.value.themeMode)

            val effect = awaitItem() as SettingsSideEffect.ShowToast
            assertTrue(effect.isLong)
            assertTrue(effect.message.contains("Substituir"))
            assertTrue(effect.message.contains("0 anotações"))
        }
    }

    @Test
    fun inspectBackup_invalidFile_setsErrorMessageAndDoesNotOpenPreview() = runTest {
        val backupRepo = mockk<BackupRepository>()
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns "content://backup/invalid.db"

        coEvery { backupRepo.previewBackup("content://backup/invalid.db") } returns
            BackupParseResult.Failure(
                reason = BackupErrorReason.INVALID_SQLITE_FILE,
                message = "Arquivo selecionado não é um banco de dados SQLite válido (.db)."
            )

        val viewModel = SettingsViewModel(
            themePreferencesRepository = themePreferencesRepository,
            backupRepository = backupRepo
        )

        viewModel.onIntent(SettingsIntent.InspectBackupUri(uri))
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(viewModel.viewState.value.pendingRestorePreview)
        assertFalse(viewModel.viewState.value.isBackupInProgress)
        assertEquals(
            "Arquivo selecionado não é um banco de dados SQLite válido (.db).",
            viewModel.viewState.value.errorMessage
        )
    }

    @Test
    fun dismissRestorePreview_clearsPreviewWithoutCallingRestore() = runTest {
        val backupRepo = mockk<BackupRepository>(relaxed = true)
        val payload = BackupPayload(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0"
        )
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns "content://backup/in.db"
        coEvery { backupRepo.previewBackup("content://backup/in.db") } returns
            BackupParseResult.Success(payload, payload.toSummary())

        val viewModel = SettingsViewModel(
            themePreferencesRepository = themePreferencesRepository,
            backupRepository = backupRepo
        )

        viewModel.onIntent(SettingsIntent.InspectBackupUri(uri))
        testDispatcher.scheduler.advanceUntilIdle()
        assertNotNull(viewModel.viewState.value.pendingRestorePreview)

        viewModel.onIntent(SettingsIntent.DismissRestorePreview)
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(viewModel.viewState.value.pendingRestorePreview)
        coVerify(exactly = 0) { backupRepo.restoreBackup(any(), any()) }
    }

    @Test
    fun confirmRestore_mergeMode_emitsLongToastAndCallsMergeRestore() = runTest {
        val backupRepo = mockk<BackupRepository>()
        val payload = BackupPayload(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 110f,
            themeMode = AppThemeMode.DARK
        )
        val summary = payload.toSummary().copy(annotationsCount = 5)
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns "content://backup/merge.db"

        coEvery { backupRepo.previewBackup("content://backup/merge.db") } returns
            BackupParseResult.Success(payload, summary)
        coEvery { backupRepo.restoreBackup(payload, RestoreMode.MERGE) } answers {
            themeFlow.value = AppThemeMode.DARK
            Result.success(BackupRestoreResult(mode = RestoreMode.MERGE, summary = summary))
        }

        val viewModel = SettingsViewModel(
            themePreferencesRepository = themePreferencesRepository,
            backupRepository = backupRepo
        )
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(SettingsIntent.InspectBackupUri(uri))
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.sideEffects.test {
            viewModel.onIntent(SettingsIntent.ConfirmRestore)
            testDispatcher.scheduler.advanceUntilIdle()

            coVerify(exactly = 1) { backupRepo.restoreBackup(payload, RestoreMode.MERGE) }
            assertEquals(AppThemeMode.DARK, viewModel.viewState.value.themeMode)
            val toast = awaitItem() as SettingsSideEffect.ShowToast
            assertTrue(toast.isLong)
            assertTrue(toast.message.contains("Mesclar"))
            assertTrue(toast.message.contains("5 anotações"))
        }
    }

    @Test
    fun backupToasts_useSingularLabelWhenExactlyOneAnnotation() = runTest {
        val backupRepo = mockk<BackupRepository>()
        val payload = BackupPayload(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 120f
        )
        val summary = BackupSummary(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 120f,
            sessionsCount = 2,
            customSpeedsCount = 1,
            recentsCount = 2,
            favoriteFoldersCount = 1,
            annotationsCount = 1
        )
        val exportUri = mockk<Uri>(relaxed = true)
        every { exportUri.toString() } returns "content://backup/single_export.db"
        val restoreUri = mockk<Uri>(relaxed = true)
        every { restoreUri.toString() } returns "content://backup/single_restore.db"

        coEvery { backupRepo.exportBackup("content://backup/single_export.db") } returns
            Result.success(BackupExportResult(summary))
        coEvery { backupRepo.previewBackup("content://backup/single_restore.db") } returns
            BackupParseResult.Success(payload, summary)
        coEvery { backupRepo.restoreBackup(payload, RestoreMode.MERGE) } returns
            Result.success(BackupRestoreResult(mode = RestoreMode.MERGE, summary = summary))

        val viewModel = SettingsViewModel(
            themePreferencesRepository = themePreferencesRepository,
            backupRepository = backupRepo
        )

        viewModel.sideEffects.test {
            viewModel.onIntent(SettingsIntent.ExportBackupToUri(exportUri))
            testDispatcher.scheduler.advanceUntilIdle()

            val exportToast = awaitItem() as SettingsSideEffect.ShowToast
            assertTrue(exportToast.message.contains("1 anotação"))
            assertFalse(exportToast.message.contains("1 anotações"))

            viewModel.onIntent(SettingsIntent.InspectBackupUri(restoreUri))
            testDispatcher.scheduler.advanceUntilIdle()
            viewModel.onIntent(SettingsIntent.ConfirmRestore)
            testDispatcher.scheduler.advanceUntilIdle()

            val restoreToast = awaitItem() as SettingsSideEffect.ShowToast
            assertTrue(restoreToast.message.contains("1 anotação"))
            assertFalse(restoreToast.message.contains("1 anotações"))
        }
    }

    @Test
    fun confirmRestore_revalidatesRestoredDocumentsAvailabilityInDocumentStore() = runTest {
        val backupRepo = mockk<BackupRepository>()
        val documentStore = mockk<PdfDocumentStore>(relaxed = true)
        val availabilityChecker = mockk<DocumentAvailabilityChecker>(relaxed = true)

        val readableDoc = PdfDocumentRecord.createSanitized(
            id = "restored-uuid-ok",
            documentUri = "content://device/ok.pdf",
            fileName = "ok.pdf",
            pageCount = 10,
            isAvailable = true
        )
        val missingDoc = PdfDocumentRecord.createSanitized(
            id = "restored-uuid-missing",
            documentUri = "content://other_device/book.pdf",
            fileName = "book.pdf",
            pageCount = 15,
            currentPageIndex = 6,
            customDefaultSpeedPxPerSec = 175.0f,
            isAvailable = true
        )
        val payload = BackupPayload(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 120f,
            documents = listOf(readableDoc, missingDoc)
        )
        val backupUri = mockk<Uri>(relaxed = true)
        every { backupUri.toString() } returns "content://backup/device_a.db"

        coEvery { backupRepo.previewBackup("content://backup/device_a.db") } returns
            BackupParseResult.Success(payload, payload.toSummary())
        coEvery { backupRepo.restoreBackup(payload, RestoreMode.MERGE) } returns
            Result.success(BackupRestoreResult(mode = RestoreMode.MERGE, summary = payload.toSummary()))
        coEvery { documentStore.getAllDocumentsSnapshot() } returns listOf(readableDoc, missingDoc)
        coEvery { availabilityChecker.isReadable("content://device/ok.pdf") } returns true
        coEvery { availabilityChecker.isReadable("content://other_device/book.pdf") } returns false

        val viewModel = SettingsViewModel(
            themePreferencesRepository = themePreferencesRepository,
            backupRepository = backupRepo,
            documentStore = documentStore,
            availabilityChecker = availabilityChecker
        )

        viewModel.onIntent(SettingsIntent.InspectBackupUri(backupUri))
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(SettingsIntent.ConfirmRestore)
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify(exactly = 1) {
            documentStore.updateAvailabilityBatch(
                match { it.size == 1 && it["content://other_device/book.pdf"] == false }
            )
        }
    }

    @Test
    fun confirmRestore_failure_setsErrorMessageAndClearsProgress() = runTest {
        val backupRepo = mockk<BackupRepository>()
        val payload = BackupPayload(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0"
        )
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns "content://backup/err.db"

        coEvery { backupRepo.previewBackup("content://backup/err.db") } returns
            BackupParseResult.Success(payload, payload.toSummary())
        coEvery { backupRepo.restoreBackup(payload, RestoreMode.MERGE) } returns
            Result.failure(IllegalStateException("SQLite write failed"))

        val viewModel = SettingsViewModel(
            themePreferencesRepository = themePreferencesRepository,
            backupRepository = backupRepo
        )

        viewModel.onIntent(SettingsIntent.InspectBackupUri(uri))
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(SettingsIntent.ConfirmRestore)
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(viewModel.viewState.value.pendingRestorePreview)
        assertFalse(viewModel.viewState.value.isBackupInProgress)
        assertTrue(viewModel.viewState.value.errorMessage?.contains("SQLite write failed") == true)
    }

    @Test
    fun dismissError_clearsErrorMessage() = runTest {
        val backupRepo = mockk<BackupRepository>()
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns "content://backup/fail.db"
        coEvery { backupRepo.exportBackup("content://backup/fail.db") } returns
            Result.failure(IOException("Write error"))

        val viewModel = SettingsViewModel(
            themePreferencesRepository = themePreferencesRepository,
            backupRepository = backupRepo
        )

        viewModel.onIntent(SettingsIntent.ExportBackupToUri(uri))
        testDispatcher.scheduler.advanceUntilIdle()
        assertNotNull(viewModel.viewState.value.errorMessage)

        viewModel.onIntent(SettingsIntent.DismissError)
        assertNull(viewModel.viewState.value.errorMessage)
    }

    @Test
    fun selectThemeMode_rapidConsecutiveClicks_persistsLatestSequentiallyWithoutFlicker() = runTest {
        val darkGate = CompletableDeferred<Unit>()
        val lightGate = CompletableDeferred<Unit>()
        val startedWrites = mutableListOf<AppThemeMode>()
        val persistedOrder = mutableListOf<AppThemeMode>()

        coEvery { themePreferencesRepository.setThemeMode(any()) } coAnswers {
            val mode = firstArg<AppThemeMode>()
            startedWrites += mode
            when (mode) {
                AppThemeMode.DARK -> darkGate.await()
                AppThemeMode.LIGHT -> lightGate.await()
                AppThemeMode.SYSTEM -> Unit
            }
            persistedOrder += mode
            themeFlow.value = mode
        }

        val viewModel = SettingsViewModel(themePreferencesRepository = themePreferencesRepository)
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(SettingsIntent.SelectThemeMode(AppThemeMode.DARK))
        testDispatcher.scheduler.runCurrent()
        assertEquals(listOf(AppThemeMode.DARK), startedWrites)
        assertEquals(AppThemeMode.DARK, viewModel.viewState.value.themeMode)

        viewModel.onIntent(SettingsIntent.SelectThemeMode(AppThemeMode.LIGHT))
        assertEquals(AppThemeMode.LIGHT, viewModel.viewState.value.themeMode)
        assertEquals(listOf(AppThemeMode.DARK), startedWrites)

        val observedModesAfterLightClick = mutableListOf<AppThemeMode>()
        val collectorJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.viewState.collect { state ->
                observedModesAfterLightClick += state.themeMode
            }
        }

        // Complete the first write; intermediate DARK emission from observeThemeMode must not flicker UI
        darkGate.complete(Unit)
        testDispatcher.scheduler.runCurrent()

        assertEquals(listOf(AppThemeMode.DARK), persistedOrder)
        assertEquals(listOf(AppThemeMode.DARK, AppThemeMode.LIGHT), startedWrites)
        assertEquals(AppThemeMode.LIGHT, viewModel.viewState.value.themeMode)

        // Complete the latest write
        lightGate.complete(Unit)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf(AppThemeMode.DARK, AppThemeMode.LIGHT), persistedOrder)
        assertEquals(AppThemeMode.LIGHT, themeFlow.value)
        assertEquals(AppThemeMode.LIGHT, viewModel.viewState.value.themeMode)
        assertTrue(observedModesAfterLightClick.all { it == AppThemeMode.LIGHT })
        collectorJob.cancel()
    }

    @Test
    fun selectThemeMode_rapidClicksBeforeWorkerStarts_conflatesAndPersistsLatest() = runTest {
        val viewModel = SettingsViewModel(themePreferencesRepository = themePreferencesRepository)
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(SettingsIntent.SelectThemeMode(AppThemeMode.DARK))
        viewModel.onIntent(SettingsIntent.SelectThemeMode(AppThemeMode.LIGHT))
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(AppThemeMode.LIGHT, themeFlow.value)
        assertEquals(AppThemeMode.LIGHT, viewModel.viewState.value.themeMode)
        coVerify(exactly = 0) { themePreferencesRepository.setThemeMode(AppThemeMode.DARK) }
        coVerify(exactly = 1) { themePreferencesRepository.setThemeMode(AppThemeMode.LIGHT) }
    }

    @Test
    fun observeThemeMode_delayedInitialEmission_doesNotOverwriteInProgressUserSelection() = runTest {
        val delayedThemeFlow = MutableSharedFlow<AppThemeMode>(extraBufferCapacity = 4)
        val writeGate = CompletableDeferred<Unit>()
        val repo = mockk<ThemePreferencesRepository>(relaxed = true)
        every { repo.observeThemeMode() } returns delayedThemeFlow
        coEvery { repo.setThemeMode(AppThemeMode.DARK) } coAnswers {
            writeGate.await()
            delayedThemeFlow.tryEmit(AppThemeMode.DARK)
        }

        val viewModel = SettingsViewModel(themePreferencesRepository = repo)
        testDispatcher.scheduler.runCurrent()

        viewModel.onIntent(SettingsIntent.SelectThemeMode(AppThemeMode.DARK))
        testDispatcher.scheduler.runCurrent()
        assertEquals(AppThemeMode.DARK, viewModel.viewState.value.themeMode)

        // Cold-start persisted value arrives after user already selected DARK
        delayedThemeFlow.tryEmit(AppThemeMode.LIGHT)
        testDispatcher.scheduler.runCurrent()
        assertEquals(AppThemeMode.DARK, viewModel.viewState.value.themeMode)

        writeGate.complete(Unit)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(AppThemeMode.DARK, viewModel.viewState.value.themeMode)
    }

    @Test
    fun selectThemeMode_persistenceFailure_setsErrorMessageAndRevertsToLastPersistedThemeMode() = runTest {
        themeFlow.value = AppThemeMode.LIGHT
        coEvery { themePreferencesRepository.setThemeMode(AppThemeMode.DARK) } throws IOException("Disk full")

        val viewModel = SettingsViewModel(themePreferencesRepository = themePreferencesRepository)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(AppThemeMode.LIGHT, viewModel.viewState.value.themeMode)

        viewModel.onIntent(SettingsIntent.SelectThemeMode(AppThemeMode.DARK))
        assertEquals(AppThemeMode.DARK, viewModel.viewState.value.themeMode)

        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(AppThemeMode.LIGHT, viewModel.viewState.value.themeMode)
        assertTrue(viewModel.viewState.value.errorMessage?.contains("Disk full") == true)
    }

    @Test
    fun selectThemeMode_olderWriteFailureWhileNewerWritePending_keepsNewerSelection() = runTest {
        themeFlow.value = AppThemeMode.LIGHT
        val darkGate = CompletableDeferred<Unit>()
        val systemGate = CompletableDeferred<Unit>()

        coEvery { themePreferencesRepository.setThemeMode(AppThemeMode.DARK) } coAnswers {
            darkGate.await()
            throw IOException("Transient write error")
        }
        coEvery { themePreferencesRepository.setThemeMode(AppThemeMode.SYSTEM) } coAnswers {
            systemGate.await()
            themeFlow.value = AppThemeMode.SYSTEM
        }

        val viewModel = SettingsViewModel(themePreferencesRepository = themePreferencesRepository)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(AppThemeMode.LIGHT, viewModel.viewState.value.themeMode)

        viewModel.onIntent(SettingsIntent.SelectThemeMode(AppThemeMode.DARK))
        testDispatcher.scheduler.runCurrent()
        viewModel.onIntent(SettingsIntent.SelectThemeMode(AppThemeMode.SYSTEM))
        assertEquals(AppThemeMode.SYSTEM, viewModel.viewState.value.themeMode)

        darkGate.complete(Unit)
        testDispatcher.scheduler.runCurrent()
        assertEquals(AppThemeMode.SYSTEM, viewModel.viewState.value.themeMode)

        systemGate.complete(Unit)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(AppThemeMode.SYSTEM, viewModel.viewState.value.themeMode)
        assertEquals(AppThemeMode.SYSTEM, themeFlow.value)
    }

    @Test
    fun observeThemeMode_postRestoreEmissionAfterSettledManualWrite_updatesViewStateImmediately() = runTest {
        themeFlow.value = AppThemeMode.LIGHT
        val viewModel = SettingsViewModel(themePreferencesRepository = themePreferencesRepository)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(AppThemeMode.LIGHT, viewModel.viewState.value.themeMode)

        viewModel.onIntent(SettingsIntent.SelectThemeMode(AppThemeMode.DARK))
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(AppThemeMode.DARK, viewModel.viewState.value.themeMode)

        // Simulates backup restore emitting a new persisted theme once no manual write is pending
        themeFlow.value = AppThemeMode.SYSTEM
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(AppThemeMode.SYSTEM, viewModel.viewState.value.themeMode)
    }

    @Test
    fun confirmRestore_keepsBackupInProgressDuringRevalidationAndBlocksConcurrentReentrancy() = runTest {
        val backupRepo = mockk<BackupRepository>()
        val documentStore = mockk<PdfDocumentStore>(relaxed = true)
        val availabilityChecker = mockk<DocumentAvailabilityChecker>()
        val revalidationGate = CompletableDeferred<Boolean>()

        val missingDoc = PdfDocumentRecord.createSanitized(
            id = "restored-uuid-missing",
            documentUri = "content://other_device/book.pdf",
            fileName = "book.pdf",
            pageCount = 15,
            isAvailable = true
        )
        val payload = BackupPayload(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 120f,
            documents = listOf(missingDoc)
        )
        val backupUri = mockk<Uri>(relaxed = true)
        every { backupUri.toString() } returns "content://backup/reval.db"
        val secondaryUri = mockk<Uri>(relaxed = true)
        every { secondaryUri.toString() } returns "content://backup/other.db"

        coEvery { backupRepo.previewBackup("content://backup/reval.db") } returns
            BackupParseResult.Success(payload, payload.toSummary())
        coEvery { backupRepo.restoreBackup(payload, RestoreMode.MERGE) } returns
            Result.success(BackupRestoreResult(mode = RestoreMode.MERGE, summary = payload.toSummary()))
        coEvery { documentStore.getAllDocumentsSnapshot() } returns listOf(missingDoc)
        coEvery { availabilityChecker.isReadable("content://other_device/book.pdf") } coAnswers {
            revalidationGate.await()
        }

        val viewModel = SettingsViewModel(
            themePreferencesRepository = themePreferencesRepository,
            backupRepository = backupRepo,
            documentStore = documentStore,
            availabilityChecker = availabilityChecker
        )

        viewModel.onIntent(SettingsIntent.InspectBackupUri(backupUri))
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.sideEffects.test {
            viewModel.onIntent(SettingsIntent.ConfirmRestore)
            testDispatcher.scheduler.runCurrent()

            coVerify(exactly = 1) { backupRepo.restoreBackup(payload, RestoreMode.MERGE) }
            assertTrue(viewModel.viewState.value.isBackupInProgress)

            // Reentrant backup/restore actions must be ignored while revalidation is still in progress
            viewModel.onIntent(SettingsIntent.OpenBackupDialog)
            viewModel.onIntent(SettingsIntent.ExportBackupToUri(secondaryUri))
            viewModel.onIntent(SettingsIntent.InspectBackupUri(secondaryUri))
            viewModel.onIntent(SettingsIntent.ConfirmRestore)
            testDispatcher.scheduler.runCurrent()

            assertFalse(viewModel.viewState.value.isBackupDialogVisible)
            coVerify(exactly = 0) { backupRepo.exportBackup(any()) }
            coVerify(exactly = 1) { backupRepo.previewBackup(any()) }
            coVerify(exactly = 1) { backupRepo.restoreBackup(any(), any()) }

            revalidationGate.complete(false)
            testDispatcher.scheduler.advanceUntilIdle()

            assertFalse(viewModel.viewState.value.isBackupInProgress)
            coVerify(exactly = 1) {
                documentStore.updateAvailabilityBatch(
                    match { it.size == 1 && it["content://other_device/book.pdf"] == false }
                )
            }
            val toast = awaitItem() as SettingsSideEffect.ShowToast
            assertTrue(toast.message.contains("Backup SQLite restaurado"))
        }
    }

    @Test
    fun confirmRestore_revalidationFailure_preservesRestoreSuccessAndClearsProgress() = runTest {
        val backupRepo = mockk<BackupRepository>()
        val documentStore = mockk<PdfDocumentStore>(relaxed = true)
        val availabilityChecker = mockk<DocumentAvailabilityChecker>()

        val doc = PdfDocumentRecord.createSanitized(
            id = "restored-uuid-1",
            documentUri = "content://other_device/doc.pdf",
            fileName = "doc.pdf",
            pageCount = 8,
            isAvailable = true
        )
        val payload = BackupPayload(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 120f,
            documents = listOf(doc)
        )
        val backupUri = mockk<Uri>(relaxed = true)
        every { backupUri.toString() } returns "content://backup/reval_err.db"

        coEvery { backupRepo.previewBackup("content://backup/reval_err.db") } returns
            BackupParseResult.Success(payload, payload.toSummary())
        coEvery { backupRepo.restoreBackup(payload, RestoreMode.MERGE) } returns
            Result.success(BackupRestoreResult(mode = RestoreMode.MERGE, summary = payload.toSummary()))
        coEvery { documentStore.getAllDocumentsSnapshot() } returns listOf(doc)
        coEvery { availabilityChecker.isReadable("content://other_device/doc.pdf") } throws
            SecurityException("SAF permission revoked")

        val viewModel = SettingsViewModel(
            themePreferencesRepository = themePreferencesRepository,
            backupRepository = backupRepo,
            documentStore = documentStore,
            availabilityChecker = availabilityChecker
        )

        viewModel.onIntent(SettingsIntent.InspectBackupUri(backupUri))
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.sideEffects.test {
            viewModel.onIntent(SettingsIntent.ConfirmRestore)
            testDispatcher.scheduler.advanceUntilIdle()

            assertFalse(viewModel.viewState.value.isBackupInProgress)
            assertNull(viewModel.viewState.value.errorMessage)
            val toast = awaitItem() as SettingsSideEffect.ShowToast
            assertTrue(toast.message.contains("Backup SQLite restaurado"))
        }
    }

    @Test
    fun backupOperations_ignoreReentrantIntentsWhileExportIsInProgress() = runTest {
        val backupRepo = mockk<BackupRepository>()
        val exportGate = CompletableDeferred<Result<BackupExportResult>>()
        val summary = BackupSummary(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 120f,
            sessionsCount = 1,
            customSpeedsCount = 0,
            recentsCount = 1,
            favoriteFoldersCount = 0,
            annotationsCount = 0
        )
        val uri1 = mockk<Uri>(relaxed = true)
        every { uri1.toString() } returns "content://backup/export1.db"
        val uri2 = mockk<Uri>(relaxed = true)
        every { uri2.toString() } returns "content://backup/export2.db"

        coEvery { backupRepo.exportBackup("content://backup/export1.db") } coAnswers {
            exportGate.await()
        }

        val viewModel = SettingsViewModel(
            themePreferencesRepository = themePreferencesRepository,
            backupRepository = backupRepo
        )

        viewModel.onIntent(SettingsIntent.ExportBackupToUri(uri1))
        assertTrue(viewModel.viewState.value.isBackupInProgress)

        // Immediate same-frame and mid-flight reentrant calls must all be ignored
        viewModel.onIntent(SettingsIntent.OpenBackupDialog)
        viewModel.onIntent(SettingsIntent.ExportBackupToUri(uri2))
        viewModel.onIntent(SettingsIntent.InspectBackupUri(uri2))
        testDispatcher.scheduler.runCurrent()

        assertFalse(viewModel.viewState.value.isBackupDialogVisible)
        coVerify(exactly = 1) { backupRepo.exportBackup("content://backup/export1.db") }
        coVerify(exactly = 0) { backupRepo.exportBackup("content://backup/export2.db") }
        coVerify(exactly = 0) { backupRepo.previewBackup(any()) }

        exportGate.complete(Result.success(BackupExportResult(summary)))
        testDispatcher.scheduler.advanceUntilIdle()
        assertFalse(viewModel.viewState.value.isBackupInProgress)
    }
}
