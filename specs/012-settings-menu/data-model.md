# Data Model: Menu de Configuração

**Feature**: `012-settings-menu`  
**Date**: 2026-12-12  
**Spec**: [spec.md](spec.md)

---

## 1. Persistência SQLite (`pdf_reader.db` — Versão `2`, sem alteração de DDL)

### 1.1 Tabela Reutilizada: `app_settings`

Estrutura já existente desde `SCHEMA_VERSION = 1` (esquema atual `SCHEMA_VERSION = 2` permanece inalterado):

```sql
CREATE TABLE IF NOT EXISTS app_settings (
    key TEXT PRIMARY KEY NOT NULL,
    value TEXT NOT NULL
);
```

### 1.2 Nova Chave em `app_settings`

| Constante (`PdfReaderDatabaseSchema`) | Chave SQLite | Valores Válidos | Padrão / Fallback |
|---------------------------------------|--------------|-----------------|-------------------|
| `SETTING_THEME_MODE` | `"theme_mode"` | `"system"`, `"light"`, `"dark"` | `"system"` (`AppThemeMode.SYSTEM`) |

- **Regra de fallback (`RN-04`, `CA-06`)**: se a chave `"theme_mode"` não existir, estiver vazia/em branco ou contiver qualquer valor fora de `{"system", "light", "dark"}` (comparação case-insensitive após `trim()`), o app assume `AppThemeMode.SYSTEM` sem erro ou crash.
- **Atomicidade na restauração (`RN-07`, `RF-08`)**: `SqlitePdfDocumentStore.replaceDatabaseSnapshot(...)` grava `SETTING_THEME_MODE` dentro da mesma transação exclusiva que substitui documentos, pastas favoritas, anotações e velocidade global, disparando `notifyChanged()` ao final.

---

## 2. Entidades de Domínio (Kotlin Puro)

### 2.1 `AppThemeMode` (`com.madruga665.pdfreader.core.model`)

```kotlin
enum class AppThemeMode(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    fun resolveDarkTheme(isSystemInDarkTheme: Boolean): Boolean = when (this) {
        SYSTEM -> isSystemInDarkTheme
        LIGHT -> false
        DARK -> true
    }

    companion object {
        val DEFAULT: AppThemeMode = SYSTEM

        fun fromStorageValue(raw: String?): AppThemeMode {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.storageValue == normalized } ?: DEFAULT
        }
    }
}
```

#### Tabela Verdade de Resolução (`resolveDarkTheme`)

| `AppThemeMode` | `isSystemInDarkTheme = false` | `isSystemInDarkTheme = true` | Regra |
|----------------|-------------------------------|------------------------------|-------|
| `SYSTEM` | `false` (Claro) | `true` (Catppuccin Mocha Escuro) | `RN-01`, `RN-03` |
| `LIGHT` | `false` (Claro) | `false` (Claro) | `RN-02` |
| `DARK` | `true` (Catppuccin Mocha Escuro) | `true` (Catppuccin Mocha Escuro) | `RN-02` |

---

### 2.2 Extensão de `BackupPayload`, `BackupSummary` e `PendingRestorePreview` (`com.madruga665.pdfreader.core.backup`)

| Entidade | Novo / Migrado Campo | Tipo | Default | Restrição |
|----------|----------------------|------|---------|-----------|
| `BackupPayload` | `themeMode` (último parâmetro) | `AppThemeMode` | `AppThemeMode.SYSTEM` | Sempre um dos 3 valores válidos; backups antigos sem chave assumem `SYSTEM` (`RF-09`) |
| `BackupSummary` | `themeMode` (último parâmetro) | `AppThemeMode` | `AppThemeMode.SYSTEM` | Propagado por `BackupPayload.toSummary()` e exibido em `RestorePreviewDialog` |
| `PendingRestorePreview` | `payload`, `summary`, `selectedMode` | `BackupPayload`, `BackupSummary`, `RestoreMode` | `RestoreMode.MERGE` | Migrado de `ui/home` para `core/backup` para uso limpo em `SettingsViewState` e `BackupDialogs` |

#### Matriz Determinística de Mesclagem/Substituição de Tema (`BackupMerger.merge` — `RN-07`)

| Modo | `local.themeMode` | `incoming.themeMode` | Resultado | Critério |
|------|-------------------|----------------------|-----------|----------|
| `REPLACE` | qualquer (`SYSTEM`/`LIGHT`/`DARK`) | `DARK` | `DARK` | `CA-08` |
| `REPLACE` | qualquer | `LIGHT` | `LIGHT` | `RN-07` |
| `REPLACE` | qualquer | `SYSTEM` (ou ausente/inválido em `.db` antigo) | `SYSTEM` | `CA-10` |
| `MERGE` | `SYSTEM` | `DARK` | `DARK` | `CA-09` |
| `MERGE` | `SYSTEM` | `LIGHT` | `LIGHT` | `RN-07` |
| `MERGE` | `SYSTEM` | `SYSTEM` | `SYSTEM` | `CA-10` |
| `MERGE` | `LIGHT` | `DARK` / `LIGHT` / `SYSTEM` | `LIGHT` (preserva local) | `CA-09`, `CA-10` |
| `MERGE` | `DARK` | `LIGHT` / `DARK` / `SYSTEM` | `DARK` (preserva local) | `RN-07`, `CA-10` |

