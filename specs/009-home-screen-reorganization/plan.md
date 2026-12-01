# Implementation Plan: Reorganização da Tela Inicial (`HomeScreen`)

**Branch**: `009-home-screen-reorganization` | **Date**: 2026-12-01 | **Spec**: [spec.md](spec.md)  
**Porte**: `pequena` | **Harness**: `agy`  
**Input**: Especificação funcional `/specs/009-home-screen-reorganization/spec.md`

---

## Summary

Substituir os dois layouts atuais da `HomeScreen.kt` (`CompactHomeContent` baseado em `LazyColumn` + `LazyRow` e `ExpandedHomeContent` baseado em `LazyVerticalGrid(GridCells.Adaptive(320.dp))` + `LazyRow`) por um único componente virtualizado **`HomeContentGrid`** apoiado em `LazyVerticalGrid(columns = GridCells.Fixed(metrics.columns))` e dirigido por uma política pura em Kotlin (**`HomeLayoutPolicy`** em `HomeLayoutSpec.kt`). A mudança coloca `"Favorite Folders"` sempre acima de `"Jump Back In"`, elimina o carrossel horizontal dos recentes e garante exatamente 1 coluna no celular (`Compact`) e 2 colunas no tablet (`Medium` e `Expanded`), preservando o tema Neo-Brutalism, todas as ações dos cards e área segura de `104.dp` acima do `FAB`.

---

## Technical Context

**Language/Version**: Kotlin `2.4.0` (JVM target `17` via `app/build.gradle.kts`; wrapper Gradle usa JDK 21)  
**Primary Dependencies**: Jetpack Compose (BOM `2024.11.00`), Material 3, `androidx.compose.material3:material3-window-size-class` (`WindowWidthSizeClass`), Neo-Brutalism Theme (`NeobrutalismTheme`, `NeobrutalismMetrics`)  
**Storage**: SQLite local (`pdf_reader.db`) — **sem alterações**  
**Testing**: JUnit `4.13.2`, MockK `1.13.13`, Coroutines Test `1.9.0`, Compose UI Test (`androidx.compose.ui:ui-test-junit4`)  
**Target Platform**: Android (`minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`) — Smartphones, Dobráveis e Tablets  
**Project Type**: Aplicativo Android nativo (MVI: `Intent` → `ViewModel` → `ViewState` / `SideEffect`)  
**Performance Goals**: Rolagem vertical única a 60fps com virtualização via `LazyVerticalGrid`, chaves estáveis e zero contêineres roláveis aninhados na mesma orientação  
**Constraints**: Preservar 100% das ações existentes, contraste WCAG e tema Neo-Brutalism (claro e Catppuccin Mocha escuro); respeitar git working tree limpo para a branch da feature  
**Scale/Scope**: Mudança localizada na camada de apresentação da `HomeScreen` (`HomeLayoutSpec.kt`, `HomeScreen.kt`, ajuste defensivo mínimo em `RecentDocumentCard.kt`) + testes unitários e Compose UI

---

## Constitution Check

*Referência: `.specify/memory/constitution.md` (v1.0.0)*

| Princípio | Avaliação | Evidência / Decisão |
|---|---|---|
| **I. Smooth & Predictable Rendering** | **PASS** | Um único `LazyVerticalGrid` virtualiza toda a `HomeScreen` sem `LazyColumn`/`LazyVerticalGrid` aninhados e sem `LazyRow`; itens usam chaves estáveis prefixadas (`"folder_..."`, `"recent_..."`). |
| **II. Modular & Engine-Agnostic Core** | **PASS** | `HomeLayoutPolicy`, `HomeSection` e `HomeLayoutMetrics` ficam isolados em arquivo Kotlin puro (`HomeLayoutSpec.kt`), testáveis na JVM sem emulador nem dependências de UI complexas. |
| **III. Test-First & Quality Gates (NON-NEGOTIABLE)** | **PASS** | Testes unitários em `HomeLayoutPolicyTest.kt` são escritos antes da refatoração de `HomeScreen.kt`, acompanhados por testes Compose em `HomeScreenTest.kt` cobrindo `CA-01`..`CA-08` e gates `./gradlew testDebugUnitTest` + `./gradlew assembleDebug`. |
| **IV. Responsive & Accessible Reader Experience** | **PASS** | Adaptação por `WindowWidthSizeClass`: `Compact` → 1 coluna; `Medium`/`Expanded` → 2 colunas fixas; `rememberLazyGridState()` preserva rolagem em rotação/resize; contraste WCAG e `NeobrutalismTheme` mantidos. |
| **V. Observability & Graceful Error Recovery** | **PASS** | Estados de documento indisponível (`!isAvailable`), badge `"Arquivo indisponível"`, botão `"Restaurar PDF"`, remoção e mensagens de erro continuam idênticos na nova grade. |

