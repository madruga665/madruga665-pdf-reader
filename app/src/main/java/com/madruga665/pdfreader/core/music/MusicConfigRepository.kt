package com.madruga665.pdfreader.core.music

interface MusicConfigRepository {
    suspend fun get(documentId: String): PdfMusicConfig?
    suspend fun upsert(config: PdfMusicConfig)
    suspend fun setActiveMode(documentId: String, mode: MusicScrollMode, nowMillis: Long)
    suspend fun delete(documentId: String)
    suspend fun getAllSnapshot(): List<PdfMusicConfig>
}
