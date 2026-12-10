---

description: "Wave-ordered, parallelizable TDD task list for Desenhar e Anotar no PDF com Caneta (S Pen e Outras)"
---

# Tasks: Desenhar e Anotar no PDF com Caneta (S Pen e Outras)

**Input**: Design documents from `/specs/011-pdf-stylus-annotations/`  
**Prerequisites**: `plan.md`, `spec.md`, `research.md`, `data-model.md`, `contracts/annotations-contract.md`, `quickstart.md`

**Tests**: Obrigatórios pela Constituição do projeto (Princípio III — TDD) e por `RNF-07` / `CA-15`. Testes unitários JVM devem ser escritos e validados antes/junto a cada implementação utilizando `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --stacktrace`.

**Organization**: Tarefas estruturadas em **4 Ondas de Dependência (Waves)** desenhadas explicitamente para execução paralela em múltiplos workers/worktrees simultâneos, garantindo **propriedade estritamente disjunta de arquivos por fatia dentro da mesma onda** (zero conflitos de merge intra-onda) e rastreabilidade direta para as User Stories (`US1`–`US5`).

## Format: `[ID] [P?] [Story?] Description`

- **[P]**: Pode executar em paralelo com outras fatias/tarefas da mesma onda (arquivos distintos, sem dependência de tarefa incompleta)
- **[Story]**: História de usuário correspondente (`[US1]`–`[US5]`; omitido em Wave 1 fundacional e Wave 4 de integração/fechamento)
- Todos os caminhos são relativos à raiz do repositório (`app/src/...`)

---

## Wave 1: Contratos Compartilhados, Modelos e Matemática Pura (Setup & Foundational)

**Purpose**: Estabelecer os modelos imutáveis de domínio, serialização JSON de payload, matemática pura de normalização/pressão/geometria e interfaces compartilhadas que desbloqueiam integralmente as 3 fatias paralelas da Wave 2.

**⚠️ CRITICAL**: Concluir e integrar a Wave 1 antes de disparar as worktrees paralelas da Wave 2.

### Fatia 1A — Modelos de Domínio, Codec, Matemática Pura e Contratos

- [X] T001 Confirmar baseline verde no ambiente local executando `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --stacktrace` (referência: 18 suites, 128 testes, 0 falhas)
- [X] T002 Escrever testes unitários TDD cobrindo clamping estrito de `NormalizedPoint` (`x, y in [0.0f, 1.0f]`, `pressure in [0.0f, 1.0f]` ou `null`), validação de `PdfAnnotation` (`pageIndex >= 0`, `strokeWidthRatio in (0.0f, 0.15f]`, `opacity in (0.0f, 1.0f]`, `HIGHLIGHTER` com `opacity = 0.35f`, `Stroke.points.size >= 1`, `TextNote.text.isNotBlank()`, `fontSizeRatio in [0.014f, 0.080f]`, `maxWidthRatio in [0.15f, 0.95f]`), paleta de 8 cores (`AnnotationPalette`), `AnnotationToolPreferences` e round-trip/erros de `AnnotationPayloadCodec` em `app/src/test/java/com/madruga665/pdfreader/core/annotations/AnnotationModelsAndCodecTest.kt`
- [X] T003 Implementar modelos imutáveis (`AnnotationTool`, `StrokeKind`, `ShapeKind`, `NormalizedPoint`, `PdfAnnotation.Stroke`, `PdfAnnotation.Shape`, `PdfAnnotation.TextNote`, `AnnotationPalette`, `ToolStylePreference`, `AnnotationToolPreferences`, `AnnotationCommand`, `AnnotatedPdfExportRequest`, `ExportAnnotatedPdfResult`) em `app/src/main/java/com/madruga665/pdfreader/core/annotations/AnnotationModels.kt` e serialização/desserialização JSON em `app/src/main/java/com/madruga665/pdfreader/core/annotations/AnnotationPayloadCodec.kt`
- [X] T004 Escrever testes unitários TDD cobrindo normalização/desnormalização `[0.0f, 1.0f]` com clamping fora da página (`RN-06`, `RN-07`), consistência entre zoom `0.5x..4.0x` e dimensões de exportação (`pageWidthPx`/`pageWidthPt`), suavização EMA (`alpha = 0.35f`) e mapeamento de pressão `[0.45f, 1.65f]` (`0.45f + 1.20f * smoothedP.pow(0.85f)`) com fallback uniforme `1.0f` quando sem pressão/dedo (`RF-06`), e geometria de Linha, Seta (asas da ponta), Retângulo, Elipse e caixa envolvente de Texto em `app/src/test/java/com/madruga665/pdfreader/core/annotations/AnnotationMathAndPressureTest.kt`
- [X] T005 Implementar `app/src/main/java/com/madruga665/pdfreader/core/annotations/AnnotationCoordinateMapper.kt`, `app/src/main/java/com/madruga665/pdfreader/core/annotations/PressureStrokeCalculator.kt` e `app/src/main/java/com/madruga665/pdfreader/core/annotations/AnnotationGeometry.kt`
- [X] T006 Definir os contratos compartilhados `AnnotationRepository` em `app/src/main/java/com/madruga665/pdfreader/core/annotations/AnnotationRepository.kt` e `AnnotatedPdfExporter` em `app/src/main/java/com/madruga665/pdfreader/core/annotations/AnnotatedPdfExporter.kt` conforme `contracts/annotations-contract.md`

