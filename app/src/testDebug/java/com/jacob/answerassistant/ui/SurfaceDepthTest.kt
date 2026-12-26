package com.jacob.answerassistant.ui

import android.graphics.Bitmap
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap
import com.jacob.answerassistant.designsystem.component.AppButton
import com.jacob.answerassistant.designsystem.component.ButtonTone
import com.jacob.answerassistant.designsystem.component.GlassCard
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.ui.settings.SettingsGroupCard
import com.jacob.answerassistant.ui.settings.SettingsRow
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SurfaceDepthTest {
    @get:Rule val compose = createComposeRule()

    @Test fun light_surfaces_float_without_a_heavy_bevel() = checkSurfaces(dark = false)

    @Test fun dark_surfaces_float_without_a_heavy_bevel() = checkSurfaces(dark = true)

    private lateinit var rowView: View
    private var clicks = 0

    private fun showSettingsRow(dark: Boolean = false, scrollable: Boolean = false) {
        compose.setContent {
            rowView = LocalView.current
            AnswerTheme(darkTheme = dark) {
                val scroll = if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier
                Column(scroll.background(if (dark) Color.Black else Color.White)) {
                    SettingsGroupCard {
                        SettingsRow(AnswerIcons.Lock, "开源许可与隐私", Modifier.testTag("row"), onClick = { clicks++ })
                    }
                }
            }
        }
    }

    private fun capture() = compose.runOnIdle { rowView.drawToBitmap() }

    @Test
    fun settings_ripple_spreads_from_the_touch_then_fades_even_while_held() {
        showSettingsRow()
        val row = compose.onNodeWithTag("row")
        val bounds = row.fetchSemanticsNode().boundsInRoot
        val idle = capture()
        val left = bounds.left.toInt()
        val right = bounds.right.toInt() - 1
        val y = bounds.center.y.toInt()
        fun delta(frame: Bitmap, x: Int): Int =
            abs(android.graphics.Color.red(idle.getPixel(x, y)) - android.graphics.Color.red(frame.getPixel(x, y)))

        compose.mainClock.autoAdvance = false
        row.performTouchInput { down(Offset(2f, center.y)) }
        compose.mainClock.advanceTimeBy(64)
        val early = capture()
        compose.mainClock.advanceTimeBy(96)
        val expanded = capture()
        compose.mainClock.advanceTimeBy(200)
        val finished = capture()
        row.performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { assertEquals(1, clicks) }

        // The 4dp visual inset must not remove the touch target at the row edge.
        assertEquals(0, delta(early, left + 3))
        assertTrue(delta(early, left + 4) > 0)
        assertEquals(0, delta(early, left + 68))
        assertTrue(delta(expanded, left + 68) > 0)
        assertTrue(delta(expanded, left + 4) < delta(early, left + 4))
        assertEquals(0, delta(expanded, right - 5))
        assertTrue(finished.sameAs(idle))
    }

    @Test
    fun cancelling_a_settings_press_clears_the_ripple_without_clicking() {
        showSettingsRow(dark = true)
        val row = compose.onNodeWithTag("row")
        val bounds = row.fetchSemanticsNode().boundsInRoot
        val idle = capture()
        compose.mainClock.autoAdvance = false
        row.performTouchInput { down(Offset(width - 8f, center.y)) }
        compose.mainClock.advanceTimeBy(80)
        val pressed = capture()
        row.performTouchInput { cancel() }
        compose.mainClock.advanceTimeBy(48)
        val cancelled = capture()
        compose.mainClock.autoAdvance = true
        val y = bounds.center.y.toInt()
        val x = bounds.right.toInt() - 8
        assertNotEquals(idle.getPixel(x, y), pressed.getPixel(x, y))
        assertEquals(idle.getPixel(x - 160, y), pressed.getPixel(x - 160, y))
        assertTrue(cancelled.sameAs(idle))
        assertEquals(0, clicks)
    }

    @Test
    fun quick_taps_in_a_scrolling_group_restart_the_ripple_at_the_new_touch() {
        showSettingsRow(scrollable = true)
        val row = compose.onNodeWithTag("row")
        val bounds = row.fetchSemanticsNode().boundsInRoot
        val idle = capture()
        val x = bounds.left.toInt() + 16
        val y = bounds.center.y.toInt()
        val otherX = bounds.right.toInt() - 16
        compose.mainClock.autoAdvance = false
        row.performTouchInput { click(Offset(16f, center.y)) }
        compose.mainClock.advanceTimeBy(64)
        val first = capture()
        row.performTouchInput { click(Offset(width - 16f, center.y)) }
        compose.mainClock.advanceTimeBy(64)
        val second = capture()
        compose.mainClock.autoAdvance = true
        assertNotEquals(idle.getPixel(x, y), first.getPixel(x, y))
        assertEquals(idle.getPixel(otherX, y), first.getPixel(otherX, y))
        assertEquals(idle.getPixel(x, y), second.getPixel(x, y))
        assertNotEquals(idle.getPixel(otherX, y), second.getPixel(otherX, y))
        assertEquals(2, clicks)
    }

    private fun checkSurfaces(dark: Boolean) {
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            AnswerTheme(darkTheme = dark) {
                Column(Modifier.background(if (dark) Color(0xFF352731) else Color(0xFFFBE5EC))) {
                    Box(Modifier.testTag("card").padding(20.dp)) {
                        GlassCard(Modifier.size(180.dp, 56.dp)) {}
                    }
                    ButtonTone.entries.forEach { tone ->
                        Box(Modifier.testTag(tone.name).padding(20.dp)) {
                            AppButton("OK", {}, Modifier.width(180.dp), tone)
                        }
                    }
                }
            }
        }

        // Draw the Compose host directly. Robolectric does not deliver PixelCopy frame callbacks.
        val pixels = compose.runOnIdle { view.drawToBitmap().asImageBitmap().toPixelMap() }
        for (tag in listOf("card") + ButtonTone.entries.map { it.name }) {
            val origin = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.topLeft
            // Probe away from the label and rounded corners on a uniform background.
            fun sample(x: Int, y: Int) = pixels[origin.x.toInt() + x, origin.y.toInt() + y]
            fun brightness(y: Int) = sample(60, y).run { (red + green + blue) / 3 }
            // A single color across the button should not turn blue on one side.
            if (tag == ButtonTone.Primary.name) {
                val left = sample(45, 48)
                val right = sample(175, 48)
                val change = maxOf(
                    abs(left.red - right.red),
                    abs(left.green - right.green),
                    abs(left.blue - right.blue),
                )
                assertTrue("Unexpected color shift across the primary action ($change)", change < 0.02f)
            }
            val face = (24..71).map(::brightness)
            val variation = face.max() - face.min()
            assertTrue("$tag has a heavy bevel ($variation)", variation < 0.035f)
            val shadow = brightness(2) - brightness(78)
            assertTrue("$tag shadow clipped or too dense ($shadow)", shadow in 0.004f..0.065f)
            val rim = maxOf(abs(brightness(20) - brightness(24)), abs(brightness(75) - brightness(71)))
            assertTrue("$tag has a contrasting outline ($rim)", rim < 0.01f)
        }
    }
}
