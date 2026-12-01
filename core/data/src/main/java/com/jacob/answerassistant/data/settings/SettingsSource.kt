package com.jacob.answerassistant.data.settings

import kotlinx.coroutines.flow.Flow

/**
 * Read access to the app settings.
 *
 * Consumers (such as the session layer) depend on this narrow interface so they can
 * be tested with a fake flow; [SettingsStore] is the production implementation.
 */
interface SettingsSource {

    /** Emits the current settings and every later update. */
    val settings: Flow<AppSettings>
}
