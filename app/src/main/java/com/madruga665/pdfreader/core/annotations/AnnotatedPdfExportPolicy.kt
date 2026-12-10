package com.madruga665.pdfreader.core.annotations

import java.io.File
import java.io.FileInputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class PageRenderDimensions(
    val widthPx: Int,
    val heightPx: Int
)

/**
 * Pure JVM policy rules for offline annotated PDF export (RF-17, RN-10, RN-12, RNF-06).
 */
object AnnotatedPdfExportPolicy {

    const val DEFAULT_RENDER_SCALE: Float = 2.0f
    const val MAX_RENDER_DIMENSION_PX: Int = 2480
    const val MIN_PAGE_DIMENSION: Int = 1
    const val SUGGESTED_SUFFIX: String = "-anotado"
    const val PDF_EXTENSION: String = ".pdf"
    const val DEFAULT_FILE_STEM: String = "documento"
    const val NO_ANNOTATIONS_MESSAGE: String = "Não há anotações salvas neste PDF para exportar."

    private val PDF_HEADER_SIGNATURE: ByteArray =
        byteArrayOf('%'.code.toByte(), 'P'.code.toByte(), 'D'.code.toByte(), 'F'.code.toByte(), '-'.code.toByte())

    private val ILLEGAL_FILENAME_CHARS: Regex = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+")
    private val ANNOTATION_ORDER: Comparator<PdfAnnotation> =
        compareBy<PdfAnnotation>({ it.zOrder }, { it.createdAt })

    /**
     * Checks whether there is at least one annotation eligible for export (RN-12, CA-14).
     * When [pageCount] is provided, only pages in `0 until pageCount` are considered (RN-10).
     */
    fun hasExportableAnnotations(
        annotationsByPage: Map<Int, List<PdfAnnotation>>,
        pageCount: Int? = null
    ): Boolean {
        if (pageCount != null && pageCount <= 0) return false
        return annotationsByPage.any { (pageIndex, annotations) ->
            val validIndex = if (pageCount != null) {
                pageIndex in 0 until pageCount
            } else {
                pageIndex >= 0
            }
            validIndex && annotations.isNotEmpty()
        }
    }

    /**
     * Generates a clean `*-anotado.pdf` filename suggestion for SAF `CreateDocument`.
     */
    fun suggestedFileName(originalFileName: String?): String {
        val rawSegment = originalFileName
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.trim()
            .orEmpty()

        val withoutExtension = if (rawSegment.endsWith(PDF_EXTENSION, ignoreCase = true)) {
            rawSegment.dropLast(PDF_EXTENSION.length)
        } else {
            rawSegment
        }

        val sanitizedStem = withoutExtension
            .replace(ILLEGAL_FILENAME_CHARS, "_")
            .trim { it.isWhitespace() || it == '_' || it == '.' }

        val finalStem = sanitizedStem.ifEmpty { DEFAULT_FILE_STEM }
        return if (finalStem.endsWith(SUGGESTED_SUFFIX, ignoreCase = true)) {
            "$finalStem$PDF_EXTENSION"
        } else {
            "$finalStem$SUGGESTED_SUFFIX$PDF_EXTENSION"
        }
    }

    /**
     * Filters out page indices outside `0 until pageCount` (RN-10) and sorts each page's
     * annotations deterministically by `(zOrder ASC, createdAt ASC)`.
     */
    fun filterValidAnnotationsByPage(
        annotationsByPage: Map<Int, List<PdfAnnotation>>,
        pageCount: Int
    ): Map<Int, List<PdfAnnotation>> {
        if (pageCount <= 0 || annotationsByPage.isEmpty()) return emptyMap()
        val result = LinkedHashMap<Int, List<PdfAnnotation>>()
        annotationsByPage.entries
            .sortedBy { it.key }
            .forEach { (pageIndex, annotations) ->
                if (pageIndex in 0 until pageCount && annotations.isNotEmpty()) {
                    result[pageIndex] = annotations.sortedWith(ANNOTATION_ORDER)
                }
            }
        return result
    }

    /**
     * Computes temporary bitmap dimensions for rendering a PDF page before drawing into `PdfDocument`,
     * targeting [preferredScale] while capping the longest side at [maxSidePx] to prevent OOM (RNF-06).
     */
    fun computeRenderDimensions(
        pageWidthPt: Int,
        pageHeightPt: Int,
        preferredScale: Float = DEFAULT_RENDER_SCALE,
        maxSidePx: Int = MAX_RENDER_DIMENSION_PX
    ): PageRenderDimensions {
        val safeWidth = pageWidthPt.coerceAtLeast(MIN_PAGE_DIMENSION)
        val safeHeight = pageHeightPt.coerceAtLeast(MIN_PAGE_DIMENSION)
        val safeScale = if (preferredScale.isFinite() && preferredScale > 0.0f) {
            preferredScale
        } else {
            DEFAULT_RENDER_SCALE
        }
        val safeMaxSide = maxSidePx.coerceAtLeast(MIN_PAGE_DIMENSION)

        val desiredWidth = safeWidth * safeScale
        val desiredHeight = safeHeight * safeScale
        val longestSide = max(desiredWidth, desiredHeight)

        if (longestSide <= safeMaxSide.toFloat()) {
            return PageRenderDimensions(
                widthPx = desiredWidth.roundToInt().coerceAtLeast(MIN_PAGE_DIMENSION),
                heightPx = desiredHeight.roundToInt().coerceAtLeast(MIN_PAGE_DIMENSION)
            )
        }

        val scaleDown = safeMaxSide.toFloat() / longestSide
        return PageRenderDimensions(
            widthPx = (desiredWidth * scaleDown).roundToInt().coerceIn(MIN_PAGE_DIMENSION, safeMaxSide),
            heightPx = (desiredHeight * scaleDown).roundToInt().coerceIn(MIN_PAGE_DIMENSION, safeMaxSide)
        )
    }

    /**
     * Verifies that [headerBytes] begins with the standard `%PDF-` signature.
     */
    fun hasValidPdfHeader(headerBytes: ByteArray): Boolean {
        if (headerBytes.size < PDF_HEADER_SIGNATURE.size) return false
        for (i in PDF_HEADER_SIGNATURE.indices) {
            if (headerBytes[i] != PDF_HEADER_SIGNATURE[i]) return false
        }
        return true
    }

    /**
     * Verifies that [file] exists, is non-empty, and starts with `%PDF-`.
     */
    fun isValidPdfFile(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < PDF_HEADER_SIGNATURE.size.toLong()) {
            return false
        }
        return runCatching {
            val header = ByteArray(PDF_HEADER_SIGNATURE.size)
            FileInputStream(file).use { input ->
                var totalRead = 0
                while (totalRead < header.size) {
                    val read = input.read(header, totalRead, header.size - totalRead)
                    if (read == -1) break
                    totalRead += read
                }
                totalRead == header.size && hasValidPdfHeader(header)
            }
        }.getOrDefault(false)
    }
}
