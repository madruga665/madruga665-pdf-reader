# Research: Menu de Configuração

**Feature**: `012-settings-menu`  
**Date**: 2026-12-12  
**Spec**: [spec.md](spec.md)

---

## 1. Persistência da Preferência de Tema em `app_settings` sem Migração Destrutiva

- **Decision**: Reutilizar a tabela existente `app_settings (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)` em `pdf_reader.db` mantendo `PdfReaderDatabaseSchema.SCHEMA_VERSION = 2`. Adicionar apenas a constante `SETTING_THEME_MODE = "theme_mode"` com valores canônicos `"system"`, `"light"` e `"dark"` mapeados pelo enum Kotlin puro `AppThemeMode` (`core/model/AppThemeMode.kt`).
- **Rationale**: A tabela `app_settings` já faz parte de `REQUIRED_V1_TABLES` desde a versão `1` do esquema e já é usada para `global_default_speed`, `datastore_migration_completed`, `app_version`, `last_backup_exported_at` e `annotation_tool_prefs`. Não elevar `SCHEMA_VERSION` evita migração DDL desnecessária, mantém 100% de compatibilidade com backups `.db` v1 e v2 existentes (`RF-09`, `CA-10`) e executa integralmente em `Dispatchers.IO` via `AndroidSqliteOpenHelperDriver` (`RNF-03`).
- **Alternatives considered**:
  - *Salvar tema em `DataStore Preferences` separado*: rejeitado porque o PRD (`3A`, `RF-05`, `RF-08`) determina persistência no SQLite `app_settings` e inclusão nativa no arquivo único de backup `.db`.
  - *Criar uma nova tabela `theme_preferences` elevando `SCHEMA_VERSION = 3`*: rejeitado por complexidade desnecessária (YAGNI) para uma única chave/valor já atendida por `app_settings` e porque quebraria a simplicidade de retrocompatibilidade de backups `.db`.

---

## 2. Modelo Puro de Domínio, Fallback Seguro e Resolução Booleana de Tema

- **Decision**: Criar `enum class AppThemeMode(val storageValue: String)` em `com.madruga665.pdfreader.core.model` com exatamente 3 valores (`SYSTEM("system")`, `LIGHT("light")`, `DARK("dark")`), `DEFAULT = SYSTEM`, `fromStorageValue(raw: String?): AppThemeMode` (normalização `trim().lowercase()`, fallback seguro para `SYSTEM` em `null`, vazio ou desconhecido) e `resolveDarkTheme(isSystemInDarkTheme: Boolean): Boolean`.
- **Rationale**: Cumpre diretamente o Princípio II da Constituição (núcleo desacoplado de Android/UI) e `RNF-06`, permitindo cobertura unitária exaustiva na JVM para `RN-01`, `RN-02`, `RN-03`, `RN-04` e `CA-06` sem depender de Robolectric ou emulador.
- **Alternatives considered**:
  - *Armazenar booleano `isDarkTheme: Boolean?`*: rejeitado por ambiguidade semântica entre `null` (sistema) e valor ausente/corrompido, além de dificultar a política explícita de `MERGE` no backup (`RN-07`).

---

## 3. Estado Reativo Global de Tema e Atualização Imediata das Barras de Sistema

- **Decision**:
  1. Estender `PdfDocumentStore` (com métodos default para compatibilidade) e `SqlitePdfDocumentStore` com `observeThemeMode(): Flow<AppThemeMode>`, `getThemeModeSnapshot(): AppThemeMode` e `setThemeMode(mode: AppThemeMode)` conectados ao `changeSignal` interno (mesmo padrão de `getGlobalDefaultSpeed()`).
  2. Expor a interface enxuta `ThemePreferencesRepository` (`core/settings/`) implementada por `SqliteThemePreferencesRepository` (`core/storage/`) e disponibilizada via `PdfReaderAppStorage`.
  3. Instanciar `SettingsViewModel` no escopo de Activity em `MainActivity` (`by viewModels`), mantendo `themeMode` em `SettingsViewState` com atualização otimista imediata em `SelectThemeMode` + gravação assíncrona em `Dispatchers.IO`, além de coleta contínua de `themePreferencesRepository.observeThemeMode()` (refletindo imediatamente mudanças originadas de restauração `.db`).
  4. Adicionar overload `PdfReaderTheme(themeMode: AppThemeMode, content)` em `ui/theme/Theme.kt` que delega para `PdfReaderTheme(darkTheme = themeMode.resolveDarkTheme(isSystemInDarkTheme()), content)`, preservando a assinatura booleana existente para todos os testes e atualizando `window.decorView.setBackgroundColor(neoColors.background.toArgb())` e `WindowCompat.getInsetsController` (`isAppearanceLightStatusBars` / `isAppearanceLightNavigationBars`) no `SideEffect`.