**Checkpoint Wave 1**: Executar `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.core.annotations.*" --stacktrace`. Wave 2 (Fatias 2A, 2B, 2C) desbloqueada em paralelo.

---

## Wave 2: 3 Frentes Paralelas Disjuntas `[P]` (Motor Interativo + SQLite/Backup + Exportador PDF)

**Purpose**: Implementar simultaneamente em 3 worktrees isoladas (sem nenhum arquivo em comum): (2A) motor puro interativo de borracha/Undo/stylus, (2B) esquema SQLite v2 + persistência + relink + backup `.db`, e (2C) motor offline de exportação `.pdf` anotada.

### Fatia 2A `[P]` — Motor Puro Interativo (Hit-Testing Borracha, Undo/Redo, Política Stylus/Palma/Hover)

**Dependência**: Wave 1  
**Escopo de User Stories**: `US1`, `US2`, `US3`

- [X] T007 [P] [US2] Escrever testes unitários TDD para `AnnotationHitTester` cobrindo toque e varredura rápida por segmento sobre `PEN`, `HIGHLIGHTER`, `LINE`, `ARROW` (haste e asas), `RECTANGLE` (4 arestas), `ELLIPSE` (perímetro e caso degenerado) e `TEXT` (bounding box) respeitando `pageAspectRatio` e sem atingir elementos distantes (`RN-08`, `RF-08`, `CA-06`) em `app/src/test/java/com/madruga665/pdfreader/core/annotations/AnnotationHitTesterTest.kt`
- [X] T008 [P] [US2] Implementar `AnnotationHitTester` (hit-testing por elemento completo com tolerância circular normalizada `max(0.025f, strokeWidthRatio * 1.5f)` ajustada por `pageAspectRatio`) em `app/src/main/java/com/madruga665/pdfreader/core/annotations/AnnotationHitTester.kt`
- [X] T009 [P] [US3] Escrever testes unitários TDD para `AnnotationHistoryManager` cobrindo `Add`, `Remove` em lote (borracha multi-hit e Limpar página), `Update` (edição/movimentação de texto), limpeza do Redo ao registrar nova ação, limite máximo de `100` comandos (descarte FIFO), flags `canUndo`/`canRedo` e `clear()` ao trocar documento (`RF-13`, `RF-14`, `RN-13`, `CA-09`) em `app/src/test/java/com/madruga665/pdfreader/core/annotations/AnnotationHistoryManagerTest.kt`
- [X] T010 [P] [US3] Implementar `AnnotationHistoryManager` em `app/src/main/java/com/madruga665/pdfreader/core/annotations/AnnotationHistoryManager.kt`
- [X] T011 [P] [US1] Escrever testes unitários TDD para `StylusInputPolicy` cobrindo desenho imediato com stylus mesmo barra recolhida (`RN-02`), dedo navegando quando `isFingerDrawingEnabled = false` (`RN-01`), rejeição de palma durante traço stylus + cooldown `150ms` (`RN-03`), modo "Desenhar com dedo" com 1 dedo desenhando e 2+ dedos navegando (`RN-04`), botão lateral S Pen / `InputPointerType.ERASER` acionando `TemporaryEraser` sem alterar `selectedTool` (`RN-08`, `RF-09`) e indicador de hover em modo desenho vs. borracha (`RF-18`) em `app/src/test/java/com/madruga665/pdfreader/core/annotations/StylusInputPolicyTest.kt`
- [X] T012 [P] [US1] Implementar `StylusInputPolicy` (`InputPointerType`, `StylusInputSnapshot`, `PointerRoutingDecision`, `PALM_COOLDOWN_MS = 150L`) em `app/src/main/java/com/madruga665/pdfreader/core/annotations/StylusInputPolicy.kt`

