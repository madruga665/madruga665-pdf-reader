# Tasks: Reorganização da Tela Inicial (`HomeScreen`)

**Input**: Design documents from `/specs/009-home-screen-reorganization/`  
**Prerequisites**: [plan.md](plan.md) (required), [spec.md](spec.md) (required)  
**Porte**: `pequena` | **Harness**: `agy`

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Pode executar em paralelo (arquivos distintos, sem dependência)
- **[Story]**: História de usuário correspondente (`US1`, `US2`, `US3`)

---

## Phase 1: Preparação e Isolamento Git

**Purpose**: Garantir branch limpa a partir de `origin/main` sem interferir nas alterações locais pré-existentes.

- [X] T001 Verificar `git status -sb` e criar/preparar a branch `009-home-screen-reorganization` a partir de `origin/main` (`5467ffd`), isolando e preservando intactos os 4 arquivos locais pré-existentes não relacionados (`ReaderScreenTest.kt`, `ScrollConfiguration.kt`, `SpeedSelectorControl.kt`, `ScrollConfigurationTest.kt`) sem incluí-los na branch ou no commit.

---

## Phase 2: Política de Layout e Ordem das Seções (TDD — US1 & US2)

**Goal**: Isolar em Kotlin puro e validar na JVM a regra de colunas (`Compact` → 1, `Medium`/`Expanded` → 2), a ordem fixa das seções (`FAVORITE_FOLDERS` antes de `RECENT_DOCUMENTS`) e as métricas de espaçamento seguro.

**Independent Test**: `./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.ui.home.HomeLayoutPolicyTest"`

> **NOTE: Escrever os testes unitários ANTES da implementação (TDD — Constituição III)**

- [X] T002 [US1] [US2] Criar testes unitários JVM em `app/src/test/java/com/madruga665/pdfreader/ui/home/HomeLayoutPolicyTest.kt` cobrindo `recentColumnsFor` (`Compact -> 1`, `Medium -> 2`, `Expanded -> 2`), `visibleSections` (ambas com pastas antes de recentes, apenas pastas, apenas recentes, ambas vazias) e `metricsFor` (padding lateral/superior, `bottomPadding >= 96.dp`, `sectionTopSpacing > 0.dp`); executar e confirmar falha inicial antes da implementação.
- [X] T003 [US1] [US2] Implementar `HomeSection`, `HomeLayoutMetrics` e `HomeLayoutPolicy` em `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeLayoutSpec.kt`; executar `./gradlew testDebugUnitTest --tests "com.madruga665.pdfreader.ui.home.HomeLayoutPolicyTest"` e confirmar 100% verde.

---

## Phase 3: Reorganização da Tela Inicial (`HomeScreen`) (US1, US2 & US3)

**Goal**: Unificar a `HomeScreen` em um único `LazyVerticalGrid` com Pastas Favoritas no topo, Documentos Recentes verticais (1 col celular / 2 cols tablet), sem `LazyRow`, sem espaçamento morto em seções únicas e com área segura acima dos FABs.

**Independent Test**: Compilar com `./gradlew assembleDebug` e confirmar por `rg` ausência de `LazyRow` / `LazyColumn` em `HomeScreen.kt`.

- [X] T004 [US1] [US2] [US3] Refatorar `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeScreen.kt`: substituir `CompactHomeContent` e `ExpandedHomeContent` por `HomeContentGrid` usando um único `LazyVerticalGrid(columns = GridCells.Fixed(metrics.columns), state = rememberLazyGridState())` dirigido por `HomeLayoutPolicy`, com `SectionHeader` usando `GridItemSpan(maxLineSpan)`, `Modifier.padding(top = if (index > 0) metrics.sectionTopSpacing else 0.dp)`, `RecentDocumentCard` com `Modifier.fillMaxWidth()`, `bottomPadding = 104.dp`, chaves estáveis prefixadas (`"folder_..."`, `"recent_..."`), `testTag`s (`home_content_grid`, `home_section_favorite_folders`, `home_section_recent_documents`, `favorite_folder_card_<treeUri>`, `recent_document_card_<idOuUri>`, `home_open_pdf_fab`) e remoção dos imports não utilizados (`LazyColumn`, `LazyRow`, `androidx.compose.foundation.lazy.items`).
- [X] T005 [P] [US3] Adicionar `maxLines = 1` e `overflow = TextOverflow.Ellipsis` no `Text(text = "Restaurar PDF", ...)` em `app/src/main/java/com/madruga665/pdfreader/ui/components/RecentDocumentCard.kt` para evitar quebra/corte de texto em 2 colunas com fonte ampliada, preservando todo o restante do componente.

---

## Phase 4: Testes Instrumentados Compose (`HomeScreenTest`) (US1, US2 & US3)

**Goal**: Cobrir automaticamente todos os critérios visuais e comportamentais `CA-01`..`CA-08` em celular (`Compact`) e tablet (`Medium` / `Expanded` paisagem).

**Independent Test**: `./gradlew compileDebugAndroidTestKotlin` (e execução opcional com `./gradlew connectedDebugAndroidTest` se houver aparelho/emulador).

- [X] T006 [US1] [US2] Criar `app/src/androidTest/java/com/madruga665/pdfreader/ui/HomeScreenTest.kt` com testes Compose cobrindo `CA-01` (Pastas acima de Recentes em `Compact`), `CA-02` (Pastas acima de Recentes em `Medium` e `Expanded`), `CA-03` (4+ recentes em 1 coluna ocupando largura útil com rolagem vertical em `Compact`) e `CA-04` (5 recentes em `Expanded` 1024x768 com 2 cards por linha nas duas primeiras linhas e 5º card alinhado à esquerda com largura de meia linha na 3ª linha).
- [X] T007 [US1] [US3] Completar `app/src/androidTest/java/com/madruga665/pdfreader/ui/HomeScreenTest.kt` cobrindo `CA-05` (apenas recentes ou apenas pastas iniciando no `topPadding` padrão `16.dp` sem espaçamento morto), `CA-06` (`HomeEmptyState` quando tudo vazio), `CA-07` (ações de abrir PDF disponível, `"Restaurar PDF"` em indisponível, remover recente, abrir pasta e `"Unpin folder"` em 1 e 2 colunas, nos temas claro e escuro) e `CA-08` (após rolar até o fim da lista, botão `"Restaurar PDF"` do último card permanece visível e clicável acima de `home_open_pdf_fab`).

---

## Phase 5: Validação Final e Higiene

**Purpose**: Garantir conformidade com a Constituição, build/testes verdes e repositório pronto para Code Review.

- [X] T008 Verificar ausência de `LazyRow` e `LazyColumn` em `HomeScreen.kt` executando `rg -n "LazyRow|LazyColumn" app/src/main/java/com/madruga665/pdfreader/ui/home/HomeScreen.kt` (esperado: 0 correspondências).
- [X] T009 Executar `./gradlew testDebugUnitTest` e confirmar 100% dos testes unitários passando (`CA-09`).
- [X] T010 Executar `./gradlew assembleDebug` e `./gradlew compileDebugAndroidTestKotlin` e confirmar compilação limpa sem erros (`CA-09`).
- [X] T011 Conferir `git status -sb` e `git diff` garantindo que apenas os arquivos da feature e `specs/009-home-screen-reorganization/` constam nas alterações da branch.
- [X] T012 Criar commit(s) semânticos limpos na branch `009-home-screen-reorganization` (sem push remoto e sem merge na `main`).