---

## 3. Navegação e Estado MVI (`ui/navigation` e `ui/settings`)

### 3.1 `AppScreen` (`com.madruga665.pdfreader.ui.navigation`)

```kotlin
sealed interface AppScreen {
    data object Home : AppScreen
    data object Settings : AppScreen
    data class Reader(val uri: Uri) : AppScreen
}
```

- **Persistência em `onSaveInstanceState` (`MainActivity`)**:
  - `KEY_ACTIVE_SCREEN`: `"home"`, `"settings"` ou `"reader"`.
  - `KEY_ACTIVE_READER_URI`: URI ativa quando `screen is AppScreen.Reader`.
  - Garante que rotação ou recriação preserve `AppScreen.Settings` sem reabrir `AppScreen.Reader` indevidamente (`RN-08`, `RNF-05`).

### 3.2 `SettingsViewState` (`com.madruga665.pdfreader.ui.settings`)

| Campo | Tipo | Default | Finalidade |
|-------|------|---------|------------|
| `themeMode` | `AppThemeMode` | `AppThemeMode.SYSTEM` | Modo de tema ativo refletido na seção **Aparência** e no `PdfReaderTheme` raiz |
| `isBackupDialogVisible` | `Boolean` | `false` | Controla exibição do `BackupActionsDialog` |
| `isBackupInProgress` | `Boolean` | `false` | Exibe barra de progresso durante exportação, inspeção ou restauração `.db` |
| `pendingRestorePreview` | `PendingRestorePreview?` | `null` | Controla exibição do `RestorePreviewDialog` e modo selecionado (`MERGE`/`REPLACE`) |
| `errorMessage` | `String?` | `null` | Mensagem de erro exibida no `NeobrutalistSnackbarHost` da tela de Configurações |

### 3.3 `SettingsLayoutSpec` (`com.madruga665.pdfreader.ui.settings`)

- `enum class SettingsSection { APPEARANCE, DATA_AND_BACKUP }` — ordem fixa e extensível para futuras seções (ex.: idioma).
- `data class SettingsThemeOption(val mode: AppThemeMode, val title: String, val description: String)` — 3 opções canônicas:
  1. `SYSTEM` → `"Seguir o sistema"` / `"Acompanha automaticamente o tema do Android"`
  2. `LIGHT` → `"Claro"` / `"Tema Neo-Brutalism claro"`
  3. `DARK` → `"Escuro"` / `"Tema Catppuccin Mocha escuro"`
- `data class SettingsLayoutMetrics(val horizontalPadding: Dp, val topPadding: Dp, val bottomPadding: Dp, val sectionSpacing: Dp, val itemSpacing: Dp, val maxContentWidth: Dp, val useHorizontalThemeOptions: Boolean)`:
  - `Compact`: `horizontalPadding = 16.dp`, `maxContentWidth = Dp.Unspecified`, `useHorizontalThemeOptions = false` (empilhamento vertical sem corte).
  - `Medium` / `Expanded`: `horizontalPadding = 24.dp`, `maxContentWidth = 720.dp`, `useHorizontalThemeOptions = true` (3 cartões lado a lado em largura equilibrada).

### 3.4 Fluxo de Transições de Estado

1. **Inicialização do app**: `SettingsViewModel` coleta `themePreferencesRepository.observeThemeMode()` → carrega `theme_mode` de `app_settings` em `Dispatchers.IO` → atualiza `SettingsViewState.themeMode` → `MainActivity` recompõe `PdfReaderTheme(themeMode)` e barras de sistema.
2. **Troca manual de tema**: usuário toca opção em **Aparência** → `SettingsIntent.SelectThemeMode(mode)` → atualização otimista imediata em `_viewState` + `themePreferencesRepository.setThemeMode(mode)` em `Dispatchers.IO` → `PdfReaderTheme` recompõe imediatamente sem sair de `AppScreen.Settings`.
3. **Exportação de backup**: `SettingsIntent.OpenBackupDialog` → usuário toca Exportar → `DismissBackupDialog` + `createBackupLauncher` → `SettingsIntent.ExportBackupToUri(uri)` → `backupRepository.exportBackup(...)` grava `SETTING_THEME_MODE` e exporta `.db` → `SettingsSideEffect.ShowToast(...)`.
4. **Restauração de backup**: `openBackupLauncher` → `SettingsIntent.InspectBackupUri(uri)` → `RestorePreviewDialog` (exibindo tema, PDFs, velocidades, recentes, pastas, anotações) → `SettingsIntent.SelectRestoreMode(mode)` → `SettingsIntent.ConfirmRestore` → `backupRepository.restoreBackup(...)` grava snapshot atômico incluindo `theme_mode` + `notifyChanged()` → `observeThemeMode()` aplica novo tema imediatamente + `observeRecents()`/`observeFavoriteFolders()` atualizam `HomeViewModel` + revalidação de disponibilidade + `SettingsSideEffect.ShowToast(...)`.
5. **Retorno à Home**: botão Voltar ou `BackHandler` → `currentScreen = AppScreen.Home` + `homeViewModel.onIntent(HomeIntent.Refresh)`.
