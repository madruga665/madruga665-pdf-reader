package com.madruga665.pdfreader.ui

import android.net.Uri
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.madruga665.pdfreader.core.model.FavoriteFolder
import com.madruga665.pdfreader.core.model.FolderPdfItem
import com.madruga665.pdfreader.core.model.RecentDocument
import com.madruga665.pdfreader.ui.home.HomeIntent
import com.madruga665.pdfreader.ui.home.HomeScreen
import com.madruga665.pdfreader.ui.home.HomeViewState
import com.madruga665.pdfreader.ui.theme.PdfReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

class HomeScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    // CA-01: Favorite Folders above Recent Documents in Compact
    @Test
    fun compactLayout_rendersFavoriteFoldersAboveRecentDocuments() {
        val folder = sampleFolder(index = 1)
        val recents = (1..2).map { sampleRecent(index = it) }

        setHomeContent(
            viewState = HomeViewState(
                favoriteFolders = listOf(folder),
                recentDocuments = recents
            ),
            windowWidthSizeClass = WindowWidthSizeClass.Compact,
            viewportWidth = 412.dp,
            viewportHeight = 915.dp
        )

        val foldersHeader = composeTestRule.onNodeWithTag("home_section_favorite_folders")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val folderCard = composeTestRule.onNodeWithTag("favorite_folder_card_${folder.treeUri}")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val recentsHeader = composeTestRule.onNodeWithTag("home_section_recent_documents")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected Favorite Folders header (${foldersHeader.top}) above Jump Back In (${recentsHeader.top})",
            foldersHeader.top < recentsHeader.top
        )
        assertTrue(
            "Expected Favorite Folder card bottom (${folderCard.bottom}) above Jump Back In (${recentsHeader.top})",
            folderCard.bottom < recentsHeader.top
        )
    }

    // CA-02: Favorite Folders above Recent Documents in Medium
    @Test
    fun mediumLayout_rendersFavoriteFoldersAboveRecentDocuments() {
        assertFavoriteFoldersAboveRecentsOnTablet(
            windowWidthSizeClass = WindowWidthSizeClass.Medium,
            viewportWidth = 720.dp,
            viewportHeight = 900.dp
        )
    }

    // CA-02: Favorite Folders above Recent Documents in Expanded
    @Test
    fun expandedLayout_rendersFavoriteFoldersAboveRecentDocuments() {
        assertFavoriteFoldersAboveRecentsOnTablet(
            windowWidthSizeClass = WindowWidthSizeClass.Expanded,
            viewportWidth = 1024.dp,
            viewportHeight = 768.dp
        )
    }

    // CA-03: 4+ recents in single full-width vertical column on Compact
    @Test
    fun compactLayout_displaysFourOrMoreRecentsInSingleFullWidthVerticalColumn() {
        val recents = (1..5).map { sampleRecent(index = it) }
        val viewportWidth = 412.dp

        setHomeContent(
            viewState = HomeViewState(recentDocuments = recents),
            windowWidthSizeClass = WindowWidthSizeClass.Compact,
            viewportWidth = viewportWidth,
            viewportHeight = 800.dp
        )

        val firstCard = composeTestRule.onNodeWithTag("recent_document_card_doc-1")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val secondCard = composeTestRule.onNodeWithTag("recent_document_card_doc-2")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        val expectedCardWidth = viewportWidth - 32.dp // 16.dp horizontal padding each side
        assertTrue(
            "Expected cards aligned in 1 column: card1.left=${firstCard.left}, card2.left=${secondCard.left}",
            abs((firstCard.left - secondCard.left).value) <= 1f
        )
        assertTrue(
            "Expected vertical stacking: card1.bottom=${firstCard.bottom} < card2.top=${secondCard.top}",
            firstCard.bottom < secondCard.top
        )
        assertTrue(
            "Expected full usable width (~$expectedCardWidth), was ${firstCard.width}",
            abs((firstCard.width - expectedCardWidth).value) <= 2f
        )

        composeTestRule.onNodeWithTag("home_content_grid")
            .performScrollToKey("recent_doc-5")

        val fifthCard = composeTestRule.onNodeWithTag("recent_document_card_doc-5")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected 5th card aligned with 1st column: card5.left=${fifthCard.left}, card1.left=${firstCard.left}",
            abs((fifthCard.left - firstCard.left).value) <= 1f
        )
        assertTrue(
            "Expected 5th card width (~$expectedCardWidth), was ${fifthCard.width}",
            abs((fifthCard.width - expectedCardWidth).value) <= 2f
        )
    }

    // CA-04: 5 recents in Expanded (1024x768) -> 2 cards/row + 5th left-aligned half-width
    @Test
    fun expandedLayout_displaysFiveRecentsInTwoColumnsWithLeftAlignedFifthCard() {
        val recents = (1..5).map { sampleRecent(index = it) }
        val viewportWidth = 1024.dp

        setHomeContent(
            viewState = HomeViewState(recentDocuments = recents),
            windowWidthSizeClass = WindowWidthSizeClass.Expanded,
            viewportWidth = viewportWidth,
            viewportHeight = 768.dp
        )

        val card1 = composeTestRule.onNodeWithTag("recent_document_card_doc-1")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val card2 = composeTestRule.onNodeWithTag("recent_document_card_doc-2")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val card3 = composeTestRule.onNodeWithTag("recent_document_card_doc-3")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val card4 = composeTestRule.onNodeWithTag("recent_document_card_doc-4")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        composeTestRule.onNodeWithTag("home_content_grid")
            .performScrollToKey("recent_doc-5")

        val card5 = composeTestRule.onNodeWithTag("recent_document_card_doc-5")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        // Row 1: 2 cards side by side
        assertTrue(
            "Expected row 1 same top: card1=${card1.top}, card2=${card2.top}",
            abs((card1.top - card2.top).value) <= 1f
        )
        assertTrue(
            "Expected card1 left of card2: card1.right=${card1.right}, card2.left=${card2.left}",
            card1.right < card2.left
        )

        // Row 2: 2 cards side by side below Row 1
        assertTrue(
            "Expected row 2 below row 1: card1.bottom=${card1.bottom}, card3.top=${card3.top}",
            card1.bottom < card3.top
        )
        assertTrue(
            "Expected row 2 same top: card3=${card3.top}, card4=${card4.top}",
            abs((card3.top - card4.top).value) <= 1f
        )
        assertTrue(
            "Expected card3 left of card4: card3.right=${card3.right}, card4.left=${card4.left}",
            card3.right < card4.left
        )

        // Row 3: 5th card left-aligned with half-row width (matching column 1)
        assertTrue(
            "Expected row 3 below row 2: card3.bottom=${card3.bottom}, card5.top=${card5.top}",
            card3.bottom < card5.top
        )
        assertTrue(
            "Expected 5th card aligned to left column: card1.left=${card1.left}, card5.left=${card5.left}",
            abs((card5.left - card1.left).value) <= 1f
        )
        assertTrue(
            "Expected 5th card width equal to 1 column: card1.width=${card1.width}, card5.width=${card5.width}",
            abs((card5.width - card1.width).value) <= 1f
        )
        val expectedHalfWidth = (viewportWidth - 48.dp - 16.dp) / 2 // 24.dp padding * 2 + 16.dp gap
        assertTrue(
            "Expected 2-column width (~$expectedHalfWidth), was ${card1.width}",
            abs((card1.width - expectedHalfWidth).value) <= 2f
        )
    }

    // CA-05: Only recent documents starts at standard 16.dp topPadding without dead spacing
    @Test
    fun onlyRecentDocuments_startsAtStandardTopPaddingWithoutEmptyHeader() {
        setHomeContent(
            viewState = HomeViewState(recentDocuments = listOf(sampleRecent(1), sampleRecent(2))),
            windowWidthSizeClass = WindowWidthSizeClass.Compact,
            viewportWidth = 412.dp,
            viewportHeight = 800.dp
        )

        composeTestRule.onNodeWithTag("home_section_favorite_folders").assertDoesNotExist()
        val gridBounds = composeTestRule.onNodeWithTag("home_content_grid")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val recentsHeader = composeTestRule.onNodeWithTag("home_section_recent_documents")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        val topOffset = recentsHeader.top - gridBounds.top
        assertTrue(
            "Expected top offset ~16.dp without dead spacing, was $topOffset",
            abs((topOffset - 16.dp).value) <= 1.5f
        )
    }

    // CA-05: Only favorite folders starts at standard 16.dp topPadding without dead spacing
    @Test
    fun onlyFavoriteFolders_startsAtStandardTopPaddingWithoutEmptyHeader() {
        setHomeContent(
            viewState = HomeViewState(favoriteFolders = listOf(sampleFolder(1), sampleFolder(2))),
            windowWidthSizeClass = WindowWidthSizeClass.Expanded,
            viewportWidth = 1024.dp,
            viewportHeight = 768.dp
        )

        composeTestRule.onNodeWithTag("home_section_recent_documents").assertDoesNotExist()
        val gridBounds = composeTestRule.onNodeWithTag("home_content_grid")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val foldersHeader = composeTestRule.onNodeWithTag("home_section_favorite_folders")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        val topOffset = foldersHeader.top - gridBounds.top
        assertTrue(
            "Expected top offset ~16.dp without dead spacing, was $topOffset",
            abs((topOffset - 16.dp).value) <= 1.5f
        )
    }

    // CA-06: Empty state hides grid and FAB
    @Test
    fun emptyLibrary_showsHomeEmptyStateAndHidesFab() {
        setHomeContent(
            viewState = HomeViewState(),
            windowWidthSizeClass = WindowWidthSizeClass.Compact,
            viewportWidth = 412.dp,
            viewportHeight = 800.dp
        )

        composeTestRule.onNodeWithTag("home_empty_state_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_content_grid").assertDoesNotExist()
        composeTestRule.onNodeWithTag("home_open_pdf_fab").assertDoesNotExist()
    }

    // CA-07: All card interactions in 1 column (Compact) - Light theme
    @Test
    fun compactLightTheme_preservesAllFolderAndRecentDocumentActions() {
        assertAllCardInteractionsWork(
            windowWidthSizeClass = WindowWidthSizeClass.Compact,
            darkTheme = false,
            viewportWidth = 412.dp,
            viewportHeight = 915.dp
        )
    }

    // CA-07: All card interactions in 1 column (Compact) - Dark theme
    @Test
    fun compactDarkTheme_preservesAllFolderAndRecentDocumentActions() {
        assertAllCardInteractionsWork(
            windowWidthSizeClass = WindowWidthSizeClass.Compact,
            darkTheme = true,
            viewportWidth = 412.dp,
            viewportHeight = 915.dp
        )
    }

    // CA-07: All card interactions in 2 columns (Expanded) - Light theme
    @Test
    fun expandedLightTheme_preservesAllFolderAndRecentDocumentActions() {
        assertAllCardInteractionsWork(
            windowWidthSizeClass = WindowWidthSizeClass.Expanded,
            darkTheme = false,
            viewportWidth = 1024.dp,
            viewportHeight = 768.dp
        )
    }

    // CA-07: All card interactions in 2 columns (Expanded) - Dark theme
    @Test
    fun expandedDarkTheme_preservesAllFolderAndRecentDocumentActions() {
        assertAllCardInteractionsWork(
            windowWidthSizeClass = WindowWidthSizeClass.Expanded,
            darkTheme = true,
            viewportWidth = 1024.dp,
            viewportHeight = 768.dp
        )
    }

    // CA-08: Scrolling to bottom leaves last unavailable card's "Restaurar PDF" visible & clickable above FAB (Compact)
    @Test
    fun compactLongList_lastUnavailableRestaurarPdfRemainsClickableAboveFab() {
        assertLastUnavailableCardRestaurarPdfAboveFab(
            windowWidthSizeClass = WindowWidthSizeClass.Compact,
            viewportWidth = 412.dp,
            viewportHeight = 640.dp
        )
    }

    // CA-08: Scrolling to bottom leaves last unavailable card's "Restaurar PDF" visible & clickable above FAB (Expanded)
    @Test
    fun expandedLongList_lastUnavailableRestaurarPdfRemainsClickableAboveFab() {
        assertLastUnavailableCardRestaurarPdfAboveFab(
            windowWidthSizeClass = WindowWidthSizeClass.Expanded,
            viewportWidth = 1024.dp,
            viewportHeight = 640.dp
        )
    }

    private fun assertFavoriteFoldersAboveRecentsOnTablet(
        windowWidthSizeClass: WindowWidthSizeClass,
        viewportWidth: Dp,
        viewportHeight: Dp
    ) {
        val folder = sampleFolder(index = 1)
        val recents = (1..2).map { sampleRecent(index = it) }

        setHomeContent(
            viewState = HomeViewState(
                favoriteFolders = listOf(folder),
                recentDocuments = recents
            ),
            windowWidthSizeClass = windowWidthSizeClass,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight
        )

        val foldersHeader = composeTestRule.onNodeWithTag("home_section_favorite_folders")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val folderCard = composeTestRule.onNodeWithTag("favorite_folder_card_${folder.treeUri}")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val recentsHeader = composeTestRule.onNodeWithTag("home_section_recent_documents")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected Favorite Folders header (${foldersHeader.top}) above Jump Back In (${recentsHeader.top})",
            foldersHeader.top < recentsHeader.top
        )
        assertTrue(
            "Expected Favorite Folder card bottom (${folderCard.bottom}) above Jump Back In (${recentsHeader.top})",
            folderCard.bottom < recentsHeader.top
        )
    }

    private fun assertAllCardInteractionsWork(
        windowWidthSizeClass: WindowWidthSizeClass,
        darkTheme: Boolean,
        viewportWidth: Dp,
        viewportHeight: Dp
    ) {
        val capturedIntents = mutableListOf<HomeIntent>()
        val folder = sampleFolder(index = 1)
        val availableDoc = sampleRecent(index = 1, isAvailable = true)
        val unavailableDoc = sampleRecent(index = 2, isAvailable = false)

        setHomeContent(
            viewState = HomeViewState(
                favoriteFolders = listOf(folder),
                recentDocuments = listOf(availableDoc, unavailableDoc)
            ),
            windowWidthSizeClass = windowWidthSizeClass,
            darkTheme = darkTheme,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            onIntent = { capturedIntents.add(it) }
        )

        // Open favorite folder
        composeTestRule.onNodeWithTag("favorite_folder_card_${folder.treeUri}")
            .assertIsDisplayed()
            .performClick()
        assertEquals(HomeIntent.SelectFolder(folder), capturedIntents.last())

        // Unpin favorite folder
        composeTestRule.onNodeWithContentDescription("Folder options")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.onNodeWithText("Unpin folder")
            .assertIsDisplayed()
            .performClick()
        assertEquals(HomeIntent.RemoveFolder(folder.treeUri), capturedIntents.last())

        // Open available PDF
        composeTestRule.onNodeWithTag("recent_document_card_${availableDoc.id}")
            .assertIsDisplayed()
            .performClick()
        assertEquals(HomeIntent.OpenDocument(Uri.parse(availableDoc.uri)), capturedIntents.last())

        // Remove available recent PDF
        composeTestRule.onNodeWithContentDescription("Remover dos recentes")
            .assertIsDisplayed()
            .performClick()
        assertEquals(HomeIntent.RemoveRecent(availableDoc.uri), capturedIntents.last())

        // Unavailable PDF badge and "Restaurar PDF"
        composeTestRule.onNodeWithTag("home_content_grid")
            .performScrollToKey("recent_${unavailableDoc.id}")
        composeTestRule.onNodeWithText("Arquivo indisponível").assertIsDisplayed()
        composeTestRule.onNodeWithText("Restaurar PDF")
            .assertIsDisplayed()
            .performClick()
        assertEquals(HomeIntent.RequestRelinkPdf(unavailableDoc.id), capturedIntents.last())

        // Remove unavailable recent PDF
        composeTestRule.onNodeWithContentDescription("Excluir documento indisponível")
            .assertIsDisplayed()
            .performClick()
        assertEquals(HomeIntent.RemoveRecent(unavailableDoc.uri), capturedIntents.last())
    }

    private fun assertLastUnavailableCardRestaurarPdfAboveFab(
        windowWidthSizeClass: WindowWidthSizeClass,
        viewportWidth: Dp,
        viewportHeight: Dp
    ) {
        val capturedIntents = mutableListOf<HomeIntent>()
        val recents = (1..9).map { sampleRecent(index = it, isAvailable = true) } +
            sampleRecent(index = 10, isAvailable = false)

        setHomeContent(
            viewState = HomeViewState(recentDocuments = recents),
            windowWidthSizeClass = windowWidthSizeClass,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            onIntent = { capturedIntents.add(it) }
        )

        composeTestRule.onNodeWithTag("home_content_grid")
            .performScrollToKey("recent_doc-10")
        composeTestRule.onNodeWithTag("home_content_grid")
            .performTouchInput { swipeUp() }

        val relinkButton = composeTestRule.onNodeWithText("Restaurar PDF")
            .assertIsDisplayed()
        val relinkBounds = relinkButton.getUnclippedBoundsInRoot()
        val fabBounds = composeTestRule.onNodeWithTag("home_open_pdf_fab")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected Restaurar PDF bottom (${relinkBounds.bottom}) <= FAB top (${fabBounds.top})",
            relinkBounds.bottom <= fabBounds.top
        )

        relinkButton.performClick()
        assertEquals(HomeIntent.RequestRelinkPdf("doc-10"), capturedIntents.last())
    }

    // Spec 010 - US1: Recents search toggle, filtering, badge X/Y, empty search state & actions
    @Test
    fun recentsSearch_filtersAccentInsensitively_preservesFolders_andShowsEmptySearchState() {
        val folder = sampleFolder(index = 1)
        val recents = listOf(
            sampleRecent(index = 1).copy(fileName = "Relatório Anual.pdf"),
            sampleRecent(index = 2).copy(fileName = "Manual Kotlin.pdf"),
            sampleRecent(index = 3).copy(fileName = "Relatorio Trimestral.pdf")
        )
        val capturedIntents = mutableListOf<HomeIntent>()

        setHomeContent(
            viewState = HomeViewState(
                favoriteFolders = listOf(folder),
                recentDocuments = recents,
                isRecentsSearchVisible = true,
                recentsSearchQuery = "relatorio"
            ),
            windowWidthSizeClass = WindowWidthSizeClass.Compact,
            viewportWidth = 412.dp,
            viewportHeight = 915.dp,
            onIntent = { capturedIntents.add(it) }
        )

        composeTestRule.onNodeWithTag("home_section_favorite_folders").assertIsDisplayed()
        composeTestRule.onNodeWithTag("recents_search_toggle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("recents_search_input").assertIsDisplayed()
        composeTestRule.onNodeWithText("2/3").assertIsDisplayed()
        composeTestRule.onNodeWithTag("recent_document_card_doc-1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("recent_document_card_doc-3").assertIsDisplayed()
        composeTestRule.onNodeWithTag("recent_document_card_doc-2").assertDoesNotExist()

        composeTestRule.onNodeWithTag("recent_document_card_doc-1").performClick()
        assertEquals(HomeIntent.OpenDocument(Uri.parse(recents[0].uri)), capturedIntents.last())

        composeTestRule.onNodeWithTag("recents_search_clear").performClick()
        assertEquals(HomeIntent.UpdateRecentsSearchQuery(""), capturedIntents.last())

        composeTestRule.onNodeWithTag("recents_search_toggle").performClick()
        assertEquals(HomeIntent.ToggleRecentsSearch, capturedIntents.last())
    }

    @Test
    fun recentsSearch_noMatches_showsEmptySearchCardAndKeepsSearchFieldVisible() {
        val recents = listOf(sampleRecent(index = 1).copy(fileName = "Manual Kotlin.pdf"))
        val capturedIntents = mutableListOf<HomeIntent>()

        setHomeContent(
            viewState = HomeViewState(
                recentDocuments = recents,
                isRecentsSearchVisible = true,
                recentsSearchQuery = "inexistente"
            ),
            windowWidthSizeClass = WindowWidthSizeClass.Compact,
            viewportWidth = 412.dp,
            viewportHeight = 800.dp,
            onIntent = { capturedIntents.add(it) }
        )

        composeTestRule.onNodeWithTag("recents_search_input").assertIsDisplayed()
        composeTestRule.onNodeWithText("0/1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("recents_search_empty").assertIsDisplayed()
        composeTestRule.onNodeWithText("Limpar busca").assertIsDisplayed().performClick()
        assertEquals(HomeIntent.UpdateRecentsSearchQuery(""), capturedIntents.last())
    }

    // Spec 010 - US2: FolderContentsDialog search toggle, filtering, empty-search state & click
    @Test
    fun folderContentsDialog_searchFiltersPdfsAndOpensFilteredItem() {
        val folder = sampleFolder(index = 1)
        val pdfs = listOf(
            FolderPdfItem(uri = "content://pdf/1", fileName = "Cálculo I.pdf", fileSizeBytes = 2048L),
            FolderPdfItem(uri = "content://pdf/2", fileName = "Física Clássica.pdf", fileSizeBytes = 4096L)
        )
        val capturedIntents = mutableListOf<HomeIntent>()

        setHomeContent(
            viewState = HomeViewState(
                favoriteFolders = listOf(folder),
                activeFolder = folder,
                activeFolderPdfs = pdfs,
                isFolderSearchVisible = true,
                folderSearchQuery = "calculo"
            ),
            windowWidthSizeClass = WindowWidthSizeClass.Expanded,
            viewportWidth = 1024.dp,
            viewportHeight = 768.dp,
            onIntent = { capturedIntents.add(it) }
        )

        composeTestRule.onNodeWithTag("folder_search_toggle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("folder_search_input").assertIsDisplayed()
        composeTestRule.onNodeWithText("Cálculo I.pdf").assertIsDisplayed().performClick()
        assertEquals(HomeIntent.OpenPdfFromFolder(Uri.parse("content://pdf/1")), capturedIntents.last())
        composeTestRule.onNodeWithText("Física Clássica.pdf").assertDoesNotExist()
    }

    @Test
    fun folderContentsDialog_noMatches_showsSearchEmptyStateDistinctFromEmptyFolder() {
        val folder = sampleFolder(index = 1)
        val pdfs = listOf(
            FolderPdfItem(uri = "content://pdf/1", fileName = "Cálculo I.pdf")
        )
        val capturedIntents = mutableListOf<HomeIntent>()

        setHomeContent(
            viewState = HomeViewState(
                favoriteFolders = listOf(folder),
                activeFolder = folder,
                activeFolderPdfs = pdfs,
                isFolderSearchVisible = true,
                folderSearchQuery = "historia"
            ),
            windowWidthSizeClass = WindowWidthSizeClass.Compact,
            viewportWidth = 412.dp,
            viewportHeight = 800.dp,
            onIntent = { capturedIntents.add(it) }
        )

        composeTestRule.onNodeWithTag("folder_search_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("folder_search_empty").assertIsDisplayed()
        composeTestRule.onNodeWithText("No PDF files found in this folder.").assertDoesNotExist()
        composeTestRule.onNodeWithText("Limpar busca").performClick()
        assertEquals(HomeIntent.UpdateFolderSearchQuery(""), capturedIntents.last())
    }

    @Test
    fun folderContentsDialog_emptyFolder_hidesSearchToggle() {
        val folder = sampleFolder(index = 1)

        setHomeContent(
            viewState = HomeViewState(
                favoriteFolders = listOf(folder),
                activeFolder = folder,
                activeFolderPdfs = emptyList(),
                isLoading = false
            ),
            windowWidthSizeClass = WindowWidthSizeClass.Compact,
            viewportWidth = 412.dp,
            viewportHeight = 800.dp
        )

        composeTestRule.onNodeWithText("No PDF files found in this folder.").assertIsDisplayed()
        composeTestRule.onNodeWithTag("folder_search_toggle").assertDoesNotExist()
    }

    // Spec 010 - US3: Responsive full-width search field above 2-column filtered grid on Expanded
    @Test
    fun expandedLayout_recentsSearchSpansFullWidthAboveTwoColumnFilteredResults() {
        val recents = listOf(
            sampleRecent(index = 1).copy(fileName = "Livro Alpha.pdf"),
            sampleRecent(index = 2).copy(fileName = "Livro Beta.pdf"),
            sampleRecent(index = 3).copy(fileName = "Nota Avulsa.pdf")
        )

        setHomeContent(
            viewState = HomeViewState(
                recentDocuments = recents,
                isRecentsSearchVisible = true,
                recentsSearchQuery = "livro"
            ),
            windowWidthSizeClass = WindowWidthSizeClass.Expanded,
            viewportWidth = 1024.dp,
            viewportHeight = 768.dp,
            darkTheme = true
        )

        val searchBounds = composeTestRule.onNodeWithTag("recents_search_input")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val card1 = composeTestRule.onNodeWithTag("recent_document_card_doc-1")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val card2 = composeTestRule.onNodeWithTag("recent_document_card_doc-2")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected search field (${searchBounds.bottom}) above filtered cards (${card1.top})",
            searchBounds.bottom < card1.top
        )
        assertTrue(
            "Expected filtered cards in 2 columns side-by-side: card1.top=${card1.top}, card2.top=${card2.top}",
            abs((card1.top - card2.top).value) <= 1f && card1.right < card2.left
        )
        assertTrue(
            "Expected search field wider than a single column card",
            searchBounds.width > card1.width
        )
    }

    // Spec 012 - CA-01 / RN-05 / RF-01 / RF-06: TopAppBar without Backup, with Settings, Pin folder & Open PDF
    @Test
    fun topAppBar_showsSettingsButtonWithoutBackupAndPreservesPinAndOpenActions() {
        var settingsClicks = 0
        var pinFolderClicks = 0
        var openPdfClicks = 0

        setHomeContent(
            viewState = HomeViewState(),
            windowWidthSizeClass = WindowWidthSizeClass.Compact,
            viewportWidth = 412.dp,
            viewportHeight = 915.dp,
            onOpenDocumentLauncher = { openPdfClicks++ },
            onPinFolderLauncher = { pinFolderClicks++ },
            onOpenSettings = { settingsClicks++ }
        )

        composeTestRule.onNodeWithContentDescription("Backup e Restauração").assertDoesNotExist()

        composeTestRule.onNodeWithTag("home_settings_button")
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, settingsClicks)

        composeTestRule.onNodeWithContentDescription("Configurações")
            .assertIsDisplayed()
            .performClick()
        assertEquals(2, settingsClicks)

        composeTestRule.onNodeWithContentDescription("Pin folder")
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, pinFolderClicks)

        composeTestRule.onNodeWithContentDescription("Open PDF")
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, openPdfClicks)
    }

    private fun setHomeContent(
        viewState: HomeViewState,
        windowWidthSizeClass: WindowWidthSizeClass,
        viewportWidth: Dp,
        viewportHeight: Dp,
        darkTheme: Boolean = false,
        onIntent: (HomeIntent) -> Unit = {},
        onOpenDocumentLauncher: () -> Unit = {},
        onPinFolderLauncher: () -> Unit = {},
        onOpenSettings: () -> Unit = {}
    ) {
        composeTestRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(viewportWidth, viewportHeight))
            ) {
                PdfReaderTheme(darkTheme = darkTheme) {
                    HomeScreen(
                        viewState = viewState,
                        onIntent = onIntent,
                        windowWidthSizeClass = windowWidthSizeClass,
                        onOpenDocumentLauncher = onOpenDocumentLauncher,
                        onPinFolderLauncher = onPinFolderLauncher,
                        onOpenSettings = onOpenSettings
                    )
                }
            }
        }
    }

    private fun sampleFolder(index: Int): FavoriteFolder = FavoriteFolder(
        treeUri = "content://com.android.externalstorage.documents/tree/primary%3AFolder$index",
        displayName = "Study Folder $index",
        pathSummary = "Documents/Study Folder $index",
        pinnedTimestamp = 1_700_000_000_000L + index,
        cachedFileCount = index + 2
    )

    private fun sampleRecent(
        index: Int,
        isAvailable: Boolean = true
    ): RecentDocument = RecentDocument(
        id = "doc-$index",
        uri = "content://com.android.externalstorage.documents/document/primary%3ADoc$index.pdf",
        fileName = "Document $index.pdf",
        pageCount = 100,
        lastReadPageIndex = (index * 5).coerceAtMost(99),
        progressRatio = (index * 0.08f).coerceIn(0f, 1f),
        lastAccessedTimestamp = 1_700_000_000_000L + index,
        isAvailable = isAvailable
    )
}
