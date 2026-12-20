package com.jacob.answerassistant.overlay

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.render.FOLLOW_BUTTON_TAG
import com.jacob.answerassistant.session.SessionState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.json.JSONArray
import org.json.JSONTokener
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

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
    fun pill_slow_drag_rebounds_to_the_edge_gap_and_hides_for_capture() {
        val window = ControlPillWindow(context, onCapture = {}, onExit = {})
        pill = window
        onMain { window.show() }
        awaitLaidOut(window)
        settle()

        assertTrue(window.isAttached)
        // A slow drag left that is not thrown: it rebounds to the prototype's 14px edge gap.
        onMain {
            window.dragBy(-10_000f, 0f)
            window.endDrag(velocityX = 0f)
        }
        settle()

        assertEquals(
            "a released window must settle 14dp inside the left edge",
            context.dp(Tokens.FloatingEdgeGap.value),
            window.windowX,
        )
        assertFalse(window.isDocked)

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
    fun pill_flung_past_the_left_edge_docks_and_undock_restores_it() {
        val window = ControlPillWindow(context, onCapture = {}, onExit = {})
        pill = window
        onMain { window.show() }
        awaitLaidOut(window)
        settle()

        onMain {
            window.dragBy(-10_000f, 0f)
            window.endDrag(velocityX = -1.5f)
        }
        settle()

        assertTrue(window.isDocked)
        assertEquals(DockSide.Left, window.dockedEdge)
        assertFalse("a docked pill leaves only its edge arrow", window.isViewVisible)
        assertFalse(window.isTouchable)

        onMain { window.undock() }
        settle()

        assertFalse(window.isDocked)
        assertTrue(window.isViewVisible)
        assertTrue(window.isTouchable)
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
        val initialX = window.windowX
        val accepted = swipe(startX, startY, context.dp(56f).toFloat(), startY, steps = 1000)
        settle()

        assertTrue(accepted)
        assertTrue(
            "drag from the capture button must move the pill; started at $startX,$startY",
            window.windowX < initialX,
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
        val initialX = window.windowX
        val accepted = swipe(startX, startY, context.dp(56f).toFloat(), startY, steps = 1000)
        settle()

        assertTrue(accepted)
        assertTrue(
            "drag from the exit button must move the pill; started at $startX,$startY",
            window.windowX < initialX,
        )
        assertEquals("exit must not fire on release", 0, exits)
        assertEquals(0, captures)
    }

    @Test
    fun pill_dragged_past_the_left_edge_really_hangs_off_screen() {
        val window = ControlPillWindow(context, onCapture = {}, onExit = {})
        pill = window
        onMain { window.show() }
        awaitLaidOut(window)
        settle()

        onMain { window.dragBy(-10_000f, 0f) }
        settle()

        // The prototype lets 64dp of the window stay visible past the edge. Without
        // FLAG_LAYOUT_NO_LIMITS the WindowManager fits the frame back to x = 0 instead.
        assertEquals(-window.windowWidth + context.dp(Tokens.FloatingVisibleSliver.value), window.windowX)
        assertTrue(
            "a dragged pill must really be laid out off screen; contentX=${window.contentX}",
            window.contentX < 0,
        )
        assertTrue(window.hasNoLimitsFlag)

        // Releasing inside the screen rebounds to the 14dp gap and drops the drag-only flag.
        onMain { window.endDrag(velocityX = 0f) }
        settle()
        assertEquals(context.dp(Tokens.FloatingEdgeGap.value), window.windowX)
        assertTrue("a settled pill must be back on screen", window.contentX >= 0)
        assertFalse(window.hasNoLimitsFlag)
    }

    @Test
    fun panel_dragged_past_the_left_edge_really_hangs_off_screen() {
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain { window.show(PanelUiState()) }
        awaitLaidOut(window)
        settle()

        onMain { window.dragBy(-10_000f, 0f) }
        settle()

        assertEquals(
            -window.windowWidth + context.dp(Tokens.FloatingVisibleSliver.value),
            window.windowX,
        )
        assertTrue(
            "a dragged panel must really be laid out off screen; contentX=${window.contentX}",
            window.contentX < 0,
        )
        assertTrue(window.hasNoLimitsFlag)

        // Pull the centre back inside the screen so the release rebounds instead of docking
        // (a release past either edge always docks), and the flag must be dropped either way.
        onMain { window.dragBy(window.windowWidth / 2f, 0f) }
        onMain { window.endDragAtForTest(velocityX = 0f) }
        settle()
        assertFalse("a rebound release must not dock", window.isDocked)
        assertTrue("a settled panel must be back on screen", window.contentX >= 0)
        assertFalse(window.hasNoLimitsFlag)
    }

    @Test
    fun panel_grabbed_during_its_rebound_keeps_following_the_finger() {
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain { window.show(PanelUiState()) }
        awaitLaidOut(window)
        settle()

        // Hang off the left edge, pull the centre back inside so the release rebounds, and grab
        // again while the 220ms snap-back is still running.
        onMain { window.dragBy(-10_000f, 0f) }
        onMain { window.dragBy(window.windowWidth / 2f, 0f) }
        onMain { window.endDragAtForTest(velocityX = 0f) }
        onMain { window.dragBy(-10_000f, 0f) }
        settle()

        assertTrue(
            "a drag that starts during the rebound must win over the animation; contentX=${window.contentX}",
            window.contentX < 0,
        )
        assertTrue("the drag must keep the drag-only flag", window.hasNoLimitsFlag)
    }

    @Test
    fun pill_grabbed_during_its_rebound_keeps_following_the_finger() {
        val window = ControlPillWindow(context, onCapture = {}, onExit = {})
        pill = window
        onMain { window.show() }
        awaitLaidOut(window)
        settle()

        onMain { window.dragBy(-10_000f, 0f) }
        onMain { window.dragBy(window.windowWidth / 2f, 0f) }
        onMain { window.endDrag(velocityX = 0f) }
        onMain { window.dragBy(-10_000f, 0f) }
        settle()

        assertTrue(
            "a drag that starts during the rebound must win over the animation; contentX=${window.contentX}",
            window.contentX < 0,
        )
        assertTrue("the drag must keep the drag-only flag", window.hasNoLimitsFlag)
    }

    @Test
    fun panel_matches_window_params_and_survives_hide_restore() {
        val screen = screenSize(context)
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain { window.show(PanelUiState()) }
        settle()

        // `.panel { height: 526px }`, capped at 62% of the screen.
        val expectedHeight = OverlayGeometry.panelHeight(
            screenH = screen.y,
            fraction = 0.62f,
            referenceHeight = context.dp(Tokens.PanelReferenceHeight.value),
        )
        assertEquals(screen.x - context.dp(24f), window.windowWidth)
        assertEquals(expectedHeight, window.windowHeight)
        assertEquals(context.dp(12f), window.windowX)
        // `.panel { top: 120px }`, clamped so the window stays on screen.
        assertEquals(
            OverlayGeometry.clampY(context.dp(Tokens.PanelTopMargin.value), screen.y, expectedHeight),
            window.windowY,
        )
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
    fun flinging_the_panel_to_an_edge_docks_it_and_undock_restores_it() {
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain { window.show(PanelUiState()) }
        awaitLaidOut(window)
        settle()

        val startX = window.contentX + window.windowWidth / 2f
        val startY = (window.contentY + context.dp(24f)).toFloat()
        swipe(startX, startY, 4f, startY)
        settle()

        assertTrue("a fast throw past the left edge must dock the panel", window.isDocked)
        assertEquals(DockSide.Left, window.dockedEdge)
        assertFalse("a docked panel leaves only its edge arrow", window.isViewVisible)
        assertFalse(window.isTouchable)
        assertFalse(window.isFocusableWindow)

        onMain { window.undock() }
        settle()

        assertFalse(window.isDocked)
        assertTrue(window.isViewVisible)
        assertTrue(window.isTouchable)
        assertEquals(screenSize(context).x - context.dp(24f), window.windowWidth)
    }

    @Test
    fun a_long_press_in_the_answer_body_creates_a_native_text_selection() {
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain {
            window.show(PanelUiState(lastAnswer = "## 第 1 题\n\n答案：长按这段文字应当选中它。"))
        }
        awaitLaidOut(window)
        settle()

        val webView = awaitAnswerWebView(window)
        awaitJsContains(webView, "长按这段文字")
        val (x, y) = textPointOnScreen(webView)
        longPress(x, y)
        settle(1200)

        val selection = evalJs(webView, SELECTION_TEXT_SCRIPT)
        assertTrue("long press must leave text selected, was '$selection'", selection.isNotBlank())
    }

    @Test
    fun tapping_capture_button_fires_capture() {
        var captures = 0
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks(onCapture = { captures++ }))
        panel = window
        onMain { window.show(PanelUiState(lastAnswer = "答案")) }
        awaitLaidOut(window)
        settle()

        // Capture icon center: 12dp end padding + a 34dp exit button + an 8dp gap + half a 34dp
        // button = 71dp from the window's right edge, and 40dp from its top (10dp header padding
        // + 4dp grab + 9dp gap + half a 34dp row).
        val x = (window.contentX + window.windowWidth - context.dp(71f)).toFloat()
        val y = (window.contentY + context.dp(40f)).toFloat()
        tap(x, y)
        settle()

        assertEquals(1, captures)
    }

    @Test
    fun swiping_from_panel_header_button_moves_window_without_clicking_it() {
        var captures = 0
        var closes = 0
        val window = AnswerPanelWindow(
            context,
            AnswerPanelWindow.Callbacks(onCapture = { captures++ }, onClose = { closes++ }),
        )
        panel = window
        onMain {
            window.show(
                PanelUiState(
                    session = SessionState.Idle,
                    lastAnswer = "答案",
                ),
            )
        }
        awaitLaidOut(window)
        settle()

        // Capture icon center: 12dp end padding + a 34dp exit button + an 8dp gap + half a 34dp
        // button = 71dp from the window's right edge, and 40dp from its top.
        // Drag upward: the panel is nearly screen-wide, so only a vertical drag gives the
        // window enough room to follow the finger and keep the button press alive without the
        // explicit ACTION_CANCEL.
        val startX = (window.contentX + window.windowWidth - context.dp(71f)).toFloat()
        val startY = (window.contentY + context.dp(40f)).toFloat()
        val initialY = window.windowY
        val accepted = swipe(startX, startY, startX, startY - context.dp(200f), steps = 700)
        settle()

        assertTrue(accepted)
        assertFalse("a slow vertical drag must not dock the panel", window.isDocked)
        assertEquals("capture must not fire on release", 0, captures)
        assertEquals(0, closes)
        assertTrue(
            "header drag must move the panel; started at $startX,$startY",
            window.windowY < initialY,
        )
    }

    @Test
    fun tapping_the_mode_chip_toggles_without_moving_the_panel() {
        var toggles = 0
        val window = AnswerPanelWindow(
            context,
            AnswerPanelWindow.Callbacks(onToggleQuickMode = { toggles++ }),
        )
        panel = window
        onMain { window.show(PanelUiState(quickMode = true)) }
        awaitLaidOut(window)
        settle()

        val chip = requireNotNull(window.modeChipBoundsForTest) { "the chip must be measured" }
        val x = window.contentX + chip.center.x
        val y = window.contentY + chip.center.y
        val startX = window.windowX
        tap(x, y)
        settle()

        assertEquals("one tap must toggle once", 1, toggles)
        assertEquals("a tap on the chip must not move the panel", startX, window.windowX)
    }

    @Test
    fun dragging_from_the_mode_chip_neither_moves_nor_clicks() {
        var toggles = 0
        val window = AnswerPanelWindow(
            context,
            AnswerPanelWindow.Callbacks(onToggleQuickMode = { toggles++ }),
        )
        panel = window
        onMain { window.show(PanelUiState(quickMode = true)) }
        awaitLaidOut(window)
        settle()

        val chip = requireNotNull(window.modeChipBoundsForTest) { "the chip must be measured" }
        val x = window.contentX + chip.center.x
        val y = window.contentY + chip.center.y
        val startX = window.windowX
        swipe(x, y, x + context.dp(160f), y)
        settle()

        assertEquals("a press starting on the chip is a tap, never a drag", startX, window.windowX)
        assertEquals("a moved press must not click the chip", 0, toggles)
    }

    @Test
    fun tapping_the_mode_chip_blurs_the_composer() {
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain { window.show(PanelUiState()) }
        awaitLaidOut(window)
        settle()

        val inputX = window.contentX + window.windowWidth / 2f
        val inputY = (window.contentY + window.windowHeight - context.dp(40f)).toFloat()
        tap(inputX, inputY)
        settle(1200)
        assertTrue(window.isComposerFocused)

        val chip = requireNotNull(window.modeChipBoundsForTest) { "the chip must be measured" }
        tap(window.contentX + chip.center.x, window.contentY + chip.center.y)
        settle()

        assertFalse("the chip is a header button; it must release the composer", window.isComposerFocused)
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
    fun pressing_the_answer_body_makes_the_panel_focusable() {
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain { window.show(PanelUiState(lastAnswer = "答案正文")) }
        awaitLaidOut(window)
        settle()
        assertFalse(window.isFocusableWindow)

        val bodyX = window.contentX + window.windowWidth / 2f
        val bodyY = window.contentY + window.windowHeight * 0.45f
        tap(bodyX, bodyY)
        settle(250)

        assertTrue("pressing the answer body must focus the window", window.isFocusableWindow)
        assertTrue(window.passesOutsideTouches)
        assertTrue("a focused panel must watch outside touches", window.watchesOutsideTouches)
        assertEquals(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED,
            window.windowSoftInputMode,
        )
    }

    @Test
    fun pressing_the_error_body_does_not_make_the_panel_focusable() {
        // Only an answer that can be selected earns the temporary window focus; the error card's
        // buttons must not take it away from the app underneath.
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain { window.show(PanelUiState(localError = "截图失败")) }
        awaitLaidOut(window)
        settle()

        tap(window.contentX + window.windowWidth / 2f, window.contentY + window.windowHeight * 0.45f)
        settle(250)

        assertFalse(window.isFocusableWindow)
        assertFalse(window.passesOutsideTouches)
    }

    @Test
    fun tapping_the_error_action_row_does_not_make_the_panel_focusable() {
        // With an answer still on screen the error row sits between it and the composer. Pressing
        // retry / switch-model must not take window focus (Spec §2), even though the row is
        // inside the band that used to be the fixed input guess.
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain {
            window.show(
                PanelUiState(
                    session = SessionState.Error(
                        sessionId = "s1",
                        message = "网络错误",
                        kind = com.jacob.answerassistant.ai.AiErrorKind.NETWORK,
                    ),
                    lastAnswer = "答案",
                ),
            )
        }
        awaitLaidOut(window)
        settle()

        val errorTop = window.errorActionsTopForTest
        val composerTop = window.composerTopForTest
        assertTrue("the error row must be measured; top=$errorTop", errorTop > 0f)
        assertTrue(
            "the error row must sit above the composer; error=$errorTop composer=$composerTop",
            errorTop < composerTop,
        )

        tap(
            window.contentX + window.windowWidth / 2f,
            window.contentY + (errorTop + composerTop) / 2f,
        )
        settle(250)

        assertFalse("the error row must not take focus", window.isFocusableWindow)
        assertFalse(window.passesOutsideTouches)
    }

    @Test
    fun tapping_the_body_after_the_input_switches_to_selection_focus() {
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain { window.show(PanelUiState(lastAnswer = "答案")) }
        awaitLaidOut(window)
        settle()

        val inputX = window.contentX + window.windowWidth / 2f
        val inputY = (window.contentY + window.windowHeight - context.dp(40f)).toFloat()
        tap(inputX, inputY)
        settle(1200)
        assertTrue(window.isFocusableWindow)
        assertTrue("tapping the composer must focus it", window.isComposerFocused)
        assertEquals(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            window.windowSoftInputMode,
        )

        // The body press now keeps the window focusable, but for selection instead of the IME.
        tap(inputX, window.contentY + window.windowHeight * 0.45f)
        settle(250)
        assertTrue(window.isFocusableWindow)
        assertTrue(window.passesOutsideTouches)
        assertFalse("the body press must blur the composer", window.isComposerFocused)
        assertEquals(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED,
            window.windowSoftInputMode,
        )
    }

    @Test
    fun tapping_the_header_after_the_body_releases_window_focus() {
        val window = panelWithFocusedAnswer()
        tapHeader(window)
        assertFalse(window.isFocusableWindow)
        assertFalse(window.passesOutsideTouches)
        assertFalse(window.watchesOutsideTouches)
    }

    @Test
    fun an_outside_touch_releases_selection_focus() {
        val window = panelWithFocusedAnswer()
        dispatchOutsideTouch(window)
        assertFalse(window.isFocusableWindow)
    }

    @Test
    fun back_press_releases_selection_focus() {
        val window = panelWithFocusedAnswer()
        onMain { window.pressBackForTest() }
        settle(250)
        assertFalse("back must only release focus", window.isFocusableWindow)
        assertTrue("back must not close the panel", window.isAttached)
    }

    @Test
    fun hiding_for_capture_releases_selection_focus() {
        val window = panelWithFocusedAnswer()
        onMain { window.setHidden(true) }
        assertTrue(window.isHiddenForCapture)
        assertFalse(window.isFocusableWindow)
    }

    @Test
    fun reanchor_releases_selection_focus() {
        val window = panelWithFocusedAnswer()
        onMain { window.reanchor() }
        settle(250)
        assertFalse(window.isFocusableWindow)
    }

    @Test
    fun tapping_capture_after_a_selection_still_fires_capture() {
        var captures = 0
        val window = AnswerPanelWindow(
            context,
            AnswerPanelWindow.Callbacks(onCapture = { captures++ }),
        )
        panel = window
        onMain {
            window.show(PanelUiState(lastAnswer = "## 第 1 题\n\n答案：长按这段文字应当选中它。"))
        }
        awaitLaidOut(window)
        settle()
        focusByLongPress(window)

        // Capture icon center: 71dp from the window's right edge, 40dp from its top.
        tap(
            (window.contentX + window.windowWidth - context.dp(71f)).toFloat(),
            (window.contentY + context.dp(40f)).toFloat(),
        )
        settle()

        assertEquals("releasing focus must not eat the header click", 1, captures)
        assertFalse(window.isFocusableWindow)
    }

    @Test
    fun tapping_the_header_releases_selection_focus_and_clears_the_page_selection() {
        val window = panelWithFocusedAnswer()
        val webView = awaitAnswerWebView(window)
        assertTrue(evalJs(webView, SELECTION_TEXT_SCRIPT).isNotBlank())

        tapHeader(window)

        assertFalse(window.isFocusableWindow)
        assertTrue(
            "releasing focus must clear the page selection, was '${evalJs(webView, SELECTION_TEXT_SCRIPT)}'",
            evalJs(webView, SELECTION_TEXT_SCRIPT).isBlank(),
        )
    }

    @Test
    fun clearing_the_page_selection_releases_window_focus() {
        // Spec §2: focus is released when the selection goes away (e.g. after 复制), not only on
        // an outside tap.
        val window = panelWithFocusedAnswer()
        val webView = awaitAnswerWebView(window)
        assertTrue(window.isFocusableWindow)

        evalJs(webView, CLEAR_PAGE_SELECTION_SCRIPT)
        settle(400)

        assertFalse("an empty selection must drop the selection focus", window.isFocusableWindow)
        assertFalse(window.passesOutsideTouches)
    }

    @Test
    fun text_streamed_during_a_selection_shows_up_after_the_selection_is_released() {
        // The page holds back chunks while a selection exists (a re-render would destroy it).
        // Whatever clears the selection on release must also flush what was held.
        val window = panelWithFocusedAnswer()
        val webView = awaitAnswerWebView(window)
        assertTrue(evalJs(webView, SELECTION_TEXT_SCRIPT).isNotBlank())

        evalJs(webView, APPEND_CHUNK_SCRIPT)
        settle(400)
        assertFalse(
            "an append must be held while the user holds a selection",
            evalJs(webView, CONTENT_TEXT_SCRIPT).contains("追加的段落"),
        )

        tapHeader(window)
        assertFalse(window.isFocusableWindow)
        awaitJsContains(webView, "追加的段落")
        assertTrue(
            "the held chunk must render after the release, was '${evalJs(webView, CONTENT_TEXT_SCRIPT)}'",
            evalJs(webView, CONTENT_TEXT_SCRIPT).contains("追加的段落"),
        )
    }

    @Test
    fun reanchor_clears_the_page_selection() {
        val window = panelWithFocusedAnswer()
        val webView = awaitAnswerWebView(window)
        assertTrue(evalJs(webView, SELECTION_TEXT_SCRIPT).isNotBlank())

        onMain { window.reanchor() }
        settle(400)

        assertFalse(window.isFocusableWindow)
        assertTrue(
            "reanchor must clear the page selection, was '${evalJs(webView, SELECTION_TEXT_SCRIPT)}'",
            evalJs(webView, SELECTION_TEXT_SCRIPT).isBlank(),
        )
    }

    @Test
    fun hiding_for_capture_clears_the_page_selection() {
        // Hiding releases focus without any touch reaching the page, so the page would otherwise
        // keep its selection (and the chunks held back for it) forever.
        val window = panelWithFocusedAnswer()
        val webView = awaitAnswerWebView(window)
        assertTrue(evalJs(webView, SELECTION_TEXT_SCRIPT).isNotBlank())

        onMain { window.setHidden(true) }

        assertTrue(window.isHiddenForCapture)
        assertTrue(
            "hiding for the screenshot must clear the page selection, was '${evalJs(webView, SELECTION_TEXT_SCRIPT)}'",
            evalJs(webView, SELECTION_TEXT_SCRIPT).isBlank(),
        )
    }

    @Test
    fun scrolling_up_the_answer_shows_the_follow_button_and_tapping_it_returns_to_the_bottom() {
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain { window.show(PanelUiState(lastAnswer = LONG_ANSWER)) }
        awaitLaidOut(window)
        settle()

        val webView = awaitAnswerWebView(window)
        awaitJsContains(webView, LONG_ANSWER_TAIL)
        // The page opens stuck to the newest line, so the pill has nothing to offer yet.
        assertNull("the pill must stay away while the answer is following", followButtonCenter(window))

        val rect = rectOnScreen(webView)
        swipe(
            startX = rect.center.x,
            startY = rect.top + rect.height * 0.75f,
            endX = rect.center.x,
            endY = rect.top + rect.height * 0.25f,
            steps = 40,
        )
        settle(600)

        val center = awaitNotNull("scrolling away from the bottom must show the follow pill") {
            followButtonCenter(window)
        }
        assertEquals(
            "the page must not be at its bottom after the swipe, was '${evalJs(webView, AT_BOTTOM_SCRIPT)}'",
            "false",
            evalJs(webView, AT_BOTTOM_SCRIPT),
        )

        tap(center.x, center.y)
        settle(600)

        assertEquals(
            "tapping the pill must resume following, was '${evalJs(webView, AT_BOTTOM_SCRIPT)}'",
            "true",
            evalJs(webView, AT_BOTTOM_SCRIPT),
        )
        awaitTrue("the pill must go away once the page follows again") {
            followButtonCenter(window) == null
        }
    }

    @Test
    fun docking_while_input_focused_restores_not_focusable_flags() {
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain {
            window.show(
                PanelUiState(
                    session = SessionState.Idle,
                    lastAnswer = "答案",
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

        onMain { window.dock() }
        settle()

        assertTrue(window.isDocked)
        assertFalse(window.isFocusableWindow)
        assertFalse(window.passesOutsideTouches)
    }

    /**
     * Screen-space centre of the follow pill, or null while it is not composed. The pill is a
     * Compose node, not a View, so it is found through the composition's semantics tree: a tag
     * match proves the reader-visible control exists, not merely that space was reserved for it.
     */
    private fun followButtonCenter(window: AnswerPanelWindow): Offset? {
        val root = window.rootView ?: return null
        val composeRoot = findComposeRoot(root) ?: return null
        val node = findTagged(composeRoot.semanticsOwner.rootSemanticsNode, FOLLOW_BUTTON_TAG)
            ?: return null
        val topLeft = node.positionOnScreen
        return Offset(
            x = topLeft.x + node.size.width / 2f,
            y = topLeft.y + node.size.height / 2f,
        )
    }

    private fun findComposeRoot(view: View): ViewRootForTest? {
        if (view is ViewRootForTest) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findComposeRoot(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun findTagged(node: SemanticsNode, tag: String): SemanticsNode? {
        if (node.config.getOrNull(SemanticsProperties.TestTag) == tag) return node
        for (child in node.children) {
            findTagged(child, tag)?.let { return it }
        }
        return null
    }

    /** The WebView's screen rectangle. */
    private fun rectOnScreen(webView: WebView): Rect {
        val location = IntArray(2)
        instrumentation.runOnMainSync { webView.getLocationOnScreen(location) }
        return Rect(
            left = location[0].toFloat(),
            top = location[1].toFloat(),
            right = location[0] + webView.width.toFloat(),
            bottom = location[1] + webView.height.toFloat(),
        )
    }

    private fun focusByLongPress(window: AnswerPanelWindow) {
        val webView = awaitAnswerWebView(window)
        awaitJsContains(webView, "长按这段文字")
        val (x, y) = textPointOnScreen(webView)
        longPress(x, y)
        settle(1200)
        assertTrue(window.isFocusableWindow)
    }

    private fun tapHeader(window: AnswerPanelWindow) {
        tap(window.contentX + window.windowWidth / 2f, (window.contentY + context.dp(20f)).toFloat())
        settle(400)
    }

    private fun dispatchOutsideTouch(window: AnswerPanelWindow) {
        val decor = window.dialogDecorForTest ?: error("panel has no dialog decor")
        onMain {
            val now = SystemClock.uptimeMillis()
            val event = MotionEvent.obtain(now, now, MotionEvent.ACTION_OUTSIDE, 0f, -10f, 0)
            try {
                decor.dispatchTouchEvent(event)
            } finally {
                event.recycle()
            }
        }
        settle(400)
    }

    private fun panelWithFocusedAnswer(): AnswerPanelWindow {
        val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
        panel = window
        onMain {
            window.show(PanelUiState(lastAnswer = "## 第 1 题\n\n答案：长按这段文字应当选中它。"))
        }
        awaitLaidOut(window)
        settle()
        focusByLongPress(window)
        return window
    }

    private fun awaitAnswerWebView(window: AnswerPanelWindow): WebView {
        var webView: WebView? = null
        awaitTrue {
            webView = window.rootView?.let(::findWebView)
            webView != null
        }
        return webView ?: error("no WebView in the panel")
    }

    private fun findWebView(view: View): WebView? {
        if (view is WebView) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findWebView(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    /** CSS px → device px through devicePixelRatio, plus the WebView's screen origin. */
    private fun textPointOnScreen(webView: WebView): Pair<Float, Float> {
        val array = JSONArray(evalJs(webView, TEXT_POINT_SCRIPT))
        val location = IntArray(2)
        instrumentation.runOnMainSync { webView.getLocationOnScreen(location) }
        val dpr = array.getDouble(2).toFloat()
        return (location[0] + array.getDouble(0).toFloat() * dpr) to
            (location[1] + array.getDouble(1).toFloat() * dpr)
    }

    private fun longPress(x: Float, y: Float) {
        val downTime = SystemClock.uptimeMillis()
        inject(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0))
        SystemClock.sleep(LONG_PRESS_HOLD_MS)
        inject(
            MotionEvent.obtain(
                downTime, downTime + LONG_PRESS_HOLD_MS, MotionEvent.ACTION_UP, x, y, 0,
            ),
        )
    }

    /** Polls the page from the test thread; never call this from inside [awaitTrue]. */
    private fun awaitJsContains(webView: WebView, expected: String, timeoutMs: Long = 10_000) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (evalJs(webView, CONTENT_TEXT_SCRIPT).contains(expected)) return
            Thread.sleep(50)
        }
        throw AssertionError("page never contained '$expected'")
    }

    private fun evalJs(webView: WebView, script: String): String {
        val latch = CountDownLatch(1)
        var result: String? = null
        instrumentation.runOnMainSync {
            webView.evaluateJavascript(script) { value ->
                result = value
                latch.countDown()
            }
        }
        assertTrue("evaluateJavascript timed out for: $script", latch.await(5, TimeUnit.SECONDS))
        val value = result ?: return ""
        if (value == "null") return ""
        return runCatching {
            when (val decoded = JSONTokener(value).nextValue()) {
                is String -> decoded
                else -> decoded.toString()
            }
        }.getOrDefault(value)
    }

    private fun onMain(block: () -> Unit) {
        instrumentation.runOnMainSync(block)
    }

    /** Waits for the window content to be measured, so injected touches have a real target. */
    private fun awaitLaidOut(window: ControlPillWindow) =
        awaitTrue { window.isContentLaidOut }

    private fun awaitLaidOut(window: AnswerPanelWindow) =
        awaitTrue { window.isContentLaidOut }

    private fun awaitTrue(
        message: String = "window content was not laid out within ${LAYOUT_TIMEOUT_MS}ms",
        condition: () -> Boolean,
    ) {
        val deadline = SystemClock.uptimeMillis() + LAYOUT_TIMEOUT_MS
        while (SystemClock.uptimeMillis() < deadline) {
            var ready = false
            instrumentation.runOnMainSync { ready = condition() }
            if (ready) return
            Thread.sleep(50)
        }
        throw AssertionError(message)
    }

    /** Polls [value] until it is non-null; fails with [message] when it never is. */
    private fun <T : Any> awaitNotNull(message: String, value: () -> T?): T {
        val deadline = SystemClock.uptimeMillis() + LAYOUT_TIMEOUT_MS
        while (SystemClock.uptimeMillis() < deadline) {
            var found: T? = null
            instrumentation.runOnMainSync { found = value() }
            found?.let { return it }
            Thread.sleep(50)
        }
        throw AssertionError(message)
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
        const val LONG_PRESS_HOLD_MS = 1_000L

        /** Long enough that the panel's viewport cannot show it all, so scrolling up is possible. */
        val LONG_ANSWER: String = buildString {
            append("## 第 1 题\n\n")
            for (index in 1..40) {
                append("第 $index 行：答案正文需要足够长，才能把最后一行推到面板可视区之外。\n\n")
            }
            append("答案：$LONG_ANSWER_TAIL")
        }

        /** The last line; its presence in the page proves the whole answer rendered. */
        const val LONG_ANSWER_TAIL = "跟随按钮的验收行"

        /** `isNearBottom()`'s own definition, so the test reads the page's real state. */
        const val AT_BOTTOM_SCRIPT =
            "String(window.scrollY + window.innerHeight >=" +
                " document.documentElement.scrollHeight - 64)"
        const val CONTENT_TEXT_SCRIPT = "document.getElementById('content').innerText"
        const val SELECTION_TEXT_SCRIPT = "String(window.getSelection())"
        const val CLEAR_PAGE_SELECTION_SCRIPT = "window.getSelection().removeAllRanges(); 'ok'"
        const val APPEND_CHUNK_SCRIPT = "window.AnswerRender.appendChunk('\\n\\n追加的段落'); 'ok'"
        const val TEXT_POINT_SCRIPT =
            "(function(){var n=document.querySelector('#content p')||document.getElementById('content');" +
                "var r=n.getBoundingClientRect();return JSON.stringify([" +
                "r.left+Math.min(r.width/4,40),r.top+r.height/2,window.devicePixelRatio]);})()"
    }
}
