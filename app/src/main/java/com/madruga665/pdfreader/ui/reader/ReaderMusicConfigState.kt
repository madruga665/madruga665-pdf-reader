package com.madruga665.pdfreader.ui.reader

import com.madruga665.pdfreader.core.music.MusicConfigDraft
import com.madruga665.pdfreader.core.music.MusicConfigError
import com.madruga665.pdfreader.core.music.MusicConfigField
import com.madruga665.pdfreader.core.music.MusicScrollMode
import com.madruga665.pdfreader.core.music.MusicScrollResult
import com.madruga665.pdfreader.core.music.PdfMusicConfig
import com.madruga665.pdfreader.core.music.ScrollGeometry
import com.madruga665.pdfreader.core.music.TapTempoState

data class ReaderMusicConfigState(
    val savedConfig: PdfMusicConfig? = null,
    val isSheetOpen: Boolean = false,
    val draft: MusicConfigDraft = MusicConfigDraft(),
    val fieldErrors: Map<MusicConfigField, MusicConfigError> = emptyMap(),
    val preview: MusicScrollResult? = null,
    val appliedResult: MusicScrollResult? = null,
    val tapTempo: TapTempoState = TapTempoState(),
    val geometry: ScrollGeometry? = null
) {
    val activeMode: MusicScrollMode
        get() = savedConfig?.activeMode ?: MusicScrollMode.MANUAL
}
