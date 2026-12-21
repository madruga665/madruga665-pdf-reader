# Cross-Artifact Analysis: Configuração de Rolagem por BPM por PDF

**Date**: 2026-12-21  
**Artifacts**: PRD, `.specify/memory/constitution.md` (1.0.0), `spec.md`, `plan.md`, `research.md`, `data-model.md`, `contracts/bpm-scroll-contract.md`, `quickstart.md`, `tasks.md`

## Coverage

| Grupo | IDs no PRD | Em `spec.md` | Em `tasks.md` |
|-------|-----------|--------------|---------------|
| Regras de Negócio | RN-01..RN-09 (9) | 9/9 | 9/9 |
| Requisitos Funcionais | RF-01..RF-11 (11) | 11/11 | 11/11 |
| Não Funcionais | RNF-01..RNF-06 (6) | 6/6 | 6/6 |
| Critérios de Aceite | CA-01..CA-13 (13) | 13/13 | 13/13 |
| **Total** | **39** | **100%** | **100%** |

Fora de Escopo (seção 7 do PRD): reproduzido integralmente em `spec.md`; nenhuma tarefa implementa OMR, extração de texto, metrônomo, curvas de andamento ou configuração fora do leitor.

## Constitution

| Princípio | Resultado |
|-----------|-----------|
| I. Performance | ✅ velocidade via `StateFlow`, sem reinício do loop de frames; SQLite no driver em IO |
| II. Core desacoplado | ✅ `core/music` e `MusicConfigMergePolicy` sem `android.*` |
| III. TDD | ✅ toda tarefa de implementação é precedida por tarefa de teste na mesma fatia |
| IV. Responsivo/acessível | ✅ `contentDescription`, `imePadding`, política por `WindowWidthSizeClass`, atalhos preservados |
| V. Recuperação de erros | ✅ `sanitizeOrNull`, backups antigos, distância zero |

**Violações: 0.**

## File Overlap

Verificação automática dos blocos "Arquivos (exclusivos)" de `tasks.md`:

- 2A ∩ 2B = ∅, 2A ∩ 2C = ∅, 2B ∩ 2C = ∅ → **0 sobreposições intra-onda**.
- `ReaderViewModel.kt` aparece em Wave 1 (apenas ramos no-op exigidos pela exaustividade do `when`) e Wave 3 — ondas sequenciais.
- Todo arquivo marcado como alterado existe no repositório; todo arquivo novo não existe.

## Findings corrigidos antes do commit

| # | Severidade | Achado | Correção |
|---|-----------|--------|----------|
| A1 | Alta | `MusicConfigDraft/Field/Error` estavam em `ui/reader`, mas o validador puro (`core/music`) depende deles | Movidos para `core/music/MusicScrollModels.kt` (data-model §6) |
| A2 | Alta | Adicionar intents a `ReaderIntent` quebra a compilação do `when` exaustivo em `ReaderViewModel.onIntent` durante a Wave 2 | T009 adiciona ramos no-op na Wave 1; matriz de propriedade atualizada |
| A3 | Média | Ícone do botão dependia de "verificar dependência" | `material-icons-extended` confirmado em `app/build.gradle.kts`; `Icons.Default.MusicNote` fixado |
| A4 | Média | `ScrollConfiguration`/`DefaultAutoScrollEngine` rejeitam `< 10 px/s`, contradizendo RN-03 `[1, 500]` | `setComputedVelocity` + `MIN_COMPUTED_VELOCITY_PX_PER_SEC` (C-04, T006/T007) |
| A5 | Média | Unidade da "distância rolável" ambígua com zoom por `graphicsLayer` | Fixada em pixels de layout do `LazyColumn` (C-03, R-03) |

Nenhum achado pendente.
