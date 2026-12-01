package com.madruga665.pdfreader.ui.home

import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class HomeSection {
    FAVORITE_FOLDERS,
    RECENT_DOCUMENTS
}

data class HomeLayoutMetrics(
    val columns: Int,
    val horizontalPadding: Dp,
    val topPadding: Dp,
    val bottomPadding: Dp,
    val itemSpacing: Dp,
    val sectionTopSpacing: Dp
)

object HomeLayoutPolicy {

    fun recentColumnsFor(windowWidthSizeClass: WindowWidthSizeClass): Int =
        when (windowWidthSizeClass) {
            WindowWidthSizeClass.Compact -> 1
            else -> 2
        }

    fun visibleSections(
        hasFavoriteFolders: Boolean,
        hasRecentDocuments: Boolean
    ): List<HomeSection> = buildList {
        if (hasFavoriteFolders) {
            add(HomeSection.FAVORITE_FOLDERS)
        }
        if (hasRecentDocuments) {
            add(HomeSection.RECENT_DOCUMENTS)
        }
    }

    fun metricsFor(windowWidthSizeClass: WindowWidthSizeClass): HomeLayoutMetrics {
        val columns = recentColumnsFor(windowWidthSizeClass)
        return if (columns == 1) {
            HomeLayoutMetrics(
                columns = 1,
                horizontalPadding = 16.dp,
                topPadding = 16.dp,
                bottomPadding = 104.dp,
                itemSpacing = 12.dp,
                sectionTopSpacing = 12.dp
            )
        } else {
            HomeLayoutMetrics(
                columns = 2,
                horizontalPadding = 24.dp,
                topPadding = 16.dp,
                bottomPadding = 104.dp,
                itemSpacing = 16.dp,
                sectionTopSpacing = 12.dp
            )
        }
    }
}
