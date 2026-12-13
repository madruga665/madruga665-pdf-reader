---

description: "Wave-ordered, parallelizable TDD task list for Menu de Configuração"
---

# Tasks: Menu de Configuração

**Input**: Design documents from `/specs/012-settings-menu/`  
**Prerequisites**: `plan.md`, `spec.md`, `research.md`, `data-model.md`, `contracts/settings-contract.md`, `quickstart.md`

**Tests**: Obrigatórios pela Constituição do projeto (Princípio III — TDD) e por `RNF-06` / `CA-11`. Testes unitários JVM devem ser escritos e validados antes/junto a cada implementação utilizando `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --stacktrace`.

**Organization**: Tarefas estruturadas em **3 Ondas de Dependência (Waves)** desenhadas explicitamente para execução paralela em múltiplos workers/worktrees simultâneos, garantindo **propriedade estritamente disjunta de arquivos por fatia dentro da mesma onda** (zero conflitos de merge intra-onda) e rastreabilidade direta para as User Stories (`US1`–`US4`).

## Format: `[ID] [P?] [Story?] Description`

- **[P]**: Pode executar em paralelo com outras fatias/tarefas da mesma onda (arquivos distintos, sem dependência de tarefa incompleta)
- **[Story]**: História de usuário correspondente (`[US1]`–`[US4]`; omitido em Wave 1 fundacional e Wave 3 de integração/fechamento)
- Todos os caminhos são relativos à raiz do repositório (`app/src/...`)

---

## Wave 1: Fundação, Modelo Puro e Contratos Compartilhados (Setup & Foundational)

**Purpose**: Estabelecer o enum puro `AppThemeMode`, a interface `ThemePreferencesRepository`, a chave `SETTING_THEME_MODE` em `PdfReaderDatabaseSchema` e a extensão compatível de `BackupModels` que desbloqueiam integralmente as 3 fatias paralelas da Wave 2 com compilação independente.

**⚠️ CRITICAL**: Concluir e integrar a Wave 1 antes de disparar as worktrees paralelas da Wave 2.

### Fatia 1A — Modelo Puro de Tema, Chave SQLite e Contratos Compartilhados

- [ ] T001 Confirmar baseline verde no ambiente local executando `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --stacktrace` (referência: 29 suites, 285 testes, 0 falhas)
- [ ] T002 Escrever testes unitários TDD cobrindo os 3 modos válidos de `AppThemeMode` (`SYSTEM`, `LIGHT`, `DARK`), padrão inicial `DEFAULT == SYSTEM`, `storageValue` (`"system"`, `"light"`, `"dark"`), parsing case-insensitive/trim via `fromStorageValue(raw)` com fallback seguro para `SYSTEM` em `null`, vazio, espaços ou valor desconhecido/corrompido (`RN-01`, `RN-04`, `CA-06`), e resolução pura `resolveDarkTheme(isSystemInDarkTheme)` para todas as 6 combinações (`RN-02`, `RN-03`, `RNF-06`) em `app/src/test/java/com/madruga665/pdfreader/core/model/AppThemeModeTest.kt`
- [ ] T003 Implementar o enum puro Kotlin `AppThemeMode` (`SYSTEM("system")`, `LIGHT("light")`, `DARK("dark")`, `DEFAULT = SYSTEM`, `fromStorageValue`, `resolveDarkTheme`) em `app/src/main/java/com/madruga665/pdfreader/core/model/AppThemeMode.kt` e definir o contrato `ThemePreferencesRepository` (`observeThemeMode(): Flow<AppThemeMode>`, `getThemeModeSnapshot(): AppThemeMode`, `setThemeMode(mode: AppThemeMode)`) em `app/src/main/java/com/madruga665/pdfreader/core/settings/ThemePreferencesRepository.kt`
- [ ] T004 Adicionar a constante `SETTING_THEME_MODE = "theme_mode"` (mantendo `SCHEMA_VERSION = 2` sem alteração de DDL) em `app/src/main/java/com/madruga665/pdfreader/core/database/PdfReaderDatabaseSchema.kt`; adicionar `val themeMode: AppThemeMode = AppThemeMode.DEFAULT` como último parâmetro com valor default em `BackupPayload` e `BackupSummary` (propagando em `toSummary()`) e declarar `PendingRestorePreview(payload, summary, selectedMode = RestoreMode.MERGE)` em `app/src/main/java/com/madruga665/pdfreader/core/backup/BackupModels.kt`; substituir a declaração duplicada de `PendingRestorePreview` por `typealias PendingRestorePreview = com.madruga665.pdfreader.core.backup.PendingRestorePreview` temporário em `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeViewState.kt` para manter compilação limpa em todas as worktrees paralelas da Wave 2

