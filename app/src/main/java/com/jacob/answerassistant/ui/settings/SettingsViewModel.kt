package com.jacob.answerassistant.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jacob.answerassistant.ai.AiClient
import com.jacob.answerassistant.ai.AiErrorKind
import com.jacob.answerassistant.ai.ChatMessage
import com.jacob.answerassistant.ai.ChatStreamEvent
import com.jacob.answerassistant.ai.ProviderConfig
import com.jacob.answerassistant.ai.ProviderPresets
import com.jacob.answerassistant.data.secure.ApiKeyStore
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.data.settings.SettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** State of the manual provider connection test (R56). */
sealed interface TestResult {
    data object Idle : TestResult
    data object Testing : TestResult
    data object Ok : TestResult
    data class Failed(val message: String) : TestResult
}

/**
 * Backs the settings screen: provider/key management, the custom provider (R52, R55), the
 * connection test, quick mode and theme. Keys are written through [ApiKeyStore] and only ever
 * exposed as a masked hint; the full key never leaves the store (R23).
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val keyStore: ApiKeyStore,
    private val settingsStore: SettingsStore,
    private val aiClient: AiClient,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    /** Built-in presets plus the custom provider once both its endpoint and model are set. */
    val providers: List<ProviderConfig>
        get() {
            val current = settings.value
            return buildList {
                addAll(ProviderPresets.all)
                val baseUrl = current.customBaseUrl.trim().trimEnd('/')
                val model = current.customModel.trim()
                if (baseUrl.isNotEmpty() && model.isNotEmpty()) {
                    add(ProviderPresets.custom(CUSTOM_PROVIDER_NAME, baseUrl, model))
                }
            }
        }

    private val _testResult = MutableStateFlow<TestResult>(TestResult.Idle)
    val testResult: StateFlow<TestResult> = _testResult.asStateFlow()

    private val _keyHints = MutableStateFlow<Map<String, String?>>(emptyMap())

    /** providerId -> masked key (`••••` plus the last four characters), null when absent. */
    val keyHints: StateFlow<Map<String, String?>> = _keyHints.asStateFlow()

    private var testJob: Job? = null

    init {
        refreshKeyHints()
    }

    /** Saves [key] for [providerId]; a blank value is ignored so the stored key is preserved. */
    fun saveKey(providerId: String, key: String) {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) return
        keyStore.putKey(providerId, trimmed)
        refreshKeyHints()
    }

    fun clearKey(providerId: String) {
        keyStore.removeKey(providerId)
        refreshKeyHints()
    }

    fun clearAllKeys() {
        keyStore.clear()
        refreshKeyHints()
    }

    /** Persists the custom provider endpoint and model, normalized the same way as [SettingsStore]. */
    fun saveCustom(baseUrl: String, model: String) {
        viewModelScope.launch {
            settingsStore.setCustomProvider(
                baseUrl = baseUrl.trim().trimEnd('/'),
                model = model.trim(),
            )
        }
    }

    /**
     * Sends a tiny text-only request to verify the key and model (R56). The stream is cancelled
     * as soon as its first terminal event arrives; the whole attempt has a 30 s timeout.
     */
    fun testConnection(providerId: String, key: String) {
        val config = configFor(providerId)
        if (config == null) {
            _testResult.value = TestResult.Failed(MISSING_CONFIG_MESSAGE)
            return
        }
        val apiKey = key.trim().ifBlank { keyStore.getKey(providerId).orEmpty() }
        if (apiKey.isBlank()) {
            _testResult.value = TestResult.Failed(MISSING_KEY_MESSAGE)
            return
        }
        _testResult.value = TestResult.Testing
        testJob?.cancel()
        testJob = viewModelScope.launch {
            val terminal = withTimeoutOrNull(TEST_TIMEOUT_MS) {
                aiClient.stream(
                    config = config,
                    apiKey = apiKey,
                    messages = listOf(ChatMessage(ROLE_USER, TEST_PROMPT)),
                    quickMode = true,
                ).firstOrNull { event ->
                    event is ChatStreamEvent.Content ||
                        event == ChatStreamEvent.Done ||
                        event is ChatStreamEvent.Failure
                }
            }
            _testResult.value = when (terminal) {
                null -> TestResult.Failed(TIMEOUT_MESSAGE)
                is ChatStreamEvent.Failure -> TestResult.Failed(messageFor(terminal.kind))
                else -> TestResult.Ok
            }
        }
    }

    fun selectProvider(providerId: String, modelId: String) {
        viewModelScope.launch { settingsStore.setDefaultModel(providerId, modelId) }
    }

    fun setQuickMode(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setQuickMode(enabled) }
    }

    fun setTheme(followSystem: Boolean, dark: Boolean) {
        viewModelScope.launch { settingsStore.setTheme(followSystem, dark) }
    }

    private fun configFor(providerId: String): ProviderConfig? {
        ProviderPresets.all.firstOrNull { it.id == providerId }?.let { return it }
        if (providerId != CUSTOM_PROVIDER_ID) return null
        val current = settings.value
        val baseUrl = current.customBaseUrl.trim().trimEnd('/')
        val model = current.customModel.trim()
        if (baseUrl.isEmpty() || model.isEmpty()) return null
        return ProviderPresets.custom(CUSTOM_PROVIDER_NAME, baseUrl, model)
    }

    private fun refreshKeyHints() {
        _keyHints.value = PROVIDER_IDS.associateWith { providerId ->
            keyStore.getKey(providerId)
                ?.takeIf { it.isNotBlank() }
                ?.let { HINT_PREFIX + it.takeLast(HINT_SUFFIX_LENGTH) }
        }
    }

    private fun messageFor(kind: AiErrorKind): String = when (kind) {
        AiErrorKind.AUTH -> AUTH_MESSAGE
        AiErrorKind.RATE_LIMIT -> RATE_LIMIT_MESSAGE
        AiErrorKind.NETWORK -> NETWORK_MESSAGE
        AiErrorKind.SERVER -> SERVER_MESSAGE
        AiErrorKind.CANCELLED -> CANCELLED_MESSAGE
        AiErrorKind.UNKNOWN -> UNKNOWN_MESSAGE
    }

    private companion object {
        const val CUSTOM_PROVIDER_ID = "custom"
        const val CUSTOM_PROVIDER_NAME = "自定义"
        const val ROLE_USER = "user"
        const val TEST_PROMPT = "reply OK"

        /** Masked hint prefix; the key itself is never rendered. */
        const val HINT_PREFIX = "••••"
        const val HINT_SUFFIX_LENGTH = 4

        const val TEST_TIMEOUT_MS = 30_000L

        const val MISSING_CONFIG_MESSAGE = "请先填写 Base URL 和模型名"
        const val MISSING_KEY_MESSAGE = "请先填写 API Key"
        const val TIMEOUT_MESSAGE = "连接超时，请检查网络后重试"
        const val AUTH_MESSAGE = "认证失败，请检查 API Key"
        const val RATE_LIMIT_MESSAGE = "请求过于频繁，请稍后再试"
        const val NETWORK_MESSAGE = "网络连接失败，请检查网络"
        const val SERVER_MESSAGE = "服务暂时不可用，请稍后再试"
        const val CANCELLED_MESSAGE = "测试已取消"
        const val UNKNOWN_MESSAGE = "连接失败，请检查配置后重试"

        val PROVIDER_IDS: List<String> = ProviderPresets.all.map { it.id } + CUSTOM_PROVIDER_ID
    }
}
