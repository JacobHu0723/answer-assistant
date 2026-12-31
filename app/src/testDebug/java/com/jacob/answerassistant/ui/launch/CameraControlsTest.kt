package com.jacob.answerassistant.ui.launch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h750dp-xxhdpi")
class CameraControlsTest {
    @get:Rule val compose = createComposeRule()
    private var shots = 0
    private var busy by mutableStateOf(false)
    private var torch by mutableStateOf(false)

    private fun show(wide: Boolean = false, hasFlash: Boolean = true) {
        compose.setContent {
            AnswerTheme(darkTheme = wide) {
                CameraControls(
                    ready = true,
                    busy = busy,
                    shotFailed = false,
                    hasFlash = hasFlash,
                    torch = torch,
                    toggleTorch = { torch = !torch },
                    takePhoto = { shots++; busy = true },
                ) { Box(Modifier.fillMaxSize().testTag("preview")) }
            }
        }
    }

    @Test
    fun portrait_shutter_below_preview_disables_during_capture() {
        show()
        val preview = compose.onNodeWithTag("preview").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val shutter = compose.onNodeWithContentDescription("拍照识题").assertIsDisplayed()
        assertThat(preview.bottom).isLessThan(shutter.fetchSemanticsNode().boundsInRoot.top)
        assertThat(preview.width / preview.height).isWithin(.01f).of(.75f)
        compose.onNodeWithText("拍照后将整张照片发给所选模型解答").assertIsDisplayed()
        compose.onNodeWithContentDescription("开启补光").performClick()
        compose.onNodeWithContentDescription("关闭补光").assertIsDisplayed()
        shutter.performClick()
        shutter.assertIsNotEnabled()
        assertThat(shots).isEqualTo(1)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w750dp-h300dp-land-xxhdpi")
    fun landscape_shutter_beside_preview_hides_unavailable_light() {
        show(wide = true, hasFlash = false)
        val preview = compose.onNodeWithTag("preview").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val shutter = compose.onNodeWithContentDescription("拍照识题").assertIsDisplayed()
        assertThat(preview.right).isLessThan(shutter.fetchSemanticsNode().boundsInRoot.left)
        assertThat(preview.width / preview.height).isWithin(.01f).of(4f / 3f)
        compose.onNodeWithContentDescription("开启补光").assertDoesNotExist()
        compose.onNodeWithText("拍照后将整张照片发给所选模型解答").assertIsDisplayed()
    }
}
