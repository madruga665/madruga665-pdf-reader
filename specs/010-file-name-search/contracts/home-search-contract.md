# UI & Intent Contract: Busca por Nome de Arquivo

**Feature**: `010-file-name-search`  
**Date**: 2026-12-01

## 1. `HomeIntent` Contract

Novos intents adicionados a `com.madruga665.pdfreader.ui.home.HomeIntent`:

```kotlin
// Busca nos Documentos Recentes
data object ToggleRecentsSearch : HomeIntent
data class UpdateRecentsSearchQuery(val query: String) : HomeIntent
data object CloseRecentsSearch : HomeIntent

// Busca nos Arquivos da Pasta Favoritada
data object ToggleFolderSearch : HomeIntent
data class UpdateFolderSearchQuery(val query: String) : HomeIntent
data object CloseFolderSearch : HomeIntent
```

## 2. UI Component Contracts & Test Tags

### `NeobrutalistSearchField` (`ui/components/NeobrutalistSearchField.kt`)
- Parâmetros:
  - `query: String`
  - `onQueryChange: (String) -> Unit`
  - `onClose: () -> Unit`
  - `placeholder: String`
  - `modifier: Modifier = Modifier`
  - `inputTestTag: String? = null`
  - `clearButtonTestTag: String? = null`
  - `autoFocus: Boolean = true`
- Comportamento do botão interno à direita (`Icons.Default.Close`):
  - Quando `query.isNotEmpty()`: chama `onQueryChange("")` (`contentDescription = "Limpar busca"`).
  - Quando `query.isEmpty()`: chama `onClose()` (`contentDescription = "Fechar busca"`).

### `HomeScreen` — Seção Documentos Recentes ("Jump Back In")
- `recents_search_toggle`: Botão de lupa no cabeçalho de recentes (`contentDescription = "Buscar nos recentes"` quando fechado, `"Fechar busca nos recentes"` quando aberto).
- `recents_count_badge`: Badge numérico no cabeçalho:
  - Sem filtro ativo: `"${recentDocuments.size}"`.
  - Com filtro ativo: `"${filteredRecentDocuments.size}/${recentDocuments.size}"`.
- `recents_search_input`: Campo de texto (`NeobrutalistSearchField`) em `GridItemSpan(maxLineSpan)` abaixo do cabeçalho quando `isRecentsSearchVisible == true`.
- `recents_search_clear`: Botão de limpar/fechar dentro do campo de busca de recentes.
- `recents_search_empty`: Card informativo em `GridItemSpan(maxLineSpan)` quando `hasActiveRecentsQuery && filteredRecentDocuments.isEmpty()`, exibindo o termo pesquisado e ação `"Limpar busca"`.

### `FolderContentsDialog` — Arquivos da Pasta Favoritada
- `folder_search_toggle`: Botão de lupa no `headerAction` de `NeobrutalistDialog` (visível apenas quando `!isLoading && pdfList.isNotEmpty()`; `contentDescription = "Buscar na pasta"` quando fechado, `"Fechar busca na pasta"` quando aberto).
- `folder_search_input`: Campo de texto (`NeobrutalistSearchField`) fixo acima da lista quando `isSearchVisible == true`.
- `folder_search_clear`: Botão de limpar/fechar dentro do campo de busca da pasta.
- `folder_search_empty`: Caixa informativa quando `hasActiveSearchQuery && filteredPdfList.isEmpty()`, exibindo o termo pesquisado e ação `"Limpar busca"` (distinta de `"No PDF files found in this folder."`).
