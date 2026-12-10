# Implementation Plan: Desenhar e Anotar no PDF com Caneta (S Pen e Outras)

**Branch**: `madruga665/feat-pdf-stylus-annotations` | **Date**: 2026-12-10 | **Spec**: [spec.md](spec.md)  
**Harness**: `agy` | **Porte**: `completa`  
**Input**: Feature specification from `/specs/011-pdf-stylus-annotations/spec.md`

---

## Summary

Adicionar suporte nativo, completo e 100% offline para desenho e anotações sobre páginas de PDF no leitor do `madruga665-pdf-reader` com canetas stylus Android (Samsung S Pen e demais canetas compatíveis) e modo opcional **"Desenhar com dedo"**.

A solução preserva integralmente a arquitetura Clean Architecture + MVI, a virtualização a 60fps do `LazyColumn`, o tema Neo-Brutalism (Claro e Catppuccin Mocha Escuro) e o banco local único `pdf_reader.db` sem adicionar dependências de rede ou bibliotecas externas pesadas:

1. **Motor Puro Kotlin Desacoplado (`core/annotations/`)**: modelos imutáveis normalizados `[0.0, 1.0]`, serialização JSON compacta, cálculo de traço com pressão EMA + fallback uniforme, geometria das 4 formas + caixas de texto, hit-testing da Borracha por elemento completo, pilha sequencial Undo/Redo da sessão e máquina de estados pura `StylusInputPolicy` (separação caneta vs. dedo, rejeição de palma + cooldown, atalho botão lateral S Pen / ponta borracha, modo 1 vs 2 dedos e hover).
2. **Persistência SQLite v2 + Revinculação + Backup `.db`**: migração não destrutiva `SCHEMA_VERSION = 1 -> 2` criando `pdf_annotations` com `FOREIGN KEY (document_id) REFERENCES pdf_documents(id) ON DELETE CASCADE`, sobrevivência automática em **"Restaurar PDF"** (ignorando páginas excedentes sem crash), e integração integral ao backup `.db` (compatível com backups v1, contagem `"Anotações salvas"` na prévia, modos `REPLACE` e `MERGE` com remapeamento de `document_id` em colisão de URI).
3. **Exportação Offline de Cópia `.pdf` Anotada**: geração assíncrona em `Dispatchers.IO` utilizando `PdfRenderer` somente leitura (`"r"`) + `android.graphics.pdf.PdfDocument` nativo (API 26+), reciclando 1 bitmap por página, aplicando anotações vetoriais com a mesma geometria/transparência (`alpha = 0.35f` no Marca-texto), staging validado (`%PDF-`) e salvamento via SAF sem modificar o arquivo `.pdf` original.
4. **UI Compose & MVI Adaptativos**: `AnnotationPageOverlay` dentro de cada `PdfPageItem` (garantindo precisão geométrica em `0.5x..4.0x`, confinamento por página e 60fps), `AnnotationToolbar` Neo-Brutalism posicionada sem conflito com auto-scroll em telas compactas e expandidas, e `AnnotationDialogs` (Caixa de Texto, confirmação de Limpar página e progresso de exportação).

---

## Technical Context

**Language/Version**: Kotlin `2.4.0` (JVM target `17` via DSL `compilerOptions`; Gradle executando sob JDK `21` validado em `/home/madruga665/.jdks/jbrsdk_jcef-21.0.11`)  
**Primary Dependencies**: Jetpack Compose (BOM `2024.11.00`, Material 3, Material Icons Extended, Adaptive `WindowWidthSizeClass`), AndroidX `documentfile:1.0.1`, Coroutines `1.9.0`, Android SDK nativo (`android.database.sqlite.SQLiteOpenHelper`, `android.graphics.pdf.PdfRenderer`, `android.graphics.pdf.PdfDocument`, `org.json`) — **zero novas dependências de runtime**  
**Storage**: Banco SQLite local `pdf_reader.db` (`PRAGMA user_version = 2`, `PRAGMA foreign_keys = ON`, `journal_mode = DELETE`) com nova tabela `pdf_annotations` e chave `annotation_tool_prefs` em `app_settings`  
**Testing**: JUnit `4.13.2`, `kotlinx-coroutines-test`, Turbine `1.2.0`, MockK `1.13.13`, `org.json:json:20240303`, `org.xerial:sqlite-jdbc:3.47.1.0` (`testImplementation`) — baseline verificado em **18 suites / 128 testes verdes**  
**Target Platform**: Android nativo (`minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`) — smartphones, dobráveis e tablets (incluindo Samsung S Pen)  
**Project Type**: Native Android mobile/tablet app (módulo único `:app`, Clean Architecture + MVI)  
**Performance Goals**: Latência imperceptível durante desenho livre; rolagem a 60fps com virtualização integral de `LazyColumn`; todo I/O SQLite e geração de `.pdf` em `Dispatchers.IO`; pico de 1 bitmap temporário por página durante exportação  
**Constraints**: 100% offline/local (`RNF-04`); arquivo `.pdf` original nunca modificado (`RN-09`); modo "Desenhar com dedo" sempre reinicia desativado ao abrir o leitor (`RN-04`); compatibilidade com backups `.db` v1 e v2 (`RN-11`)  
**Scale/Scope**: Suporte confiável a documentos extensos (100+ páginas) com múltiplas anotações por página, histórico Undo/Redo de até 100 comandos por sessão e execução paralela em 4 ondas disjuntas

