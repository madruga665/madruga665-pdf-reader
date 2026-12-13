package com.madruga665.pdfreader.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppThemeModeTest {

    @Test
    fun entries_containExactlyThreeValidModesWithSystemDefault() {
        assertEquals(
            listOf(AppThemeMode.SYSTEM, AppThemeMode.LIGHT, AppThemeMode.DARK),
            AppThemeMode.entries
        )
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.DEFAULT)
        assertEquals("system", AppThemeMode.SYSTEM.storageValue)
        assertEquals("light", AppThemeMode.LIGHT.storageValue)
        assertEquals("dark", AppThemeMode.DARK.storageValue)
    }

    @Test
    fun fromStorageValue_parsesCanonicalAndCaseInsensitiveTrimmedValues() {
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageValue("system"))
        assertEquals(AppThemeMode.LIGHT, AppThemeMode.fromStorageValue("light"))
        assertEquals(AppThemeMode.DARK, AppThemeMode.fromStorageValue("dark"))

        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageValue("  SYSTEM  "))
        assertEquals(AppThemeMode.LIGHT, AppThemeMode.fromStorageValue(" Light\n"))
        assertEquals(AppThemeMode.DARK, AppThemeMode.fromStorageValue("\tDaRk "))
    }

    @Test
    fun fromStorageValue_fallsBackSafelyToSystemWhenNullBlankOrUnknown() {
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageValue(null))
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageValue(""))
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageValue("   "))
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageValue("amoled"))
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageValue("mocha"))
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageValue("true"))
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageValue("0"))
    }

    @Test
    fun resolveDarkTheme_handlesAllSixCombinationsDeterministically() {
        // SYSTEM segue dinamicamente o estado do sistema operacional (RN-01, RN-03)
        assertFalse(AppThemeMode.SYSTEM.resolveDarkTheme(isSystemInDarkTheme = false))
        assertTrue(AppThemeMode.SYSTEM.resolveDarkTheme(isSystemInDarkTheme = true))

        // LIGHT força tema claro independentemente do sistema (RN-02)
        assertFalse(AppThemeMode.LIGHT.resolveDarkTheme(isSystemInDarkTheme = false))
        assertFalse(AppThemeMode.LIGHT.resolveDarkTheme(isSystemInDarkTheme = true))

        // DARK força tema escuro independentemente do sistema (RN-02)
        assertTrue(AppThemeMode.DARK.resolveDarkTheme(isSystemInDarkTheme = false))
        assertTrue(AppThemeMode.DARK.resolveDarkTheme(isSystemInDarkTheme = true))
    }

    @Test
    fun storageRoundTrip_preservesEveryValidMode() {
        AppThemeMode.entries.forEach { mode ->
            assertEquals(mode, AppThemeMode.fromStorageValue(mode.storageValue))
        }
    }
}
