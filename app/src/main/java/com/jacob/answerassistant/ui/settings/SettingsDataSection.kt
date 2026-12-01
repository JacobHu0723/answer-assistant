package com.jacob.answerassistant.ui.settings

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.R

@Composable
internal fun ClearAllKeysRow(onClearAllKeys: () -> Unit) {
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
internal fun ClearHistoryRow(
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
internal fun PrivacyNotice() {
    Text(
        text = stringResource(R.string.settings_privacy_notice),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}
