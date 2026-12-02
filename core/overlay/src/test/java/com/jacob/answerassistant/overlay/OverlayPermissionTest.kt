package com.jacob.answerassistant.overlay

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Decision table for the overlay app-op watcher (I1). */
class OverlayPermissionTest {

    @Test
    fun stops_capture_only_when_the_permission_is_lost_while_capturing() {
        assertThat(shouldStopCaptureForOverlayLoss(canDrawOverlays = false, capturing = true))
            .isTrue()
    }

    @Test
    fun does_not_stop_when_the_permission_is_present() {
        assertThat(shouldStopCaptureForOverlayLoss(canDrawOverlays = true, capturing = true))
            .isFalse()
    }

    @Test
    fun does_not_stop_when_no_capture_is_running() {
        assertThat(shouldStopCaptureForOverlayLoss(canDrawOverlays = false, capturing = false))
            .isFalse()
    }
}
