# Contracts: Motor de Anotações, Persistência SQLite, Exportação PDF e MVI

**Feature**: `011-pdf-stylus-annotations`  
**Date**: 2026-12-10

Este documento define as interfaces e contratos compartilhados entre as ondas de implementação paralela (Wave 1 → Wave 2 → Wave 3 → Wave 4), garantindo integração sem conflitos entre worktrees.

---

## 1. Contrato de Repositório de Anotações (`AnnotationRepository`)

Pacote: `com.madruga665.pdfreader.core.annotations`

```kotlin
interface AnnotationRepository {
    fun observeAnnotationsForDocument(documentId: String): Flow<Map<Int, List<PdfAnnotation>>>
    suspend fun getAnnotationsForDocument(documentId: String): Map<Int, List<PdfAnnotation>>
    suspend fun getAllAnnotationsSnapshot(): List<PdfAnnotation>
    suspend fun upsertAnnotation(annotation: PdfAnnotation)
    suspend fun upsertAnnotations(annotations: List<PdfAnnotation>)
    suspend fun deleteAnnotations(annotationIds: List<String>)
    suspend fun deletePageAnnotations(documentId: String, pageIndex: Int): List<PdfAnnotation>
    suspend fun getToolPreferences(): AnnotationToolPreferences
    suspend fun saveToolPreferences(preferences: AnnotationToolPreferences)
}
```

### Garantias do Contrato
- Todas as operações de escrita/leitura executam fora da main thread (`Dispatchers.IO` via `SqliteAppDatabase`).
- `getAnnotationsForDocument(documentId)` e `observeAnnotationsForDocument(documentId)` devolvem listas por página ordenadas estritamente por `(z_order ASC, created_at ASC)`.
- `deletePageAnnotations(documentId, pageIndex)` remove em transação apenas as anotações daquela página e retorna a lista removida ordenada (para registro no Undo `RN-13`).
- `upsertAnnotation` valida invariantes (`pageIndex >= 0`, `x/y in [0.0, 1.0]`, `text.isNotBlank()` para `TextNote`, `points.isNotEmpty()` para `Stroke`).
- Exclusão de um registro em `pdf_documents` remove automaticamente suas anotações via `ON DELETE CASCADE` (`RN-10`).

---

## 2. Contrato de Extensão do `PdfDocumentStore` (Backup Atômico)

Pacote: `com.madruga665.pdfreader.core.storage`

Extensões compatíveis (com valores default preservando todos os chamadores/testes existentes):

```kotlin
suspend fun getAllAnnotationsSnapshot(): List<PdfAnnotation>

suspend fun replaceDatabaseSnapshot(
    globalDefaultSpeedPxPerSec: Float,
    documents: List<PdfDocumentRecord>,
    favoriteFolders: List<FavoriteFolder>,
    nowMillis: Long = System.currentTimeMillis(),
    annotations: List<PdfAnnotation> = emptyList()
)
```

### Garantias do Contrato
- `replaceDatabaseSnapshot` executa em **uma única transação SQLite exclusiva**: limpa `pdf_documents` (cascateando `pdf_annotations`) e `favorite_folders`, insere documentos deduplicados, insere pastas favoritas deduplicadas e insere apenas anotações cujo `documentId` pertence ao conjunto de documentos inseridos.
- `relinkDocument(...)` mantém intacto `target.id` (e consequentemente todas as `pdf_annotations` vinculadas a `target.id`).

---

## 3. Contrato do Exportador Offline de PDF Anotado (`AnnotatedPdfExporter`)

Pacote: `com.madruga665.pdfreader.core.annotations`

```kotlin
data class AnnotatedPdfExportRequest(
    val sourceDocumentUri: String,
    val targetUri: String,
    val annotationsByPage: Map<Int, List<PdfAnnotation>>
)

data class ExportAnnotatedPdfResult(
    val exportedPageCount: Int,
    val renderedAnnotationCount: Int,
    val outputBytes: Long
)

interface AnnotatedPdfExporter {
    suspend fun exportAnnotatedPdf(
        request: AnnotatedPdfExportRequest,
        onProgress: (Float) -> Unit = {}
    ): Result<ExportAnnotatedPdfResult>
}
```

### Garantias do Contrato
- Executa 100% em `Dispatchers.IO` e 100% offline (`RNF-02`, `RNF-04`).
- Abre `sourceDocumentUri` exclusivamente em modo somente leitura (`"r"`); **nunca** escreve no arquivo original (`RN-09`).
- Ignora silenciosamente chaves `pageIndex !in 0 until renderer.pageCount` sem lançar erro (`RN-10`).
- Recicla cada bitmap de página imediatamente após desenhar no `PdfDocument` (`RNF-06`).
- Escreve primeiro em arquivo temporário em `cacheDir`, valida cabeçalho `%PDF-`, copia para `targetUri` via SAF e sempre limpa o staging em `finally`.
- Erros de permissão, PDF ilegível, disco cheio ou cancelamento retornam `Result.failure(...)` sem crash nem perda de dados locais (`CA-14`, `RNF-06`).

