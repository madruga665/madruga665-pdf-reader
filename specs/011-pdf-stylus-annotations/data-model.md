# Data Model: Desenhar e Anotar no PDF com Caneta (S Pen e Outras)

**Feature**: `011-pdf-stylus-annotations`  
**Date**: 2026-12-10  
**Spec**: [spec.md](spec.md)

---

## 1. Esquema SQLite (`pdf_reader.db` — Versão `2`)

### 1.1 Nova Tabela: `pdf_annotations`

Evolução não destrutiva de `SCHEMA_VERSION = 1` → `SCHEMA_VERSION = 2`. As tabelas existentes (`pdf_documents`, `favorite_folders`, `app_settings`) permanecem inalteradas em estrutura e dados.

```sql
CREATE TABLE IF NOT EXISTS pdf_annotations (
    id TEXT PRIMARY KEY NOT NULL,
    document_id TEXT NOT NULL,
    page_index INTEGER NOT NULL CHECK (page_index >= 0),
    annotation_type TEXT NOT NULL CHECK (
        annotation_type IN ('PEN', 'HIGHLIGHTER', 'LINE', 'ARROW', 'RECTANGLE', 'ELLIPSE', 'TEXT')
    ),
    color_argb INTEGER NOT NULL,
    stroke_width_ratio REAL NOT NULL CHECK (stroke_width_ratio > 0.0 AND stroke_width_ratio <= 0.15),
    opacity REAL NOT NULL DEFAULT 1.0 CHECK (opacity > 0.0 AND opacity <= 1.0),
    payload_json TEXT NOT NULL,
    z_order INTEGER NOT NULL DEFAULT 0 CHECK (z_order >= 0),
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    FOREIGN KEY (document_id) REFERENCES pdf_documents(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_pdf_annotations_doc_page
    ON pdf_annotations (document_id, page_index, z_order ASC, created_at ASC);

CREATE INDEX IF NOT EXISTS idx_pdf_annotations_doc
    ON pdf_annotations (document_id);
```

### 1.2 Nova Chave em `app_settings`

- `SETTING_ANNOTATION_TOOL_PREFS = "annotation_tool_prefs"` — JSON compacto armazenando última cor, espessura de traço e tamanho de fonte selecionados por ferramenta (`RF-12`).
- **Observação explícita (`RN-04`)**: `isFingerDrawingEnabled` **NÃO** é persistido em `app_settings` nem em qualquer tabela; inicia sempre `false` ao abrir o leitor.

### 1.3 Regras de Migração (`1 -> 2`)

- `AndroidSqliteOpenHelperDriver.onUpgrade(db, oldVersion, newVersion)` invoca `PdfReaderDatabaseSchema.migrateSchema(AndroidSqliteConnection(db), oldVersion, newVersion)`.
- `migrateSchema` executa dentro de transação:
  - Se `oldVersion < 2`: executa DDL de `pdf_annotations` e seus dois índices (`CREATE ... IF NOT EXISTS`), preservando 100% dos registros das tabelas existentes.
  - Atualiza `PRAGMA user_version = 2`.
- `PdfReaderDatabaseSchema.REQUIRED_PDF_ANNOTATIONS_COLUMNS`:
  `setOf("id", "document_id", "page_index", "annotation_type", "color_argb", "stroke_width_ratio", "opacity", "payload_json", "z_order", "created_at", "updated_at")`.

---

## 2. Entidades de Domínio (Kotlin Puro — `com.madruga665.pdfreader.core.annotations`)

### 2.1 `AnnotationTool` (ferramenta selecionável na UI)

```kotlin
enum class AnnotationTool {
    PEN,
    HIGHLIGHTER,
    ERASER,
    LINE,
    ARROW,
    RECTANGLE,
    ELLIPSE,
    TEXT
}
```

### 2.2 `StrokeKind` e `ShapeKind`

```kotlin
enum class StrokeKind { PEN, HIGHLIGHTER }
enum class ShapeKind { LINE, ARROW, RECTANGLE, ELLIPSE }
```

### 2.3 `NormalizedPoint`

| Campo | Tipo | Restrição |
|-------|------|-----------|
| `x` | `Float` | Finito, clamp estrito em `[0.0f, 1.0f]` relativo à largura da página (`RN-06`, `RN-07`) |
| `y` | `Float` | Finito, clamp estrito em `[0.0f, 1.0f]` relativo à altura da página (`RN-06`, `RN-07`) |
| `pressure` | `Float?` | `null` quando indisponível/dedo; se presente, finito e clampado em `[0.0f, 1.0f]` (`RF-06`) |

### 2.4 Hierarquia Selada `PdfAnnotation`

Atributos comuns obrigatórios em todas as variantes:

