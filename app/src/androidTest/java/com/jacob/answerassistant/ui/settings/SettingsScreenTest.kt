package com.jacob.answerassistant.ui.settings

import android.text.format.Formatter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
        onSaveKey: (String, String) -> Unit = { _, _ -> },
        onClearKey: (String) -> Unit = {},
        onSaveCustom: (String, String) -> Unit = { _, _ -> },
        onTestConnection: (String, String) -> Unit = { _, _ -> },
        onSelectProvider: (String, String) -> Unit = { _, _ -> },
        onSetQuickMode: (Boolean) -> Unit = {},
        onSetTheme: (Boolean, Boolean) -> Unit = { _, _ -> },
        onClearAllKeys: () -> Unit = {},
        historyUsage: HistoryUsage = HistoryUsage(0, 0),
        isClearingHistory: Boolean = false,
        clearHistoryFailed: Boolean = false,
        onClearAllHistory: () -> Unit = {},
        permissionStatus: PermissionStatus = PermissionStatus(false, false, false),
        onRefreshPermissions: () -> Unit = {},
        onOpenPermission: (PermissionTarget) -> Unit = {},
        appVersion: String = "0.1.0",
        updateState: UpdateUiState = UpdateUiState.Idle,
        onCheckUpdates: (Boolean) -> Unit = {},
        onDownloadAndInstall: () -> Unit = {},
    ) {
        composeRule.setContent {
            AnswerTheme {
                SettingsScreen(
                    providers = ProviderPresets.all,
                    settings = settings,
                    testResult = testResult,
                    keyHints = keyHints,
                    onSaveKey = onSaveKey,
                    onClearKey = onClearKey,
                    onSaveCustom = onSaveCustom,
                    onTestConnection = onTestConnection,
                    onSelectProvider = onSelectProvider,
                    onSetQuickMode = onSetQuickMode,
                    onSetTheme = onSetTheme,
                    onClearAllKeys = onClearAllKeys,
                    historyUsage = historyUsage,
                    isClearingHistory = isClearingHistory,
                    clearHistoryFailed = clearHistoryFailed,
                    onClearAllHistory = onClearAllHistory,
                    permissionStatus = permissionStatus,
                    onRefreshPermissions = onRefreshPermissions,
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

        composeRule.onNodeWithTag(settingsKeyHintTag("deepseek"))
            .assertIsDisplayed()
        composeRule.onNodeWithText("••••alue", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("sk-secret-value").assertDoesNotExist()
    }

    @Test
    fun test_connection_shows_progress_success_and_failure() {
        var result by mutableStateOf<TestResult>(TestResult.Idle)
        composeRule.setContent {
            AnswerTheme {
                SettingsScreen(
                    providers = ProviderPresets.all,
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
    fun testing_a_provider_reports_the_provider_and_the_typed_key() {
        var tested: Pair<String, String>? = null
        setSettingsContent(onTestConnection = { providerId, key -> tested = providerId to key })

        composeRule.onNodeWithTag(settingsKeyFieldTag("zhipu"))
            .performScrollTo()
            .performTextInput("sk-typed")
        composeRule.onNodeWithTag(settingsTestTag("zhipu")).performScrollTo().performClick()

        assertEquals("zhipu" to "sk-typed", tested)
    }

    @Test
    fun saving_a_key_reports_the_provider_and_clears_the_field() {
        var saved: Pair<String, String>? = null
        setSettingsContent(onSaveKey = { providerId, key -> saved = providerId to key })

        composeRule.onNodeWithTag(settingsKeyFieldTag("bailian"))
            .performScrollTo()
            .performTextInput("sk-bailian")
        composeRule.onNodeWithTag(settingsSaveKeyTag("bailian")).performScrollTo().performClick()

        assertEquals("bailian" to "sk-bailian", saved)
        composeRule.onNodeWithTag(settingsKeyFieldTag("bailian"))
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.EditableText,
                    AnnotatedString(""),
                ),
            )
    }

    @Test
    fun clearing_a_key_reports_the_provider() {
        var cleared: String? = null
        setSettingsContent(
            keyHints = mapOf("deepseek" to "••••1234"),
            onClearKey = { cleared = it },
        )

        composeRule.onNodeWithTag(settingsClearKeyTag("deepseek")).performScrollTo().performClick()

        assertEquals("deepseek", cleared)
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
    fun custom_fields_report_the_base_url_and_model_on_save() {
        var custom: Pair<String, String>? = null
        setSettingsContent(onSaveCustom = { baseUrl, model -> custom = baseUrl to model })

        composeRule.onNodeWithTag(SETTINGS_CUSTOM_BASE_URL_TAG)
            .performScrollTo()
            .performTextInput("https://ws.example.com/v1")
        composeRule.onNodeWithTag(SETTINGS_CUSTOM_MODEL_TAG)
            .performScrollTo()
            .performTextInput("qwen4-max")
        composeRule.onNodeWithTag(SETTINGS_CUSTOM_SAVE_TAG).performScrollTo().performClick()

        assertEquals("https://ws.example.com/v1" to "qwen4-max", custom)
    }

    @Test
    fun provider_cards_report_the_selected_model() {
        var selected: Pair<String, String>? = null
        setSettingsContent(onSelectProvider = { providerId, modelId -> selected = providerId to modelId })

        composeRule.onNodeWithTag(settingsProviderTag("bailian")).performScrollTo().performClick()

        assertEquals("bailian" to ProviderPresets.bailian.model, selected)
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
    fun clear_history_row_shows_the_record_count_and_usage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        setSettingsContent(historyUsage = HistoryUsage(3, 2_400_000L))
        val usage = context.getString(
            R.string.settings_clear_history_usage,
            3,
            Formatter.formatShortFileSize(context, 2_400_000L),
        )

        composeRule.onNodeWithText(usage).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun clear_history_dialog_shows_the_count_and_confirming_clears() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var cleared = 0
        setSettingsContent(
            historyUsage = HistoryUsage(3, 2_400_000L),
            onClearAllHistory = { cleared++ },
        )

        composeRule.onNodeWithTag(SETTINGS_CLEAR_HISTORY_TAG).performScrollTo().performClick()

        composeRule.onNodeWithText(context.getString(R.string.settings_clear_history_message, 3))
            .assertIsDisplayed()
        assertEquals(0, cleared)

        composeRule.onNodeWithTag(SETTINGS_CLEAR_HISTORY_CONFIRM_TAG).performClick()

        assertEquals(1, cleared)
        composeRule.onNodeWithTag(SETTINGS_CLEAR_HISTORY_CONFIRM_TAG).assertDoesNotExist()
    }

    @Test
    fun clear_history_cancel_does_not_clear() {
        var cleared = 0
        setSettingsContent(
            historyUsage = HistoryUsage(1, 1024L),
            onClearAllHistory = { cleared++ },
        )

        composeRule.onNodeWithTag(SETTINGS_CLEAR_HISTORY_TAG).performScrollTo().performClick()
        composeRule.onNodeWithTag(SETTINGS_CLEAR_HISTORY_CANCEL_TAG).performClick()

        assertEquals(0, cleared)
        composeRule.onNodeWithTag(SETTINGS_CLEAR_HISTORY_CONFIRM_TAG).assertDoesNotExist()
    }

    @Test
    fun clear_history_with_no_records_does_not_open_the_dialog() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        setSettingsContent(historyUsage = HistoryUsage(0, 0))

        composeRule.onNodeWithText(context.getString(R.string.settings_clear_history_empty))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(SETTINGS_CLEAR_HISTORY_TAG).assertIsNotEnabled()
        composeRule.onNodeWithTag(SETTINGS_CLEAR_HISTORY_CONFIRM_TAG).assertDoesNotExist()
    }

    @Test
    fun clear_history_with_only_screenshots_stays_tappable_and_uses_the_orphan_copy() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var cleared = 0
        setSettingsContent(
            historyUsage = HistoryUsage(0, 2_400_000L),
            onClearAllHistory = { cleared++ },
        )
        val usage = context.getString(
            R.string.settings_clear_history_orphans,
            Formatter.formatShortFileSize(context, 2_400_000L),
        )

        composeRule.onNodeWithText(usage).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(SETTINGS_CLEAR_HISTORY_TAG).performScrollTo().performClick()

        composeRule.onNodeWithText(context.getString(R.string.settings_clear_history_message_orphans))
            .assertIsDisplayed()
        // The orphan case must never claim that zero records will be deleted.
        composeRule.onNodeWithText(context.getString(R.string.settings_clear_history_message, 0))
            .assertDoesNotExist()

        composeRule.onNodeWithTag(SETTINGS_CLEAR_HISTORY_CONFIRM_TAG).performClick()

        assertEquals(1, cleared)
    }

    @Test
    fun clear_history_failure_is_shown_inline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        setSettingsContent(
            historyUsage = HistoryUsage(2, 2048L),
            clearHistoryFailed = true,
        )

        composeRule.onNodeWithText(context.getString(R.string.settings_clear_history_failed))
            .performScrollTo()
            .assertIsDisplayed()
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

        // The status Text is merged into its clickable row, so assert it through the row
        // node; addressing the child tag directly fails on device without an unmerged tree.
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

        composeRule.onNodeWithText(context.getString(R.string.settings_about_version, "9.9.9"))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(SETTINGS_ABOUT_LICENSES_TAG).performScrollTo().performClick()

        composeRule.onNodeWithTag(SETTINGS_ABOUT_DIALOG_TAG).assertIsDisplayed()
        // The row and the dialog title share the same text ("开源许可与隐私"), so scope the
        // title assertion to the dialog instead of matching by text alone.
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
