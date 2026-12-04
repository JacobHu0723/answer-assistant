package com.jacob.answerassistant.overlay

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The hint bubble is a solid surface. On device it was composited at 0.8 window alpha, which let
 * the pink page underneath tint it and washed out its text (found on device, 2026-12).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DragHintWindowAlphaTest {

    @Test
    fun the_hint_window_is_composited_at_full_opacity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val window = DragHintWindow(context)

        val shown = window.show(OverlayRect(x = 0, y = 600, width = 1200, height = 1800))
        shadowOf(Looper.getMainLooper()).idle()

        assertThat(shown).isTrue()
        assertThat(window.windowAlphaForTest).isEqualTo(1f)
        window.destroy()
    }
}
