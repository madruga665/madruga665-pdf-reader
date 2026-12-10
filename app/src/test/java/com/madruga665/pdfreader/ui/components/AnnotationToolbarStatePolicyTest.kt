package com.madruga665.pdfreader.ui.components

import androidx.compose.ui.input.pointer.PointerType
import com.madruga665.pdfreader.core.annotations.AnnotationPalette
import com.madruga665.pdfreader.core.annotations.AnnotationTool
import com.madruga665.pdfreader.core.annotations.AnnotationToolPreferences
import com.madruga665.pdfreader.core.annotations.InputPointerType
import com.madruga665.pdfreader.core.annotations.NormalizedPoint
import com.madruga665.pdfreader.core.annotations.PdfAnnotation
import com.madruga665.pdfreader.core.annotations.StylusInputPolicy
import com.madruga665.pdfreader.ui.theme.LightNeobrutalismColors
import com.madruga665.pdfreader.ui.theme.MochaDarkNeobrutalismColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnotationToolbarStatePolicyTest {

    @Test
    fun build_penSelected_showsColorPaletteAndPenStrokeWidthsOnly() {
        val prefs = AnnotationToolPreferences.default()

        val presentation = AnnotationToolbarStatePolicy.build(
            selectedTool = AnnotationTool.PEN,
            toolPreferences = prefs,
            isFingerDrawingEnabled = false,
            canUndo = true,
            canRedo = false,
            hasAnnotationsOnCurrentPage = true,
            hasAnyAnnotations = true,
            isExportingAnnotatedPdf = false,
            isExpanded = false
        )

        assertTrue(presentation.showColorPalette)
        assertEquals(AnnotationStyleControlKind.STROKE_WIDTH, presentation.styleControlKind)
        assertEquals(AnnotationPalette.COLORS.size, presentation.colorOptions.size)
        assertEquals(AnnotationPalette.PEN_AND_SHAPE_STROKE_PRESETS.size, presentation.strokeWidthOptions.size)
        assertTrue(presentation.fontSizeOptions.isEmpty())
        assertNull(presentation.eraserHint)

        val selectedColor = presentation.colorOptions.single { it.isSelected }
        assertEquals(AnnotationPalette.INK_BLACK, selectedColor.argb)

        val selectedWidth = presentation.strokeWidthOptions.single { it.isSelected }
        assertEquals("Média", selectedWidth.label)
        assertEquals(AnnotationPalette.DEFAULT_PEN_STROKE_WIDTH, selectedWidth.ratio, 0.0001f)
    }

    @Test
    fun build_highlighterSelected_usesHighlighterStrokePresetsAndSelectedColor() {
        val prefs = AnnotationToolPreferences.default()
            .withColor(AnnotationTool.HIGHLIGHTER, AnnotationPalette.HIGHLIGHT_ORANGE)
            .withStrokeWidth(AnnotationTool.HIGHLIGHTER, 0.042f)

        val presentation = AnnotationToolbarStatePolicy.build(
            selectedTool = AnnotationTool.HIGHLIGHTER,
            toolPreferences = prefs,
            isFingerDrawingEnabled = false,
            canUndo = false,
            canRedo = false,
            hasAnnotationsOnCurrentPage = false,
            hasAnyAnnotations = false,
            isExportingAnnotatedPdf = false,
            isExpanded = true
        )

        assertTrue(presentation.showColorPalette)
        assertEquals(AnnotationStyleControlKind.STROKE_WIDTH, presentation.styleControlKind)
        assertEquals(
            AnnotationPalette.HIGHLIGHTER_STROKE_PRESETS.map { it.ratio },
            presentation.strokeWidthOptions.map { it.ratio }
        )
        assertEquals(AnnotationPalette.HIGHLIGHT_ORANGE, presentation.colorOptions.single { it.isSelected }.argb)
        assertEquals("Grossa", presentation.strokeWidthOptions.single { it.isSelected }.label)
        assertTrue(presentation.isExpandedLayout)
    }

    @Test
    fun build_textSelected_showsColorPaletteAndFontSizesInsteadOfStrokeWidths() {
        val prefs = AnnotationToolPreferences.default()
            .withColor(AnnotationTool.TEXT, AnnotationPalette.NOTE_PURPLE)
            .withFontSize(AnnotationTool.TEXT, 0.038f)

        val presentation = AnnotationToolbarStatePolicy.build(
            selectedTool = AnnotationTool.TEXT,
            toolPreferences = prefs,
            isFingerDrawingEnabled = false,
            canUndo = false,
            canRedo = true,
            hasAnnotationsOnCurrentPage = true,
            hasAnyAnnotations = true,
            isExportingAnnotatedPdf = false,
            isExpanded = false
        )

        assertTrue(presentation.showColorPalette)
        assertEquals(AnnotationStyleControlKind.FONT_SIZE, presentation.styleControlKind)
        assertTrue(presentation.strokeWidthOptions.isEmpty())
        assertEquals(listOf("P", "M", "G", "GG"), presentation.fontSizeOptions.map { it.label })
        assertEquals("G", presentation.fontSizeOptions.single { it.isSelected }.label)
        assertEquals(AnnotationPalette.NOTE_PURPLE, presentation.colorOptions.single { it.isSelected }.argb)
        assertNull(presentation.eraserHint)
    }

    @Test
    fun build_eraserSelected_hidesColorStrokeAndFontControlsAndShowsHint() {
        val presentation = AnnotationToolbarStatePolicy.build(
            selectedTool = AnnotationTool.ERASER,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            canUndo = true,
            canRedo = true,
            hasAnnotationsOnCurrentPage = true,
            hasAnyAnnotations = true,
            isExportingAnnotatedPdf = false,
            isExpanded = false
        )

        assertFalse(presentation.showColorPalette)
        assertEquals(AnnotationStyleControlKind.NONE, presentation.styleControlKind)
        assertTrue(presentation.colorOptions.isEmpty())
        assertTrue(presentation.strokeWidthOptions.isEmpty())
        assertTrue(presentation.fontSizeOptions.isEmpty())
        assertNotNull(presentation.eraserHint)
        assertTrue(presentation.eraserHint!!.isNotBlank())
    }

    @Test
    fun build_shapeTools_showPenAndShapePresetsAndSelectClosestPresetForDefaultShapeWidth() {
        val shapeTools = listOf(
            AnnotationTool.LINE,
            AnnotationTool.ARROW,
            AnnotationTool.RECTANGLE,
            AnnotationTool.ELLIPSE
        )
        val prefs = AnnotationToolPreferences.default()

        shapeTools.forEach { tool ->
            val presentation = AnnotationToolbarStatePolicy.build(
                selectedTool = tool,
                toolPreferences = prefs,
                isFingerDrawingEnabled = false,
                canUndo = false,
                canRedo = false,
                hasAnnotationsOnCurrentPage = false,
                hasAnyAnnotations = false,
                isExportingAnnotatedPdf = false,
                isExpanded = true
            )

            assertTrue("Expected color palette for $tool", presentation.showColorPalette)
            assertEquals(AnnotationStyleControlKind.STROKE_WIDTH, presentation.styleControlKind)
            assertEquals(
                AnnotationPalette.PEN_AND_SHAPE_STROKE_PRESETS.map { it.label },
                presentation.strokeWidthOptions.map { it.label }
            )
            val selectedStroke = presentation.strokeWidthOptions.single { it.isSelected }
            assertEquals("Média", selectedStroke.label)
            assertEquals(AnnotationPalette.REVIEW_RED, presentation.colorOptions.single { it.isSelected }.argb)
        }
    }

    @Test
    fun build_toolOptions_includeAllEightToolsWithUniqueAccessibilityDescriptions() {
        val presentation = AnnotationToolbarStatePolicy.build(
            selectedTool = AnnotationTool.ARROW,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            canUndo = false,
            canRedo = false,
            hasAnnotationsOnCurrentPage = false,
            hasAnyAnnotations = false,
            isExportingAnnotatedPdf = false,
            isExpanded = false
        )

        assertEquals(AnnotationTool.entries.size, presentation.toolOptions.size)
        assertEquals(AnnotationTool.ARROW, presentation.toolOptions.single { it.isSelected }.tool)

        val descriptions = presentation.toolOptions.map { it.contentDescription }
        assertEquals(descriptions.size, descriptions.toSet().size)
        presentation.toolOptions.forEach { option ->
            assertTrue(option.label.isNotBlank())
            assertTrue(option.contentDescription.contains(option.label))
            if (option.isSelected) {
                assertTrue(option.contentDescription.contains("selecionada", ignoreCase = true))
            }
        }
    }

    @Test
    fun build_fingerDrawingToggle_highlightsActiveModeAndUpdatesAccessibilityDescription() {
        val off = AnnotationToolbarStatePolicy.build(
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            canUndo = false,
            canRedo = false,
            hasAnnotationsOnCurrentPage = false,
            hasAnyAnnotations = false,
            isExportingAnnotatedPdf = false,
            isExpanded = false
        )
        val on = AnnotationToolbarStatePolicy.build(
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = true,
            canUndo = false,
            canRedo = false,
            hasAnnotationsOnCurrentPage = false,
            hasAnyAnnotations = false,
            isExportingAnnotatedPdf = false,
            isExpanded = false
        )

        assertFalse(off.fingerDrawingEnabled)
        assertEquals(AnnotationHighlightTone.NEUTRAL, off.fingerDrawingTone)
        assertTrue(off.fingerDrawingLabel.contains("Desenhar com dedo"))
        assertTrue(off.fingerDrawingContentDescription.contains("desativado", ignoreCase = true))

        assertTrue(on.fingerDrawingEnabled)
        assertEquals(AnnotationHighlightTone.ACTIVE_FINGER_MODE, on.fingerDrawingTone)
        assertTrue(on.fingerDrawingLabel.contains("Desenhar com dedo"))
        assertTrue(on.fingerDrawingContentDescription.contains("ativo", ignoreCase = true))
    }

    @Test
    fun build_undoRedoClearAndExportStates_reflectSessionFlagsAccurately() {
        val idleWithoutAnnotations = AnnotationToolbarStatePolicy.build(
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            canUndo = false,
            canRedo = false,
            hasAnnotationsOnCurrentPage = false,
            hasAnyAnnotations = false,
            isExportingAnnotatedPdf = false,
            isExpanded = false
        )
        assertFalse(idleWithoutAnnotations.undoEnabled)
        assertFalse(idleWithoutAnnotations.redoEnabled)
        assertFalse(idleWithoutAnnotations.clearPageEnabled)
        // Export stays clickable when not exporting so the ViewModel can inform user clearly (RN-12 / CA-14).
        assertTrue(idleWithoutAnnotations.exportEnabled)
        assertEquals(AnnotationHighlightTone.NEUTRAL, idleWithoutAnnotations.exportTone)

        val activeWithAnnotations = AnnotationToolbarStatePolicy.build(
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            canUndo = true,
            canRedo = true,
            hasAnnotationsOnCurrentPage = true,
            hasAnyAnnotations = true,
            isExportingAnnotatedPdf = false,
            isExpanded = false
        )
        assertTrue(activeWithAnnotations.undoEnabled)
        assertTrue(activeWithAnnotations.redoEnabled)
        assertTrue(activeWithAnnotations.clearPageEnabled)
        assertTrue(activeWithAnnotations.exportEnabled)
        assertEquals(AnnotationHighlightTone.EXPORT_READY, activeWithAnnotations.exportTone)

        val exporting = AnnotationToolbarStatePolicy.build(
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            canUndo = true,
            canRedo = false,
            hasAnnotationsOnCurrentPage = true,
            hasAnyAnnotations = true,
            isExportingAnnotatedPdf = true,
            isExpanded = false
        )
        assertFalse(exporting.exportEnabled)
        assertEquals(AnnotationHighlightTone.EXPORT_BUSY, exporting.exportTone)
        assertTrue(exporting.exportLabel.contains("Exportando", ignoreCase = true))
    }

    @Test
    fun toneColors_distinguishActiveFromNeutralInBothLightAndMochaDarkThemes() {
        listOf(LightNeobrutalismColors, MochaDarkNeobrutalismColors).forEach { palette ->
            val neutral = AnnotationToolbarStatePolicy.colorsForTone(AnnotationHighlightTone.NEUTRAL, palette)
            val activeTool = AnnotationToolbarStatePolicy.colorsForTone(AnnotationHighlightTone.ACTIVE_TOOL, palette)
            val fingerMode = AnnotationToolbarStatePolicy.colorsForTone(AnnotationHighlightTone.ACTIVE_FINGER_MODE, palette)
            val destructive = AnnotationToolbarStatePolicy.colorsForTone(AnnotationHighlightTone.DESTRUCTIVE, palette)
            val exportReady = AnnotationToolbarStatePolicy.colorsForTone(AnnotationHighlightTone.EXPORT_READY, palette)

            assertNotEquals(neutral.first, activeTool.first)
            assertNotEquals(neutral.first, fingerMode.first)
            assertNotEquals(activeTool.first, fingerMode.first)
            assertEquals(palette.accentRed, destructive.first)
            assertEquals(palette.onAccent, destructive.second)
            assertEquals(palette.accentGreen, exportReady.first)
            assertEquals(palette.onAccent, exportReady.second)
        }
    }

    @Test
    fun textNoteValidation_rejectsBlankAndTrimsValidText() {
        val emptyCreate = TextNoteEditorValidation.validate("   \n  ", isEditingExisting = false)
        assertFalse(emptyCreate.canSave)
        assertNull(emptyCreate.sanitizedText)
        assertNotNull(emptyCreate.helperMessage)

        val emptyEdit = TextNoteEditorValidation.validate("", isEditingExisting = true)
        assertFalse(emptyEdit.canSave)
        assertNull(emptyEdit.sanitizedText)
        assertTrue(emptyEdit.helperMessage!!.contains("Excluir"))

        val valid = TextNoteEditorValidation.validate("  Revisar teorema 3  ", isEditingExisting = false)
        assertTrue(valid.canSave)
        assertEquals("Revisar teorema 3", valid.sanitizedText)
        assertNull(valid.helperMessage)
    }

    @Test
    fun clearPageDialogCopy_formatsSingularPluralAndMentionsUndo() {
        val singular = ClearPageDialogCopy.formatMessage(pageNumber = 2, annotationCount = 1)
        assertTrue(singular.contains("página 2"))
        assertTrue(singular.contains("1 anotação"))
        assertTrue(singular.contains("Desfazer"))

        val plural = ClearPageDialogCopy.formatMessage(pageNumber = 5, annotationCount = 4)
        assertTrue(plural.contains("página 5"))
        assertTrue(plural.contains("4 anotações"))
        assertTrue(plural.contains("Desfazer"))
    }

    @Test
    fun gestureCoordinatorState_tracksStylusPalmCooldownAndFingerScrollBlocking() {
        val state = AnnotationGestureCoordinatorState()
        assertFalse(state.isAnnotationGestureActive)
        assertFalse(state.shouldBlockViewportScroll(isFingerDrawingEnabled = false, nowMs = 1_000L))

        state.onStylusDown()
        assertTrue(state.isStylusStrokeActive)
        assertTrue(state.isAnnotationGestureActive)
        assertTrue(state.shouldBlockViewportScroll(isFingerDrawingEnabled = false, nowMs = 1_010L))

        state.onStylusUp(nowMs = 1_100L)
        assertFalse(state.isStylusStrokeActive)
        // Inside 150ms palm cooldown window
        assertTrue(
            state.shouldBlockViewportScroll(
                isFingerDrawingEnabled = false,
                nowMs = 1_100L + StylusInputPolicy.PALM_COOLDOWN_MS - 1L
            )
        )
        // After cooldown expires, finger scroll is unblocked in default mode
        assertFalse(
            state.shouldBlockViewportScroll(
                isFingerDrawingEnabled = false,
                nowMs = 1_100L + StylusInputPolicy.PALM_COOLDOWN_MS
            )
        )

        // In finger-drawing mode, 1 finger blocks scroll while 2 fingers allow navigation/pinch
        state.updateActiveTouchCount(1)
        assertTrue(state.shouldBlockViewportScroll(isFingerDrawingEnabled = true, nowMs = 2_000L))
        state.updateActiveTouchCount(2)
        assertFalse(state.shouldBlockViewportScroll(isFingerDrawingEnabled = true, nowMs = 2_000L))
    }

    @Test
    fun toInputPointerType_mapsComposePointerTypesAccurately() {
        assertEquals(InputPointerType.STYLUS, toInputPointerType(PointerType.Stylus))
        assertEquals(InputPointerType.ERASER, toInputPointerType(PointerType.Eraser))
        assertEquals(InputPointerType.TOUCH, toInputPointerType(PointerType.Touch))
        assertEquals(InputPointerType.MOUSE, toInputPointerType(PointerType.Mouse))
        assertEquals(InputPointerType.UNKNOWN, toInputPointerType(PointerType.Unknown))
    }

    @Test
    fun hasExportableAnnotations_returnsFalseWhenOnlyOutOfRangePagesRemainAfterRelink() {
        val outOfRangeOnly = mapOf(
            5 to listOf(sampleTextNote(id = "note-5", pageIndex = 5)),
            7 to listOf(sampleTextNote(id = "note-7", pageIndex = 7))
        )

        assertFalse(hasExportableAnnotations(outOfRangeOnly, totalPages = 5))
        assertFalse(hasExportableAnnotations(emptyMap(), totalPages = 5))
        assertFalse(hasExportableAnnotations(mapOf(0 to emptyList()), totalPages = 5))
        assertFalse(hasExportableAnnotations(mapOf(0 to listOf(sampleTextNote(id = "note-0", pageIndex = 0))), totalPages = 0))

        val presentation = AnnotationToolbarStatePolicy.build(
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            canUndo = false,
            canRedo = false,
            hasAnnotationsOnCurrentPage = false,
            hasAnyAnnotations = hasExportableAnnotations(outOfRangeOnly, totalPages = 5),
            isExportingAnnotatedPdf = false,
            isExpanded = false
        )
        assertEquals(AnnotationHighlightTone.NEUTRAL, presentation.exportTone)
    }

    @Test
    fun hasExportableAnnotations_returnsTrueWhenAtLeastOneValidPageHasAnnotations() {
        val mixedPages = mapOf(
            2 to listOf(sampleTextNote(id = "note-2", pageIndex = 2)),
            8 to listOf(sampleTextNote(id = "note-8", pageIndex = 8))
        )

        assertTrue(hasExportableAnnotations(mixedPages, totalPages = 5))
        assertTrue(hasExportableAnnotations(mapOf(0 to listOf(sampleTextNote(id = "note-0", pageIndex = 0))), totalPages = 1))

        val presentation = AnnotationToolbarStatePolicy.build(
            selectedTool = AnnotationTool.PEN,
            toolPreferences = AnnotationToolPreferences.default(),
            isFingerDrawingEnabled = false,
            canUndo = false,
            canRedo = false,
            hasAnnotationsOnCurrentPage = false,
            hasAnyAnnotations = hasExportableAnnotations(mixedPages, totalPages = 5),
            isExportingAnnotatedPdf = false,
            isExpanded = false
        )
        assertEquals(AnnotationHighlightTone.EXPORT_READY, presentation.exportTone)
    }

    @Test
    fun readerTopBarPolicy_compactLayoutUsesShortPageBadgeAndCompactFingerIndicator() {
        val compact = ReaderTopBarPolicy.build(
            hasDocument = true,
            currentPageIndex = 2,
            totalPages = 12,
            isFingerDrawingEnabled = true,
            isCompact = true
        )

        assertEquals("3/12", compact.pageBadgeText)
        assertEquals(FingerModeTopBarIndicator.COMPACT_ICON, compact.fingerModeIndicator)
        assertNotNull(compact.fingerModeContentDescription)
        assertTrue(compact.fingerModeContentDescription!!.isNotBlank())

        val expanded = ReaderTopBarPolicy.build(
            hasDocument = true,
            currentPageIndex = 2,
            totalPages = 12,
            isFingerDrawingEnabled = true,
            isCompact = false
        )

        assertEquals("Page 3 of 12", expanded.pageBadgeText)
        assertEquals(FingerModeTopBarIndicator.FULL_BADGE, expanded.fingerModeIndicator)
        assertNotNull(expanded.fingerModeContentDescription)
    }

    @Test
    fun readerTopBarPolicy_handlesNoDocumentZeroPagesAndOutOfBoundsPageIndex() {
        val empty = ReaderTopBarPolicy.build(
            hasDocument = false,
            currentPageIndex = 0,
            totalPages = 0,
            isFingerDrawingEnabled = true,
            isCompact = true
        )
        assertNull(empty.pageBadgeText)
        assertEquals(FingerModeTopBarIndicator.NONE, empty.fingerModeIndicator)
        assertNull(empty.fingerModeContentDescription)

        val fingerOffClamped = ReaderTopBarPolicy.build(
            hasDocument = true,
            currentPageIndex = 99,
            totalPages = 5,
            isFingerDrawingEnabled = false,
            isCompact = true
        )
        assertEquals("5/5", fingerOffClamped.pageBadgeText)
        assertEquals(FingerModeTopBarIndicator.NONE, fingerOffClamped.fingerModeIndicator)
        assertNull(fingerOffClamped.fingerModeContentDescription)
    }

    @Test
    fun shouldShowAutoScrollReopenButton_allowsReopeningInFingerModeAndWhenPaused() {
        assertFalse(
            shouldShowAutoScrollReopenButton(
                isOverlayControlsVisible = true,
                isFingerDrawingEnabled = true,
                isAutoScrolling = false
            )
        )
        assertTrue(
            shouldShowAutoScrollReopenButton(
                isOverlayControlsVisible = false,
                isFingerDrawingEnabled = true,
                isAutoScrolling = false
            )
        )
        assertTrue(
            shouldShowAutoScrollReopenButton(
                isOverlayControlsVisible = false,
                isFingerDrawingEnabled = true,
                isAutoScrolling = true
            )
        )
        assertTrue(
            shouldShowAutoScrollReopenButton(
                isOverlayControlsVisible = false,
                isFingerDrawingEnabled = false,
                isAutoScrolling = false
            )
        )
        assertFalse(
            shouldShowAutoScrollReopenButton(
                isOverlayControlsVisible = false,
                isFingerDrawingEnabled = false,
                isAutoScrolling = true
            )
        )
    }

    @Test
    fun buildTextNoteDraftKey_uniquelyIdentifiesExistingAndNewNotesForSaveableReset() {
        val editKeyA = buildTextNoteDraftKey(
            existingAnnotationId = "note-1",
            pageIndex = 0,
            positionX = 0.2f,
            positionY = 0.3f
        )
        val editKeyB = buildTextNoteDraftKey(
            existingAnnotationId = "note-2",
            pageIndex = 0,
            positionX = 0.2f,
            positionY = 0.3f
        )
        assertEquals("edit:note-1", editKeyA)
        assertNotEquals(editKeyA, editKeyB)

        val newKeyA = buildTextNoteDraftKey(
            existingAnnotationId = null,
            pageIndex = 1,
            positionX = 0.25f,
            positionY = 0.5f
        )
        val newKeySame = buildTextNoteDraftKey(
            existingAnnotationId = null,
            pageIndex = 1,
            positionX = 0.25f,
            positionY = 0.5f
        )
        val newKeyDifferentPos = buildTextNoteDraftKey(
            existingAnnotationId = null,
            pageIndex = 1,
            positionX = 0.75f,
            positionY = 0.5f
        )
        assertEquals(newKeyA, newKeySame)
        assertNotEquals(newKeyA, newKeyDifferentPos)
    }

    private fun sampleTextNote(id: String, pageIndex: Int): PdfAnnotation.TextNote =
        PdfAnnotation.TextNote(
            id = id,
            documentId = "doc-1",
            pageIndex = pageIndex,
            position = NormalizedPoint(0.25f, 0.25f),
            text = "Nota $id",
            colorArgb = AnnotationPalette.INK_BLACK,
            fontSizeRatio = AnnotationPalette.DEFAULT_FONT_SIZE_RATIO,
            zOrder = 0,
            createdAt = 1_000L,
            updatedAt = 1_000L
        )
}
