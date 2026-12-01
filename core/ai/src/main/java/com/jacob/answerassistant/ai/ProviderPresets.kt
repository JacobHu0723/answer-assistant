package com.jacob.answerassistant.ai

/** Built-in provider configurations. Values are fixed product decisions. */
object ProviderPresets {

    val deepSeek: ProviderConfig = ProviderConfig(
        id = "deepseek",
        name = "DeepSeek",
        baseUrl = "https://api.deepseek.com",
        model = "deepseek-flash",
        supportsDetailParam = true,
        thinkingCanDisable = true,
        defaultReasoningEffort = null,
    )

    val zhipu: ProviderConfig = ProviderConfig(
        id = "zhipu",
        name = "智谱",
        baseUrl = "https://open.bigmodel.cn/api/paas/v4",
        model = "glm-5.3-flash",
        supportsDetailParam = false,
        thinkingCanDisable = false,
        defaultReasoningEffort = "high",
    )

    val bailian: ProviderConfig = ProviderConfig(
        id = "bailian",
        name = "百炼",
        baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
        model = "qwen4-max",
        supportsDetailParam = false,
        thinkingCanDisable = false,
        defaultReasoningEffort = "high",
    )

    val all: List<ProviderConfig> = listOf(deepSeek, zhipu, bailian)

    /** A user-defined provider: only the common request fields are sent. */
    fun custom(name: String, baseUrl: String, model: String): ProviderConfig = ProviderConfig(
        id = "custom",
        name = name,
        baseUrl = baseUrl,
        model = model,
        supportsDetailParam = false,
        thinkingCanDisable = false,
        defaultReasoningEffort = null,
    )
}
