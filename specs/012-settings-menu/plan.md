# Implementation Plan: Menu de Configuração

**Branch**: `madruga665/feat-settings-menu` | **Date**: 2026-12-12 | **Spec**: [spec.md](spec.md)  
**Harness**: `agy` | **Porte**: `media`  
**Input**: Feature specification from `/specs/012-settings-menu/spec.md`

---

## Summary

Implementar a tela dedicada de **Configurações** no `madruga665-pdf-reader`, acessível pelo botão de engrenagem na `TopAppBar` da Tela Inicial (`HomeScreen`), organizada em seções extensíveis (**Aparência** e **Dados e Backup**), introduzindo seleção manual de tema (**Seguir o sistema**, **Claro**, **Escuro**) com aplicação imediata global e persistência local em `app_settings` (`pdf_reader.db`), e migrando integralmente o fluxo de **Backup e Restauração `.db`** (incluindo política determinística de tema e retrocompatibilidade) da barra superior da Home para Configurações.

A arquitetura preserva 100% do padrão Clean Architecture + MVI, o tema Neo-Brutalism (Claro e Catppuccin Mocha Escuro), a execução assíncrona em `Dispatchers.IO` e o banco SQLite único `pdf_reader.db` sem novas dependências de runtime:

1. **Modelo Puro & Contratos (`core/model/`, `core/settings/`, `core/database/`, `core/backup/`)**: `AppThemeMode` (`SYSTEM`, `LIGHT`, `DARK`) com parsing seguro (`fromStorageValue`) e resolução booleana pura (`resolveDarkTheme`), `ThemePreferencesRepository`, constante `SETTING_THEME_MODE = "theme_mode"` na tabela existente `app_settings` (sem alterar `SCHEMA_VERSION = 2`), e extensão compatível de `BackupPayload`/`BackupSummary`/`PendingRestorePreview`.
2. **Persistência SQLite & Backup `.db` (`core/storage/`, `core/backup/`)**: observação reativa (`observeThemeMode()`) apoiada no `changeSignal` de `SqlitePdfDocumentStore`, gravação atômica de `theme_mode` em `replaceDatabaseSnapshot(...)`, exportação com tema explícito, leitura tolerante de backups antigos sem chave de tema (`RF-09`) e política determinística `REPLACE`/`MERGE` em `BackupMerger` (`RN-07`).
3. **Camada MVI & UI Neo-Brutalism de Configurações (`ui/settings/`, `ui/theme/`, `ui/navigation/`, `ui/components/`)**: `SettingsViewModel` unificando tema e fluxo completo de Backup/Restauração, `SettingsLayoutPolicy` responsiva (Compact/Medium/Expanded), `SettingsScreen` com seções extensíveis **Aparência** e **Dados e Backup**, overload `PdfReaderTheme(themeMode)` atualizando toda a UI e barras do sistema sem recriar a Activity, rota `AppScreen.Settings` e linha `"Tema do aplicativo"` em `RestorePreviewDialog`.
4. **Migração da Home & Wiring Final (`ui/home/`, `core/storage/PdfReaderAppStorage.kt`, `MainActivity.kt`)**: substituição do botão Backup por **Configurações** na `TopAppBar` da Home, limpeza da lógica de backup migrada de `HomeViewModel`, wiring dos launchers SAF para `SettingsViewModel`, `BackHandler` + preservação de `AppScreen.Settings` em `onSaveInstanceState`, e portão final de testes JVM + build debug.

---

## Technical Context

