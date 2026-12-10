package com.madruga665.pdfreader.core.annotations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AnnotationHistoryManagerTest {

    @Test
    fun `initial state has empty stacks and disabled canUndo and canRedo`() {
        val manager = AnnotationHistoryManager()

        assertFalse(manager.canUndo)
        assertFalse(manager.canRedo)
        assertEquals(0, manager.undoSize)
        assertEquals(0, manager.redoSize)
        assertNull(manager.undo())
        assertNull(manager.redo())
    }

    @Test
    fun `supports sequential Add Remove batch and Update commands with exact LIFO undo and redo`() {
        val manager = AnnotationHistoryManager()
        val stroke1 = penStroke("s-1", pageIndex = 0, zOrder = 0, createdAt = 100L)
        val stroke2 = penStroke("s-2", pageIndex = 0, zOrder = 1, createdAt = 200L)
        val noteBefore = textNote("t-1", text = "Original", x = 0.2f, y = 0.2f, updatedAt = 300L)
        val noteAfter = noteBefore.copy(
            text = "Editado",
            position = NormalizedPoint(0.4f, 0.5f),
            updatedAt = 400L
        )

        val cmdAdd = AnnotationCommand.Add(stroke1)
        val cmdUpdate = AnnotationCommand.Update(before = noteBefore, after = noteAfter)
        val cmdRemoveBatch = AnnotationCommand.Remove(listOf(stroke1, stroke2))

        manager.record(cmdAdd)
        manager.record(cmdUpdate)
        manager.record(cmdRemoveBatch)

        assertTrue(manager.canUndo)
        assertFalse(manager.canRedo)
        assertEquals(3, manager.undoSize)
        assertEquals(0, manager.redoSize)

        // Undo in exact reverse order
        assertEquals(cmdRemoveBatch, manager.undo())
        assertEquals(cmdUpdate, manager.undo())
        assertEquals(cmdAdd, manager.undo())
        assertNull(manager.undo())

        assertFalse(manager.canUndo)
        assertTrue(manager.canRedo)
        assertEquals(0, manager.undoSize)
        assertEquals(3, manager.redoSize)

        // Redo in exact forward order
        assertEquals(cmdAdd, manager.redo())
        assertEquals(cmdUpdate, manager.redo())
        assertEquals(cmdRemoveBatch, manager.redo())
        assertNull(manager.redo())

        assertTrue(manager.canUndo)
        assertFalse(manager.canRedo)
        assertEquals(3, manager.undoSize)
        assertEquals(0, manager.redoSize)
    }

    @Test
    fun `recording a new command clears redo stack`() {
        val manager = AnnotationHistoryManager()
        val cmd1 = AnnotationCommand.Add(penStroke("s-1"))
        val cmd2 = AnnotationCommand.Add(penStroke("s-2"))
        val cmd3 = AnnotationCommand.Add(penStroke("s-3"))

        manager.record(cmd1)
        manager.record(cmd2)
        assertEquals(cmd2, manager.undo())
        assertTrue(manager.canRedo)
        assertEquals(1, manager.redoSize)

        // New action invalidates redo branch
        manager.record(cmd3)
        assertFalse(manager.canRedo)
        assertEquals(0, manager.redoSize)
        assertEquals(2, manager.undoSize)

        assertEquals(cmd3, manager.undo())
        assertEquals(cmd1, manager.undo())
        assertNull(manager.undo())
    }

    @Test
    fun `enforces max capacity of 100 commands using FIFO eviction of oldest entries`() {
        val manager = AnnotationHistoryManager()
        assertEquals(100, manager.maxCapacity)

        for (i in 1..120) {
            manager.record(AnnotationCommand.Add(penStroke("s-$i", createdAt = i.toLong())))
        }

        assertEquals(100, manager.undoSize)
        assertTrue(manager.canUndo)
        assertFalse(manager.canRedo)

        val poppedIds = mutableListOf<String>()
        while (manager.canUndo) {
            val cmd = manager.undo() as AnnotationCommand.Add
            poppedIds.add(cmd.annotation.id)
        }

        assertEquals(100, poppedIds.size)
        // Most recent is s-120; oldest surviving is s-21 (s-1..s-20 evicted FIFO)
        assertEquals("s-120", poppedIds.first())
        assertEquals("s-21", poppedIds.last())
    }

    @Test
    fun `clear resets both undo and redo stacks when switching documents`() {
        val manager = AnnotationHistoryManager()
        manager.record(AnnotationCommand.Add(penStroke("s-1")))
        manager.record(AnnotationCommand.Add(penStroke("s-2")))
        manager.undo()

        assertTrue(manager.canUndo)
        assertTrue(manager.canRedo)

        manager.clear()

        assertFalse(manager.canUndo)
        assertFalse(manager.canRedo)
        assertEquals(0, manager.undoSize)
        assertEquals(0, manager.redoSize)
        assertNull(manager.undo())
        assertNull(manager.redo())
    }

    @Test
    fun `rejects non-positive maxCapacity`() {
        try {
            AnnotationHistoryManager(maxCapacity = 0)
            fail("Expected IllegalArgumentException for maxCapacity = 0")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
        try {
            AnnotationHistoryManager(maxCapacity = -5)
            fail("Expected IllegalArgumentException for negative maxCapacity")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
    }

    @Test
    fun `effectForUndo and effectForRedo compute exact upsert delete diffs and apply cleanly to page map`() {
        val page0Ann1 = penStroke("p0-1", pageIndex = 0, zOrder = 0, createdAt = 10L)
        val page0Ann2 = penStroke("p0-2", pageIndex = 0, zOrder = 1, createdAt = 20L)
        val page1Ann = penStroke("p1-1", pageIndex = 1, zOrder = 0, createdAt = 30L)
        val noteBefore = textNote("n-1", text = "Antes", x = 0.1f, y = 0.1f, updatedAt = 140L)
        val noteAfter = noteBefore.copy(text = "Depois", updatedAt = 150L)

        // 1. Add undo deletes annotation; redo restores it
        val addCmd = AnnotationCommand.Add(page0Ann1)
        val addUndo = AnnotationHistoryManager.effectForUndo(addCmd)
        assertEquals(listOf("p0-1"), addUndo.annotationIdsToDelete)
        assertTrue(addUndo.annotationsToUpsert.isEmpty())

        val afterAddUndo = addUndo.applyTo(mapOf(0 to listOf(page0Ann1), 1 to listOf(page1Ann)))
        assertFalse(afterAddUndo.containsKey(0))
        assertEquals(listOf(page1Ann), afterAddUndo[1])

        val addRedo = AnnotationHistoryManager.effectForRedo(addCmd)
        assertEquals(listOf(page0Ann1), addRedo.annotationsToUpsert)
        assertTrue(addRedo.annotationIdsToDelete.isEmpty())
        val afterAddRedo = addRedo.applyTo(afterAddUndo)
        assertEquals(listOf(page0Ann1), afterAddRedo[0])

        // 2. Remove batch (e.g., Clear Page or multi-hit eraser) undo restores all; redo deletes all
        val clearPageCmd = AnnotationCommand.Remove(listOf(page0Ann2, page0Ann1))
        val clearUndo = AnnotationHistoryManager.effectForUndo(clearPageCmd)
        assertEquals(listOf(page0Ann2, page0Ann1), clearUndo.annotationsToUpsert)
        assertTrue(clearUndo.annotationIdsToDelete.isEmpty())

        val restored = clearUndo.applyTo(mapOf(1 to listOf(page1Ann)))
        // Sorted deterministically by (zOrder ASC, createdAt ASC)
        assertEquals(listOf("p0-1", "p0-2"), restored[0]!!.map { it.id })
        assertEquals(listOf("p1-1"), restored[1]!!.map { it.id })

        val clearRedo = AnnotationHistoryManager.effectForRedo(clearPageCmd)
        assertEquals(listOf("p0-2", "p0-1"), clearRedo.annotationIdsToDelete)
        val clearedAgain = clearRedo.applyTo(restored)
        assertFalse(clearedAgain.containsKey(0))
        assertEquals(listOf("p1-1"), clearedAgain[1]!!.map { it.id })

        // 3. Update (text edit/move) undo restores before; redo restores after
        val updateCmd = AnnotationCommand.Update(before = noteBefore, after = noteAfter)
        val updateUndo = AnnotationHistoryManager.effectForUndo(updateCmd)
        assertEquals(listOf(noteBefore), updateUndo.annotationsToUpsert)
        assertTrue(updateUndo.annotationIdsToDelete.isEmpty())
        val mapAfterUndo = updateUndo.applyTo(mapOf(0 to listOf(noteAfter)))
        assertEquals("Antes", (mapAfterUndo[0]!!.single() as PdfAnnotation.TextNote).text)

        val updateRedo = AnnotationHistoryManager.effectForRedo(updateCmd)
        assertEquals(listOf(noteAfter), updateRedo.annotationsToUpsert)
        val mapAfterRedo = updateRedo.applyTo(mapAfterUndo)
        assertEquals("Depois", (mapAfterRedo[0]!!.single() as PdfAnnotation.TextNote).text)
    }

    private fun penStroke(
        id: String,
        pageIndex: Int = 0,
        zOrder: Int = 0,
        createdAt: Long = 100L
    ): PdfAnnotation.Stroke = PdfAnnotation.Stroke(
        id = id,
        documentId = "doc-1",
        pageIndex = pageIndex,
        kind = StrokeKind.PEN,
        points = listOf(NormalizedPoint(0.2f, 0.3f), NormalizedPoint(0.4f, 0.5f)),
        colorArgb = AnnotationPalette.INK_BLACK,
        strokeWidthRatio = AnnotationPalette.DEFAULT_PEN_STROKE_WIDTH,
        zOrder = zOrder,
        createdAt = createdAt,
        updatedAt = createdAt
    )

    private fun textNote(
        id: String,
        text: String,
        x: Float,
        y: Float,
        updatedAt: Long
    ): PdfAnnotation.TextNote = PdfAnnotation.TextNote(
        id = id,
        documentId = "doc-1",
        pageIndex = 0,
        position = NormalizedPoint(x, y),
        text = text,
        colorArgb = AnnotationPalette.INK_BLACK,
        fontSizeRatio = AnnotationPalette.DEFAULT_FONT_SIZE_RATIO,
        zOrder = 2,
        createdAt = 100L,
        updatedAt = updatedAt
    )
}
