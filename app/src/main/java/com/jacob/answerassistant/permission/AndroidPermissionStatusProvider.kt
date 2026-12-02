package com.jacob.answerassistant.permission

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Platform-backed [PermissionStatusProvider] (Spec §13, I10).
 *
 * Every tap opens a system page even when the permission is already granted, and a missing
 * activity falls back to the app details page instead of crashing.
 */
class AndroidPermissionStatusProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : PermissionStatusProvider {

    override fun status(): PermissionStatus = PermissionStatus(
        overlayGranted = Settings.canDrawOverlays(context),
        notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled(),
        batteryOptimizationIgnored = context.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true,
    )

    override fun openSettings(target: PermissionTarget) {
        val preferred = when (target) {
            PermissionTarget.OVERLAY -> Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                packageUri(),
            )

            PermissionTarget.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

            PermissionTarget.BATTERY -> Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                packageUri(),
            )
        }
        startResolved(preferred)
    }

    /**
     * Starts the preferred system page, or the app details page when the ROM does not resolve it.
     * The start is guarded because a manifest entry can be missing on a stripped-down build.
     */
    private fun startResolved(intent: Intent) {
        val target = if (resolves(intent)) intent else appDetailsIntent()
        runCatching {
            context.startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun resolves(intent: Intent): Boolean =
        runCatching { intent.resolveActivity(context.packageManager) != null }
            .getOrDefault(false)

    private fun appDetailsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri())

    private fun packageUri(): Uri = Uri.parse("package:${context.packageName}")
}
