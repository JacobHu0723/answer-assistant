package com.jacob.answerassistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ProviderPresetsTest {

    @Test
    fun deepseek_preset_matches_spec() {
        assertEquals(
            ProviderConfig(
                id = "deepseek",
                name = "DeepSeek",
                baseUrl = "https://api.deepseek.com",
                model = "deepseek-flash",
                supportsDetailParam = true,
                thinkingCanDisable = true,
                defaultReasoningEffort = null,
            ),
            ProviderPresets.deepSeek,
        )
    }

    @Test
    fun zhipu_preset_matches_spec() {
        assertEquals(
            ProviderConfig(
                id = "zhipu",
                name = "智谱",
                baseUrl = "https://open.bigmodel.cn/api/paas/v4",
                model = "glm-5.3-flash",
                supportsDetailParam = false,
                thinkingCanDisable = false,
                defaultReasoningEffort = "high",
            ),
            ProviderPresets.zhipu,
        )
    }

    @Test
    fun bailian_preset_matches_spec() {
        assertEquals(
            ProviderConfig(
                id = "bailian",
                name = "百炼",
                baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
                model = "qwen4-max",
                supportsDetailParam = false,
                thinkingCanDisable = false,
                defaultReasoningEffort = "high",
            ),
            ProviderPresets.bailian,
        )
    }

    @Test
    fun all_lists_built_in_presets_in_order() {
        assertEquals(
            listOf(ProviderPresets.deepSeek, ProviderPresets.zhipu, ProviderPresets.bailian),
            ProviderPresets.all,
        )
    }

    @Test
    fun custom_disables_all_special_capabilities() {
        val config = ProviderPresets.custom("My Provider", "https://example.com/v1", "my-model")

        assertEquals("custom", config.id)
        assertEquals("My Provider", config.name)
        assertEquals("https://example.com/v1", config.baseUrl)
        assertEquals("my-model", config.model)
        assertFalse(config.supportsDetailParam)
        assertFalse(config.thinkingCanDisable)
        assertNull(config.defaultReasoningEffort)
    }
}
