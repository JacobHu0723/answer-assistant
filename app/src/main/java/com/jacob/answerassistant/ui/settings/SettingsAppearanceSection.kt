package com.jacob.answerassistant.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.R
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.designsystem.component.AppSwitch
import com.jacob.answerassistant.designsystem.component.SegmentedControl
import com.jacob.answerassistant.designsystem.icon.AnswerIcons

/** 快速模式 row: the spark chip, a title with its subtitle, and the 50x30 switch at the end. */
@Composable
internal fun QuickModeRow(enabled: Boolean, onToggle: (Boolean) -> Unit) {
    SettingsRow(
        icon = AnswerIcons.Spark,
        title = stringResource(R.string.settings_quick_mode),
        subtitle = stringResource(
            if (enabled) R.string.settings_quick_mode_desc else R.string.settings_quick_mode_desc_thinking,
        ),
        divider = false,
        onClick = { onToggle(!enabled) },
    ) {
        AppSwitch(
            checked = enabled,
            onCheckedChange = onToggle,
            modifier = Modifier.testTag(SETTINGS_QUICK_MODE_TAG),
        )
    }
}

/** The prototype's 跟随系统 / 浅色 / 深色 segmented control. */
@Composable
internal fun ThemeSelector(settings: AppSettings, onSetTheme: (Boolean, Boolean) -> Unit) {
    val options = listOf(ThemeOption.System, ThemeOption.Light, ThemeOption.Dark)
    // stringResource is composable, so the three labels are resolved before the non-composable lambdas.
    val labels = listOf(
        stringResource(R.string.settings_theme_system),
        stringResource(R.string.settings_theme_light),
        stringResource(R.string.settings_theme_dark),
    )
    val labelByOption = options.zip(labels).toMap()
    val selected = when {
        settings.followSystemTheme -> ThemeOption.System
        settings.darkTheme -> ThemeOption.Dark
        else -> ThemeOption.Light
    }
    SegmentedControl(
        options = options,
        selected = selected,
        onSelect = { option ->
            when (option) {
                ThemeOption.System -> onSetTheme(true, settings.darkTheme)
                ThemeOption.Light -> onSetTheme(false, false)
                ThemeOption.Dark -> onSetTheme(false, true)
            }
        },
        label = { option -> labelByOption.getValue(option) },
        tagFor = { option ->
            when (option) {
                ThemeOption.System -> SETTINGS_THEME_SYSTEM_TAG
                ThemeOption.Light -> SETTINGS_THEME_LIGHT_TAG
                ThemeOption.Dark -> SETTINGS_THEME_DARK_TAG
            }
        },
        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
    )
}

/** The three appearance choices. */
internal enum class ThemeOption { System, Light, Dark }
