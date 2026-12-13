package com.madruga665.pdfreader.ui.settings

import android.net.Uri
import com.madruga665.pdfreader.core.backup.RestoreMode
import com.madruga665.pdfreader.core.model.AppThemeMode

sealed interface SettingsIntent {
    data class SelectThemeMode(val mode: AppThemeMode) : SettingsIntent
    data object OpenBackupDialog : SettingsIntent
    data object DismissBackupDialog : SettingsIntent
    data class ExportBackupToUri(val uri: Uri) : SettingsIntent
    data class InspectBackupUri(val uri: Uri) : SettingsIntent
    data class SelectRestoreMode(val mode: RestoreMode) : SettingsIntent
    data object ConfirmRestore : SettingsIntent
    data object DismissRestorePreview : SettingsIntent
    data object DismissError : SettingsIntent
}