---

## Constitution Check

*GATE: Verificado pré-pesquisa e revalidado pós-design contra `.specify/memory/constitution.md`.*

- **I. Smooth & Predictable Rendering (Performance First)**: **PASS** — `AnnotationPageOverlay` reside dentro de cada `PdfPageItem` virtualizado no `LazyColumn`; hover e prévia ao vivo de traço/forma rodam em estado local de `Canvas` sem recompor a árvore global; SQLite, migração e exportação `.pdf` correm estritamente em `Dispatchers.IO`.
- **II. Modular & Engine-Agnostic Core (Library-First)**: **PASS** — Toda a matemática e regra de negócio (`AnnotationModels`, `AnnotationPayloadCodec`, `AnnotationCoordinateMapper`, `PressureStrokeCalculator`, `AnnotationGeometry`, `AnnotationHitTester`, `AnnotationHistoryManager`, `StylusInputPolicy`, `AnnotatedPdfExportPolicy`, `BackupMerger`) reside em Kotlin puro sem acoplamento a Views/Compose.
- **III. Test-First & Quality Gates (NON-NEGOTIABLE)**: **PASS** — Cada frente em `tasks.md` segue TDD explícito (testes escritos antes da implementação) com execução obrigatória de `./gradlew testDebugUnitTest` e `./gradlew assembleDebug` usando JDK 21.
- **IV. Responsive & Accessible Reader Experience**: **PASS** — Barra Neo-Brutalism adaptativa (`Compact` no topo abaixo da `TopAppBar`, livre do `FloatingAutoScrollOverlay` inferior; `Expanded` no topo da coluna do viewport, livre do painel lateral de auto-scroll), suporte integral aos temas Claro e Catppuccin Mocha Escuro, e controle ergonômico por caneta, dedo e teclado.
- **V. Observability & Graceful Error Recovery**: **PASS** — Cancelamento SAF, arquivo destino sem espaço/permissão, PDF protegido/corrompido, páginas excedentes após "Restaurar PDF" e backups corrompidos/v1 são tratados com segurança sem crash, sem arquivos parciais residuais e sem perda de dados locais.

*Nenhuma violação da Constituição foi introduzida; seção Complexity Tracking dispensada.*

---

## Project Structure

### Documentation (this feature)

```text
specs/011-pdf-stylus-annotations/
├── spec.md                              # Especificação completa + Clarifications
├── plan.md                              # Este plano + Matriz de Rastreabilidade
├── research.md                          # Decisões técnicas e baseline JDK 21
├── data-model.md                        # Esquema SQLite v2, entidades e estado MVI
├── quickstart.md                        # Comandos JVM/build e roteiro de validação manual
├── checklists/
│   └── requirements.md                  # Checklist de qualidade da especificação
├── contracts/
│   └── annotations-contract.md          # Contratos compartilhados entre Waves
└── tasks.md                             # Tarefas TDD organizadas em 4 Waves paralelizáveis
```

### Source Code (repository root)

