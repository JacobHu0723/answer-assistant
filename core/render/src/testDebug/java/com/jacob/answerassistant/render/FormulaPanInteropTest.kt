package com.jacob.answerassistant.render

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * Proves the interop escape hatch the detail page relies on: a View hosted by [AndroidView] that
 * asks its parent to stop intercepting keeps an enclosing Compose scroll out of a horizontal
 * drag, while a vertical drag still scrolls it.
 *
 * The default Robolectric window is small, so the offsets stay inside it; the filler below the
 * hosted view is far taller than any window, which is what gives the column somewhere to scroll.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FormulaPanInteropTest {

    @get:Rule
    val compose = createComposeRule()

    private class DisallowingView(context: Context) : View(context) {
        var moves = 0
        private var downX = 0f
        private var downY = 0f
        private var claimed = false
        private val slop = ViewConfiguration.get(context).scaledTouchSlop

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x
                    downY = ev.y
                    claimed = false
                }
                MotionEvent.ACTION_MOVE -> {
                    moves += 1
                    val dx = abs(ev.x - downX)
                    val dy = abs(ev.y - downY)
                    if (!claimed && dx > slop && dx > dy) {
                        claimed = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (claimed) {
                    claimed = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            return true
        }
    }

    private fun setPage(scroll: ScrollState, onReady: (DisallowingView) -> Unit) {
        compose.setContent {
            Column(modifier = Modifier.fillMaxSize().verticalScroll(scroll)) {
                Box(modifier = Modifier.fillMaxWidth().height(200.dp)) {
                    AndroidView(
                        factory = { context -> DisallowingView(context).also(onReady) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(modifier = Modifier.fillMaxWidth().height(2000.dp))
            }
        }
    }

    @Test
    fun a_horizontal_drag_on_an_embedded_view_stops_the_compose_scroll() {
        lateinit var view: DisallowingView
        val scroll = ScrollState(0)
        setPage(scroll) { view = it }
        // 200 px across, 20 px down: the horizontal slop is crossed well before the vertical one.
        compose.onRoot().performTouchInput {
            swipe(Offset(60f, 60f), Offset(260f, 80f), durationMillis = 300)
        }
        compose.waitForIdle()
        assertTrue("the hosted view never received a MOVE", view.moves > 0)
        assertEquals("the page must not scroll", 0, scroll.value)
    }

    @Test
    fun a_vertical_drag_on_an_embedded_view_scrolls_the_compose_column() {
        val scroll = ScrollState(0)
        setPage(scroll) { }
        compose.onRoot().performTouchInput {
            // Starts inside the hosted view (its top 200 dp) and drags straight up.
            swipeUp(startY = 150f, endY = 10f, durationMillis = 300)
        }
        compose.waitForIdle()
        // The scroll container takes the gesture on the first vertical slop, so the hosted view
        // only sees DOWN and is then cancelled — there is no MOVE to count here.
        assertTrue("the page must scroll", scroll.value > 0)
    }
}
