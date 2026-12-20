package com.jacob.answerassistant.render

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.designsystem.theme.AppColors
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.LocalGlassColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The prototype's `.follow-pill`: a 40dp opaque circle centred at the bottom of the answer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h873dp-xxhdpi")
class FollowButtonTest {

    @get:Rule
    val compose = createComposeRule()

    private fun setFollowButton(visible: Boolean, darkTheme: Boolean = false): View {
        lateinit var host: View
        compose.setContent {
            AnswerTheme(darkTheme = darkTheme) {
                host = LocalView.current
                Box(Modifier.fillMaxSize().background(LocalGlassColors.current.opaqueFill)) {
                    FollowButton(
                        visible = visible,
                        contentDescription = FOLLOW_LABEL,
                        onClick = {},
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 16.dp),
                    )
                }
            }
        }
        compose.waitForIdle()
        return host
    }

    @Test
    fun the_button_appears_only_while_the_reader_is_scrolled_up() {
        var visible by mutableStateOf(false)
        compose.setContent {
            AnswerTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    FollowButton(
                        visible = visible,
                        contentDescription = FOLLOW_LABEL,
                        onClick = {},
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag(FOLLOW_BUTTON_TAG).assertDoesNotExist()

        visible = true
        compose.waitForIdle()
        compose.onNodeWithTag(FOLLOW_BUTTON_TAG).assertExists()

        visible = false
        compose.waitForIdle()
        compose.onNodeWithTag(FOLLOW_BUTTON_TAG).assertDoesNotExist()
    }

    @Test
    fun the_button_is_a_forty_dp_circle_centred_sixteen_dp_above_the_bottom() {
        setFollowButton(visible = true)

        val button = compose.onNodeWithTag(FOLLOW_BUTTON_TAG)
        button.assertWidthIsEqualTo(40.dp)
        button.assertHeightIsEqualTo(40.dp)

        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val bounds = button.getUnclippedBoundsInRoot()
        val rootCenterX = ((root.left + root.right) / 2f).value
        val buttonCenterX = ((bounds.left + bounds.right) / 2f).value
        assertEquals(
            "the pill must sit on the content area's vertical centre line",
            rootCenterX,
            buttonCenterX,
            0.5f,
        )
        assertEquals(
            "the pill must keep a 16dp gap above the composer",
            16f,
            root.bottom.value - bounds.bottom.value,
            0.5f,
        )
    }

    @Test
    fun the_light_drop_shadow_reads_against_the_panel() {
        assertShadowReads(darkTheme = false)
    }

    @Test
    fun the_dark_drop_shadow_reads_against_the_panel() {
        assertShadowReads(darkTheme = true)
    }

    /**
     * The shadow is painted behind the button, over the answer panel. `cardSolid` stands in for
     * that surface: it is within a few levels of the dark glass fill and of the light one.
     */
    private fun assertShadowReads(darkTheme: Boolean) {
        lateinit var colors: AppColors
        compose.setContent {
            AnswerTheme(darkTheme = darkTheme) {
                colors = LocalAppColors.current
            }
        }
        compose.waitForIdle()

        val surface = colors.cardSolid
        val painted = followShadowColor(colors).compositeOver(surface)
        val darkening = 1f - painted.luminance() / surface.luminance()

        assertTrue(
            "the ${if (darkTheme) "dark" else "light"} shadow must darken the panel, not glow" +
                " over it (luminance change ${"%.3f".format(darkening)})",
            darkening >= 0.10f,
        )
    }

    @Test
    fun every_tap_asks_the_host_to_resume_following() {
        var taps = 0
        compose.setContent {
            AnswerTheme {
                FollowButton(
                    visible = true,
                    contentDescription = FOLLOW_LABEL,
                    onClick = { taps++ },
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag(FOLLOW_BUTTON_TAG).performClick()
        compose.onNodeWithTag(FOLLOW_BUTTON_TAG).performClick()

        assertEquals("each tap must resume following once", 2, taps)
    }

    @Test
    fun the_button_names_the_action_for_a_screen_reader() {
        setFollowButton(visible = true)

        compose.onNodeWithTag(FOLLOW_BUTTON_TAG)
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf(FOLLOW_LABEL),
                ),
            )
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    }

    @Test
    fun the_fading_button_does_not_take_taps() {
        var visible by mutableStateOf(true)
        var taps = 0
        compose.setContent {
            AnswerTheme {
                FollowButton(
                    visible = visible,
                    contentDescription = FOLLOW_LABEL,
                    onClick = { taps++ },
                )
            }
        }
        compose.waitForIdle()

        // Freeze the clock so the exit animation is still mid-flight when the tap lands: the
        // node is composed but already fading, and a tap on it must do nothing.
        compose.mainClock.autoAdvance = false
        visible = false
        // With autoAdvance off, nothing pumps the snapshot system, so the write above would not
        // reach composition until the clock advances on its own.
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag(FOLLOW_BUTTON_TAG)
            .assertExists()
            .assertIsNotEnabled()
        compose.onNodeWithTag(FOLLOW_BUTTON_TAG).performTouchInput { click() }

        assertEquals("a tap during the exit must not resume following", 0, taps)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun the_light_shadow_stays_close_to_the_button() {
        assertCompactShadow(darkTheme = false, maxDarkening = 0.18f)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun the_dark_shadow_stays_close_to_the_button() {
        assertCompactShadow(darkTheme = true, maxDarkening = 0.32f)
    }

    private fun assertCompactShadow(darkTheme: Boolean, maxDarkening: Float) {
        val host = setFollowButton(visible = true, darkTheme = darkTheme)
        val bounds = compose.onNodeWithTag(FOLLOW_BUTTON_TAG).fetchSemanticsNode().boundsInRoot
        // Draw the host because the shadow extends outside the button's own bounds.
        val image = compose.runOnIdle { host.drawToBitmap() }
        val background = image.getPixel(0, 0)
        val x = bounds.center.x.toInt()
        val bottom = bounds.bottom.toInt()
        with(compose.density) {
            assertEquals("10dp below the button", background, image.getPixel(x, bottom + 10.dp.roundToPx()))
            assertEquals(
                "6dp beside the button",
                background,
                image.getPixel(bounds.right.toInt() + 6.dp.roundToPx(), bounds.center.y.toInt()),
            )
            val near = image.getPixel(x, bottom + 2.dp.roundToPx())
            val darkening = 1f - Color(near).luminance() / Color(background).luminance()
            // At 2dp the rim should still cast a shadow, with room for 8-bit color rounding.
            assertTrue("unexpected darkening at 2dp: $darkening", darkening in 0.02f..maxDarkening)
        }
    }

    private companion object {
        const val FOLLOW_LABEL = "滚动到底部并跟随"
    }
}