#### Arquivos Novos
```text
app/src/main/java/com/madruga665/pdfreader/
├── core/annotations/
│   ├── AnnotationModels.kt                  # [Wave 1] Entidades imutáveis, paleta, preferências e comandos Undo/Redo
│   ├── AnnotationPayloadCodec.kt            # [Wave 1] Serialização/desserialização JSON de payload_json
│   ├── AnnotationCoordinateMapper.kt        # [Wave 1] Normalização/desnormalização [0.0, 1.0] e clamping por página
│   ├── PressureStrokeCalculator.kt          # [Wave 1] Suavização EMA de pressão + fallback uniforme + segmentos
│   ├── AnnotationGeometry.kt                # [Wave 1] Geometria pura de Linha, Seta (asas), Retângulo, Elipse e caixa de texto
│   ├── AnnotationRepository.kt              # [Wave 1] Contrato de persistência de anotações e preferências por ferramenta
│   ├── AnnotatedPdfExporter.kt              # [Wave 1] Contrato do motor de exportação offline de cópia .pdf
│   ├── AnnotationHitTester.kt               # [Wave 2A] Hit-testing completo da Borracha (ponto e segmento)
│   ├── AnnotationHistoryManager.kt          # [Wave 2A] Pilha sequencial Undo/Redo por sessão (cap 100)
│   ├── StylusInputPolicy.kt                 # [Wave 2A] Separação caneta/dedo, rejeição de palma, botão lateral, ponta borracha, hover
│   ├── AnnotatedPdfExportPolicy.kt          # [Wave 2C] Regras puras de exportação (vazio, nome sugerido, páginas válidas, escala anti-OOM)
│   ├── AndroidCanvasAnnotationRenderer.kt   # [Wave 2C] Renderização vetorial de PdfAnnotation sobre android.graphics.Canvas
│   └── AndroidAnnotatedPdfExporter.kt       # [Wave 2C] Exportador offline via PdfRenderer("r") + PdfDocument + staging + SAF
├── core/storage/
│   └── SqliteAnnotationRepository.kt        # [Wave 2B] Implementação SQLite de AnnotationRepository sobre SqliteAppDatabase
├── ui/reader/
│   └── ReaderAnnotationState.kt             # [Wave 3A] Sub-estado imutável de anotações embutido em ReaderViewState
└── ui/components/
    ├── AnnotationPageOverlay.kt             # [Wave 3B] Overlay Compose por página (Canvas, preview ao vivo, hover, stylus/palma, notas)
    ├── AnnotationToolbar.kt                 # [Wave 3B] Barra Neo-Brutalism responsiva (Claro + Catppuccin Mocha Escuro)
    └── AnnotationDialogs.kt                 # [Wave 3B] TextNoteEditorDialog, ClearPageConfirmationDialog, ExportProgressDialog

app/src/test/java/com/madruga665/pdfreader/
├── core/annotations/
│   ├── AnnotationModelsAndCodecTest.kt      # [Wave 1]
│   ├── AnnotationMathAndPressureTest.kt     # [Wave 1]
│   ├── AnnotationHitTesterTest.kt           # [Wave 2A]
│   ├── AnnotationHistoryManagerTest.kt      # [Wave 2A]
│   ├── StylusInputPolicyTest.kt             # [Wave 2A]
│   ├── AnnotatedPdfExportPolicyTest.kt      # [Wave 2C]
│   └── AndroidAnnotatedPdfExporterTest.kt   # [Wave 2C]
├── core/storage/
│   └── SqliteAnnotationRepositoryTest.kt    # [Wave 2B]
├── ui/reader/
│   └── ReaderAnnotationViewModelTest.kt     # [Wave 3A]
└── ui/components/
    └── AnnotationToolbarStatePolicyTest.kt  # [Wave 3B]
```

