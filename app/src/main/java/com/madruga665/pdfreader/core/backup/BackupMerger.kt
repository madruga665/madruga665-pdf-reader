package com.madruga665.pdfreader.core.backup

import com.madruga665.pdfreader.core.annotations.PdfAnnotation
import com.madruga665.pdfreader.core.model.AppThemeMode
import com.madruga665.pdfreader.core.model.FavoriteFolder
import com.madruga665.pdfreader.core.model.PdfDocumentRecord
import com.madruga665.pdfreader.core.model.SpeedPreset

object BackupMerger {

    fun merge(
        local: BackupPayload,
        incoming: BackupPayload,
        mode: RestoreMode
    ): BackupPayload {
        if (mode == RestoreMode.REPLACE) {
            val idRemap = mutableMapOf<String, String>()
            val deduplicatedDocs = deduplicateDocuments(incoming.documents, idRemap)
            val validDocIds = deduplicatedDocs.mapTo(HashSet()) { it.id }
            val replacedAnnotations = mergeAnnotations(
                localAnnotations = emptyList(),
                incomingAnnotations = incoming.annotations,
                documentIdRemap = idRemap,
                validDocumentIds = validDocIds
            )
            return incoming.copy(
                schemaVersion = CURRENT_BACKUP_SCHEMA_VERSION,
                globalDefaultSpeedPxPerSec = PdfDocumentRecord.sanitizeSpeed(incoming.globalDefaultSpeedPxPerSec),
                documents = deduplicatedDocs,
                favoriteFolders = incoming.favoriteFolders
                    .distinctBy { it.treeUri }
                    .sortedByDescending { it.pinnedTimestamp },
                annotations = replacedAnnotations,
                themeMode = incoming.themeMode,
                musicConfigs = MusicConfigMergePolicy.remapAndFilter(incoming.musicConfigs, idRemap, validDocIds)
            )
        }

        val defaultSpeed = SpeedPreset.MEDIUM.speedPxPerSec
        val resolvedGlobalSpeed = if (
            local.globalDefaultSpeedPxPerSec == defaultSpeed &&
            incoming.globalDefaultSpeedPxPerSec != defaultSpeed
        ) {
            incoming.globalDefaultSpeedPxPerSec
        } else {
            local.globalDefaultSpeedPxPerSec
        }.let(PdfDocumentRecord::sanitizeSpeed)

        val resolvedThemeMode = if (
            local.themeMode == AppThemeMode.SYSTEM &&
            incoming.themeMode != AppThemeMode.SYSTEM
        ) {
            incoming.themeMode
        } else {
            local.themeMode
        }

        val documentIdRemap = mutableMapOf<String, String>()
        val mergedDocuments = mergeDocuments(local.documents, incoming.documents, documentIdRemap)
        val validDocumentIds = mergedDocuments.mapTo(HashSet()) { it.id }
        val mergedFolders = mergeFolders(local.favoriteFolders, incoming.favoriteFolders)
        val mergedAnnotations = mergeAnnotations(
            localAnnotations = local.annotations,
            incomingAnnotations = incoming.annotations,
            documentIdRemap = documentIdRemap,
            validDocumentIds = validDocumentIds
        )

        return BackupPayload(
            schemaVersion = CURRENT_BACKUP_SCHEMA_VERSION,
            exportedAt = maxOf(local.exportedAt, incoming.exportedAt),
            appVersion = local.appVersion.ifBlank { incoming.appVersion },
            globalDefaultSpeedPxPerSec = resolvedGlobalSpeed,
            documents = mergedDocuments,
            favoriteFolders = mergedFolders,
            annotations = mergedAnnotations,
            themeMode = resolvedThemeMode,
            musicConfigs = MusicConfigMergePolicy.merge(
                local = MusicConfigMergePolicy.remapAndFilter(local.musicConfigs, documentIdRemap, validDocumentIds),
                incoming = MusicConfigMergePolicy.remapAndFilter(incoming.musicConfigs, documentIdRemap, validDocumentIds)
            )
        )
    }

