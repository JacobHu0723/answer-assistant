package com.jacob.answerassistant.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.R
import com.jacob.answerassistant.update.UpdateInfo
import com.jacob.answerassistant.update.UpdateUiState

/**
 * 关于 rows (Spec §12.1, I10): the app version with the update status, and a local
 * licenses/privacy dialog. The version row is the manual update check.
 */
@Composable
internal fun AboutRows(
    appVersion: String,
    updateState: UpdateUiState,
    onCheckUpdates: (Boolean) -> Unit,
    onDownloadAndInstall: () -> Unit,
) {
    var showLicenses by remember { mutableStateOf(false) }
    var dismissedVersion by remember { mutableStateOf<String?>(null) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(SETTINGS_UPDATE_ROW_TAG)
            .clickable(role = Role.Button) { onCheckUpdates(true) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = stringResource(R.string.settings_about_version, appVersion),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = updateStatusLabel(updateState),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(SETTINGS_UPDATE_STATUS_TAG),
        )
    }

    if (updateState is UpdateUiState.Failed) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(updateState.messageRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .weight(1f)
                    .testTag(SETTINGS_UPDATE_ERROR_TAG),
            )
            TextButton(
                onClick = { onCheckUpdates(true) },
                modifier = Modifier.testTag(SETTINGS_UPDATE_RETRY_TAG),
            ) {
                Text(stringResource(R.string.settings_update_retry))
            }
        }
    }

    val available = updateState as? UpdateUiState.Available
    // A dismissed dialog stays dismissed for that release, but a new check may offer it again.
    LaunchedEffect(available?.info?.versionName) {
        if (available == null) dismissedVersion = null
    }
    if (available != null && dismissedVersion != available.info.versionName) {
        UpdateDialog(
            info = available.info,
            onDismiss = { dismissedVersion = available.info.versionName },
            onDownload = {
                dismissedVersion = available.info.versionName
                onDownloadAndInstall()
            },
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(SETTINGS_ABOUT_LICENSES_TAG)
            .clickable(role = Role.Button) { showLicenses = true }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Description,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = stringResource(R.string.settings_about_licenses),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }

    if (showLicenses) {
        AlertDialog(
            onDismissRequest = { showLicenses = false },
            modifier = Modifier.testTag(SETTINGS_ABOUT_DIALOG_TAG),
            title = { Text(stringResource(R.string.settings_about_licenses_title)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = stringResource(R.string.settings_about_licenses_body),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = stringResource(R.string.settings_privacy_notice),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Text(
                        text = stringResource(R.string.settings_privacy_update),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showLicenses = false },
                    modifier = Modifier.testTag(SETTINGS_ABOUT_DIALOG_CLOSE_TAG),
                ) {
                    Text(stringResource(R.string.settings_about_close))
                }
            },
        )
    }
}

@Composable
private fun updateStatusLabel(state: UpdateUiState): String = when (state) {
    UpdateUiState.Idle,
    is UpdateUiState.Failed,
    -> stringResource(R.string.settings_update_check)

    UpdateUiState.Checking -> stringResource(R.string.settings_update_checking)

    UpdateUiState.UpToDate -> stringResource(R.string.settings_update_up_to_date)

    is UpdateUiState.Available ->
        stringResource(R.string.settings_update_available, state.info.versionName)

    is UpdateUiState.Downloading ->
        stringResource(R.string.settings_update_downloading, state.progress.coerceAtLeast(0))

    UpdateUiState.Installing -> stringResource(R.string.settings_update_installing)
}

@Composable
private fun UpdateDialog(
    info: UpdateInfo,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
) {
    val emptyNotes = stringResource(R.string.settings_update_dialog_empty_notes)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(SETTINGS_UPDATE_DIALOG_TAG),
        title = { Text(stringResource(R.string.settings_update_dialog_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(
                        R.string.settings_update_dialog_version,
                        info.versionName,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = info.releaseNotes.ifBlank { emptyNotes },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag(SETTINGS_UPDATE_DIALOG_NOTES_TAG),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDownload,
                modifier = Modifier.testTag(SETTINGS_UPDATE_DIALOG_DOWNLOAD_TAG),
            ) {
                Text(stringResource(R.string.settings_update_download_install))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(SETTINGS_UPDATE_DIALOG_CANCEL_TAG),
            ) {
                Text(stringResource(R.string.settings_cancel))
            }
        },
    )
}
