package com.jacob.answerassistant

import android.view.Window
import androidx.activity.ComponentActivity
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The bottom gesture pill must sit directly on the app's background, not on a system scrim. The
 * platform's navigation-bar contrast enforcement paints that strip white whenever the app's bar is
 * transparent, so it has to be switched off explicitly (小白条没有沉浸).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SystemBarsTest {

    private fun activity(): ComponentActivity =
        Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

    @Test
    fun the_navigation_bar_is_transparent_and_has_no_contrast_scrim() {
        val activity = activity()
        val window: Window = activity.window

        applyImmersiveNavigationBar(window)

        assertThat(window.navigationBarColor).isEqualTo(android.graphics.Color.TRANSPARENT)
        assertThat(window.isNavigationBarContrastEnforced).isFalse()
    }

    @Test
    fun the_status_bar_keeps_its_content_under_the_cutout() {
        val activity = activity()

        applyImmersiveNavigationBar(activity.window)

        assertThat(activity.window.attributes.layoutInDisplayCutoutMode)
            .isEqualTo(android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES)
    }
}
