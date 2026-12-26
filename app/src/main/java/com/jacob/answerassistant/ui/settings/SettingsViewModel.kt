package com.jacob.answerassistant.ui.settings

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jacob.answerassistant.R
import com.jacob.answerassistant.ai.AiClient
import com.jacob.answerassistant.ai.AiErrorKind
import com.jacob.answerassistant.ai.ChatMessage
import com.jacob.answerassistant.ai.ChatStreamEvent
import com.jacob.answerassistant.ai.ProviderConfig
import com.jacob.answerassistant.ai.ProviderPresets
import com.jacob.answerassistant.data.secure.ApiKeyStore
import com.jacob.answerassistant.data.secure.apiKeyId
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.data.settings.SettingsStore
import com.jacob.answerassistant.di.IoDispatcher
import com.jacob.answerassistant.permission.PermissionStatus
import com.jacob.answerassistant.permission.PermissionStatusProvider
import com.jacob.answerassistant.permission.PermissionTarget
import com.jacob.answerassistant.update.UpdateController
import com.jacob.answerassistant.update.UpdateUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.URI
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** State of the manual provider connection test (R56). */
sealed interface TestResult {
    data object Idle : TestResult
    data object Testing : TestResult
    data object Ok : TestResult

    /** [messageRes] is rendered by the screen through `stringResource`; no UI text lives here. */
    data class Failed(@StringRes val messageRes: Int) : TestResult
}

