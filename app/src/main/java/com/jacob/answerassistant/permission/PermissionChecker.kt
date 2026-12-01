package com.jacob.answerassistant.permission

import android.content.Intent

/**
 * Platform permission queries used by the launch flow. The ViewModel depends on this
 * interface so its decisions are testable without a real Activity (R40).
 */
interface PermissionChecker {

    /** Whether the app may draw overlay windows. */
    fun canDrawOverlays(): Boolean

    /** Whether notifications are permitted; always true below API 33. */
    fun hasNotificationPermission(): Boolean

    /** System settings screen where the user grants overlay permission. */
    fun overlaySettingsIntent(): Intent
}
