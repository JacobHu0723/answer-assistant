package com.jacob.answerassistant.permission

/** The three system grants the settings permission check reports (Spec §13, I10). */
data class PermissionStatus(
    val overlayGranted: Boolean,
    val notificationsEnabled: Boolean,
    val batteryOptimizationIgnored: Boolean,
)

/** A permission row in 权限检查; each maps to the system page that grants it. */
enum class PermissionTarget { OVERLAY, NOTIFICATIONS, BATTERY }

/**
 * Reads the permission state and opens the matching system page. Injected into the settings
 * ViewModel so the status mapping is JVM-tested with a fake instead of calling Android APIs from
 * the ViewModel itself.
 */
interface PermissionStatusProvider {

    fun status(): PermissionStatus

    /**
     * Opens the system page for [target]. The implementation must never throw when no activity
     * resolves: it falls back to the app details page.
     */
    fun openSettings(target: PermissionTarget)
}