---

## 4. Contrato do Motor Puro de Entrada Stylus/Palma (`StylusInputPolicy`)

Pacote: `com.madruga665.pdfreader.core.annotations`

```kotlin
enum class InputPointerType { STYLUS, ERASER, TOUCH, MOUSE, UNKNOWN }

data class StylusInputSnapshot(
    val pointerType: InputPointerType,
    val isPrimaryPressed: Boolean,
    val isStylusSideButtonPressed: Boolean,
    val activeTouchPointerCount: Int,
    val isFingerDrawingEnabled: Boolean,
    val isStylusStrokeActive: Boolean,
    val millisSinceLastStylusUp: Long,
    val selectedTool: AnnotationTool
)

sealed interface PointerRoutingDecision {
    data class Annotate(val effectiveTool: AnnotationTool, val isTemporaryEraser: Boolean) : PointerRoutingDecision
    data object RejectPalm : PointerRoutingDecision
    data object PassToViewportNavigation : PointerRoutingDecision
    data class Hover(val isEraserPreview: Boolean) : PointerRoutingDecision
}
```

### Garantias do Contrato
- `pointerType == ERASER` ou `(pointerType == STYLUS && isStylusSideButtonPressed)` → `Annotate(AnnotationTool.ERASER, isTemporaryEraser = selectedTool != AnnotationTool.ERASER)` quando pressionado, ou `Hover(isEraserPreview = true)` quando em proximidade (`RN-08`, `RF-09`, `RF-18`).
- `pointerType == STYLUS` sem botão lateral → `Annotate(selectedTool, isTemporaryEraser = false)` quando pressionado, mesmo com barra recolhida (`RN-02`), ou `Hover(isEraserPreview = selectedTool == AnnotationTool.ERASER)` em proximidade.
- `pointerType == TOUCH`:
  - Se `isStylusStrokeActive || millisSinceLastStylusUp < PALM_COOLDOWN_MS (150L)` → `RejectPalm` (`RN-03`).
  - Senão, se `!isFingerDrawingEnabled` → `PassToViewportNavigation` (`RN-01`).
  - Senão (`isFingerDrawingEnabled == true`): se `activeTouchPointerCount <= 1` → `Annotate(selectedTool, isTemporaryEraser = false)`; se `activeTouchPointerCount >= 2` → `PassToViewportNavigation` (`RN-04`).

---

## 5. Contrato de Intents e Side Effects do Leitor (`ui/reader/`)

### Novos `ReaderIntent`
- `ToggleAnnotationToolbar`
- `SelectAnnotationTool(val tool: AnnotationTool)`
- `SelectAnnotationColor(val colorArgb: Int)`
- `SelectStrokeWidthRatio(val ratio: Float)`
- `SelectTextFontSizeRatio(val ratio: Float)`
- `SetFingerDrawingEnabled(val enabled: Boolean)`
- `AnnotationInteractionStarted` (pausa auto-scroll imediatamente se ativo — `RN-05`)
- `CommitStrokeAnnotation(val pageIndex: Int, val kind: StrokeKind, val points: List<NormalizedPoint>)`
- `CommitShapeAnnotation(val pageIndex: Int, val kind: ShapeKind, val start: NormalizedPoint, val end: NormalizedPoint)`
- `EraseAnnotationsAt(val pageIndex: Int, val previousPoint: NormalizedPoint?, val currentPoint: NormalizedPoint, val pageAspectRatio: Float)`
- `FinishEraseGesture`
- `OpenNewTextNoteEditor(val pageIndex: Int, val position: NormalizedPoint)`
- `OpenEditTextNoteEditor(val annotationId: String)`
- `DismissTextNoteEditor`
- `ConfirmTextNote(val text: String, val colorArgb: Int, val fontSizeRatio: Float)`
- `DeleteTextNote(val annotationId: String)`
- `MoveTextNote(val annotationId: String, val newPosition: NormalizedPoint)`
- `UndoAnnotation`
- `RedoAnnotation`
- `RequestClearCurrentPage`
- `ConfirmClearCurrentPage`
- `DismissClearCurrentPage`
- `RequestExportAnnotatedPdf`
- `ExportAnnotatedPdfToUri(val targetUri: Uri)`

### Novo `ReaderSideEffect`
- `LaunchAnnotatedPdfExportPicker(val suggestedFileName: String)` — tratado em `MainActivity` com `ActivityResultContracts.CreateDocument("application/pdf")`.