**Language/Version**: Kotlin `2.4.0` (JVM target `17` via DSL `compilerOptions`; Gradle executando sob JDK `21` validado em `/home/madruga665/.jdks/jbrsdk_jcef-21.0.11`)  
**Primary Dependencies**: Jetpack Compose (BOM `2024.11.00`, Material 3, Material Icons Extended, Adaptive `WindowWidthSizeClass`), AndroidX `core-ktx`, `activity-compose`, `lifecycle-viewmodel-compose`, Coroutines `1.9.0`, Android SDK SQLite nativo (`SQLiteOpenHelper`) — **zero novas dependências de runtime**  
**Storage**: Banco SQLite local existente `pdf_reader.db` (`PRAGMA user_version = 2`, sem alteração de DDL), reutilizando `app_settings (key, value)` com a nova chave `theme_mode` (`"system"` / `"light"` / `"dark"`)  
**Testing**: JUnit `4.13.2`, `kotlinx-coroutines-test`, Turbine `1.2.0`, MockK `1.13.13`, `org.xerial:sqlite-jdbc:3.47.1.0` (`testImplementation`) — baseline verificado em **29 suites / 285 testes verdes** (`0` falhas, `0` erros, `0` ignorados)  
**Target Platform**: Android nativo (`minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`) — smartphones, dobráveis e tablets  
**Project Type**: Native Android mobile/tablet app (módulo único `:app`, Clean Architecture + MVI)  
**Performance Goals**: Troca visual de tema instantânea (atualização otimista imediata em memória + escrita assíncrona em `Dispatchers.IO`); zero bloqueios na main thread; zero recriação da Activity na troca de tema  
**Constraints**: 100% offline/local (`RNF-04`); fallback seguro para `SYSTEM` sem crash (`RN-04`); paridade total de Backup/Restauração (`RN-06`); compatibilidade retroativa com backups `.db` v1 e v2 sem chave de tema (`RF-09`)  
**Scale/Scope**: Porte médio, estruturado em **3 Ondas de execução** (com 3 fatias 100% paralelas e disjuntas na Wave 2)

---

## Constitution Check

*GATE: Verificado pré-pesquisa e revalidado pós-design contra `.specify/memory/constitution.md`.*

- **I. Smooth & Predictable Rendering (Performance First)**: **PASS** — Leitura e gravação de `app_settings.theme_mode` e operações de backup `.db` executam integralmente em `Dispatchers.IO`; a seleção de tema atualiza o `StateFlow` imediatamente sem bloquear a main thread nem recriar a Activity, preservando 60fps no leitor e na rolagem vertical de Configurações.
- **II. Modular & Engine-Agnostic Core (Library-First)**: **PASS** — `AppThemeMode`, parsing com fallback seguro, `resolveDarkTheme`, política de backup `BackupMerger`, `ThemePreferencesRepository` e `SettingsLayoutPolicy` são módulos Kotlin puros desacoplados do Android framework e testáveis diretamente na JVM.
- **III. Test-First & Quality Gates (NON-NEGOTIABLE)**: **PASS** — Cada frente em `tasks.md` segue TDD explícito (testes unitários escritos antes/junto à implementação) com portão obrigatório de `./gradlew testDebugUnitTest` e `./gradlew assembleDebug` em JDK 21.
- **IV. Responsive & Accessible Reader Experience**: **PASS** — `SettingsScreen` adapta-se ergonomicamente entre `Compact` (celular) e `Medium`/`Expanded` (tablet/dobrável, retrato/paisagem), com rolagem vertical fluida, contraste WCAG 2.2 AA verificado para Claro e Catppuccin Mocha Escuro, `contentDescription` claros e semântica de rádio (`Role.RadioButton`, `selectableGroup`).
- **V. Observability & Graceful Error Recovery**: **PASS** — Valores ausentes/corrompidos em `app_settings`, backups antigos sem chave de tema, arquivos de backup inválidos/corrompidos e cancelamentos de seletor SAF são tratados com fallback seguro e feedback claro ao usuário, sem crash nem perda de dados.

*Nenhuma violação da Constituição foi introduzida; seção Complexity Tracking dispensada.*

---

## Project Structure

### Documentation (this feature)

