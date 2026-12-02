# Data Model: Busca por Nome de Arquivo (Recentes e Pasta Favoritada)

**Feature**: `010-file-name-search`  
**Date**: 2026-12-01

> Nenhuma alteração em tabelas SQLite ou schema persistido é necessária; o estado de busca é transitório na sessão ativa da interface.

## 1. Pure Domain Utility: `FileNameSearchFilter`

**Localização**: `app/src/main/java/com/madruga665/pdfreader/core/home/FileNameSearchFilter.kt`

Responsabilidade: normalização textual e filtragem determinística de coleções por nome de arquivo.

- `normalize(input: String): String`
  - Remove espaços iniciais/finais (`trim()`).
  - Decompõe caracteres acentuados via `Normalizer.Form.NFD`.
  - Remove marcas diacríticas combinantes (`Character.getType(ch) != Character.NON_SPACING_MARK`).
  - Converte para minúsculas com `Locale.ROOT`.
- `matches(fileName: String, rawQuery: String): Boolean`
  - Se `normalize(rawQuery)` for vazio → retorna `true`.
  - Caso contrário → retorna `normalize(fileName).contains(normalize(rawQuery))`.
- `filterByFileName<T>(items: List<T>, rawQuery: String, nameSelector: (T) -> String): List<T>`
  - Se `normalize(rawQuery)` for vazio → retorna `items` inalterado.
  - Caso contrário → retorna lista filtrada preservando estritamente a ordem original dos elementos.
- `filterRecents(documents: List<RecentDocument>, rawQuery: String): List<RecentDocument>`
- `filterFolderPdfs(pdfs: List<FolderPdfItem>, rawQuery: String): List<FolderPdfItem>`

## 2. UI State Extensions: `HomeViewState`

**Localização**: `app/src/main/java/com/madruga665/pdfreader/ui/home/HomeViewState.kt`

Campos adicionados a `HomeViewState` (com valores padrão para compatibilidade retroativa):

| Campo | Tipo | Padrão | Descrição |
|---|---|---|---|
| `isRecentsSearchVisible` | `Boolean` | `false` | Indica se o campo de busca da seção de Documentos Recentes está expandido. |
| `recentsSearchQuery` | `String` | `""` | Termo digitado atualmente na busca de Documentos Recentes. |
| `isFolderSearchVisible` | `Boolean` | `false` | Indica se o campo de busca do diálogo da Pasta Favoritada está expandido. |
| `folderSearchQuery` | `String` | `""` | Termo digitado atualmente na busca de arquivos da Pasta Favoritada. |

Propriedades derivadas em `HomeViewState`:

| Propriedade | Tipo | Regra |
|---|---|---|
| `hasActiveRecentsQuery` | `Boolean` | `isRecentsSearchVisible && recentsSearchQuery.isNotBlank()` |
| `filteredRecentDocuments` | `List<RecentDocument>` | Se `isRecentsSearchVisible`, `FileNameSearchFilter.filterRecents(recentDocuments, recentsSearchQuery)`, senão `recentDocuments`. |
| `hasActiveFolderQuery` | `Boolean` | `isFolderSearchVisible && folderSearchQuery.isNotBlank()` |
| `filteredActiveFolderPdfs` | `List<FolderPdfItem>` | Se `isFolderSearchVisible`, `FileNameSearchFilter.filterFolderPdfs(activeFolderPdfs, folderSearchQuery)`, senão `activeFolderPdfs`. |

## 3. State Transitions

### Escopo Recentes
1. **Inicial**: `isRecentsSearchVisible = false`, `recentsSearchQuery = ""`.
2. **`ToggleRecentsSearch`**:
   - Se `false` → `isRecentsSearchVisible = true` (mantém query `""`).
   - Se `true` → `isRecentsSearchVisible = false`, `recentsSearchQuery = ""`.
3. **`UpdateRecentsSearchQuery(query)`**: `isRecentsSearchVisible = true`, `recentsSearchQuery = query`.
4. **`CloseRecentsSearch`**: `isRecentsSearchVisible = false`, `recentsSearchQuery = ""`.
5. **Coleção `recentDocuments` fica vazia** (ex.: último recente removido ou `ClearAllRecents`): `isRecentsSearchVisible = false`, `recentsSearchQuery = ""`.

### Escopo Pasta Favoritada
1. **Inicial / Sem pasta ativa**: `isFolderSearchVisible = false`, `folderSearchQuery = ""`.
2. **`ToggleFolderSearch`**:
   - Se `false` → `isFolderSearchVisible = true`.
   - Se `true` → `isFolderSearchVisible = false`, `folderSearchQuery = ""`.
3. **`UpdateFolderSearchQuery(query)`**: `isFolderSearchVisible = true`, `folderSearchQuery = query`.
4. **`CloseFolderSearch`**: `isFolderSearchVisible = false`, `folderSearchQuery = ""`.
5. **`SelectFolder(null)` / Troca para outra pasta / Falha ao abrir pasta / `RemoveFolder` da pasta ativa**: `isFolderSearchVisible = false`, `folderSearchQuery = ""`.
6. **Independência**: Transições no escopo Recentes nunca modificam `isFolderSearchVisible`/`folderSearchQuery`, e transições no escopo Pasta Favoritada nunca modificam `isRecentsSearchVisible`/`recentsSearchQuery`.
