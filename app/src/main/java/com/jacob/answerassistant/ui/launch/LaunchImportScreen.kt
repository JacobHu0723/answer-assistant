package com.jacob.answerassistant.ui.launch

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.jacob.answerassistant.R
import com.jacob.answerassistant.designsystem.component.AppButton
import com.jacob.answerassistant.designsystem.component.AppDialog
import com.jacob.answerassistant.designsystem.component.ButtonTone
import com.jacob.answerassistant.designsystem.component.DialogActionButton
import com.jacob.answerassistant.designsystem.component.GlassCard
import com.jacob.answerassistant.designsystem.component.PageTitle
import com.jacob.answerassistant.designsystem.component.ScreenEnter
import com.jacob.answerassistant.designsystem.component.SectionTitle
import com.jacob.answerassistant.designsystem.component.StatusDot
import com.jacob.answerassistant.designsystem.component.TabBarSpacer
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.permission.PermissionStatus

/** Test tag of the capture status card. */
const val LAUNCH_STATUS_CARD_TAG = "launch_status_card"

/** Test tag of the primary run button (start or exit depending on the capture state). */
const val LAUNCH_RUN_TAG = "launch_run"

/** Test tag of the permission strip that opens the settings tab. */
const val LAUNCH_PERMISSION_STRIP_TAG = "launch_permission_strip"

/** Test tags for the Android 15 whole-screen guidance dialog. */
const val LAUNCH_FULLSCREEN_HINT_TAG = "launch_fullscreen_hint"
const val LAUNCH_FULLSCREEN_HINT_CONFIRM_TAG = "launch_fullscreen_hint_confirm"
const val LAUNCH_FULLSCREEN_HINT_CANCEL_TAG = "launch_fullscreen_hint_cancel"

/**
 * Launch screen, ported from the prototype's `#screen-launch`: brand row, two-line hero title,
 * a live status card, the dual-state run button (start / exit), album import, a permission strip
 * that leads to the settings tab, and the capture tips card.
 *
 * A denied permission shows an inline error with a retry action. The run button never starts a
 * second capture while one is running; it stops the running one instead (spec §12.1).
 */
@Composable
fun LaunchImportScreen(
    isCapturing: Boolean = false,
    error: LaunchError? = null,
    permissionStatus: PermissionStatus = GRANTED_PERMISSIONS,
    showFullScreenHint: Boolean = false,
    onStartCapture: () -> Unit = {},
    onRetry: () -> Unit = {},
    onExit: () -> Unit = {},
    onImportAlbum: () -> Unit = {},
    onOpenPermissions: () -> Unit = {},
    onRefreshPermissions: () -> Unit = {},
    onConfirmFullScreenHint: () -> Unit = {},
    onDismissFullScreenHint: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()

    // Returning from a system permission page must show the new grant without a restart (I10).
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onRefreshPermissions() }

    if (showFullScreenHint) {
        FullScreenHintDialog(
            onConfirm = onConfirmFullScreenHint,
            onDismiss = onDismissFullScreenHint,
        )
    }

    ScreenEnter(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = Tokens.PageHorizontalPadding)
                .padding(top = 8.dp),
        ) {
            BrandRow()
            Spacer(Modifier.height(18.dp))
            PageTitle(stringResource(R.string.launch_hero_title))
            Spacer(Modifier.height(16.dp))
            StatusCard(isCapturing = isCapturing)
            Spacer(Modifier.height(16.dp))
            RunButton(isCapturing = isCapturing, onStartCapture = onStartCapture, onExit = onExit)
            Spacer(Modifier.height(10.dp))
            AppButton(
                text = stringResource(R.string.launch_import_album),
                onClick = onImportAlbum,
                modifier = Modifier.fillMaxWidth(),
                tone = ButtonTone.Secondary,
                icon = AnswerIcons.Image,
            )
            if (error != null) {
                ErrorRow(error = error, onRetry = onRetry)
            }
            Spacer(Modifier.height(14.dp))
            PermissionStrip(status = permissionStatus, onClick = onOpenPermissions)
            SectionTitle(stringResource(R.string.launch_tips_title))
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.launch_tips_body),
                    modifier = Modifier.padding(16.dp),
                    color = LocalAppColors.current.muted,
                    fontSize = 14.sp,
                    lineHeight = 23.sp,
                )
            }
            TabBarSpacer()
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Default used when a caller (or a preview/test) has no permission reader. */
internal val GRANTED_PERMISSIONS = PermissionStatus(
    overlayGranted = true,
    notificationsEnabled = true,
    batteryOptimizationIgnored = true,
)

