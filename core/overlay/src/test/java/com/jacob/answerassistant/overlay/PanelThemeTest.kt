package com.jacob.answerassistant.overlay

import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.data.settings.AppSettings
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The panel resolves its dark flag exactly like the app: follow the system when selected,
 * otherwise the explicit light/dark choice (R57). The configuration observer recomputes this
 * with the new system flag when the system theme changes while the panel is open.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PanelThemeTest {

    @Test
    fun follow_system_uses_the_system_flag() {
        assertThat(
            resolvePanelDarkTheme(
                AppSettings(followSystemTheme = true, darkTheme = false),
                systemDark = true,
            ),
        ).isTrue()
        assertThat(
            resolvePanelDarkTheme(
                AppSettings(followSystemTheme = true, darkTheme = true),
                systemDark = false,
            ),
        ).isFalse()
    }

    @Test
    fun explicit_choice_ignores_the_system_flag() {
        assertThat(
            resolvePanelDarkTheme(
                AppSettings(followSystemTheme = false, darkTheme = true),
                systemDark = false,
            ),
        ).isTrue()
        assertThat(
            resolvePanelDarkTheme(
                AppSettings(followSystemTheme = false, darkTheme = false),
                systemDark = true,
            ),
        ).isFalse()
    }
}
