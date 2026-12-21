---

description: "Wave-ordered, parallelizable TDD task list for Configuração de Rolagem por BPM por PDF"
---

# Tasks: Configuração de Rolagem por BPM por PDF

**Input**: Design documents from `/specs/013-bpm-scroll-config/`  
**Prerequisites**: `plan.md`, `spec.md`, `research.md`, `data-model.md`, `contracts/bpm-scroll-contract.md`, `quickstart.md`

**Tests**: Obrigatórios (Constituição, Princípio III — TDD; `RNF-01`, `RNF-06`, `CA-13`). Em cada fatia, as tarefas de teste vêm antes da implementação e devem falhar primeiro. Comando: `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --stacktrace`.

**Organization**: 3 Ondas de dependência. Dentro de uma onda, cada fatia tem **propriedade exclusiva** dos arquivos listados (zero sobreposição intra-onda). Wave 2 roda em worktrees filhas paralelas a partir da branch da feature com a Wave 1 já integrada.

## Format: `[ID] [P?] [Story?] Description`

- **[P]**: paralelizável com as outras fatias da mesma onda
- **[Story]**: `US1` BPM, `US2` Duração, `US3` Validação, `US4` Persistência/recálculo/manual, `US5` Migração/Relink/Backup, `US6` Visual/responsividade/build
- Caminhos relativos a `app/src/main/java/com/madruga665/pdfreader/` (`main/`) e `app/src/test/java/com/madruga665/pdfreader/` (`test/`), salvo indicação

---

## Wave 1: Fundação e Contratos Compartilhados

**Purpose**: Publicar tipos, constantes, schema v3, faixa computada do motor e contratos MVI que as 3 fatias da Wave 2 consomem, de modo que cada fatia compile sozinha.

**⚠️ CRITICAL**: Integrar a Wave 1 na branch `madruga665/feat-bpm-scroll-config` antes de disparar a Wave 2.

### Fatia 1 — Fundação (sequencial)

**Arquivos (exclusivos)**:
- Novos: `main/core/music/MusicScrollModels.kt`, `main/core/music/MusicConfigRepository.kt`, `main/ui/reader/ReaderMusicConfigState.kt`, `test/core/music/PdfMusicConfigTest.kt`
- Alterados: `main/ui/reader/ReaderViewModel.kt` (somente ramos no-op em `onIntent`), `main/core/database/PdfReaderDatabaseSchema.kt`, `main/core/model/ScrollConfiguration.kt`, `main/core/engine/AutoScrollEngine.kt`, `main/core/engine/DefaultAutoScrollEngine.kt`, `main/core/backup/BackupModels.kt`, `main/ui/reader/ReaderIntent.kt`, `main/ui/reader/ReaderViewState.kt`, `main/ui/reader/ReaderSideEffect.kt`, `test/core/database/PdfReaderDatabaseSchemaTest.kt`, `test/core/engine/AutoScrollEngineTest.kt`, `test/core/model/ScrollConfigurationTest.kt`, `test/core/backup/SqliteBackupValidatorTest.kt` (apenas a asserção de `schemaVersion` do teste de anotações, que passa a usar `PdfReaderDatabaseSchema.SCHEMA_VERSION` após o bump para v3; a fatia 2B parte deste commit)

