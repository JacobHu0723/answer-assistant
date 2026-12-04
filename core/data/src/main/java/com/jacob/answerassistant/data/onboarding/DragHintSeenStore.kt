package com.jacob.answerassistant.data.onboarding

import android.content.Context

/**
 * Remembers whether the one-shot 按住顶部拖动 hint has ever been shown to the user.
 *
 * The hint is an onboarding affordance: it belongs to the first time the user opens the answer
 * panel, and must never come back after that — not when the capture session stops, not when the
 * process dies, not after a restart. An in-memory latch cannot express "once ever", so this is
 * persisted.
 */
interface DragHintSeenStore {

    /** True once the hint has been shown at least once on this installation. */
    fun hasSeenDragHint(): Boolean

    /** Records that the hint was actually shown, so it is never offered again. */
    fun markDragHintSeen()
}

/**
 * SharedPreferences implementation. It is synchronous on purpose: the decision to show the hint
 * happens on the main thread while the panel opens, and a one-shot boolean is too small to
 * justify a suspending DataStore read there.
 */
class SharedPreferencesDragHintSeenStore(context: Context) : DragHintSeenStore {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun hasSeenDragHint(): Boolean = prefs.getBoolean(KEY_DRAG_HINT_SEEN, false)

    override fun markDragHintSeen() {
        prefs.edit().putBoolean(KEY_DRAG_HINT_SEEN, true).apply()
    }

    private companion object {
        const val PREFS_NAME = "onboarding"
        const val KEY_DRAG_HINT_SEEN = "drag_hint_seen"
    }
}
