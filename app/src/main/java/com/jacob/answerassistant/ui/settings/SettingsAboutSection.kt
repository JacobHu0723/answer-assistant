package com.jacob.answerassistant.ui.settings

import androidx.annotation.StringRes
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jacob.answerassistant.R
import com.jacob.answerassistant.designsystem.component.AppDialog
import com.jacob.answerassistant.designsystem.component.ButtonTone
import com.jacob.answerassistant.designsystem.component.DialogActionButton
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.update.UpdateUiState
import kotlinx.coroutines.delay

/**
 * How long the update dialog lingers after the installer takes over, matching the prototype's
 * `setTimeout(closeUpdate, 900)` in `startDownload`.
 */
private const val UpdateDialogHandoffCloseMs = 900L

/**
 * 关于 rows (Spec §12.1, I10): the version row doubles as the manual update check, and the
 * licenses/privacy row opens a local dialog. Tails follow the prototype: `已是最新 ✓` in green
 * when up to date, a chevron otherwise.
 */
@Composable
internal fun AboutRows(
    appVersion: String,
    updateState: UpdateUiState,
    onCheckUpdates: (Boolean) -> Unit,
    onDownloadAndInstall: () -> Unit,
    onFeedback: () -> Unit = {},
) {
    var showLicenses by remember { mutableStateOf(false) }
    var dismissedVersion by remember { mutableStateOf<String?>(null) }
    // The dialog outlives the Available state so the download progress keeps rendering in it.
    var offeredVersion by remember { mutableStateOf<String?>(null) }
    var offeredNotes by remember { mutableStateOf("") }

    LaunchedEffect(updateState) {
        when (updateState) {
            is UpdateUiState.Available -> {
                if (offeredVersion != updateState.info.versionName) {
                    offeredVersion = updateState.info.versionName
                    offeredNotes = updateState.info.releaseNotes
                    dismissedVersion = null
                }
            }

            UpdateUiState.Idle,
            UpdateUiState.UpToDate,
            is UpdateUiState.Failed,
            -> {
                offeredVersion = null
                offeredNotes = ""
                dismissedVersion = null
            }

            // The dialog outlives the Available state so the download progress keeps rendering.
            UpdateUiState.Installing -> {
                delay(UpdateDialogHandoffCloseMs)
                offeredVersion = null
            }

            // Checking and Downloading keep the open dialog on screen.
            else -> Unit
        }
    }

    SettingsRow(
        icon = AnswerIcons.Info,
        title = stringResource(R.string.settings_about_version_title),
        subtitle = appVersion,
        modifier = Modifier.testTag(SETTINGS_UPDATE_ROW_TAG),
        onClick = { onCheckUpdates(true) },
    ) {
        VersionTail(updateState)
    }

    if (updateState is UpdateUiState.Failed) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(updateState.messageRes),
                color = LocalAppColors.current.red,
                fontSize = 13.sp,
                modifier = Modifier
                    .weight(1f)
                    .testTag(SETTINGS_UPDATE_ERROR_TAG),
            )
            Text(
                text = stringResource(R.string.settings_update_retry),
                color = LocalAppColors.current.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight(600),
                modifier = Modifier
                    .testTag(SETTINGS_UPDATE_RETRY_TAG)
                    .clickable(role = Role.Button) { onCheckUpdates(true) }
                    .padding(start = 12.dp),
            )
        }
    }

    SettingsRow(
        icon = AnswerIcons.Feedback,
        title = stringResource(R.string.feedback_title),
        onClick = onFeedback,
    ) {
        RowTail(text = "", icon = AnswerIcons.ChevronRight)
    }
    SettingsRow(
        icon = AnswerIcons.Lock,
        title = stringResource(R.string.settings_about_licenses),
        divider = false,
        modifier = Modifier.testTag(SETTINGS_ABOUT_LICENSES_TAG),
        onClick = { showLicenses = true },
    ) {
        RowTail(text = "", icon = AnswerIcons.ChevronRight)
    }

    if (showLicenses) {
        AppDialog(
            title = stringResource(R.string.settings_about_licenses_title),
            onDismiss = { showLicenses = false },
            modifier = Modifier.testTag(SETTINGS_ABOUT_DIALOG_TAG),
            actions = {
                DialogActionButton(
                    text = stringResource(R.string.settings_about_close),
                    onClick = { showLicenses = false },
                    modifier = Modifier.testTag(SETTINGS_ABOUT_DIALOG_CLOSE_TAG),
                )
            },
        ) {
            Column(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 16.dp)
                    .heightIn(max = 190.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(LocalAppColors.current.meshBase)
                    .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 14.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = stringResource(R.string.settings_about_author),
                    color = LocalAppColors.current.text,
                    fontSize = 14.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.settings_about_assistance),
                    color = LocalAppColors.current.text,
                    fontSize = 13.sp,
                    lineHeight = 23.sp,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Text(
                    text = stringResource(R.string.settings_about_licenses_body),
                    color = LocalAppColors.current.text,
                    fontSize = 14.sp,
                    lineHeight = 23.sp,
                )
                Text(
                    text = stringResource(R.string.settings_privacy_notice),
                    color = LocalAppColors.current.text,
                    fontSize = 14.sp,
                    lineHeight = 23.sp,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Text(
                    text = stringResource(R.string.settings_privacy_update),
                    color = LocalAppColors.current.text,
                    fontSize = 14.sp,
                    lineHeight = 23.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }

    val version = offeredVersion
    if (version != null && dismissedVersion != version) {
        UpdateDialog(
            versionName = version,
            releaseNotes = offeredNotes,
            progress = updateState,
            onDismiss = {
                dismissedVersion = version
                offeredVersion = null
            },
            // The prototype's `startDownload()` keeps the dialog open and swaps the button row for
            // the progress bar, so the version must stay offered while bytes arrive.
            onDownload = onDownloadAndInstall,
        )
    }
}

/** The version row's tail: `已是最新 ✓`, the new version, a download percentage or a failure. */
@Composable
private fun VersionTail(state: UpdateUiState) {
    when (state) {
        UpdateUiState.UpToDate ->
            RowTail(
                text = stringResource(R.string.settings_update_up_to_date),
                tone = TailTone.Ok,
                modifier = Modifier.testTag(SETTINGS_UPDATE_STATUS_TAG),
                icon = AnswerIcons.Check,
            )

        is UpdateUiState.Available ->
            RowTail(
                text = stringResource(R.string.settings_update_available, state.info.versionName),
                tone = TailTone.Ok,
                modifier = Modifier.testTag(SETTINGS_UPDATE_STATUS_TAG),
                icon = AnswerIcons.ChevronRight,
            )

        is UpdateUiState.Downloading ->
            RowTail(
                text = stringResource(R.string.settings_update_downloading, state.progress.coerceAtLeast(0)),
                modifier = Modifier.testTag(SETTINGS_UPDATE_STATUS_TAG),
            )

        UpdateUiState.Installing ->
            RowTail(
                text = stringResource(R.string.settings_update_installing),
                modifier = Modifier.testTag(SETTINGS_UPDATE_STATUS_TAG),
            )

        UpdateUiState.Idle,
        UpdateUiState.Checking,
        is UpdateUiState.Failed,
        ->
            RowTail(
                text = stringResource(
                    if (state == UpdateUiState.Checking) {
                        R.string.settings_update_checking
                    } else {
                        R.string.settings_update_check
                    },
                ),
                modifier = Modifier.testTag(SETTINGS_UPDATE_STATUS_TAG),
                icon = AnswerIcons.ChevronRight,
            )
    }
}

/**
 * The update dialog's progress line, matching the prototype's `startDownload`: the percentage
 * while bytes arrive, the completion note at 100%, and the handoff note once the installer takes
 * over. [UpdateProgressLabel.percent] is null when the text carries no number.
 */
internal data class UpdateProgressLabel(
    @StringRes val res: Int,
    val percent: Int?,
)

@VisibleForTesting
internal fun updateProgressLabel(state: UpdateUiState): UpdateProgressLabel? = when (state) {
    is UpdateUiState.Downloading -> {
        val percent = state.progress.coerceIn(0, 100)
        if (percent >= 100) {
            UpdateProgressLabel(R.string.settings_update_dialog_complete, null)
        } else {
            UpdateProgressLabel(R.string.settings_update_dialog_progress, percent)
        }
    }

    UpdateUiState.Installing ->
        UpdateProgressLabel(R.string.settings_update_dialog_handed_off, null)

    else -> null
}

/** Keep equal widths when possible, then share spare space before stacking the actions. */
@Composable
private fun UpdateDialogActions(onDismiss: () -> Unit, onDownload: () -> Unit) {
    Layout(
        content = {
            Row {
                DialogActionButton(
                    text = stringResource(R.string.settings_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.testTag(SETTINGS_UPDATE_DIALOG_CANCEL_TAG),
                )
            }
            Row {
                DialogActionButton(
                    text = stringResource(R.string.settings_update_download_install),
                    onClick = onDownload,
                    tone = ButtonTone.Primary,
                    icon = AnswerIcons.Download,
                    modifier = Modifier.testTag(SETTINGS_UPDATE_DIALOG_DOWNLOAD_TAG),
                )
            }
        },
    ) { (cancel, download), constraints ->
        val width = constraints.maxWidth
        val gap = 8.dp.roundToPx()
        val available = width - gap
        val cancelMin = cancel.maxIntrinsicWidth(constraints.maxHeight)
        val downloadMin = download.maxIntrinsicWidth(constraints.maxHeight)
        val stacked = cancelMin + downloadMin > available
        val cancelWidth = if (stacked) width else (available / 2).coerceIn(cancelMin, available - downloadMin)
        val downloadWidth = if (stacked) width else available - cancelWidth
        val first = cancel.measure(constraints.copy(minWidth = cancelWidth, maxWidth = cancelWidth))
        val second = download.measure(constraints.copy(minWidth = downloadWidth, maxWidth = downloadWidth))
        val height = if (stacked) first.height + gap + second.height else maxOf(first.height, second.height)
        layout(width, height) {
            first.placeRelative(0, 0)
            if (stacked) {
                second.placeRelative(0, first.height + gap)
            } else {
                second.placeRelative(first.width + gap, 0)
            }
        }
    }
}

/**
 * The prototype's update dialog: 发现新版本, the pink version line, the notes card, then either
 * 取消 / 下载并安装 or a scaleX progress bar while the download runs.
 */
@Composable
private fun UpdateDialog(
    versionName: String,
    releaseNotes: String,
    progress: UpdateUiState,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
) {
    val colors = LocalAppColors.current
    val emptyNotes = stringResource(R.string.settings_update_dialog_empty_notes)
    val downloading = progress as? UpdateUiState.Downloading
    val installing = progress == UpdateUiState.Installing
    val percent = downloading?.progress?.coerceIn(0, 100) ?: 0
    val barScale by animateFloatAsState(
        targetValue = percent / 100f,
        animationSpec = tween(200),
        label = "updateProgress",
    )

    AppDialog(
        title = stringResource(R.string.settings_update_dialog_title),
        onDismiss = onDismiss,
        modifier = Modifier.testTag(SETTINGS_UPDATE_DIALOG_TAG),
        actions = if (downloading == null && !installing) {
            { UpdateDialogActions(onDismiss, onDownload) }
        } else {
            null
        },
    ) {
        Text(
            text = stringResource(R.string.settings_update_dialog_version, versionName),
            color = colors.accent,
            fontSize = 14.sp,
            fontWeight = FontWeight(620),
            modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
        )
        Box(
            modifier = Modifier
                // Reserve space for the actions first. Long notes can scroll in the remaining height.
                .weight(1f, fill = false)
                .fillMaxWidth()
                .heightIn(max = 190.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.meshBase)
                .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 14.dp),
        ) {
            Text(
                text = releaseNotes.ifBlank { emptyNotes },
                color = colors.text,
                fontSize = 14.sp,
                lineHeight = 23.sp,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .testTag(SETTINGS_UPDATE_DIALOG_NOTES_TAG),
            )
        }

        if (downloading != null || installing) {
            // `.notes` carries a 16px bottom margin and `.progress-track` an 8px top margin, so
            // the bar sits 24dp under the notes card; the label then follows 14dp below it.
            Spacer(Modifier.height(24.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(colors.chip),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = if (installing) 1f else barScale
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                        }
                        .clip(RoundedCornerShape(4.dp))
                        .background(colors.accent),
                )
            }
            updateProgressLabel(progress)?.let { label ->
                Text(
                    text = label.percent?.let { stringResource(label.res, it) }
                        ?: stringResource(label.res),
                    color = colors.muted,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        // `.progress-track { margin-bottom: 14px }`, `.progress-label { margin-bottom: 12px }`.
                        .padding(top = 14.dp, bottom = 12.dp),
                )
            }
        }
    }
}