- [X] T001 Escrever `test/core/music/PdfMusicConfigTest.kt`: invariantes de faixa (RN-03), exigências por `activeMode` (BPM exige bpm/beats/measureInput + campo correspondente; DURATION exige duração; MANUAL livre), `sanitizeOrNull` descartando valores inválidos sem exceção, fallback de enums desconhecidos.
- [X] T002 Criar `main/core/music/MusicScrollModels.kt` com `MusicScrollMode`, `MeasureInputMode`, `MusicScrollWarning`, `TimeSignaturePreset`, `MusicScrollLimits`, `PdfMusicConfig` (+ `sanitizeOrNull`), `ScrollGeometry`, `MusicScrollResult`, `TapTempoState`, `MusicConfigDraft`, `MusicConfigField`, `MusicConfigError` (data-model §1–§6). Fazer T001 passar.
- [X] T003 Criar `main/core/music/MusicConfigRepository.kt` (contrato §3).
- [X] T004 Ampliar `test/core/database/PdfReaderDatabaseSchemaTest.kt`: banco v2 populado (documento, velocidade custom, anotação, pasta favorita, tema) migrado para v3 sem perda; `pdf_music_configs` existe vazia; `user_version = 3`; `DELETE` em `pdf_documents` remove a linha musical (cascata); `requiredTablesForVersion(3)` inclui a tabela; `CHECK` rejeita BPM `10`.
- [X] T005 Alterar `main/core/database/PdfReaderDatabaseSchema.kt`: `SCHEMA_VERSION = 3`, `TABLE_PDF_MUSIC_CONFIGS`, `REQUIRED_PDF_MUSIC_CONFIGS_COLUMNS`, `V3_DDL_STATEMENTS` (data-model §4), `DDL_STATEMENTS`, ramo `oldVersion < 3` em `migrateSchema`, `requiredTablesForVersion`. Fazer T004 passar.
- [X] T006 Ampliar `test/core/engine/AutoScrollEngineTest.kt` e `test/core/model/ScrollConfigurationTest.kt`: `setComputedVelocity(0.5f) → 1.0`, `(5f) → 5.0`, `(900f) → 500.0`, preset `CUSTOM`, não altera `isScrolling`; `setVelocity(5f)` continua `10.0` e `stepVelocity` continua `[10, 500]`.
- [X] T007 Alterar `main/core/model/ScrollConfiguration.kt` (`MIN_COMPUTED_VELOCITY_PX_PER_SEC = 1.0f`, `init` aceita `[1, 500]`), `main/core/engine/AutoScrollEngine.kt` e `main/core/engine/DefaultAutoScrollEngine.kt` (`setComputedVelocity`). Fazer T006 passar.
- [X] T008 Alterar `main/core/backup/BackupModels.kt`: `CURRENT_BACKUP_SCHEMA_VERSION = 3`, `BackupPayload.musicConfigs = emptyList()`, `BackupSummary.musicConfigsCount = 0`, `toSummary()` preenchendo a contagem.
- [X] T009 Criar `main/ui/reader/ReaderMusicConfigState.kt` e alterar `main/ui/reader/ReaderViewState.kt` (`musicConfig`), `main/ui/reader/ReaderIntent.kt` (8 intents do contrato §6) e `main/ui/reader/ReaderSideEffect.kt` (`MusicConfigSaved`, `MusicConfigCleared`). Como `ReaderViewModel.onIntent` usa `when` exaustivo sobre `sealed interface` (Kotlin 2.4 exige exaustividade), adicionar em `main/ui/reader/ReaderViewModel.kt` apenas os 8 ramos novos como no-op (`-> Unit`); a Wave 2 não toca esse arquivo e a Wave 3 substitui os no-ops.
- [X] T010 Gate da Wave 1: `testDebugUnitTest` verde (342 + novos), `assembleDebug` verde; commit na branch da feature.

**Checkpoint**: Contratos publicados; Wave 2 pode iniciar em paralelo.

---

## Wave 2: Fatias Paralelas `[P]` (arquivos 100% disjuntos)

Cada fatia parte da branch da feature com a Wave 1, numa worktree filha própria (`madruga665/feat-bpm-scroll-config-2a|2b|2c`), e só altera os arquivos listados.

### Fatia 2A [P] — Motor Puro de Cálculo, Tap Tempo e Validação (US1, US2, US3)

**Arquivos (exclusivos)**:
- Novos: `main/core/music/ScrollableDistanceCalculator.kt`, `main/core/music/MusicScrollCalculator.kt`, `main/core/music/TapTempoCalculator.kt`, `main/core/music/MusicConfigValidator.kt`, `test/core/music/ScrollableDistanceCalculatorTest.kt`, `test/core/music/MusicScrollCalculatorTest.kt`, `test/core/music/TapTempoCalculatorTest.kt`, `test/core/music/MusicConfigValidatorTest.kt`