**Checkpoint Wave 1**: Executar `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.core.model.AppThemeModeTest" --stacktrace`. Wave 2 (Fatias 2A, 2B e 2C) desbloqueada em paralelo.

---

## Wave 2: 3 Frentes Paralelas Disjuntas `[P]` (SQLite/Backup + MVI/UI Configurações + Tema/Rota/Diálogo)

**Purpose**: Implementar simultaneamente em 3 worktrees isoladas (sem nenhum arquivo em comum): (2A) persistência reativa de tema em SQLite `app_settings` e integração completa no backup `.db`, (2B) camada MVI de Configurações, política responsiva de layout e tela `SettingsScreen`, e (2C) overload `PdfReaderTheme(themeMode)` + system bars, rota `AppScreen.Settings` e prévia de tema em `BackupDialogs`.

### Fatia 2A `[P]` — Persistência SQLite de Tema & Backup `.db` (Substituir, Mesclar e Retrocompatibilidade)

**Dependência**: Wave 1  
**Escopo de User Stories**: `US2`, `US3`

- [ ] T005 [P] [US2] Estender testes unitários TDD em `app/src/test/java/com/madruga665/pdfreader/core/storage/SqlitePdfDocumentStoreTest.kt` e criar `app/src/test/java/com/madruga665/pdfreader/core/storage/SqliteThemePreferencesRepositoryTest.kt` (com `JdbcSqliteDriver`) validando: retorno padrão `AppThemeMode.SYSTEM` quando chave `"theme_mode"` ausente (`CA-03`), gravação e leitura/observação reativa de `LIGHT`, `DARK` e `SYSTEM` em `app_settings` (`RF-05`, `CA-05`), fallback seguro para `SYSTEM` em valor vazio/corrompido (`RN-04`, `CA-06`), e atualização atômica + reemissão de `observeThemeMode()` ao chamar `replaceDatabaseSnapshot(..., themeMode = ...)` preservando compatibilidade quando `themeMode = null` (`RF-08`, `RNF-03`)
- [ ] T006 [P] [US2] Estender `app/src/main/java/com/madruga665/pdfreader/core/storage/PdfDocumentStore.kt` com métodos default `observeThemeMode(): Flow<AppThemeMode>`, `getThemeModeSnapshot(): AppThemeMode`, `setThemeMode(mode: AppThemeMode)` e parâmetro `themeMode: AppThemeMode? = null` em `replaceDatabaseSnapshot(...)`; implementar persistência reativa via `changeSignal` e escrita transacional de `SETTING_THEME_MODE` em `app/src/main/java/com/madruga665/pdfreader/core/storage/SqlitePdfDocumentStore.kt`; implementar `SqliteThemePreferencesRepository` em `app/src/main/java/com/madruga665/pdfreader/core/storage/SqliteThemePreferencesRepository.kt`
- [ ] T007 [P] [US3] Estender testes unitários TDD em `app/src/test/java/com/madruga665/pdfreader/core/backup/BackupMergerTest.kt`, `app/src/test/java/com/madruga665/pdfreader/core/backup/SqliteBackupValidatorTest.kt` e `app/src/test/java/com/madruga665/pdfreader/core/backup/SqliteBackupRepositoryTest.kt` cobrindo: todas as 9 combinações `(local, incoming)` de `themeMode` em `MERGE` e `REPLACE` (`RN-07`, `CA-08`, `CA-09`), validação de backups `.db` v1 e v2 antigos sem chave `theme_mode` ou com valor corrompido retornando `AppThemeMode.SYSTEM` sem erro (`RF-09`, `CA-06`, `CA-10`), e round-trip completo de exportação → prévia → restauração `REPLACE` e `MERGE` atualizando `app_settings.theme_mode` e reemitindo `observeThemeMode()` (`RF-08`, `CA-08`, `CA-09`, `CA-10`)
- [ ] T008 [P] [US3] Implementar a política determinística de `themeMode` (`RN-07`: `REPLACE` adota `incoming.themeMode`; `MERGE` adota `incoming.themeMode` somente se `local.themeMode == SYSTEM && incoming.themeMode != SYSTEM`, preservando local caso contrário) em `app/src/main/java/com/madruga665/pdfreader/core/backup/BackupMerger.kt`; ler `settings[SETTING_THEME_MODE]` via `AppThemeMode.fromStorageValue(...)` em `app/src/main/java/com/madruga665/pdfreader/core/backup/SqliteBackupValidator.kt`; gravar `SETTING_THEME_MODE` na exportação e passar `themeMode = merged.themeMode` em `replaceDatabaseSnapshot(...)` na restauração em `app/src/main/java/com/madruga665/pdfreader/core/backup/SqliteBackupRepository.kt`

