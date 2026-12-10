package com.jacob.answerassistant.render

import android.graphics.Rect
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The gesture gate behind the detail page's wide-formula lock. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FormulaPanGateTest {

    private val calls = mutableListOf<Boolean>()
    private var rects: List<Rect> = listOf(Rect(0, 0, 400, 200))

    private fun gate(): FormulaPanGate =
        FormulaPanGate(touchSlop = 8, rects = { rects }, requestDisallow = { calls += it })

    private fun event(action: Int, x: Float, y: Float): MotionEvent =
        MotionEvent.obtain(0L, 0L, action, x, y, 0)

    @Test
    fun a_horizontal_drag_inside_a_rect_requests_disallow_and_releases_on_up() {
        val gate = gate()
        gate.onTouchEvent(event(MotionEvent.ACTION_DOWN, 50f, 50f))
        gate.onTouchEvent(event(MotionEvent.ACTION_MOVE, 150f, 70f))
        gate.onTouchEvent(event(MotionEvent.ACTION_UP, 150f, 70f))
        assertEquals(listOf(true, false), calls)
    }

    @Test
    fun a_vertical_drag_never_requests_disallow() {
        val gate = gate()
        gate.onTouchEvent(event(MotionEvent.ACTION_DOWN, 50f, 50f))
        gate.onTouchEvent(event(MotionEvent.ACTION_MOVE, 60f, 250f))
        gate.onTouchEvent(event(MotionEvent.ACTION_UP, 60f, 250f))
        assertEquals(emptyList<Boolean>(), calls)
    }

    @Test
    fun a_horizontal_drag_outside_every_rect_never_requests_disallow() {
        val gate = gate()
        gate.onTouchEvent(event(MotionEvent.ACTION_DOWN, 50f, 500f))
        gate.onTouchEvent(event(MotionEvent.ACTION_MOVE, 250f, 520f))
        assertEquals(emptyList<Boolean>(), calls)
    }

    @Test
    fun a_drag_below_the_slop_never_requests_disallow() {
        val gate = gate()
        gate.onTouchEvent(event(MotionEvent.ACTION_DOWN, 50f, 50f))
        gate.onTouchEvent(event(MotionEvent.ACTION_MOVE, 55f, 52f))
        assertEquals(emptyList<Boolean>(), calls)
    }

    @Test
    fun a_rect_change_mid_gesture_does_not_claim_a_vertical_drag() {
        val gate = gate()
        gate.onTouchEvent(event(MotionEvent.ACTION_DOWN, 50f, 50f))
        rects = listOf(Rect(0, 0, 400, 500))
        gate.onTouchEvent(event(MotionEvent.ACTION_MOVE, 60f, 250f))
        assertEquals(emptyList<Boolean>(), calls)
    }
}
