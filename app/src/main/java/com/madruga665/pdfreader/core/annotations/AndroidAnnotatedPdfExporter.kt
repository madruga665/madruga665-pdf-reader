package com.madruga665.pdfreader.core.annotations

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.madruga665.pdfreader.core.backup.AndroidSafBackupFileGateway
import com.madruga665.pdfreader.core.backup.BackupFileGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

data class StagedAnnotatedPdfStats(
    val exportedPageCount: Int,
    val renderedAnnotationCount: Int
)

fun interface AnnotatedPdfStagingRenderer {
    suspend fun renderToStagingFile(
        sourceDocumentUri: String,
        annotationsByPage: Map<Int, List<PdfAnnotation>>,
        stagingFile: File,
        onProgress: (Float) -> Unit
    ): StagedAnnotatedPdfStats
}

/**
 * 100% offline annotated PDF exporter using Android's native read-only [PdfRenderer] (`"r"`)
 * and [PdfDocument] on [Dispatchers.IO], with per-page bitmap recycling, `%PDF-` staging
 * validation, guaranteed temporary file cleanup, and SAF transfer via [BackupFileGateway]
 * (RF-17, RN-09, RN-10, RN-12, RN-14, RNF-02, RNF-04, RNF-06).
 */
class AndroidAnnotatedPdfExporter(
    private val stagingRenderer: AnnotatedPdfStagingRenderer,
    private val fileGateway: BackupFileGateway,
    private val stagingDirectory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val stagingFileNameProvider: () -> String = { "export-annotated-${UUID.randomUUID()}.pdf" }
) : AnnotatedPdfExporter {

    constructor(
        context: Context,
        fileGateway: BackupFileGateway = AndroidSafBackupFileGateway(context),
        stagingDirectory: File = context.cacheDir,
        annotationRenderer: AndroidCanvasAnnotationRenderer = AndroidCanvasAnnotationRenderer(),
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ) : this(
        stagingRenderer = AndroidPdfDocumentStagingRenderer(
            context = context.applicationContext ?: context,
            annotationRenderer = annotationRenderer
        ),
        fileGateway = fileGateway,
        stagingDirectory = stagingDirectory,
        ioDispatcher = ioDispatcher
    )

    override suspend fun exportAnnotatedPdf(
        request: AnnotatedPdfExportRequest,
        onProgress: (Float) -> Unit
    ): Result<ExportAnnotatedPdfResult> = withContext(ioDispatcher) {
        val sourceUri = request.sourceDocumentUri.trim()
        val targetUri = request.targetUri.trim()

        if (sourceUri.isEmpty()) {
            return@withContext Result.failure(
                IllegalArgumentException("URI do documento PDF original inválida.")
            )
        }
        if (targetUri.isEmpty()) {
            return@withContext Result.failure(
                IllegalArgumentException("URI de destino para exportação inválida.")
            )
        }
        if (sourceUri == targetUri) {
            return@withContext Result.failure(
                IllegalArgumentException("O destino da exportação não pode sobrescrever o arquivo PDF original.")
            )
        }
        if (!AnnotatedPdfExportPolicy.hasExportableAnnotations(request.annotationsByPage)) {
            return@withContext Result.failure(
                IllegalStateException(AnnotatedPdfExportPolicy.NO_ANNOTATIONS_MESSAGE)
            )
        }

        stagingDirectory.mkdirs()
        val stagingFile = File(stagingDirectory, stagingFileNameProvider())
        var lastReportedProgress = 0.0f

        fun reportProgress(rawFraction: Float) {
            val sanitized = if (rawFraction.isFinite()) rawFraction.coerceIn(0.0f, 1.0f) else lastReportedProgress
            val monotonic = sanitized.coerceIn(lastReportedProgress, 1.0f)
            lastReportedProgress = monotonic
            onProgress(monotonic)
        }

        try {
            currentCoroutineContext().ensureActive()
            reportProgress(0.0f)

            val stagedStats = stagingRenderer.renderToStagingFile(
                sourceDocumentUri = sourceUri,
                annotationsByPage = request.annotationsByPage,
                stagingFile = stagingFile,
                onProgress = { renderFraction ->
                    val clampedRender = if (renderFraction.isFinite()) {
                        renderFraction.coerceIn(0.0f, 1.0f)
                    } else {
                        0.0f
                    }
                    reportProgress(clampedRender * RENDER_PROGRESS_WEIGHT)
                }
            )

            currentCoroutineContext().ensureActive()

            if (stagedStats.exportedPageCount <= 0) {
                throw IOException("Nenhuma página válida foi gerada na exportação do PDF.")
            }
            if (!stagingFile.exists() || stagingFile.length() <= 0L) {
                throw IOException("Arquivo temporário de exportação PDF está vazio ou indisponível.")
            }
            if (!AnnotatedPdfExportPolicy.isValidPdfFile(stagingFile)) {
                throw IOException("O arquivo PDF gerado não possui cabeçalho %PDF- válido.")
            }

            val outputBytes = stagingFile.length()
            reportProgress(PRE_SAF_WRITE_PROGRESS)

            currentCoroutineContext().ensureActive()
            fileGateway.writeFileToUri(targetUri, stagingFile).getOrThrow()

            reportProgress(1.0f)
            Result.success(
                ExportAnnotatedPdfResult(
                    exportedPageCount = stagedStats.exportedPageCount,
                    renderedAnnotationCount = stagedStats.renderedAnnotationCount,
                    outputBytes = outputBytes
                )
            )
        } catch (e: CancellationException) {
            Result.failure(e)
        } catch (e: OutOfMemoryError) {
            Result.failure(IOException("Memória insuficiente para exportar o PDF anotado.", e))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching {
                if (stagingFile.exists()) {
                    stagingFile.delete()
                }
            }
        }
    }

    companion object {
        private const val RENDER_PROGRESS_WEIGHT: Float = 0.90f
        private const val PRE_SAF_WRITE_PROGRESS: Float = 0.95f
    }
}

