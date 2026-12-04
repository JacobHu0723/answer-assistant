package com.jacob.answerassistant.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.jacob.answerassistant.R
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.permission.PermissionStatus
import com.jacob.answerassistant.permission.PermissionTarget

/**
 * 权限检查 rows (Spec §13, I10). Every row opens its system page even when the permission is
 * already granted, so a user on MIUI/HyperOS/ColorOS always has a manual way in. The tail is the
 * prototype's `已授权 ✓` / `未允许 ›`.
 */
@Composable
internal fun PermissionCheckRows(
    status: PermissionStatus,
    onOpenPermission: (PermissionTarget) -> Unit,
) {
    PermissionRow(
        icon = AnswerIcons.Scan,
        title = stringResource(R.string.settings_permission_overlay),
        granted = status.overlayGranted,
        grantedText = stringResource(R.string.settings_permission_granted),
        deniedText = stringResource(R.string.settings_permission_not_granted),
        rowTag = SETTINGS_PERMISSION_OVERLAY_TAG,
        statusTag = SETTINGS_PERMISSION_OVERLAY_STATUS_TAG,
        onClick = { onOpenPermission(PermissionTarget.OVERLAY) },
    )
    PermissionRow(
        icon = AnswerIcons.Bell,
        title = stringResource(R.string.settings_permission_notifications),
        granted = status.notificationsEnabled,
        grantedText = stringResource(R.string.settings_permission_notifications_on),
        deniedText = stringResource(R.string.settings_permission_notifications_off),
        rowTag = SETTINGS_PERMISSION_NOTIFICATIONS_TAG,
        statusTag = SETTINGS_PERMISSION_NOTIFICATIONS_STATUS_TAG,
        onClick = { onOpenPermission(PermissionTarget.NOTIFICATIONS) },
    )
    PermissionRow(
        icon = AnswerIcons.Battery,
        title = stringResource(R.string.settings_permission_battery),
        granted = status.batteryOptimizationIgnored,
        grantedText = stringResource(R.string.settings_permission_battery_allowed),
        deniedText = stringResource(R.string.settings_permission_battery_limited),
        rowTag = SETTINGS_PERMISSION_BATTERY_TAG,
        statusTag = SETTINGS_PERMISSION_BATTERY_STATUS_TAG,
        divider = false,
        onClick = { onOpenPermission(PermissionTarget.BATTERY) },
    )
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    granted: Boolean,
    grantedText: String,
    deniedText: String,
    rowTag: String,
    statusTag: String,
    divider: Boolean = true,
    onClick: () -> Unit,
) {
    SettingsRow(
        icon = icon,
        title = title,
        divider = divider,
        modifier = Modifier.testTag(rowTag),
        onClick = onClick,
    ) {
        RowTail(
            text = if (granted) grantedText else deniedText,
            tone = if (granted) TailTone.Ok else TailTone.Warn,
            modifier = Modifier.testTag(statusTag),
            icon = if (granted) AnswerIcons.Check else AnswerIcons.ChevronRight,
        )
    }
}
