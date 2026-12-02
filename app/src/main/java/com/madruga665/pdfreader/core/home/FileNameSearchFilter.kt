package com.madruga665.pdfreader.core.home

import com.madruga665.pdfreader.core.model.FolderPdfItem
import com.madruga665.pdfreader.core.model.RecentDocument
import java.text.Normalizer
import java.util.Locale

/**
 * Pure Kotlin, engine-agnostic file name search filter.
 *
 * Performs literal substring matching that is case-insensitive, accent/diacritic-insensitive,
 * trims surrounding whitespace, and preserves the original order of matching items.
 */
object FileNameSearchFilter {

    fun normalize(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return ""
        val decomposed = Normalizer.normalize(trimmed, Normalizer.Form.NFD)
        val stripped = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                stripped.append(ch)
            }
        }
        return stripped.toString().lowercase(Locale.ROOT)
    }

    fun matches(fileName: String, rawQuery: String): Boolean {
        val normalizedQuery = normalize(rawQuery)
        if (normalizedQuery.isEmpty()) return true
        return normalize(fileName).contains(normalizedQuery)
    }

    fun <T> filterByFileName(
        items: List<T>,
        rawQuery: String,
        nameSelector: (T) -> String
    ): List<T> {
        val normalizedQuery = normalize(rawQuery)
        if (normalizedQuery.isEmpty()) return items
        return items.filter { item ->
            normalize(nameSelector(item)).contains(normalizedQuery)
        }
    }

    fun filterRecents(
        documents: List<RecentDocument>,
        rawQuery: String
    ): List<RecentDocument> = filterByFileName(documents, rawQuery) { it.fileName }

    fun filterFolderPdfs(
        pdfs: List<FolderPdfItem>,
        rawQuery: String
    ): List<FolderPdfItem> = filterByFileName(pdfs, rawQuery) { it.fileName }
}
