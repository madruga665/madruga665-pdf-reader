# Implementation Plan: Busca por Nome de Arquivo (Recentes e Pasta Favoritada)

**Branch**: `010-file-name-search` | **Date**: 2026-12-01 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/010-file-name-search/spec.md`

## Summary

Adicionar busca em tempo real por nome de arquivo em dois escopos independentes: (1) botão de lupa no cabeçalho da seção **Documentos Recentes** ("Jump Back In") da `HomeScreen` e (2) botão de lupa no cabeçalho do diálogo de arquivos da **Pasta Favoritada** (`FolderContentsDialog`). A lógica de normalização (case-insensitive, accent-insensitive, trim e substring literal) será isolada no módulo Kotlin puro `FileNameSearchFilter`, integrada ao fluxo MVI (`HomeIntent` → `HomeViewModel` → `HomeViewState`) e apresentada com um componente reutilizável `NeobrutalistSearchField` fiel ao tema Neo-Brutalism (claro e escuro) em smartphones e tablets.

## Technical Context

**Language/Version**: Kotlin 2.4.0 (JVM target 17)  
**Primary Dependencies**: Jetpack Compose, Material 3, Material Icons Extended/Default (`Icons.Default.Search`, `Icons.Default.Close`), Compose Material 3 WindowSizeClass, Kotlinx Coroutines  
**Storage**: N/A (estado de busca é transitório em memória; repositórios SQLite/SAF existentes permanecem inalterados)  
**Testing**: JUnit 4 + MockK + Turbine + Kotlinx Coroutines Test (JVM unit tests) e Jetpack Compose UI Test (`HomeScreenTest` em `androidTest`)  
**Target Platform**: Android (Smartphones, Dobráveis e Tablets)  
**Project Type**: Mobile app (Android nativo, módulo único `:app`)  
**Performance Goals**: Filtragem instantânea (<16 ms por tecla para 500+ arquivos) sem I/O ou recomposições desnecessárias, mantendo 60fps  
**Constraints**: Sem alteração de schema SQLite, sem scroll vertical aninhado na `HomeScreen`, preservação integral das ações dos cards e compatibilidade total com `WindowWidthSizeClass` Compact/Medium/Expanded e temas claro/escuro  
**Scale/Scope**: 2 pontos de busca independentes (seção de recentes + diálogo da pasta favoritada), 1 filtro Kotlin puro reutilizável, 1 componente Compose reutilizável e cobertura TDD unitária + UI

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Princípio da Constituição | Status | Justificativa / Verificação |
|---|---|---|
| **I. Smooth & Predictable Rendering (Performance First)** | PASS | Filtragem em memória pura O(n) sobre listas já carregadas, sem chamadas I/O ou bloqueio de main thread; mantém `LazyVerticalGrid` único na `HomeScreen` e `LazyColumn` virtualizada no `FolderContentsDialog`. |
| **II. Modular & Engine-Agnostic Core (Library-First)** | PASS | Toda lógica de normalização e correspondência por nome de arquivo vive em `FileNameSearchFilter` (Kotlin puro em `core/home`), sem dependência do Android framework. |
| **III. Test-First & Quality Gates (NON-NEGOTIABLE)** | PASS | TDD aplicado: criar e executar testes unitários de `FileNameSearchFilterTest` e `HomeViewModelTest` antes da implementação, além de testes de interface Compose em `HomeScreenTest`. |
| **IV. Responsive & Accessible Reader Experience** | PASS | Controles de lupa com `contentDescription` claros, áreas de toque adequadas, campo de busca em largura total (`GridItemSpan(maxLineSpan)` nos recentes em 1 e 2 colunas) e cabeçalho/lista responsivos no diálogo em celulares e tablets. |
| **V. Observability & Graceful Error Recovery** | PASS | Busca usa substring literal (nunca lança exceção com caracteres especiais), trata listas vazias/em carregamento sem estados inválidos e preserva fluxos de PDFs indisponíveis (`Restaurar PDF`). |

*Reavaliação pós-design (Phase 1)*: Todos os gates permanecem **PASS**, sem violações ou desvios arquiteturais.

## Project Structure

### Documentation (this feature)

```text
specs/010-file-name-search/
├── spec.md                              # Especificação funcional
├── checklists/
│   └── requirements.md                  # Checklist de qualidade da spec
├── plan.md                              # Este arquivo
├── research.md                          # Decisões técnicas e alternativas
├── data-model.md                        # Entidades, propriedades derivadas e transições
├── contracts/
│   └── home-search-contract.md          # Contrato MVI e tags/comportamentos de UI
├── quickstart.md                        # Guia de validação automatizada e manual
└── tasks.md                             # Criado na etapa /speckit-tasks
```

### Source Code (repository root)

```text
app/src/main/java/com/madruga665/pdfreader/
├── core/home/
│   └── FileNameSearchFilter.kt          # [NEW] Motor puro Kotlin de normalização e filtragem
├── ui/components/
│   ├── NeobrutalistPrimitives.kt        # [MOD] Adicionar headerAction opcional em NeobrutalistDialog
│   ├── NeobrutalistSearchField.kt       # [NEW] Campo de busca reutilizável estilo Neo-Brutalism
│   └── FolderContentsDialog.kt          # [MOD] Lupa no cabeçalho, campo de busca, filtragem e estado vazio de busca
└── ui/home/
    ├── HomeIntent.kt                    # [MOD] Intents de busca de recentes e pasta favoritada
    ├── HomeViewState.kt                 # [MOD] Estado de busca e propriedades filtradas derivadas
    ├── HomeViewModel.kt                 # [MOD] Handlers de busca e regras de reset
    └── HomeScreen.kt                    # [MOD] Lupa no SectionHeader de recentes, campo full-span, badge X/Y, estado vazio e wiring do FolderContentsDialog

app/src/test/java/com/madruga665/pdfreader/
├── core/home/
│   └── FileNameSearchFilterTest.kt      # [NEW] Testes unitários JVM do filtro puro
└── ui/home/
    └── HomeViewModelTest.kt             # [MOD] Testes unitários JVM das transições MVI de busca

app/src/androidTest/java/com/madruga665/pdfreader/ui/
└── HomeScreenTest.kt                    # [MOD] Testes Compose UI (recentes Compact/Expanded + pasta favoritada)
```

**Structure Decision**: Reutiliza a estrutura de módulo único Android `:app` seguindo Clean Architecture + MVI já consolidada nas specs `002`, `005`, `008` e `009`, colocando a regra de negócio pura em `core/home/` e os componentes visuais/estado em `ui/components/` e `ui/home/`.

## Complexity Tracking

Nenhuma violação da Constituição foi introduzida; tabela não aplicável.
