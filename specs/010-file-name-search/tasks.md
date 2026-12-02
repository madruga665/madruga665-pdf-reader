---

description: "Dependency-ordered task list for Busca por Nome de Arquivo (Recentes e Pasta Favoritada)"
---

# Tasks: Busca por Nome de Arquivo (Recentes e Pasta Favoritada)

**Input**: Design documents from `/specs/010-file-name-search/`  
**Prerequisites**: `plan.md`, `spec.md`, `research.md`, `data-model.md`, `contracts/home-search-contract.md`, `quickstart.md`

**Tests**: Obrigatórios pela Constituição do projeto (Princípio III — TDD). Testes unitários JVM e testes de interface Compose devem ser criados e validados antes/junto às entregas de cada história.

**Organization**: Tarefas agrupadas por fase e por User Story (`US1`, `US2`, `US3`) para permitir entrega incremental e validação independente.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Pode executar em paralelo (arquivos distintos, sem dependência de tarefa incompleta)
- **[Story]**: História de usuário correspondente (`[US1]`, `[US2]`, `[US3]`)
- Todos os caminhos são relativos à raiz do repositório (`app/src/...`)

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Confirmar a linha de base de compilação e testes antes das alterações.

- [X] T001 Verificar baseline dos testes unitários JVM existentes executando `./gradlew testDebugUnitTest` na raiz do repositório

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Construir o motor Kotlin puro de busca por nome de arquivo e os componentes Neo-Brutalism compartilhados que sustentam US1, US2 e US3.

**⚠️ CRITICAL**: Nenhuma User Story deve iniciar antes da conclusão desta fase.

- [X] T002 Criar testes unitários TDD para normalização e filtragem literal (case-insensitive, accent-insensitive, trim, caracteres especiais, preservação de ordem e lista com 500 itens) em `app/src/test/java/com/madruga665/pdfreader/core/home/FileNameSearchFilterTest.kt`
- [X] T003 Implementar o motor Kotlin puro `FileNameSearchFilter` (`normalize`, `matches`, `filterByFileName`, `filterRecents`, `filterFolderPdfs`) em `app/src/main/java/com/madruga665/pdfreader/core/home/FileNameSearchFilter.kt` e validar com `./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.core.home.FileNameSearchFilterTest"`
- [X] T004 [P] Criar componente reutilizável `NeobrutalistSearchField` (com ícone de lupa, `BasicTextField` estilizado no tema Neo-Brutalism claro/escuro, foco automático configurável e botão interno de limpar texto / fechar quando vazio) em `app/src/main/java/com/madruga665/pdfreader/ui/components/NeobrutalistSearchField.kt`
- [X] T005 [P] Adicionar slot opcional `headerAction: (@Composable () -> Unit)? = null` ao cabeçalho de `NeobrutalistDialog` preservando compatibilidade com todos os diálogos existentes em `app/src/main/java/com/madruga665/pdfreader/ui/components/NeobrutalistPrimitives.kt`

**Checkpoint**: Motor puro `FileNameSearchFilter` testado na JVM e primitivas UI prontas — implementação das User Stories desbloqueada.

---

## Phase 3: User Story 1 - Busca por nome nos documentos recentes (Priority: P1) 🎯 MVP

**Goal**: Permitir abrir a busca via ícone de lupa no cabeçalho da seção `"Jump Back In"`, filtrar documentos recentes em tempo real por nome de arquivo, exibir contagem filtrada (`X/Y`), tratar estado sem correspondência, limpar/fechar a busca e preservar todas as ações dos cards e a seção de Pastas Favoritas.

**Independent Test**: Executar testes unitários de estado de busca de recentes em `HomeViewModelTest` e testes Compose em `HomeScreenTest` validando lupa, filtragem, badge `X/Y`, estado vazio de busca sem disparar `HomeEmptyState`, limpeza/fechamento e ações (abrir, remover, restaurar PDF).

### Tests for User Story 1 (TDD) ⚠️

- [X] T006 [US1] Escrever testes unitários TDD em `app/src/test/java/com/madruga665/pdfreader/ui/home/HomeViewModelTest.kt` cobrindo `ToggleRecentsSearch`, `UpdateRecentsSearchQuery`, `CloseRecentsSearch`, `filteredRecentDocuments`, `hasActiveRecentsQuery` e reset quando `recentDocuments` fica vazio

### Implementation for User Story 1