#### Arquivos Modificados
```text
app/src/main/java/com/madruga665/pdfreader/
├── core/database/
│   ├── PdfReaderDatabaseSchema.kt           # [Wave 2B] SCHEMA_VERSION=2, tabela pdf_annotations, índices, migrateSchema(1->2)
│   └── AndroidSqliteOpenHelperDriver.kt     # [Wave 2B] onUpgrade delegando para PdfReaderDatabaseSchema.migrateSchema
├── core/storage/
│   ├── PdfDocumentStore.kt                  # [Wave 2B] getAllAnnotationsSnapshot() + annotations em replaceDatabaseSnapshot
│   ├── SqlitePdfDocumentStore.kt            # [Wave 2B] Implementação atômica com anotações em replaceDatabaseSnapshot
│   └── PdfReaderAppStorage.kt               # [Wave 4]  Expor annotationRepository e annotatedPdfExporter
├── core/backup/
│   ├── BackupModels.kt                      # [Wave 2B] CURRENT_BACKUP_SCHEMA_VERSION=2, annotations em BackupPayload, annotationsCount
│   ├── BackupMerger.kt                      # [Wave 2B] REPLACE e MERGE de anotações com remap de document_id em colisão de URI
│   ├── SqliteBackupValidator.kt             # [Wave 2B] Retrocompatibilidade v1 + validação/leitura de pdf_annotations em v2
│   └── SqliteBackupRepository.kt            # [Wave 2B] Captura e restauração transacional incluindo anotações
├── ui/reader/
│   ├── ReaderViewState.kt                   # [Wave 3A] Campo annotations: ReaderAnnotationState
│   ├── ReaderIntent.kt                      # [Wave 3A] Novos intents de anotação, Undo/Redo, limpar página e exportação PDF
│   ├── ReaderSideEffect.kt                  # [Wave 3A] LaunchAnnotatedPdfExportPicker(suggestedFileName)
│   └── ReaderViewModel.kt                   # [Wave 3A] Handlers MVI, pausa auto-scroll, persistência automática e exportação
├── ui/components/
│   ├── BackupDialogs.kt                     # [Wave 2B] Exibir "Anotações salvas" na prévia e atualizar descrição
│   ├── PdfPageItem.kt                       # [Wave 4]  Hospedar AnnotationPageOverlay sobre o bitmap da página com clipToBounds()
│   ├── PdfDocumentViewport.kt               # [Wave 4]  Coordenar estado stylus/palma/modo-dedo com LazyColumn e pinça 2 dedos
│   └── AdaptiveReaderScaffold.kt            # [Wave 4]  Botão TopAppBar, badge "Modo dedo", AnnotationToolbar e AnnotationDialogs
└── MainActivity.kt                          # [Wave 4]  Injetar dependências de anotação + launcher SAF CreateDocument("application/pdf")

app/src/test/java/com/madruga665/pdfreader/
├── core/database/PdfReaderDatabaseSchemaTest.kt  # [Wave 2B]
├── core/backup/BackupMergerTest.kt               # [Wave 2B]
├── core/backup/SqliteBackupValidatorTest.kt      # [Wave 2B]
├── core/backup/SqliteBackupRepositoryTest.kt     # [Wave 2B]
└── ui/reader/ReaderViewModelTest.kt              # [Wave 3A]
```

**Structure Decision**: Manter o módulo Android único `:app` seguindo fielmente a organização existente (`core/*` para domínio, motor puro, banco e backup; `ui/reader/*` para MVI do leitor; `ui/components/*` para componentes Compose desacoplados por parâmetros/lambdas). Essa separação permite paralelização real em 4 ondas com **zero arquivos compartilhados entre fatias da mesma onda**.

---

## Arquitetura de Execução em Ondas Paralelas (Wave Blueprint)

| Onda | Fatias | Paralelismo | Dependência | Propriedade de Arquivos |
|------|--------|-------------|-------------|-------------------------|
| **Wave 1** | **1A** Contratos, Modelos e Matemática Pura | Sequencial (enxuta) | Baseline verde | `core/annotations/{AnnotationModels,AnnotationPayloadCodec,AnnotationCoordinateMapper,PressureStrokeCalculator,AnnotationGeometry,AnnotationRepository,AnnotatedPdfExporter}.kt` + 2 testes |
| **Wave 2** | **2A** Motor Interativo `[P]`<br>**2B** SQLite v2 + Backup `.db` `[P]`<br>**2C** Exportador `.pdf` Offline `[P]` | **3 workers simultâneos** | Wave 1 | **100% disjunta**:<br>• 2A: `HitTester`, `HistoryManager`, `StylusInputPolicy`<br>• 2B: `core/database/*`, `core/storage/{SqliteAnnotationRepository,PdfDocumentStore,SqlitePdfDocumentStore}`, `core/backup/*`, `BackupDialogs`<br>• 2C: `AnnotatedPdfExportPolicy`, `AndroidCanvasAnnotationRenderer`, `AndroidAnnotatedPdfExporter` |
| **Wave 3** | **3A** MVI `ReaderViewModel` `[P]`<br>**3B** UI Compose Standalone `[P]` | **2 workers simultâneos** | Wave 2 | **100% disjunta**:<br>• 3A: `ui/reader/*` + testes de ViewModel<br>• 3B: `ui/components/{AnnotationPageOverlay,AnnotationToolbar,AnnotationDialogs}.kt` + teste de política UI |
| **Wave 4** | **4A** Wiring Final & Verificação E2E | Sequencial (integração) | Wave 3 | `PdfReaderAppStorage`, `PdfPageItem`, `PdfDocumentViewport`, `AdaptiveReaderScaffold`, `MainActivity` + suite completa `testDebugUnitTest` & `assembleDebug` |

---

