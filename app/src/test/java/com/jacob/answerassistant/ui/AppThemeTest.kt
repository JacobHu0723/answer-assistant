package com.jacob.answerassistant.ui

import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.data.settings.AppSettings
import org.junit.Test

/** Resolves the app-wide dark flag from settings (R57). */
class AppThemeTest {

    @Test
    fun follow_system_uses_the_system_flag() {
        assertThat(
            resolveDarkTheme(
                AppSettings(followSystemTheme = true, darkTheme = false),
                systemInDarkTheme = true,
            ),
        ).isTrue()
        assertThat(
            resolveDarkTheme(
                AppSettings(followSystemTheme = true, darkTheme = true),
                systemInDarkTheme = false,
            ),
        ).isFalse()
    }

    @Test
    fun explicit_theme_ignores_the_system_flag() {
        assertThat(
            resolveDarkTheme(
                AppSettings(followSystemTheme = false, darkTheme = true),
                systemInDarkTheme = false,
            ),
        ).isTrue()
        assertThat(
            resolveDarkTheme(
                AppSettings(followSystemTheme = false, darkTheme = false),
                systemInDarkTheme = true,
            ),
        ).isFalse()
    }
}