| Campo | Tipo | Restrição |
|-------|------|-----------|
| `id` | `String` | UUID v4 não vazio |
| `documentId` | `String` | UUID v4 de `pdf_documents.id` (não vazio) |
| `pageIndex` | `Int` | `>= 0` (confinado à página de origem, `RN-07`) |
| `colorArgb` | `Int` | Cor ARGB 32-bit (ex.: `0xFF11111B.toInt()`) |
| `strokeWidthRatio` | `Float` | Finito em `(0.0f, 0.15f]` relativo à largura da página (`pageWidthPx`/`pageWidthPt`) |
| `opacity` | `Float` | Finito em `(0.0f, 1.0f]` (`1.0f` padrão; `0.35f` para `HIGHLIGHTER`, `RN-14`) |
| `zOrder` | `Int` | `>= 0` (ordem de empilhamento por página) |
| `createdAt` | `Long` | Epoch millis `>= 0L` |
| `updatedAt` | `Long` | Epoch millis `>= createdAt` |

Variantes:

1. **`PdfAnnotation.Stroke`**:
   - `kind: StrokeKind` (`PEN` ou `HIGHLIGHTER`)
   - `points: List<NormalizedPoint>` — `size >= 1` (1 ponto representa um pingo/toque válido)
   - `payload_json`: `{"points":[[x,y,p?], ...]}` (formato compacto de arrays reduz em ~65% o tamanho no SQLite e agiliza serialização em traços longos).
2. **`PdfAnnotation.Shape`**:
   - `kind: ShapeKind` (`LINE`, `ARROW`, `RECTANGLE`, `ELLIPSE`)
   - `start: NormalizedPoint`
   - `end: NormalizedPoint`
   - `payload_json`: `{"start":[x,y],"end":[x,y]}`.
3. **`PdfAnnotation.TextNote`**:
   - `position: NormalizedPoint` (canto superior esquerdo normalizado em `[0.0f, 1.0f]`)
   - `text: String` (trimado, `isNotBlank()` obrigatório — textos vazios são rejeitados antes de persistir, `RF-11`)
   - `fontSizeRatio: Float` (finito em `[0.014f, 0.080f]` relativo à largura da página)
   - `maxWidthRatio: Float` (finito em `[0.15f, 0.95f]`, padrão `0.45f`, respeitando confinamento à página)
   - `payload_json`: `{"position":[x,y],"text":"...","fontSizeRatio":0.028,"maxWidthRatio":0.45}`.

### 2.5 Paleta, Espessuras e Preferências por Ferramenta (`RF-12`)

- **`AnnotationPalette.COLORS`** (8 cores ARGB curadas para contraste em páginas de PDF e visíveis no tema claro e Catppuccin Mocha escuro):
  - Preto Tinta (`0xFF11111B`), Azul Caneta (`0xFF1D4ED8`), Vermelho Revisão (`0xFFDC2626`), Verde Estudo (`0xFF15803D`), Amarelo Destaque (`0xFFFACC15`), Laranja Destaque (`0xFFF97316`), Roxo Nota (`0xFF7C3AED`), Rosa Marcação (`0xFFEC4899`).
- **Presets de espessura (`strokeWidthRatio`)**:
  - `PEN` e `Formas`: Fina (`0.0025f`), Média (`0.0045f`, padrão), Grossa (`0.0075f`), Extra (`0.0115f`).
  - `HIGHLIGHTER`: Fina (`0.018f`), Média (`0.028f`, padrão), Grossa (`0.042f`), Extra (`0.056f`).
- **Presets de tamanho de fonte (`fontSizeRatio`) para `TEXT`**:
  - `P` (`0.020f`), `M` (`0.028f`, padrão), `G` (`0.038f`), `GG` (`0.052f`).
- **`ToolStylePreference(colorArgb: Int, strokeWidthRatio: Float, fontSizeRatio: Float)`**
- **`AnnotationToolPreferences(byTool: Map<AnnotationTool, ToolStylePreference>)`** com defaults prontos para todas as ferramentas.

### 2.6 Histórico Undo/Redo (`AnnotationCommand`)

```kotlin
sealed interface AnnotationCommand {
    data class Add(val annotation: PdfAnnotation) : AnnotationCommand
    data class Remove(val annotations: List<PdfAnnotation>) : AnnotationCommand
    data class Update(val before: PdfAnnotation, val after: PdfAnnotation) : AnnotationCommand
}
```

- Capacidade máxima da pilha por sessão: `100` comandos (descarta mais antigo em FIFO se exceder).
- Qualquer novo comando gravado limpa a pilha de `Redo`.
- Limpa ambas as pilhas ao trocar/fechar o documento.

---

## 3. Modelos de Backup Atualizados (`com.madruga665.pdfreader.core.backup`)