## Matriz de Rastreabilidade Completa

### Requisitos Funcionais (`RF-01` – `RF-18`)

| ID | Requisito | Tasks | Arquivos Principais | Verificação |
|----|-----------|-------|---------------------|-------------|
| **RF-01** | Desenho imediato com caneta stylus (mesmo barra recolhida) | T011, T012, T024, T025, T026, T028, T032 | `StylusInputPolicy.kt`, `AnnotationPageOverlay.kt`, `ReaderViewModel.kt`, `PdfPageItem.kt` | `StylusInputPolicyTest`, `ReaderAnnotationViewModelTest`, `CA-01` |
| **RF-02** | Separação caneta vs. dedo e rejeição de palma | T011, T012, T028, T032 | `StylusInputPolicy.kt`, `AnnotationPageOverlay.kt`, `PdfDocumentViewport.kt` | `StylusInputPolicyTest`, `CA-02` |
| **RF-03** | Botão e barra de ferramentas Neo-Brutalism sem conflito com auto-scroll | T025, T026, T027, T029, T033 | `AnnotationToolbar.kt`, `AdaptiveReaderScaffold.kt`, `ReaderAnnotationState.kt` | `AnnotationToolbarStatePolicyTest`, `ReaderAnnotationViewModelTest`, `CA-03` |
| **RF-04** | Modo opcional "Desenhar com dedo" (default `false` ao abrir; 1 dedo desenha, 2 rolam/zoom) | T011, T012, T024, T025, T026, T028, T029, T032, T033 | `StylusInputPolicy.kt`, `ReaderViewModel.kt`, `AnnotationToolbar.kt`, `PdfDocumentViewport.kt`, `AdaptiveReaderScaffold.kt` | `StylusInputPolicyTest`, `ReaderAnnotationViewModelTest`, `CA-03` |
| **RF-05** | Pausa automática do auto-scroll ao iniciar anotação | T024, T025, T026, T028, T032 | `ReaderViewModel.kt`, `AnnotationPageOverlay.kt`, `PdfDocumentViewport.kt` | `ReaderAnnotationViewModelTest`, `CA-04` |
| **RF-06** | Caneta com sensibilidade à pressão e fallback uniforme | T004, T005, T021, T024, T026, T028 | `PressureStrokeCalculator.kt`, `AnnotationPageOverlay.kt`, `AndroidCanvasAnnotationRenderer.kt` | `AnnotationMathAndPressureTest`, `CA-01`, `CA-05` |
| **RF-07** | Marca-texto largo e semitransparente legível | T002, T003, T021, T026, T028, T029 | `AnnotationModels.kt`, `AnnotationPageOverlay.kt`, `AndroidCanvasAnnotationRenderer.kt` | `AnnotationModelsAndCodecTest`, `ReaderAnnotationViewModelTest`, `CA-05` |
| **RF-08** | Ferramenta Borracha por elemento completo | T007, T008, T024, T026, T028 | `AnnotationHitTester.kt`, `ReaderViewModel.kt`, `AnnotationPageOverlay.kt` | `AnnotationHitTesterTest`, `ReaderAnnotationViewModelTest`, `CA-06` |
| **RF-09** | Atalho botão lateral S Pen / ponta borracha com retorno automático | T011, T012, T028 | `StylusInputPolicy.kt`, `AnnotationPageOverlay.kt` | `StylusInputPolicyTest`, `CA-06` |
| **RF-10** | Formas Geométricas (Linha, Seta, Retângulo, Elipse) com prévia ao vivo | T004, T005, T021, T024, T026, T028, T029 | `AnnotationGeometry.kt`, `AnnotationPageOverlay.kt`, `AnnotationToolbar.kt`, `AndroidCanvasAnnotationRenderer.kt` | `AnnotationMathAndPressureTest`, `ReaderAnnotationViewModelTest`, `CA-07` |
| **RF-11** | Caixa de Texto (criar, editar, mover, excluir, rejeitar vazio) | T002, T003, T005, T024, T026, T028, T030, T033 | `AnnotationModels.kt`, `AnnotationGeometry.kt`, `AnnotationDialogs.kt`, `AnnotationPageOverlay.kt`, `ReaderViewModel.kt` | `AnnotationModelsAndCodecTest`, `ReaderAnnotationViewModelTest`, `CA-08` |
| **RF-12** | Paleta de cores, espessura e tamanho de fonte lembrados por ferramenta | T002, T003, T015, T016, T024, T026, T027, T029 | `AnnotationModels.kt`, `SqliteAnnotationRepository.kt`, `ReaderViewModel.kt`, `AnnotationToolbar.kt` | `SqliteAnnotationRepositoryTest`, `ReaderAnnotationViewModelTest`, `AnnotationToolbarStatePolicyTest`, `CA-05/07/08` |
| **RF-13** | Desfazer (Undo) e Refazer (Redo) sequenciais com estados desabilitados | T009, T010, T024, T025, T026, T029 | `AnnotationHistoryManager.kt`, `ReaderViewModel.kt`, `AnnotationToolbar.kt` | `AnnotationHistoryManagerTest`, `ReaderAnnotationViewModelTest`, `CA-09` |
| **RF-14** | Limpar página atual com confirmação e reversão via Undo | T009, T010, T015, T016, T024, T026, T030, T033 | `SqliteAnnotationRepository.kt`, `ReaderViewModel.kt`, `AnnotationDialogs.kt` | `SqliteAnnotationRepositoryTest`, `ReaderAnnotationViewModelTest`, `CA-09` |
| **RF-15** | Persistência automática no SQLite em coordenadas normalizadas `[0.0, 1.0]` | T002, T003, T004, T005, T013–T016, T024, T026, T031, T034 | `PdfReaderDatabaseSchema.kt`, `SqliteAnnotationRepository.kt`, `AnnotationCoordinateMapper.kt`, `ReaderViewModel.kt` | `SqliteAnnotationRepositoryTest`, `AnnotationMathAndPressureTest`, `CA-10` |
| **RF-16** | Migração SQLite v1→v2, "Restaurar PDF" (páginas excedentes) e backup `.db` (Substituir, Mesclar, prévia) | T013–T018 | `PdfReaderDatabaseSchema.kt`, `AndroidSqliteOpenHelperDriver.kt`, `SqlitePdfDocumentStore.kt`, `BackupModels.kt`, `BackupMerger.kt`, `SqliteBackupValidator.kt`, `SqliteBackupRepository.kt`, `BackupDialogs.kt` | `PdfReaderDatabaseSchemaTest`, `SqliteAnnotationRepositoryTest`, `BackupMergerTest`, `SqliteBackupValidatorTest`, `SqliteBackupRepositoryTest`, `CA-11`, `CA-12` |
| **RF-17** | Exportação explícita de cópia `.pdf` anotada via SAF + aviso sem anotações | T019–T026, T029, T030, T033, T034 | `AnnotatedPdfExportPolicy.kt`, `AndroidCanvasAnnotationRenderer.kt`, `AndroidAnnotatedPdfExporter.kt`, `ReaderViewModel.kt`, `MainActivity.kt` | `AnnotatedPdfExportPolicyTest`, `AndroidAnnotatedPdfExporterTest`, `ReaderAnnotationViewModelTest`, `CA-13`, `CA-14` |
| **RF-18** | Indicador visual discreto de hover da caneta (desenho vs borracha/botão lateral) | T011, T012, T028 | `StylusInputPolicy.kt`, `AnnotationPageOverlay.kt` | `StylusInputPolicyTest`, `CA-06` + roteiro manual `quickstart.md` |

