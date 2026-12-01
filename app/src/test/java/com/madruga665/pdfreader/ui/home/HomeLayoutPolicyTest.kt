package com.madruga665.pdfreader.ui.home

import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutPolicyTest {

    @Test
    fun recentColumnsFor_compact_returnsOneColumn() {
        assertEquals(1, HomeLayoutPolicy.recentColumnsFor(WindowWidthSizeClass.Compact))
    }

    @Test
    fun recentColumnsFor_medium_returnsTwoColumns() {
        assertEquals(2, HomeLayoutPolicy.recentColumnsFor(WindowWidthSizeClass.Medium))
    }

    @Test
    fun recentColumnsFor_expanded_returnsTwoColumns() {
        assertEquals(2, HomeLayoutPolicy.recentColumnsFor(WindowWidthSizeClass.Expanded))
    }

    @Test
    fun visibleSections_bothPopulated_placesFavoriteFoldersBeforeRecentDocuments() {
        val sections = HomeLayoutPolicy.visibleSections(
            hasFavoriteFolders = true,
            hasRecentDocuments = true
        )

        assertEquals(
            listOf(HomeSection.FAVORITE_FOLDERS, HomeSection.RECENT_DOCUMENTS),
            sections
        )
    }

    @Test
    fun visibleSections_onlyFavoriteFolders_returnsOnlyFavoriteFolders() {
        val sections = HomeLayoutPolicy.visibleSections(
            hasFavoriteFolders = true,
            hasRecentDocuments = false
        )

        assertEquals(listOf(HomeSection.FAVORITE_FOLDERS), sections)
    }

    @Test
    fun visibleSections_onlyRecentDocuments_returnsOnlyRecentDocuments() {
        val sections = HomeLayoutPolicy.visibleSections(
            hasFavoriteFolders = false,
            hasRecentDocuments = true
        )

        assertEquals(listOf(HomeSection.RECENT_DOCUMENTS), sections)
    }

    @Test
    fun visibleSections_bothEmpty_returnsEmptyList() {
        val sections = HomeLayoutPolicy.visibleSections(
            hasFavoriteFolders = false,
            hasRecentDocuments = false
        )

        assertEquals(emptyList<HomeSection>(), sections)
    }

    @Test
    fun metricsFor_compact_usesSingleColumnAndSafePaddings() {
        val metrics = HomeLayoutPolicy.metricsFor(WindowWidthSizeClass.Compact)

        assertEquals(1, metrics.columns)
        assertEquals(16.dp, metrics.horizontalPadding)
        assertEquals(16.dp, metrics.topPadding)
        assertEquals(104.dp, metrics.bottomPadding)
        assertTrue(metrics.bottomPadding >= 96.dp)
        assertEquals(12.dp, metrics.itemSpacing)
        assertEquals(12.dp, metrics.sectionTopSpacing)
        assertTrue(metrics.sectionTopSpacing > 0.dp)
    }

    @Test
    fun metricsFor_mediumAndExpanded_usesTwoColumnsAndTabletPaddings() {
        listOf(WindowWidthSizeClass.Medium, WindowWidthSizeClass.Expanded).forEach { widthClass ->
            val metrics = HomeLayoutPolicy.metricsFor(widthClass)

            assertEquals(2, metrics.columns)
            assertEquals(24.dp, metrics.horizontalPadding)
            assertEquals(16.dp, metrics.topPadding)
            assertEquals(104.dp, metrics.bottomPadding)
            assertTrue(metrics.bottomPadding >= 96.dp)
            assertEquals(16.dp, metrics.itemSpacing)
            assertEquals(12.dp, metrics.sectionTopSpacing)
            assertTrue(metrics.sectionTopSpacing > 0.dp)
        }
    }
}