- [X] T011 [P] [US1] Escrever `ScrollableDistanceCalculatorTest`: soma de alturas `w / ratio.coerceIn(0.2, 5.0) + spacing`, ratio não finito → `0.75`, distância `max(0, content − h)`, viewport não medido → `0.0`, rotação (troca w/h) muda a distância (contrato §1).
- [X] T012 [P] [US1] Implementar `ScrollableDistanceCalculator`. T011 verde.
- [X] T013 [P] [US1] [US2] [US3] Escrever `MusicScrollCalculatorTest`: CA-02 (`180 s`, `26.67 ± 0.1`), CA-03 (`48`, `96 s`, `37.5`), CA-05 (`30.0`), CA-08 (`120 → 60 BPM` = metade), clamp `CLAMPED_MIN` (`100 px / 10800 s → 1.0`), `CLAMPED_MAX` (`100000 px / 5 s → 500.0`), distância `0` → `applied = null` + `NO_SCROLL_NEEDED`, modo `MANUAL` → `null`, compassos/página fracionário (`12.5 × 4 = 50.0`), novo `pageCount` após relink recalcula (CA-10).
- [X] T014 [P] [US1] [US2] [US3] Implementar `MusicScrollCalculator`. T013 verde.
- [X] T015 [P] [US1] Escrever `TapTempoCalculatorTest`: `0/500/1000/1500 → 120` (CA-04); 1 toque → `bpm null`; pausa `> 3000 ms` reinicia; exatamente `3000 ms` não reinicia; janela de 8 intervalos com 12 toques; clamp `60 ms → 300`, `2900 ms → 21`; relógio regressivo reinicia.
- [X] T016 [P] [US1] Implementar `TapTempoCalculator`. T015 verde.
- [X] T017 [P] [US3] Escrever `MusicConfigValidatorTest`: `REQUIRED`/`NOT_A_NUMBER`/`OUT_OF_RANGE` para cada campo (BPM `10`, `0` compassos, `0` compassos/página, `501` compassos/página, `00:04`, `180:01`, segundos `60`), vírgula decimal (`"12,5"`), valida só o modo selecionado, `toConfig` preserva parâmetros do outro modo e `createdAt` de `existing`.
- [X] T018 [P] [US3] Implementar `MusicConfigValidator`. T017 verde.
- [X] T019 [P] Gate da fatia 2A: `testDebugUnitTest` verde; commit na worktree 2A.

### Fatia 2B [P] — Persistência SQLite, Restaurar PDF e Backup `.db` (US4, US5)

**Arquivos (exclusivos)**:
- Novos: `main/core/storage/SqliteMusicConfigRepository.kt`, `main/core/backup/MusicConfigMergePolicy.kt`, `test/core/storage/SqliteMusicConfigRepositoryTest.kt`, `test/core/backup/MusicConfigMergePolicyTest.kt`
- Alterados: `main/core/storage/PdfDocumentStore.kt`, `main/core/storage/SqlitePdfDocumentStore.kt`, `main/core/storage/PdfReaderAppStorage.kt`, `main/core/backup/BackupMerger.kt`, `main/core/backup/SqliteBackupValidator.kt`, `main/core/backup/SqliteBackupRepository.kt`, `test/core/storage/SqlitePdfDocumentStoreTest.kt`, `test/core/backup/BackupMergerTest.kt`, `test/core/backup/SqliteBackupValidatorTest.kt`, `test/core/backup/SqliteBackupRepositoryTest.kt`

