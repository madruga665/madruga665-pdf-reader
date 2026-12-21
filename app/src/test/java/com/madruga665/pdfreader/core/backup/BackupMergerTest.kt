package com.madruga665.pdfreader.core.backup

import com.madruga665.pdfreader.core.annotations.AnnotationPalette
import com.madruga665.pdfreader.core.annotations.NormalizedPoint
import com.madruga665.pdfreader.core.annotations.PdfAnnotation
import com.madruga665.pdfreader.core.annotations.ShapeKind
import com.madruga665.pdfreader.core.annotations.StrokeKind
import com.madruga665.pdfreader.core.model.AppThemeMode
import com.madruga665.pdfreader.core.model.FavoriteFolder
import com.madruga665.pdfreader.core.model.PdfDocumentRecord
import com.madruga665.pdfreader.core.music.MusicScrollMode
import com.madruga665.pdfreader.core.music.PdfMusicConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupMergerTest {

    @Test
    fun replaceMode_returnsIncomingDataOnly() {
        val local = BackupPayload(
            exportedAt = 1000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 110f,
            documents = listOf(
                PdfDocumentRecord.createSanitized(
                    id = "local-id",
                    documentUri = "content://pdf/local",
                    fileName = "local.pdf",
                    pageCount = 10,
                    currentPageIndex = 1,
                    normalizedScrollRatio = 0.1f,
                    lastAccessedAt = 5000L
                )
            ),
            favoriteFolders = listOf(
                FavoriteFolder("content://tree/local", "Local", "", 5000L, 1)
            )
        )
        val incoming = BackupPayload(
            exportedAt = 2000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 145f,
            documents = listOf(
                PdfDocumentRecord.createSanitized(
                    id = "backup-id",
                    documentUri = "content://pdf/backup",
                    fileName = "backup.pdf",
                    pageCount = 20,
                    currentPageIndex = 4,
                    normalizedScrollRatio = 0.2f,
                    customDefaultSpeedPxPerSec = 180f,
                    lastAccessedAt = 2000L
                )
            ),
            favoriteFolders = listOf(
                FavoriteFolder("content://tree/backup", "Backup", "", 2000L, 3)
            )
        )

        val result = BackupMerger.merge(local, incoming, RestoreMode.REPLACE)

        assertEquals(145f, result.globalDefaultSpeedPxPerSec, 0.001f)
        assertEquals(listOf("backup-id"), result.documents.map { it.id })
        assertEquals(listOf("content://pdf/backup"), result.documents.map { it.documentUri })
        assertEquals(listOf("content://tree/backup"), result.favoriteFolders.map { it.treeUri })
    }

    @Test
    fun mergeMode_preservesLocalAndResolvesSameUriOrIdWithoutDuplicates() {
        val local = BackupPayload(
            exportedAt = 1000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 90f, // built-in default -> adopts incoming custom global speed
            documents = listOf(
                PdfDocumentRecord.createSanitized(
                    id = "id-shared-local",
                    documentUri = "content://pdf/shared",
                    fileName = "shared.pdf",
                    pageCount = 50,
                    currentPageIndex = 10,
                    normalizedScrollRatio = 0.2f,
                    preferredSpeedPxPerSec = 120f,
                    customDefaultSpeedPxPerSec = null,
                    lastAccessedAt = 9000L
                ),
                PdfDocumentRecord.createSanitized(
                    id = "id-local-only",
                    documentUri = "content://pdf/local_only",
                    fileName = "local_only.pdf",
                    pageCount = 8,
                    currentPageIndex = 2,
                    lastAccessedAt = 3000L
                )
            ),
            favoriteFolders = listOf(
                FavoriteFolder("content://tree/local", "Local", "", 4000L, 2)
            )
        )

        val incoming = BackupPayload(
            exportedAt = 2000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 130f,
            documents = listOf(
                PdfDocumentRecord.createSanitized(
                    id = "id-shared-backup",
                    documentUri = "content://pdf/shared",
                    fileName = "shared.pdf",
                    pageCount = 50,
                    currentPageIndex = 3,
                    normalizedScrollRatio = 0.06f,
                    preferredSpeedPxPerSec = 100f,
                    customDefaultSpeedPxPerSec = 175f,
                    lastAccessedAt = 5000L
                ),
                PdfDocumentRecord.createSanitized(
                    id = "id-incoming-only",
                    documentUri = "content://pdf/incoming_only",
                    fileName = "incoming.pdf",
                    pageCount = 30,
                    currentPageIndex = 5,
                    customDefaultSpeedPxPerSec = 200f,
                    lastAccessedAt = 6000L
                )
            ),
            favoriteFolders = listOf(
                FavoriteFolder("content://tree/backup", "Backup", "", 7000L, 5)
            )
        )

        val merged = BackupMerger.merge(local, incoming, RestoreMode.MERGE)

        assertEquals(130f, merged.globalDefaultSpeedPxPerSec, 0.001f)
        assertEquals(3, merged.documents.size)
        assertEquals(3, merged.documents.map { it.id }.toSet().size)
        assertEquals(3, merged.documents.map { it.documentUri }.toSet().size)

        val shared = merged.documents.first { it.documentUri == "content://pdf/shared" }
        assertEquals(10, shared.currentPageIndex) // kept newer local reading position
        assertEquals(175f, shared.customDefaultSpeedPxPerSec ?: 0f, 0.001f) // preserved custom speed from backup

        assertEquals(2, merged.favoriteFolders.size)
        assertTrue(merged.favoriteFolders.any { it.treeUri == "content://tree/local" })
        assertTrue(merged.favoriteFolders.any { it.treeUri == "content://tree/backup" })
    }

    @Test
    fun mergeMode_matchesBySameIdEvenWhenUriDiffersWithoutDuplicatingId() {
        val local = BackupPayload(
            exportedAt = 1000L,
            appVersion = "1.0.0",
            documents = listOf(
                PdfDocumentRecord.createSanitized(
                    id = "same-uuid",
                    documentUri = "content://pdf/new_location.pdf",
                    fileName = "new_location.pdf",
                    pageCount = 20,
                    currentPageIndex = 8,
                    lastAccessedAt = 9000L
                )
            )
        )
        val incoming = BackupPayload(
            exportedAt = 2000L,
            appVersion = "1.0.0",
            documents = listOf(
                PdfDocumentRecord.createSanitized(
                    id = "same-uuid",
                    documentUri = "content://pdf/old_location.pdf",
                    fileName = "old_location.pdf",
                    pageCount = 20,
                    currentPageIndex = 2,
                    customDefaultSpeedPxPerSec = 165f,
                    lastAccessedAt = 4000L
                )
            )
        )

        val merged = BackupMerger.merge(local, incoming, RestoreMode.MERGE)
        assertEquals(1, merged.documents.size)
        assertEquals("same-uuid", merged.documents[0].id)
        assertEquals("content://pdf/new_location.pdf", merged.documents[0].documentUri)
        assertEquals(165f, merged.documents[0].customDefaultSpeedPxPerSec ?: 0f, 0.001f)
    }

    @Test
    fun mergeMode_preservesAlreadyCustomizedLocalGlobalSpeed() {
        val local = BackupPayload(
            exportedAt = 1000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 140f
        )
        val incoming = BackupPayload(
            exportedAt = 2000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 180f
        )

        val merged = BackupMerger.merge(local, incoming, RestoreMode.MERGE)
        assertEquals(140f, merged.globalDefaultSpeedPxPerSec, 0.001f)
    }

    @Test
    fun mergeMode_withEmptyBackup_preservesAllLocalData() {
        val local = BackupPayload(
            exportedAt = 5000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 135f,
            documents = listOf(
                PdfDocumentRecord.createSanitized(
                    id = "local-1",
                    documentUri = "content://pdf/local",
                    fileName = "local.pdf",
                    pageCount = 40,
                    currentPageIndex = 8,
                    normalizedScrollRatio = 0.2f,
                    customDefaultSpeedPxPerSec = 160f,
                    lastAccessedAt = 5000L
                )
            ),
            favoriteFolders = listOf(
                FavoriteFolder("content://tree/local", "Local", "primary:Local", 5000L, 2)
            )
        )
        val emptyIncoming = BackupPayload(
            exportedAt = 6000L,
            appVersion = "1.0.0",
            globalDefaultSpeedPxPerSec = 90f,
            documents = emptyList(),
            favoriteFolders = emptyList()
        )

        val merged = BackupMerger.merge(local, emptyIncoming, RestoreMode.MERGE)

        assertEquals(135f, merged.globalDefaultSpeedPxPerSec, 0.001f)
        assertEquals(local.documents, merged.documents)
        assertEquals(local.favoriteFolders, merged.favoriteFolders)
    }

    @Test
    fun mergeMode_crossCollisionIdAndUri_incomingNewer_mergesWithoutDuplicates() {
        val local = BackupPayload(
            exportedAt = 200L,
            appVersion = "1.0.0",
            documents = listOf(
                PdfDocumentRecord.createSanitized(
                    id = "A",
                    documentUri = "u1",
                    fileName = "a_old.pdf",
                    pageCount = 10,
                    currentPageIndex = 1,
                    customDefaultSpeedPxPerSec = null,
                    isInRecents = false,
                    lastAccessedAt = 100L
                ),
                PdfDocumentRecord.createSanitized(
                    id = "B",
                    documentUri = "u2",
                    fileName = "b_local.pdf",
                    pageCount = 10,
                    currentPageIndex = 4,
                    customDefaultSpeedPxPerSec = 180f,
                    isInRecents = true,
                    lastAccessedAt = 200L
                )
            )
        )
        val incoming = BackupPayload(
            exportedAt = 300L,
            appVersion = "1.0.0",
            documents = listOf(
                PdfDocumentRecord.createSanitized(
                    id = "A",
                    documentUri = "u2",
                    fileName = "a_incoming.pdf",
                    pageCount = 10,
                    currentPageIndex = 6,
                    customDefaultSpeedPxPerSec = null,
                    isInRecents = false,
                    lastAccessedAt = 300L
                )
            )
        )

        val merged = BackupMerger.merge(local, incoming, RestoreMode.MERGE)

        assertEquals(1, merged.documents.size)
        val doc = merged.documents.single()
        assertEquals("A", doc.id)
        assertEquals("u2", doc.documentUri)
        assertEquals(6, doc.currentPageIndex)
        assertEquals(180f, doc.customDefaultSpeedPxPerSec ?: 0f, 0.001f)
        assertTrue(doc.isInRecents)
    }

    @Test
    fun mergeMode_crossCollisionIdAndUri_localNewer_preservesLocalWinnerAndNoDuplicates() {
        val local = BackupPayload(
            exportedAt = 400L,
            appVersion = "1.0.0",
            documents = listOf(
                PdfDocumentRecord.createSanitized(
                    id = "A",
                    documentUri = "u1",
                    fileName = "a_old.pdf",
                    pageCount = 10,
                    currentPageIndex = 1,
                    customDefaultSpeedPxPerSec = 150f,
                    isInRecents = false,
                    lastAccessedAt = 100L
                ),
                PdfDocumentRecord.createSanitized(
                    id = "B",
                    documentUri = "u2",
                    fileName = "b_local_newer.pdf",
                    pageCount = 10,
                    currentPageIndex = 8,
                    customDefaultSpeedPxPerSec = null,
                    isInRecents = true,
                    lastAccessedAt = 400L
                )
            )
        )
        val incoming = BackupPayload(
            exportedAt = 300L,
            appVersion = "1.0.0",
            documents = listOf(
                PdfDocumentRecord.createSanitized(
                    id = "A",
                    documentUri = "u2",
                    fileName = "a_incoming.pdf",
                    pageCount = 10,
                    currentPageIndex = 6,
                    customDefaultSpeedPxPerSec = 180f,
                    isInRecents = false,
                    lastAccessedAt = 300L
                )
            )
        )

        val merged = BackupMerger.merge(local, incoming, RestoreMode.MERGE)

        assertEquals(1, merged.documents.size)
        val doc = merged.documents.single()
        assertEquals("B", doc.id)
        assertEquals("u2", doc.documentUri)
        assertEquals(8, doc.currentPageIndex)
        assertEquals(180f, doc.customDefaultSpeedPxPerSec ?: 0f, 0.001f)
        assertTrue(doc.isInRecents)
    }

    @Test
    fun replaceMode_replacesAnnotationsFiltersOrphansAndDeduplicatesById() {
        val localDoc = PdfDocumentRecord.createSanitized(
            id = "local-doc",
            documentUri = "content://pdf/local",
            fileName = "local.pdf",
            pageCount = 5,
            lastAccessedAt = 1000L
        )
        val incomingDoc = PdfDocumentRecord.createSanitized(
            id = "inc-doc",
            documentUri = "content://pdf/inc",
            fileName = "inc.pdf",
            pageCount = 5,
            lastAccessedAt = 2000L
        )
        val localAnn = sampleNote("local-ann", "local-doc", text = "Local", updatedAt = 1000L)
        val incAnnOlder = sampleNote("dup-ann", "inc-doc", text = "Older", updatedAt = 2000L)
        val incAnnNewer = sampleNote("dup-ann", "inc-doc", text = "Newer", updatedAt = 3000L)
        val orphanAnn = sampleNote("orphan-ann", "missing-doc", text = "Orphan", updatedAt = 4000L)

        val local = BackupPayload(
            exportedAt = 1000L,
            appVersion = "1.0.0",
            documents = listOf(localDoc),
            annotations = listOf(localAnn)
        )
        val incoming = BackupPayload(
            exportedAt = 4000L,
            appVersion = "1.0.0",
            documents = listOf(incomingDoc),
            annotations = listOf(incAnnOlder, incAnnNewer, orphanAnn)
        )

        val result = BackupMerger.merge(local, incoming, RestoreMode.REPLACE)
        assertEquals(CURRENT_BACKUP_SCHEMA_VERSION, result.schemaVersion)
        assertEquals(1, result.annotations.size)
        val kept = result.annotations.single() as PdfAnnotation.TextNote
        assertEquals("dup-ann", kept.id)
        assertEquals("Newer", kept.text)
        assertEquals("inc-doc", kept.documentId)
        assertEquals(1, result.toSummary().annotationsCount)
    }

    @Test
    fun mergeMode_remapsDocumentIdOnUriCollisionAndDeduplicatesAnnotationsPreferringLocalOnTie() {
        val localShared = PdfDocumentRecord.createSanitized(
            id = "id-local-shared",
            documentUri = "content://pdf/shared",
            fileName = "shared.pdf",
            pageCount = 10,
            lastAccessedAt = 9000L
        )
        val incomingShared = PdfDocumentRecord.createSanitized(
            id = "id-incoming-shared",
            documentUri = "content://pdf/shared",
            fileName = "shared.pdf",
            pageCount = 10,
            lastAccessedAt = 5000L
        )

        val localOnlyAnn = sampleStroke("ann-local-only", "id-local-shared", pageIndex = 0, zOrder = 0, updatedAt = 1000L)
        val tieLocalAnn = sampleNote("ann-tie", "id-local-shared", text = "Local Tie", updatedAt = 5000L)
        val oldLocalAnn = sampleNote("ann-updated", "id-local-shared", text = "Old Local", updatedAt = 4000L)

        val incomingOnlyAnn = sampleStroke("ann-inc-only", "id-incoming-shared", pageIndex = 1, zOrder = 0, updatedAt = 2000L)
        val tieIncomingAnn = sampleNote("ann-tie", "id-incoming-shared", text = "Incoming Tie", updatedAt = 5000L)
        val newerIncomingAnn = sampleNote("ann-updated", "id-incoming-shared", text = "Newer Incoming", updatedAt = 7000L)

        val local = BackupPayload(
            exportedAt = 9000L,
            appVersion = "1.0.0",
            documents = listOf(localShared),
            annotations = listOf(localOnlyAnn, tieLocalAnn, oldLocalAnn)
        )
        val incoming = BackupPayload(
            exportedAt = 8000L,
            appVersion = "1.0.0",
            documents = listOf(incomingShared),
            annotations = listOf(incomingOnlyAnn, tieIncomingAnn, newerIncomingAnn)
        )

        val merged = BackupMerger.merge(local, incoming, RestoreMode.MERGE)
        assertEquals(1, merged.documents.size)
        val winningDocId = merged.documents.single().id
        assertEquals("id-local-shared", winningDocId)

        assertEquals(4, merged.annotations.size)
        assertTrue(merged.annotations.all { it.documentId == winningDocId })

        val byId = merged.annotations.associateBy { it.id }
        assertTrue("ann-local-only" in byId)
        assertTrue("ann-inc-only" in byId)
        assertEquals("Local Tie", (byId["ann-tie"] as PdfAnnotation.TextNote).text)
        assertEquals("Newer Incoming", (byId["ann-updated"] as PdfAnnotation.TextNote).text)
    }

    @Test
    fun mergeMode_crossCollisionRemapsAbsorbedLocalDocumentAnnotationsToWinningId() {
        val localA = PdfDocumentRecord.createSanitized(
            id = "A",
            documentUri = "u1",
            fileName = "a.pdf",
            pageCount = 10,
            lastAccessedAt = 100L
        )
        val localB = PdfDocumentRecord.createSanitized(
            id = "B",
            documentUri = "u2",
            fileName = "b.pdf",
            pageCount = 10,
            lastAccessedAt = 200L
        )
        val incomingA = PdfDocumentRecord.createSanitized(
            id = "A",
            documentUri = "u2",
            fileName = "a_new.pdf",
            pageCount = 10,
            lastAccessedAt = 300L
        )

        val annOnLocalB = sampleNote("ann-b", "B", text = "From B", createdAt = 200L, updatedAt = 200L)
        val annOnIncA = sampleNote("ann-a", "A", text = "From A", createdAt = 300L, updatedAt = 300L)

        val merged = BackupMerger.merge(
            local = BackupPayload(exportedAt = 200L, appVersion = "1.0.0", documents = listOf(localA, localB), annotations = listOf(annOnLocalB)),
            incoming = BackupPayload(exportedAt = 300L, appVersion = "1.0.0", documents = listOf(incomingA), annotations = listOf(annOnIncA)),
            mode = RestoreMode.MERGE
        )

        assertEquals(1, merged.documents.size)
        assertEquals("A", merged.documents.single().id)
        assertEquals(2, merged.annotations.size)
        assertTrue(merged.annotations.all { it.documentId == "A" })
    }

    @Test
    fun mergeMode_withLegacyV1EmptyAnnotations_preservesLocalAnnotations() {
        val localDoc = PdfDocumentRecord.createSanitized(
            id = "local-1",
            documentUri = "content://pdf/local",
            fileName = "local.pdf",
            pageCount = 10,
            lastAccessedAt = 5000L
        )
        val localAnn = sampleNote("ann-1", "local-1", text = "Keep me", updatedAt = 5000L)

        val merged = BackupMerger.merge(
            local = BackupPayload(exportedAt = 5000L, appVersion = "1.0.0", documents = listOf(localDoc), annotations = listOf(localAnn)),
            incoming = BackupPayload(schemaVersion = 1, exportedAt = 4000L, appVersion = "1.0.0", documents = emptyList(), annotations = emptyList()),
            mode = RestoreMode.MERGE
        )

        assertEquals(listOf(localAnn), merged.annotations)
    }

    @Test
    fun replaceMode_adoptsIncomingThemeModeForAllNineCombinations() {
        for (localTheme in AppThemeMode.entries) {
            for (incomingTheme in AppThemeMode.entries) {
                val local = BackupPayload(
                    exportedAt = 1000L,
                    appVersion = "1.0.0",
                    themeMode = localTheme
                )
                val incoming = BackupPayload(
                    exportedAt = 2000L,
                    appVersion = "1.0.0",
                    themeMode = incomingTheme
                )

                val result = BackupMerger.merge(local, incoming, RestoreMode.REPLACE)
                assertEquals(
                    "REPLACE failed for local=$localTheme, incoming=$incomingTheme",
                    incomingTheme,
                    result.themeMode
                )
                assertEquals(
                    "REPLACE summary failed for local=$localTheme, incoming=$incomingTheme",
                    incomingTheme,
                    result.toSummary().themeMode
                )
            }
        }
    }

    @Test
    fun mergeMode_appliesDeterministicThemePolicyForAllNineCombinations() {
        val expectedByPair = mapOf(
            (AppThemeMode.SYSTEM to AppThemeMode.SYSTEM) to AppThemeMode.SYSTEM,
            (AppThemeMode.SYSTEM to AppThemeMode.LIGHT) to AppThemeMode.LIGHT,
            (AppThemeMode.SYSTEM to AppThemeMode.DARK) to AppThemeMode.DARK,
            (AppThemeMode.LIGHT to AppThemeMode.SYSTEM) to AppThemeMode.LIGHT,
            (AppThemeMode.LIGHT to AppThemeMode.LIGHT) to AppThemeMode.LIGHT,
            (AppThemeMode.LIGHT to AppThemeMode.DARK) to AppThemeMode.LIGHT,
            (AppThemeMode.DARK to AppThemeMode.SYSTEM) to AppThemeMode.DARK,
            (AppThemeMode.DARK to AppThemeMode.LIGHT) to AppThemeMode.DARK,
            (AppThemeMode.DARK to AppThemeMode.DARK) to AppThemeMode.DARK
        )

        assertEquals(9, expectedByPair.size)
        for ((pair, expected) in expectedByPair) {
            val (localTheme, incomingTheme) = pair
            val local = BackupPayload(
                exportedAt = 1000L,
                appVersion = "1.0.0",
                themeMode = localTheme
            )
            val incoming = BackupPayload(
                exportedAt = 2000L,
                appVersion = "1.0.0",
                themeMode = incomingTheme
            )

            val merged = BackupMerger.merge(local, incoming, RestoreMode.MERGE)
            assertEquals(
                "MERGE failed for local=$localTheme, incoming=$incomingTheme",
                expected,
                merged.themeMode
            )
            assertEquals(
                "MERGE summary failed for local=$localTheme, incoming=$incomingTheme",
                expected,
                merged.toSummary().themeMode
            )
        }
    }

    private fun sampleNote(
        id: String,
        documentId: String,
        text: String,
        pageIndex: Int = 0,
        zOrder: Int = 0,
        createdAt: Long = 1000L,
        updatedAt: Long = createdAt
    ): PdfAnnotation.TextNote = PdfAnnotation.TextNote(
        id = id,
        documentId = documentId,
        pageIndex = pageIndex,
        position = NormalizedPoint(0.2f, 0.3f),
        text = text,
        colorArgb = AnnotationPalette.INK_BLACK,
        fontSizeRatio = 0.028f,
        zOrder = zOrder,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    private fun sampleStroke(
        id: String,
        documentId: String,
        pageIndex: Int = 0,
        zOrder: Int = 0,
        createdAt: Long = 1000L,
        updatedAt: Long = createdAt
    ): PdfAnnotation.Stroke = PdfAnnotation.Stroke(
        id = id,
        documentId = documentId,
        pageIndex = pageIndex,
        kind = StrokeKind.PEN,
        points = listOf(NormalizedPoint(0.1f, 0.2f, 0.5f)),
        colorArgb = AnnotationPalette.PEN_BLUE,
        strokeWidthRatio = 0.0045f,
        zOrder = zOrder,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    private fun musicConfig(documentId: String, updatedAt: Long, durationSeconds: Int = 180) = PdfMusicConfig(
        documentId = documentId,
        activeMode = MusicScrollMode.DURATION,
        durationSeconds = durationSeconds,
        createdAt = 1000L,
        updatedAt = updatedAt
    )

    private fun doc(id: String, uri: String, lastAccessedAt: Long) = PdfDocumentRecord.createSanitized(
        id = id,
        documentUri = uri,
        fileName = "$id.pdf",
        pageCount = 4,
        lastAccessedAt = lastAccessedAt
    )

    @Test
    fun replaceMode_usesOnlyIncomingMusicConfigsRemappedAndFiltered() {
        val local = BackupPayload(
            exportedAt = 1000L,
            appVersion = "1.0.0",
            documents = listOf(doc("local-id", "content://pdf/local", 5000L)),
            musicConfigs = listOf(musicConfig("local-id", 9000L))
        )
        val incoming = BackupPayload(
            exportedAt = 2000L,
            appVersion = "1.0.0",
            documents = listOf(
                doc("kept-id", "content://pdf/shared", 3000L),
                doc("dup-id", "content://pdf/shared", 2000L)
            ),
            musicConfigs = listOf(
                musicConfig("dup-id", 2500L, durationSeconds = 90),
                musicConfig("ghost-id", 2500L)
            )
        )

        val result = BackupMerger.merge(local, incoming, RestoreMode.REPLACE)

        assertEquals(listOf(musicConfig("kept-id", 2500L, durationSeconds = 90)), result.musicConfigs)
    }

    @Test
    fun mergeMode_mergesMusicConfigsThroughDocumentIdRemapByUri() {
        val local = BackupPayload(
            exportedAt = 1000L,
            appVersion = "1.0.0",
            documents = listOf(
                doc("local-shared", "content://pdf/shared", 5000L),
                doc("local-only", "content://pdf/local-only", 4000L),
                doc("local-tie", "content://pdf/tie", 4000L)
            ),
            musicConfigs = listOf(
                musicConfig("local-shared", 2000L, durationSeconds = 100),
                musicConfig("local-only", 2000L, durationSeconds = 110),
                musicConfig("local-tie", 3000L, durationSeconds = 120)
            )
        )
        val incoming = BackupPayload(
            exportedAt = 2000L,
            appVersion = "1.0.0",
            documents = listOf(
                doc("backup-shared", "content://pdf/shared", 1000L),
                doc("backup-new", "content://pdf/new", 1000L),
                doc("backup-tie", "content://pdf/tie", 1000L)
            ),
            musicConfigs = listOf(
                musicConfig("backup-shared", 3000L, durationSeconds = 200),
                musicConfig("backup-new", 1500L, durationSeconds = 210),
                musicConfig("backup-tie", 3000L, durationSeconds = 220),
                musicConfig("ghost-id", 9000L)
            )
        )

        val result = BackupMerger.merge(local, incoming, RestoreMode.MERGE)

        assertEquals(
            setOf(
                musicConfig("local-shared", 3000L, durationSeconds = 200),
                musicConfig("local-only", 2000L, durationSeconds = 110),
                musicConfig("local-tie", 3000L, durationSeconds = 120),
                musicConfig("backup-new", 1500L, durationSeconds = 210)
            ),
            result.musicConfigs.toSet()
        )
        assertEquals(4, result.musicConfigs.size)
        assertEquals(4, result.toSummary().musicConfigsCount)
    }

    @Test
    fun mergeMode_withLegacyBackupWithoutMusicConfigs_preservesLocalMusicConfigs() {
        val local = BackupPayload(
            exportedAt = 1000L,
            appVersion = "1.0.0",
            documents = listOf(doc("local-id", "content://pdf/local", 5000L)),
            musicConfigs = listOf(musicConfig("local-id", 2000L))
        )
        val incoming = BackupPayload(schemaVersion = 2, exportedAt = 2000L, appVersion = "1.0.0")

        val result = BackupMerger.merge(local, incoming, RestoreMode.MERGE)

        assertEquals(listOf(musicConfig("local-id", 2000L)), result.musicConfigs)
    }
}
