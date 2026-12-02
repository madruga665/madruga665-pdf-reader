package com.madruga665.pdfreader.core.home

import com.madruga665.pdfreader.core.model.FolderPdfItem
import com.madruga665.pdfreader.core.model.RecentDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileNameSearchFilterTest {

    @Test
    fun matches_blankOrWhitespaceQuery_returnsTrue() {
        assertTrue(FileNameSearchFilter.matches("Relatório Anual.pdf", ""))
        assertTrue(FileNameSearchFilter.matches("Relatório Anual.pdf", "   \t  "))
    }

    @Test
    fun matches_isCaseAndAccentInsensitive() {
        assertTrue(FileNameSearchFilter.matches("Relatório Anual.pdf", "relatorio"))
        assertTrue(FileNameSearchFilter.matches("Cálculo I.pdf", "CALCULO"))
        assertTrue(FileNameSearchFilter.matches("Ação_Trabalhista.pdf", "acao"))
        assertTrue(FileNameSearchFilter.matches("manual kotlin.pdf", "KÓTLÌN"))
        assertFalse(FileNameSearchFilter.matches("Manual Kotlin.pdf", "java"))
    }

    @Test
    fun matches_trimsLeadingAndTrailingWhitespace() {
        assertTrue(FileNameSearchFilter.matches("Contrato_2026.pdf", "  contrato  "))
        assertFalse(FileNameSearchFilter.matches("Contrato_2026.pdf", "  inexistente  "))
    }

    @Test
    fun matches_treatsRegexMetacharactersAsLiteralText() {
        assertTrue(FileNameSearchFilter.matches("Boleto (final) [2026]+v2.pdf", "(final)"))
        assertTrue(FileNameSearchFilter.matches("Boleto (final) [2026]+v2.pdf", "[2026]+v2.pdf"))
        assertFalse(FileNameSearchFilter.matches("Boleto final 2026.pdf", "(final)"))
        assertFalse(FileNameSearchFilter.matches("RelatorioXpdf", ".pdf"))
        assertTrue(FileNameSearchFilter.matches("Relatorio.pdf", ".pdf"))
    }

    @Test
    fun filterRecents_preservesOriginalOrderAndFiltersByFileName() {
        val docs = listOf(
            sampleRecent("1", "Álgebra Linear.pdf"),
            sampleRecent("2", "Manual Kotlin.pdf"),
            sampleRecent("3", "Apostila de Algebra Aplicada.pdf"),
            sampleRecent("4", "Física Clássica.pdf")
        )

        val result = FileNameSearchFilter.filterRecents(docs, "  algebra ")

        assertEquals(listOf("1", "3"), result.map { it.id })
    }

    @Test
    fun filterFolderPdfs_returnsAllWhenQueryBlankAndFiltersWhenActive() {
        val pdfs = listOf(
            FolderPdfItem(uri = "content://pdf/1", fileName = "Cálculo I.pdf"),
            FolderPdfItem(uri = "content://pdf/2", fileName = "Cálculo II.pdf"),
            FolderPdfItem(uri = "content://pdf/3", fileName = "Física I.pdf")
        )

        assertEquals(pdfs, FileNameSearchFilter.filterFolderPdfs(pdfs, "   "))

        val filtered = FileNameSearchFilter.filterFolderPdfs(pdfs, "calculo")
        assertEquals(listOf("content://pdf/1", "content://pdf/2"), filtered.map { it.uri })
    }

    @Test
    fun filterFolderPdfs_handlesLargeListQuicklyAndAccurately() {
        val pdfs = (1..500).map { index ->
            val name = if (index % 50 == 0) "Relatório Especial $index.pdf" else "Documento Padrão $index.pdf"
            FolderPdfItem(uri = "content://pdf/$index", fileName = name)
        }

        val startNanos = System.nanoTime()
        val filtered = FileNameSearchFilter.filterFolderPdfs(pdfs, "relatorio especial")
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L

        assertEquals(10, filtered.size)
        assertEquals("Relatório Especial 50.pdf", filtered.first().fileName)
        assertEquals("Relatório Especial 500.pdf", filtered.last().fileName)
        assertTrue("Expected filtering 500 items under 100ms, took ${elapsedMs}ms", elapsedMs < 100L)
    }

    private fun sampleRecent(id: String, fileName: String): RecentDocument = RecentDocument(
        id = id,
        uri = "content://pdf/$id",
        fileName = fileName,
        pageCount = 10,
        lastReadPageIndex = 0,
        progressRatio = 0.1f,
        lastAccessedTimestamp = 1_764_000_000_000L + id.toLong()
    )
}
