package com.jacob.answerassistant.overlay

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.inputmethod.InputMethodManager
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jacob.answerassistant.session.SessionState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

/**
 * Device verification for the real WindowManager windows (R34). These tests need
 * SYSTEM_ALERT_WINDOW for the test package, granted through appops on the device; without it
 * they are skipped instead of failing.
 */
@RunWith(AndroidJUnit4::class)
class OverlayWindowDeviceTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context get() = instrumentation.targetContext

    private var pill: ControlPillWindow? = null
    private var panel: AnswerPanelWindow? = null

    @Before
    fun requireOverlayPermission() {
        assumeTrue(
            "SYSTEM_ALERT_WINDOW is not granted to ${context.packageName}",
            Settings.canDrawOverlays(context),
        )
    }

    @After
    fun cleanUp() {
        onMain { pill?.remove(); panel?.remove() }
        pill = null
        panel = null
    }

    @Test
    fun pill_drag_snaps_to_left_edge_and_hides_for_capture() {
        val window = ControlPillWindow(context, onCapture = {}, onExit = {})
        pill = window
        onMain { window.show() }
        awaitLaidOut(window)
        settle()

        assertTrue(window.isAttached)
        val startX = window.contentX + window.windowWidth / 2f
        val startY = window.contentY + window.windowHeight / 2f
        val accepted = swipe(startX, startY, 10f, startY)
        settle()

        assertEquals(
            "pill should snap to the left margin; started at $startX,$startY " +
                "accepted=$accepted presses=${window.observedPresses}",
            context.dp(12f),
            window.windowX,
        )

        onMain { window.setHidden(true) }
        assertTrue(window.isHiddenForCapture)
        assertFalse(window.isTouchable)
        assertFalse(window.isViewVisible)

        onMain { window.setHidden(false) }
        assertFalse(window.isHiddenForCapture)
        assertTrue(window.isTouchable)
        assertTrue(window.isViewVisible)
    }

    @Test
    fun pill_buttons_receive_taps() {
        var captures = 0
        var exits = 0
        val window = ControlPillWindow(context, onCapture = { captures++ }, onExit = { exits++ })
        pill = window
        onMain { window.show() }
        awaitLaidOut(window)
        settle()

        val captureX = (window.contentX + context.dp(28f)).toFloat()
        val buttonY = (window.contentY + context.dp(28f)).toFloat()
        tap(captureX, buttonY)
        settle()

        val exitX = (window.contentX + context.dp(84f)).toFloat()
        tap(exitX, buttonY)
        settle()

        Log.i(TAG, "pill taps: captures=$captures exits=$exits")
        assertEquals(1, captures)
        assertEquals(1, exits)
    }

    @Test
    fun swiping_from_pill_capture_button_moves_window_without_clicking() {
        var captures = 0
        var exits = 0
        val window = ControlPillWindow(context, onCapture = { captures++ }, onExit = { exits++ })
        pill = window
        onMain { window.show() }
        awaitLaidOut(window)
        settle()

        val startX = (window.contentX + context.dp(28f)).toFloat()
        val startY = (window.contentY + context.dp(28f)).toFloat()
        val accepted = swipe(startX, startY, context.dp(56f).toFloat(), startY, steps = 1000)
        settle()

        assertTrue(accepted)
        assertEquals(
            "drag from the capture button must move the pill; started at $startX,$startY",
            context.dp(12f),
            window.windowX,
        )
        assertEquals("capture must not fire on release", 0, captures)
        assertEquals(0, exits)
    }

    @Test
    fun swiping_from_pill_exit_button_moves_window_without_clicking() {
        var captures = 0
        var exits = 0
        val window = ControlPillWindow(context, onCapture = { captures++ }, onExit = { exits++ })
        pill = window
        onMain { window.show() }
        awaitLaidOut(window)
        settle()

        val startX = (window.contentX + context.dp(84f)).toFloat()
        val startY = (window.contentY + context.dp(28f)).toFloat()
        val accepted = swipe(startX, startY, context.dp(56f).toFloat(), startY, steps = 1000)
        settle()

        assertTrue(accepted)
        assertEquals(
            "drag from the exit button must move the pill; started at $startX,$startY",
            context.dp(12f),
            window.windowX,
        )
        assertEquals("exit must not fire on release", 0, exits)
        assertEquals(0, captures)
    }

    @Test
    fun panel_matches_window_params_and_survives_hide_restore() {
        val screen = screenSize(context)
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain { window.show(PanelUiState()) }
        settle()

        assertEquals(screen.x - context.dp(24f), window.windowWidth)
        assertEquals((screen.y * 0.62f).roundToInt(), window.windowHeight)
        assertEquals(context.dp(12f), window.windowX)
        assertEquals(screen.y - window.windowHeight - context.dp(24f), window.windowY)
        assertFalse(window.isFocusableWindow)

        onMain { window.setHidden(true) }
        assertTrue(window.isHiddenForCapture)
        assertFalse(window.isTouchable)
        assertFalse(window.isViewVisible)

        onMain { window.setHidden(false) }
        assertFalse(window.isHiddenForCapture)
        assertTrue(window.isTouchable)
        assertTrue(window.isViewVisible)
    }

    @Test
    fun dragging_panel_to_bottom_minimizes_to_handle_and_tap_restores() {
        val screen = screenSize(context)
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain { window.show(PanelUiState()) }
        settle()

        val startX = window.contentX + window.windowWidth / 2f
        val startY = (window.contentY + context.dp(24f)).toFloat()
        swipe(startX, startY, startX, (screen.y - context.dp(12f)).toFloat())
        settle()

        assertTrue(window.isMinimized)
        assertEquals(context.dp(44f), window.windowWidth)
        assertEquals(context.dp(44f), window.windowHeight)

        val handleX = window.contentX + window.windowWidth / 2f
        val handleY = window.contentY + window.windowHeight / 2f
        tap(handleX, handleY)
        settle()

        assertFalse(window.isMinimized)
        assertEquals(screen.x - context.dp(24f), window.windowWidth)
        assertEquals(window.lastRestoreY, window.windowY)
    }

    @Test
    fun tapping_copy_button_fires_copy() {
        var copies = 0
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks(onCopy = { copies++ }))
        panel = window
        onMain { window.show(PanelUiState(lastAnswer = "答案", modelName = "DeepSeek")) }
        awaitLaidOut(window)
        settle()

        val x = (window.contentX + window.windowWidth - context.dp(124f)).toFloat()
        val y = (window.contentY + context.dp(36f)).toFloat()
        tap(x, y)
        settle()

        assertEquals(1, copies)
    }

    @Test
    fun swiping_from_panel_header_button_moves_window_without_clicking_it() {
        var copies = 0
        var closes = 0
        val window = AnswerPanelWindow(
            context,
            AnswerPanelWindow.Callbacks(onCopy = { copies++ }, onClose = { closes++ }),
        )
        panel = window
        onMain {
            window.show(
                PanelUiState(
                    session = SessionState.Idle,
                    lastAnswer = "答案",
                    modelName = "DeepSeek",
                ),
            )
        }
        awaitLaidOut(window)
        settle()

        // Copy icon center: 124dp from the window's right edge (row start 12dp, end 4dp,
        // three 48dp icon buttons) and 36dp from its top (12dp drag bar + half a 48dp row).
        // Drag upward: the panel is nearly screen-wide, so only a vertical drag gives the
        // window enough room to follow the finger and keep the button press alive without the
        // explicit ACTION_CANCEL.
        val startX = (window.contentX + window.windowWidth - context.dp(124f)).toFloat()
        val startY = (window.contentY + context.dp(36f)).toFloat()
        val initialY = window.windowY
        val accepted = swipe(startX, startY, startX, startY - context.dp(200f), steps = 700)
        settle()

        assertTrue(accepted)
        assertFalse("header drag must not minimize", window.isMinimized)
        assertEquals("copy must not fire on release", 0, copies)
        assertEquals(0, closes)
        assertTrue(
            "header drag must move the panel; started at $startX,$startY",
            window.windowY < initialY,
        )
    }

    @Test
    fun tapping_input_row_makes_window_focusable_for_ime() {
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain {
            window.show(
                PanelUiState(
                    session = SessionState.Idle,
                    lastAnswer = "答案",
                    modelName = "DeepSeek",
                ),
            )
        }
        awaitLaidOut(window)
        settle()

        val inputX = window.contentX + window.windowWidth / 2f
        val inputY = (window.contentY + window.windowHeight - context.dp(40f)).toFloat()
        tap(inputX, inputY)
        settle(1200)

        assertTrue(window.isFocusableWindow)
        assertTrue(
            "a focused panel must pass touches outside its bounds to the app underneath",
            window.passesOutsideTouches,
        )
        val imm = context.getSystemService(InputMethodManager::class.java)
        Log.i(TAG, "imeAcceptingText=${imm?.isAcceptingText}")
    }

    @Test
    fun blurring_input_restores_not_focusable_flags() {
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain {
            window.show(
                PanelUiState(
                    session = SessionState.Idle,
                    lastAnswer = "答案",
                    modelName = "DeepSeek",
                ),
            )
        }
        awaitLaidOut(window)
        settle()

        val inputX = window.contentX + window.windowWidth / 2f
        val inputY = (window.contentY + window.windowHeight - context.dp(40f)).toFloat()
        tap(inputX, inputY)
        settle(1200)
        assertTrue(window.isFocusableWindow)
        assertTrue(window.passesOutsideTouches)

        // Tapping the answer body leaves the input, so the panel must become non-focusable and
        // stop swallowing touches outside its bounds again.
        val bodyX = window.contentX + window.windowWidth / 2f
        val bodyY = (window.contentY + window.windowHeight / 2f).toFloat()
        tap(bodyX, bodyY)
        settle(800)

        assertFalse("input blur must restore FLAG_NOT_FOCUSABLE", window.isFocusableWindow)
        assertFalse("input blur must clear FLAG_NOT_TOUCH_MODAL", window.passesOutsideTouches)
    }

    @Test
    fun minimizing_while_input_focused_restores_not_focusable_flags() {
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain {
            window.show(
                PanelUiState(
                    session = SessionState.Idle,
                    lastAnswer = "答案",
                    modelName = "DeepSeek",
                ),
            )
        }
        awaitLaidOut(window)
        settle()

        val inputX = window.contentX + window.windowWidth / 2f
        val inputY = (window.contentY + window.windowHeight - context.dp(40f)).toFloat()
        tap(inputX, inputY)
        settle(1200)
        assertTrue(window.isFocusableWindow)

        onMain { window.minimize() }
        settle()

        assertTrue(window.isMinimized)
        assertFalse(window.isFocusableWindow)
        assertFalse(window.passesOutsideTouches)
    }

    private fun onMain(block: () -> Unit) {
        instrumentation.runOnMainSync(block)
    }

    /** Waits for the window content to be measured, so injected touches have a real target. */
    private fun awaitLaidOut(window: ControlPillWindow) =
        awaitTrue { window.isContentLaidOut }

    private fun awaitLaidOut(window: AnswerPanelWindow) =
        awaitTrue { window.isContentLaidOut }

    private fun awaitTrue(condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + LAYOUT_TIMEOUT_MS
        while (SystemClock.uptimeMillis() < deadline) {
            var ready = false
            instrumentation.runOnMainSync { ready = condition() }
            if (ready) return
            Thread.sleep(50)
        }
        throw AssertionError("window content was not laid out within ${LAYOUT_TIMEOUT_MS}ms")
    }

    private fun settle(extraMs: Long = 350) {
        instrumentation.waitForIdleSync()
        Thread.sleep(extraMs)
    }

    private fun tap(x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        inject(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0))
        inject(MotionEvent.obtain(now, now + 40, MotionEvent.ACTION_UP, x, y, 0))
    }

    /** Injects a drag; returns false when the system rejected any event. */
    private fun swipe(startX: Float, startY: Float, endX: Float, endY: Float, steps: Int = 16): Boolean {
        val now = SystemClock.uptimeMillis()
        var accepted = inject(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, startX, startY, 0))
        for (step in 1..steps) {
            val fraction = step.toFloat() / steps
            val x = startX + (endX - startX) * fraction
            val y = startY + (endY - startY) * fraction
            accepted = inject(
                MotionEvent.obtain(now, now + step * 16L, MotionEvent.ACTION_MOVE, x, y, 0),
            ) && accepted
        }
        accepted = inject(
            MotionEvent.obtain(now, now + (steps + 1) * 16L, MotionEvent.ACTION_UP, endX, endY, 0),
        ) && accepted
        return accepted
    }

    private fun inject(event: MotionEvent): Boolean = try {
        instrumentation.uiAutomation.injectInputEvent(event, true)
    } finally {
        event.recycle()
    }

    private companion object {
        const val TAG = "OverlayWindowDeviceTest"
        const val LAYOUT_TIMEOUT_MS = 5_000L
    }
}