**Verificação Fatia 2A**: `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.core.annotations.AnnotationHitTesterTest" --tests "com.madruga665.pdfreader.core.annotations.AnnotationHistoryManagerTest" --tests "com.madruga665.pdfreader.core.annotations.StylusInputPolicyTest" --stacktrace`

---

### Fatia 2B `[P]` — Persistência SQLite v2, Migração, "Restaurar PDF" e Backup `.db` (Substituir, Mesclar e Prévia)

**Dependência**: Wave 1  
**Escopo de User Stories**: `US4`

- [X] T013 [P] [US4] Estender testes TDD de esquema em `app/src/test/java/com/madruga665/pdfreader/core/database/PdfReaderDatabaseSchemaTest.kt` cobrindo `SCHEMA_VERSION = 2`, criação da tabela `pdf_annotations` com índices `idx_pdf_annotations_doc_page` e `idx_pdf_annotations_doc`, CHECK constraints (`page_index >= 0`, `annotation_type IN (...)`, `stroke_width_ratio in (0.0, 0.15]`, `opacity in (0.0, 1.0]`, `z_order >= 0`), migração não destrutiva `v1 -> v2` preservando 100% dos registros pré-existentes e `ON DELETE CASCADE` ao excluir linha de `pdf_documents` (`RN-10`, `CA-11`)
- [X] T014 [P] [US4] Evoluir `app/src/main/java/com/madruga665/pdfreader/core/database/PdfReaderDatabaseSchema.kt` para `SCHEMA_VERSION = 2` (`TABLE_PDF_ANNOTATIONS`, `REQUIRED_PDF_ANNOTATIONS_COLUMNS`, `SETTING_ANNOTATION_TOOL_PREFS = "annotation_tool_prefs"`, DDL + índices + `migrateSchema(connection, oldVersion, newVersion)`) e atualizar `onUpgrade` em `app/src/main/java/com/madruga665/pdfreader/core/database/AndroidSqliteOpenHelperDriver.kt`
- [X] T015 [P] [US4] Criar testes unitários TDD em `app/src/test/java/com/madruga665/pdfreader/core/storage/SqliteAnnotationRepositoryTest.kt` (usando `JdbcSqliteDriver`) validando `upsertAnnotation`, `upsertAnnotations`, `observeAnnotationsForDocument`, ordenação `(z_order ASC, created_at ASC)`, `deleteAnnotations`, `deletePageAnnotations` preservando outras páginas, sobrevivência integral das anotações em `relinkDocument` (incluindo substituto com menos páginas e consolidação de conflito), remoção em cascata e persistência/leitura de `AnnotationToolPreferences` (`RF-12`, `RF-15`, `RF-16`, `RN-10`, `CA-10`, `CA-11`)
- [X] T016 [P] [US4] Implementar `app/src/main/java/com/madruga665/pdfreader/core/storage/SqliteAnnotationRepository.kt` e estender `getAllAnnotationsSnapshot()` + parâmetro `annotations: List<PdfAnnotation> = emptyList()` em `replaceDatabaseSnapshot` (inserção transacional atômica filtrando órfãs) em `app/src/main/java/com/madruga665/pdfreader/core/storage/PdfDocumentStore.kt` e `app/src/main/java/com/madruga665/pdfreader/core/storage/SqlitePdfDocumentStore.kt`
- [X] T017 [P] [US4] Estender testes TDD de backup em `app/src/test/java/com/madruga665/pdfreader/core/backup/BackupMergerTest.kt`, `app/src/test/java/com/madruga665/pdfreader/core/backup/SqliteBackupValidatorTest.kt` e `app/src/test/java/com/madruga665/pdfreader/core/backup/SqliteBackupRepositoryTest.kt` cobrindo: validação de backup v1 legado (`annotationsCount == 0`) e v2 com `pdf_annotations`, rejeição de v2 sem tabela/colunas de anotações, modo `REPLACE` substituindo anotações, modo `MERGE` deduplicando por `annotation.id` (maior `updatedAt`, desempate local) e remapeando `document_id` em colisão de `document_uri`, e round-trip completo de exportação/importação `.db` (`RN-11`, `RF-16`, `CA-12`)
- [X] T018 [P] [US4] Integrar anotações em `app/src/main/java/com/madruga665/pdfreader/core/backup/BackupModels.kt` (`CURRENT_BACKUP_SCHEMA_VERSION = 2`, `annotations`, `annotationsCount`), `app/src/main/java/com/madruga665/pdfreader/core/backup/BackupMerger.kt` (remap `documentId` em `MERGE` + dedup), `app/src/main/java/com/madruga665/pdfreader/core/backup/SqliteBackupValidator.kt` (v1 compat + v2 `pdf_annotations`), `app/src/main/java/com/madruga665/pdfreader/core/backup/SqliteBackupRepository.kt` (export/restore transacional com anotações) e atualizar textos/linha `"Anotações salvas"` em `app/src/main/java/com/madruga665/pdfreader/ui/components/BackupDialogs.kt`

