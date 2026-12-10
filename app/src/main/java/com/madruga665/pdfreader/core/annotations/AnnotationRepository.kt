package com.madruga665.pdfreader.core.annotations

import kotlinx.coroutines.flow.Flow

/**
 * Persistence contract for PDF annotations and per-tool style preferences (RF-12, RF-15, RF-16).
 */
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