---

## Architectural Decisions & Design

### 1. Um único `LazyVerticalGrid` com `GridCells.Fixed(metrics.columns)`

Em vez de manter duas funções separadas (`CompactHomeContent` e `ExpandedHomeContent`), ambas serão unificadas em `HomeContentGrid`:

- **Problema eliminado #1 (`GridCells.Adaptive(320.dp)`)**: Em tablets em paisagem ou telas `>= 1024.dp`, `GridCells.Adaptive(minSize = 320.dp)` criava 3 ou mais colunas, violando `RN-03` e `CA-04`. Usar `GridCells.Fixed(metrics.columns)` garante exatamente `1` coluna em `Compact` e `2` colunas em `Medium`/`Expanded` em qualquer orientação.
- **Problema eliminado #2 (`LazyRow` aninhado)**: A remoção completa do `LazyRow` em Documentos Recentes elimina rolagem lateral e respeita `RN-05` / `RNF-01`.
- **Comportamento natural para quantidade ímpar (`RN-04` / `CA-04`)**: No `LazyVerticalGrid(GridCells.Fixed(2))`, quando há 5 recentes, os itens 1..4 preenchem as duas primeiras linhas e o 5º item ocupa automaticamente apenas a 1ª coluna da 3ª linha com largura idêntica à metade útil da linha, sem esticar.
- **Quebra limpa entre seções**: Os `SectionHeader`s usam `span = { GridItemSpan(maxLineSpan) }`. Mesmo que existam 1 ou 3 pastas favoritas no tablet, o cabeçalho `"Jump Back In"` sempre inicia em uma nova linha inteira abaixo das pastas.
- **Estado de rolagem em redimensionamento (`RNF-03`)**: Como `Compact` e `Medium`/`Expanded` passam a renderizar o mesmo composable `HomeContentGrid` com `val gridState = rememberLazyGridState()`, a rotação ou mudança de classe de janela não destrói a árvore de composição do grid nem causa crash.

### 2. Política de Layout Pura (`HomeLayoutSpec.kt`)

Criar `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeLayoutSpec.kt`:

- **`enum class HomeSection { FAVORITE_FOLDERS, RECENT_DOCUMENTS }`**
- **`data class HomeLayoutMetrics`**:
  - `columns: Int`
  - `horizontalPadding: Dp`
  - `topPadding: Dp`
  - `bottomPadding: Dp`
  - `itemSpacing: Dp`
  - `sectionTopSpacing: Dp`
- **`object HomeLayoutPolicy`**:
  - `recentColumnsFor(windowWidthSizeClass: WindowWidthSizeClass): Int`
    - `WindowWidthSizeClass.Compact` → `1`
    - `WindowWidthSizeClass.Medium`, `WindowWidthSizeClass.Expanded` (e `else`) → `2`
  - `visibleSections(hasFavoriteFolders: Boolean, hasRecentDocuments: Boolean): List<HomeSection>`
    - Adiciona `HomeSection.FAVORITE_FOLDERS` primeiro se `hasFavoriteFolders`
    - Adiciona `HomeSection.RECENT_DOCUMENTS` depois se `hasRecentDocuments`
  - `metricsFor(windowWidthSizeClass: WindowWidthSizeClass): HomeLayoutMetrics`
    - Se `columns == 1` (`Compact`):
      - `horizontalPadding = 16.dp`, `topPadding = 16.dp`, `bottomPadding = 104.dp`, `itemSpacing = 12.dp`, `sectionTopSpacing = 12.dp`
    - Se `columns == 2` (`Medium`/`Expanded`):
      - `horizontalPadding = 24.dp`, `topPadding = 16.dp`, `bottomPadding = 104.dp`, `itemSpacing = 16.dp`, `sectionTopSpacing = 12.dp`

