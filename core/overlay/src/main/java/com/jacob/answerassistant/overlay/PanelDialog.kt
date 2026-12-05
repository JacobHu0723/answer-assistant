package com.jacob.answerassistant.overlay

import android.content.Context
import android.view.MotionEvent

/**
 * Dialog host for the answer panel. A Dialog gives the WebView a DecorView, which is what
 * Chromium needs to host its floating ActionMode inside an overlay window. This subclass only
 * exposes the two ways the system tells the panel to drop its temporary window focus.
 */
internal class PanelDialog(context: Context) :
    android.app.Dialog(context, R.style.Theme_AnswerAssistant_PanelDialog) {

    var onOutsideTouch: () -> Unit = {}

    var onBack: () -> Unit = {}

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) onOutsideTouch()
        return super.dispatchTouchEvent(ev)
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        onBack()
    }
}