### Regras de Negócio (`RN-01` – `RN-14`)

| ID | Regra de Negócio | Tasks | Arquivos / Mecanismo |
|----|------------------|-------|----------------------|
| **RN-01** | Separação estrita caneta vs. dedo no modo padrão | T011, T012, T028, T032 | `StylusInputPolicy.kt`, `AnnotationPageOverlay.kt`, `PdfDocumentViewport.kt` |
| **RN-02** | Desenho imediato sem abrir barra (padrão Caneta) | T011, T012, T025, T028 | `ReaderAnnotationState.kt` (`selectedTool = PEN`, `isToolbarVisible = false`), `StylusInputPolicy.kt` |
| **RN-03** | Rejeição de palma durante uso da caneta (+ cooldown) | T011, T012, T028, T032 | `StylusInputPolicy.kt` (`RejectPalm`), `PdfDocumentViewport.kt` |
| **RN-04** | Modo "Desenhar com dedo" explícito (1 dedo desenha, 2 rolam/zoom, reseta ao abrir) | T011, T012, T024–T026, T028, T029, T032 | `ReaderViewModel.openDocument` reseta `isFingerDrawingEnabled = false`, `StylusInputPolicy.kt` |
| **RN-05** | Pausa automática do auto-scroll ao iniciar anotação | T024, T026, T028, T032 | `ReaderIntent.AnnotationInteractionStarted` → `autoScrollEngine.pause()` |
| **RN-06** | Coordenadas e espessuras normalizadas `[0.0, 1.0]` | T002–T005, T021, T028 | `NormalizedPoint`, `AnnotationCoordinateMapper.kt`, `PdfPageItem.kt` |
| **RN-07** | Confinamento estrito por página (`page_index`) | T002–T005, T028, T032 | Clamp `[0.0, 1.0]` + `Modifier.clipToBounds()` em `AnnotationPageOverlay.kt` / `PdfPageItem.kt` |
| **RN-08** | Borracha por elemento completo + atalho botão lateral/ponta borracha | T007, T008, T011, T012, T026, T028 | `AnnotationHitTester.kt`, `StylusInputPolicy.kt` (`TemporaryEraser`) |
| **RN-09** | Preservação absoluta do arquivo `.pdf` original | T016, T022, T023 | Persistência exclusiva em `pdf_reader.db`; `PdfRenderer` aberto apenas em modo `"r"` |
| **RN-10** | Migração segura v1→v2, sobrevivência a "Restaurar PDF" (páginas excedentes) e cascata | T013–T016, T019–T020, T023, T032 | `PdfReaderDatabaseSchema.kt` (`ON DELETE CASCADE`), `SqlitePdfDocumentStore.relinkDocument`, filtro `pageIndex < pageCount` |
| **RN-11** | Integração total com backup SQLite `.db` (Substituir, Mesclar sem duplicação) | T016–T018 | `BackupModels.kt`, `BackupMerger.kt` (remap URI), `SqliteBackupValidator.kt`, `SqliteBackupRepository.kt`, `BackupDialogs.kt` |
| **RN-12** | Exportação de nova cópia `.pdf` via SAF + aviso quando sem anotações | T019–T026, T034 | `AnnotatedPdfExportPolicy.kt`, `AndroidAnnotatedPdfExporter.kt`, `ReaderViewModel.kt`, `MainActivity.kt` |
| **RN-13** | Confirmação explícita de "Limpar página" reversível via Undo | T009, T010, T015, T016, T024, T026, T030 | `ClearPageConfirmationDialog`, `AnnotationCommand.Remove`, `SqliteAnnotationRepository.deletePageAnnotations` |
| **RN-14** | Transparência reduzida do Marca-texto no leitor e no `.pdf` exportado | T002, T003, T021, T028 | `opacity = 0.35f` em `AnnotationModels.kt`, `AnnotationPageOverlay.kt` e `AndroidCanvasAnnotationRenderer.kt` |