**Verificação Fatia 2B**: `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.core.database.*" --tests "com.madruga665.pdfreader.core.storage.*" --tests "com.madruga665.pdfreader.core.backup.*" --stacktrace`

---

### Fatia 2C `[P]` — Motor Offline de Exportação de Cópia `.pdf` Anotada (`Dispatchers.IO` + `PdfDocument` + SAF)

**Dependência**: Wave 1  
**Escopo de User Stories**: `US5`

- [X] T019 [P] [US5] Criar testes unitários TDD em `app/src/test/java/com/madruga665/pdfreader/core/annotations/AnnotatedPdfExportPolicyTest.kt` validando detecção de documento sem anotações (`RN-12`, `CA-14`), geração de nome sugerido `*-anotado.pdf`, filtragem segura de índices `pageIndex !in 0 until pageCount` (`RN-10`), cálculo de dimensões de renderização com teto anti-OOM (`2480px` no maior lado) e validação de cabeçalho `%PDF-`
- [X] T020 [P] [US5] Implementar regras puras de exportação em `app/src/main/java/com/madruga665/pdfreader/core/annotations/AnnotatedPdfExportPolicy.kt`
- [X] T021 [P] [US5] Implementar renderizador vetorial `app/src/main/java/com/madruga665/pdfreader/core/annotations/AndroidCanvasAnnotationRenderer.kt` desenhando `PEN` (segmentos proporcionais à pressão com `Paint.Cap.ROUND`), `HIGHLIGHTER` (translúcido `SRC_OVER` alfa `0.35f` preservando legibilidade `RN-14`), `LINE`, `ARROW` (haste + asas via `AnnotationGeometry`), `RECTANGLE`, `ELLIPSE` e `TEXT` (multilinha com `StaticLayout` em `pageWidthPt`) sobre `android.graphics.Canvas`
- [X] T022 [P] [US5] Criar testes unitários TDD em `app/src/test/java/com/madruga665/pdfreader/core/annotations/AndroidAnnotatedPdfExporterTest.kt` (usando colaborador injetável de renderização/staging e gateway fake) cobrindo geração bem-sucedida com progresso `0f..1f`, rejeição se staging inválido/vazio, limpeza obrigatória de arquivo temporário em sucesso e em falha, preservação read-only da fonte e tratamento seguro de erro SAF/IO sem crash (`RN-09`, `RNF-06`, `CA-13`, `CA-14`)
- [X] T023 [P] [US5] Implementar `app/src/main/java/com/madruga665/pdfreader/core/annotations/AndroidAnnotatedPdfExporter.kt` (`PdfRenderer` modo `"r"` + `android.graphics.pdf.PdfDocument` + reciclagem imediata de bitmap por página + staging em `cacheDir` validado `%PDF-` + transferência SAF via `BackupFileGateway.writeFileToUri` em `Dispatchers.IO` com cancelamento cooperativo)