- [X] T020 [P] [US4] Escrever `SqliteMusicConfigRepositoryTest` (`JdbcSqliteDriver`): `upsert`/`get` round-trip (CA-07), `setActiveMode(MANUAL)` preserva parâmetros e atualiza `updatedAt` (CA-09), `setActiveMode(BPM)` sem parâmetros BPM → no-op, `delete` (Limpar), isolamento entre documentos A/B (RN-07), linha inválida inserida via SQL cru é ignorada na leitura.
- [X] T021 [P] [US4] Implementar `SqliteMusicConfigRepository` (contrato §3) e expor em `PdfReaderAppStorage.musicConfigRepository`. T020 verde.
- [X] T022 [P] [US5] Ampliar `SqlitePdfDocumentStoreTest`: `relinkDocument` com outro `pageCount` mantém a linha musical (CA-10); consolidação de conflito remove a do duplicado; `removeFromRecents(deleteIfUnavailable = true)` e `clearAllRecents` não deixam órfãos; `replaceDatabaseSnapshot(musicConfigs = ...)` substitui todas; `getAllMusicConfigsSnapshot`.
- [X] T023 [P] [US5] Alterar `PdfDocumentStore` (`getAllMusicConfigsSnapshot` default, parâmetro `musicConfigs = emptyList()` em `replaceDatabaseSnapshot`) e `SqlitePdfDocumentStore` (apagar `pdf_music_configs` antes de `pdf_documents`, reinserir após documentos filtrando IDs válidos; snapshot). T022 verde.
- [X] T024 [P] [US5] Escrever `MusicConfigMergePolicyTest`: só local, só incoming, ambos com incoming mais recente, ambos com local mais recente, empate → local, remapeamento transitivo, descarte de documento inexistente, sem duplicatas (RN-09).
- [X] T025 [P] [US5] Implementar `MusicConfigMergePolicy`. T024 verde.
- [X] T026 [P] [US5] Ampliar `BackupMergerTest` (REPLACE usa só incoming; MERGE delega à política com o `documentIdRemap` de documentos fundidos por URI) e alterar `BackupMerger`. Verde.
- [X] T027 [P] [US5] Ampliar `SqliteBackupValidatorTest`: backup v3 com configurações → lidas; v2 e v1 sem tabela → sucesso, `musicConfigs` vazio (CA-12); `user_version 4` → `UNSUPPORTED_SCHEMA_VERSION`; v3 sem a tabela → `INVALID_STRUCTURE`; linha fora de faixa descartada. Alterar `SqliteBackupValidator`. Verde.
- [X] T028 [P] [US5] Ampliar `SqliteBackupRepositoryTest`: exportar → alterar → restaurar Substituir volta ao backup; Mesclar incorpora configuração ausente ou mais recente sem duplicar (CA-11). Alterar `SqliteBackupRepository` (`captureLocalPayload` + `restoreBackup`). Verde.
- [X] T029 [P] Gate da fatia 2B: `testDebugUnitTest` verde; commit na worktree 2B.

### Fatia 2C [P] — UI Neo-Brutalism do Modal, Badge e Política de Layout (US1, US2, US3, US6)

**Arquivos (exclusivos)**:
- Novos: `main/core/music/MusicConfigFormatter.kt`, `main/ui/reader/PdfMusicConfigLayoutSpec.kt`, `main/ui/components/PdfMusicConfigSheet.kt`, `main/ui/components/MusicModeBadge.kt`, `test/core/music/MusicConfigFormatterTest.kt`, `test/ui/reader/PdfMusicConfigLayoutPolicyTest.kt`

- [X] T030 [P] [US1] Escrever `MusicConfigFormatterTest`: `180.0 → "03:00"`, `96.0 → "01:36"`, `10800.0 → "180:00"`, `225.4 → "03:45"`; `badgeText` BPM (`"120 BPM · 28 px/s"`), Duração (`"03:45 · 28 px/s"`), MANUAL/`null` → `null`.
- [X] T031 [P] [US1] Implementar `MusicConfigFormatter`. T030 verde.
- [X] T032 [P] [US6] Escrever `PdfMusicConfigLayoutPolicyTest` (padrão `SettingsLayoutPolicyTest`): `COMPACT` → largura total, padding 16 dp; `MEDIUM`/`EXPANDED` → largura máx. 560 dp, padding 24 dp; Tap Tempo com altura mínima 56 dp em todos.
- [X] T033 [P] [US6] Implementar `PdfMusicConfigLayoutSpec`. T032 verde.
- [X] T034 [P] [US1] [US2] [US3] [US6] Implementar `PdfMusicConfigSheet` (contrato §7) sobre `NeobrutalistDialog`/`NeobrutalistCard`/`NeobrutalistButton`: cabeçalho (nome, páginas, distância, modo ativo), seletor BPM/Duração, campos com `KeyboardType.Decimal/Number` e erro por campo, chips de fórmula de compasso, alternância Total/Por página, botão Tap Tempo, prévia (`MusicConfigFormatter`) e avisos (`NO_SCROLL_NEEDED`, `CLAMPED_MIN/MAX`), ações Salvar (desabilitado com erros), Reativar modo, Limpar configuração musical, Cancelar; `Column(Modifier.verticalScroll(rememberScrollState()).imePadding())`; cores exclusivamente de `MaterialTheme.colorScheme` (Claro e Escuro Catppuccin Mocha); test tags do contrato §7.
- [X] T035 [P] [US4] Implementar `MusicModeBadge` com `NeobrutalistBadge` e tag `music_mode_badge`.
- [X] T036 [P] Gate da fatia 2C: `testDebugUnitTest` e `assembleDebug` verdes; commit na worktree 2C.