@Composable
private fun BrandRow() {
    val colors = LocalAppColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.text),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = AnswerIcons.Scan,
                contentDescription = null,
                tint = colors.meshBase,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(R.string.app_name),
            color = colors.text,
            fontSize = 20.sp,
            fontWeight = FontWeight(700),
        )
    }
}

@Composable
private fun StatusCard(isCapturing: Boolean) {
    val colors = LocalAppColors.current
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(LAUNCH_STATUS_CARD_TAG),
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusDot(live = isCapturing)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = stringResource(
                        if (isCapturing) R.string.launch_status_title else R.string.launch_status_idle_title,
                    ),
                    color = colors.text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight(640),
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = stringResource(
                        if (isCapturing) R.string.launch_status_body else R.string.launch_status_idle_body,
                    ),
                    color = colors.muted,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
            }
        }
    }
}

/** The run button: primary 开始识屏, or secondary 退出识屏 while the capture is live. */
@Composable
private fun RunButton(
    isCapturing: Boolean,
    onStartCapture: () -> Unit,
    onExit: () -> Unit,
) {
    if (isCapturing) {
        AppButton(
            text = stringResource(R.string.launch_exit),
            onClick = onExit,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(LAUNCH_RUN_TAG),
            tone = ButtonTone.Secondary,
            icon = AnswerIcons.Close,
        )
    } else {
        AppButton(
            text = stringResource(R.string.launch_start_screen),
            onClick = onStartCapture,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(LAUNCH_RUN_TAG),
            icon = AnswerIcons.Scan,
        )
    }
}

@Composable
private fun ErrorRow(error: LaunchError, onRetry: () -> Unit) {
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = AnswerIcons.Warn,
            contentDescription = null,
            tint = colors.red,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(error.messageRes),
            modifier = Modifier.weight(1f),
            color = colors.red,
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
        )
        Text(
            text = stringResource(R.string.launch_retry),
            modifier = Modifier
                .clickable(role = Role.Button, onClick = onRetry)
                .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            color = colors.accent,
            fontSize = 13.5.sp,
            fontWeight = FontWeight(600),
        )
    }
}

@Composable
private fun PermissionStrip(status: PermissionStatus, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Tokens.CardRadius))
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(LAUNCH_PERMISSION_STRIP_TAG),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.launch_permission_label),
                color = colors.text,
                fontSize = 13.sp,
                fontWeight = FontWeight(560),
                maxLines = 1,
            )
            PermissionChip(
                label = stringResource(R.string.launch_permission_overlay),
                granted = status.overlayGranted,
            )
            PermissionChip(
                label = stringResource(R.string.launch_permission_notifications),
                granted = status.notificationsEnabled,
            )
            PermissionChip(
                label = stringResource(R.string.launch_permission_battery),
                granted = status.batteryOptimizationIgnored,
            )
            Spacer(Modifier.weight(1f))
            Icon(
                imageVector = AnswerIcons.ChevronRight,
                contentDescription = null,
                tint = colors.muted,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

@Composable
private fun PermissionChip(label: String, granted: Boolean) {
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.chip)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = if (granted) AnswerIcons.Check else AnswerIcons.Warn,
            contentDescription = null,
            tint = if (granted) colors.green else colors.orange,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = label,
            color = colors.text,
            fontSize = 12.5.sp,
            fontWeight = FontWeight(560),
            maxLines = 1,
        )
    }
}

/**
 * Android 15's whole-screen guidance, in the same dialog style as 清空历史 / 发现新版本: the
 * prototype's 318dp card, 26dp radius, 20sp title and a 46dp two-button row. The screen-sharing
 * prompt is the system's own; this only tells the user which option to pick there.
 */
@Composable
private fun FullScreenHintDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val colors = LocalAppColors.current
    AppDialog(
        title = stringResource(R.string.launch_fullscreen_hint_title),
        onDismiss = onDismiss,
        modifier = Modifier.testTag(LAUNCH_FULLSCREEN_HINT_TAG),
        actions = {
            DialogActionButton(
                text = stringResource(R.string.launch_fullscreen_hint_cancel),
                onClick = onDismiss,
                modifier = Modifier.testTag(LAUNCH_FULLSCREEN_HINT_CANCEL_TAG),
            )
            DialogActionButton(
                text = stringResource(R.string.launch_fullscreen_hint_confirm),
                onClick = onConfirm,
                modifier = Modifier.testTag(LAUNCH_FULLSCREEN_HINT_CONFIRM_TAG),
                tone = ButtonTone.Primary,
            )
        },
    ) {
        Text(
            text = stringResource(R.string.launch_fullscreen_hint_body),
            modifier = Modifier.padding(top = 8.dp),
            color = colors.muted,
            fontSize = 14.sp,
            lineHeight = 22.sp,
        )
    }
}