- `CURRENT_BACKUP_SCHEMA_VERSION = 2`
- `BackupPayload`: adiciona `val annotations: List<PdfAnnotation> = emptyList()`.
- `BackupSummary`: adiciona `val annotationsCount: Int = 0` (`annotations.size`).
- **Regras de Mesclagem (`BackupMerger`)**:
  - `RestoreMode.REPLACE`: substitui integralmente documentos, pastas e anotações; filtra anotações órfãs cujo `documentId` não conste nos documentos deduplicados; deduplica anotações por `id` mantendo maior `updatedAt`.
  - `RestoreMode.MERGE`:
    1. Mescla documentos rastreando `documentIdRemap: Map<String, String>` (mapeia cada `id` absorvido em colisão de `document_uri` para o `stableId` vencedor).
    2. Reatribui `documentId = documentIdRemap[ann.documentId] ?: ann.documentId` nas anotações locais e importadas.
    3. Filtra apenas anotações cujo `documentId` exista no conjunto final de documentos.
    4. Deduplica por `ann.id` mantendo maior `updatedAt` (em empate, preserva o registro local).
    5. Ordena determinística por `(documentId, pageIndex, zOrder, createdAt)`.

---

## 4. Estado MVI de Anotações no Leitor (`com.madruga665.pdfreader.ui.reader`)

### `ReaderAnnotationState` (embutido em `ReaderViewState.annotations`)

| Campo | Tipo | Valor Inicial | Finalidade |
|-------|------|---------------|------------|
| `isToolbarVisible` | `Boolean` | `false` | Barra recolhida inicialmente (`RN-02`) |
| `selectedTool` | `AnnotationTool` | `AnnotationTool.PEN` | Padrão imediato para stylus (`RN-02`) |
| `toolPreferences` | `AnnotationToolPreferences` | `AnnotationToolPreferences.default()` | Cor/espessura/fonte por ferramenta (`RF-12`) |
| `isFingerDrawingEnabled` | `Boolean` | `false` | Sempre `false` ao abrir leitor (`RN-04`) |
| `annotationsByPage` | `Map<Int, List<PdfAnnotation>>` | `emptyMap()` | Anotações persistidas agrupadas por `pageIndex` |
| `canUndo` | `Boolean` | `false` | Habilita/desabilita botão Desfazer (`RF-13`) |
| `canRedo` | `Boolean` | `false` | Habilita/desabilita botão Refazer (`RF-13`) |
| `editingTextNote` | `TextNoteDraft?` | `null` | Controla `TextNoteEditorDialog` (criação ou edição) |
| `pendingClearPageIndex` | `Int?` | `null` | Controla `ClearPageConfirmationDialog` (`RN-13`) |
| `isExportingAnnotatedPdf` | `Boolean` | `false` | Feedback de progresso de exportação (`RF-17`) |
| `exportProgressFraction` | `Float` | `0.0f` | Progresso `0f..1f` durante exportação |
| `hasAnyAnnotations` | `Boolean` (derivado) | `false` | `annotationsByPage.values.any { it.isNotEmpty() }` |

### Transições de Estado Relevantes

1. `OpenDocument(uri)` → carrega anotações do `record.id` via `AnnotationRepository` (em `Dispatchers.IO`), carrega `AnnotationToolPreferences`, limpa pilha Undo/Redo e **força `isFingerDrawingEnabled = false`**.
2. Início de gesto de anotação com `isAutoScrolling == true` → pausa `autoScrollEngine` imediatamente (`RN-05`).
3. `CommitStroke` / `CommitShape` / `ConfirmTextNote` → grava em SQLite, atualiza `annotationsByPage` e registra `AnnotationCommand.Add` ou `Update` na pilha Undo (limpa Redo).
4. `EraseAtPoint` + `FinishEraseGesture` → remove imediatamente da tela cada elemento atingido no gesto e, ao finalizar o gesto, persiste a exclusão em lote e registra um único `AnnotationCommand.Remove(erasedList)`.
5. `RequestClearCurrentPage` → abre `ClearPageConfirmationDialog` se houver anotações na página atual; `ConfirmClearPage` → remove apenas anotações de `currentPageIndex` no SQLite e registra `AnnotationCommand.Remove(pageAnnotations)` na pilha Undo.
6. `Undo` / `Redo` → aplica inverso/direto em `annotationsByPage` e persiste o diff exato no SQLite.
7. `RequestExportAnnotatedPdf` → se `!hasAnyAnnotations`, emite `ShowToast("Não há anotações salvas neste PDF para exportar.")` sem abrir SAF; se houver, emite `LaunchAnnotatedPdfExportPicker(suggestedFileName)`.
8. `ExportAnnotatedPdfToUri(targetUri)` → executa `AnnotatedPdfExporter` em `Dispatchers.IO` atualizando `exportProgressFraction`, exibindo toast de sucesso ou mensagem segura de erro sem alterar original nem SQLite.