/**
 * Backs the settings screen: the built-in provider and the custom provider (R52, R55), the
 * connection test, quick mode and theme. Keys are written through [ApiKeyStore] and only ever
 * exposed as a masked hint; the full key never leaves the store (R23).
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val keyStore: ApiKeyStore,
    private val settingsStore: SettingsStore,
    private val aiClient: AiClient,
    private val permissionStatusProvider: PermissionStatusProvider,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val updateController: UpdateController,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    /** The only built-in provider the prototype's two-tile grid offers. */
    val builtInProvider: ProviderConfig = ProviderPresets.deepSeek

    private val _testResult = MutableStateFlow<TestResult>(TestResult.Idle)
    val testResult: StateFlow<TestResult> = _testResult.asStateFlow()

    private val keyRevision = MutableStateFlow(0L)
    // Acquire before dispatching to IO so a later test or clear cannot overtake a save.
    private val keyAccess = Mutex()

    private suspend fun <T> withKeys(operation: () -> T): T =
        keyAccess.withLock { withContext(ioDispatcher) { operation() } }

    /** Index hints by the same destination as the key, even during a DataStore update. */
    val keyHints: StateFlow<Map<String, String?>> = combine(
        settings.map { it.customBaseUrl }.distinctUntilChanged(),
        keyRevision,
    ) { address, _ ->
        withKeys {
            PROVIDER_IDS.map { apiKeyId(it, address) }.associateWith { id ->
                keyStore.getKey(id)?.takeIf { it.isNotBlank() }?.let(::maskKeyHint)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private var testJob: Job? = null

    /** Latest system permission snapshot; refreshed when the settings screen resumes (I10). */
    private val _permissionStatus = MutableStateFlow(permissionStatusProvider.status())
    val permissionStatus: StateFlow<PermissionStatus> = _permissionStatus.asStateFlow()

    /** Shared with the app-level startup check, so the screen sees the same state. */
    val updateState: StateFlow<UpdateUiState> = updateController.state

    /** A manual tap always checks; the startup check is throttled inside the controller. */
    fun checkForUpdates(manual: Boolean) {
        viewModelScope.launch { updateController.check(manual) }
    }

    /** Downloads the available release and hands it to the system installer. */
    fun downloadAndInstall() {
        viewModelScope.launch { updateController.downloadAndInstall() }
    }

    // The screen awaits these writes for feedback, but navigating away must not interrupt a save.
    fun saveKey(providerId: String, key: String) = viewModelScope.async {
        val config = configFor(providerId) ?: return@async
        persistKey(config, key)
    }

    fun saveCustomKey(baseUrl: String, model: String, key: String) = viewModelScope.async {
        val config = validatedCustom(baseUrl, model) ?: return@async
        persistKey(config, key, selectCustom = true)
    }

    private suspend fun persistKey(config: ProviderConfig, key: String, selectCustom: Boolean = false) {
        val trimmed = key.trim()
        keyAccess.withLock {
            if (trimmed.isNotEmpty()) {
                val id = apiKeyId(config.id, config.baseUrl)
                withContext(ioDispatcher) { keyStore.putKey(id, trimmed) }
                keyRevision.update { it + 1 }
            }
            if (selectCustom) {
                settingsStore.setCustomProvider(config.baseUrl, config.model, select = true)
            }
        }
    }

    fun clearAllKeys() {
        viewModelScope.launch {
            withKeys { keyStore.clear() }
            keyRevision.update { it + 1 }
        }
    }

    private val _customError = MutableStateFlow<Int?>(null)

    /** Inline error for the custom endpoint form; null after a successful save (M2). */
    val customError: StateFlow<Int?> = _customError.asStateFlow()

    /**
     * Persists the custom provider endpoint and model, normalized the same way as [SettingsStore].
     * Invalid input is rejected with an inline error and never persisted: the manifest forbids
     * cleartext traffic, so an `http://` or malformed base URL would otherwise fail at request time
     * with no feedback (M2).
     */
    fun saveCustom(baseUrl: String, model: String) = saveCustomKey(baseUrl, model, "")

    private fun validatedCustom(baseUrl: String, model: String): ProviderConfig? {
        val normalizedUrl = baseUrl.trim().trimEnd('/')
        val normalizedModel = model.trim()
        val error = customProviderError(normalizedUrl, normalizedModel)
        _customError.value = error
        if (error != null) return null
        return ProviderPresets.custom(CUSTOM_PROVIDER_NAME, normalizedUrl, normalizedModel)
    }

    fun testCustomConnection(baseUrl: String, model: String, key: String) =
        testConnection(validatedCustom(baseUrl, model), key)

    /**
     * Sends a tiny text-only request to verify the key and model (R56). The stream is cancelled
     * as soon as its first terminal event arrives; the whole attempt has a 30 s timeout.
     */
    fun testConnection(providerId: String, key: String) = testConnection(configFor(providerId), key)

    private fun testConnection(config: ProviderConfig?, key: String) {
        testJob?.cancel()
        if (config == null) {
            _testResult.value = TestResult.Failed(R.string.settings_test_missing_config)
            return
        }
        _testResult.value = TestResult.Testing
        testJob = viewModelScope.launch {
            val apiKey = key.trim().ifBlank {
                withKeys { keyStore.getKey(apiKeyId(config.id, config.baseUrl)) }.orEmpty()
            }
            if (apiKey.isBlank()) {
                _testResult.value = TestResult.Failed(R.string.settings_test_missing_key)
                return@launch
            }
            // Distinguish a timeout (block cancelled) from a stream that ended without a
            // terminal event (block returned null).
            var stoppedByTimeout = true
            val terminal = withTimeoutOrNull(TEST_TIMEOUT_MS) {
                val event = aiClient.stream(
                    config = config,
                    apiKey = apiKey,
                    messages = listOf(ChatMessage(ROLE_USER, TEST_PROMPT)),
                    quickMode = true,
                ).firstOrNull { event ->
                    event is ChatStreamEvent.Content ||
                        event == ChatStreamEvent.Done ||
                        event is ChatStreamEvent.Failure
                }
                stoppedByTimeout = false
                event
            }
            _testResult.value = when {
                stoppedByTimeout -> TestResult.Failed(R.string.settings_test_timeout)
                terminal == null -> TestResult.Failed(R.string.settings_test_no_response)
                terminal is ChatStreamEvent.Failure ->
                    TestResult.Failed(messageResFor(terminal.kind))
                else -> TestResult.Ok
            }
        }
    }

    fun selectProvider(providerId: String, modelId: String) {
        viewModelScope.launch {
            keyAccess.withLock { settingsStore.setDefaultModel(providerId, modelId) }
        }
    }

    fun setQuickMode(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setQuickMode(enabled) }
    }

    fun setTheme(followSystem: Boolean, dark: Boolean) {
        viewModelScope.launch { settingsStore.setTheme(followSystem, dark) }
    }

    /** Re-reads the system grants when the settings screen returns to the foreground (I10). */
    fun refreshPermissions() {
        _permissionStatus.value = permissionStatusProvider.status()
    }

    /** Opens the system page for [target]; the row works even when already granted. */
    fun openPermissionSettings(target: PermissionTarget) {
        permissionStatusProvider.openSettings(target)
    }

    private fun configFor(providerId: String): ProviderConfig? {
        if (providerId == builtInProvider.id) return builtInProvider
        if (providerId != CUSTOM_PROVIDER_ID) return null
        val current = settings.value
        val baseUrl = current.customBaseUrl.trim().trimEnd('/')
        val model = current.customModel.trim()
        if (baseUrl.isEmpty() || model.isEmpty()) return null
        return ProviderPresets.custom(CUSTOM_PROVIDER_NAME, baseUrl, model)
    }

    /** Never expose the entire secret, including for a short key with a standard prefix. */
    private fun maskKeyHint(key: String): String {
        val prefix = if (key.startsWith("sk-")) "sk-" else ""
        if (key.length - prefix.length <= HINT_SUFFIX_LENGTH) return HINT_PREFIX
        return prefix + HINT_PREFIX + key.takeLast(HINT_SUFFIX_LENGTH)
    }

    @StringRes
    private fun messageResFor(kind: AiErrorKind): Int = when (kind) {
        AiErrorKind.AUTH -> R.string.settings_test_auth_failed
        AiErrorKind.RATE_LIMIT -> R.string.settings_test_rate_limited
        AiErrorKind.NETWORK -> R.string.settings_test_network_failed
        AiErrorKind.SERVER -> R.string.settings_test_server_error
        AiErrorKind.CANCELLED -> R.string.settings_test_cancelled
        AiErrorKind.UNKNOWN -> R.string.settings_test_unknown_error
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

        val PROVIDER_IDS: List<String> = listOf(ProviderPresets.deepSeek.id, CUSTOM_PROVIDER_ID)
    }
}

/**
 * Validates a normalized custom endpoint. Returns the inline error resource, or null when the
 * values may be saved. Only `https` is accepted because `usesCleartextTraffic` is false (M2).
 */
@StringRes
internal fun customProviderError(baseUrl: String, model: String): Int? {
    val uri = runCatching { URI(baseUrl) }.getOrNull()
    if (uri == null || uri.scheme.isNullOrBlank() || uri.host.isNullOrBlank()) {
        return R.string.settings_custom_error_invalid_url
    }
    if (!uri.scheme.equals("https", ignoreCase = true)) {
        return R.string.settings_custom_error_https_required
    }
    if (model.isBlank()) {
        return R.string.settings_custom_error_model_required
    }
    return null
}
