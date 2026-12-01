package com.jacob.answerassistant.data.settings

/** User-configurable app settings, with the defaults used on first launch. */
data class AppSettings(
    val defaultProviderId: String = "deepseek",
    val defaultModelId: String = "deepseek-flash",
    val quickMode: Boolean = false,
    val followSystemTheme: Boolean = true,
    val darkTheme: Boolean = false,
    /** OpenAI-compatible endpoint for the user-defined provider (`custom`). */
    val customBaseUrl: String = "",
    /** Model id for the user-defined provider (`custom`). */
    val customModel: String = "",
)
