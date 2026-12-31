package com.jacob.answerassistant.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.R
import com.jacob.answerassistant.ai.ProviderPresets
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class CustomEndpointTest {
    @get:Rule
    val compose = createComposeRule()

    private val settings = AppSettings(
        defaultProviderId = "custom",
        customBaseUrl = "https://one.example/v1",
        customModel = "vision",
    )

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34], qualifiers = "zh-rCN-w320dp-h720dp-xhdpi")
    fun narrow_screen_keeps_the_key_suffix_visible() {
        compose.setContent {
            AnswerTheme { SettingsScreen(keyHints = mapOf("deepseek" to "sk-••••1234")) }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag(settingsKeyHintTag("deepseek"), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertFalse(layouts.single().isLineEllipsized(0))
        assertTrue(layouts.single().layoutInput.text.text.endsWith("1234"))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34], qualifiers = "zh-rCN-w412dp-h892dp-xhdpi")
    fun provider_tiles_align_with_mixed_chinese_and_latin_text() {
        compose.setContent { AnswerTheme { SettingsScreen() } }
        val builtIn = compose.onNodeWithTag(settingsProviderTag("deepseek")).fetchSemanticsNode()
        val custom = compose.onNodeWithTag(settingsProviderTag("custom")).fetchSemanticsNode()
        assertEquals(builtIn.boundsInRoot.height, custom.boundsInRoot.height)
    }

    @Test
    fun keyboard_next_moves_through_the_custom_form_without_saving() {
        val saves = mutableListOf<Pair<String, String>>()
        compose.setContent {
            AnswerTheme {
                SettingsScreen(settings = settings, onSaveCustom = { url, model -> saves += url to model })
            }
        }
        compose.onNodeWithTag(SETTINGS_CUSTOM_BASE_URL_TAG).performClick().performImeAction()
        compose.onNodeWithTag(SETTINGS_CUSTOM_MODEL_TAG).assertIsFocused().performImeAction()
        compose.onNodeWithTag(settingsKeyFieldTag("custom")).assertIsFocused()
        assertEquals(emptyList<Pair<String, String>>(), saves)
    }

    @Test
    fun dark_mode_keeps_the_action_row_in_place_and_tapping_save_commits_once() {
        val saves = mutableListOf<Pair<String, String>>()
        compose.setContent {
            AnswerTheme(darkTheme = true) {
                SettingsScreen(onSaveKey = { provider, key -> saves += provider to key })
            }
        }
        val button = compose.onNodeWithTag(settingsSaveKeyTag("deepseek"))
        button.performScrollTo().assertHeightIsEqualTo(40.dp)
        val before = button.fetchSemanticsNode().boundsInRoot
        button.performTouchInput { click() }
        compose.onNodeWithTag(settingsKeyFieldTag("deepseek")).performTextInput("draft")
        assertEquals(before, button.fetchSemanticsNode().boundsInRoot)
        button.performTouchInput { click() }
        assertEquals(listOf("deepseek" to "draft"), saves)
        compose.onNodeWithText("测试连接").assertExists()
    }

    @Test
    fun leaving_and_returning_discards_all_unsaved_values() {
        var visible by mutableStateOf(true)
        compose.setContent { AnswerTheme { if (visible) SettingsScreen(settings = settings) } }
        val key = compose.onNodeWithTag(settingsKeyFieldTag("custom"))
        val model = compose.onNodeWithTag(SETTINGS_CUSTOM_MODEL_TAG)
        model.performTextReplacement("changed")
        key.performTextInput("unsaved")
        compose.runOnIdle { visible = false }
        key.assertDoesNotExist()
        compose.runOnIdle { visible = true }
        model.assertTextEquals("vision")
        key.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        compose.onNodeWithText("更换 Key").assertExists()
    }

    @Test
    fun repeated_test_failure_gets_a_full_display_interval_and_editing_hides_stale_results() {
        var result by mutableStateOf<TestResult>(TestResult.Idle)
        val requests = mutableListOf<Triple<String, String, String>>()
        compose.setContent {
            AnswerTheme {
                SettingsScreen(
                    settings = settings,
                    testResult = result,
                    onTestCustomConnection = { url, model, key ->
                        requests += Triple(url, model, key)
                        result = TestResult.Failed(R.string.settings_test_missing_key)
                    },
                )
            }
        }
        val test = compose.onNodeWithText("测试连接")
        val missing = compose.onNodeWithText("还没有填写 Key")
        test.performScrollTo().performClick()
        missing.assertExists()
        compose.mainClock.advanceTimeBy(2500)
        test.performClick()
        compose.mainClock.advanceTimeBy(1000)
        missing.assertExists()
        assertEquals(List(2) { Triple("https://one.example/v1", "vision", "") }, requests)
        compose.runOnIdle { result = TestResult.Testing }
        test.assertIsNotEnabled()
        compose.onNodeWithText("正在测试连接…").assertExists()
        compose.onNodeWithText("更换 Key").performClick()
        compose.runOnIdle { result = TestResult.Ok }
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("连接成功").assertDoesNotExist()
    }

    @Test
    fun replace_focuses_an_empty_password_and_cancel_restores_the_saved_hint() {
        val saves = mutableListOf<String>()
        compose.setContent {
            AnswerTheme {
                SettingsScreen(
                    keyHints = mapOf("deepseek" to "sk-••••1234"),
                    onSaveKey = { _, key -> saves += key },
                )
            }
        }
        compose.onNodeWithText("sk-••••••••••••••••1234").assertExists()
        compose.onNodeWithText("已保存").assertExists()
        compose.onNodeWithText("更换 Key").assertIsEnabled().performClick()
        compose.onNodeWithText("测试连接").assertDoesNotExist()
        compose.onNodeWithText("已保存").assertDoesNotExist()
        compose.onNodeWithText("留空则不修改 Key").assertExists()
        compose.onNodeWithText("保存").assertIsEnabled()
        val key = compose.onNodeWithTag(settingsKeyFieldTag("deepseek"))
        key.assertIsFocused().performTextInput("unsaved")
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("已保存").assertExists()
        compose.onNodeWithText("测试连接").assertExists()
        key.performClick()
        key.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        compose.onNodeWithText("保存").performClick()
        assertEquals(emptyList<String>(), saves)
    }

    @Test
    fun failed_save_keeps_the_draft_for_retry_and_success_feedback_expires() {
        val attempts = mutableListOf<String>()
        compose.setContent {
            AnswerTheme {
                SettingsScreen(
                    onSaveKey = { _, key ->
                        attempts += key
                        if (attempts.size == 1) throw IOException()
                    },
                )
            }
        }
        compose.onNodeWithText("更换 Key").performClick()
        compose.onNodeWithTag(settingsKeyFieldTag("deepseek")).performTextInput("test-value")
        compose.onNodeWithText("保存").performClick()
        compose.onNodeWithText("保存失败，请重试").assertExists()
        compose.onNodeWithText("保存").performClick()
        assertEquals(listOf("test-value", "test-value"), attempts)
        compose.onNodeWithText("配置已保存，只存本机").assertExists()
        compose.mainClock.advanceTimeBy(3300)
        compose.onNodeWithText("配置已保存，只存本机").assertDoesNotExist()
    }

    @Test
    fun tapping_the_custom_label_opens_the_editor_and_done_saves_the_whole_draft() {
        val saves = mutableListOf<Triple<String, String, String>>()
        compose.setContent {
            AnswerTheme {
                SettingsScreen(
                    settings = settings,
                    onSaveCustomKey = { url, model, key -> saves += Triple(url, model, key) },
                )
            }
        }
        compose.onNodeWithText("尚未保存 Key").assertExists()
        compose.onNodeWithText("API Key").performScrollTo().performClick()
        val key = compose.onNodeWithTag(settingsKeyFieldTag("custom"))
        key.assertIsFocused()
        compose.onNodeWithTag(SETTINGS_CUSTOM_MODEL_TAG).performTextReplacement(" next ")
        key.performTextInput("  new-key  ")
        key.performImeAction()
        assertEquals(listOf(Triple("https://one.example/v1", "next", "new-key")), saves)
        compose.onNodeWithText("更换 Key").assertExists()
    }

    @Test
    fun entering_key_first_keeps_it_through_url_and_model_edits_until_save() {
        val saves = mutableListOf<Triple<String, String, String>>()
        compose.setContent {
            AnswerTheme {
                SettingsScreen(settings = settings, onSaveCustomKey = { url, model, key ->
                    saves += Triple(url, model, key)
                })
            }
        }
        val key = compose.onNodeWithTag(settingsKeyFieldTag("custom"))
        key.performScrollTo().performClick()
        key.performTextInput("unsaved")
        compose.onNodeWithTag(SETTINGS_CUSTOM_BASE_URL_TAG).performTextReplacement("")
        compose.onNodeWithTag(SETTINGS_CUSTOM_BASE_URL_TAG)
            .performScrollTo().performTextReplacement("https://two.example/v1")
        compose.onNodeWithTag(SETTINGS_CUSTOM_MODEL_TAG).performTextReplacement("next")
        compose.onNodeWithTag(settingsSaveKeyTag("custom")).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(listOf(Triple("https://two.example/v1", "next", "unsaved")), saves)
    }

    @Test
    fun editing_the_address_hides_the_previous_saved_hint() {
        compose.setContent {
            AnswerTheme {
                SettingsScreen(settings = settings, keyHints = mapOf("custom:https://one.example/v1" to "••••1234"))
            }
        }
        val hint = compose.onNodeWithTag(settingsKeyHintTag("custom"), useUnmergedTree = true)
        hint.assertTextContains("••••1234", substring = true)
        compose.onNodeWithTag(SETTINGS_CUSTOM_BASE_URL_TAG)
            .performScrollTo().performTextReplacement("https://two.example/v1")
        hint.assertDoesNotExist()
        compose.onNodeWithText("留空则不修改 Key").assertExists()
        compose.onNodeWithText("取消").performScrollTo().performClick()
        hint.assertTextContains("••••1234", substring = true)
    }

    @Test
    fun selecting_deepseek_while_editing_does_not_reactivate_custom_on_blur() {
        var selected = "custom"
        compose.setContent {
            AnswerTheme {
                SettingsScreen(
                    settings = settings,
                    onSaveCustom = { _, _ -> selected = "custom" },
                    onSelectProvider = { id, _ -> selected = id },
                )
            }
        }
        compose.onNodeWithTag(SETTINGS_CUSTOM_MODEL_TAG).performScrollTo().performTextReplacement("new")
        compose.onNodeWithTag(settingsProviderTag(ProviderPresets.deepSeek.id)).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals("deepseek", selected)
        compose.onNodeWithTag(SETTINGS_CUSTOM_BASE_URL_TAG).assertDoesNotExist()
    }

    @Test
    fun changing_focus_never_commits_and_an_outside_tap_restores_both_fields() {
        val saves = mutableListOf<Pair<String, String>>()
        compose.setContent {
            AnswerTheme {
                SettingsScreen(
                    settings = settings,
                    onSaveCustom = { url, model -> saves += url to model },
                )
            }
        }
        val url = compose.onNodeWithTag(SETTINGS_CUSTOM_BASE_URL_TAG)
        val model = compose.onNodeWithTag(SETTINGS_CUSTOM_MODEL_TAG)
        url.performScrollTo().performClick()
        compose.onNodeWithText("取消").assertExists()
        url.performTextReplacement("https://two.example/v1")
        model.performScrollTo().performClick().performTextReplacement("new")
        compose.onNodeWithText("测试连接").assertDoesNotExist()
        compose.onNodeWithText("模型与 Key").performScrollTo().performTouchInput { click() }
        url.assertTextEquals("https://one.example/v1")
        model.assertTextEquals("vision")
        compose.onNodeWithText("测试连接").assertExists()
        assertEquals(emptyList<Pair<String, String>>(), saves)
    }

    @Test
    fun custom_tile_highlights_before_setup_and_only_valid_fields_can_be_saved_without_a_key() {
        val saves = mutableListOf<Pair<String, String>>()
        compose.setContent {
            AnswerTheme { SettingsScreen(onSaveCustom = { url, model -> saves += url to model }) }
        }
        compose.onNodeWithTag(settingsProviderTag("custom")).performClick().assertIsSelected()
        val url = compose.onNodeWithTag(SETTINGS_CUSTOM_BASE_URL_TAG)
        url.performTextReplacement("http://two.example/v1")
        compose.onNodeWithTag(SETTINGS_CUSTOM_MODEL_TAG).performTextReplacement(" new ")
        val save = compose.onNodeWithText("保存")
        save.performScrollTo().performClick()
        compose.onNodeWithText("仅支持 https:// 地址").assertExists()
        assertEquals(emptyList<Pair<String, String>>(), saves)
        url.performScrollTo().performTextReplacement(" https://two.example/v1/ ")
        save.performScrollTo().performClick()
        assertEquals(listOf("https://two.example/v1" to "new"), saves)
        compose.onNodeWithText("取消").assertDoesNotExist()
        compose.onNodeWithTag(SETTINGS_CUSTOM_ERROR_TAG).assertDoesNotExist()
    }
}