### Requisitos Não Funcionais (`RNF-01` – `RNF-07`)

| ID | Requisito Não Funcional | Tasks | Verificação |
|----|-------------------------|-------|-------------|
| **RNF-01** | Latência imperceptível e 60fps mantendo virtualização `LazyColumn` | T028, T032 | Overlay local por `PdfPageItem` + estado local de traço/hover sem recompor `LazyColumn` |
| **RNF-02** | SQLite, migração e exportação `.pdf` em `Dispatchers.IO` | T014, T016, T018, T023 | `AndroidSqliteOpenHelperDriver` + `AndroidAnnotatedPdfExporter` em `Dispatchers.IO` |
| **RNF-03** | Precisão geométrica em zoom `0.5x..4.0x`, rotação e Compact/Expanded | T004, T005, T028, T032, T033 | `AnnotationMathAndPressureTest` + overlay filho de `PdfPageItem` sob `graphicsLayer` |
| **RNF-04** | 100% offline, sem rede, nuvem ou telemetria | T001–T035 | Zero permissões/clientes de rede; APIs nativas locais SQLite/SAF/`PdfDocument` |
| **RNF-05** | Neo-Brutalism (Claro + Catppuccin Mocha Escuro) e ergonomia sem sobrepor auto-scroll | T018, T027, T029, T030, T033 | `AnnotationToolbarStatePolicyTest` + tokens `NeobrutalismTheme.colors` + layout Compact/Expanded |
| **RNF-06** | Tolerância a falhas (cancelamento SAF, disco cheio, permissão revogada, PDF ilegível) | T019, T022, T023, T024, T026, T034 | `AndroidAnnotatedPdfExporterTest`, `ReaderAnnotationViewModelTest`, staging limpo em `finally` |
| **RNF-07** | Motor desacoplado, cobertura JVM (`testDebugUnitTest`) e build (`assembleDebug`) com JDK 21 | T001–T035 (especialmente T035) | `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest assembleDebug` |

