package com.jacob.answerassistant.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.AnnotatedString
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jacob.answerassistant.R
import com.jacob.answerassistant.ai.ProviderPresets
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.permission.PermissionStatus
import com.jacob.answerassistant.permission.PermissionTarget
import com.jacob.answerassistant.update.UpdateInfo
import com.jacob.answerassistant.update.UpdateUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Compose behavior of the stateless settings screen (R58). */
@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setSettingsContent(
        settings: AppSettings = AppSettings(),
        testResult: TestResult = TestResult.Idle,
        keyHints: Map<String, String?> = emptyMap(),
        customError: Int? = null,
        onSaveKey: (String, String) -> Unit = { _, _ -> },
        onSaveCustom: (String, String) -> Unit = { _, _ -> },
        onTestConnection: (String, String) -> Unit = { _, _ -> },
        onSelectProvider: (String, String) -> Unit = { _, _ -> },
        onSetQuickMode: (Boolean) -> Unit = {},
        onSetTheme: (Boolean, Boolean) -> Unit = { _, _ -> },
        onClearAllKeys: () -> Unit = {},
        permissionStatus: PermissionStatus = PermissionStatus(false, false, false),
        onOpenPermission: (PermissionTarget) -> Unit = {},
        appVersion: String = "0.1.0",
        updateState: UpdateUiState = UpdateUiState.Idle,
        onCheckUpdates: (Boolean) -> Unit = {},
        onDownloadAndInstall: () -> Unit = {},
    ) {
        composeRule.setContent {
            AnswerTheme {
                SettingsScreen(
                    builtInProvider = ProviderPresets.deepSeek,
                    settings = settings,
                    testResult = testResult,
                    keyHints = keyHints,
                    customError = customError,
                    onSaveKey = onSaveKey,
                    onSaveCustom = onSaveCustom,
                    onTestConnection = onTestConnection,
                    onSelectProvider = onSelectProvider,
                    onSetQuickMode = onSetQuickMode,
                    onSetTheme = onSetTheme,
                    onClearAllKeys = onClearAllKeys,
                    permissionStatus = permissionStatus,
                    onRefreshPermissions = {},
                    onOpenPermission = onOpenPermission,
                    appVersion = appVersion,
                    updateState = updateState,
                    onCheckUpdates = onCheckUpdates,
                    onDownloadAndInstall = onDownloadAndInstall,
                )
            }
        }
    }

    @Test
    fun a_saved_key_is_shown_only_as_a_masked_hint() {
        // A full key handed to the screen simulates a caller bug; it must never reach the UI.
        setSettingsContent(keyHints = mapOf("deepseek" to "sk-secret-value"))

        // The hint sits in the text field's `decorationBox`, so `BasicTextField` merges it into
        // its own semantics node; only the unmerged tree keeps it addressable by tag.
        composeRule.onNodeWithTag(settingsKeyHintTag("deepseek"), useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("••••alue", substring = true, useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("sk-secret-value").assertDoesNotExist()
    }

    @Test
    fun test_connection_shows_progress_success_and_failure() {
        var result by mutableStateOf<TestResult>(TestResult.Idle)
        composeRule.setContent {
            AnswerTheme {
                SettingsScreen(
                    builtInProvider = ProviderPresets.deepSeek,
                    settings = AppSettings(),
                    testResult = result,
                )
            }
        }

        composeRule.onNodeWithTag(settingsTestTag("deepseek")).performScrollTo().performClick()
        composeRule.runOnIdle { result = TestResult.Testing }
        composeRule.onNodeWithText("测试中…").assertIsDisplayed()

        composeRule.runOnIdle { result = TestResult.Ok }
        composeRule.onNodeWithText("连接成功").assertIsDisplayed()

        composeRule.runOnIdle { result = TestResult.Failed(R.string.settings_test_auth_failed) }
        composeRule.onNodeWithText("认证失败，请检查 API Key").assertIsDisplayed()
    }

    @Test
    fun testing_reports_the_provider_and_the_typed_key() {
        var tested: Pair<String, String>? = null
        setSettingsContent(onTestConnection = { providerId, key -> tested = providerId to key })

        composeRule.onNodeWithTag(settingsKeyFieldTag("deepseek"))
            .performScrollTo()
            .performTextInput("sk-typed")
        composeRule.onNodeWithTag(settingsTestTag("deepseek")).performScrollTo().performClick()

        assertEquals("deepseek" to "sk-typed", tested)
    }

    @Test
    fun saving_a_key_reports_the_provider_and_clears_the_field() {
        var saved: Pair<String, String>? = null
        setSettingsContent(onSaveKey = { providerId, key -> saved = providerId to key })

        composeRule.onNodeWithTag(settingsKeyFieldTag("deepseek"))
            .performScrollTo()
            .performTextInput("sk-deepseek")
        composeRule.onNodeWithTag(settingsSaveKeyTag("deepseek")).performScrollTo().performClick()

        assertEquals("deepseek" to "sk-deepseek", saved)
        composeRule.onNodeWithTag(settingsKeyFieldTag("deepseek"))
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.EditableText,
                    AnnotatedString(""),
                ),
            )
    }

    @Test
    fun quick_mode_switch_reports_the_new_value() {
        var quickMode = false
        setSettingsContent(onSetQuickMode = { quickMode = it })

        composeRule.onNodeWithTag(SETTINGS_QUICK_MODE_TAG).performScrollTo().performClick()

        assertEquals(true, quickMode)
    }

    @Test
    fun theme_selection_reports_dark_light_and_system() {
        val selections = mutableListOf<Pair<Boolean, Boolean>>()
        setSettingsContent(onSetTheme = { follow, dark -> selections += follow to dark })

        composeRule.onNodeWithTag(SETTINGS_THEME_DARK_TAG).performScrollTo().performClick()
        composeRule.onNodeWithTag(SETTINGS_THEME_LIGHT_TAG).performScrollTo().performClick()
        composeRule.onNodeWithTag(SETTINGS_THEME_SYSTEM_TAG).performScrollTo().performClick()

        assertEquals(listOf(false to true, false to false, true to false), selections)
    }

    @Test
    fun selecting_the_custom_tile_expands_the_endpoint_fields() {
        setSettingsContent()

        composeRule.onNodeWithTag(SETTINGS_CUSTOM_BASE_URL_TAG).assertDoesNotExist()

        composeRule.onNodeWithTag(settingsProviderTag(CUSTOM_PROVIDER_ID))
            .performScrollTo()
            .performClick()

        composeRule.onNodeWithTag(SETTINGS_CUSTOM_BASE_URL_TAG).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(SETTINGS_CUSTOM_MODEL_TAG).assertIsDisplayed()
        // The custom tile replaces the built-in key row instead of stacking under it.
        composeRule.onNodeWithTag(settingsKeyFieldTag("deepseek")).assertDoesNotExist()
        composeRule.onNodeWithTag(settingsKeyFieldTag(CUSTOM_PROVIDER_ID)).assertIsDisplayed()
    }

    @Test
    fun custom_fields_commit_the_base_url_and_model_on_done() {
        var custom: Pair<String, String>? = null
        setSettingsContent(
            settings = AppSettings(defaultProviderId = CUSTOM_PROVIDER_ID),
            onSaveCustom = { baseUrl, model -> custom = baseUrl to model },
        )

        composeRule.onNodeWithTag(SETTINGS_CUSTOM_BASE_URL_TAG)
            .performScrollTo()
            .performTextInput("https://ws.example.com/v1")
        composeRule.onNodeWithTag(SETTINGS_CUSTOM_MODEL_TAG)
            .performScrollTo()
            .performTextInput("qwen4-max")
        composeRule.onNodeWithTag(SETTINGS_CUSTOM_MODEL_TAG).performImeAction()

        assertEquals("https://ws.example.com/v1" to "qwen4-max", custom)
    }

    @Test
    fun a_custom_endpoint_error_is_shown_inline() {
        setSettingsContent(
            settings = AppSettings(defaultProviderId = CUSTOM_PROVIDER_ID),
            customError = R.string.settings_custom_error_https_required,
        )

        composeRule.onNodeWithTag(SETTINGS_CUSTOM_ERROR_TAG).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun provider_tiles_report_the_selected_model() {
        val selected = mutableListOf<Pair<String, String>>()
        setSettingsContent(
            settings = AppSettings(customBaseUrl = "https://ws.example.com/v1", customModel = "qwen4-max"),
            onSelectProvider = { providerId, modelId -> selected += providerId to modelId },
        )

        composeRule.onNodeWithTag(settingsProviderTag("deepseek")).performScrollTo().performClick()
        composeRule.onNodeWithTag(settingsProviderTag(CUSTOM_PROVIDER_ID))
            .performScrollTo()
            .performClick()

        assertEquals(
            listOf("deepseek" to ProviderPresets.deepSeek.model, "custom" to "qwen4-max"),
            selected,
        )
    }

    @Test
    fun clearing_all_keys_requires_confirmation() {
        var cleared = false
        setSettingsContent(onClearAllKeys = { cleared = true })

        composeRule.onNodeWithTag(SETTINGS_CLEAR_ALL_KEYS_TAG).performScrollTo().performClick()
        composeRule.onNodeWithTag(SETTINGS_CLEAR_ALL_CONFIRM_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(SETTINGS_CLEAR_ALL_CANCEL_TAG).performClick()

        assertEquals(false, cleared)
        composeRule.onNodeWithTag(SETTINGS_CLEAR_ALL_CONFIRM_TAG).assertDoesNotExist()

        composeRule.onNodeWithTag(SETTINGS_CLEAR_ALL_KEYS_TAG).performScrollTo().performClick()
        composeRule.onNodeWithTag(SETTINGS_CLEAR_ALL_CONFIRM_TAG).performClick()

        assertEquals(true, cleared)
    }

    @Test
    fun permission_rows_show_the_status_and_open_the_matching_page() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val opened = mutableListOf<PermissionTarget>()
        setSettingsContent(
            permissionStatus = PermissionStatus(
                overlayGranted = true,
                notificationsEnabled = false,
                batteryOptimizationIgnored = true,
            ),
            onOpenPermission = { opened += it },
        )

        // The status text is merged into its clickable row, so assert it through the row node.
        composeRule.onNodeWithTag(SETTINGS_PERMISSION_OVERLAY_TAG)
            .performScrollTo()
            .assertTextContains(context.getString(R.string.settings_permission_granted))
        composeRule.onNodeWithTag(SETTINGS_PERMISSION_NOTIFICATIONS_TAG)
            .performScrollTo()
            .assertTextContains(context.getString(R.string.settings_permission_notifications_off))
        composeRule.onNodeWithTag(SETTINGS_PERMISSION_BATTERY_TAG)
            .performScrollTo()
            .assertTextContains(context.getString(R.string.settings_permission_battery_allowed))

        composeRule.onNodeWithTag(SETTINGS_PERMISSION_OVERLAY_TAG).performScrollTo().performClick()
        composeRule.onNodeWithTag(SETTINGS_PERMISSION_NOTIFICATIONS_TAG)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(SETTINGS_PERMISSION_BATTERY_TAG).performScrollTo().performClick()

        assertEquals(
            listOf(
                PermissionTarget.OVERLAY,
                PermissionTarget.NOTIFICATIONS,
                PermissionTarget.BATTERY,
            ),
            opened,
        )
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

        composeRule.onNodeWithTag(SETTINGS_ABOUT_DIALOG_CLOSE_TAG).performClick()

        composeRule.onNodeWithTag(SETTINGS_ABOUT_DIALOG_TAG).assertDoesNotExist()
    }

    @Test
    fun tapping_the_version_row_starts_a_manual_update_check() {
        var manual: Boolean? = null
        setSettingsContent(onCheckUpdates = { manual = it })

        composeRule.onNodeWithTag(SETTINGS_UPDATE_ROW_TAG).performScrollTo().performClick()

        assertEquals(true, manual)
    }

    @Test
    fun download_progress_is_shown_on_the_version_row() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        setSettingsContent(updateState = UpdateUiState.Downloading(42))

        composeRule.onNodeWithTag(SETTINGS_UPDATE_ROW_TAG)
            .performScrollTo()
            .assertTextContains(context.getString(R.string.settings_update_downloading, 42))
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

        // The handoff note lingers 900ms and then closes the dialog, so drive the clock by hand.
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle { state = UpdateUiState.Installing }
        composeRule.mainClock.advanceTimeBy(200)
        composeRule.onNodeWithText("已交给系统安装").assertIsDisplayed()

        composeRule.mainClock.advanceTimeBy(1000)
        composeRule.onNodeWithTag(SETTINGS_UPDATE_DIALOG_TAG).assertDoesNotExist()
    }

    @Test
    fun cancelling_the_update_dialog_keeps_the_release_available() {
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

        composeRule.onNodeWithTag(SETTINGS_UPDATE_DIALOG_CANCEL_TAG).performClick()

        composeRule.onNodeWithTag(SETTINGS_UPDATE_DIALOG_TAG).assertDoesNotExist()
        assertEquals(0, installs)
        composeRule.onNodeWithTag(SETTINGS_UPDATE_ROW_TAG)
            .performScrollTo()
            .assertTextContains("新版本 v0.2.0")
    }

    @Test
    fun a_failed_update_check_shows_the_message_and_retries() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var checks = 0
        setSettingsContent(
            updateState = UpdateUiState.Failed(R.string.settings_update_error_network),
            onCheckUpdates = { checks++ },
        )

        composeRule.onNodeWithTag(SETTINGS_UPDATE_ERROR_TAG)
            .performScrollTo()
            .assertTextContains(context.getString(R.string.settings_update_error_network))
        composeRule.onNodeWithTag(SETTINGS_UPDATE_RETRY_TAG).performScrollTo().performClick()

        assertEquals(1, checks)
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
}
