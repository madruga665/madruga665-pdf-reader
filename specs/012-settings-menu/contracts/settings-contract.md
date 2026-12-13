# Contracts: Menu de Configuração, Tema Global, Persistência SQLite e MVI

**Feature**: `012-settings-menu`  
**Date**: 2026-12-12

Este documento define as interfaces e contratos compartilhados entre as ondas de implementação paralela (`Wave 1` → `Wave 2` → `Wave 3`), garantindo compilação independente e integração sem conflitos entre worktrees.

---

## 1. Contrato de Modelo Puro de Tema (`AppThemeMode`)

Pacote: `com.madruga665.pdfreader.core.model`

```kotlin
enum class AppThemeMode(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    fun resolveDarkTheme(isSystemInDarkTheme: Boolean): Boolean

    companion object {
        val DEFAULT: AppThemeMode = SYSTEM
        fun fromStorageValue(raw: String?): AppThemeMode
    }
}
```

### Garantias do Contrato
- Exatamente 3 valores válidos (`RN-01`), com `DEFAULT == SYSTEM`.
- `fromStorageValue(raw)` nunca lança exceção; faz `trim().lowercase()` e retorna `SYSTEM` para `null`, string vazia/em branco ou qualquer valor desconhecido (`RN-04`, `CA-06`).
- `resolveDarkTheme(isSystemInDarkTheme)` é função pura sem dependência do Android SDK (`RNF-06`).

---

## 2. Contrato de Persistência de Tema (`ThemePreferencesRepository` e `PdfDocumentStore`)

Pacote: `com.madruga665.pdfreader.core.settings`

```kotlin
interface ThemePreferencesRepository {
    fun observeThemeMode(): Flow<AppThemeMode>
    suspend fun getThemeModeSnapshot(): AppThemeMode
    suspend fun setThemeMode(mode: AppThemeMode)
}
```

Extensões compatíveis em `PdfDocumentStore` (`com.madruga665.pdfreader.core.storage`), com valores default preservando todos os mocks/fakes existentes:

```kotlin
fun observeThemeMode(): Flow<AppThemeMode> = flowOf(AppThemeMode.DEFAULT)
suspend fun getThemeModeSnapshot(): AppThemeMode = AppThemeMode.DEFAULT
suspend fun setThemeMode(mode: AppThemeMode) {}

suspend fun replaceDatabaseSnapshot(
    globalDefaultSpeedPxPerSec: Float,
    documents: List<PdfDocumentRecord>,
    favoriteFolders: List<FavoriteFolder>,
    nowMillis: Long = System.currentTimeMillis(),
    annotations: List<PdfAnnotation> = emptyList(),
    themeMode: AppThemeMode? = null
)
```

### Garantias do Contrato
- Todas as operações SQLite executam em `Dispatchers.IO` via `SqliteAppDatabase` (`RNF-03`).
- `SqlitePdfDocumentStore` utiliza a chave `PdfReaderDatabaseSchema.SETTING_THEME_MODE = "theme_mode"` em `app_settings`.
- `setThemeMode(mode)` persiste `mode.storageValue` e chama `notifyChanged()`.
- `replaceDatabaseSnapshot(..., themeMode = ...)` quando `themeMode != null` persiste `SETTING_THEME_MODE` na mesma transação atômica e chama `notifyChanged()`, disparando emissão imediata em `observeThemeMode()`, `observeRecents()` e `observeFavoriteFolders()` (`RN-07`, `RF-07`, `RF-08`).
- Quando `themeMode == null` (chamadores legados), preserva o valor existente de `SETTING_THEME_MODE` sem quebrá-lo.

---

## 3. Contrato de Backup e Restauração com Tema (`core/backup/`)

Pacote: `com.madruga665.pdfreader.core.backup`

```kotlin
data class BackupPayload(
    val schemaVersion: Int = CURRENT_BACKUP_SCHEMA_VERSION,
    val exportedAt: Long,
    val appVersion: String,
    val globalDefaultSpeedPxPerSec: Float = SpeedPreset.MEDIUM.speedPxPerSec,
    val documents: List<PdfDocumentRecord> = emptyList(),
    val favoriteFolders: List<FavoriteFolder> = emptyList(),
    val annotations: List<PdfAnnotation> = emptyList(),
    val themeMode: AppThemeMode = AppThemeMode.DEFAULT
)

data class BackupSummary(
    val exportedAt: Long,
    val appVersion: String,
    val globalDefaultSpeedPxPerSec: Float,
    val sessionsCount: Int,
    val customSpeedsCount: Int,
    val recentsCount: Int,
    val favoriteFoldersCount: Int,
    val annotationsCount: Int = 0,
    val themeMode: AppThemeMode = AppThemeMode.DEFAULT
)

data class PendingRestorePreview(
    val payload: BackupPayload,
    val summary: BackupSummary,
    val selectedMode: RestoreMode = RestoreMode.MERGE
)
```

