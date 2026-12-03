package com.jacob.answerassistant.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.jacob.answerassistant.BuildConfig
import com.jacob.answerassistant.R
import com.jacob.answerassistant.ai.ProviderConfig
import com.jacob.answerassistant.ai.ProviderPresets
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.permission.PermissionStatus
import com.jacob.answerassistant.permission.PermissionTarget
import com.jacob.answerassistant.ui.ReportTabBarScrolling
import com.jacob.answerassistant.update.UpdateUiState

/** Test tags used by [SettingsScreen]; the settings screen is stateless so tests need no Hilt. */
const val SETTINGS_QUICK_MODE_TAG = "settings_quick_mode"
const val SETTINGS_THEME_SYSTEM_TAG = "settings_theme_system"
const val SETTINGS_THEME_LIGHT_TAG = "settings_theme_light"
const val SETTINGS_THEME_DARK_TAG = "settings_theme_dark"
const val SETTINGS_CUSTOM_BASE_URL_TAG = "settings_custom_base_url"
const val SETTINGS_CUSTOM_MODEL_TAG = "settings_custom_model"
const val SETTINGS_CUSTOM_SAVE_TAG = "settings_custom_save"
const val SETTINGS_CUSTOM_ERROR_TAG = "settings_custom_error"
const val SETTINGS_CLEAR_ALL_KEYS_TAG = "settings_clear_all_keys"
const val SETTINGS_CLEAR_ALL_CONFIRM_TAG = "settings_clear_all_confirm"
const val SETTINGS_CLEAR_ALL_CANCEL_TAG = "settings_clear_all_cancel"
const val SETTINGS_CLEAR_HISTORY_TAG = "settings_clear_history"
const val SETTINGS_CLEAR_HISTORY_CONFIRM_TAG = "settings_clear_history_confirm"
const val SETTINGS_CLEAR_HISTORY_CANCEL_TAG = "settings_clear_history_cancel"
const val SETTINGS_PERMISSION_OVERLAY_TAG = "settings_permission_overlay"
const val SETTINGS_PERMISSION_OVERLAY_STATUS_TAG = "settings_permission_overlay_status"
const val SETTINGS_PERMISSION_NOTIFICATIONS_TAG = "settings_permission_notifications"
const val SETTINGS_PERMISSION_NOTIFICATIONS_STATUS_TAG =
    "settings_permission_notifications_status"
const val SETTINGS_PERMISSION_BATTERY_TAG = "settings_permission_battery"
const val SETTINGS_PERMISSION_BATTERY_STATUS_TAG = "settings_permission_battery_status"
const val SETTINGS_ABOUT_LICENSES_TAG = "settings_about_licenses"
const val SETTINGS_ABOUT_DIALOG_TAG = "settings_about_dialog"
const val SETTINGS_ABOUT_DIALOG_CLOSE_TAG = "settings_about_dialog_close"
const val SETTINGS_UPDATE_ROW_TAG = "settings_update_row"
const val SETTINGS_UPDATE_STATUS_TAG = "settings_update_status"
const val SETTINGS_UPDATE_ERROR_TAG = "settings_update_error"
const val SETTINGS_UPDATE_RETRY_TAG = "settings_update_retry"
const val SETTINGS_UPDATE_DIALOG_TAG = "settings_update_dialog"
const val SETTINGS_UPDATE_DIALOG_NOTES_TAG = "settings_update_dialog_notes"
const val SETTINGS_UPDATE_DIALOG_DOWNLOAD_TAG = "settings_update_dialog_download"
const val SETTINGS_UPDATE_DIALOG_CANCEL_TAG = "settings_update_dialog_cancel"

private const val KEY_HINT_MASK = "••••"
private const val KEY_HINT_SUFFIX_LENGTH = 4

fun settingsProviderTag(providerId: String): String = "settings_provider_$providerId"

fun settingsKeyFieldTag(providerId: String): String = "settings_key_$providerId"

fun settingsSaveKeyTag(providerId: String): String = "settings_save_key_$providerId"

fun settingsClearKeyTag(providerId: String): String = "settings_clear_key_$providerId"

fun settingsTestTag(providerId: String): String = "settings_test_$providerId"

fun settingsKeyHintTag(providerId: String): String = "settings_key_hint_$providerId"

/**
 * Defense in depth: re-masks any hint the screen is handed, so a caller bug that passes a full
 * key can never render it. A well-formed hint is the mask plus at most four characters.
 */
internal fun maskedKeyHint(hint: String): String =
    if (hint.startsWith(KEY_HINT_MASK) &&
        hint.length <= KEY_HINT_MASK.length + KEY_HINT_SUFFIX_LENGTH
    ) {
        hint
    } else {
        KEY_HINT_MASK + hint.takeLast(KEY_HINT_SUFFIX_LENGTH)
    }