```text
specs/012-settings-menu/
├── spec.md                              # Especificação completa + Clarifications
├── plan.md                              # Este plano + Wave Blueprint + Matriz de Rastreabilidade
├── research.md                          # Decisões técnicas e baseline JDK 21
├── data-model.md                        # Chave app_settings, AppThemeMode, Backup e MVI
├── quickstart.md                        # Comandos JVM/build e roteiro de QA (CA-01–CA-11)
├── checklists/
│   └── requirements.md                  # Checklist de qualidade da especificação
├── contracts/
│   └── settings-contract.md             # Contratos compartilhados entre Waves
└── tasks.md                             # Tarefas TDD organizadas em 3 Waves (zero conflito)
```

### Source Code (repository root)

#### Arquivos Novos
```text
app/src/main/java/com/madruga665/pdfreader/
├── core/model/
│   └── AppThemeMode.kt                          # [Wave 1A] Enum puro SYSTEM/LIGHT/DARK, fromStorageValue e resolveDarkTheme
├── core/settings/
│   └── ThemePreferencesRepository.kt            # [Wave 1A] Contrato de leitura reativa e persistência de tema
├── core/storage/
│   └── SqliteThemePreferencesRepository.kt      # [Wave 2A] Implementação SQLite delegando para PdfDocumentStore
└── ui/settings/
    ├── SettingsLayoutSpec.kt                    # [Wave 2B] Seções extensíveis, opções de tema e métricas responsivas
    ├── SettingsViewState.kt                     # [Wave 2B] Estado imutável (tema + backup/restauração)
    ├── SettingsIntent.kt                        # [Wave 2B] Intents MVI de tema e backup/restauração
    ├── SettingsSideEffect.kt                    # [Wave 2B] Efeitos únicos (ShowToast)
    ├── SettingsViewModel.kt                     # [Wave 2B] ViewModel MVI de Configurações e Backup/Restauração
    └── SettingsScreen.kt                        # [Wave 2B] Tela dedicada Neo-Brutalism responsiva (Aparência + Dados e Backup)

app/src/test/java/com/madruga665/pdfreader/
├── core/model/
│   └── AppThemeModeTest.kt                      # [Wave 1A]
├── core/storage/
│   └── SqliteThemePreferencesRepositoryTest.kt  # [Wave 2A]
└── ui/settings/
    ├── SettingsLayoutPolicyTest.kt              # [Wave 2B]
    └── SettingsViewModelTest.kt                 # [Wave 2B]
```