**Checkpoint**: 3 branches filhas prontas para integração.

---

## Wave 3: Integração, Wiring Final e Quality Gate

### Fatia 3 — Integração (sequencial)

**Arquivos (exclusivos)**:
- Alterados: `main/ui/reader/ReaderViewModel.kt`, `main/ui/components/PdfDocumentViewport.kt`, `main/ui/components/AdaptiveReaderScaffold.kt`, `main/ui/components/SpeedSelectorControl.kt`, `main/ui/components/FloatingAutoScrollOverlay.kt`, `main/MainActivity.kt`, `app/src/androidTest/java/com/madruga665/pdfreader/ui/ReaderScreenTest.kt`, `specs/013-bpm-scroll-config/tasks.md`
- Novos: `test/ui/reader/ReaderMusicConfigViewModelTest.kt`

- [X] T037 Integrar as branches 2A, 2B e 2C na `madruga665/feat-bpm-scroll-config` (sem conflitos esperados: arquivos disjuntos); `testDebugUnitTest` verde.
- [X] T038 [US4] Escrever `ReaderMusicConfigViewModelTest` (fakes de `MusicConfigRepository` e `AutoScrollEngine`, `clock` controlado): abrir documento com BPM salvo aplica `setComputedVelocity` após `ViewportGeometryChanged` (CA-07); outro documento sem linha fica manual; `ViewportGeometryChanged` com nova altura recalcula sem pausar `isScrolling` (CA-08); `SetZoomScale` dispara recálculo; `UpdateMusicConfigDraft` atualiza prévia sem tocar no motor; `TapTempo` 4× a 500 ms → `bpmText "120"` (CA-04); `SaveMusicConfig` inválido bloqueia (CA-06); salvar aplica e persiste (CA-02/CA-05); `120 → 60 BPM` metade (CA-08); `SelectPreset(FAST)`, `SetSpeed`, `ResetDocumentSpeedToDefault` → `MANUAL` com parâmetros preservados e badge nulo (CA-09); `ReactivateMusicMode(BPM)` em 1 ação; `ClearMusicConfig` apaga e volta à velocidade salva/global; velocidade calculada nunca chama `setGlobalDefaultSpeed` (RN-07); `DismissMusicConfig` não altera página.
- [X] T039 [US4] Implementar no `ReaderViewModel`: dependência `musicConfigRepository: MusicConfigRepository? = null`; carga no `openDocument`; handlers do contrato §6; recálculo em geometria/zoom/pageCount; transição para `MANUAL` em `setSpeed`/`selectPreset`/`resetDocumentSpeedToDefault`. T038 verde e `ReaderViewModelTest`/`ReaderAnnotationViewModelTest` sem regressão.
- [X] T040 [US4] `PdfDocumentViewport`: novo parâmetro `onViewportGeometryChanged: (widthPx, heightPx, spacingPx) -> Unit = { _, _, _ -> }` emitido via `Modifier.onSizeChanged` no `Box` raiz e `8.dp.toPx()`; nenhuma mudança no loop de frames.
- [X] T041 [US1] [US4] [US6] `AdaptiveReaderScaffold`: `NeobrutalistIconButton` (`Icons.Default.MusicNote`, `contentDescription "Configurações do PDF"`, tag `pdf_music_config_button`) na `TopAppBar` em layouts compacto e expandido; hospedar `PdfMusicConfigSheet` com `PdfMusicConfigLayoutSpec.metricsFor(windowWidthSizeClass)`; repassar `onViewportGeometryChanged` → `ReaderIntent.ViewportGeometryChanged`.
- [X] T042 [US4] `SpeedSelectorControl` e `FloatingAutoScrollOverlay`: parâmetro opcional `musicBadgeText: String? = null` exibindo `MusicModeBadge` quando não nulo (texto via `MusicConfigFormatter.badgeText`).
- [X] T043 `MainActivity`: injetar `PdfReaderAppStorage.musicConfigRepository` na factory do `ReaderViewModel`; confirmar que `onKeyDown` `+`/`-` continua usando `ReaderIntent.SetSpeed` (sai do modo musical sem código extra).
- [X] T044 [US6] Ampliar `ReaderScreenTest` (androidTest): botão visível e abre o modal (CA-01); modal rola com campos focados; badge aparece com modo ativo e some após preset Fast (CA-09).
- [X] T045 Quality Gate: `./gradlew testDebugUnitTest`, `./gradlew assembleDebug`, `./gradlew compileDebugAndroidTestKotlin`, `./gradlew lintDebug` (JDK 21) verdes; registrar contagens.
- [X] T046 Validação manual do `quickstart.md` §3 (CA-01..CA-13) e fechamento deste `tasks.md` (todas as caixas marcadas). Smoke físico e visual aprovado no tablet `SM_X510`: 18 capturas de tela inspecionadas, migração real v2→v3, 0 crashes/erros no logcat, `pdf_reader.db` restaurado byte a byte com SHA-256 idêntico e 0 defeitos.

