package com.jacob.answerassistant.data.settings

/**
 * Write access to the app settings.
 *
 * The overlay needs to flip 快速模式 from the panel header. It depends on this narrow interface
 * instead of the concrete store so its fakes stay two lines long.
 */
interface SettingsWriter {

    /** Persists the 快速模式 setting. */
    suspend fun setQuickMode(enabled: Boolean)
}