#### Arquivos Modificados
```text
app/src/main/java/com/madruga665/pdfreader/
├── core/database/
│   └── PdfReaderDatabaseSchema.kt               # [Wave 1A] Constante SETTING_THEME_MODE = "theme_mode"
├── core/backup/
│   ├── BackupModels.kt                          # [Wave 1A] themeMode default em BackupPayload/BackupSummary + PendingRestorePreview
│   ├── BackupMerger.kt                          # [Wave 2A] Política determinística RN-07 de themeMode (REPLACE e MERGE)
│   ├── SqliteBackupValidator.kt                 # [Wave 2A] Leitura tolerante de SETTING_THEME_MODE com fallback SYSTEM
│   └── SqliteBackupRepository.kt                # [Wave 2A] Exportação com SETTING_THEME_MODE e restauração atômica com themeMode
├── core/storage/
│   ├── PdfDocumentStore.kt                      # [Wave 2A] observeThemeMode, getThemeModeSnapshot, setThemeMode, themeMode em replaceDatabaseSnapshot
│   ├── SqlitePdfDocumentStore.kt                # [Wave 2A] Implementação reativa e transacional de theme_mode em app_settings
│   └── PdfReaderAppStorage.kt                   # [Wave 3A] Expor themePreferencesRepository
├── ui/theme/
│   └── Theme.kt                                 # [Wave 2C] Overload PdfReaderTheme(themeMode) + window background & system bars
├── ui/navigation/
│   └── AppScreen.kt                             # [Wave 2C] Nova rota data object Settings : AppScreen
├── ui/components/
│   └── BackupDialogs.kt                         # [Wave 2C] Import PendingRestorePreview de core/backup + linha "Tema do aplicativo"
├── ui/home/
│   ├── HomeViewState.kt                         # [Wave 1A] typealias temporário -> [Wave 3A] remoção de campos/typealias de backup
│   ├── HomeIntent.kt                            # [Wave 3A] Remoção de intents de backup migrados para Settings
│   ├── HomeViewModel.kt                         # [Wave 3A] Remoção de handlers/dependência de backup migrados para SettingsViewModel
│   └── HomeScreen.kt                            # [Wave 3A] TopAppBar com botão Configurações (sem Backup) e remoção de diálogos de backup
└── MainActivity.kt                              # [Wave 3A] SettingsViewModel, PdfReaderTheme(themeMode), rota Settings + BackHandler + savedInstanceState + launchers SAF

app/src/test/java/com/madruga665/pdfreader/
├── core/storage/SqlitePdfDocumentStoreTest.kt   # [Wave 2A]
├── core/backup/BackupMergerTest.kt              # [Wave 2A]
├── core/backup/SqliteBackupValidatorTest.kt     # [Wave 2A]
├── core/backup/SqliteBackupRepositoryTest.kt    # [Wave 2A]
├── ui/theme/NeobrutalismThemeContractTest.kt    # [Wave 2C]
└── ui/home/HomeViewModelTest.kt                 # [Wave 3A]

app/src/androidTest/java/com/madruga665/pdfreader/
└── ui/HomeScreenTest.kt                         # [Wave 3A]
```

**Structure Decision**: Manter o módulo único `:app` seguindo a separação de camadas existente (`core/model`, `core/settings`, `core/storage`, `core/backup`, `ui/settings`, `ui/theme`, `ui/navigation`, `ui/home`). Essa organização viabiliza **3 fatias 100% paralelas e disjuntas na Wave 2**, cada uma compilável e testável isoladamente em sua própria worktree.

---

## Arquitetura de Execução em Ondas Paralelas (Wave Blueprint)

| Onda | Fatias | Paralelismo | Dependência | Propriedade Exclusiva de Arquivos na Onda |
|------|--------|-------------|-------------|-------------------------------------------|
| **Wave 1** | **1A** Modelo Puro, Constante SQLite e Contratos | Sequencial (enxuta) | Baseline verde | `core/model/AppThemeMode.kt`, `core/settings/ThemePreferencesRepository.kt`, `core/database/PdfReaderDatabaseSchema.kt`, `core/backup/BackupModels.kt`, `ui/home/HomeViewState.kt` (apenas `typealias` temporário), `test/.../core/model/AppThemeModeTest.kt` |
| **Wave 2** | **2A** SQLite Tema + Backup `.db` `[P]`<br>**2B** MVI + Layout + `SettingsScreen` `[P]`<br>**2C** `PdfReaderTheme` + `AppScreen.Settings` + `BackupDialogs` `[P]` | **3 workers simultâneos** | Wave 1 | **100% disjunta**:<br>• 2A: `core/storage/{PdfDocumentStore,SqlitePdfDocumentStore,SqliteThemePreferencesRepository}.kt`, `core/backup/{BackupMerger,SqliteBackupValidator,SqliteBackupRepository}.kt` + 5 testes de storage/backup<br>• 2B: `ui/settings/*` (6 arquivos novos) + 2 testes novos em `ui/settings/`<br>• 2C: `ui/theme/Theme.kt`, `ui/navigation/AppScreen.kt`, `ui/components/BackupDialogs.kt`, `test/.../ui/theme/NeobrutalismThemeContractTest.kt` |
| **Wave 3** | **3A** Migração da Home, Wiring Final & Quality Gate | Sequencial (integração) | Wave 2 | `core/storage/PdfReaderAppStorage.kt`, `ui/home/{HomeViewState,HomeIntent,HomeViewModel,HomeScreen}.kt`, `MainActivity.kt`, `test/.../ui/home/HomeViewModelTest.kt`, `androidTest/.../ui/HomeScreenTest.kt` + suíte completa `testDebugUnitTest` & `assembleDebug` |

