package com.jacob.answerassistant.ui.settings

import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.R
import com.jacob.answerassistant.ai.ProviderConfig
import com.jacob.answerassistant.ai.ProviderPresets
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.ui.ReportTabBarScrolling

/** Test tags used by [SettingsScreen]; the settings screen is stateless so tests need no Hilt. */
const val SETTINGS_QUICK_MODE_TAG = "settings_quick_mode"
const val SETTINGS_THEME_SYSTEM_TAG = "settings_theme_system"
const val SETTINGS_THEME_LIGHT_TAG = "settings_theme_light"
const val SETTINGS_THEME_DARK_TAG = "settings_theme_dark"
const val SETTINGS_CUSTOM_BASE_URL_TAG = "settings_custom_base_url"
const val SETTINGS_CUSTOM_MODEL_TAG = "settings_custom_model"
const val SETTINGS_CUSTOM_SAVE_TAG = "settings_custom_save"
const val SETTINGS_CLEAR_ALL_KEYS_TAG = "settings_clear_all_keys"
const val SETTINGS_CLEAR_ALL_CONFIRM_TAG = "settings_clear_all_confirm"
const val SETTINGS_CLEAR_ALL_CANCEL_TAG = "settings_clear_all_cancel"
const val SETTINGS_CLEAR_HISTORY_TAG = "settings_clear_history"
const val SETTINGS_CLEAR_HISTORY_CONFIRM_TAG = "settings_clear_history_confirm"
const val SETTINGS_CLEAR_HISTORY_CANCEL_TAG = "settings_clear_history_cancel"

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

