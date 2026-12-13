package com.madruga665.pdfreader.ui.settings

import com.madruga665.pdfreader.core.backup.PendingRestorePreview
import com.madruga665.pdfreader.core.model.AppThemeMode

data class SettingsViewState(
    val themeMode: AppThemeMode = AppThemeMode.DEFAULT,
    val isBackupDialogVisible: Boolean = false,
    val isBackupInProgress: Boolean = false,
    val pendingRestorePreview: PendingRestorePreview? = null,
    val errorMessage: String? = null
)