**Verificação Fatia 2A**: `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.core.storage.SqlitePdfDocumentStoreTest" --tests "com.madruga665.pdfreader.core.storage.SqliteThemePreferencesRepositoryTest" --tests "com.madruga665.pdfreader.core.backup.*" --stacktrace`

---

### Fatia 2B `[P]` — Camada MVI de Configurações, Política de Layout e `SettingsScreen`

**Dependência**: Wave 1  
**Escopo de User Stories**: `US1`, `US2`, `US3`, `US4`

- [ ] T009 [P] [US4] Criar testes unitários TDD em `app/src/test/java/com/madruga665/pdfreader/ui/settings/SettingsLayoutPolicyTest.kt` validando: ordem extensível das seções (`APPEARANCE` → `DATA_AND_BACKUP` conforme `RF-02`), métricas responsivas para `Compact` (`horizontalPadding = 16.dp`, `useHorizontalThemeOptions = false`, `maxContentWidth = Dp.Unspecified`) vs. `Medium`/`Expanded` (`horizontalPadding = 24.dp`, `useHorizontalThemeOptions = true`, `maxContentWidth = 720.dp` conforme `RNF-02`, `CA-11`), e catálogo das 3 opções de tema (`Seguir o sistema`, `Claro`, `Escuro` — `RF-03`)
- [ ] T010 [P] [US4] Implementar `SettingsSection`, `SettingsThemeOption`, `SettingsLayoutMetrics` e `SettingsLayoutPolicy` em `app/src/main/java/com/madruga665/pdfreader/ui/settings/SettingsLayoutSpec.kt`
- [ ] T011 [P] [US2] Criar suíte unitária TDD abrangente em `app/src/test/java/com/madruga665/pdfreader/ui/settings/SettingsViewModelTest.kt` cobrindo: estado inicial `SYSTEM` e carregamento de tema salvo (`CA-03`, `CA-05`), atualização otimista imediata + persistência em `SelectThemeMode` (`RF-03`, `RF-04`, `RF-05`, `CA-04`), reação imediata a novas emissões do `ThemePreferencesRepository` pós-restauração (`CA-08`, `CA-09`), e paridade integral de Backup e Restauração (abrir/fechar diálogo, exportação com sucesso/falha + singular/plural de anotações, inspeção válida com default `MERGE`, erro em arquivo inválido, cancelamento da prévia sem restaurar, seleção de `REPLACE`/`MERGE`, confirmação de restauração com revalidação de disponibilidade via `availabilityChecker` + `documentStore.updateAvailabilityBatch`, erro na restauração e limpeza de `errorMessage` — `RN-06`, `RF-07`, `CA-07`)
- [ ] T012 [P] [US2] Implementar `app/src/main/java/com/madruga665/pdfreader/ui/settings/SettingsViewState.kt`, `app/src/main/java/com/madruga665/pdfreader/ui/settings/SettingsIntent.kt`, `app/src/main/java/com/madruga665/pdfreader/ui/settings/SettingsSideEffect.kt` e `app/src/main/java/com/madruga665/pdfreader/ui/settings/SettingsViewModel.kt` seguindo `contracts/settings-contract.md`
- [ ] T013 [P] [US1] Implementar a tela dedicada `SettingsScreen` em `app/src/main/java/com/madruga665/pdfreader/ui/settings/SettingsScreen.kt` utilizando `NeobrutalismTheme.colors`, `NeobrutalismMetrics`, `neobrutalistGridBackground` e `NeobrutalistPrimitives` (Claro + Catppuccin Mocha Escuro `RNF-01`), com `TopAppBar` contendo botão Voltar (`testTag = "settings_back_button"`, `contentDescription = "Voltar"`) e título `"Configurações"` (`RF-02`, `CA-02`), rolagem vertical fluida (`verticalScroll`) e container responsivo centralizado via `SettingsLayoutPolicy` (`RNF-02`, `CA-11`), seção **Aparência** (`testTag = "settings_section_appearance"`) com 3 opções mutuamente exclusivas (`selectableGroup`, `Role.RadioButton`, `testTag = "theme_option_${mode.storageValue}"`, destaque visual Neo-Brutalism para opção ativa `RF-03`, `CA-03`, `CA-04`), seção **Dados e Backup** (`testTag = "settings_section_data_backup"`) com card clicável **Backup e Restauração** (`testTag = "settings_backup_restore_item"`, `RF-06`, `CA-07`), `LinearProgressIndicator` (`isBackupInProgress`), `NeobrutalistSnackbarHost` (`errorMessage`), `BackupActionsDialog` e `RestorePreviewDialog`

