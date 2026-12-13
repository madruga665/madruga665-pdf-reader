package com.madruga665.pdfreader.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.madruga665.pdfreader.core.backup.BackupParseResult
import com.madruga665.pdfreader.core.backup.BackupRepository
import com.madruga665.pdfreader.core.backup.PendingRestorePreview
import com.madruga665.pdfreader.core.backup.RestoreMode
import com.madruga665.pdfreader.core.documents.DocumentAvailabilityChecker
import com.madruga665.pdfreader.core.model.AppThemeMode
import com.madruga665.pdfreader.core.settings.ThemePreferencesRepository
import com.madruga665.pdfreader.core.storage.PdfDocumentStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val themePreferencesRepository: ThemePreferencesRepository,
    private val backupRepository: BackupRepository? = null,
    private val documentStore: PdfDocumentStore? = null,
    private val availabilityChecker: DocumentAvailabilityChecker? = null
) : ViewModel() {

    private data class ThemeWriteRequest(
        val mode: AppThemeMode,
        val generation: Long
    )

    private val _viewState = MutableStateFlow(SettingsViewState())
    val viewState: StateFlow<SettingsViewState> = _viewState.asStateFlow()

    private val _sideEffects = Channel<SettingsSideEffect>(Channel.BUFFERED)
    val sideEffects = _sideEffects.receiveAsFlow()

    private val themeWriteRequests = Channel<ThemeWriteRequest>(Channel.CONFLATED)
    private var lastPersistedThemeMode: AppThemeMode = AppThemeMode.DEFAULT
    private var latestThemeWriteGeneration: Long = 0L
    private var settledThemeWriteGeneration: Long = 0L

    private val hasPendingThemeWrite: Boolean
        get() = latestThemeWriteGeneration > settledThemeWriteGeneration

    init {
        viewModelScope.launch {
            themePreferencesRepository.observeThemeMode().collect { mode ->
                lastPersistedThemeMode = mode
                if (!hasPendingThemeWrite) {
                    _viewState.update { it.copy(themeMode = mode) }
                }
            }
        }
        viewModelScope.launch {
            for (request in themeWriteRequests) {
                persistThemeMode(request)
            }
        }
    }

    fun onIntent(intent: SettingsIntent) {
        when (intent) {
            is SettingsIntent.SelectThemeMode -> selectThemeMode(intent.mode)
            is SettingsIntent.OpenBackupDialog -> openBackupDialog()
            is SettingsIntent.DismissBackupDialog -> _viewState.update { it.copy(isBackupDialogVisible = false) }
            is SettingsIntent.ExportBackupToUri -> exportBackup(intent.uri)
            is SettingsIntent.InspectBackupUri -> inspectBackup(intent.uri)
            is SettingsIntent.SelectRestoreMode -> selectRestoreMode(intent.mode)
            is SettingsIntent.ConfirmRestore -> confirmRestore()
            is SettingsIntent.DismissRestorePreview -> _viewState.update { it.copy(pendingRestorePreview = null) }
            is SettingsIntent.DismissError -> _viewState.update { it.copy(errorMessage = null) }
        }
    }

    private fun openBackupDialog() {
        if (_viewState.value.isBackupInProgress) return
        _viewState.update { it.copy(isBackupDialogVisible = true) }
    }

    private fun selectThemeMode(mode: AppThemeMode) {
        val generation = ++latestThemeWriteGeneration
        _viewState.update { it.copy(themeMode = mode) }
        themeWriteRequests.trySend(ThemeWriteRequest(mode = mode, generation = generation))
    }

    private suspend fun persistThemeMode(request: ThemeWriteRequest) {
        if (request.generation < latestThemeWriteGeneration) {
            settledThemeWriteGeneration = request.generation
            return
        }
        try {
            themePreferencesRepository.setThemeMode(request.mode)
            lastPersistedThemeMode = request.mode
            settledThemeWriteGeneration = request.generation
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            settledThemeWriteGeneration = request.generation
            val hasNewerWrite = latestThemeWriteGeneration > request.generation
            _viewState.update { state ->
                state.copy(
                    themeMode = if (hasNewerWrite) state.themeMode else lastPersistedThemeMode,
                    errorMessage = "Falha ao salvar preferência de tema: ${e.localizedMessage ?: "erro inesperado"}"
                )
            }
        }
    }

    private fun exportBackup(uri: Uri) {
        val repo = backupRepository ?: return
        if (_viewState.value.isBackupInProgress) return
        _viewState.update { it.copy(isBackupDialogVisible = false, isBackupInProgress = true) }
        viewModelScope.launch {
            var toastMessage: String? = null
            try {
                val result = repo.exportBackup(uri.toString())
                result.fold(
                    onSuccess = { exportResult ->
                        val s = exportResult.summary
                        toastMessage = "Backup SQLite exportado: ${s.sessionsCount} PDFs (${s.customSpeedsCount} velocidades), " +
                            "${s.recentsCount} recentes, ${s.favoriteFoldersCount} pastas, ${formatAnnotationsCount(s.annotationsCount)}"
                    },
                    onFailure = { error ->
                        _viewState.update {
                            it.copy(
                                errorMessage = "Falha ao exportar backup: ${error.localizedMessage ?: "erro de E/S"}"
                            )
                        }
                    }
                )
            } finally {
                _viewState.update { it.copy(isBackupInProgress = false) }
            }
            toastMessage?.let { message ->
                _sideEffects.send(
                    SettingsSideEffect.ShowToast(
                        message = message,
                        isLong = true
                    )
                )
            }
        }
    }

    private fun inspectBackup(uri: Uri) {
        val repo = backupRepository ?: return
        if (_viewState.value.isBackupInProgress) return
        _viewState.update { it.copy(isBackupDialogVisible = false, isBackupInProgress = true) }
        viewModelScope.launch {
            try {
                when (val parsed = repo.previewBackup(uri.toString())) {
                    is BackupParseResult.Success -> {
                        _viewState.update {
                            it.copy(
                                pendingRestorePreview = PendingRestorePreview(
                                    payload = parsed.payload,
                                    summary = parsed.summary,
                                    selectedMode = RestoreMode.MERGE
                                )
                            )
                        }
                    }

                    is BackupParseResult.Failure -> {
                        _viewState.update {
                            it.copy(
                                errorMessage = parsed.message
                            )
                        }
                    }
                }
            } finally {
                _viewState.update { it.copy(isBackupInProgress = false) }
            }
        }
    }

    private fun selectRestoreMode(mode: RestoreMode) {
        _viewState.update { state ->
            val current = state.pendingRestorePreview ?: return@update state
            state.copy(pendingRestorePreview = current.copy(selectedMode = mode))
        }
    }

    private fun confirmRestore() {
        val repo = backupRepository ?: return
        if (_viewState.value.isBackupInProgress) return
        val preview = _viewState.value.pendingRestorePreview ?: return
        _viewState.update { it.copy(pendingRestorePreview = null, isBackupInProgress = true) }
        viewModelScope.launch {
            var toastMessage: String? = null
            try {
                val result = repo.restoreBackup(preview.payload, preview.selectedMode)
                result.fold(
                    onSuccess = { restoreResult ->
                        val s = restoreResult.summary
                        val modeLabel = when (restoreResult.mode) {
                            RestoreMode.MERGE -> "Mesclar"
                            RestoreMode.REPLACE -> "Substituir"
                        }
                        if (availabilityChecker != null && documentStore != null) {
                            try {
                                val allDocs = documentStore.getAllDocumentsSnapshot()
                                val updates = linkedMapOf<String, Boolean>()
                                for (doc in allDocs) {
                                    val readable = availabilityChecker.isReadable(doc.documentUri)
                                    if (readable != doc.isAvailable) {
                                        updates[doc.documentUri] = readable
                                    }
                                }
                                if (updates.isNotEmpty()) {
                                    documentStore.updateAvailabilityBatch(updates)
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                // Best-effort post-restore revalidation: preserve restore success
                            }
                        }
                        toastMessage = "Backup SQLite restaurado ($modeLabel): ${s.sessionsCount} PDFs (${s.customSpeedsCount} velocidades), " +
                            "${s.recentsCount} recentes, ${s.favoriteFoldersCount} pastas, ${formatAnnotationsCount(s.annotationsCount)}"
                    },
                    onFailure = { error ->
                        _viewState.update {
                            it.copy(
                                errorMessage = "Falha ao restaurar backup: ${error.localizedMessage ?: "erro inesperado"}"
                            )
                        }
                    }
                )
            } finally {
                _viewState.update { it.copy(isBackupInProgress = false) }
            }
            toastMessage?.let { message ->
                _sideEffects.send(
                    SettingsSideEffect.ShowToast(
                        message = message,
                        isLong = true
                    )
                )
            }
        }
    }

    private fun formatAnnotationsCount(count: Int): String =
        if (count == 1) "1 anotação" else "$count anotações"
}