**Cálculo do espaçamento superior e inferior**:
- No loop de seções dentro de `HomeContentGrid`: `visibleSections.forEachIndexed { index, section -> ... }`. O `SectionHeader` recebe `Modifier.padding(top = if (index > 0) metrics.sectionTopSpacing else 0.dp)`. Assim, quando apenas uma seção existe (`index == 0`), **nenhum** `Spacer` morto ou padding extra é adicionado acima dela (`RN-02`, `RF-06`, `CA-05`).
- `contentPadding = PaddingValues(start = metrics.horizontalPadding, end = metrics.horizontalPadding, top = metrics.topPadding, bottom = metrics.bottomPadding)` garante `104.dp` de respiro no fim da lista (o `FAB` tem `56.dp` + `4.dp` sombra + `16.dp` margem inferior do `Scaffold` = `76.dp`, deixando ~`28.dp` extras acima do botão `"Open PDF"`).

### 3. Ajuste em `HomeScreen.kt` e `RecentDocumentCard.kt`

- **`HomeScreen.kt`**:
  - Remover `CompactHomeContent` e `ExpandedHomeContent` e os imports não utilizados (`LazyColumn`, `LazyRow`, `androidx.compose.foundation.lazy.items`).
  - Substituir o `if (windowWidthSizeClass == Compact) ... else ...` por chamada única a `HomeContentGrid(viewState, windowWidthSizeClass, onIntent)`.
  - Passar `modifier = Modifier.fillMaxWidth().testTag("recent_document_card_${recent.id.ifBlank { recent.uri }}")` para `RecentDocumentCard` (removendo `.width(264.dp)` e `.width(284.dp)` que fixavam largura de carrossel).
  - Passar `modifier = Modifier.fillMaxWidth().testTag("favorite_folder_card_${folder.treeUri}")` para `FavoriteFolderCard`.
  - Adicionar `testTag`s semânticos para verificação automatizada:
    - `home_content_grid` no `LazyVerticalGrid`
    - `home_section_favorite_folders` no `SectionHeader` de pastas favoritas
    - `home_section_recent_documents` no `SectionHeader` de recentes
    - `home_open_pdf_fab` no FAB (`NeobrutalistIconButton` / `NeobrutalistButton`)
- **`RecentDocumentCard.kt`**:
  - Ajuste mínimo defensivo no `Text(text = "Restaurar PDF", ...)` (linhas 158–161): adicionar `maxLines = 1` e `overflow = TextOverflow.Ellipsis` para evitar quebra em duas linhas em cards estreitos de 2 colunas com escala de fonte ampliada (`RF-05`, `CA-07`). Nenhuma outra alteração no card.
- **Arquivos preservados intactos**: `FavoriteFolderCard.kt`, `HomeEmptyState.kt`, `HomeViewModel.kt`, `HomeViewState.kt`, `HomeIntent.kt`, `HomeSideEffect.kt`, `MainActivity.kt`, pacotes `core/*` e `ui/theme/*`.

---

## Project Structure (Artefatos e Código Afetado)

### Documentation (`specs/009-home-screen-reorganization/`)

```text
specs/009-home-screen-reorganization/
├── spec.md              # Especificação funcional + rastreabilidade
├── plan.md              # Este plano técnico + roteiro de validação
└── tasks.md             # 12 tarefas ordenadas em TDD (T001..T012)
```

### Source Code Map (repository root)

```text
app/src/
├── main/java/com/madruga665/pdfreader/ui/
│   ├── components/
│   │   └── RecentDocumentCard.kt        # [MODIFICADO] maxLines = 1 + Ellipsis em "Restaurar PDF"
│   └── home/
│       ├── HomeLayoutSpec.kt            # [NOVO] HomeSection, HomeLayoutMetrics, HomeLayoutPolicy
│       └── HomeScreen.kt                # [MODIFICADO] HomeContentGrid único (LazyVerticalGrid)
├── test/java/com/madruga665/pdfreader/ui/home/
│   └── HomeLayoutPolicyTest.kt          # [NOVO] Testes JVM para colunas, ordem de seções e métricas
└── androidTest/java/com/madruga665/pdfreader/ui/
    └── HomeScreenTest.kt                # [NOVO] Testes Compose UI cobrindo CA-01..CA-08
```