**Verificação Fatia 2C**: `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.core.annotations.AnnotatedPdfExportPolicyTest" --tests "com.madruga665.pdfreader.core.annotations.AndroidAnnotatedPdfExporterTest" --stacktrace`

**Checkpoint Wave 2**: Integrar Fatias 2A, 2B e 2C e confirmar suíte JVM verde. Wave 3 (Fatias 3A e 3B) desbloqueada em paralelo.

---

## Wave 3: 2 Frentes Paralelas Disjuntas `[P]` (MVI do Leitor + Componentes Compose Standalone)

**Purpose**: Implementar em paralelo: (3A) estado MVI e handlers completos no `ReaderViewModel`, e (3B) todos os novos componentes Compose independentes (`AnnotationPageOverlay`, `AnnotationToolbar`, `AnnotationDialogs`) recebendo parâmetros puros e callbacks (sem dependência direta de `ReaderViewState`/`ReaderIntent`).

### Fatia 3A `[P]` — Camada MVI de Anotações no Leitor (`ui/reader/`)

**Dependência**: Wave 2  
**Escopo de User Stories**: `US1`, `US2`, `US3`, `US5`

- [X] T024 [P] [US1] Criar suíte TDD abrangente em `app/src/test/java/com/madruga665/pdfreader/ui/reader/ReaderAnnotationViewModelTest.kt` cobrindo: carregamento de anotações e preferências ao abrir documento + reset obrigatório de `isFingerDrawingEnabled = false` (`RN-04`, `CA-03`), pausa imediata de `autoScrollEngine` em `AnnotationInteractionStarted` (`RN-05`, `CA-04`), persistência automática de cor/espessura/fonte por ferramenta (`RF-12`), commit de `Stroke`/`Shape`/`TextNote` com rejeição de texto vazio (`CA-05`, `CA-07`, `CA-08`), edição e movimentação de `TextNote`, `EraseAnnotationsAt` + `FinishEraseGesture` gerando 1 comando Undo atômico (`CA-06`), `Undo`/`Redo` sincronizando SQLite e flags `canUndo`/`canRedo` (`CA-09`), confirmação de `ClearCurrentPage` limpando apenas a página atual com reversão via Undo (`RN-13`, `CA-09`), e `RequestExportAnnotatedPdf` / `ExportAnnotatedPdfToUri` (aviso sem anotações, `LaunchAnnotatedPdfExportPicker`, progresso, sucesso e erro seguro `CA-13`, `CA-14`)
- [X] T025 [P] [US2] Criar `app/src/main/java/com/madruga665/pdfreader/ui/reader/ReaderAnnotationState.kt` (`ReaderAnnotationState`, `TextNoteDraft`) e estender `app/src/main/java/com/madruga665/pdfreader/ui/reader/ReaderViewState.kt`, `app/src/main/java/com/madruga665/pdfreader/ui/reader/ReaderIntent.kt` e `app/src/main/java/com/madruga665/pdfreader/ui/reader/ReaderSideEffect.kt` conforme `contracts/annotations-contract.md`
- [X] T026 [P] [US3] Integrar `AnnotationRepository? = null` e `AnnotatedPdfExporter? = null` (defaults preservando testes existentes), `AnnotationHistoryManager` e `AnnotationHitTester` em `app/src/main/java/com/madruga665/pdfreader/ui/reader/ReaderViewModel.kt`, mantendo 100% verdes os testes existentes em `app/src/test/java/com/madruga665/pdfreader/ui/reader/ReaderViewModelTest.kt`

