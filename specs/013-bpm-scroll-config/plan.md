# Implementation Plan: Configuração de Rolagem por BPM por PDF

**Branch**: `madruga665/feat-bpm-scroll-config` | **Date**: 2026-12-21 | **Spec**: [spec.md](./spec.md)  
**Input**: Feature specification from `/specs/013-bpm-scroll-config/spec.md`

## Summary

Adicionar ao leitor um modal **Configurações do PDF** que calcula a velocidade de auto-scroll a partir de BPM + estrutura musical (com Tap Tempo) ou de uma duração `mm:ss`, persistida por documento numa nova tabela SQLite `pdf_music_configs` (schema v3), recalculada sempre que a geometria do viewport, o zoom ou os parâmetros mudam, e convivendo de forma não destrutiva com os controles manuais. Toda a matemática (distância rolável, duração, velocidade, clamp, Tap Tempo, validação, mesclagem de backup) fica em Kotlin puro testado na JVM.

## Technical Context

**Language/Version**: Kotlin 2.4.0, bytecode Java 17; Gradle daemon em JDK 21 (`/home/madruga665/.jdks/jbrsdk_jcef-21.0.11`)  
**Primary Dependencies**: Jetpack Compose + Material 3 + `material-icons-extended`, Compose Adaptive (`WindowWidthSizeClass`), `kotlinx.coroutines`, SQLite via `SqliteDriver` próprio (`AndroidSqliteOpenHelperDriver` / `JdbcSqliteDriver` em teste)  
**Storage**: `pdf_reader.db` — `SCHEMA_VERSION 2 → 3`, nova tabela `pdf_music_configs`  
**Testing**: JUnit4 JVM (`./gradlew testDebugUnitTest`), Compose UI test (`compileDebugAndroidTestKotlin`)  
**Target Platform**: Android `minSdk 26`, `targetSdk 35` — celular, dobrável, tablet  
**Project Type**: app Android único (`:app`)  
**Performance Goals**: 60fps durante auto-scroll e recálculo; recálculo O(páginas) só em mudanças de geometria/parâmetros  
**Constraints**: offline, sem rede; sem bloqueio da main thread; nenhuma regressão no controle manual (`[10, 500] px/s`)  
**Scale/Scope**: 1 linha por documento; PDFs de até milhares de páginas (soma linear)  
**Baseline**: `testDebugUnitTest` → 33 suítes, 342 testes, 0 falhas, 0 erros, 0 ignorados

## Constitution Check

*GATE: aprovado antes da Fase 0 e reavaliado após a Fase 1.*

| Princípio | Como o plano cumpre | Status |
|-----------|---------------------|--------|
| I. Smooth & Predictable Rendering | Velocidade nova entra pelo `StateFlow` do motor e é lida no próximo `withFrameNanos`; sem reinício do `LaunchedEffect`, sem `scrollToItem`; SQLite via driver em `Dispatchers.IO`; recálculo só em eventos de geometria/parâmetros (R-05) | ✅ |
| II. Modular & Engine-Agnostic Core | `core/music/*` e `MusicConfigMergePolicy` são Kotlin puro sem `android.*`; geometria entra como dados (`ScrollGeometry`), não como `LazyListState` | ✅ |
| III. Test-First (NON-NEGOTIABLE) | Cada fatia escreve os testes JVM primeiro com os números do PRD (contrato §1) antes da implementação; testes de migração, cascata, relink e backup com `JdbcSqliteDriver` | ✅ |
| IV. Responsive & Accessible | Botão com `contentDescription`; modal com `verticalScroll` + `imePadding` e política por `WindowWidthSizeClass`; teclado `+`/`-` e `Space` preservados (atalhos `+`/`-` passam a sair do modo musical, como exigido) | ✅ |
| V. Graceful Error Recovery | Linhas inválidas descartadas (`sanitizeOrNull`), backups antigos aceitos, distância zero sem divisão, falhas de persistência não derrubam o leitor (`runCatching` + toast) | ✅ |
| Privacy | 100% local | ✅ |

Nota: a constituição cita "`requestAnimationFrame`/DOM" por herança de template; o equivalente Android já em uso é `withFrameNanos` + Compose, mantido sem alteração.

**Violações**: nenhuma. Complexity Tracking vazio.

## Project Structure

### Documentation (this feature)

```text
specs/013-bpm-scroll-config/
├── spec.md
├── checklists/requirements.md
├── research.md
├── data-model.md
├── contracts/bpm-scroll-contract.md
├── quickstart.md
├── plan.md
└── tasks.md
```

### Source Code (repository root)

