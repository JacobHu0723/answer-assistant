package com.jacob.answerassistant.permission

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** [PermissionChecker] backed by the platform settings and runtime permission state. */
class PermissionCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
) : PermissionChecker {

    override fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    override fun hasNotificationPermission(): Boolean {
        // POST_NOTIFICATIONS only exists from API 33; below it notifications are implicit.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    override fun overlaySettingsIntent(): Intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}"),
    )
}