**Verificação Fatia 3A**: `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.ui.reader.*" --stacktrace`

---

### Fatia 3B `[P]` — Componentes Compose Standalone (Overlay de Página, Barra Neo-Brutalism e Diálogos)

**Dependência**: Wave 2  
**Escopo de User Stories**: `US1`, `US2`, `US3`, `US5`

- [X] T027 [P] [US2] Criar testes unitários TDD de política de apresentação em `app/src/test/java/com/madruga665/pdfreader/ui/components/AnnotationToolbarStatePolicyTest.kt` validando visibilidade de controles de espessura vs. tamanho de fonte por ferramenta, rótulos de acessibilidade, seleção da paleta e destaque visual dos modos ativos (`RF-03`, `RF-12`, `RNF-05`)
- [X] T028 [P] [US1] Implementar `app/src/main/java/com/madruga665/pdfreader/ui/components/AnnotationPageOverlay.kt` (Compose `Canvas` com `Modifier.clipToBounds()`, renderização de traços com segmentos de pressão, marca-texto com `alpha = 0.35f`, prévia ao vivo de `LINE`/`ARROW`/`RECTANGLE`/`ELLIPSE`, notas de texto interativas tocáveis para editar e arrastáveis confinadas à página, indicador visual discreto de hover stylus/borracha `RF-18`, e interceptor `PointerEventPass.Initial` usando `StylusInputPolicy` para stylus imediato, botão lateral S Pen / ponta borracha, rejeição de palma + cooldown `150ms`, modo 1 vs 2 dedos e callback imediato `onAnnotationInteractionStart`)
- [X] T029 [P] [US2] Implementar `app/src/main/java/com/madruga665/pdfreader/ui/components/AnnotationToolbar.kt` utilizando `NeobrutalismTheme.colors` (Claro + Catppuccin Mocha Escuro) e `NeobrutalistPrimitives`, adaptada a `isExpanded` (seleção de Caneta, Marca-texto, Borracha, 4 Formas, Caixa de Texto; paleta de 8 cores; espessura ou tamanho de fonte `P/M/G/GG`; Desfazer/Refazer com estado desabilitado; Limpar página; alternador explícito `"Desenhar com dedo"` com destaque visual; ação `"Exportar PDF anotado"`)
- [X] T030 [P] [US3] Implementar `app/src/main/java/com/madruga665/pdfreader/ui/components/AnnotationDialogs.kt` contendo `TextNoteEditorDialog` (rejeição de texto vazio na criação/edição, seletor de cor e tamanho, botão Excluir na edição), `ClearPageConfirmationDialog` (`RN-13`, `RF-14`, destaque `colors.accentRed`) e `AnnotatedPdfExportProgressDialog` (`NeobrutalistProgressBar`, `RF-17`)

**Verificação Fatia 3B**: `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.ui.components.*" --stacktrace`

**Checkpoint Wave 3**: Integrar Fatias 3A e 3B e confirmar compilação e testes JVM verdes. Wave 4 desbloqueada.

---

## Wave 4: Integração Final no Leitor, Wiring de Dependências e Verificação Ponta a Ponta

**Purpose**: Conectar `PdfReaderAppStorage`, `PdfPageItem`, `PdfDocumentViewport`, `AdaptiveReaderScaffold` e `MainActivity`, executando o portão final completo de qualidade (`testDebugUnitTest` + `assembleDebug`).

### Fatia 4A — Wiring & Quality Gate Final

**Dependência**: Wave 3

