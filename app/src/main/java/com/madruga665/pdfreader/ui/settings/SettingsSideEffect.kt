package com.madruga665.pdfreader.ui.settings

sealed interface SettingsSideEffect {
    data class ShowToast(val message: String, val isLong: Boolean = false) : SettingsSideEffect
}
