package com.jacob.answerassistant.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.annotation.StringRes
import com.jacob.answerassistant.R

@Composable
internal fun ProviderCard(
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
internal fun CustomProviderCard(
    selected: Boolean,
    baseUrl: String,
    model: String,
    keyHint: String?,
    @StringRes errorRes: Int? = null,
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
        if (errorRes != null) {
            Text(
                text = stringResource(errorRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag(SETTINGS_CUSTOM_ERROR_TAG),
            )
        }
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