- [ ] T031 Instanciar e expor `annotationRepository: AnnotationRepository` (`SqliteAnnotationRepository`) e `annotatedPdfExporter: AnnotatedPdfExporter` (`AndroidAnnotatedPdfExporter`) em `app/src/main/java/com/madruga665/pdfreader/core/storage/PdfReaderAppStorage.kt`
- [ ] T032 Integrar `AnnotationPageOverlay` sobre o bitmap da página em `app/src/main/java/com/madruga665/pdfreader/ui/components/PdfPageItem.kt` e coordenar estado ativo de stylus/palma/modo-dedo (1 dedo vs 2 dedos, `userScrollEnabled`, pinça de zoom e `onAnnotationInteractionStart`) preservando virtualização de `LazyColumn` e alinhamento sob `graphicsLayer` em `app/src/main/java/com/madruga665/pdfreader/ui/components/PdfDocumentViewport.kt`
- [ ] T033 Integrar botão de desenho na `TopAppBar`, `NeobrutalistBadge("Modo dedo")` quando ativo, `AnnotationToolbar` posicionada no topo abaixo da `TopAppBar` (compacto, sem sobrepor `FloatingAutoScrollOverlay`) e no topo da coluna do viewport (expandido, sem sobrepor painel lateral de auto-scroll), e `AnnotationDialogs` em `app/src/main/java/com/madruga665/pdfreader/ui/components/AdaptiveReaderScaffold.kt`
- [ ] T034 Injetar `annotationRepository` e `annotatedPdfExporter` no `ReaderViewModel` e registrar `ActivityResultContracts.CreateDocument("application/pdf")` tratando `ReaderSideEffect.LaunchAnnotatedPdfExportPicker` (com cancelamento seguro quando `uri == null`) em `app/src/main/java/com/madruga665/pdfreader/MainActivity.kt`
- [ ] T035 Executar validação completa obrigatória (`CA-15`, `RNF-07`): `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --stacktrace` e `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew assembleDebug --stacktrace`, conferindo zero falhas, zero warnings críticos e aderência ao roteiro em `specs/011-pdf-stylus-annotations/quickstart.md`

---

## Mapa de Ondas para Paralelização (Wave Execution Blueprint)

### Verificação Formal de Propriedade Disjunta de Arquivos por Onda

