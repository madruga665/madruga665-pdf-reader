# Research: Configuração de Rolagem por BPM por PDF

**Feature**: `013-bpm-scroll-config` | **Date**: 2026-12-21

Cada decisão registra o que foi escolhido, por quê e as alternativas descartadas, com base no código real do repositório.

---

## R-01 — Baseline de build

- **Decisão**: JDK 21 em `/home/madruga665/.jdks/jbrsdk_jcef-21.0.11` (o `JAVA_HOME` padrão do host aponta para OpenJDK 27, não suportado pelo AGP atual).
- **Resultado**: `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --rerun-tasks` → `BUILD SUCCESSFUL`, **33 suítes, 342 testes, 0 falhas, 0 erros, 0 ignorados**.

## R-02 — Armazenamento: tabela dedicada vs colunas em `pdf_documents`

- **Decisão**: tabela `pdf_music_configs` com `document_id` PK/FK `ON DELETE CASCADE`, `SCHEMA_VERSION 2 → 3`.
- **Por quê**: `pdf_documents` é lido por `DOCUMENT_COLUMNS`, `insertDocumentRow`, `toPdfDocumentRecord`, `SqliteBackupValidator.readDocuments` e `REQUIRED_PDF_DOCUMENTS_COLUMNS`; adicionar colunas obrigaria mexer em todos esses pontos e no modelo `PdfDocumentRecord` (com `require` de faixas). A tabela dedicada segue o padrão de `pdf_annotations` (v2): migração aditiva (`CREATE TABLE IF NOT EXISTS`), cascata já habilitada (`setForeignKeyConstraintsEnabled(true)` em `AndroidSqliteOpenHelperDriver.onConfigure` e `PRAGMA foreign_keys = ON` no `JdbcSqliteDriver` de teste), e ausência de linha = `MANUAL` dá retrocompatibilidade gratuita.
- **Alternativas**: colunas em `pdf_documents` (descartada pelo impacto acima); JSON em `app_settings` (descartada: sem cascata, mesclagem por documento difícil).

## R-03 — Distância rolável real

- **Decisão**: função pura `ScrollableDistanceCalculator.compute(ScrollGeometry)` que espelha o layout real:
  - `pageHeight_i = viewportWidthPx / aspectRatio_i.coerceIn(0.2, 5.0)` (igual a `PdfPageItem`: `fillMaxWidth().aspectRatio(safeRatio)`);
  - `content = Σ (pageHeight_i + pageSpacingPx)` (cada item tem `Spacer(8.dp)`);
  - `distance = max(0.0, content − viewportHeightPx)`.
- **Medição**: `PdfDocumentViewport` reporta `viewportWidthPx`/`viewportHeightPx` via `Modifier.onSizeChanged` no `Box` raiz e `pageSpacingPx = 8.dp.toPx()` via `LocalDensity`, emitindo `ReaderIntent.ViewportGeometryChanged`.
- **Zoom**: o zoom é `graphicsLayer(scaleX = zoom, scaleY = zoom)` sobre o `LazyColumn`; `dispatchRawDelta` e o limite de rolagem do `LazyListState` operam em unidades de layout (pré-escala). Logo, a distância nessa unidade é invariante ao zoom e a velocidade calculada preserva exatamente a duração configurada. O VM ainda recalcula em `SetZoomScale` (RN-05) — operação idempotente e barata.
- **Alternativas**: somar `layoutInfo.visibleItemsInfo` (descartada: `LazyColumn` só conhece itens visíveis); multiplicar pelo zoom (descartada: misturaria unidade visual com a unidade do motor, quebrando a sincronia).

## R-04 — Faixa de velocidade do motor

