package com.madruga665.pdfreader.ui.home

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.madruga665.pdfreader.ui.components.BackupActionsDialog
import com.madruga665.pdfreader.ui.components.FavoriteFolderCard
import com.madruga665.pdfreader.ui.components.FolderContentsDialog
import com.madruga665.pdfreader.ui.components.HomeEmptyState
import com.madruga665.pdfreader.ui.components.NeobrutalistBadge
import com.madruga665.pdfreader.ui.components.NeobrutalistButton
import com.madruga665.pdfreader.ui.components.NeobrutalistCard
import com.madruga665.pdfreader.ui.components.NeobrutalistIconBox
import com.madruga665.pdfreader.ui.components.NeobrutalistIconButton
import com.madruga665.pdfreader.ui.components.NeobrutalistSearchField
import com.madruga665.pdfreader.ui.components.NeobrutalistSnackbarHost
import com.madruga665.pdfreader.ui.components.RecentDocumentCard
import com.madruga665.pdfreader.ui.components.RestorePreviewDialog
import com.madruga665.pdfreader.ui.theme.NeobrutalismMetrics
import com.madruga665.pdfreader.ui.theme.NeobrutalismTheme
import com.madruga665.pdfreader.ui.theme.neobrutalistGridBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewState: HomeViewState,
    onIntent: (HomeIntent) -> Unit,
    windowWidthSizeClass: WindowWidthSizeClass,
    onOpenDocumentLauncher: () -> Unit,
    onPinFolderLauncher: () -> Unit,
    onExportBackupLauncher: () -> Unit = {},
    onImportBackupLauncher: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = NeobrutalismTheme.colors
    val snackbarHostState = remember { SnackbarHostState() }
    val brandIconShape = RoundedCornerShape(NeobrutalismMetrics.CornerRadiusSmall)

    LaunchedEffect(viewState.errorMessage) {
        viewState.errorMessage?.let { error ->
            snackbarHostState.showSnackbar(error)
            onIntent(HomeIntent.DismissError)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            NeobrutalistIconBox(
                                icon = Icons.AutoMirrored.Filled.MenuBook,
                                containerColor = colors.accentYellow,
                                boxSize = 36.dp,
                                iconSize = 20.dp,
                                shape = brandIconShape
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "PDF Reader",
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            NeobrutalistIconButton(
                                onClick = { onIntent(HomeIntent.OpenBackupDialog) },
                                containerColor = colors.surface,
                                contentColor = colors.onSurface
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SettingsBackupRestore,
                                    contentDescription = "Backup e Restauração",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            NeobrutalistIconButton(
                                onClick = onPinFolderLauncher,
                                containerColor = colors.surface,
                                contentColor = colors.onSurface
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CreateNewFolder,
                                    contentDescription = "Pin folder",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            NeobrutalistIconButton(
                                onClick = onOpenDocumentLauncher,
                                containerColor = colors.accentYellow,
                                contentColor = colors.onAccent
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FolderOpen,
                                    contentDescription = "Open PDF",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = colors.surface,
                        titleContentColor = colors.onSurface,
                        actionIconContentColor = colors.onSurface
                    )
                )
                HorizontalDivider(
                    thickness = NeobrutalismMetrics.BorderWidth,
                    color = colors.border
                )
            }
        },
        floatingActionButton = {
            if (!viewState.isEmpty) {
                if (windowWidthSizeClass == WindowWidthSizeClass.Compact) {
                    NeobrutalistIconButton(
                        onClick = onOpenDocumentLauncher,
                        modifier = Modifier.testTag("home_open_pdf_fab"),
                        containerColor = colors.accentYellow,
                        contentColor = colors.onAccent,
                        size = 56.dp,
                        borderWidth = NeobrutalismMetrics.BorderWidth,
                        shadowOffset = NeobrutalismMetrics.ShadowOffset,
                        shape = RoundedCornerShape(NeobrutalismMetrics.CornerRadiusLarge)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Open PDF",
                            modifier = Modifier.size(26.dp)
                        )
                    }
                } else {
                    NeobrutalistButton(
                        onClick = onOpenDocumentLauncher,
                        modifier = Modifier.testTag("home_open_pdf_fab"),
                        containerColor = colors.accentYellow,
                        contentColor = colors.onAccent,
                        borderWidth = NeobrutalismMetrics.BorderWidth,
                        shadowOffset = NeobrutalismMetrics.ShadowOffset,
                        shape = RoundedCornerShape(NeobrutalismMetrics.CornerRadiusLarge),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Open PDF",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        },
        snackbarHost = { NeobrutalistSnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(colors.background)
                .neobrutalistGridBackground(colors.gridLine)
        ) {
            if (viewState.isEmpty) {
                HomeEmptyState(
                    onOpenPdfClick = onOpenDocumentLauncher,
                    onAddFolderClick = onPinFolderLauncher,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                HomeContentGrid(
                    viewState = viewState,
                    windowWidthSizeClass = windowWidthSizeClass,
                    onIntent = onIntent
                )
            }

            if (viewState.isBackupInProgress) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                ) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        color = colors.accentPurple,
                        trackColor = colors.progressTrack
                    )
                    HorizontalDivider(
                        thickness = NeobrutalismMetrics.BorderWidthCompact,
                        color = colors.border
                    )
                }
            }

            // Dialog for showing PDFs within active pinned folder
            viewState.activeFolder?.let { folder ->
                FolderContentsDialog(
                    folder = folder,
                    pdfList = viewState.activeFolderPdfs,
                    isLoading = viewState.isLoading,
                    onPdfClick = { uri ->
                        onIntent(HomeIntent.OpenPdfFromFolder(uri))
                    },
                    onDismissRequest = {
                        onIntent(HomeIntent.SelectFolder(null))
                    },
                    onUnpinFolder = {
                        onIntent(HomeIntent.RemoveFolder(folder.treeUri))
                    },
                    isSearchVisible = viewState.isFolderSearchVisible,
                    searchQuery = viewState.folderSearchQuery,
                    onToggleSearch = {
                        onIntent(HomeIntent.ToggleFolderSearch)
                    },
                    onSearchQueryChange = { query ->
                        onIntent(HomeIntent.UpdateFolderSearchQuery(query))
                    },
                    onCloseSearch = {
                        onIntent(HomeIntent.CloseFolderSearch)
                    }
                )
            }

            if (viewState.isBackupDialogVisible) {
                BackupActionsDialog(
                    onExportClick = {
                        onIntent(HomeIntent.DismissBackupDialog)
                        onExportBackupLauncher()
                    },
                    onImportClick = {
                        onIntent(HomeIntent.DismissBackupDialog)
                        onImportBackupLauncher()
                    },
                    onDismiss = {
                        onIntent(HomeIntent.DismissBackupDialog)
                    }
                )
            }

            viewState.pendingRestorePreview?.let { preview ->
                RestorePreviewDialog(
                    preview = preview,
                    onModeSelected = { mode ->
                        onIntent(HomeIntent.SelectRestoreMode(mode))
                    },
                    onConfirm = {
                        onIntent(HomeIntent.ConfirmRestore)
                    },
                    onDismiss = {
                        onIntent(HomeIntent.DismissRestorePreview)
                    }
                )
            }
        }
    }
}

