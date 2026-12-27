package com.jacob.answerassistant.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.platform.app.InstrumentationRegistry
import com.jacob.answerassistant.R
import com.jacob.answerassistant.ai.ProviderPresets
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.update.UpdateInfo
import com.jacob.answerassistant.update.UpdateUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The dialog-bearing settings paths, run on the JVM so they are verified without a device.
 *
 * `AppDialog` used to merge its card's descendants into one semantics node (`clickable(onClick =
 * {})`), which hid the tagged notes text and swallowed the title lookup. These tests pin the
 * separate-node contract, plus the masked-key hint, which lives in `BasicTextField`'s
 * `decorationBox` and therefore only exists in the unmerged tree.
 */
@RunWith(RobolectricTestRunner::class)
// Robolectric's default 320x470dp viewport is shorter than any phone this app targets, which
// pushed the update dialog's progress label off-screen. Pin a real device size instead.
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class SettingsDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setSettingsContent(
        settings: AppSettings = AppSettings(),
        keyHints: Map<String, String?> = emptyMap(),
        appVersion: String = "0.1.0",
        updateState: UpdateUiState = UpdateUiState.Idle,
        onDownloadAndInstall: () -> Unit = {},
    ) {
        composeRule.setContent {
            AnswerTheme {
                SettingsScreen(
                    builtInProvider = ProviderPresets.deepSeek,
                    settings = settings,
                    keyHints = keyHints,
                    appVersion = appVersion,
                    updateState = updateState,
                    onDownloadAndInstall = onDownloadAndInstall,
                )
            }
        }
    }

    @Test
    fun a_saved_key_is_shown_only_as_a_masked_hint() {
        // A full key handed to the screen simulates a caller bug; it must never reach the UI.
        setSettingsContent(keyHints = mapOf("deepseek" to "sk-secret-value"))

        composeRule.onNodeWithTag(settingsKeyHintTag("deepseek"), useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("••••alue", substring = true, useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("sk-secret-value").assertDoesNotExist()
    }

    @Test
    fun about_shows_the_version_and_opens_a_local_licenses_dialog() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        setSettingsContent(appVersion = "9.9.9")

        composeRule.onNodeWithTag(SETTINGS_UPDATE_ROW_TAG)
            .performScrollTo()
            .assertTextContains("9.9.9", substring = true)
        composeRule.onNodeWithTag(SETTINGS_ABOUT_LICENSES_TAG).performScrollTo().performClick()

        composeRule.onNodeWithTag(SETTINGS_ABOUT_DIALOG_TAG).assertIsDisplayed()
        // The row and the dialog title share the same text, so scope the title to the dialog.
        composeRule.onNode(
            hasText(context.getString(R.string.settings_about_licenses_title)) and
                hasAnyAncestor(hasTestTag(SETTINGS_ABOUT_DIALOG_TAG)),
        ).assertIsDisplayed()
        composeRule.onNode(
            hasText("作者：Jacob Hu") and
                hasAnyAncestor(hasTestTag(SETTINGS_ABOUT_DIALOG_TAG)),
        ).assertIsDisplayed()
        composeRule.onNode(
            hasText("使用了 DeepSeek 和 ChatGPT 协助开发。") and
                hasAnyAncestor(hasTestTag(SETTINGS_ABOUT_DIALOG_TAG)),
        ).assertIsDisplayed()

        composeRule.onNodeWithTag(SETTINGS_ABOUT_DIALOG_CLOSE_TAG).performClick()

        composeRule.onNodeWithTag(SETTINGS_ABOUT_DIALOG_TAG).assertDoesNotExist()
    }

    @Test
    fun the_about_privacy_text_mentions_github_update_checks() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        setSettingsContent()

        composeRule.onNodeWithTag(SETTINGS_ABOUT_LICENSES_TAG).performScrollTo().performClick()

        composeRule.onNodeWithText(context.getString(R.string.settings_privacy_update))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "zh-rCN-w411dp-h914dp-xhdpi")
    fun update_actions_show_both_labels_in_full() {
        assertUpdateLabelsFit()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "zh-rCN-w320dp-h640dp-xhdpi")
    fun update_actions_show_both_labels_in_full_on_a_narrow_screen() {
        assertUpdateLabelsFit()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "zh-rCN-w320dp-h440dp-xhdpi", fontScale = 1.5f)
    fun narrow_update_dialog_keeps_both_labels_visible_with_large_text() {
        assertUpdateLabelsFit(stacked = true)
    }

    private fun assertUpdateLabelsFit(stacked: Boolean = false) {
        setSettingsContent(
            updateState = UpdateUiState.Available(
                UpdateInfo("0.2.0", "修复一些问题\n".repeat(12), "https://example.com/app.apk", 100L),
            ),
        )

        // Semantics alone contains the full label even when the final glyph is clipped.
        val labels = mapOf(
            SETTINGS_UPDATE_DIALOG_CANCEL_TAG to "取消",
            SETTINGS_UPDATE_DIALOG_DOWNLOAD_TAG to "下载并安装",
        )
        for ((tag, label) in labels) {
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule.onNodeWithTag(tag).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals(label, layout.layoutInput.text.text)
            assertEquals(label, label.length, layout.getLineEnd(0, visibleEnd = true))
            assertFalse(label, layout.isLineEllipsized(0))
            // The semantics paragraph may span the entire slot. Check the actual line bounds.
            assertTrue(label, layout.getLineLeft(0) >= 0 && layout.getLineRight(0) <= layout.size.width)
        }

        fun bounds(tag: String) = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val cancel = bounds(SETTINGS_UPDATE_DIALOG_CANCEL_TAG)
        val download = bounds(SETTINGS_UPDATE_DIALOG_DOWNLOAD_TAG)
        assertTrue(bounds(SETTINGS_UPDATE_DIALOG_NOTES_TAG).bottom < cancel.top)
        assertTrue(download.bottom < bounds(SETTINGS_UPDATE_DIALOG_TAG).bottom)
        if (stacked) {
            assertTrue(cancel.bottom < download.top)
        } else {
            assertTrue(cancel.right < download.left)
        }
    }

    @Test
    fun an_available_update_shows_its_notes_and_starts_the_download() {
        var installs = 0
        setSettingsContent(
            updateState = UpdateUiState.Available(
                UpdateInfo(
                    versionName = "0.2.0",
                    releaseNotes = "修复一些问题",
                    apkUrl = "https://github.com/JacobHu0723/answer-assistant/releases/download/v0.2.0/app.apk",
                    apkSize = 100L,
                ),
            ),
            onDownloadAndInstall = { installs++ },
        )

        composeRule.onNodeWithTag(SETTINGS_UPDATE_DIALOG_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(SETTINGS_UPDATE_DIALOG_NOTES_TAG)
            .assertTextContains("修复一些问题", substring = true)
        composeRule.onNodeWithText("版本 v0.2.0").assertIsDisplayed()

        composeRule.onNodeWithTag(SETTINGS_UPDATE_DIALOG_DOWNLOAD_TAG).performClick()

        assertEquals(1, installs)
    }

    @Test
    fun the_update_dialog_reports_the_percentage_completion_and_handoff() {
        var state by mutableStateOf<UpdateUiState>(
            UpdateUiState.Available(
                UpdateInfo(
                    versionName = "0.2.0",
                    releaseNotes = "修复一些问题",
                    apkUrl = "https://github.com/JacobHu0723/answer-assistant/releases/download/v0.2.0/app.apk",
                    apkSize = 100L,
                ),
            ),
        )
        composeRule.setContent {
            AnswerTheme {
                SettingsScreen(
                    builtInProvider = ProviderPresets.deepSeek,
                    settings = AppSettings(),
                    updateState = state,
                    onDownloadAndInstall = {},
                )
            }
        }

        composeRule.onNodeWithTag(SETTINGS_UPDATE_DIALOG_DOWNLOAD_TAG).performClick()
        composeRule.runOnIdle { state = UpdateUiState.Downloading(42) }
        composeRule.onNodeWithText("正在下载 42%").assertIsDisplayed()

        composeRule.runOnIdle { state = UpdateUiState.Downloading(100) }
        composeRule.onNodeWithText("下载完成，等待系统安装确认…").assertIsDisplayed()

        // The handoff label's text is pinned by UpdateProgressLabelTest; here the dialog must
        // close itself 900ms after the installer takes over, which is the prototype's
        // `setTimeout(closeUpdate, 900)`.
        composeRule.runOnIdle { state = UpdateUiState.Installing }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag(SETTINGS_UPDATE_DIALOG_TAG)
                .fetchSemanticsNodes()
                .isEmpty()
        }
    }
}
