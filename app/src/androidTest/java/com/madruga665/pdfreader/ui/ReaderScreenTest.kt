package com.madruga665.pdfreader.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.madruga665.pdfreader.core.engine.DefaultAutoScrollEngine
import com.madruga665.pdfreader.core.model.PdfDocument
import com.madruga665.pdfreader.core.model.SpeedPreset
import com.madruga665.pdfreader.core.repository.PdfDocumentRepository
import com.madruga665.pdfreader.ui.components.AdaptiveReaderScaffold
import com.madruga665.pdfreader.ui.components.HomeEmptyState
import com.madruga665.pdfreader.ui.components.NeobrutalistButton
import com.madruga665.pdfreader.ui.components.NeobrutalistDialog
import com.madruga665.pdfreader.ui.components.SpeedSelectorControl
import com.madruga665.pdfreader.ui.reader.ReaderViewState
import com.madruga665.pdfreader.ui.theme.PdfReaderTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.performScrollTo
import com.madruga665.pdfreader.core.music.MusicConfigDraft
import com.madruga665.pdfreader.ui.components.PdfMusicConfigSheet
import com.madruga665.pdfreader.ui.reader.PdfMusicConfigLayoutSpec
import com.madruga665.pdfreader.ui.reader.ReaderIntent
import com.madruga665.pdfreader.ui.reader.ReaderMusicConfigState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReaderScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val fakeRepository = object : PdfDocumentRepository {
        override suspend fun openDocument(uri: Uri): Result<PdfDocument> =
            Result.failure(UnsupportedOperationException("Not used in empty-state UI tests"))

        override suspend fun renderPageBitmap(
            pageIndex: Int,
            targetWidthPx: Int,
            targetHeightPx: Int
        ): Result<Bitmap> =
            Result.failure(UnsupportedOperationException("Not used in empty-state UI tests"))

        override fun closeCurrentDocument() = Unit
    }
    private val engine = DefaultAutoScrollEngine()

    @Test
    fun emptyState_displaysPromptToOpenPdf() {
        composeTestRule.setContent {
            PdfReaderTheme {
                AdaptiveReaderScaffold(
                    viewState = ReaderViewState(),
                    windowWidthSizeClass = WindowWidthSizeClass.Compact,
                    repository = fakeRepository,
                    autoScrollEngine = engine,
                    onIntent = {},
                    onOpenFilePicker = {}
                )
            }
        }

        composeTestRule.onNodeWithText("No PDF document opened").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Open PDF").assertIsDisplayed()
    }

    @Test
    fun openFilePicker_triggersCallback() {
        var pickerClicked = false
        composeTestRule.setContent {
            PdfReaderTheme {
                AdaptiveReaderScaffold(
                    viewState = ReaderViewState(),
                    windowWidthSizeClass = WindowWidthSizeClass.Compact,
                    repository = fakeRepository,
                    autoScrollEngine = engine,
                    onIntent = {},
                    onOpenFilePicker = { pickerClicked = true }
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("Open PDF").performClick()
        assert(pickerClicked)
    }

    @Test
    fun emptyState_rendersInLightNeobrutalismTheme() {
        composeTestRule.setContent {
            PdfReaderTheme(darkTheme = false) {
                AdaptiveReaderScaffold(
                    viewState = ReaderViewState(),
                    windowWidthSizeClass = WindowWidthSizeClass.Compact,
                    repository = fakeRepository,
                    autoScrollEngine = engine,
                    onIntent = {},
                    onOpenFilePicker = {}
                )
            }
        }

        composeTestRule.onNodeWithText("No PDF document opened").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Open PDF").assertIsDisplayed()
    }

    @Test
    fun emptyState_rendersInMochaDarkNeobrutalismTheme() {
        composeTestRule.setContent {
            PdfReaderTheme(darkTheme = true) {
                AdaptiveReaderScaffold(
                    viewState = ReaderViewState(),
                    windowWidthSizeClass = WindowWidthSizeClass.Compact,
                    repository = fakeRepository,
                    autoScrollEngine = engine,
                    onIntent = {},
                    onOpenFilePicker = {}
                )
            }
        }

        composeTestRule.onNodeWithText("No PDF document opened").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Open PDF").assertIsDisplayed()
    }

    @Test
    fun speedSelectorControl_exposesSelectedSemanticsOnPresetChips() {
        composeTestRule.setContent {
            PdfReaderTheme(darkTheme = false) {
                SpeedSelectorControl(
                    currentSpeedPxPerSec = SpeedPreset.MEDIUM.speedPxPerSec,
                    activePreset = SpeedPreset.MEDIUM,
                    onSpeedChange = {},
                    onPresetSelect = {}
                )
            }
        }

        composeTestRule.onNodeWithText(SpeedPreset.SLOW.displayLabel).assertIsNotSelected()
        composeTestRule.onNodeWithText(SpeedPreset.MEDIUM.displayLabel).assertIsSelected()
        composeTestRule.onNodeWithText(SpeedPreset.FAST.displayLabel).assertIsNotSelected()
    }

    @Test
    fun speedSelectorControl_stepButtonsAdjustSpeedByOnePxPerClick() {
        val emittedSpeeds = mutableListOf<Float>()
        composeTestRule.setContent {
            PdfReaderTheme(darkTheme = false) {
                SpeedSelectorControl(
                    currentSpeedPxPerSec = 90f,
                    activePreset = SpeedPreset.MEDIUM,
                    onSpeedChange = { emittedSpeeds += it },
                    onPresetSelect = {}
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("Decrease Speed").performClick()
        composeTestRule.onNodeWithContentDescription("Increase Speed").performClick()

        assertEquals(listOf(89f, 91f), emittedSpeeds)
    }

    @Test
    fun neobrutalistDialog_respectsMaxWidth480Dp() {
        composeTestRule.setContent {
            PdfReaderTheme(darkTheme = false) {
                NeobrutalistDialog(
                    onDismissRequest = {},
                    title = "Dialog Width Check",
                    modifier = Modifier.testTag("test_dialog_card"),
                    actions = {
                        NeobrutalistButton(text = "OK", onClick = {})
                    }
                ) {
                    Text("Body content")
                }
            }
        }

        val width = composeTestRule.onNodeWithTag("test_dialog_card").getUnclippedBoundsInRoot().width
        assertTrue("Expected dialog width <= 480.5.dp, was $width", width <= 480.5.dp)
    }

    @Test
    fun homeEmptyState_respectsMaxWidth440DpOnWideViewport() {
        composeTestRule.setContent {
            PdfReaderTheme(darkTheme = false) {
                Box(modifier = Modifier.requiredSize(1000.dp, 800.dp)) {
                    HomeEmptyState(
                        onOpenPdfClick = {},
                        onAddFolderClick = {}
                    )
                }
            }
        }

        val width = composeTestRule.onNodeWithTag("home_empty_state_card").getUnclippedBoundsInRoot().width
        assertTrue("Expected home empty card width in 439.dp..440.5.dp, was $width", width in 439.dp..440.5.dp)
    }

    @Test
    fun readerEmptyState_respectsMaxWidth380DpOnWideViewport() {
        composeTestRule.setContent {
            PdfReaderTheme(darkTheme = false) {
                Box(modifier = Modifier.requiredSize(1000.dp, 800.dp)) {
                    AdaptiveReaderScaffold(
                        viewState = ReaderViewState(),
                        windowWidthSizeClass = WindowWidthSizeClass.Expanded,
                        repository = fakeRepository,
                        autoScrollEngine = engine,
                        onIntent = {},
                        onOpenFilePicker = {}
                    )
                }
            }
        }

        val width = composeTestRule.onNodeWithTag("reader_empty_state_card").getUnclippedBoundsInRoot().width
        assertTrue("Expected reader empty card width in 379.dp..380.5.dp, was $width", width in 379.dp..380.5.dp)
    }

    private fun sampleDocument(pageCount: Int = 4) = PdfDocument(
        uri = Uri.parse("content://docs/score.pdf"),
        fileName = "score.pdf",
        pageCount = pageCount,
        fileSizeBytes = 1024,
        pageAspectRatios = List(pageCount) { 0.75f }
    )

    @Test
    fun musicConfigButton_opensSheetWithDocumentContext() {
        val document = sampleDocument()
        composeTestRule.setContent {
            var state by remember {
                mutableStateOf(ReaderViewState(document = document, totalPages = 4, isOverlayControlsVisible = false))
            }
            PdfReaderTheme {
                AdaptiveReaderScaffold(
                    viewState = state,
                    windowWidthSizeClass = WindowWidthSizeClass.Compact,
                    repository = fakeRepository,
                    autoScrollEngine = engine,
                    onIntent = { intent ->
                        state = when (intent) {
                            ReaderIntent.OpenMusicConfig ->
                                state.copy(musicConfig = state.musicConfig.copy(isSheetOpen = true))
                            ReaderIntent.DismissMusicConfig ->
                                state.copy(musicConfig = state.musicConfig.copy(isSheetOpen = false))
                            else -> state
                        }
                    },
                    onOpenFilePicker = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("pdf_music_config_button").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Configurações do PDF").performClick()
        composeTestRule.onNodeWithTag("pdf_music_config_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithText("score.pdf", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test
    fun musicConfigSheet_scrollsInternallyWithFocusedField() {
        composeTestRule.setContent {
            PdfReaderTheme {
                Box(modifier = Modifier.requiredSize(width = 360.dp, height = 420.dp)) {
                    PdfMusicConfigSheet(
                        state = ReaderMusicConfigState(isSheetOpen = true, draft = MusicConfigDraft(bpmText = "120")),
                        fileName = "score.pdf",
                        pageCount = 4,
                        metrics = PdfMusicConfigLayoutSpec.metricsFor(WindowWidthSizeClass.Compact),
                        onIntent = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("music_bpm_field").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("music_bpm_field").assertIsFocused()
        composeTestRule.onNodeWithTag("music_save").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun musicBadge_isShownWhileMusicalAndDisappearsAfterFastPreset() {
        composeTestRule.setContent {
            var badge by remember { mutableStateOf<String?>("120 BPM · 28 px/s") }
            var preset by remember { mutableStateOf(SpeedPreset.CUSTOM) }
            PdfReaderTheme {
                SpeedSelectorControl(
                    currentSpeedPxPerSec = 28f,
                    activePreset = preset,
                    onSpeedChange = { badge = null },
                    onPresetSelect = {
                        preset = it
                        badge = null
                    },
                    musicBadgeText = badge
                )
            }
        }

        composeTestRule.onNodeWithTag("music_mode_badge").assertIsDisplayed()
        composeTestRule.onNodeWithText("Fast").performClick()
        composeTestRule.onNodeWithTag("music_mode_badge").assertDoesNotExist()
    }
}