- **Rationale**: Auditoria de toda a codebase confirmou que `isSystemInDarkTheme()` é chamado em um único local (`Theme.kt:74`). Todas as telas (`HomeScreen`, `SettingsScreen`, `AdaptiveReaderScaffold`, diálogos e snackbars) consomem exclusivamente `NeobrutalismTheme.colors` e `MaterialTheme.colorScheme`. Portanto, conectar `PdfReaderTheme(themeMode)` no root de `MainActivity` garante aplicação imediata global em 100% da interface e barras de sistema sem recriar a Activity (`RN-02`, `RN-03`, `RF-04`, `CA-04`).
- **Alternatives considered**:
  - *Usar `AppCompatDelegate.setDefaultNightMode(...)`*: rejeitado porque força recriação/reconfiguração de `uiMode` na Activity, contrariando `RN-08` (preservar tela e diálogos abertos na troca de tema sem reiniciar) e porque `MainActivity` herda de `ComponentActivity` (Compose puro, sem AppCompat).

---

## 4. Migração do Fluxo de Backup e Restauração da Home para Configurações

- **Decision**:
  1. Mover o modelo compartilhado `PendingRestorePreview` para `core/backup/BackupModels.kt` (com `typealias` temporário em `HomeViewState.kt` durante a Wave 1 para compilar todas as fatias da Wave 2 isoladamente, removido na Wave 3).
  2. Migrar todo o ciclo MVI de Backup e Restauração (`isBackupDialogVisible`, `isBackupInProgress`, `pendingRestorePreview`, `OpenBackupDialog`, `DismissBackupDialog`, `ExportBackupToUri`, `InspectBackupUri`, `SelectRestoreMode`, `ConfirmRestore`, `DismissRestorePreview`, revalidação de disponibilidade pós-restauração e feedback de `Toast`/`Snackbar`) de `HomeViewModel` para `SettingsViewModel`.
  3. Remover o botão de Backup e Restauração da `TopAppBar` de `HomeScreen` e substituí-lo pelo botão **Configurações** (`Icons.Default.Settings`, `contentDescription = "Configurações"`, `testTag = "home_settings_button"`), preservando **Fixar pasta** e **Abrir PDF** (`RN-05`, `RF-01`, `RF-06`, `CA-01`).
  4. Manter `createBackupLauncher` e `openBackupLauncher` registrados em `MainActivity` (escopo estável de `ComponentActivity`), redirecionando seus resultados para `settingsViewModel.onIntent(...)`.
  5. Garantir atualização imediata da Home pós-restauração por dupla camada: (a) `SqlitePdfDocumentStore.replaceDatabaseSnapshot(...)` chama `notifyChanged()`, reemitindo imediatamente `observeRecents()` e `observeFavoriteFolders()` já coletados pelo `HomeViewModel`; (b) `SettingsViewModel.confirmRestore()` revalida disponibilidade de documentos restaurados (`availabilityChecker` + `documentStore.updateAvailabilityBatch`) e `MainActivity` dispara `HomeIntent.Refresh` ao retornar de `AppScreen.Settings` para `AppScreen.Home` (`RN-06`, `RF-07`, `CA-07`).
- **Rationale**: Mantém responsabilidade única limpa entre `HomeViewModel` (biblioteca) e `SettingsViewModel` (preferências globais + dados/backup), preserva 100% da paridade funcional de Backup/Restauração sem duplicação de código e aproveita a reatividade nativa do `SqlitePdfDocumentStore`.
- **Alternatives considered**:
  - *Manter lógica de backup dentro de `HomeViewModel` e compartilhar `HomeViewModel` com `SettingsScreen`*: rejeitado por acoplar indevidamente `SettingsScreen` à camada de biblioteca da Home e dificultar a evolução futura das Configurações.

---

## 5. Política Determinística de Tema no Backup e Restauração `.db`