```text
app/src/main/java/com/madruga665/pdfreader/
├── core/music/                         # NOVO pacote puro
│   ├── MusicScrollModels.kt            # W1: enums, limites, PdfMusicConfig, ScrollGeometry, MusicScrollResult, TapTempoState, MusicConfigDraft/Field/Error
│   ├── MusicConfigRepository.kt        # W1: interface
│   ├── ScrollableDistanceCalculator.kt # W2-A
│   ├── MusicScrollCalculator.kt        # W2-A
│   ├── TapTempoCalculator.kt           # W2-A
│   ├── MusicConfigValidator.kt         # W2-A
│   └── MusicConfigFormatter.kt         # W2-C
├── core/database/PdfReaderDatabaseSchema.kt      # W1: v3
├── core/model/ScrollConfiguration.kt             # W1: piso 1.0 computado
├── core/engine/AutoScrollEngine.kt               # W1: setComputedVelocity
├── core/engine/DefaultAutoScrollEngine.kt        # W1
├── core/backup/BackupModels.kt                   # W1: musicConfigs, v3
├── core/backup/MusicConfigMergePolicy.kt         # W2-B (novo)
├── core/backup/BackupMerger.kt                   # W2-B
├── core/backup/SqliteBackupValidator.kt          # W2-B
├── core/backup/SqliteBackupRepository.kt         # W2-B
├── core/storage/SqliteMusicConfigRepository.kt   # W2-B (novo)
├── core/storage/PdfDocumentStore.kt              # W2-B
├── core/storage/SqlitePdfDocumentStore.kt        # W2-B
├── core/storage/PdfReaderAppStorage.kt           # W2-B
├── ui/reader/ReaderMusicConfigState.kt           # W1 (novo)
├── ui/reader/ReaderIntent.kt                     # W1
├── ui/reader/ReaderViewState.kt                  # W1
├── ui/reader/ReaderSideEffect.kt                 # W1
├── ui/reader/PdfMusicConfigLayoutSpec.kt         # W2-C (novo)
├── ui/components/PdfMusicConfigSheet.kt          # W2-C (novo)
├── ui/components/MusicModeBadge.kt               # W2-C (novo)
├── ui/reader/ReaderViewModel.kt                  # W3
├── ui/components/PdfDocumentViewport.kt          # W3
├── ui/components/AdaptiveReaderScaffold.kt       # W3
├── ui/components/SpeedSelectorControl.kt         # W3
├── ui/components/FloatingAutoScrollOverlay.kt    # W3
└── MainActivity.kt                               # W3
```

**Structure Decision**: segue a Clean Architecture/MVI existente — modelos e regras puras em `core/*`, persistência em `core/storage` + `core/backup`, estado/intents em `ui/reader`, composables em `ui/components`.

## Phase 0 — Research

Ver [research.md](./research.md) (R-01..R-10). Nenhum `NEEDS CLARIFICATION` remanescente.

## Phase 1 — Design & Contracts

- [data-model.md](./data-model.md): entidades, tabela v3, estados e transições.
- [contracts/bpm-scroll-contract.md](./contracts/bpm-scroll-contract.md): assinaturas e semântica normativa por fatia, com exemplos numéricos obrigatórios.
- [quickstart.md](./quickstart.md): roteiro de validação automatizada e manual (CA-01..CA-13).

## Key Architectural Decisions

1. **Schema v3 aditivo** (R-02): tabela `pdf_music_configs` com cascata; migração `CREATE TABLE IF NOT EXISTS` dentro da transação de `migrateSchema`; nenhum dado existente é tocado (RN-08, CA-10).
2. **Distância rolável na unidade do motor** (R-03, C-03): soma determinística de alturas de página a partir da largura do viewport e das proporções, menos a altura do viewport. Zoom por `graphicsLayer` não altera essa distância, preservando a duração; rotação/redimensionamento sim.
3. **Faixa computada `[1, 500]` separada da manual `[10, 500]`** (R-04, C-04): novo `setComputedVelocity`, sem tocar nos caminhos manuais.
4. **Mesclagem de backup por `updated_at`** (R-08, C-10): política pura reaproveitando o `documentIdRemap` do `BackupMerger`; Substituir troca tudo; backups v1/v2 → `MANUAL`.
5. **Convivência com manual** (R-10, C-06): transição centralizada no VM; slider, `−`/`+`, presets, teclado e "restaurar global" mudam o modo para `MANUAL` sem apagar parâmetros; velocidade calculada nunca é gravada como global (C-05).
6. **Rascunho no ViewState** (C-08): sobrevive a rotação com o modal aberto; prévia usa o mesmo motor puro do leitor.

## Execution Strategy (Waves)

- **Wave 1** — 1 fatia sequencial: contratos compartilhados (modelos, interface de repositório, schema v3, motor `[1, 500]`, `BackupModels`, MVI do leitor). Integrada na branch da feature antes da Wave 2.
- **Wave 2** — 3 fatias paralelas `[P]` com arquivos 100% disjuntos, cada uma numa worktree filha:
  - **2A Motor puro** (`core/music` cálculo + Tap Tempo + validação + testes);
  - **2B Persistência & Backup** (`SqliteMusicConfigRepository`, store, app storage, merger/validator/repository + testes);
  - **2C UI Neo-Brutalism** (modal, badge, layout spec, formatter + testes).
- **Wave 3** — 1 fatia sequencial: merge das 3 branches, wiring em `ReaderViewModel`/`PdfDocumentViewport`/`AdaptiveReaderScaffold`/painéis/`MainActivity`, testes de VM e instrumentação, Quality Gate completo.

Detalhes e propriedade de arquivos em [tasks.md](./tasks.md).

## Risks

| Risco | Mitigação |
|-------|-----------|
| Falha de compilação de testes existentes que constroem `BackupPayload`/`BackupSummary`/`PdfDocumentStore` fakes | Novos campos/métodos com valores padrão; fakes de teste herdam defaults |
| `ReaderViewModel` (1461 linhas) cresce demais | Lógica de cálculo fica no motor puro; VM só orquestra |
| Medição de viewport antes do primeiro layout (`0×0`) | `ScrollGeometry.isMeasured` adia o cálculo |
| Recalcular a cada frame de pinça | VM recalcula só em `SetZoomScale` (emitido ao fim do gesto) e em `onSizeChanged` |

## Complexity Tracking

Nenhuma violação da constituição a justificar.
