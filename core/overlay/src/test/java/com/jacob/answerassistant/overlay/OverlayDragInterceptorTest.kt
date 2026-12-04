package com.jacob.answerassistant.overlay

import android.view.MotionEvent
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The release velocity the dock decision needs (prototype `vx = vx * 0.7 + ((clientX - lastX) /
 * dt) * 0.3`). Fed with raw events so the value does not depend on where the window moved to.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OverlayDragInterceptorTest {

    private var endX = 0f
    private var endY = 0f
    private var endVelocity = Float.NaN
    private var drags = 0

    private fun interceptor(slopPx: Float = 8f) = OverlayDragInterceptor(
        slopPx = slopPx,
        onDrag = { _, _ -> drags++ },
        onDragEnd = { x, y, vx ->
            endX = x
            endY = y
            endVelocity = vx
        },
    )

    private fun move(target: OverlayDragInterceptor, x: Float, y: Float, at: Long) {
        val event = MotionEvent.obtain(0L, at, MotionEvent.ACTION_MOVE, x, y, 0)
        try {
            target.onTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    private fun down(target: OverlayDragInterceptor, x: Float, y: Float, at: Long = 0L) {
        val event = MotionEvent.obtain(at, at, MotionEvent.ACTION_DOWN, x, y, 0)
        try {
            target.onTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    private fun up(target: OverlayDragInterceptor, x: Float, y: Float, at: Long) {
        val event = MotionEvent.obtain(0L, at, MotionEvent.ACTION_UP, x, y, 0)
        try {
            target.onTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    private fun pointerDown(target: OverlayDragInterceptor, x: Float, y: Float, at: Long) {
        val event = MotionEvent.obtain(0L, at, MotionEvent.ACTION_POINTER_DOWN, x, y, 0)
        try {
            target.onTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    @Test
    fun a_release_reports_the_smoothed_horizontal_velocity() {
        val target = interceptor()
        down(target, 100f, 100f)
        // First move only crosses the slop and starts the drag.
        move(target, 140f, 100f, at = 16L)
        // 40px over 16ms = 2.5px/ms; the first sample is averaged in from zero.
        move(target, 180f, 100f, at = 32L)
        up(target, 180f, 100f, at = 40L)

        assertThat(endX).isEqualTo(180f)
        assertThat(endY).isEqualTo(100f)
        assertThat(endVelocity).isGreaterThan(0f)
        assertThat(endVelocity).isLessThan(2.5f)
    }

    @Test
    fun a_leftward_drag_reports_a_negative_velocity() {
        val target = interceptor()
        down(target, 400f, 100f)
        move(target, 380f, 100f, at = 16L)
        move(target, 320f, 100f, at = 32L)
        up(target, 320f, 100f, at = 40L)

        assertThat(endVelocity).isLessThan(0f)
    }

    @Test
    fun a_release_without_a_drag_reports_no_drag_end() {
        val target = interceptor()
        down(target, 100f, 100f)
        up(target, 100f, 100f, at = 16L)

        assertThat(drags).isEqualTo(0)
        assertThat(endVelocity).isNaN()
    }

    @Test
    fun a_second_finger_during_a_drag_ends_it_instead_of_freezing_the_window() {
        val target = interceptor()
        down(target, 100f, 100f)
        move(target, 140f, 100f, at = 16L)
        move(target, 180f, 100f, at = 32L)
        pointerDown(target, 400f, 500f, at = 48L)

        // The window may be hanging off an edge mid-drag; without a drag end the host never
        // settles it, so it stays outside the screen with the drag-only flag still set.
        assertThat(endVelocity).isNotNaN()
        assertThat(endX).isEqualTo(180f)
    }
}