### Critérios de Aceite (`CA-01` – `CA-15`)

| ID | Critério de Aceite | Tasks | Suítes / Validação |
|----|--------------------|-------|--------------------|
| **CA-01** | Desenho imediato com caneta stylus confinado à página | T004–T005, T011–T012, T024–T026, T028, T032 | `StylusInputPolicyTest`, `AnnotationMathAndPressureTest`, `quickstart.md` §3.1 |
| **CA-02** | Dedo rola/dá zoom e rejeição de palma | T011–T012, T028, T032 | `StylusInputPolicyTest`, `quickstart.md` §3.1 |
| **CA-03** | Barra Neo-Brutalism (celular/tablet) + "Desenhar com dedo" (reseta ao reabrir) | T011–T012, T024–T029, T032–T033 | `StylusInputPolicyTest`, `ReaderAnnotationViewModelTest`, `AnnotationToolbarStatePolicyTest`, `quickstart.md` §3.2 |
| **CA-04** | Pausa automática do auto-scroll ao anotar | T024–T026, T028, T032 | `ReaderAnnotationViewModelTest`, `quickstart.md` §3.3 |
| **CA-05** | Caneta com pressão (+ fallback), Marca-texto translúcido, cores e espessuras | T002–T005, T015–T016, T021, T024–T029 | `AnnotationMathAndPressureTest`, `AnnotationModelsAndCodecTest`, `ReaderAnnotationViewModelTest`, `quickstart.md` §3.4 |
| **CA-06** | Borracha por elemento + botão lateral S Pen / ponta borracha (+ hover `RF-18`) | T007–T008, T011–T012, T024–T026, T028 | `AnnotationHitTesterTest`, `StylusInputPolicyTest`, `ReaderAnnotationViewModelTest`, `quickstart.md` §3.4 |
| **CA-07** | 4 Formas Geométricas com prévia ao vivo e confinamento | T004–T005, T021, T024–T026, T028–T029 | `AnnotationMathAndPressureTest`, `ReaderAnnotationViewModelTest`, `quickstart.md` §3.5 |
| **CA-08** | Caixa de Texto (criar, editar, mover, excluir, rejeitar vazio) | T002–T005, T024–T026, T028, T030, T033 | `AnnotationModelsAndCodecTest`, `ReaderAnnotationViewModelTest`, `quickstart.md` §3.5 |
| **CA-09** | Desfazer, Refazer e Limpar página com confirmação reversível | T009–T010, T015–T016, T024–T026, T029–T030, T033 | `AnnotationHistoryManagerTest`, `SqliteAnnotationRepositoryTest`, `ReaderAnnotationViewModelTest`, `quickstart.md` §3.5 |
| **CA-10** | Persistência SQLite e precisão sob zoom `0.5x..4.0x` e rotação | T004–T005, T013–T016, T024–T026, T028, T031–T032, T034 | `AnnotationMathAndPressureTest`, `SqliteAnnotationRepositoryTest`, `quickstart.md` §3.6 |
| **CA-11** | Migração SQLite v1→v2 e sobrevivência a "Restaurar PDF" (menos páginas) | T013–T016, T019–T020, T032 | `PdfReaderDatabaseSchemaTest`, `SqliteAnnotationRepositoryTest`, `AnnotatedPdfExportPolicyTest`, `quickstart.md` §3.6 |
| **CA-12** | Backup e restauração `.db` (Substituir, Mesclar sem duplicação, prévia) | T016–T018 | `BackupMergerTest`, `SqliteBackupValidatorTest`, `SqliteBackupRepositoryTest`, `quickstart.md` §3.6 |
| **CA-13** | Exportação de cópia `.pdf` anotada válida sem alterar original | T019–T026, T029–T030, T031, T033–T034 | `AnnotatedPdfExportPolicyTest`, `AndroidAnnotatedPdfExporterTest`, `ReaderAnnotationViewModelTest`, `quickstart.md` §3.7 |
| **CA-14** | Casos-limite e erro na exportação `.pdf` (vazio, cancelamento SAF, falha IO) | T019–T020, T022–T026, T034 | `AnnotatedPdfExportPolicyTest`, `AndroidAnnotatedPdfExporterTest`, `ReaderAnnotationViewModelTest`, `quickstart.md` §3.7 |
| **CA-15** | `./gradlew testDebugUnitTest` e `./gradlew assembleDebug` verdes com cobertura completa | T001, T035 | `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest assembleDebug --stacktrace` |