**Verificação Fatia 2B**: `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.ui.settings.*" --stacktrace`

---

### Fatia 2C `[P]` — Tema Global (`PdfReaderTheme`), Rota `AppScreen.Settings` e `BackupDialogs`

**Dependência**: Wave 1  
**Escopo de User Stories**: `US1`, `US2`, `US3`

- [ ] T014 [P] [US2] Estender `app/src/test/java/com/madruga665/pdfreader/ui/theme/NeobrutalismThemeContractTest.kt` validando mapeamento determinístico de `AppThemeMode` (`SYSTEM`, `LIGHT`, `DARK`) com sistema claro e escuro para `LightNeobrutalismColors` e `MochaDarkNeobrutalismColors` (`RN-01`, `RN-02`, `RN-03`, `RNF-01`)
- [ ] T015 [P] [US2] Estender `app/src/main/java/com/madruga665/pdfreader/ui/theme/Theme.kt` adicionando o overload `PdfReaderTheme(themeMode: AppThemeMode, content: @Composable () -> Unit)` que delega `darkTheme = themeMode.resolveDarkTheme(isSystemInDarkTheme())` preservando a assinatura booleana existente, e atualizando `window.decorView.setBackgroundColor(neoColors.background.toArgb())` junto a `statusBarColor`, `navigationBarColor` e `WindowCompat.getInsetsController` (`isAppearanceLightStatusBars` / `isAppearanceLightNavigationBars`) no `SideEffect` sem recriar a Activity (`RN-02`, `RN-03`, `RF-04`, `CA-04`)
- [ ] T016 [P] [US1] Adicionar a rota `data object Settings : AppScreen` em `app/src/main/java/com/madruga665/pdfreader/ui/navigation/AppScreen.kt` e atualizar `app/src/main/java/com/madruga665/pdfreader/ui/components/BackupDialogs.kt` para importar `com.madruga665.pdfreader.core.backup.PendingRestorePreview` diretamente, incluir tema na descrição de `BackupActionsDialog` e exibir a linha `SummaryRow("Tema do aplicativo", ...)` (`"Seguir o sistema"`, `"Claro"`, `"Escuro"`) em `RestorePreviewDialog` (`RF-07`, `RF-08`, `CA-08`, `CA-10`)

**Verificação Fatia 2C**: `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.ui.theme.NeobrutalismThemeContractTest" --stacktrace`

**Checkpoint Wave 2**: Integrar Fatias 2A, 2B e 2C e confirmar suíte JVM verde. Wave 3 desbloqueada.

---

## Wave 3: Migração da Home, Wiring Final e Portão de Qualidade

**Purpose**: Conectar `PdfReaderAppStorage`, limpar a `HomeScreen` / `HomeViewModel` migrando o ponto de entrada de Backup para Configurações, integrar `SettingsViewModel`, `PdfReaderTheme(themeMode)` e `AppScreen.Settings` no `MainActivity`, e executar o portão completo de qualidade (`testDebugUnitTest` + `assembleDebug`).