    private fun mergeDocuments(
        local: List<PdfDocumentRecord>,
        incoming: List<PdfDocumentRecord>,
        documentIdRemap: MutableMap<String, String>
    ): List<PdfDocumentRecord> {
        val merged = mutableListOf<PdfDocumentRecord>()
        merged.addAll(deduplicateDocuments(local, documentIdRemap))

        for (inc in deduplicateDocuments(incoming, documentIdRemap)) {
            val matchingIndices = merged.indices.filter { idx ->
                val existing = merged[idx]
                existing.id == inc.id || existing.documentUri == inc.documentUri
            }
            if (matchingIndices.isEmpty()) {
                merged.add(inc)
            } else {
                val colliding = matchingIndices.map { merged[it] }
                val candidates = colliding + inc

                // Prefer local record on timestamp tie
                val winner = candidates.reduce { best, candidate ->
                    if (candidate.lastAccessedAt > best.lastAccessedAt) candidate else best
                }
                val stableId = colliding.firstOrNull { it.id == winner.id }?.id
                    ?: colliding.firstOrNull { it.id == inc.id }?.id
                    ?: colliding.first().id

                candidates.forEach { candidate ->
                    if (candidate.id != stableId) {
                        recordRemap(documentIdRemap, candidate.id, stableId)
                    }
                }

                val sortedByRecency = candidates.sortedByDescending { it.lastAccessedAt }
                val resolvedCustomSpeed = winner.customDefaultSpeedPxPerSec
                    ?: sortedByRecency.firstNotNullOfOrNull { it.customDefaultSpeedPxPerSec }
                val resolvedFileName = winner.fileName.ifBlank {
                    sortedByRecency.firstNotNullOfOrNull { it.fileName.takeIf(String::isNotBlank) }
                        ?: PdfDocumentRecord.DEFAULT_FILE_NAME
                }
                val resolvedIsInRecents = candidates.any { it.isInRecents }

                merged[matchingIndices.first()] = winner.copy(
                    id = stableId,
                    customDefaultSpeedPxPerSec = resolvedCustomSpeed,
                    fileName = resolvedFileName,
                    isInRecents = resolvedIsInRecents
                )

                for (extraIndex in matchingIndices.drop(1).asReversed()) {
                    merged.removeAt(extraIndex)
                }
            }
        }

        return merged.sortedByDescending { it.lastAccessedAt }
    }

    private fun deduplicateDocuments(
        documents: List<PdfDocumentRecord>,
        documentIdRemap: MutableMap<String, String>
    ): List<PdfDocumentRecord> {
        val seenIds = mutableSetOf<String>()
        val uriToKeptId = mutableMapOf<String, String>()
        val result = mutableListOf<PdfDocumentRecord>()
        for (doc in documents.sortedByDescending { it.lastAccessedAt }) {
            if (doc.id in seenIds) continue
            val existingIdForUri = uriToKeptId[doc.documentUri]
            if (existingIdForUri != null) {
                recordRemap(documentIdRemap, doc.id, existingIdForUri)
                continue
            }
            seenIds.add(doc.id)
            uriToKeptId[doc.documentUri] = doc.id
            result.add(doc)
        }
        return result
    }

    private fun mergeAnnotations(
        localAnnotations: List<PdfAnnotation>,
        incomingAnnotations: List<PdfAnnotation>,
        documentIdRemap: Map<String, String>,
        validDocumentIds: Set<String>
    ): List<PdfAnnotation> {
        if (validDocumentIds.isEmpty()) return emptyList()
        if (localAnnotations.isEmpty() && incomingAnnotations.isEmpty()) return emptyList()

        val byId = LinkedHashMap<String, PdfAnnotation>()

        fun absorb(raw: PdfAnnotation) {
            val remappedDocId = resolveDocumentId(raw.documentId, documentIdRemap)
            if (remappedDocId !in validDocumentIds) return
            val resolved = if (remappedDocId == raw.documentId) raw else raw.withDocumentId(remappedDocId)
            val existing = byId[resolved.id]
            // Strictly greater updatedAt replaces existing; ties preserve earlier/local entry.
            if (existing == null || resolved.updatedAt > existing.updatedAt) {
                byId[resolved.id] = resolved
            }
        }

        localAnnotations.forEach(::absorb)
        incomingAnnotations.forEach(::absorb)

        return byId.values.sortedWith(
            compareBy<PdfAnnotation>(
                { it.documentId },
                { it.pageIndex },
                { it.zOrder },
                { it.createdAt },
                { it.id }
            )
        )
    }

    private fun recordRemap(
        remap: MutableMap<String, String>,
        fromId: String,
        toId: String
    ) {
        val finalTarget = resolveDocumentId(toId, remap)
        if (fromId == finalTarget) return
        remap[fromId] = finalTarget
        remap.entries.forEach { entry ->
            if (entry.value == fromId) {
                entry.setValue(finalTarget)
            }
        }
    }

    internal fun resolveDocumentId(
        id: String,
        remap: Map<String, String>
    ): String {
        var current = id
        val visited = mutableSetOf<String>()
        while (true) {
            val next = remap[current] ?: return current
            if (!visited.add(current)) return current
            current = next
        }
    }

    private fun mergeFolders(
        local: List<FavoriteFolder>,
        incoming: List<FavoriteFolder>
    ): List<FavoriteFolder> {
        val result = linkedMapOf<String, FavoriteFolder>()
        local.forEach { result[it.treeUri] = it }

        incoming.forEach { inc ->
            val existing = result[inc.treeUri]
            if (existing == null || inc.pinnedTimestamp > existing.pinnedTimestamp) {
                result[inc.treeUri] = inc
            }
        }
        return result.values.sortedByDescending { it.pinnedTimestamp }
    }
}