- **Decision**:
  1. Adicionar `val themeMode: AppThemeMode = AppThemeMode.SYSTEM` como último parâmetro com default em `BackupPayload` e `BackupSummary` (`core/backup/BackupModels.kt`), preservando 100% das chamadas existentes.
  2. Em `SqliteBackupRepository.exportBackup(...)`: gravar `SETTING_THEME_MODE` com o valor atual de `documentStore.getThemeModeSnapshot().storageValue` antes de exportar o `.db` e popular `themeMode` em `captureLocalPayload(...)`.
  3. Em `SqliteBackupValidator.inspectConnection(...)`: ler `settings[PdfReaderDatabaseSchema.SETTING_THEME_MODE]` passando por `AppThemeMode.fromStorageValue(...)` (backups v1/v2 anteriores sem chave ou com valor corrompido resultam em `AppThemeMode.SYSTEM` sem erro — `RF-09`, `CA-06`, `CA-10`).
  4. Em `BackupMerger.merge(local, incoming, mode)`:
     - `REPLACE`: retorna `incoming.themeMode`.
     - `MERGE`: se `local.themeMode == AppThemeMode.SYSTEM && incoming.themeMode != AppThemeMode.SYSTEM` adota `incoming.themeMode`; caso contrário preserva `local.themeMode`.
  5. Em `SqliteBackupRepository.restoreBackup(...)`: passar `themeMode = merged.themeMode` para `documentStore.replaceDatabaseSnapshot(...)`, que grava `SETTING_THEME_MODE` na mesma transação atômica e chama `notifyChanged()`, disparando atualização imediata de `observeThemeMode()` na UI (`RN-07`, `RF-08`, `CA-08`, `CA-09`).
  6. Exibir `"Tema do aplicativo"` em `RestorePreviewDialog` (`BackupDialogs.kt`).
- **Rationale**: Espelha exatamente o padrão já consolidado para `globalDefaultSpeedPxPerSec` em `BackupMerger`, garante atomicidade transacional com documentos/pastas/anotações e retrocompatibilidade total com `.db` antigos.
- **Alternatives considered**:
  - *Sempre sobrescrever o tema local no modo `MERGE`*: rejeitado por violar `RN-07` e `CA-09` (que exigem preservar tema local personalizado no modo Mesclar).

---

## 6. Navegação `AppScreen.Settings`, Preservação em Rotação e Responsividade Neo-Brutalism

- **Decision**:
  - Adicionar `data object Settings : AppScreen` em `ui/navigation/AppScreen.kt`.
  - Em `MainActivity`, envolver `AppScreen.Settings` com `BackHandler` retornando para `AppScreen.Home` + `homeViewModel.onIntent(HomeIntent.Refresh)`, e persistir `KEY_ACTIVE_SCREEN` (`"home"`, `"settings"`, `"reader"`) em `onSaveInstanceState` / restaurar em `onCreate` (garantindo que rotação ou recriação da Activity nunca descarte a tela de Configurações nem reabra o leitor indevidamente — `RN-08`, `RNF-05`).
  - Criar `SettingsLayoutPolicy` (`ui/settings/SettingsLayoutSpec.kt`) adaptando paddings, largura máxima de conteúdo (`720.dp` centralizado em `Medium`/`Expanded` para leitura ergonômica em tablets retrato/paisagem) e disposição das 3 opções de tema (empilhadas em `Compact`, em linha equilibrada ou cards com largura confortável em `Medium`/`Expanded`), dentro de container com `verticalScroll(rememberScrollState())` e fundo `neobrutalistGridBackground` (`RNF-01`, `RNF-02`, `CA-11`).
- **Rationale**: Segue fielmente o padrão de `HomeLayoutPolicy`, reutiliza integralmente `NeobrutalistPrimitives` e `NeobrutalismTheme.colors` (cujos contrastes WCAG 2.2 AA já são validados em `NeobrutalismThemeContractTest`) e deixa a lista de seções (`SettingsSection`) pronta para futuras extensões como seleção de idioma.
- **Alternatives considered**:
  - *Exibir Configurações em um `ModalBottomSheet` ou `Dialog` sobre a Home*: rejeitado porque o PRD (`1A`, `RF-02`, `CA-02`) exige tela dedicada com `TopAppBar`, título `"Configurações"`, botão voltar e estrutura extensível por seções.

---

## 7. Baseline Validado no Ambiente Local

- **`JAVA_HOME` (JDK 21) validado**: `/home/madruga665/.jdks/jbrsdk_jcef-21.0.11` (`OpenJDK 21.0.11+10-1163.116-jcef`)
- **Comando baseline**: `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest assembleDebug --stacktrace`
- **Resultado baseline (pré-feature)**: **29 suites, 285 testes, 0 falhas, 0 erros, 0 ignorados — `BUILD SUCCESSFUL` (49s)**.
