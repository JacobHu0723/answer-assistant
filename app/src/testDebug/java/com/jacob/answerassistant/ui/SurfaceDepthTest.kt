package com.jacob.answerassistant.ui

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap
import com.jacob.answerassistant.designsystem.component.AppButton
import com.jacob.answerassistant.designsystem.component.ButtonTone
import com.jacob.answerassistant.designsystem.component.GlassCard
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import kotlin.math.abs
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
