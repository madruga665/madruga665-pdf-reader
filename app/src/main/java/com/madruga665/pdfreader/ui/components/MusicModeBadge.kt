package com.madruga665.pdfreader.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

@Composable
fun MusicModeBadge(text: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    NeobrutalistBadge(
        text = text,
        modifier = modifier.testTag("music_mode_badge"),
        containerColor = scheme.secondaryContainer,
        contentColor = scheme.onSecondaryContainer,
        borderColor = scheme.outline,
        shadowColor = scheme.outline,
        leadingIcon = Icons.Filled.MusicNote
    )
}
