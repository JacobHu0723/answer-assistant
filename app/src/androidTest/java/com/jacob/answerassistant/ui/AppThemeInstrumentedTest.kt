package com.jacob.answerassistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.data.settings.SettingsSource
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R57: the theme follows the settings flow and recomposes the same composition, so a theme
 * change in settings takes effect without recreating the app.
 */
@RunWith(AndroidJUnit4::class)
class AppThemeInstrumentedTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeSettingsSource(initial: AppSettings) : SettingsSource {
        override val settings = MutableStateFlow(initial)
    }

    private fun backgroundPixel(): Color =
        composeRule.onNodeWithTag(THEME_ROOT_TAG)
            .captureToImage()
            .toPixelMap()[0, 0]

    @Test
    fun changing_settings_swaps_the_theme_in_place() {
        val source = FakeSettingsSource(
            AppSettings(followSystemTheme = false, darkTheme = false),
        )
        composeRule.setContent {
            val settings by source.settings.collectAsState()
            AnswerTheme(darkTheme = resolveDarkTheme(settings, systemInDarkTheme = false)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .testTag(THEME_ROOT_TAG),
                )
            }
        }

        val light = backgroundPixel()

        composeRule.runOnIdle {
            source.settings.value = source.settings.value.copy(darkTheme = true)
        }
        composeRule.waitForIdle()

        assertNotEquals(light, backgroundPixel())
    }

    @Test
    fun follow_system_ignores_the_explicit_dark_choice() {
        val source = FakeSettingsSource(
            AppSettings(followSystemTheme = true, darkTheme = true),
        )
        composeRule.setContent {
            val settings by source.settings.collectAsState()
            AnswerTheme(darkTheme = resolveDarkTheme(settings, systemInDarkTheme = false)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .testTag(THEME_ROOT_TAG),
                )
            }
        }

        val systemLight = backgroundPixel()

        composeRule.runOnIdle {
            source.settings.value = source.settings.value.copy(followSystemTheme = false)
        }
        composeRule.waitForIdle()

        assertNotEquals(systemLight, backgroundPixel())
    }

    private companion object {
        const val THEME_ROOT_TAG = "theme_root"
    }
}