---

## Matriz de Rastreabilidade Completa

### Regras de Negócio (`RN-01` – `RN-08`)

| ID | Regra de Negócio | Tasks | Arquivos / Mecanismo |
|----|------------------|-------|----------------------|
| **RN-01** | Exatamente 3 modos válidos (`SYSTEM`, `LIGHT`, `DARK`), padrão inicial `SYSTEM` | T002, T003, T005, T006, T011, T014 | `AppThemeMode.kt`, `SqlitePdfDocumentStore.kt`, `SettingsViewState.kt` |
| **RN-02** | Aplicação global e imediata em todas as telas, diálogos, snackbars e barras de sistema | T002, T003, T011, T012, T014, T015, T020 | `AppThemeMode.resolveDarkTheme`, `SettingsViewModel.kt`, `Theme.kt`, `MainActivity.kt` |
| **RN-03** | Reatividade automática ao tema do Android no modo Seguir o sistema | T002, T003, T014, T015, T020 | `PdfReaderTheme(themeMode)` delegando `isSystemInDarkTheme()` |
| **RN-04** | Fallback seguro para `SYSTEM` se valor ausente, vazio ou desconhecido em `app_settings` | T002, T003, T005, T006, T007, T008 | `AppThemeMode.fromStorageValue`, `SqlitePdfDocumentStore.kt`, `SqliteBackupValidator.kt` |
| **RN-05** | `TopAppBar` da Home sem Backup, com Configurações e preservando Fixar pasta / Abrir PDF | T019, T020 | `HomeScreen.kt`, `MainActivity.kt` |
| **RN-06** | Paridade funcional completa de Backup e Restauração em Configurações + atualização da Home | T007, T008, T011, T012, T013, T016, T018, T020 | `SettingsViewModel.kt`, `SettingsScreen.kt`, `BackupDialogs.kt`, `SqlitePdfDocumentStore.kt`, `MainActivity.kt` |
| **RN-07** | Política determinística de tema no Backup `.db` (Exportar, Substituir, Mesclar) | T004, T005–T008, T011, T016 | `BackupModels.kt`, `BackupMerger.kt`, `SqliteBackupValidator.kt`, `SqliteBackupRepository.kt`, `SqlitePdfDocumentStore.kt` |
| **RN-08** | Preservação da tela de Configurações e diálogos abertos em rotação e troca de tema | T011, T012, T015, T016, T020 | `AppScreen.Settings`, `SettingsViewModel` (`by viewModels`), `MainActivity.onSaveInstanceState` (`KEY_ACTIVE_SCREEN`) |

### Requisitos Funcionais (`RF-01` – `RF-09`)

