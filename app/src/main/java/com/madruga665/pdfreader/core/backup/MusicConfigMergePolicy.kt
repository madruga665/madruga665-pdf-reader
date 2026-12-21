package com.madruga665.pdfreader.core.backup

import com.madruga665.pdfreader.core.music.PdfMusicConfig

object MusicConfigMergePolicy {

    fun merge(local: List<PdfMusicConfig>, incoming: List<PdfMusicConfig>): List<PdfMusicConfig> {
        val byDocumentId = LinkedHashMap<String, PdfMusicConfig>()
        (local + incoming).forEach { config -> keepNewest(byDocumentId, config) }
        return byDocumentId.values.toList()
    }

    fun remapAndFilter(
        configs: List<PdfMusicConfig>,
        idRemap: Map<String, String>,
        validDocumentIds: Set<String>
    ): List<PdfMusicConfig> {
        val byDocumentId = LinkedHashMap<String, PdfMusicConfig>()
        configs.forEach { config ->
            val resolvedId = BackupMerger.resolveDocumentId(config.documentId, idRemap)
            if (resolvedId !in validDocumentIds) return@forEach
            keepNewest(byDocumentId, if (resolvedId == config.documentId) config else config.copy(documentId = resolvedId))
        }
        return byDocumentId.values.toList()
    }

    private fun keepNewest(byDocumentId: MutableMap<String, PdfMusicConfig>, config: PdfMusicConfig) {
        val existing = byDocumentId[config.documentId]
        if (existing == null || config.updatedAt > existing.updatedAt) {
            byDocumentId[config.documentId] = config
        }
    }
}
