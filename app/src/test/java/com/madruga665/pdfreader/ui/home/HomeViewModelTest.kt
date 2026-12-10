package com.madruga665.pdfreader.ui.home

import android.net.Uri
import app.cash.turbine.test
import com.madruga665.pdfreader.core.home.FavoriteFoldersRepository
import com.madruga665.pdfreader.core.home.RecentsRepository
import com.madruga665.pdfreader.core.model.FavoriteFolder
import com.madruga665.pdfreader.core.model.FolderPdfItem
import com.madruga665.pdfreader.core.model.RecentDocument
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var recentsRepository: RecentsRepository
    private lateinit var favoriteFoldersRepository: FavoriteFoldersRepository
    private lateinit var viewModel: HomeViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockkStatic(Uri::class)
        val defaultMockUri = mockk<Uri>(relaxed = true)
        every { Uri.parse(any()) } returns defaultMockUri

        recentsRepository = mockk(relaxed = true)
        favoriteFoldersRepository = mockk(relaxed = true)

        coEvery { recentsRepository.getRecentDocuments() } returns flowOf(emptyList())
        coEvery { favoriteFoldersRepository.getFavoriteFolders() } returns flowOf(emptyList())

        viewModel = HomeViewModel(
            recentsRepository = recentsRepository,
            favoriteFoldersRepository = favoriteFoldersRepository
        )
    }

    @After
    fun tearDown() {
        unmockkStatic(Uri::class)
        Dispatchers.resetMain()
    }

    @Test
    fun openDocument_emitsNavigateToReaderSideEffect() = runTest {
        val uri = mockk<Uri>()

        viewModel.sideEffects.test {
            viewModel.onIntent(HomeIntent.OpenDocument(uri))
            testDispatcher.scheduler.advanceUntilIdle()

            val effect = awaitItem()
            assertTrue(effect is HomeSideEffect.NavigateToReader)
            assertEquals(uri, (effect as HomeSideEffect.NavigateToReader).uri)
        }
    }

    @Test
    fun removeRecent_callsRepository() = runTest {
        viewModel.onIntent(HomeIntent.RemoveRecent("content://pdf/1"))
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify { recentsRepository.removeRecentDocument("content://pdf/1") }
    }

    @Test
    fun selectFolder_loadsContainedPdfs() = runTest {
        val folderUri = mockk<Uri>()
        val folder = FavoriteFolder(
            treeUri = "content://tree/folder",
            displayName = "My Books",
            cachedFileCount = 2
        )
        val pdfList = listOf(
            FolderPdfItem(uri = "content://pdf/1", fileName = "Book1.pdf"),
            FolderPdfItem(uri = "content://pdf/2", fileName = "Book2.pdf")
        )
        coEvery { favoriteFoldersRepository.scanFolderPdfs(any()) } returns Result.success(pdfList)

        viewModel.onIntent(HomeIntent.SelectFolder(folder))
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(folder, viewModel.viewState.value.activeFolder)
        assertEquals(2, viewModel.viewState.value.activeFolderPdfs.size)
    }

    @Test
    fun deselectFolder_clearsActiveFolder() = runTest {
        viewModel.onIntent(HomeIntent.SelectFolder(null))
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(viewModel.viewState.value.activeFolder)
        assertTrue(viewModel.viewState.value.activeFolderPdfs.isEmpty())
    }

    @Test
    fun exportBackup_success_emitsSummaryToastAndClearsLoading() = runTest {
        val backupRepo = mockk<com.madruga665.pdfreader.core.backup.BackupRepository>()
        val summary = com.madruga665.pdfreader.core.backup.BackupSummary(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 120f,
            sessionsCount = 4,
            customSpeedsCount = 2,
            recentsCount = 3,
            favoriteFoldersCount = 1,
            annotationsCount = 7
        )
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns "content://backup/export.json"
        coEvery { backupRepo.exportBackup("content://backup/export.json") } returns
            Result.success(com.madruga665.pdfreader.core.backup.BackupExportResult(summary))

        val vm = HomeViewModel(
            recentsRepository = recentsRepository,
            favoriteFoldersRepository = favoriteFoldersRepository,
            backupRepository = backupRepo
        )

        vm.sideEffects.test {
            vm.onIntent(HomeIntent.ExportBackupToUri(uri))
            testDispatcher.scheduler.advanceUntilIdle()

            val effect = awaitItem()
            assertTrue(effect is HomeSideEffect.ShowToast)
            val toast = effect as HomeSideEffect.ShowToast
            assertTrue(toast.isLong)
            val msg = toast.message
            assertTrue(msg.contains("4"))
            assertTrue(msg.contains("3"))
            assertTrue(msg.contains("1"))
            assertTrue(msg.contains("7 anotações"))
            assertEquals(false, vm.viewState.value.isBackupInProgress)
        }
    }

    @Test
    fun inspectBackup_validFile_opensPreviewWithMergeDefaultAndConfirmRestores() = runTest {
        val backupRepo = mockk<com.madruga665.pdfreader.core.backup.BackupRepository>()
        val payload = com.madruga665.pdfreader.core.backup.BackupPayload(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 120f
        )
        val summary = payload.toSummary()
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns "content://backup/in.json"

        coEvery { backupRepo.previewBackup("content://backup/in.json") } returns
            com.madruga665.pdfreader.core.backup.BackupParseResult.Success(payload, summary)
        coEvery {
            backupRepo.restoreBackup(payload, com.madruga665.pdfreader.core.backup.RestoreMode.REPLACE)
        } returns Result.success(
            com.madruga665.pdfreader.core.backup.BackupRestoreResult(
                mode = com.madruga665.pdfreader.core.backup.RestoreMode.REPLACE,
                summary = summary
            )
        )

        val vm = HomeViewModel(
            recentsRepository = recentsRepository,
            favoriteFoldersRepository = favoriteFoldersRepository,
            backupRepository = backupRepo
        )

        vm.onIntent(HomeIntent.InspectBackupUri(uri))
        testDispatcher.scheduler.advanceUntilIdle()

        val preview = vm.viewState.value.pendingRestorePreview
        assertTrue(preview != null)
        assertEquals(com.madruga665.pdfreader.core.backup.RestoreMode.MERGE, preview!!.selectedMode)

        vm.onIntent(HomeIntent.SelectRestoreMode(com.madruga665.pdfreader.core.backup.RestoreMode.REPLACE))
        assertEquals(
            com.madruga665.pdfreader.core.backup.RestoreMode.REPLACE,
            vm.viewState.value.pendingRestorePreview?.selectedMode
        )

        vm.sideEffects.test {
            vm.onIntent(HomeIntent.ConfirmRestore)
            testDispatcher.scheduler.advanceUntilIdle()

            coVerify(exactly = 1) {
                backupRepo.restoreBackup(payload, com.madruga665.pdfreader.core.backup.RestoreMode.REPLACE)
            }
            assertNull(vm.viewState.value.pendingRestorePreview)
            val effect = awaitItem()
            assertTrue(effect is HomeSideEffect.ShowToast)
            val toast = effect as HomeSideEffect.ShowToast
            assertTrue(toast.message.contains("0 anotações"))
        }
    }

    @Test
    fun inspectBackup_invalidFile_setsErrorMessageAndDoesNotOpenPreview() = runTest {
        val backupRepo = mockk<com.madruga665.pdfreader.core.backup.BackupRepository>()
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns "content://backup/invalid.db"

        coEvery { backupRepo.previewBackup("content://backup/invalid.db") } returns
            com.madruga665.pdfreader.core.backup.BackupParseResult.Failure(
                reason = com.madruga665.pdfreader.core.backup.BackupErrorReason.INVALID_SQLITE_FILE,
                message = "Arquivo selecionado não é um banco de dados SQLite válido (.db)."
            )

        val vm = HomeViewModel(
            recentsRepository = recentsRepository,
            favoriteFoldersRepository = favoriteFoldersRepository,
            backupRepository = backupRepo
        )

        vm.onIntent(HomeIntent.InspectBackupUri(uri))
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(vm.viewState.value.pendingRestorePreview)
        assertEquals(
            "Arquivo selecionado não é um banco de dados SQLite válido (.db).",
            vm.viewState.value.errorMessage
        )
    }

    @Test
    fun dismissRestorePreview_clearsPreviewWithoutCallingRestore() = runTest {
        val backupRepo = mockk<com.madruga665.pdfreader.core.backup.BackupRepository>(relaxed = true)
        val payload = com.madruga665.pdfreader.core.backup.BackupPayload(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0"
        )
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns "content://backup/in.json"
        coEvery { backupRepo.previewBackup("content://backup/in.json") } returns
            com.madruga665.pdfreader.core.backup.BackupParseResult.Success(payload, payload.toSummary())

        val vm = HomeViewModel(
            recentsRepository = recentsRepository,
            favoriteFoldersRepository = favoriteFoldersRepository,
            backupRepository = backupRepo
        )

        vm.onIntent(HomeIntent.InspectBackupUri(uri))
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(vm.viewState.value.pendingRestorePreview != null)

        vm.onIntent(HomeIntent.DismissRestorePreview)
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(vm.viewState.value.pendingRestorePreview)
        coVerify(exactly = 0) { backupRepo.restoreBackup(any(), any()) }
    }

    @Test
    fun selectFolder_permissionFailure_clearsActiveFolderAndSetsError() = runTest {
        val folder = FavoriteFolder(
            treeUri = "content://tree/revoked",
            displayName = "Revoked Folder",
            cachedFileCount = 3
        )
        coEvery { favoriteFoldersRepository.scanFolderPdfs(any()) } returns
            Result.failure(SecurityException("Permission revoked"))

        viewModel.onIntent(HomeIntent.SelectFolder(folder))
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(viewModel.viewState.value.activeFolder)
        assertTrue(viewModel.viewState.value.activeFolderPdfs.isEmpty())
        assertEquals(false, viewModel.viewState.value.isLoading)
        assertTrue(viewModel.viewState.value.errorMessage?.contains("Permission revoked") == true)
    }

    @Test
    fun exportBackup_failure_setsErrorMessageAndClearsProgress() = runTest {
        val backupRepo = mockk<com.madruga665.pdfreader.core.backup.BackupRepository>()
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns "content://backup/fail.json"
        coEvery { backupRepo.exportBackup("content://backup/fail.json") } returns
            Result.failure(java.io.IOException("Storage full"))

        val vm = HomeViewModel(
            recentsRepository = recentsRepository,
            favoriteFoldersRepository = favoriteFoldersRepository,
            backupRepository = backupRepo
        )

        vm.onIntent(HomeIntent.ExportBackupToUri(uri))
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(false, vm.viewState.value.isBackupInProgress)
        assertTrue(vm.viewState.value.errorMessage?.contains("Storage full") == true)
    }

    @Test
    fun confirmRestore_mergeMode_emitsLongToastAndCallsMergeRestore() = runTest {
        val backupRepo = mockk<com.madruga665.pdfreader.core.backup.BackupRepository>()
        val payload = com.madruga665.pdfreader.core.backup.BackupPayload(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 110f
        )
        val summary = payload.toSummary().copy(annotationsCount = 5)
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns "content://backup/merge.json"

        coEvery { backupRepo.previewBackup("content://backup/merge.json") } returns
            com.madruga665.pdfreader.core.backup.BackupParseResult.Success(payload, summary)
        coEvery {
            backupRepo.restoreBackup(payload, com.madruga665.pdfreader.core.backup.RestoreMode.MERGE)
        } returns Result.success(
            com.madruga665.pdfreader.core.backup.BackupRestoreResult(
                mode = com.madruga665.pdfreader.core.backup.RestoreMode.MERGE,
                summary = summary
            )
        )

        val vm = HomeViewModel(
            recentsRepository = recentsRepository,
            favoriteFoldersRepository = favoriteFoldersRepository,
            backupRepository = backupRepo
        )

        vm.onIntent(HomeIntent.InspectBackupUri(uri))
        testDispatcher.scheduler.advanceUntilIdle()

        vm.sideEffects.test {
            vm.onIntent(HomeIntent.ConfirmRestore)
            testDispatcher.scheduler.advanceUntilIdle()

            coVerify(exactly = 1) {
                backupRepo.restoreBackup(payload, com.madruga665.pdfreader.core.backup.RestoreMode.MERGE)
            }
            val effect = awaitItem()
            assertTrue(effect is HomeSideEffect.ShowToast)
            val toast = effect as HomeSideEffect.ShowToast
            assertTrue(toast.isLong)
            assertTrue(toast.message.contains("Mesclar"))
            assertTrue(toast.message.contains("5 anotações"))
        }
    }

    @Test
    fun backupToasts_useSingularLabelWhenExactlyOneAnnotation() = runTest {
        val backupRepo = mockk<com.madruga665.pdfreader.core.backup.BackupRepository>()
        val payload = com.madruga665.pdfreader.core.backup.BackupPayload(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 120f
        )
        val summary = com.madruga665.pdfreader.core.backup.BackupSummary(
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
            Result.success(com.madruga665.pdfreader.core.backup.BackupExportResult(summary))
        coEvery { backupRepo.previewBackup("content://backup/single_restore.db") } returns
            com.madruga665.pdfreader.core.backup.BackupParseResult.Success(payload, summary)
        coEvery {
            backupRepo.restoreBackup(payload, com.madruga665.pdfreader.core.backup.RestoreMode.MERGE)
        } returns Result.success(
            com.madruga665.pdfreader.core.backup.BackupRestoreResult(
                mode = com.madruga665.pdfreader.core.backup.RestoreMode.MERGE,
                summary = summary
            )
        )

        val vm = HomeViewModel(
            recentsRepository = recentsRepository,
            favoriteFoldersRepository = favoriteFoldersRepository,
            backupRepository = backupRepo
        )

        vm.sideEffects.test {
            vm.onIntent(HomeIntent.ExportBackupToUri(exportUri))
            testDispatcher.scheduler.advanceUntilIdle()

            val exportToast = awaitItem() as HomeSideEffect.ShowToast
            assertTrue(exportToast.message.contains("1 anotação"))
            assertFalse(exportToast.message.contains("1 anotações"))

            vm.onIntent(HomeIntent.InspectBackupUri(restoreUri))
            testDispatcher.scheduler.advanceUntilIdle()
            vm.onIntent(HomeIntent.ConfirmRestore)
            testDispatcher.scheduler.advanceUntilIdle()

            val restoreToast = awaitItem() as HomeSideEffect.ShowToast
            assertTrue(restoreToast.message.contains("1 anotação"))
            assertFalse(restoreToast.message.contains("1 anotações"))
        }
    }

    @Test
    fun confirmRestore_failure_setsErrorMessageAndClearsProgress() = runTest {
        val backupRepo = mockk<com.madruga665.pdfreader.core.backup.BackupRepository>()
        val payload = com.madruga665.pdfreader.core.backup.BackupPayload(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0"
        )
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns "content://backup/err.json"

        coEvery { backupRepo.previewBackup("content://backup/err.json") } returns
            com.madruga665.pdfreader.core.backup.BackupParseResult.Success(payload, payload.toSummary())
        coEvery {
            backupRepo.restoreBackup(payload, com.madruga665.pdfreader.core.backup.RestoreMode.MERGE)
        } returns Result.failure(IllegalStateException("DataStore write failed"))

        val vm = HomeViewModel(
            recentsRepository = recentsRepository,
            favoriteFoldersRepository = favoriteFoldersRepository,
            backupRepository = backupRepo
        )

        vm.onIntent(HomeIntent.InspectBackupUri(uri))
        testDispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(HomeIntent.ConfirmRestore)
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(vm.viewState.value.pendingRestorePreview)
        assertEquals(false, vm.viewState.value.isBackupInProgress)
        assertTrue(vm.viewState.value.errorMessage?.contains("DataStore write failed") == true)
    }

    @Test
    fun refresh_checksAvailabilityAndMarksUnreadableRecentsUnavailable() = runTest {
        val availabilityChecker = mockk<com.madruga665.pdfreader.core.documents.DocumentAvailabilityChecker>(relaxed = true)
        val availableDoc = RecentDocument(
            id = "id-1",
            uri = "content://pdf/ok.pdf",
            fileName = "ok.pdf",
            pageCount = 5,
            lastReadPageIndex = 1,
            progressRatio = 0.2f,
            lastAccessedTimestamp = 2000L,
            isAvailable = true
        )
        val missingDoc = RecentDocument(
            id = "id-2",
            uri = "content://pdf/missing.pdf",
            fileName = "missing.pdf",
            pageCount = 10,
            lastReadPageIndex = 4,
            progressRatio = 0.4f,
            lastAccessedTimestamp = 1000L,
            isAvailable = true
        )
        coEvery { recentsRepository.getRecentDocuments() } returns flowOf(listOf(availableDoc, missingDoc))
        coEvery { availabilityChecker.isReadable("content://pdf/ok.pdf") } returns true
        coEvery { availabilityChecker.isReadable("content://pdf/missing.pdf") } returns false

        val vm = HomeViewModel(
            recentsRepository = recentsRepository,
            favoriteFoldersRepository = favoriteFoldersRepository,
            availabilityChecker = availabilityChecker
        )
        testDispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(HomeIntent.Refresh)
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify(atLeast = 1) {
            recentsRepository.updateAvailabilityBatch(
                match { it["content://pdf/missing.pdf"] == false }
            )
        }
    }

    @Test
    fun requestRelinkPdf_emitsLaunchRelinkPdfPickerSideEffect() = runTest {
        viewModel.sideEffects.test {
            viewModel.onIntent(HomeIntent.RequestRelinkPdf("doc-uuid-1"))
            testDispatcher.scheduler.advanceUntilIdle()

            val effect = awaitItem()
            assertTrue(effect is HomeSideEffect.LaunchRelinkPdfPicker)
            assertEquals("doc-uuid-1", (effect as HomeSideEffect.LaunchRelinkPdfPicker).documentId)
        }
    }

    @Test
    fun completeRelinkPdf_validPdf_relinksPreservingIdAndNavigatesToReader() = runTest {
        val documentStore = mockk<com.madruga665.pdfreader.core.storage.PdfDocumentStore>(relaxed = true)
        val availabilityChecker = mockk<com.madruga665.pdfreader.core.documents.DocumentAvailabilityChecker>(relaxed = true)
        val target = com.madruga665.pdfreader.core.model.PdfDocumentRecord.createSanitized(
            id = "doc-uuid-1",
            documentUri = "content://pdf/old.pdf",
            fileName = "old.pdf",
            pageCount = 10,
            currentPageIndex = 5,
            customDefaultSpeedPxPerSec = 160.0f,
            isAvailable = false
        )
        val relinked = target.copy(
            documentUri = "content://pdf/new.pdf",
            fileName = "new.pdf",
            pageCount = 3,
            currentPageIndex = 2,
            isAvailable = true
        )
        val newUri = mockk<Uri>(relaxed = true)
        every { newUri.toString() } returns "content://pdf/new.pdf"

        coEvery { documentStore.getById("doc-uuid-1") } returns target
        coEvery { documentStore.getByUri("content://pdf/new.pdf") } returns null
        coEvery { availabilityChecker.inspectPdf("content://pdf/new.pdf") } returns Result.success(
            com.madruga665.pdfreader.core.documents.InspectedPdfMetadata(
                uri = "content://pdf/new.pdf",
                fileName = "new.pdf",
                pageCount = 3
            )
        )
        coEvery {
            documentStore.relinkDocument(
                targetDocumentId = "doc-uuid-1",
                newUri = "content://pdf/new.pdf",
                newFileName = "new.pdf",
                newPageCount = 3,
                consolidateConflictingDocumentId = null,
                nowMillis = any()
            )
        } returns Result.success(relinked)

        val vm = HomeViewModel(
            recentsRepository = recentsRepository,
            favoriteFoldersRepository = favoriteFoldersRepository,
            documentStore = documentStore,
            availabilityChecker = availabilityChecker
        )

        vm.sideEffects.test {
            vm.onIntent(HomeIntent.CompleteRelinkPdf("doc-uuid-1", newUri))
            testDispatcher.scheduler.advanceUntilIdle()

            coVerify(exactly = 1) { availabilityChecker.takePersistableReadPermission("content://pdf/new.pdf") }
            val effect = awaitItem()
            assertTrue(effect is HomeSideEffect.NavigateToReader)
            assertEquals(newUri, (effect as HomeSideEffect.NavigateToReader).uri)
        }
    }

    @Test
    fun completeRelinkPdf_invalidFile_preservesOriginalAndEmitsErrorToast() = runTest {
        val documentStore = mockk<com.madruga665.pdfreader.core.storage.PdfDocumentStore>(relaxed = true)
        val availabilityChecker = mockk<com.madruga665.pdfreader.core.documents.DocumentAvailabilityChecker>(relaxed = true)
        val target = com.madruga665.pdfreader.core.model.PdfDocumentRecord.createSanitized(
            id = "doc-uuid-1",
            documentUri = "content://pdf/old.pdf",
            fileName = "old.pdf",
            pageCount = 10,
            isAvailable = false
        )
        val badUri = mockk<Uri>(relaxed = true)
        every { badUri.toString() } returns "content://files/not_a_pdf.txt"

        coEvery { documentStore.getById("doc-uuid-1") } returns target
        coEvery { availabilityChecker.inspectPdf("content://files/not_a_pdf.txt") } returns
            Result.failure(IllegalArgumentException("Arquivo não é um PDF válido"))

        val vm = HomeViewModel(
            recentsRepository = recentsRepository,
            favoriteFoldersRepository = favoriteFoldersRepository,
            documentStore = documentStore,
            availabilityChecker = availabilityChecker
        )

        vm.sideEffects.test {
            vm.onIntent(HomeIntent.CompleteRelinkPdf("doc-uuid-1", badUri))
            testDispatcher.scheduler.advanceUntilIdle()

            val effect = awaitItem()
            assertTrue(effect is HomeSideEffect.ShowToast)
            val toast = effect as HomeSideEffect.ShowToast
            assertTrue(toast.isLong)
            assertTrue(toast.message.contains("Arquivo não é um PDF válido"))
            assertNull(vm.viewState.value.errorMessage)
            coVerify(exactly = 0) { documentStore.relinkDocument(any(), any(), any(), any(), any(), any()) }
        }
    }

    @Test
    fun confirmConsolidateRelinkConflict_failure_emitsErrorToast() = runTest {
        val documentStore = mockk<com.madruga665.pdfreader.core.storage.PdfDocumentStore>(relaxed = true)
        val availabilityChecker = mockk<com.madruga665.pdfreader.core.documents.DocumentAvailabilityChecker>(relaxed = true)
        val target = com.madruga665.pdfreader.core.model.PdfDocumentRecord.createSanitized(
            id = "doc-uuid-a",
            documentUri = "content://pdf/a.pdf",
            fileName = "a.pdf",
            pageCount = 10,
            isAvailable = false
        )
        val conflicting = com.madruga665.pdfreader.core.model.PdfDocumentRecord.createSanitized(
            id = "doc-uuid-b",
            documentUri = "content://pdf/b.pdf",
            fileName = "b.pdf",
            pageCount = 6,
            isAvailable = true
        )
        val conflictUri = mockk<Uri>(relaxed = true)
        every { conflictUri.toString() } returns "content://pdf/b.pdf"

        coEvery { documentStore.getById("doc-uuid-a") } returns target
        coEvery { documentStore.getByUri("content://pdf/b.pdf") } returns conflicting
        coEvery { availabilityChecker.inspectPdf("content://pdf/b.pdf") } returns Result.success(
            com.madruga665.pdfreader.core.documents.InspectedPdfMetadata(
                uri = "content://pdf/b.pdf",
                fileName = "b.pdf",
                pageCount = 6
            )
        )
        coEvery {
            documentStore.relinkDocument(
                targetDocumentId = "doc-uuid-a",
                newUri = "content://pdf/b.pdf",
                newFileName = "b.pdf",
                newPageCount = 6,
                consolidateConflictingDocumentId = "doc-uuid-b",
                nowMillis = any()
            )
        } returns Result.failure(IllegalStateException("SQLite lock error"))

        val vm = HomeViewModel(
            recentsRepository = recentsRepository,
            favoriteFoldersRepository = favoriteFoldersRepository,
            documentStore = documentStore,
            availabilityChecker = availabilityChecker
        )

        vm.onIntent(HomeIntent.CompleteRelinkPdf("doc-uuid-a", conflictUri))
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(vm.viewState.value.relinkConflict != null)

        vm.sideEffects.test {
            vm.onIntent(HomeIntent.ConfirmConsolidateRelinkConflict)
            testDispatcher.scheduler.advanceUntilIdle()

            val effect = awaitItem()
            assertTrue(effect is HomeSideEffect.ShowToast)
            val toast = effect as HomeSideEffect.ShowToast
            assertTrue(toast.isLong)
            assertTrue(toast.message.contains("SQLite lock error"))
            assertNull(vm.viewState.value.errorMessage)
        }
    }

    @Test
    fun completeRelinkPdf_uriConflict_exposesConflictDialogAndSupportsConsolidation() = runTest {
        val documentStore = mockk<com.madruga665.pdfreader.core.storage.PdfDocumentStore>(relaxed = true)
        val availabilityChecker = mockk<com.madruga665.pdfreader.core.documents.DocumentAvailabilityChecker>(relaxed = true)
        val target = com.madruga665.pdfreader.core.model.PdfDocumentRecord.createSanitized(
            id = "doc-uuid-a",
            documentUri = "content://pdf/a.pdf",
            fileName = "a.pdf",
            pageCount = 10,
            customDefaultSpeedPxPerSec = 160.0f,
            isAvailable = false
        )
        val conflicting = com.madruga665.pdfreader.core.model.PdfDocumentRecord.createSanitized(
            id = "doc-uuid-b",
            documentUri = "content://pdf/b.pdf",
            fileName = "b.pdf",
            pageCount = 6,
            isAvailable = true
        )
        val conflictUri = mockk<Uri>(relaxed = true)
        every { conflictUri.toString() } returns "content://pdf/b.pdf"
        every { Uri.parse("content://pdf/b.pdf") } returns conflictUri

        coEvery { documentStore.getById("doc-uuid-a") } returns target
        coEvery { documentStore.getByUri("content://pdf/b.pdf") } returns conflicting
        coEvery { availabilityChecker.inspectPdf("content://pdf/b.pdf") } returns Result.success(
            com.madruga665.pdfreader.core.documents.InspectedPdfMetadata(
                uri = "content://pdf/b.pdf",
                fileName = "b.pdf",
                pageCount = 6
            )
        )
        coEvery {
            documentStore.relinkDocument(
                targetDocumentId = "doc-uuid-a",
                newUri = "content://pdf/b.pdf",
                newFileName = "b.pdf",
                newPageCount = 6,
                consolidateConflictingDocumentId = "doc-uuid-b",
                nowMillis = any()
            )
        } returns Result.success(target.copy(documentUri = "content://pdf/b.pdf", fileName = "b.pdf", pageCount = 6, isAvailable = true))

        val vm = HomeViewModel(
            recentsRepository = recentsRepository,
            favoriteFoldersRepository = favoriteFoldersRepository,
            documentStore = documentStore,
            availabilityChecker = availabilityChecker
        )

        vm.onIntent(HomeIntent.CompleteRelinkPdf("doc-uuid-a", conflictUri))
        testDispatcher.scheduler.advanceUntilIdle()

        val conflict = vm.viewState.value.relinkConflict
        assertTrue(conflict != null)
        assertEquals("doc-uuid-a", conflict!!.targetRecord.id)
        assertEquals("doc-uuid-b", conflict.conflictingRecord.id)

        vm.sideEffects.test {
            vm.onIntent(HomeIntent.ConfirmConsolidateRelinkConflict)
            testDispatcher.scheduler.advanceUntilIdle()

            assertNull(vm.viewState.value.relinkConflict)
            val effect = awaitItem()
            assertTrue(effect is HomeSideEffect.NavigateToReader)
        }
    }

    @Test
    fun confirmRestore_revalidatesRestoredDocumentsAndSupportsRelinkPreservingCustomSpeed() = runTest {
        val backupRepo = mockk<com.madruga665.pdfreader.core.backup.BackupRepository>()
        val documentStore = mockk<com.madruga665.pdfreader.core.storage.PdfDocumentStore>(relaxed = true)
        val availabilityChecker = mockk<com.madruga665.pdfreader.core.documents.DocumentAvailabilityChecker>(relaxed = true)

        val restoredDoc = com.madruga665.pdfreader.core.model.PdfDocumentRecord.createSanitized(
            id = "restored-uuid-1",
            documentUri = "content://other_device/book.pdf",
            fileName = "book.pdf",
            pageCount = 15,
            currentPageIndex = 6,
            customDefaultSpeedPxPerSec = 175.0f,
            isAvailable = true
        )
        val payload = com.madruga665.pdfreader.core.backup.BackupPayload(
            exportedAt = 1764100000000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 120f,
            documents = listOf(restoredDoc)
        )
        val backupUri = mockk<Uri>(relaxed = true)
        every { backupUri.toString() } returns "content://backup/device_a.db"

        coEvery { backupRepo.previewBackup("content://backup/device_a.db") } returns
            com.madruga665.pdfreader.core.backup.BackupParseResult.Success(payload, payload.toSummary())
        coEvery {
            backupRepo.restoreBackup(payload, com.madruga665.pdfreader.core.backup.RestoreMode.MERGE)
        } returns Result.success(
            com.madruga665.pdfreader.core.backup.BackupRestoreResult(
                mode = com.madruga665.pdfreader.core.backup.RestoreMode.MERGE,
                summary = payload.toSummary()
            )
        )
        coEvery { documentStore.getAllDocumentsSnapshot() } returns listOf(restoredDoc)
        coEvery { availabilityChecker.isReadable("content://other_device/book.pdf") } returns false

        val vm = HomeViewModel(
            recentsRepository = recentsRepository,
            favoriteFoldersRepository = favoriteFoldersRepository,
            backupRepository = backupRepo,
            documentStore = documentStore,
            availabilityChecker = availabilityChecker
        )

        vm.onIntent(HomeIntent.InspectBackupUri(backupUri))
        testDispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(HomeIntent.ConfirmRestore)
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify(exactly = 1) {
            documentStore.updateAvailabilityBatch(
                match { it["content://other_device/book.pdf"] == false }
            )
        }
    }

    @Test
    fun recentsSearch_toggleFilterClearClose_andResetsWhenRecentsBecomeEmpty() = runTest {
        val recentsFlow = kotlinx.coroutines.flow.MutableStateFlow(
            listOf(
                RecentDocument(
                    id = "doc-1",
                    uri = "content://pdf/1",
                    fileName = "Relatório Anual.pdf",
                    pageCount = 10,
                    lastReadPageIndex = 2,
                    progressRatio = 0.2f
                ),
                RecentDocument(
                    id = "doc-2",
                    uri = "content://pdf/2",
                    fileName = "Manual Kotlin.pdf",
                    pageCount = 20,
                    lastReadPageIndex = 5,
                    progressRatio = 0.25f
                )
            )
        )
        coEvery { recentsRepository.getRecentDocuments() } returns recentsFlow

        val vm = HomeViewModel(
            recentsRepository = recentsRepository,
            favoriteFoldersRepository = favoriteFoldersRepository
        )
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(false, vm.viewState.value.isRecentsSearchVisible)
        assertEquals(2, vm.viewState.value.filteredRecentDocuments.size)

        vm.onIntent(HomeIntent.ToggleRecentsSearch)
        assertEquals(true, vm.viewState.value.isRecentsSearchVisible)
        assertEquals(false, vm.viewState.value.hasActiveRecentsQuery)

        vm.onIntent(HomeIntent.UpdateRecentsSearchQuery("relatorio"))
        assertEquals(true, vm.viewState.value.hasActiveRecentsQuery)
        assertEquals(listOf("doc-1"), vm.viewState.value.filteredRecentDocuments.map { it.id })

        vm.onIntent(HomeIntent.UpdateRecentsSearchQuery("nao-existe"))
        assertTrue(vm.viewState.value.filteredRecentDocuments.isEmpty())
        assertEquals(false, vm.viewState.value.isEmpty)

        vm.onIntent(HomeIntent.ToggleRecentsSearch)
        assertEquals(false, vm.viewState.value.isRecentsSearchVisible)
        assertEquals("", vm.viewState.value.recentsSearchQuery)
        assertEquals(2, vm.viewState.value.filteredRecentDocuments.size)

        vm.onIntent(HomeIntent.UpdateRecentsSearchQuery("manual"))
        assertEquals(listOf("doc-2"), vm.viewState.value.filteredRecentDocuments.map { it.id })
        vm.onIntent(HomeIntent.CloseRecentsSearch)
        assertEquals(false, vm.viewState.value.isRecentsSearchVisible)
        assertEquals("", vm.viewState.value.recentsSearchQuery)

        vm.onIntent(HomeIntent.UpdateRecentsSearchQuery("manual"))
        recentsFlow.value = emptyList()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(false, vm.viewState.value.isRecentsSearchVisible)
        assertEquals("", vm.viewState.value.recentsSearchQuery)
    }

    @Test
    fun folderSearch_isIndependentFromRecentsSearch_andResetsOnCloseSwitchOrRemove() = runTest {
        val recents = listOf(
            RecentDocument(
                id = "doc-1",
                uri = "content://pdf/1",
                fileName = "Guia Rápido.pdf",
                pageCount = 5,
                lastReadPageIndex = 0,
                progressRatio = 0.0f
            )
        )
        coEvery { recentsRepository.getRecentDocuments() } returns flowOf(recents)

        val folderA = FavoriteFolder(treeUri = "content://tree/a", displayName = "Estudos", cachedFileCount = 2)
        val folderB = FavoriteFolder(treeUri = "content://tree/b", displayName = "Livros", cachedFileCount = 1)
        val pdfsA = listOf(
            FolderPdfItem(uri = "content://pdf/a1", fileName = "Cálculo I.pdf"),
            FolderPdfItem(uri = "content://pdf/a2", fileName = "Física Clássica.pdf")
        )
        val pdfsB = listOf(
            FolderPdfItem(uri = "content://pdf/b1", fileName = "Clean Architecture.pdf")
        )
        val uriA = mockk<Uri>(relaxed = true)
        val uriB = mockk<Uri>(relaxed = true)
        every { Uri.parse(folderA.treeUri) } returns uriA
        every { Uri.parse(folderB.treeUri) } returns uriB
        coEvery { favoriteFoldersRepository.scanFolderPdfs(uriA) } returns Result.success(pdfsA)
        coEvery { favoriteFoldersRepository.scanFolderPdfs(uriB) } returns Result.success(pdfsB)

        val vm = HomeViewModel(
            recentsRepository = recentsRepository,
            favoriteFoldersRepository = favoriteFoldersRepository
        )
        testDispatcher.scheduler.advanceUntilIdle()

        // Activate recents search first
        vm.onIntent(HomeIntent.UpdateRecentsSearchQuery("guia"))
        assertEquals(true, vm.viewState.value.isRecentsSearchVisible)

        // Open folder A and search inside it
        vm.onIntent(HomeIntent.SelectFolder(folderA))
        testDispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(HomeIntent.ToggleFolderSearch)
        assertEquals(true, vm.viewState.value.isFolderSearchVisible)
        vm.onIntent(HomeIntent.UpdateFolderSearchQuery("calculo"))
        assertEquals(listOf("content://pdf/a1"), vm.viewState.value.filteredActiveFolderPdfs.map { it.uri })
        // Recents search remains untouched
        assertEquals("guia", vm.viewState.value.recentsSearchQuery)

        // Switch to folder B -> folder search resets, recents search stays intact
        vm.onIntent(HomeIntent.SelectFolder(folderB))
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(false, vm.viewState.value.isFolderSearchVisible)
        assertEquals("", vm.viewState.value.folderSearchQuery)
        assertEquals(1, vm.viewState.value.filteredActiveFolderPdfs.size)
        assertEquals("guia", vm.viewState.value.recentsSearchQuery)

        // Search inside folder B then close dialog -> folder search resets
        vm.onIntent(HomeIntent.UpdateFolderSearchQuery("clean"))
        assertEquals(true, vm.viewState.value.hasActiveFolderQuery)
        vm.onIntent(HomeIntent.SelectFolder(null))
        assertEquals(false, vm.viewState.value.isFolderSearchVisible)
        assertEquals("", vm.viewState.value.folderSearchQuery)

        // Reopen folder A, search, then remove active folder -> folder search resets
        vm.onIntent(HomeIntent.SelectFolder(folderA))
        testDispatcher.scheduler.advanceUntilIdle()
        vm.onIntent(HomeIntent.UpdateFolderSearchQuery("fisica"))
        vm.onIntent(HomeIntent.RemoveFolder(folderA.treeUri))
        testDispatcher.scheduler.advanceUntilIdle()
        assertNull(vm.viewState.value.activeFolder)
        assertEquals(false, vm.viewState.value.isFolderSearchVisible)
        assertEquals("", vm.viewState.value.folderSearchQuery)
    }
}