---

## Armadilhas Críticas e Notas para Implementação (`agy`)

1. **Working tree local sujo na `main` (CRÍTICO)**:
   No commit base `5467ffd` (`origin/main`), o repositório local possui 4 alterações pré-existentes não relacionadas fora de escopo (`ReaderScreenTest.kt`, `ScrollConfiguration.kt`, `SpeedSelectorControl.kt` e `app/src/test/java/com/madruga665/pdfreader/core/model/ScrollConfigurationTest.kt`). **NÃO reverta, NÃO sobrescreva e NÃO inclua esses arquivos na branch/commit desta feature.** Crie a branch `009-home-screen-reorganization` a partir de `origin/main` em uma worktree limpa ou isole o trabalho e faça `git add` apenas dos arquivos desta entrega.
2. **Proibição de `LazyRow` ou rolagem vertical aninhada**:
   Confirmar após edição que `HomeScreen.kt` não possui nenhuma referência a `LazyRow` ou `LazyColumn`:
   ```bash
   rg -n "LazyRow|LazyColumn" app/src/main/java/com/madruga665/pdfreader/ui/home/HomeScreen.kt
   ```
   Saída esperada: `0` ocorrências.
3. **Sem alteração de dados ou strings existentes**:
   Manter `"Favorite Folders"`, `"Jump Back In"`, `"Open PDF"`, `"Unpin folder"`, `"Arquivo indisponível"` e `"Restaurar PDF"` exatamente como estão hoje, sem alterar SQLite, backup ou `HomeViewModel`.
4. **Java / Gradle Toolchain**:
   O wrapper `./gradlew` requer JDK 21 configurado no ambiente (`gradle/gradle-daemon-jvm.properties`).

---

## Estratégia de Validação e Roteiro Rápido (`CA-01`..`CA-09`)

### Comandos automatizados obrigatórios

```bash
cd /home/madruga665/Projetos/madruga665-pdf-reader

# 1. Testes unitários JVM (inclui HomeLayoutPolicyTest e toda a suíte existente)
./gradlew testDebugUnitTest

# 2. Compilação do APK de depuração
./gradlew assembleDebug

# 3. Compilação dos testes instrumentados Compose (inclui HomeScreenTest)
./gradlew compileDebugAndroidTestKotlin

# 4. Opcional quando houver dispositivo/emulador conectado (QA):
./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.madruga665.pdfreader.ui.HomeScreenTest
```

### Checklist funcional manual (QA — `CA-01`..`CA-09`)

1. **`CA-01` / `CA-02` (Ordem das seções)**: Com >= 1 pasta favorita e >= 2 recentes no celular (`Compact`) e no tablet (`Medium`/`Expanded`), confirmar `"Favorite Folders"` no topo e `"Jump Back In"` abaixo.
2. **`CA-03` (1 coluna celular)**: Com >= 4 recentes no celular, confirmar 1 card por linha ocupando a largura útil e rolagem vertical única (sem arraste horizontal).
3. **`CA-04` (2 colunas tablet)**: Com 5 recentes no tablet (retrato e paisagem), confirmar 2 cards por linha nas duas primeiras linhas e o 5º card à esquerda na 3ª linha com largura de meia linha.
4. **`CA-05` / `CA-06` (Parcial e Vazio)**: Testar apenas recentes (0 pastas), apenas pastas (0 recentes) e ambos vazios (`HomeEmptyState`) — confirmar ausência de espaçamento morto superior.
5. **`CA-07` / `CA-08` (Ações, indisponível e FAB)**: Abrir PDF disponível, remover recente, acionar `"Restaurar PDF"` no último item indisponível após rolar até o final da lista (verificando clique livre acima do `FAB`), abrir pasta favorita e `"Unpin folder"` nos temas claro e escuro.
6. **`CA-09` (Build e testes)**: Confirmar passagem integral de `./gradlew testDebugUnitTest` e `./gradlew assembleDebug`.