| ID | Requisito Funcional | Tasks | Arquivos Principais | Verificação |
|----|---------------------|-------|---------------------|-------------|
| **RF-01** | Botão de Configurações (engrenagem) na `TopAppBar` da Home | T019, T020 | `HomeScreen.kt`, `MainActivity.kt` | `HomeScreenTest`, `CA-01`, `CA-02` |
| **RF-02** | Tela dedicada Configurações com título, voltar + `BackHandler` e seções extensíveis | T009, T010, T013, T016, T020 | `SettingsLayoutSpec.kt`, `SettingsScreen.kt`, `AppScreen.kt`, `MainActivity.kt` | `SettingsLayoutPolicyTest`, `CA-02` |
| **RF-03** | Seletor de tema com 3 opções mutuamente exclusivas na seção Aparência | T009, T010, T011, T012, T013 | `SettingsLayoutSpec.kt`, `SettingsViewModel.kt`, `SettingsScreen.kt` | `SettingsLayoutPolicyTest`, `SettingsViewModelTest`, `CA-03`, `CA-04` |
| **RF-04** | Aplicação imediata e global do tema (UI + diálogos + barras de sistema) sem reiniciar | T002, T003, T011, T012, T014, T015, T020 | `AppThemeMode.kt`, `Theme.kt`, `SettingsViewModel.kt`, `MainActivity.kt` | `AppThemeModeTest`, `NeobrutalismThemeContractTest`, `SettingsViewModelTest`, `CA-03`, `CA-04` |
| **RF-05** | Persistência local em `app_settings` (`pdf_reader.db`) com fallback seguro `SYSTEM` | T002–T006, T011, T012, T017 | `PdfReaderDatabaseSchema.kt`, `SqlitePdfDocumentStore.kt`, `SqliteThemePreferencesRepository.kt`, `PdfReaderAppStorage.kt` | `AppThemeModeTest`, `SqlitePdfDocumentStoreTest`, `SqliteThemePreferencesRepositoryTest`, `CA-05`, `CA-06` |
| **RF-06** | Remoção do botão Backup da `TopAppBar` da Home e disponibilização em Dados e Backup | T013, T018, T019 | `HomeScreen.kt`, `SettingsScreen.kt`, `HomeViewModel.kt` | `HomeScreenTest`, `CA-01`, `CA-07` |
| **RF-07** | Preservação integral de Backup/Restauração via Configurações e atualização imediata da Home | T006, T011–T013, T016, T018, T020 | `SettingsViewModel.kt`, `SettingsScreen.kt`, `BackupDialogs.kt`, `SqlitePdfDocumentStore.kt`, `MainActivity.kt` | `SettingsViewModelTest`, `SqliteBackupRepositoryTest`, `CA-07` |
| **RF-08** | Inclusão da preferência de tema no Backup/Restauração `.db` com aplicação imediata pós-restauração | T004–T008, T011, T012, T016, T020 | `BackupModels.kt`, `BackupMerger.kt`, `SqliteBackupValidator.kt`, `SqliteBackupRepository.kt`, `SqlitePdfDocumentStore.kt`, `BackupDialogs.kt` | `BackupMergerTest`, `SqliteBackupRepositoryTest`, `SettingsViewModelTest`, `CA-08`, `CA-09` |
| **RF-09** | Compatibilidade retroativa com backups `.db` antigos sem chave de tema | T002–T004, T007, T008 | `AppThemeMode.kt`, `SqliteBackupValidator.kt`, `BackupMerger.kt` | `SqliteBackupValidatorTest`, `BackupMergerTest`, `SqliteBackupRepositoryTest`, `CA-10` |

### Requisitos Não Funcionais (`RNF-01` – `RNF-06`)

| ID | Requisito Não Funcional | Tasks | Verificação |
|----|-------------------------|-------|-------------|
| **RNF-01** | Identidade visual Neo-Brutalism (bordas, sombras, contraste WCAG, tipografia) Claro e Catppuccin Mocha Escuro | T013, T014, T015, T016 | `NeobrutalismThemeContractTest` + `NeobrutalistPrimitives` + `quickstart.md` §3.11 |
| **RNF-02** | Responsividade celular/tablet (retrato/paisagem) com rolagem vertical fluida | T009, T010, T013 | `SettingsLayoutPolicyTest` + `verticalScroll` + `widthIn(max = 720.dp)` |
| **RNF-03** | Operações SQLite e backup em `Dispatchers.IO` com resposta imediata na UI | T005, T006, T008, T011, T012 | `SqliteAppDatabase` (`Dispatchers.IO`) + atualização otimista em `SettingsViewModel` |
| **RNF-04** | Privacidade e funcionamento 100% offline | T001–T021 | Zero permissões/chamadas de rede; armazenamento estritamente local |
| **RNF-05** | Estabilidade de configuração e rotação sem crash, perda de tela ou reabertura do leitor | T011, T012, T015, T016, T020 | `SettingsViewModel` + `MainActivity.onSaveInstanceState` (`KEY_ACTIVE_SCREEN`) |
| **RNF-06** | Arquitetura desacoplada, cobertura unitária JVM (`testDebugUnitTest`) e build (`assembleDebug`) com JDK 21 | T001–T021 (especialmente T021) | `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest assembleDebug --stacktrace` |