private const val CUSTOM_PROVIDER_ID = "custom"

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
    modifier: Modifier = Modifier,
) {
    // The connection result belongs to the provider whose test was started last.
    var lastTestedProvider by remember { mutableStateOf<String?>(null) }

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

        SectionHeader(Icons.Filled.Security, stringResource(R.string.settings_section_privacy))
        PrivacyNotice()

        Spacer(Modifier.height(24.dp))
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

@Composable
private fun ProviderCard(
    providerId: String,
    providerName: String,
    modelName: String,
    selected: Boolean,
    keyHint: String?,
    testResult: TestResult,
    onSelect: () -> Unit,
    onSaveKey: (String) -> Unit,
    onClearKey: () -> Unit,
    onTest: (String) -> Unit,
) {
    SettingsCard(selected = selected) {
        ProviderHeader(
            providerId = providerId,
            providerName = providerName,
            modelName = modelName,
            selected = selected,
            onSelect = onSelect,
        )
        KeyEditor(
            providerId = providerId,
            keyHint = keyHint,
            onSaveKey = onSaveKey,
            onClearKey = onClearKey,
            onTest = onTest,
        )
        TestStatus(testResult)
    }
}

@Composable
private fun CustomProviderCard(
    selected: Boolean,
    baseUrl: String,
    model: String,
    keyHint: String?,
    testResult: TestResult,
    onSelect: () -> Unit,
    onSaveCustom: (String, String) -> Unit,
    onSaveKey: (String) -> Unit,
    onClearKey: () -> Unit,
    onTest: (String) -> Unit,
) {
    var baseUrlInput by remember(baseUrl) { mutableStateOf(baseUrl) }
    var modelInput by remember(model) { mutableStateOf(model) }

    SettingsCard(selected = selected) {
        ProviderHeader(
            providerId = CUSTOM_PROVIDER_ID,
            providerName = stringResource(R.string.settings_provider_custom),
            modelName = model.ifBlank { stringResource(R.string.settings_custom_desc) },
            selected = selected,
            onSelect = onSelect,
        )
        OutlinedTextField(
            value = baseUrlInput,
            onValueChange = { baseUrlInput = it },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(SETTINGS_CUSTOM_BASE_URL_TAG),
            label = { Text(stringResource(R.string.settings_custom_base_url)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        OutlinedTextField(
            value = modelInput,
            onValueChange = { modelInput = it },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(SETTINGS_CUSTOM_MODEL_TAG),
            label = { Text(stringResource(R.string.settings_custom_model)) },
            singleLine = true,
        )
        TextButton(
            onClick = { onSaveCustom(baseUrlInput.trim(), modelInput.trim()) },
            modifier = Modifier.testTag(SETTINGS_CUSTOM_SAVE_TAG),
        ) {
            Text(stringResource(R.string.settings_custom_save))
        }
        KeyEditor(
            providerId = CUSTOM_PROVIDER_ID,
            keyHint = keyHint,
            onSaveKey = onSaveKey,
            onClearKey = onClearKey,
            onTest = onTest,
        )
        TestStatus(testResult)
    }
}

@Composable
private fun SettingsCard(selected: Boolean, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = if (selected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun ProviderHeader(
    providerId: String,
    providerName: String,
    modelName: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(settingsProviderTag(providerId))
            .clickable(role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = providerName,
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = modelName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected) {
            Text(
                text = stringResource(R.string.settings_current_default),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun KeyEditor(
    providerId: String,
    keyHint: String?,
    onSaveKey: (String) -> Unit,
    onClearKey: () -> Unit,
    onTest: (String) -> Unit,
) {
    var keyInput by remember(providerId) { mutableStateOf("") }

    OutlinedTextField(
        value = keyInput,
        onValueChange = { keyInput = it },
        modifier = Modifier
            .fillMaxWidth()
            .testTag(settingsKeyFieldTag(providerId)),
        label = { Text(stringResource(R.string.settings_key_label)) },
        placeholder = { Text(stringResource(R.string.settings_key_input_hint)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )

    if (keyHint != null) {
        Text(
            text = stringResource(R.string.settings_key_saved_hint, maskedKeyHint(keyHint)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(settingsKeyHintTag(providerId)),
        )
    } else {
        Text(
            text = stringResource(R.string.settings_key_none),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TextButton(
            onClick = {
                onSaveKey(keyInput)
                keyInput = ""
            },
            enabled = keyInput.isNotBlank(),
            modifier = Modifier.testTag(settingsSaveKeyTag(providerId)),
        ) {
            Text(stringResource(R.string.settings_key_save))
        }
        TextButton(
            onClick = onClearKey,
            enabled = keyHint != null,
            modifier = Modifier.testTag(settingsClearKeyTag(providerId)),
        ) {
            Text(stringResource(R.string.settings_key_clear))
        }
        Spacer(Modifier.weight(1f))
        TextButton(
            onClick = { onTest(keyInput) },
            modifier = Modifier.testTag(settingsTestTag(providerId)),
        ) {
            Text(stringResource(R.string.settings_test_connection))
        }
    }
}

@Composable
private fun TestStatus(result: TestResult) {
    when (result) {
        TestResult.Idle -> Unit

        TestResult.Testing -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            Text(
                text = stringResource(R.string.settings_testing),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        TestResult.Ok -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.settings_test_ok),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        is TestResult.Failed -> Text(
            text = stringResource(result.messageRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun QuickModeRow(enabled: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.settings_quick_mode),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(R.string.settings_quick_mode_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = onToggle,
            modifier = Modifier.testTag(SETTINGS_QUICK_MODE_TAG),
        )
    }
}

@Composable
private fun ThemeSelector(settings: AppSettings, onSetTheme: (Boolean, Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ThemeOption(
            label = stringResource(R.string.settings_theme_system),
            selected = settings.followSystemTheme,
            tag = SETTINGS_THEME_SYSTEM_TAG,
            onClick = { onSetTheme(true, settings.darkTheme) },
        )
        ThemeOption(
            label = stringResource(R.string.settings_theme_light),
            selected = !settings.followSystemTheme && !settings.darkTheme,
            tag = SETTINGS_THEME_LIGHT_TAG,
            onClick = { onSetTheme(false, false) },
        )
        ThemeOption(
            label = stringResource(R.string.settings_theme_dark),
            selected = !settings.followSystemTheme && settings.darkTheme,
            tag = SETTINGS_THEME_DARK_TAG,
            onClick = { onSetTheme(false, true) },
        )
    }
}

@Composable
private fun ThemeOption(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ClearAllKeysRow(onClearAllKeys: () -> Unit) {
    var showConfirm by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(SETTINGS_CLEAR_ALL_KEYS_TAG)
            .clickable(role = Role.Button, onClick = { showConfirm = true })
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Delete,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(20.dp),
        )
        Column {
            Text(
                text = stringResource(R.string.settings_clear_all_keys),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
            )
            Text(
                text = stringResource(R.string.settings_clear_all_keys_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text(stringResource(R.string.settings_clear_all_keys_title)) },
            text = { Text(stringResource(R.string.settings_clear_all_keys_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirm = false
                        onClearAllKeys()
                    },
                    modifier = Modifier.testTag(SETTINGS_CLEAR_ALL_CONFIRM_TAG),
                ) {
                    Text(
                        text = stringResource(R.string.settings_clear_all_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirm = false },
                    modifier = Modifier.testTag(SETTINGS_CLEAR_ALL_CANCEL_TAG),
                ) {
                    Text(stringResource(R.string.settings_cancel))
                }
            },
        )
    }
}

/**
 * Data-management row for clearing all history: shows the record count and screenshot usage,
 * opens a destructive confirmation dialog, reports progress and failures, and does nothing when
 * no records exist. All state arrives as parameters, so it stays stateless for tests (R58).
 *
 * The row is disabled only when there is nothing at all to delete. Sessions can be gone while
 * screenshots remain after a partially failed clear; that orphan state must stay tappable so the
 * user can retry (T14 review).
 */
@Composable
private fun ClearHistoryRow(
    usage: HistoryUsage,
    isClearing: Boolean,
    failed: Boolean,
    onClearAllHistory: () -> Unit,
) {
    var showConfirm by remember { mutableStateOf(false) }
    val hasData = usage.sessionCount > 0 || usage.bytes > 0L
    val hasOrphanScreenshots = usage.sessionCount == 0 && usage.bytes > 0L
    val context = LocalContext.current
    val formattedBytes = Formatter.formatShortFileSize(context, usage.bytes)
    val usageText = when {
        usage.sessionCount > 0 -> stringResource(
            R.string.settings_clear_history_usage,
            usage.sessionCount,
            formattedBytes,
        )

        hasOrphanScreenshots -> stringResource(
            R.string.settings_clear_history_orphans,
            formattedBytes,
        )

        else -> stringResource(R.string.settings_clear_history_empty)
    }

    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(SETTINGS_CLEAR_HISTORY_TAG)
            .clickable(
                enabled = hasData && !isClearing,
                role = Role.Button,
                onClick = { showConfirm = true },
            )
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (isClearing) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Icon(
                imageVector = Icons.Filled.History,
                contentDescription = null,
                tint = if (hasData) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp),
            )
        }
        Column {
            Text(
                text = stringResource(R.string.settings_clear_history),
                style = MaterialTheme.typography.bodyLarge,
                color = if (hasData) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Text(
                text = usageText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (failed) {
        Text(
            text = stringResource(R.string.settings_clear_history_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { if (!isClearing) showConfirm = false },
            title = { Text(stringResource(R.string.settings_clear_history_title)) },
            text = {
                Text(
                    if (hasOrphanScreenshots) {
                        stringResource(R.string.settings_clear_history_message_orphans)
                    } else {
                        stringResource(
                            R.string.settings_clear_history_message,
                            usage.sessionCount,
                        )
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirm = false
                        onClearAllHistory()
                    },
                    enabled = !isClearing,
                    modifier = Modifier.testTag(SETTINGS_CLEAR_HISTORY_CONFIRM_TAG),
                ) {
                    Text(
                        text = stringResource(R.string.settings_clear_history_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirm = false },
                    enabled = !isClearing,
                    modifier = Modifier.testTag(SETTINGS_CLEAR_HISTORY_CANCEL_TAG),
                ) {
                    Text(stringResource(R.string.settings_cancel))
                }
            },
        )
    }
}

@Composable
private fun PrivacyNotice() {
    Text(
        text = stringResource(R.string.settings_privacy_notice),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}
