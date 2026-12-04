package com.jacob.answerassistant.ui.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jacob.answerassistant.R
import com.jacob.answerassistant.designsystem.component.AppDialog
import com.jacob.answerassistant.designsystem.component.ButtonTone
import com.jacob.answerassistant.designsystem.component.DialogActionButton
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.LocalAppColors

/**
 * 清除全部 Key row at the bottom of the 模型与 Key card (prototype `.row.action`): a key chip, the
 * title with its subtitle, and a chevron tail. The confirmation is the prototype's dialog.
 */
@Composable
internal fun ClearAllKeysRow(onClearAllKeys: () -> Unit) {
    var showConfirm by remember { mutableStateOf(false) }

    SettingsRow(
        icon = AnswerIcons.Key,
        title = stringResource(R.string.settings_clear_all_keys),
        subtitle = stringResource(R.string.settings_clear_all_keys_desc),
        divider = false,
        modifier = Modifier
            .padding(top = 6.dp)
            .testTag(SETTINGS_CLEAR_ALL_KEYS_TAG),
        onClick = { showConfirm = true },
    ) {
        Icon(
            imageVector = AnswerIcons.ChevronRight,
            contentDescription = null,
            tint = LocalAppColors.current.muted,
            modifier = Modifier.size(17.dp),
        )
    }

    if (showConfirm) {
        AppDialog(
            title = stringResource(R.string.settings_clear_all_keys_title),
            onDismiss = { showConfirm = false },
            modifier = Modifier.testTag(SETTINGS_CLEAR_ALL_KEYS_DIALOG_TAG),
            actions = {
                DialogActionButton(
                    text = stringResource(R.string.settings_cancel),
                    onClick = { showConfirm = false },
                    modifier = Modifier.testTag(SETTINGS_CLEAR_ALL_CANCEL_TAG),
                )
                DialogActionButton(
                    text = stringResource(R.string.settings_clear_all_confirm),
                    onClick = {
                        showConfirm = false
                        onClearAllKeys()
                    },
                    tone = ButtonTone.Danger,
                    modifier = Modifier.testTag(SETTINGS_CLEAR_ALL_CONFIRM_TAG),
                )
            },
        ) {
            Text(
                text = stringResource(R.string.settings_clear_all_keys_message),
                color = LocalAppColors.current.muted,
                fontSize = 14.sp,
                lineHeight = 22.sp,
                modifier = Modifier.padding(top = 6.dp, bottom = 18.dp),
            )
        }
    }
}

/** The prototype's closing `.privacy-note`. */
@Composable
internal fun PrivacyNotice() {
    Text(
        text = stringResource(R.string.settings_privacy_notice),
        color = LocalAppColors.current.muted,
        fontSize = 13.sp,
        lineHeight = 21.sp,
        modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp),
    )
    Spacer(Modifier.height(8.dp))
}

/** Test tag of the clear-all confirmation dialog. */
const val SETTINGS_CLEAR_ALL_KEYS_DIALOG_TAG = "settings_clear_all_keys_dialog"
