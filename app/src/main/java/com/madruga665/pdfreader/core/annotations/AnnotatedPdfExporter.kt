package com.madruga665.pdfreader.core.annotations

/**
 * Offline annotated PDF copy export contract (RF-17, RN-09, RN-12, RNF-02, RNF-04).
 */
interface AnnotatedPdfExporter {
    suspend fun exportAnnotatedPdf(
        request: AnnotatedPdfExportRequest,
        onProgress: (Float) -> Unit = {}
    ): Result<ExportAnnotatedPdfResult>
}
