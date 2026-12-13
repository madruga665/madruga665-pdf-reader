package com.madruga665.pdfreader.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.madruga665.pdfreader.core.model.AppThemeMode
import com.madruga665.pdfreader.ui.components.BackupActionsDialog
import com.madruga665.pdfreader.ui.components.NeobrutalistBadge
import com.madruga665.pdfreader.ui.components.NeobrutalistCard
import com.madruga665.pdfreader.ui.components.NeobrutalistIconBox
import com.madruga665.pdfreader.ui.components.NeobrutalistIconButton
import com.madruga665.pdfreader.ui.components.NeobrutalistSnackbarHost
import com.madruga665.pdfreader.ui.components.RestorePreviewDialog
import com.madruga665.pdfreader.ui.theme.NeobrutalismMetrics
import com.madruga665.pdfreader.ui.theme.NeobrutalismTheme
import com.madruga665.pdfreader.ui.theme.neobrutalistGridBackground
import com.madruga665.pdfreader.ui.theme.neobrutalistShadow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewState: SettingsViewState,
    onIntent: (SettingsIntent) -> Unit,
    windowWidthSizeClass: WindowWidthSizeClass,
    onNavigateBack: () -> Unit,
    onExportBackupLauncher: () -> Unit = {},
    onImportBackupLauncher: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = NeobrutalismTheme.colors
    val snackbarHostState = remember { SnackbarHostState() }
    val metrics = SettingsLayoutPolicy.metricsFor(windowWidthSizeClass)
    val isCompact = windowWidthSizeClass == WindowWidthSizeClass.Compact

    BackHandler(onBack = onNavigateBack)

    LaunchedEffect(viewState.errorMessage) {
        viewState.errorMessage?.let { error ->
            snackbarHostState.showSnackbar(error)
            onIntent(SettingsIntent.DismissError)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                TopAppBar(
                    navigationIcon = {
                        NeobrutalistIconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .testTag("settings_back_button"),
                            containerColor = colors.surface,
                            contentColor = colors.onSurface,
                            size = if (isCompact) 38.dp else 40.dp
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Voltar",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 4.dp)
                        ) {
                            NeobrutalistIconBox(
                                icon = Icons.Default.Settings,
                                containerColor = colors.accentPurple,
                                boxSize = 34.dp,
                                iconSize = 18.dp,
                                shape = RoundedCornerShape(NeobrutalismMetrics.CornerRadiusSmall)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Configurações",
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = colors.surface,
                        titleContentColor = colors.onSurface,
                        navigationIconContentColor = colors.onSurface
                    )
                )
                HorizontalDivider(
                    thickness = NeobrutalismMetrics.BorderWidth,
                    color = colors.border
                )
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
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .testTag("settings_scroll_container"),
                contentAlignment = Alignment.TopCenter
            ) {
                val contentWidthModifier = if (metrics.maxContentWidth != Dp.Unspecified) {
                    Modifier.widthIn(max = metrics.maxContentWidth)
                } else {
                    Modifier
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(contentWidthModifier)
                        .padding(
                            start = metrics.horizontalPadding,
                            end = metrics.horizontalPadding,
                            top = metrics.topPadding,
                            bottom = metrics.bottomPadding
                        ),
                    verticalArrangement = Arrangement.spacedBy(metrics.sectionSpacing)
                ) {
                    SettingsLayoutPolicy.sections.forEach { section ->
                        when (section) {
                            SettingsSection.APPEARANCE -> {
                                AppearanceSection(
                                    selectedThemeMode = viewState.themeMode,
                                    useHorizontalOptions = metrics.useHorizontalThemeOptions,
                                    itemSpacing = metrics.itemSpacing,
                                    onSelectThemeMode = { mode ->
                                        onIntent(SettingsIntent.SelectThemeMode(mode))
                                    }
                                )
                            }

                            SettingsSection.DATA_AND_BACKUP -> {
                                DataAndBackupSection(
                                    isBackupInProgress = viewState.isBackupInProgress,
                                    onOpenBackupDialog = {
                                        onIntent(SettingsIntent.OpenBackupDialog)
                                    }
                                )
                            }
                        }
                    }
                }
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

            if (viewState.isBackupDialogVisible) {
                BackupActionsDialog(
                    onExportClick = {
                        onIntent(SettingsIntent.DismissBackupDialog)
                        onExportBackupLauncher()
                    },
                    onImportClick = {
                        onIntent(SettingsIntent.DismissBackupDialog)
                        onImportBackupLauncher()
                    },
                    onDismiss = {
                        onIntent(SettingsIntent.DismissBackupDialog)
                    }
                )
            }

            viewState.pendingRestorePreview?.let { preview ->
                RestorePreviewDialog(
                    preview = preview,
                    onModeSelected = { mode ->
                        onIntent(SettingsIntent.SelectRestoreMode(mode))
                    },
                    onConfirm = {
                        onIntent(SettingsIntent.ConfirmRestore)
                    },
                    onDismiss = {
                        onIntent(SettingsIntent.DismissRestorePreview)
                    }
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(
    title: String,
    badgeText: String,
    badgeColor: Color,
    modifier: Modifier = Modifier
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
        NeobrutalistBadge(
            text = badgeText,
            containerColor = badgeColor,
            contentColor = colors.onAccent,
            borderWidth = NeobrutalismMetrics.BorderWidthCompact,
            shadowOffset = NeobrutalismMetrics.ShadowOffsetCompact
        )
    }
}

@Composable
private fun AppearanceSection(
    selectedThemeMode: AppThemeMode,
    useHorizontalOptions: Boolean,
    itemSpacing: Dp,
    onSelectThemeMode: (AppThemeMode) -> Unit
) {
    val colors = NeobrutalismTheme.colors

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_section_appearance"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SettingsSectionHeader(
            title = "Aparência",
            badgeText = SettingsLayoutPolicy.titleFor(selectedThemeMode),
            badgeColor = colors.accentYellow
        )

        NeobrutalistCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = colors.surface,
            borderWidth = NeobrutalismMetrics.BorderWidth,
            shadowOffset = NeobrutalismMetrics.ShadowOffset
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Tema do aplicativo",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface
                    )
                    Text(
                        text = "Alterne imediatamente entre claro, escuro ou acompanhamento automático do Android.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.subtext
                    )
                }

                if (useHorizontalOptions) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(itemSpacing)
                    ) {
                        SettingsLayoutPolicy.themeOptions.forEach { option ->
                            ThemeOptionHorizontalCard(
                                option = option,
                                selected = option.mode == selectedThemeMode,
                                onClick = { onSelectThemeMode(option.mode) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableGroup(),
                        verticalArrangement = Arrangement.spacedBy(itemSpacing)
                    ) {
                        SettingsLayoutPolicy.themeOptions.forEach { option ->
                            ThemeOptionVerticalCard(
                                option = option,
                                selected = option.mode == selectedThemeMode,
                                onClick = { onSelectThemeMode(option.mode) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeOptionVerticalCard(
    option: SettingsThemeOption,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NeobrutalismTheme.colors
    val shape = RoundedCornerShape(NeobrutalismMetrics.CornerRadiusMedium)
    val containerColor = if (selected) colors.accentYellow else colors.background
    val titleColor = if (selected) colors.onAccent else colors.onSurface
    val descriptionColor = if (selected) colors.onAccent else colors.subtext
    val shadowOffset = if (selected) NeobrutalismMetrics.ShadowOffsetCompact else 0.dp
    val borderWidth = if (selected) NeobrutalismMetrics.BorderWidth else NeobrutalismMetrics.BorderWidthCompact

    Box(
        modifier = modifier.padding(
            end = NeobrutalismMetrics.ShadowOffsetCompact,
            bottom = NeobrutalismMetrics.ShadowOffsetCompact
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .neobrutalistShadow(
                    shadowColor = colors.shadow,
                    borderColor = colors.border,
                    borderWidth = borderWidth,
                    shadowOffset = shadowOffset,
                    shape = shape
                )
                .background(containerColor, shape)
                .testTag("theme_option_${option.mode.storageValue}")
                .selectable(
                    selected = selected,
                    onClick = onClick,
                    role = Role.RadioButton
                )
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = iconForThemeMode(option.mode),
                contentDescription = null,
                tint = titleColor,
                modifier = Modifier.size(22.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = option.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = titleColor
                )
                Text(
                    text = option.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = descriptionColor
                )
            }
            RadioButton(
                selected = selected,
                onClick = null,
                colors = RadioButtonDefaults.colors(
                    selectedColor = colors.onAccent,
                    unselectedColor = colors.onSurface
                )
            )
        }
    }
}

@Composable
private fun ThemeOptionHorizontalCard(
    option: SettingsThemeOption,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NeobrutalismTheme.colors
    val shape = RoundedCornerShape(NeobrutalismMetrics.CornerRadiusMedium)
    val containerColor = if (selected) colors.accentYellow else colors.background
    val titleColor = if (selected) colors.onAccent else colors.onSurface
    val descriptionColor = if (selected) colors.onAccent else colors.subtext
    val shadowOffset = if (selected) NeobrutalismMetrics.ShadowOffsetCompact else 0.dp
    val borderWidth = if (selected) NeobrutalismMetrics.BorderWidth else NeobrutalismMetrics.BorderWidthCompact

    Box(
        modifier = modifier.padding(
            end = NeobrutalismMetrics.ShadowOffsetCompact,
            bottom = NeobrutalismMetrics.ShadowOffsetCompact
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .neobrutalistShadow(
                    shadowColor = colors.shadow,
                    borderColor = colors.border,
                    borderWidth = borderWidth,
                    shadowOffset = shadowOffset,
                    shape = shape
                )
                .background(containerColor, shape)
                .testTag("theme_option_${option.mode.storageValue}")
                .selectable(
                    selected = selected,
                    onClick = onClick,
                    role = Role.RadioButton
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = iconForThemeMode(option.mode),
                    contentDescription = null,
                    tint = titleColor,
                    modifier = Modifier.size(22.dp)
                )
                RadioButton(
                    selected = selected,
                    onClick = null,
                    colors = RadioButtonDefaults.colors(
                        selectedColor = colors.onAccent,
                        unselectedColor = colors.onSurface
                    )
                )
            }
            Text(
                text = option.title,
                style = MaterialTheme.typography.titleSmall,
                color = titleColor
            )
            Text(
                text = option.description,
                style = MaterialTheme.typography.bodySmall,
                color = descriptionColor
            )
        }
    }
}

@Composable
private fun DataAndBackupSection(
    isBackupInProgress: Boolean,
    onOpenBackupDialog: () -> Unit
) {
    val colors = NeobrutalismTheme.colors

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_section_data_backup"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SettingsSectionHeader(
            title = "Dados e Backup",
            badgeText = "Local (.db)",
            badgeColor = colors.accentBlue
        )

        NeobrutalistCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_backup_restore_item"),
            containerColor = colors.surface,
            borderWidth = NeobrutalismMetrics.BorderWidth,
            shadowOffset = NeobrutalismMetrics.ShadowOffset,
            onClick = {
                if (!isBackupInProgress) {
                    onOpenBackupDialog()
                }
            }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                NeobrutalistIconBox(
                    icon = Icons.Default.SettingsBackupRestore,
                    containerColor = colors.accentBlue,
                    boxSize = 44.dp,
                    iconSize = 24.dp,
                    shape = RoundedCornerShape(NeobrutalismMetrics.CornerRadiusMedium)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Backup e Restauração",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface
                    )
                    Text(
                        text = "Exporte ou restaure seu banco SQLite (.db) com tema, PDFs, velocidades, anotações, recentes e pastas favoritas.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.subtext
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.onSurface,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

private fun iconForThemeMode(mode: AppThemeMode): ImageVector = when (mode) {
    AppThemeMode.SYSTEM -> Icons.Default.BrightnessAuto
    AppThemeMode.LIGHT -> Icons.Default.LightMode
    AppThemeMode.DARK -> Icons.Default.DarkMode
}
