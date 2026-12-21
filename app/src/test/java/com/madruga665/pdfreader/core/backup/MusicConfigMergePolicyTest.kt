package com.madruga665.pdfreader.core.backup

import com.madruga665.pdfreader.core.music.MusicScrollMode
import com.madruga665.pdfreader.core.music.PdfMusicConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicConfigMergePolicyTest {

    private fun config(documentId: String, updatedAt: Long, durationSeconds: Int = 180) = PdfMusicConfig(
        documentId = documentId,
        activeMode = MusicScrollMode.DURATION,
        durationSeconds = durationSeconds,
        createdAt = 1000L,
        updatedAt = updatedAt
    )

    @Test
    fun `merge keeps configs present on only one side`() {
        val local = config("a", 2000L)
        val incoming = config("b", 2000L)

        val result = MusicConfigMergePolicy.merge(listOf(local), listOf(incoming))

        assertEquals(setOf(local, incoming), result.toSet())
        assertEquals(2, result.size)
    }

    @Test
    fun `merge prefers incoming when it is newer`() {
        val local = config("a", 2000L, durationSeconds = 100)
        val incoming = config("a", 3000L, durationSeconds = 200)

        assertEquals(listOf(incoming), MusicConfigMergePolicy.merge(listOf(local), listOf(incoming)))
    }

    @Test
    fun `merge prefers local when it is newer`() {
        val local = config("a", 4000L, durationSeconds = 100)
        val incoming = config("a", 3000L, durationSeconds = 200)

        assertEquals(listOf(local), MusicConfigMergePolicy.merge(listOf(local), listOf(incoming)))
    }

    @Test
    fun `merge prefers local on updatedAt tie`() {
        val local = config("a", 3000L, durationSeconds = 100)
        val incoming = config("a", 3000L, durationSeconds = 200)

        assertEquals(listOf(local), MusicConfigMergePolicy.merge(listOf(local), listOf(incoming)))
    }

    @Test
    fun `merge output has no duplicate documentIds`() {
        val local = listOf(config("a", 2000L), config("b", 2000L))
        val incoming = listOf(config("a", 2500L), config("b", 1500L), config("c", 1000L))

        val result = MusicConfigMergePolicy.merge(local, incoming)

        assertEquals(result.map { it.documentId }.distinct(), result.map { it.documentId })
        assertEquals(setOf("a", "b", "c"), result.map { it.documentId }.toSet())
    }

    @Test
    fun `remapAndFilter applies transitive remap`() {
        val result = MusicConfigMergePolicy.remapAndFilter(
            configs = listOf(config("old", 2000L)),
            idRemap = mapOf("old" to "mid", "mid" to "final"),
            validDocumentIds = setOf("final")
        )

        assertEquals(listOf(config("final", 2000L)), result)
    }

    @Test
    fun `remapAndFilter drops configs of missing documents`() {
        val result = MusicConfigMergePolicy.remapAndFilter(
            configs = listOf(config("gone", 2000L), config("kept", 2000L)),
            idRemap = emptyMap(),
            validDocumentIds = setOf("kept")
        )

        assertEquals(listOf(config("kept", 2000L)), result)
    }

    @Test
    fun `remapAndFilter keeps newest on collision after remap`() {
        val result = MusicConfigMergePolicy.remapAndFilter(
            configs = listOf(config("dup", 3000L, durationSeconds = 300), config("target", 2000L, durationSeconds = 200)),
            idRemap = mapOf("dup" to "target"),
            validDocumentIds = setOf("target")
        )

        assertEquals(listOf(config("target", 3000L, durationSeconds = 300)), result)
    }

    @Test
    fun `remapAndFilter with no valid documents returns empty`() {
        assertTrue(
            MusicConfigMergePolicy.remapAndFilter(listOf(config("a", 1000L)), emptyMap(), emptySet()).isEmpty()
        )
    }
}
