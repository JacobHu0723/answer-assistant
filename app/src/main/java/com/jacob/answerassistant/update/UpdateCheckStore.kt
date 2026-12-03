package com.jacob.answerassistant.update

import android.content.Context

/** Remembers when the last update check completed, for the daily startup throttle. */
interface UpdateCheckStore {
    fun lastCheckAt(): Long?

    fun recordCheck(at: Long)
}

class SharedPreferencesUpdateCheckStore(context: Context) : UpdateCheckStore {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun lastCheckAt(): Long? =
        prefs.getLong(KEY_LAST_CHECK_AT, NOT_RECORDED).takeIf { it >= 0L }

    override fun recordCheck(at: Long) {
        prefs.edit().putLong(KEY_LAST_CHECK_AT, at).apply()
    }

    private companion object {
        const val PREFS_NAME = "updates"
        const val KEY_LAST_CHECK_AT = "last_update_check_at"
        const val NOT_RECORDED = -1L
    }
}
