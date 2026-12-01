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
        val isCompact = columns == 1
        return HomeLayoutMetrics(
            columns = columns,
            horizontalPadding = if (isCompact) 16.dp else 24.dp,
            topPadding = 16.dp,
            bottomPadding = 104.dp,
            itemSpacing = if (isCompact) 12.dp else 16.dp,
            sectionTopSpacing = 12.dp
        )
    }
}
