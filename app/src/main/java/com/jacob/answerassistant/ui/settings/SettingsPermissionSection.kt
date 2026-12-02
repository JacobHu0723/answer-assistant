package com.jacob.answerassistant.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.R
import com.jacob.answerassistant.permission.PermissionStatus
import com.jacob.answerassistant.permission.PermissionTarget

/**
 * 权限检查 rows (Spec §13, I10). Every row opens its system page even when the permission is
 * already granted, so a user on MIUI/HyperOS/ColorOS always has a manual way in.
 */
@Composable
internal fun PermissionCheckRows(
    status: PermissionStatus,
    onOpenPermission: (PermissionTarget) -> Unit,
) {
    PermissionRow(
        icon = Icons.Filled.Layers,
        label = stringResource(R.string.settings_permission_overlay),
        statusText = stringResource(
            if (status.overlayGranted) {
                R.string.settings_permission_granted
            } else {
                R.string.settings_permission_not_granted
            },
        ),
        granted = status.overlayGranted,
        rowTag = SETTINGS_PERMISSION_OVERLAY_TAG,
        statusTag = SETTINGS_PERMISSION_OVERLAY_STATUS_TAG,
        onClick = { onOpenPermission(PermissionTarget.OVERLAY) },
    )
    PermissionRow(
        icon = Icons.Filled.Notifications,
        label = stringResource(R.string.settings_permission_notifications),
        statusText = stringResource(
            if (status.notificationsEnabled) {
                R.string.settings_permission_notifications_on
            } else {
                R.string.settings_permission_notifications_off
            },
        ),
        granted = status.notificationsEnabled,
        rowTag = SETTINGS_PERMISSION_NOTIFICATIONS_TAG,
        statusTag = SETTINGS_PERMISSION_NOTIFICATIONS_STATUS_TAG,
        onClick = { onOpenPermission(PermissionTarget.NOTIFICATIONS) },
    )
    PermissionRow(
        icon = Icons.Filled.BatteryChargingFull,
        label = stringResource(R.string.settings_permission_battery),
        statusText = stringResource(
            if (status.batteryOptimizationIgnored) {
                R.string.settings_permission_battery_allowed
            } else {
                R.string.settings_permission_battery_limited
            },
        ),
        granted = status.batteryOptimizationIgnored,
        rowTag = SETTINGS_PERMISSION_BATTERY_TAG,
        statusTag = SETTINGS_PERMISSION_BATTERY_STATUS_TAG,
        onClick = { onOpenPermission(PermissionTarget.BATTERY) },
    )
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    label: String,
    statusText: String,
    granted: Boolean,
    rowTag: String,
    statusTag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(rowTag)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (granted) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.error
            },
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodyMedium,
            color = if (granted) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.error
            },
            modifier = Modifier.testTag(statusTag),
        )
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}