### Critérios de Aceite (`CA-01` – `CA-11`)

| ID | Critério de Aceite | Tasks | Suítes / Validação |
|----|--------------------|-------|--------------------|
| **CA-01** | `TopAppBar` da Home sem Backup, com Configurações e preservando Fixar pasta / Abrir PDF | T019, T020 | `HomeScreenTest`, `quickstart.md` §3.1 |
| **CA-02** | Abertura, título `"Configurações"`, seções Aparência e Dados e Backup, voltar + `BackHandler` | T009, T010, T013, T016, T020 | `SettingsLayoutPolicyTest`, `quickstart.md` §3.2 |
| **CA-03** | Padrão inicial Seguir o sistema acompanhando alternância claro/escuro do Android | T002, T003, T005, T006, T011, T014, T015 | `AppThemeModeTest`, `SqliteThemePreferencesRepositoryTest`, `NeobrutalismThemeContractTest`, `quickstart.md` §3.3 |
| **CA-04** | Troca imediata entre Escuro, Claro e Seguir o sistema em Configurações, barras, Home, Leitor e diálogos | T002, T003, T011–T015, T020 | `AppThemeModeTest`, `SettingsViewModelTest`, `NeobrutalismThemeContractTest`, `quickstart.md` §3.4 |
| **CA-05** | Persistência do tema entre rotações e reinicializações do app | T005, T006, T011, T012, T017, T020 | `SqlitePdfDocumentStoreTest`, `SqliteThemePreferencesRepositoryTest`, `SettingsViewModelTest`, `quickstart.md` §3.5 |
| **CA-06** | Fallback seguro para Seguir o sistema quando valor em `app_settings` ausente/inválido | T002, T003, T005–T008 | `AppThemeModeTest`, `SqliteThemePreferencesRepositoryTest`, `SqliteBackupValidatorTest`, `quickstart.md` §3.6 |
| **CA-07** | Backup e Restauração completos via Configurações com atualização imediata da Home | T006, T011–T013, T016, T018, T020 | `SettingsViewModelTest`, `SqliteBackupRepositoryTest`, `quickstart.md` §3.7 |
| **CA-08** | Tema incluído no backup `.db` aplicado imediatamente no modo Substituir | T004–T008, T011, T012, T016, T020 | `BackupMergerTest`, `SqliteBackupRepositoryTest`, `SettingsViewModelTest`, `quickstart.md` §3.8 |
| **CA-09** | Política de tema no modo Mesclar (adota se local em `SYSTEM`; preserva se local personalizado) | T007, T008, T011, T012 | `BackupMergerTest`, `SqliteBackupRepositoryTest`, `quickstart.md` §3.9 |
| **CA-10** | Compatibilidade retroativa com backups `.db` antigos sem chave de tema | T002–T004, T007, T008 | `SqliteBackupValidatorTest`, `BackupMergerTest`, `SqliteBackupRepositoryTest`, `quickstart.md` §3.10 |
| **CA-11** | Responsividade celular/tablet claro/escuro + `./gradlew testDebugUnitTest` e `./gradlew assembleDebug` verdes | T001, T009, T010, T013, T021 | `SettingsLayoutPolicyTest`, `NeobrutalismThemeContractTest`, `quickstart.md` §2 e §3.11 |