/**
 * Production Android SDK staging renderer reading the original PDF strictly in `"r"` mode
 * via [PdfRenderer], drawing each page onto a recycled temporary bitmap and overlaying vector
 * annotations onto [PdfDocument].
 */
private class AndroidPdfDocumentStagingRenderer(
    private val context: Context,
    private val annotationRenderer: AndroidCanvasAnnotationRenderer
) : AnnotatedPdfStagingRenderer {

    override suspend fun renderToStagingFile(
        sourceDocumentUri: String,
        annotationsByPage: Map<Int, List<PdfAnnotation>>,
        stagingFile: File,
        onProgress: (Float) -> Unit
    ): StagedAnnotatedPdfStats {
        val sourceUri = Uri.parse(sourceDocumentUri)
        val pfd = context.contentResolver.openFileDescriptor(sourceUri, "r")
            ?: throw FileNotFoundException("Não foi possível abrir o PDF original para leitura.")

        return pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val pageCount = renderer.pageCount
                if (pageCount < 1) {
                    throw IllegalStateException("O PDF original não possui páginas válidas para exportação.")
                }

                val validAnnotationsByPage = AnnotatedPdfExportPolicy.filterValidAnnotationsByPage(
                    annotationsByPage = annotationsByPage,
                    pageCount = pageCount
                )

                val pdfDocument = PdfDocument()
                val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                var renderedAnnotationCount = 0

                try {
                    for (pageIndex in 0 until pageCount) {
                        currentCoroutineContext().ensureActive()

                        renderer.openPage(pageIndex).use { sourcePage ->
                            val pageWidthPt = sourcePage.width.coerceAtLeast(AnnotatedPdfExportPolicy.MIN_PAGE_DIMENSION)
                            val pageHeightPt = sourcePage.height.coerceAtLeast(AnnotatedPdfExportPolicy.MIN_PAGE_DIMENSION)
                            val renderDims = AnnotatedPdfExportPolicy.computeRenderDimensions(
                                pageWidthPt = pageWidthPt,
                                pageHeightPt = pageHeightPt
                            )

                            val pageBitmap = Bitmap.createBitmap(
                                renderDims.widthPx,
                                renderDims.heightPx,
                                Bitmap.Config.ARGB_8888
                            )
                            try {
                                pageBitmap.eraseColor(Color.WHITE)
                                sourcePage.render(
                                    pageBitmap,
                                    null,
                                    null,
                                    PdfRenderer.Page.RENDER_MODE_FOR_PRINT
                                )

                                val pageInfo = PdfDocument.PageInfo.Builder(
                                    pageWidthPt,
                                    pageHeightPt,
                                    pageIndex + 1
                                ).create()
                                val outputPage = pdfDocument.startPage(pageInfo)
                                try {
                                    val pageCanvas = outputPage.canvas
                                    val destRect = RectF(0.0f, 0.0f, pageWidthPt.toFloat(), pageHeightPt.toFloat())
                                    pageCanvas.drawBitmap(pageBitmap, null, destRect, bitmapPaint)

                                    val pageAnnotations = validAnnotationsByPage[pageIndex].orEmpty()
                                    if (pageAnnotations.isNotEmpty()) {
                                        annotationRenderer.renderPageAnnotations(
                                            canvas = pageCanvas,
                                            annotations = pageAnnotations,
                                            pageWidthPt = pageWidthPt.toFloat(),
                                            pageHeightPt = pageHeightPt.toFloat()
                                        )
                                        renderedAnnotationCount += pageAnnotations.size
                                    }
                                } finally {
                                    pdfDocument.finishPage(outputPage)
                                }
                            } finally {
                                if (!pageBitmap.isRecycled) {
                                    pageBitmap.recycle()
                                }
                            }
                        }

                        onProgress((pageIndex + 1).toFloat() / pageCount.toFloat())
                    }

                    currentCoroutineContext().ensureActive()
                    stagingFile.parentFile?.mkdirs()
                    FileOutputStream(stagingFile).use { outputStream ->
                        pdfDocument.writeTo(outputStream)
                        outputStream.flush()
                    }
                } finally {
                    runCatching { pdfDocument.close() }
                }

                StagedAnnotatedPdfStats(
                    exportedPageCount = pageCount,
                    renderedAnnotationCount = renderedAnnotationCount
                )
            }
        }
    }
}