internal const val CUSTOM_PROVIDER_ID = "custom"

/**
 * Settings screen (R52, R55, R58): provider cards and per-provider keys, the custom provider,
 * quick mode, appearance and data management. Stateless: all state arrives as parameters, so the
 * instrumented test renders it without Hilt.
 *
 * A key is only ever shown as the masked hint from [keyHints]; the input field uses a password
 * transformation and is cleared locally after save.
 */
@Composable
fun SettingsScreen(
    providers: List<ProviderConfig> = ProviderPresets.all,
    settings: AppSettings = AppSettings(),
    testResult: TestResult = TestResult.Idle,
    keyHints: Map<String, String?> = emptyMap(),
    customError: Int? = null,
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
    appVersion: String = BuildConfig.VERSION_NAME,
    updateState: UpdateUiState = UpdateUiState.Idle,
    onCheckUpdates: (Boolean) -> Unit = {},
    onDownloadAndInstall: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // The connection result belongs to the provider whose test was started last.
    var lastTestedProvider by remember { mutableStateOf<String?>(null) }

    // Returning from a system permission page must show the new grant without a restart (I10).
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onRefreshPermissions() }

    // Hoisted so the tab bar can follow scrolling (R68).
    val scrollState = rememberScrollState()
    ReportTabBarScrolling { scrollState.isScrollInProgress }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.headlineSmall,
        )

        SectionHeader(Icons.Filled.Key, stringResource(R.string.settings_section_models))
        providers.filter { it.id != CUSTOM_PROVIDER_ID }.forEach { provider ->
            ProviderCard(
                providerId = provider.id,
                providerName = provider.name,
                modelName = provider.model,
                selected = settings.defaultProviderId == provider.id,
                keyHint = keyHints[provider.id],
                testResult = if (lastTestedProvider == provider.id) testResult else TestResult.Idle,
                onSelect = { onSelectProvider(provider.id, provider.model) },
                onSaveKey = { key -> onSaveKey(provider.id, key) },
                onClearKey = { onClearKey(provider.id) },
                onTest = { key ->
                    lastTestedProvider = provider.id
                    onTestConnection(provider.id, key)
                },
            )
        }

        CustomProviderCard(
            selected = settings.defaultProviderId == CUSTOM_PROVIDER_ID,
            baseUrl = settings.customBaseUrl,
            model = settings.customModel,
            keyHint = keyHints[CUSTOM_PROVIDER_ID],
            errorRes = customError,
            testResult = if (lastTestedProvider == CUSTOM_PROVIDER_ID) testResult else TestResult.Idle,
            onSelect = { onSelectProvider(CUSTOM_PROVIDER_ID, settings.customModel) },
            onSaveCustom = onSaveCustom,
            onSaveKey = { key -> onSaveKey(CUSTOM_PROVIDER_ID, key) },
            onClearKey = { onClearKey(CUSTOM_PROVIDER_ID) },
            onTest = { key ->
                lastTestedProvider = CUSTOM_PROVIDER_ID
                onTestConnection(CUSTOM_PROVIDER_ID, key)
            },
        )

        SectionHeader(Icons.Filled.FlashOn, stringResource(R.string.settings_section_thinking))
        QuickModeRow(enabled = settings.quickMode, onToggle = onSetQuickMode)

        SectionHeader(Icons.Filled.Palette, stringResource(R.string.settings_section_appearance))
        ThemeSelector(settings = settings, onSetTheme = onSetTheme)

        SectionHeader(Icons.Filled.Storage, stringResource(R.string.settings_section_data))
        ClearAllKeysRow(onClearAllKeys = onClearAllKeys)
        ClearHistoryRow(
            usage = historyUsage,
            isClearing = isClearingHistory,
            failed = clearHistoryFailed,
            onClearAllHistory = onClearAllHistory,
        )

        SectionHeader(
            Icons.Filled.VerifiedUser,
            stringResource(R.string.settings_section_permissions),
        )
        PermissionCheckRows(status = permissionStatus, onOpenPermission = onOpenPermission)

        SectionHeader(Icons.Filled.Security, stringResource(R.string.settings_section_privacy))
        PrivacyNotice()

        SectionHeader(Icons.Filled.Info, stringResource(R.string.settings_section_about))
        AboutRows(
            appVersion = appVersion,
            updateState = updateState,
            onCheckUpdates = onCheckUpdates,
            onDownloadAndInstall = onDownloadAndInstall,
        )

        // Reserve the floating tab bar's footprint so it cannot cover the last rows.
        Spacer(Modifier.height(Tokens.TabBarHeight + Tokens.TabBarBottomMargin))
    }
}

@Composable
private fun SectionHeader(icon: ImageVector, title: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
        )
    }
}