@Composable
private fun HomeContentGrid(
    viewState: HomeViewState,
    windowWidthSizeClass: WindowWidthSizeClass,
    onIntent: (HomeIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = HomeLayoutPolicy.metricsFor(windowWidthSizeClass)
    val visibleSections = HomeLayoutPolicy.visibleSections(
        hasFavoriteFolders = viewState.favoriteFolders.isNotEmpty(),
        hasRecentDocuments = viewState.recentDocuments.isNotEmpty()
    )
    val gridState = rememberLazyGridState()

    LazyVerticalGrid(
        columns = GridCells.Fixed(metrics.columns),
        state = gridState,
        modifier = modifier
            .fillMaxSize()
            .testTag("home_content_grid"),
        contentPadding = PaddingValues(
            start = metrics.horizontalPadding,
            end = metrics.horizontalPadding,
            top = metrics.topPadding,
            bottom = metrics.bottomPadding
        ),
        horizontalArrangement = Arrangement.spacedBy(metrics.itemSpacing),
        verticalArrangement = Arrangement.spacedBy(metrics.itemSpacing)
    ) {
        visibleSections.forEachIndexed { index, section ->
            val sectionTopPadding = if (index > 0) metrics.sectionTopSpacing else 0.dp
            when (section) {
                HomeSection.FAVORITE_FOLDERS -> {
                    item(
                        key = "header_favorite_folders",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        SectionHeader(
                            title = "Favorite Folders",
                            badgeText = "${viewState.favoriteFolders.size}",
                            modifier = Modifier
                                .padding(top = sectionTopPadding)
                                .testTag("home_section_favorite_folders")
                        )
                    }

                    items(
                        items = viewState.favoriteFolders,
                        key = { "folder_${it.treeUri}" }
                    ) { folder ->
                        FavoriteFolderCard(
                            folder = folder,
                            onClick = {
                                onIntent(HomeIntent.SelectFolder(folder))
                            },
                            onRemoveClick = {
                                onIntent(HomeIntent.RemoveFolder(folder.treeUri))
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("favorite_folder_card_${folder.treeUri}")
                        )
                    }
                }

                HomeSection.RECENT_DOCUMENTS -> {
                    val filteredRecents = viewState.filteredRecentDocuments
                    val recentsBadgeText = if (viewState.hasActiveRecentsQuery) {
                        "${filteredRecents.size}/${viewState.recentDocuments.size}"
                    } else {
                        "${viewState.recentDocuments.size}"
                    }

                    item(
                        key = "header_recent_documents",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        val colors = NeobrutalismTheme.colors
                        SectionHeader(
                            title = "Jump Back In",
                            badgeText = recentsBadgeText,
                            badgeTestTag = "recents_count_badge",
                            trailingAction = {
                                NeobrutalistIconButton(
                                    onClick = { onIntent(HomeIntent.ToggleRecentsSearch) },
                                    modifier = Modifier.testTag("recents_search_toggle"),
                                    containerColor = if (viewState.isRecentsSearchVisible) colors.accentYellow else colors.surface,
                                    contentColor = if (viewState.isRecentsSearchVisible) colors.onAccent else colors.onSurface,
                                    size = 40.dp
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = if (viewState.isRecentsSearchVisible) {
                                            "Fechar busca nos recentes"
                                        } else {
                                            "Buscar nos recentes"
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            },
                            modifier = Modifier
                                .padding(top = sectionTopPadding)
                                .testTag("home_section_recent_documents")
                        )
                    }

                    if (viewState.isRecentsSearchVisible) {
                        item(
                            key = "search_recent_documents",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            NeobrutalistSearchField(
                                query = viewState.recentsSearchQuery,
                                onQueryChange = { query ->
                                    onIntent(HomeIntent.UpdateRecentsSearchQuery(query))
                                },
                                onClose = {
                                    onIntent(HomeIntent.CloseRecentsSearch)
                                },
                                placeholder = "Buscar nos recentes...",
                                inputTestTag = "recents_search_input",
                                clearButtonTestTag = "recents_search_clear"
                            )
                        }
                    }

                    if (filteredRecents.isEmpty() && viewState.hasActiveRecentsQuery) {
                        item(
                            key = "empty_search_recent_documents",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            val colors = NeobrutalismTheme.colors
                            NeobrutalistCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("recents_search_empty"),
                                containerColor = colors.surface,
                                borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                                shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "Nenhum documento encontrado para \"${viewState.recentsSearchQuery.trim()}\".",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.subtext,
                                        textAlign = TextAlign.Center
                                    )
                                    NeobrutalistButton(
                                        text = "Limpar busca",
                                        onClick = { onIntent(HomeIntent.UpdateRecentsSearchQuery("")) },
                                        containerColor = colors.accentYellow,
                                        contentColor = colors.onAccent,
                                        borderWidth = NeobrutalismMetrics.BorderWidthCompact,
                                        shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        items(
                            items = filteredRecents,
                            key = { "recent_${it.id.ifBlank { it.uri }}" }
                        ) { recent ->
                            val cardId = recent.id.ifBlank { recent.uri }
                            RecentDocumentCard(
                                document = recent,
                                onClick = {
                                    onIntent(HomeIntent.OpenDocument(Uri.parse(recent.uri)))
                                },
                                onRemoveClick = {
                                    onIntent(HomeIntent.RemoveRecent(recent.uri))
                                },
                                onRelinkClick = if (!recent.isAvailable && recent.id.isNotBlank()) {
                                    { onIntent(HomeIntent.RequestRelinkPdf(recent.id)) }
                                } else {
                                    null
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("recent_document_card_$cardId")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    badgeText: String,
    modifier: Modifier = Modifier,
    badgeTestTag: String? = null,
    trailingAction: (@Composable () -> Unit)? = null
) {
    val colors = NeobrutalismTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (trailingAction != null) {
            trailingAction()
        }

        NeobrutalistBadge(
            text = badgeText,
            modifier = if (badgeTestTag != null) Modifier.testTag(badgeTestTag) else Modifier,
            containerColor = colors.accentBlue,
            contentColor = colors.onAccent,
            borderWidth = NeobrutalismMetrics.BorderWidthCompact,
            shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact
        )
    }
}
