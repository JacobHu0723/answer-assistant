package com.jacob.answerassistant.ui.launch

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.R
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Album-import states of the stateless launch screen: direct picker action, busy state, errors. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class LaunchImportScreenAlbumTest {

    @get:Rule
    val compose = createComposeRule()

    private fun string(@StringRes id: Int): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    @Test
    fun all_three_actions_stack_at_equal_width_on_a_regular_phone() {
        compose.setContent { AnswerTheme { LaunchImportScreen() } }
        val run = compose.onNodeWithTag(LAUNCH_RUN_TAG).assertIsDisplayed().fetchSemanticsNode()
        val camera = compose.onNodeWithText(string(R.string.camera_title)).assertIsDisplayed().fetchSemanticsNode()
        val album = compose.onNodeWithTag(LAUNCH_IMPORT_TAG).assertIsDisplayed().fetchSemanticsNode()
        assertThat(run.boundsInRoot.bottom).isLessThan(camera.boundsInRoot.top)
        assertThat(camera.boundsInRoot.bottom).isLessThan(album.boundsInRoot.top)
        assertThat(camera.boundsInRoot.width).isEqualTo(run.boundsInRoot.width)
        assertThat(album.boundsInRoot.width).isEqualTo(run.boundsInRoot.width)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w280dp-h873dp-xxhdpi")
    fun narrow_screen_stacks_the_actions() {
        compose.setContent { AnswerTheme(darkTheme = true) { LaunchImportScreen() } }
        val camera = compose.onNodeWithText(string(R.string.camera_title)).assertIsDisplayed().fetchSemanticsNode()
        val album = compose.onNodeWithTag(LAUNCH_IMPORT_TAG).assertIsDisplayed().fetchSemanticsNode()
        assertThat(camera.boundsInRoot.bottom).isLessThan(album.boundsInRoot.top)
    }

    @Test
    fun album_button_opens_the_picker_flow() {
        var imports = 0
        compose.setContent {
            AnswerTheme {
                LaunchImportScreen(onImportAlbum = { imports++ })
            }
        }

        compose.onNodeWithTag(LAUNCH_IMPORT_TAG).assertIsDisplayed().performClick()

        assertThat(imports).isEqualTo(1)
    }

    @Test
    fun importing_labels_the_album_button_and_disables_both_actions() {
        compose.setContent {
            AnswerTheme {
                LaunchImportScreen(isImporting = true)
            }
        }

        compose.onNodeWithText(string(R.string.launch_importing)).assertIsDisplayed()
        compose.onNodeWithTag(LAUNCH_IMPORT_TAG).assertIsNotEnabled()
        compose.onNodeWithText(string(R.string.camera_title)).assertIsNotEnabled()
        compose.onNodeWithTag(LAUNCH_RUN_TAG).assertIsNotEnabled()
    }

    @Test
    fun launch_error_takes_priority_and_disables_its_retry_while_importing() {
        var retries = 0
        var importing by mutableStateOf(true)
        compose.setContent {
            AnswerTheme {
                LaunchImportScreen(
                    error = LaunchError.OverlayPermissionRevoked,
                    albumError = AlbumImportError.Decode,
                    isImporting = importing,
                    onRetry = { retries++ },
                )
            }
        }

        compose.onNodeWithText(string(R.string.launch_error_overlay_revoked)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.album_error_decode)).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.launch_retry)).assertIsNotEnabled()

        importing = false
        compose.waitForIdle()
        compose.onNodeWithText(string(R.string.launch_retry)).performClick()

        assertThat(retries).isEqualTo(1)
    }

    @Test
    fun decode_error_offers_reselect() {
        var action: AlbumImportAction? = null
        compose.setContent {
            AnswerTheme {
                LaunchImportScreen(
                    albumError = AlbumImportError.Decode,
                    onAlbumErrorAction = { action = it },
                )
            }
        }

        compose.onNodeWithText(string(R.string.album_error_decode)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.album_action_repick)).performClick()

        assertThat(action).isEqualTo(AlbumImportAction.Repick)
    }

    @Test
    fun configuration_error_offers_settings() {
        var action: AlbumImportAction? = null
        compose.setContent {
            AnswerTheme {
                LaunchImportScreen(
                    albumError = AlbumImportError.MissingConfig,
                    onAlbumErrorAction = { action = it },
                )
            }
        }

        compose.onNodeWithText(string(R.string.album_error_config)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.album_action_open_settings)).performClick()

        assertThat(action).isEqualTo(AlbumImportAction.OpenSettings)
    }

    @Test
    fun submit_error_offers_retry() {
        var action: AlbumImportAction? = null
        compose.setContent {
            AnswerTheme {
                LaunchImportScreen(
                    albumError = AlbumImportError.SubmitFailed,
                    onAlbumErrorAction = { action = it },
                )
            }
        }

        compose.onNodeWithText(string(R.string.album_error_submit)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.launch_retry)).performClick()

        assertThat(action).isEqualTo(AlbumImportAction.RetrySubmit)
    }
}
