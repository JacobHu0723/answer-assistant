package com.jacob.answerassistant.render

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The prototype's `.follow-pill`: a 40dp opaque circle centred at the bottom of the answer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h873dp-xxhdpi")
class FollowButtonTest {

    @get:Rule
    val compose = createComposeRule()

    private fun setFollowButton(visible: Boolean) {
        compose.setContent {
            AnswerTheme {
                Box(modifier = Modifier.fillMaxSize()) {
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

    private companion object {
        const val FOLLOW_LABEL = "滚动到底部并跟随"
    }
}