- **Decisão**: `AutoScrollEngine.setComputedVelocity(pixelsPerSec)` com clamp `[1.0, 500.0]`, `activePreset = CUSTOM`; `ScrollConfiguration.init` aceita `[MIN_COMPUTED_VELOCITY_PX_PER_SEC = 1.0, 500.0]`. `setVelocity`, `setPreset` e `stepVelocity` seguem com `[10, 500]`.
- **Por quê**: RN-03 exige piso `1.0 px/s` só no modo musical sem regressão no manual (`AutoScrollEngineTest.velocityClampsStrictlyWithinBounds_10_to_500` continua válido).

## R-05 — Recálculo sem pausa nem salto

- **Decisão**: o loop `withFrameNanos` em `PdfDocumentViewport` lê `autoScrollEngine.onFrame(delta)` a cada frame; trocar a velocidade via `StateFlow` afeta o próximo frame sem reiniciar o `LaunchedEffect` (chaves `isAutoScrolling, listState` inalteradas). Nenhum `scrollToItem` é chamado. Isso satisfaz RN-05.

## R-06 — Tap Tempo

- **Decisão**: `TapTempoCalculator` puro e imutável: `tap(state, nowMillis): TapTempoState`. Mantém no máximo 9 instantes (8 intervalos). Se `now − último > 3000` (ou `now < último`, relógio não monotônico), reinicia com `[now]`. `bpm = (60000.0 / média).roundToInt().coerceIn(20, 300)`; `null` com menos de 2 toques.
- **Relógio**: o VM usa o `clock` já injetado no construtor (testes determinísticos).

## R-07 — Validação

- **Decisão**: `MusicConfigValidator.validate(draft): Map<MusicConfigField, MusicConfigError>` puro sobre o rascunho textual (strings do formulário) → valida somente os campos do modo selecionado; aceita vírgula ou ponto decimal. Rascunho válido produz `PdfMusicConfig`.

## R-08 — Mesclagem no backup

- **Decisão**: `BackupPayload.musicConfigs: List<PdfMusicConfig> = emptyList()`; `BackupMerger` remapeia `documentId` com o mesmo `documentIdRemap` usado por anotações, filtra por `validDocumentIds` e delega a `MusicConfigMergePolicy.merge(local, incoming)` (pura): único lado → mantém; ambos → maior `updatedAt`; empate → local. `REPLACE` → apenas `incoming` (remapeado/filtrado).
- **Persistência**: `PdfDocumentStore.replaceDatabaseSnapshot(..., musicConfigs = emptyList())` apaga `pdf_music_configs` antes de `pdf_documents` e reinsere as configurações após os documentos na mesma transação.
- **Validador**: aceita `user_version ∈ [1, 3]`; `requiredTablesForVersion(3)` inclui a tabela nova; lê configurações só se `user_version >= 3`, descartando linhas inválidas (fora de faixa) em vez de falhar o backup inteiro.

## R-09 — UI e responsividade

- **Decisão**: `PdfMusicConfigSheet` composto com `NeobrutalistDialog` (já usado em `BackupDialogs`) + `Column(Modifier.verticalScroll().imePadding())`. Política pura `PdfMusicConfigLayoutSpec.metricsFor(WindowWidthSizeClass)` (padrão de `SettingsLayoutSpec`): compacto → largura total, padding 16 dp; médio/expandido → largura máx. 560 dp, padding 24 dp. Badge `MusicModeBadge` usa `NeobrutalistBadge`. Botão no `TopAppBar` usa `NeobrutalistIconButton` (ícone `Icons.Default.MusicNote`; `material-icons-extended` já é dependência em `app/build.gradle.kts`), com `contentDescription = "Configurações do PDF"`.

## R-10 — Transição para Manual

- **Decisão**: centralizada em `ReaderViewModel.setSpeed`, `selectPreset` e `resetDocumentSpeedToDefault`: se `musicConfig.activeMode != MANUAL`, chama `musicConfigRepository.setActiveMode(id, MANUAL, clock())` em `viewModelScope` (driver em IO). Teclado (`MainActivity.onKeyDown` → `SetSpeed`) herda o comportamento sem alteração.