- [X] T007 [US1] Adicionar intents `ToggleRecentsSearch`, `UpdateRecentsSearchQuery` e `CloseRecentsSearch` em `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeIntent.kt`
- [X] T008 [US1] Adicionar campos `isRecentsSearchVisible: Boolean = false`, `recentsSearchQuery: String = ""` e propriedades derivadas `hasActiveRecentsQuery` e `filteredRecentDocuments` em `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeViewState.kt`
- [X] T009 [US1] Implementar handlers de busca dos recentes e reset quando `recentDocuments` fica vazio em `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeViewModel.kt`
- [X] T010 [US1] Integrar lupa (`recents_search_toggle`), badge dinâmico (`recents_count_badge`), `NeobrutalistSearchField` em `GridItemSpan(maxLineSpan)` (`recents_search_input`, `recents_search_clear`), lista filtrada e card de nenhum resultado (`recents_search_empty`) na seção `"Jump Back In"` em `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeScreen.kt`
- [X] T011 [US1] Adicionar testes de interface Compose para busca nos documentos recentes (lupa, filtragem parcial/acentos, estado vazio mantendo Pastas Favoritas visíveis, limpar/fechar e ações em itens filtrados) em `app/src/androidTest/java/com/madruga665/pdfreader/ui/HomeScreenTest.kt`

**Checkpoint**: User Story 1 completamente funcional e validável de forma independente.

---

## Phase 4: User Story 2 - Busca por nome nos arquivos da pasta favoritada (Priority: P1)

**Goal**: Permitir abrir a busca via ícone de lupa no cabeçalho do diálogo `FolderContentsDialog`, filtrar PDFs da pasta ativa em tempo real por nome de arquivo, exibir estado sem correspondência distinto de pasta vazia, abrir PDFs filtrados e reiniciar a busca ao fechar, trocar ou desafixar a pasta.

**Independent Test**: Executar testes unitários de busca de pasta e independência entre escopos em `HomeViewModelTest` e testes Compose em `HomeScreenTest` validando lupa oculta durante loading/pasta vazia, filtragem no diálogo, estado vazio de busca, abertura de PDF filtrado e reset ao fechar/trocar pasta.

### Tests for User Story 2 (TDD) ⚠️

- [X] T012 [US2] Escrever testes unitários TDD em `app/src/test/java/com/madruga665/pdfreader/ui/home/HomeViewModelTest.kt` cobrindo `ToggleFolderSearch`, `UpdateFolderSearchQuery`, `CloseFolderSearch`, `filteredActiveFolderPdfs`, independência entre busca de recentes e busca de pasta, e reset ao fechar (`SelectFolder(null)`), trocar de pasta, falhar leitura da pasta ou desafixar pasta ativa (`RemoveFolder`)

### Implementation for User Story 2

- [X] T013 [US2] Adicionar intents `ToggleFolderSearch`, `UpdateFolderSearchQuery` e `CloseFolderSearch` em `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeIntent.kt`
- [X] T014 [US2] Adicionar campos `isFolderSearchVisible: Boolean = false`, `folderSearchQuery: String = ""` e propriedades derivadas `hasActiveFolderQuery` e `filteredActiveFolderPdfs` em `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeViewState.kt`
- [X] T015 [US2] Implementar handlers de busca da pasta favoritada e resets em `selectFolder` e `removeFolder` em `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeViewModel.kt`
- [X] T016 [US2] Atualizar `FolderContentsDialog` com botão de lupa no `headerAction` (`folder_search_toggle`, visível apenas quando `!isLoading && pdfList.isNotEmpty()`), `NeobrutalistSearchField` fixo acima da lista (`folder_search_input`, `folder_search_clear`), filtragem de PDFs e caixa de nenhum resultado encontrado (`folder_search_empty`) em `app/src/main/java/com/madruga665/pdfreader/ui/components/FolderContentsDialog.kt`
- [X] T017 [US2] Conectar os parâmetros e intents de busca da pasta favoritada na chamada de `FolderContentsDialog` em `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeScreen.kt`
- [X] T018 [US2] Adicionar testes de interface Compose para busca em `FolderContentsDialog` (visibilidade da lupa, filtragem, estado sem correspondência vs pasta vazia, clique em PDF filtrado e limpeza) em `app/src/androidTest/java/com/madruga665/pdfreader/ui/HomeScreenTest.kt`