| Onda | Fatia | Tasks | Dependências | Arquivos Criados / Alterados (Propriedade Exclusiva na Onda) | Comando de Verificação |
|------|-------|-------|--------------|--------------------------------------------------------------|------------------------|
| **Wave 1** | **1A — Contratos & Matemática Pura** | `T001`–`T006` | Baseline verde | `app/src/main/java/com/madruga665/pdfreader/core/annotations/{AnnotationModels,AnnotationPayloadCodec,AnnotationCoordinateMapper,PressureStrokeCalculator,AnnotationGeometry,AnnotationRepository,AnnotatedPdfExporter}.kt`<br>`app/src/test/java/com/madruga665/pdfreader/core/annotations/{AnnotationModelsAndCodecTest,AnnotationMathAndPressureTest}.kt` | `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.core.annotations.*" --stacktrace` |
| **Wave 2** | **2A `[P]` — Motor Puro Interativo** | `T007`–`T012` | Wave 1 | `app/src/main/java/com/madruga665/pdfreader/core/annotations/{AnnotationHitTester,AnnotationHistoryManager,StylusInputPolicy}.kt`<br>`app/src/test/java/com/madruga665/pdfreader/core/annotations/{AnnotationHitTesterTest,AnnotationHistoryManagerTest,StylusInputPolicyTest}.kt` | `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.core.annotations.AnnotationHitTesterTest" --tests "com.madruga665.pdfreader.core.annotations.AnnotationHistoryManagerTest" --tests "com.madruga665.pdfreader.core.annotations.StylusInputPolicyTest" --stacktrace` |
| **Wave 2** | **2B `[P]` — SQLite v2, Relink & Backup `.db`** | `T013`–`T018` | Wave 1 | `app/src/main/java/com/madruga665/pdfreader/core/database/{PdfReaderDatabaseSchema,AndroidSqliteOpenHelperDriver}.kt`<br>`app/src/main/java/com/madruga665/pdfreader/core/storage/{SqliteAnnotationRepository,PdfDocumentStore,SqlitePdfDocumentStore}.kt`<br>`app/src/main/java/com/madruga665/pdfreader/core/backup/{BackupModels,BackupMerger,SqliteBackupValidator,SqliteBackupRepository}.kt`<br>`app/src/main/java/com/madruga665/pdfreader/ui/components/BackupDialogs.kt`<br>`app/src/test/java/com/madruga665/pdfreader/core/database/PdfReaderDatabaseSchemaTest.kt`<br>`app/src/test/java/com/madruga665/pdfreader/core/storage/SqliteAnnotationRepositoryTest.kt`<br>`app/src/test/java/com/madruga665/pdfreader/core/backup/{BackupMergerTest,SqliteBackupValidatorTest,SqliteBackupRepositoryTest}.kt` | `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.core.database.*" --tests "com.madruga665.pdfreader.core.storage.*" --tests "com.madruga665.pdfreader.core.backup.*" --stacktrace` |
| **Wave 2** | **2C `[P]` — Exportador `.pdf` Offline** | `T019`–`T023` | Wave 1 | `app/src/main/java/com/madruga665/pdfreader/core/annotations/{AnnotatedPdfExportPolicy,AndroidCanvasAnnotationRenderer,AndroidAnnotatedPdfExporter}.kt`<br>`app/src/test/java/com/madruga665/pdfreader/core/annotations/{AnnotatedPdfExportPolicyTest,AndroidAnnotatedPdfExporterTest}.kt` | `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.core.annotations.AnnotatedPdfExportPolicyTest" --tests "com.madruga665.pdfreader.core.annotations.AndroidAnnotatedPdfExporterTest" --stacktrace` |
| **Wave 3** | **3A `[P]` — MVI `ReaderViewModel`** | `T024`–`T026` | Wave 2 | `app/src/main/java/com/madruga665/pdfreader/ui/reader/{ReaderAnnotationState,ReaderViewState,ReaderIntent,ReaderSideEffect,ReaderViewModel}.kt`<br>`app/src/test/java/com/madruga665/pdfreader/ui/reader/{ReaderAnnotationViewModelTest,ReaderViewModelTest}.kt` | `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.ui.reader.*" --stacktrace` |
| **Wave 3** | **3B `[P]` — UI Compose Standalone** | `T027`–`T030` | Wave 2 | `app/src/main/java/com/madruga665/pdfreader/ui/components/{AnnotationPageOverlay,AnnotationToolbar,AnnotationDialogs}.kt`<br>`app/src/test/java/com/madruga665/pdfreader/ui/components/AnnotationToolbarStatePolicyTest.kt` | `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.ui.components.*" --stacktrace` |
| **Wave 4** | **4A — Wiring & Quality Gate Final** | `T031`–`T035` | Wave 3 | `app/src/main/java/com/madruga665/pdfreader/core/storage/PdfReaderAppStorage.kt`<br>`app/src/main/java/com/madruga665/pdfreader/ui/components/{PdfPageItem,PdfDocumentViewport,AdaptiveReaderScaffold}.kt`<br>`app/src/main/java/com/madruga665/pdfreader/MainActivity.kt` | `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --stacktrace && JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew assembleDebug --stacktrace` |

**Prova de disjunção intra-onda**:
- Wave 2 (`2A ∩ 2B = ∅`, `2A ∩ 2C = ∅`, `2B ∩ 2C = ∅`): **0 arquivos em comum**.
- Wave 3 (`3A ∩ 3B = ∅`): **0 arquivos em comum**.

---

## Notes

- **Nenhuma dependência de rede ou biblioteca externa pesada** deve ser adicionada (`RNF-04`).
- **Nunca** modificar o arquivo `.pdf` original (`RN-09`).
- **Sempre** usar `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11` ao executar comandos Gradle neste host.
- Respeitar TDD em cada fatia: criar e validar os testes unitários antes/junto ao código de produção.