### Garantias do Contrato
- `themeMode` posicionado como último parâmetro com default `AppThemeMode.DEFAULT` para compatibilidade total com construtores posicionais e nomeados existentes.
- `SqliteBackupValidator` lê `settings[SETTING_THEME_MODE]` com `AppThemeMode.fromStorageValue(...)`; backups v1 e v2 antigos sem a chave (ou com valor inválido) validam com sucesso e retornam `themeMode = AppThemeMode.SYSTEM` (`RF-09`, `CA-06`, `CA-10`).
- `BackupMerger.merge` implementa a política determinística de `RN-07`:
  - `REPLACE` → `incoming.themeMode`.
  - `MERGE` → `if (local.themeMode == AppThemeMode.SYSTEM && incoming.themeMode != AppThemeMode.SYSTEM) incoming.themeMode else local.themeMode`.
- `SqliteBackupRepository.exportBackup` grava `SETTING_THEME_MODE` antes do staging para garantir inclusão explícita do tema atual no `.db` exportado (`RN-07`).

---

## 4. Contrato MVI de Configurações (`ui/settings/`)

Pacote: `com.madruga665.pdfreader.ui.settings`

```kotlin
data class SettingsViewState(
    val themeMode: AppThemeMode = AppThemeMode.DEFAULT,
    val isBackupDialogVisible: Boolean = false,
    val isBackupInProgress: Boolean = false,
    val pendingRestorePreview: PendingRestorePreview? = null,
    val errorMessage: String? = null
)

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

sealed interface SettingsSideEffect {
    data class ShowToast(val message: String, val isLong: Boolean = false) : SettingsSideEffect
}
```

### Assinatura do `SettingsViewModel`

```kotlin
class SettingsViewModel(
    private val themePreferencesRepository: ThemePreferencesRepository,
    private val backupRepository: BackupRepository? = null,
    private val documentStore: PdfDocumentStore? = null,
    private val availabilityChecker: DocumentAvailabilityChecker? = null
) : ViewModel()
```

### Garantias do Contrato
- `SelectThemeMode(mode)` atualiza `_viewState.themeMode` imediatamente (resposta sem latência) e persiste via `themePreferencesRepository.setThemeMode(mode)`.
- `ConfirmRestore` executa `backupRepository.restoreBackup(preview.payload, preview.selectedMode)`, revalida disponibilidade dos documentos restaurados via `availabilityChecker` + `documentStore.updateAvailabilityBatch(...)` (paridade completa com `RN-06`) e emite `SettingsSideEffect.ShowToast` com resumo completo (PDFs, velocidades, recentes, pastas, anotações com singular/plural correto).
- `SettingsScreen` recebe `viewState`, `onIntent`, `windowWidthSizeClass`, `onNavigateBack`, `onExportBackupLauncher`, `onImportBackupLauncher`.

---

## 5. Contrato de Tema Global e Navegação (`ui/theme` e `ui/navigation`)

```kotlin
// ui/theme/Theme.kt
@Composable
fun PdfReaderTheme(
    themeMode: AppThemeMode,
    content: @Composable () -> Unit
)

@Composable
fun PdfReaderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
)

// ui/navigation/AppScreen.kt
sealed interface AppScreen {
    data object Home : AppScreen
    data object Settings : AppScreen
    data class Reader(val uri: Uri) : AppScreen
}
```

### Garantias do Contrato
- `HomeScreen` expõe `onOpenSettings: () -> Unit = {}`, remove o botão de Backup e Restauração da `TopAppBar`, exibe o botão de Configurações (`Icons.Default.Settings`, `contentDescription = "Configurações"`, `testTag = "home_settings_button"`) e mantém **Fixar pasta** e **Abrir PDF** (`RN-05`, `RF-01`, `RF-06`, `CA-01`).
- `MainActivity` preserva `AppScreen.Settings` em `onSaveInstanceState` (`KEY_ACTIVE_SCREEN`), aplica `PdfReaderTheme(themeMode = settingsViewState.themeMode)` no root e executa `homeViewModel.onIntent(HomeIntent.Refresh)` ao retornar de `Settings` para `Home` (`RN-08`, `RF-07`, `RNF-05`).