### Fatia 3A — Wiring Final, Migração da Home & Quality Gate

**Dependência**: Wave 2

- [ ] T017 Expor `themePreferencesRepository: ThemePreferencesRepository = SqliteThemePreferencesRepository(documentStore)` em `app/src/main/java/com/madruga665/pdfreader/core/storage/PdfReaderAppStorage.kt`
- [ ] T018 Remover campos/typealias temporário de backup (`PendingRestorePreview`, `isBackupDialogVisible`, `isBackupInProgress`, `pendingRestorePreview`) de `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeViewState.kt`, intents de backup de `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeIntent.kt`, handlers/dependência de backup de `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeViewModel.kt`, e atualizar `app/src/test/java/com/madruga665/pdfreader/ui/home/HomeViewModelTest.kt` removendo apenas os casos de backup já migrados para `SettingsViewModelTest.kt` e preservando 100% dos demais testes da Home (`RN-05`, `RN-06`, `RF-06`)
- [ ] T019 Atualizar `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeScreen.kt`: substituir o botão de Backup na `TopAppBar` pelo botão **Configurações** (`Icons.Default.Settings`, `contentDescription = "Configurações"`, `testTag = "home_settings_button"`, callback `onOpenSettings: () -> Unit = {}`), preservar os botões **Fixar pasta** e **Abrir PDF**, e remover `BackupActionsDialog`, `RestorePreviewDialog`, `isBackupInProgress` e parâmetros `onExportBackupLauncher`/`onImportBackupLauncher` da Home (`RN-05`, `RF-01`, `RF-06`, `CA-01`); adicionar verificação da `TopAppBar` (ausência de Backup, presença de Configurações, Fixar pasta e Abrir PDF) em `app/src/androidTest/java/com/madruga665/pdfreader/ui/HomeScreenTest.kt`
- [ ] T020 Atualizar `app/src/main/java/com/madruga665/pdfreader/MainActivity.kt`: instanciar `settingsViewModel: SettingsViewModel by viewModels` com `appStorage.themePreferencesRepository`, `appStorage.backupRepository`, `appStorage.documentStore` e `appStorage.availabilityChecker`; envolver a árvore raiz com `PdfReaderTheme(themeMode = settingsViewState.themeMode)`; redirecionar `createBackupLauncher` e `openBackupLauncher` para `settingsViewModel.onIntent(...)`; coletar `settingsViewModel.sideEffects` (`ShowToast`); passar `onOpenSettings = { currentScreen = AppScreen.Settings }` para `HomeScreen`; adicionar ramo `is AppScreen.Settings` com `BackHandler` + `onNavigateBack` retornando a `AppScreen.Home` e disparando `homeViewModel.onIntent(HomeIntent.Refresh)`; persistir e restaurar `KEY_ACTIVE_SCREEN` (`"home"`, `"settings"`, `"reader"`) em `onSaveInstanceState`/`onCreate` garantindo preservação da tela de Configurações em rotação/recriação sem reabrir o leitor indevidamente (`RN-02`, `RN-08`, `RF-01`, `RF-02`, `RF-04`, `RF-07`, `RNF-05`, `CA-02`, `CA-04`, `CA-05`, `CA-07`)
- [ ] T021 Executar validação completa obrigatória (`CA-11`, `RNF-06`): `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --stacktrace` e `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew assembleDebug --stacktrace`, conferindo zero falhas, zero regressões e aderência integral ao roteiro de QA em `specs/012-settings-menu/quickstart.md`

---

## Mapa de Ondas para Paralelização (Wave Execution Blueprint)

### Verificação Formal de Propriedade Disjunta de Arquivos por Onda