**Checkpoint**: User Stories 1 e 2 funcionando independentemente sem interferência mútua.

---

## Phase 5: User Story 3 - Experiência consistente e responsiva em celulares e tablets (Priority: P2)

**Goal**: Garantir layout íntegro, acessível e sem cortes dos controles de busca tanto em `WindowWidthSizeClass.Compact` (1 coluna) quanto em `WindowWidthSizeClass.Medium`/`Expanded` (2 colunas) e dentro de `FolderContentsDialog` sob temas claro e escuro.

**Independent Test**: Validar testes Compose em `HomeScreenTest` cobrindo largura total do campo de busca de recentes em `Compact` e `Expanded` (preservando 1 vs 2 colunas nos resultados filtrados) e integridade visual do diálogo com busca ativa.

### Tests & Verification for User Story 3

- [X] T019 [US3] Adicionar testes Compose responsivos em `app/src/androidTest/java/com/madruga665/pdfreader/ui/HomeScreenTest.kt` validando campo de busca de recentes em largura cheia e resultados filtrados em 1 coluna (`Compact`) e 2 colunas (`Expanded`) sem sobreposição de cabeçalho ou botões do diálogo
- [X] T020 [US3] Revisar acessibilidade (`contentDescription`, espaçamento de toque `>= 40.dp`, `maxLines = 1` + `TextOverflow.Ellipsis`) e contraste nos temas claro e escuro (Catppuccin Mocha) em `app/src/main/java/com/madruga665/pdfreader/ui/components/NeobrutalistSearchField.kt`, `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeScreen.kt` e `app/src/main/java/com/madruga665/pdfreader/ui/components/FolderContentsDialog.kt`

**Checkpoint**: Todas as User Stories (`US1`, `US2`, `US3`) atendidas e responsivas em celular e tablet.

---

## Phase 6: Polish & Cross-Cutting Concerns

**Purpose**: Validação final de qualidade, compilação completa e verificação de regressão conforme `quickstart.md`.

- [X] T021 Executar suíte completa de testes unitários JVM (`./gradlew testDebugUnitTest`) e confirmar 100% de aprovação
- [X] T022 Executar build completo de depuração e compilação dos testes instrumentados (`./gradlew assembleDebug compileDebugAndroidTestKotlin`) e confirmar código de saída `0`
- [X] T023 Executar validação final contra `specs/010-file-name-search/quickstart.md` e verificar se todos os critérios de `specs/010-file-name-search/spec.md` foram atendidos

---

## Dependencies & Execution Order

### Phase Dependencies

- **Phase 1 (Setup)**: Sem dependências — executa primeiro.
- **Phase 2 (Foundational)**: Depende de Phase 1 — bloqueia US1, US2 e US3.
  - `T002 → T003` (TDD do filtro puro).
  - `T004` e `T005` podem rodar em paralelo (`[P]`) entre si e com `T002/T003`.
- **Phase 3 (US1 - Recentes)**: Depende de Phase 2 (`T003`, `T004`).
  - `T006` (TDD) → `T007`, `T008`, `T009` → `T010` → `T011`.
- **Phase 4 (US2 - Pasta Favoritada)**: Depende de Phase 2 (`T003`, `T004`, `T005`) e modifica os mesmos arquivos MVI de `US1`, executando sequencialmente após `T007`–`T010`.
  - `T012` (TDD) → `T013`, `T014`, `T015` → `T016` → `T017` → `T018`.
- **Phase 5 (US3 - Responsividade e Polimento Visual)**: Depende de Phase 3 e Phase 4.
- **Phase 6 (Polish & Verification)**: Depende de Phase 5.

### Parallel Opportunities

- Em Phase 2: `T004` (`NeobrutalistSearchField.kt`) e `T005` (`NeobrutalistPrimitives.kt`) podem ser executadas em paralelo com `T002`/`T003` (`FileNameSearchFilter`).
- Em Phase 4: `T016` (`FolderContentsDialog.kt`) pode avançar assim que `T004` e `T005` estiverem prontos.

### Implementation Strategy

1. **MVP First (US1)**: Completar Phase 1 + Phase 2 + Phase 3 garante busca completa nos Documentos Recentes.
2. **Full Feature Delivery (US1 + US2 + US3)**: Completar Phase 4 + Phase 5 + Phase 6 entrega ambos os pontos solicitados pelo usuário com paridade responsiva e validação completa.
