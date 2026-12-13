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

    private val _viewState = MutableStateFlow(SettingsViewState())
    val viewState: StateFlow<SettingsViewState> = _viewState.asStateFlow()

    private val _sideEffects = Channel<SettingsSideEffect>(Channel.BUFFERED)
    val sideEffects = _sideEffects.receiveAsFlow()

    init {
        viewModelScope.launch {
            themePreferencesRepository.observeThemeMode().collect { mode ->
                _viewState.update { it.copy(themeMode = mode) }
            }
        }
    }

    fun onIntent(intent: SettingsIntent) {
        when (intent) {
            is SettingsIntent.SelectThemeMode -> selectThemeMode(intent.mode)
            is SettingsIntent.OpenBackupDialog -> _viewState.update { it.copy(isBackupDialogVisible = true) }
            is SettingsIntent.DismissBackupDialog -> _viewState.update { it.copy(isBackupDialogVisible = false) }
            is SettingsIntent.ExportBackupToUri -> exportBackup(intent.uri)
            is SettingsIntent.InspectBackupUri -> inspectBackup(intent.uri)
            is SettingsIntent.SelectRestoreMode -> selectRestoreMode(intent.mode)
            is SettingsIntent.ConfirmRestore -> confirmRestore()
            is SettingsIntent.DismissRestorePreview -> _viewState.update { it.copy(pendingRestorePreview = null) }
            is SettingsIntent.DismissError -> _viewState.update { it.copy(errorMessage = null) }
        }
    }

    private fun selectThemeMode(mode: AppThemeMode) {
        _viewState.update { it.copy(themeMode = mode) }
        viewModelScope.launch {
            try {
                themePreferencesRepository.setThemeMode(mode)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _viewState.update {
                    it.copy(
                        errorMessage = "Falha ao salvar preferência de tema: ${e.localizedMessage ?: "erro inesperado"}"
                    )
                }
            }
        }
    }

    private fun exportBackup(uri: Uri) {
        val repo = backupRepository ?: return
        viewModelScope.launch {
            _viewState.update { it.copy(isBackupDialogVisible = false, isBackupInProgress = true) }
            val result = repo.exportBackup(uri.toString())
            result.fold(
                onSuccess = { exportResult ->
                    val s = exportResult.summary
                    _viewState.update { it.copy(isBackupInProgress = false) }
                    _sideEffects.send(
                        SettingsSideEffect.ShowToast(
                            message = "Backup SQLite exportado: ${s.sessionsCount} PDFs (${s.customSpeedsCount} velocidades), " +
                                "${s.recentsCount} recentes, ${s.favoriteFoldersCount} pastas, ${formatAnnotationsCount(s.annotationsCount)}",
                            isLong = true
                        )
                    )
                },
                onFailure = { error ->
                    _viewState.update {
                        it.copy(
                            isBackupInProgress = false,
                            errorMessage = "Falha ao exportar backup: ${error.localizedMessage ?: "erro de E/S"}"
                        )
                    }
                }
            )
        }
    }

    private fun inspectBackup(uri: Uri) {
        val repo = backupRepository ?: return
        viewModelScope.launch {
            _viewState.update { it.copy(isBackupDialogVisible = false, isBackupInProgress = true) }
            when (val parsed = repo.previewBackup(uri.toString())) {
                is BackupParseResult.Success -> {
                    _viewState.update {
                        it.copy(
                            isBackupInProgress = false,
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
                            isBackupInProgress = false,
                            errorMessage = parsed.message
                        )
                    }
                }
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
        val preview = _viewState.value.pendingRestorePreview ?: return
        viewModelScope.launch {
            _viewState.update { it.copy(pendingRestorePreview = null, isBackupInProgress = true) }
            val result = repo.restoreBackup(preview.payload, preview.selectedMode)
            result.fold(
                onSuccess = { restoreResult ->
                    val s = restoreResult.summary
                    val modeLabel = when (restoreResult.mode) {
                        RestoreMode.MERGE -> "Mesclar"
                        RestoreMode.REPLACE -> "Substituir"
                    }
                    _viewState.update { it.copy(isBackupInProgress = false) }
                    if (availabilityChecker != null && documentStore != null) {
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
                    }
                    _sideEffects.send(
                        SettingsSideEffect.ShowToast(
                            message = "Backup SQLite restaurado ($modeLabel): ${s.sessionsCount} PDFs (${s.customSpeedsCount} velocidades), " +
                                "${s.recentsCount} recentes, ${s.favoriteFoldersCount} pastas, ${formatAnnotationsCount(s.annotationsCount)}",
                            isLong = true
                        )
                    )
                },
                onFailure = { error ->
                    _viewState.update {
                        it.copy(
                            isBackupInProgress = false,
                            errorMessage = "Falha ao restaurar backup: ${error.localizedMessage ?: "erro inesperado"}"
                        )
                    }
                }
            )
        }
    }

    private fun formatAnnotationsCount(count: Int): String =
        if (count == 1) "1 anotação" else "$count anotações"
}