| Onda | Fatia | Tasks | Dependências | Arquivos Criados / Alterados (Propriedade Exclusiva na Onda) | Comando de Verificação |
|------|-------|-------|--------------|--------------------------------------------------------------|------------------------|
| **Wave 1** | **1A — Fundação & Contratos** | `T001`–`T004` | Baseline verde | `app/src/main/java/com/madruga665/pdfreader/core/model/AppThemeMode.kt`<br>`app/src/main/java/com/madruga665/pdfreader/core/settings/ThemePreferencesRepository.kt`<br>`app/src/main/java/com/madruga665/pdfreader/core/database/PdfReaderDatabaseSchema.kt`<br>`app/src/main/java/com/madruga665/pdfreader/core/backup/BackupModels.kt`<br>`app/src/main/java/com/madruga665/pdfreader/ui/home/HomeViewState.kt`<br>`app/src/test/java/com/madruga665/pdfreader/core/model/AppThemeModeTest.kt` | `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.core.model.AppThemeModeTest" --stacktrace` |
| **Wave 2** | **2A `[P]` — SQLite Tema & Backup `.db`** | `T005`–`T008` | Wave 1 | `app/src/main/java/com/madruga665/pdfreader/core/storage/{PdfDocumentStore,SqlitePdfDocumentStore,SqliteThemePreferencesRepository}.kt`<br>`app/src/main/java/com/madruga665/pdfreader/core/backup/{BackupMerger,SqliteBackupValidator,SqliteBackupRepository}.kt`<br>`app/src/test/java/com/madruga665/pdfreader/core/storage/{SqlitePdfDocumentStoreTest,SqliteThemePreferencesRepositoryTest}.kt`<br>`app/src/test/java/com/madruga665/pdfreader/core/backup/{BackupMergerTest,SqliteBackupValidatorTest,SqliteBackupRepositoryTest}.kt` | `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.core.storage.SqlitePdfDocumentStoreTest" --tests "com.madruga665.pdfreader.core.storage.SqliteThemePreferencesRepositoryTest" --tests "com.madruga665.pdfreader.core.backup.*" --stacktrace` |
| **Wave 2** | **2B `[P]` — MVI, Layout & `SettingsScreen`** | `T009`–`T013` | Wave 1 | `app/src/main/java/com/madruga665/pdfreader/ui/settings/{SettingsLayoutSpec,SettingsViewState,SettingsIntent,SettingsSideEffect,SettingsViewModel,SettingsScreen}.kt`<br>`app/src/test/java/com/madruga665/pdfreader/ui/settings/{SettingsLayoutPolicyTest,SettingsViewModelTest}.kt` | `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.ui.settings.*" --stacktrace` |
| **Wave 2** | **2C `[P]` — Tema Global, Rota & `BackupDialogs`** | `T014`–`T016` | Wave 1 | `app/src/main/java/com/madruga665/pdfreader/ui/theme/Theme.kt`<br>`app/src/main/java/com/madruga665/pdfreader/ui/navigation/AppScreen.kt`<br>`app/src/main/java/com/madruga665/pdfreader/ui/components/BackupDialogs.kt`<br>`app/src/test/java/com/madruga665/pdfreader/ui/theme/NeobrutalismThemeContractTest.kt` | `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.ui.theme.NeobrutalismThemeContractTest" --stacktrace` |
| **Wave 3** | **3A — Migração da Home, Wiring & Quality Gate** | `T017`–`T021` | Wave 2 | `app/src/main/java/com/madruga665/pdfreader/core/storage/PdfReaderAppStorage.kt`<br>`app/src/main/java/com/madruga665/pdfreader/ui/home/{HomeViewState,HomeIntent,HomeViewModel,HomeScreen}.kt`<br>`app/src/main/java/com/madruga665/pdfreader/MainActivity.kt`<br>`app/src/test/java/com/madruga665/pdfreader/ui/home/HomeViewModelTest.kt`<br>`app/src/androidTest/java/com/madruga665/pdfreader/ui/HomeScreenTest.kt` | `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --stacktrace && JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew assembleDebug --stacktrace` |

**Prova de disjunção intra-onda**:
- Wave 2 (`2A ∩ 2B = ∅`, `2A ∩ 2C = ∅`, `2B ∩ 2C = ∅`): **0 arquivos em comum** entre as 3 fatias paralelas.
- Cada fatia da Wave 2 compila e valida sua própria suíte de testes unitários de forma 100% isolada sobre a Wave 1.

---

## Notes

- **Nenhuma dependência de rede ou nova biblioteca externa** deve ser adicionada (`RNF-04`).
- **Não** alterar `PdfReaderDatabaseSchema.SCHEMA_VERSION` (mantém `2`, reutilizando `app_settings`).
- **Sempre** usar `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11` ao executar comandos Gradle neste host.
- Respeitar TDD em cada fatia: criar e validar os testes unitários antes/junto ao código de produção.
