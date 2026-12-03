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
import com.jacob.answerassistant.data.image.ImageStore
import com.jacob.answerassistant.data.repository.SessionStore
import com.jacob.answerassistant.data.secure.ApiKeyStore
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.data.settings.SettingsStore
import com.jacob.answerassistant.di.IoDispatcher
import com.jacob.answerassistant.overlay.OverlayController
import com.jacob.answerassistant.permission.PermissionStatus
import com.jacob.answerassistant.permission.PermissionStatusProvider
import com.jacob.answerassistant.permission.PermissionTarget
import com.jacob.answerassistant.session.SessionManager
import com.jacob.answerassistant.update.UpdateController
import com.jacob.answerassistant.update.UpdateUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.URI
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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

/** Number of saved history records and the total size of their screenshots. */
data class HistoryUsage(val sessionCount: Int, val bytes: Long)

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
    private val sessionStore: SessionStore,
    private val imageStore: ImageStore,
    private val sessionManager: SessionManager,
    private val overlayController: OverlayController,
    private val permissionStatusProvider: PermissionStatusProvider,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val updateController: UpdateController,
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

    private val _isClearingHistory = MutableStateFlow(false)

    /** True while [clearAllHistory] is running, so the UI can suppress a second clear. */
    val isClearingHistory: StateFlow<Boolean> = _isClearingHistory.asStateFlow()

    private val _clearHistoryFailed = MutableStateFlow(false)

    /** True when the last clear attempt failed; reset by the next attempt. */
    val clearHistoryFailed: StateFlow<Boolean> = _clearHistoryFailed.asStateFlow()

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

    /** Bumped after a successful clear so the usage re-measures even when the rows were gone. */
    private val usageRefresh = MutableStateFlow(0L)

    /**
     * Saved record count and screenshot bytes, refreshed whenever the sessions change or a clear
     * succeeds. A failed screenshot measurement degrades to 0 bytes for that emission instead of
     * throwing: an exception here would end this flow and freeze the record count (T14 review).
     * The sessions flow itself is guarded the same way: a Room failure must not cancel the eager
     * `stateIn` and take the rest of the ViewModel with it (T16 Minor 15).
     */
    val historyUsage: StateFlow<HistoryUsage> =
        combine(
            sessionStore.observeSessions().catch { failure ->
                if (failure is CancellationException) throw failure
                emit(emptyList())
            },
            usageRefresh,
        ) { sessions, _ ->
            val bytes = try {
                imageStore.totalBytes()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                0L
            }
            HistoryUsage(sessions.size, bytes)
        }
            .flowOn(ioDispatcher)
            .stateIn(viewModelScope, SharingStarted.Eagerly, HistoryUsage(0, 0))

    init {
        viewModelScope.launch { refreshKeyHints() }
    }

    /** Saves [key] for [providerId]; a blank value is ignored so the stored key is preserved. */
    fun saveKey(providerId: String, key: String) {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            withContext(ioDispatcher) { keyStore.putKey(providerId, trimmed) }
            refreshKeyHints()
        }
    }

    fun clearKey(providerId: String) {
        viewModelScope.launch {
            withContext(ioDispatcher) { keyStore.removeKey(providerId) }
            refreshKeyHints()
        }
    }

    fun clearAllKeys() {
        viewModelScope.launch {
            withContext(ioDispatcher) { keyStore.clear() }
            refreshKeyHints()
        }
    }

    /**
     * Deletes every history row and screenshot. Single-flight: while a clear is running a
     * second call is ignored. A failure is reported through [clearHistoryFailed], never thrown.
     */
    fun clearAllHistory() {
        if (_isClearingHistory.value) return
        _isClearingHistory.value = true
        _clearHistoryFailed.value = false
        viewModelScope.launch {
            try {
                // Never clear underneath a live stream: it would keep billing and publish an
                // answer for a session that no longer exists (I8). The manager flag, not the
                // published state, covers the window between launch and the first Streaming
                // emission (T18 review F8).
                if (sessionManager.isStreaming) {
                    sessionManager.exitAll()
                    overlayController.dismissPanel()
                }
                sessionStore.clearAll()
                // A retry after a partial clear has no rows left to delete, so the sessions flow
                // does not emit; re-measure explicitly so the row leaves the orphan state.
                usageRefresh.update { it + 1 }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _clearHistoryFailed.value = true
            } finally {
                _isClearingHistory.value = false
            }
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
    fun saveCustom(baseUrl: String, model: String) {
        val normalizedUrl = baseUrl.trim().trimEnd('/')
        val normalizedModel = model.trim()
        val error = customProviderError(normalizedUrl, normalizedModel)
        if (error != null) {
            _customError.value = error
            return
        }
        _customError.value = null
        viewModelScope.launch {
            settingsStore.setCustomProvider(baseUrl = normalizedUrl, model = normalizedModel)
        }
    }

    /**
     * Sends a tiny text-only request to verify the key and model (R56). The stream is cancelled
     * as soon as its first terminal event arrives; the whole attempt has a 30 s timeout.
     */
    fun testConnection(providerId: String, key: String) {
        val config = configFor(providerId)
        if (config == null) {
            _testResult.value = TestResult.Failed(R.string.settings_test_missing_config)
            return
        }
        _testResult.value = TestResult.Testing
        testJob?.cancel()
        testJob = viewModelScope.launch {
            val apiKey = key.trim().ifBlank {
                withContext(ioDispatcher) { keyStore.getKey(providerId) }.orEmpty()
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
        viewModelScope.launch { settingsStore.setDefaultModel(providerId, modelId) }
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
        ProviderPresets.all.firstOrNull { it.id == providerId }?.let { return it }
        if (providerId != CUSTOM_PROVIDER_ID) return null
        val current = settings.value
        val baseUrl = current.customBaseUrl.trim().trimEnd('/')
        val model = current.customModel.trim()
        if (baseUrl.isEmpty() || model.isEmpty()) return null
        return ProviderPresets.custom(CUSTOM_PROVIDER_NAME, baseUrl, model)
    }

    private suspend fun refreshKeyHints() {
        val hints = withContext(ioDispatcher) {
            PROVIDER_IDS.associateWith { providerId ->
                keyStore.getKey(providerId)
                    ?.takeIf { it.isNotBlank() }
                    ?.let(::maskKeyHint)
            }
        }
        _keyHints.value = hints
    }

    /**
     * Masks a stored key: `••••` plus its last four characters. A key of four characters or
     * fewer gets the fixed mask only, so no character of it is ever shown.
     */
    private fun maskKeyHint(key: String): String =
        if (key.length <= HINT_SUFFIX_LENGTH) {
            HINT_PREFIX
        } else {
            HINT_PREFIX + key.takeLast(HINT_SUFFIX_LENGTH)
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

        val PROVIDER_IDS: List<String> = ProviderPresets.all.map { it.id } + CUSTOM_PROVIDER_ID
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