---

## Dependencies & Execution Order

```
Wave 1 (T001–T010) ──▶ ┬─ 2A (T011–T019) ─┐
                       ├─ 2B (T020–T029) ─┼─▶ Wave 3 (T037–T046)
                       └─ 2C (T030–T036) ─┘
```

- Dentro de cada fatia: teste → implementação (TDD).
- 2A, 2B e 2C não dependem entre si: 2B não usa calculadoras; 2C usa apenas modelos da Wave 1 e o próprio formatter.

## File Ownership Matrix (verificação de sobreposição)

| Arquivo | W1 | 2A | 2B | 2C | W3 |
|---------|----|----|----|----|----|
| `core/music/MusicScrollModels.kt` | ✎ | | | | |
| `core/music/MusicConfigRepository.kt` | ✎ | | | | |
| `core/music/ScrollableDistanceCalculator.kt` | | ✎ | | | |
| `core/music/MusicScrollCalculator.kt` | | ✎ | | | |
| `core/music/TapTempoCalculator.kt` | | ✎ | | | |
| `core/music/MusicConfigValidator.kt` | | ✎ | | | |
| `core/music/MusicConfigFormatter.kt` | | | | ✎ | |
| `core/database/PdfReaderDatabaseSchema.kt` | ✎ | | | | |
| `core/model/ScrollConfiguration.kt` | ✎ | | | | |
| `core/engine/AutoScrollEngine.kt` | ✎ | | | | |
| `core/engine/DefaultAutoScrollEngine.kt` | ✎ | | | | |
| `core/backup/BackupModels.kt` | ✎ | | | | |
| `core/backup/MusicConfigMergePolicy.kt` | | | ✎ | | |
| `core/backup/BackupMerger.kt` | | | ✎ | | |
| `core/backup/SqliteBackupValidator.kt` | | | ✎ | | |
| `core/backup/SqliteBackupRepository.kt` | | | ✎ | | |
| `core/storage/SqliteMusicConfigRepository.kt` | | | ✎ | | |
| `core/storage/PdfDocumentStore.kt` | | | ✎ | | |
| `core/storage/SqlitePdfDocumentStore.kt` | | | ✎ | | |
| `core/storage/PdfReaderAppStorage.kt` | | | ✎ | | |
| `ui/reader/ReaderMusicConfigState.kt` | ✎ | | | | |
| `ui/reader/ReaderIntent.kt` | ✎ | | | | |
| `ui/reader/ReaderViewState.kt` | ✎ | | | | |
| `ui/reader/ReaderSideEffect.kt` | ✎ | | | | |
| `ui/reader/PdfMusicConfigLayoutSpec.kt` | | | | ✎ | |
| `ui/components/PdfMusicConfigSheet.kt` | | | | ✎ | |
| `ui/components/MusicModeBadge.kt` | | | | ✎ | |
| `ui/reader/ReaderViewModel.kt` | ✎ (só ramos no-op) | | | | ✎ |
| `ui/components/PdfDocumentViewport.kt` | | | | | ✎ |
| `ui/components/AdaptiveReaderScaffold.kt` | | | | | ✎ |
| `ui/components/SpeedSelectorControl.kt` | | | | | ✎ |
| `ui/components/FloatingAutoScrollOverlay.kt` | | | | | ✎ |
| `MainActivity.kt` | | | | | ✎ |
| testes `core/music/PdfMusicConfigTest`, `core/database/PdfReaderDatabaseSchemaTest`, `core/engine/AutoScrollEngineTest`, `core/model/ScrollConfigurationTest` | ✎ | | | | |
| testes `core/music/{ScrollableDistance,MusicScroll,TapTempo}CalculatorTest`, `MusicConfigValidatorTest` | | ✎ | | | |
| testes `core/storage/SqliteMusicConfigRepositoryTest`, `SqlitePdfDocumentStoreTest`, `core/backup/{MusicConfigMergePolicy,BackupMerger,SqliteBackupValidator,SqliteBackupRepository}Test` | | | ✎ | | |
| testes `core/music/MusicConfigFormatterTest`, `ui/reader/PdfMusicConfigLayoutPolicyTest` | | | | ✎ | |
| testes `ui/reader/ReaderMusicConfigViewModelTest`, androidTest `ReaderScreenTest` | | | | | ✎ |

