package com.jacob.answerassistant.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.R
import com.jacob.answerassistant.data.settings.AppSettings

@Composable
internal fun QuickModeRow(enabled: Boolean, onToggle: (Boolean) -> Unit) {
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
internal fun ThemeSelector(settings: AppSettings, onSetTheme: (Boolean, Boolean) -> Unit) {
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