**Sobreposições intra-onda: 0** (Wave 2: nenhum arquivo aparece em mais de uma coluna 2A/2B/2C). `ReaderViewModel.kt` aparece em W1 e W3, ondas distintas e sequenciais.

## Requirement Coverage

| Requisito | Tarefas |
|-----------|---------|
| RN-01 | T013, T014 |
| RN-02 | T011–T014, T040 |
| RN-03 | T001, T002, T006, T007, T013, T017, T018 |
| RN-04 | T015, T016, T038 |
| RN-05 | T038–T040 |
| RN-06 | T020, T021, T038, T039 |
| RN-07 | T020, T038 |
| RN-08 | T004, T005, T022, T023 |
| RN-09 | T024–T028 |
| RF-01 | T041, T044 |
| RF-02 | T030, T034 |
| RF-03 | T013, T014, T034 |
| RF-04 | T015, T016, T034, T038 |
| RF-05 | T013, T014, T034 |
| RF-06 | T017, T018, T034 |
| RF-07 | T020, T021, T038, T039 |
| RF-08 | T038–T040 |
| RF-09 | T035, T038, T039, T042 |
| RF-10 | T004, T005, T022, T023 |
| RF-11 | T024–T028 |
| RNF-01 | T011–T018, T024, T025 |
| RNF-02 | T021, T039, T040 |
| RNF-03 | T034, T035, T041 |
| RNF-04 | T032–T034, T044 |
| RNF-05 | todas (nenhuma dependência de rede adicionada) |
| RNF-06 | T010, T019, T029, T036, T045 |
| CA-01 | T041, T044, T046 |
| CA-02 | T013, T038 |
| CA-03 | T013 |
| CA-04 | T015, T038 |
| CA-05 | T013, T038 |
| CA-06 | T011, T013, T017, T038 |
| CA-07 | T020, T038 |
| CA-08 | T011, T013, T038 |
| CA-09 | T020, T038, T044 |
| CA-10 | T004, T013, T022 |
| CA-11 | T026, T028 |
| CA-12 | T027 |
| CA-13 | T034, T045, T046 |
