package com.jacob.answerassistant.ui.settings

import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.R
import com.jacob.answerassistant.ai.AiClient
import com.jacob.answerassistant.ai.AiErrorKind
import com.jacob.answerassistant.ai.ChatMessage
import com.jacob.answerassistant.ai.ChatStreamEvent
import com.jacob.answerassistant.ai.ProviderConfig
import com.jacob.answerassistant.data.db.SessionEntity
import com.jacob.answerassistant.data.image.ImageStore
import com.jacob.answerassistant.data.repository.SessionStore
import com.jacob.answerassistant.data.secure.ApiKeyStore
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.data.settings.SettingsStore
import com.jacob.answerassistant.overlay.OverlayController
import com.jacob.answerassistant.permission.PermissionStatus
import com.jacob.answerassistant.permission.PermissionStatusProvider
import com.jacob.answerassistant.permission.PermissionTarget
import com.jacob.answerassistant.session.SessionManager
import com.jacob.answerassistant.session.SessionState
import com.jacob.answerassistant.update.ApkInstaller
import com.jacob.answerassistant.update.InstallResult
import com.jacob.answerassistant.update.UpdateCheckStore
import com.jacob.answerassistant.update.UpdateChecker
import com.jacob.answerassistant.update.UpdateController
import com.jacob.answerassistant.update.UpdateInfo
import com.jacob.answerassistant.update.UpdateUiState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Clock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Behavior of the settings screen's ViewModel: key persistence and masking, connection-test error
 * mapping, provider selection, quick mode, theme and the custom provider (R52, R55, R56).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    class MainDispatcherRule(
        val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
    ) : TestWatcher() {
        override fun starting(description: Description) {
            Dispatchers.setMain(dispatcher)
        }

        override fun finished(description: Description) {
            Dispatchers.resetMain()
        }
    }

    private val settingsState = MutableStateFlow(AppSettings())
    private val keyStore = FakeApiKeyStore()
    private val settingsStore = fakeSettingsStore()

    private val sessions = MutableStateFlow<List<SessionEntity>>(emptyList())
    private var screenshotBytes = 0L
    private val sessionStore: SessionStore = mockk<SessionStore>(relaxed = true).also { store ->
        every { store.observeSessions() } returns sessions
    }
    private val imageStore: ImageStore = mockk<ImageStore>(relaxed = true).also { store ->
        coEvery { store.totalBytes() } answers { screenshotBytes }
    }
    private val sessionManager = mockk<SessionManager>(relaxed = true)
    private val overlay = mockk<OverlayController>(relaxed = true)
    private val permissionProvider = FakePermissionStatusProvider()
    private val sessionState = MutableStateFlow<SessionState>(SessionState.Idle)

    private val updateChecker = mockk<UpdateChecker>(relaxed = true)
    private val updateCheckStore = FakeUpdateCheckStore()
    private val updateInstaller = FakeUpdateInstaller()
    private val updateController = UpdateController(
        checker = updateChecker,
        installer = updateInstaller,
        checkStore = updateCheckStore,
        clock = Clock.systemUTC(),
    )
    private val updateInfo = UpdateInfo(
        versionName = "0.2.0",
        releaseNotes = "notes",
        apkUrl = "https://github.com/JacobHu0723/answer-assistant/releases/download/v0.2.0/app.apk",
        apkSize = 100L,
    )

    init {
        every { sessionManager.state } returns sessionState
    }

    private fun session(id: String) = SessionEntity(
        id = id,
        createdAt = 0,
        updatedAt = 0,
        source = "screen",
        imagePath = "history/$id.webp",
        title = id,
        modelId = "deepseek",
    )

    private fun fakeSettingsStore(): SettingsStore {
        val store = mockk<SettingsStore>(relaxed = true)
        every { store.settings } returns settingsState
        coEvery { store.setDefaultModel(any(), any()) } answers {
            settingsState.value = settingsState.value.copy(
                defaultProviderId = firstArg(),
                defaultModelId = secondArg(),
            )
        }
        coEvery { store.setQuickMode(any()) } answers {
            settingsState.value = settingsState.value.copy(quickMode = firstArg())
        }
        coEvery { store.setTheme(any(), any()) } answers {
            settingsState.value = settingsState.value.copy(
                followSystemTheme = firstArg(),
                darkTheme = secondArg(),
            )
        }
        coEvery { store.setCustomProvider(any(), any()) } answers {
            settingsState.value = settingsState.value.copy(
                customBaseUrl = firstArg(),
                customModel = secondArg(),
            )
        }
        return store
    }

    private fun newViewModel(
        client: AiClient = FakeAiClient(),
        imageStore: ImageStore = this.imageStore,
        sessionStore: SessionStore = this.sessionStore,
        permissionProvider: FakePermissionStatusProvider = this.permissionProvider,
        updateController: UpdateController = this.updateController,
    ): SettingsViewModel =
        SettingsViewModel(
            keyStore = keyStore,
            settingsStore = settingsStore,
            aiClient = client,
            sessionStore = sessionStore,
            imageStore = imageStore,
            sessionManager = sessionManager,
            overlayController = overlay,
            permissionStatusProvider = permissionProvider,
            ioDispatcher = mainDispatcherRule.dispatcher,
            updateController = updateController,
        )

    @Test
    fun save_key_encrypts_and_updates_default_model() = runTest {
        val vm = newViewModel()

        vm.saveKey("deepseek", "sk-x")
        vm.selectProvider("deepseek", "deepseek-flash")

        assertThat(settingsStore.settings.first().defaultModelId).isEqualTo("deepseek-flash")
        assertThat(keyStore.getKey("deepseek")).isEqualTo("sk-x")
    }

    @Test
    fun saved_key_hint_shows_only_the_last_four_characters() = runTest {
        val vm = newViewModel()

        vm.saveKey("deepseek", "sk-secret-1234")

        assertThat(vm.keyHints.value["deepseek"]).isEqualTo("••••1234")
    }

    @Test
    fun a_short_key_is_masked_without_revealing_any_character() = runTest {
        val vm = newViewModel()

        vm.saveKey("deepseek", "abc")
        assertThat(vm.keyHints.value["deepseek"]).isEqualTo("••••")

        vm.saveKey("deepseek", "abcde")
        assertThat(vm.keyHints.value["deepseek"]).isEqualTo("••••bcde")
    }

    @Test
    fun clearing_a_key_removes_it_and_its_hint() = runTest {
        val vm = newViewModel()
        vm.saveKey("deepseek", "sk-secret-1234")

        vm.clearKey("deepseek")

        assertThat(keyStore.getKey("deepseek")).isNull()
        assertThat(vm.keyHints.value["deepseek"]).isNull()
    }

    @Test
    fun clear_all_keys_removes_every_key() = runTest {
        keyStore.putKey("deepseek", "sk-a")
        keyStore.putKey("zhipu", "sk-b")
        val vm = newViewModel()

        vm.clearAllKeys()

        assertThat(keyStore.getKey("deepseek")).isNull()
        assertThat(keyStore.getKey("zhipu")).isNull()
        assertThat(vm.keyHints.value.values).containsExactly(null, null, null, null)
    }

    @Test
    fun test_connection_maps_401_to_an_auth_error() = runTest {
        val vm = newViewModel(
            FakeAiClient { flowOf(ChatStreamEvent.Failure(AiErrorKind.AUTH, "401 Unauthorized")) },
        )

        vm.testConnection("deepseek", "sk-x")

        assertThat(vm.testResult.value)
            .isEqualTo(TestResult.Failed(R.string.settings_test_auth_failed))
    }

    @Test
    fun test_connection_maps_network_and_rate_limit_failures() = runTest {
        val network = newViewModel(
            FakeAiClient { flowOf(ChatStreamEvent.Failure(AiErrorKind.NETWORK, "boom")) },
        )
        network.testConnection("deepseek", "sk-x")
        assertThat(network.testResult.value)
            .isEqualTo(TestResult.Failed(R.string.settings_test_network_failed))

        val rateLimited = newViewModel(
            FakeAiClient { flowOf(ChatStreamEvent.Failure(AiErrorKind.RATE_LIMIT, "429")) },
        )
        rateLimited.testConnection("deepseek", "sk-x")
        assertThat(rateLimited.testResult.value)
            .isEqualTo(TestResult.Failed(R.string.settings_test_rate_limited))
    }

    @Test
    fun test_connection_maps_server_cancelled_and_unknown_failures() = runTest {
        val server = newViewModel(
            FakeAiClient { flowOf(ChatStreamEvent.Failure(AiErrorKind.SERVER, "500")) },
        )
        server.testConnection("deepseek", "sk-x")
        assertThat(server.testResult.value)
            .isEqualTo(TestResult.Failed(R.string.settings_test_server_error))

        val cancelled = newViewModel(
            FakeAiClient { flowOf(ChatStreamEvent.Failure(AiErrorKind.CANCELLED, "stop")) },
        )
        cancelled.testConnection("deepseek", "sk-x")
        assertThat(cancelled.testResult.value)
            .isEqualTo(TestResult.Failed(R.string.settings_test_cancelled))

        val unknown = newViewModel(
            FakeAiClient { flowOf(ChatStreamEvent.Failure(AiErrorKind.UNKNOWN, "???")) },
        )
        unknown.testConnection("deepseek", "sk-x")
        assertThat(unknown.testResult.value)
            .isEqualTo(TestResult.Failed(R.string.settings_test_unknown_error))
    }

    @Test
    fun test_connection_success_sets_ok() = runTest {
        val client = FakeAiClient { flowOf(ChatStreamEvent.Content("OK")) }
        val vm = newViewModel(client)

        vm.testConnection("deepseek", "sk-x")

        assertThat(vm.testResult.value).isEqualTo(TestResult.Ok)
        val config = client.lastConfig!!
        assertThat(config.id).isEqualTo("deepseek")
        assertThat(client.lastApiKey).isEqualTo("sk-x")
        assertThat(client.lastQuickMode).isTrue()
        assertThat(client.lastMessages).containsExactly(ChatMessage("user", "reply OK"))
    }

    @Test
    fun test_connection_times_out_without_a_terminal_event() = runTest {
        val vm = newViewModel(FakeAiClient { flow { awaitCancellation() } })

        vm.testConnection("deepseek", "sk-x")
        assertThat(vm.testResult.value).isEqualTo(TestResult.Testing)

        mainDispatcherRule.dispatcher.scheduler.advanceTimeBy(30_001)

        assertThat(vm.testResult.value)
            .isEqualTo(TestResult.Failed(R.string.settings_test_timeout))
    }

    @Test
    fun test_connection_without_a_terminal_event_reports_no_response() = runTest {
        val vm = newViewModel(FakeAiClient { emptyFlow() })

        vm.testConnection("deepseek", "sk-x")

        assertThat(vm.testResult.value)
            .isEqualTo(TestResult.Failed(R.string.settings_test_no_response))
    }

    @Test
    fun test_connection_uses_the_saved_key_when_the_field_is_blank() = runTest {
        keyStore.putKey("zhipu", "sk-saved")
        val client = FakeAiClient()
        val vm = newViewModel(client)

        vm.testConnection("zhipu", "   ")

        assertThat(vm.testResult.value).isEqualTo(TestResult.Ok)
        assertThat(client.lastApiKey).isEqualTo("sk-saved")
    }

    @Test
    fun test_connection_without_a_key_fails_without_calling_the_client() = runTest {
        val client = FakeAiClient()
        val vm = newViewModel(client)

        vm.testConnection("bailian", "")

        assertThat(vm.testResult.value)
            .isEqualTo(TestResult.Failed(R.string.settings_test_missing_key))
        assertThat(client.calls).isEqualTo(0)
    }

    @Test
    fun test_result_is_replaced_by_the_next_attempt() = runTest {
        var call = 0
        val client = FakeAiClient {
            call++
            if (call == 1) {
                flowOf(ChatStreamEvent.Failure(AiErrorKind.SERVER, "500"))
            } else {
                flowOf(ChatStreamEvent.Done)
            }
        }
        val vm = newViewModel(client)
        vm.testConnection("deepseek", "sk-x")
        assertThat(vm.testResult.value)
            .isEqualTo(TestResult.Failed(R.string.settings_test_server_error))

        vm.testConnection("deepseek", "sk-x")

        assertThat(vm.testResult.value).isEqualTo(TestResult.Ok)
    }

    @Test
    fun custom_connection_uses_the_normalized_custom_config() = runTest {
        settingsState.value = AppSettings(
            defaultProviderId = "custom",
            defaultModelId = "qwen4-max",
            customBaseUrl = "  https://ws.example.com/compatible-mode/v1/  ",
            customModel = "  qwen4-max  ",
        )
        val client = FakeAiClient()
        val vm = newViewModel(client)

        vm.testConnection("custom", "sk-custom")

        val config = client.lastConfig!!
        assertThat(config.id).isEqualTo("custom")
        assertThat(config.baseUrl).isEqualTo("https://ws.example.com/compatible-mode/v1")
        assertThat(config.model).isEqualTo("qwen4-max")
        assertThat(client.lastApiKey).isEqualTo("sk-custom")
    }

    @Test
    fun custom_connection_without_configuration_fails() = runTest {
        val client = FakeAiClient()
        val vm = newViewModel(client)

        vm.testConnection("custom", "sk-custom")

        assertThat(vm.testResult.value)
            .isEqualTo(TestResult.Failed(R.string.settings_test_missing_config))
        assertThat(client.calls).isEqualTo(0)
    }

    @Test
    fun saving_custom_provider_persists_normalized_values_and_exposes_it() = runTest {
        val vm = newViewModel()

        vm.saveCustom("  https://ws.example.com/v1/  ", "  qwen4-max  ")

        val settings = settingsStore.settings.first()
        assertThat(settings.customBaseUrl).isEqualTo("https://ws.example.com/v1")
        assertThat(settings.customModel).isEqualTo("qwen4-max")
        assertThat(vm.providers.map { it.id }).contains("custom")
    }

    @Test
    fun custom_provider_rejects_a_cleartext_base_url_without_saving_it() = runTest {
        val vm = newViewModel()

        vm.saveCustom("http://ws.example.com/v1", "qwen4-max")

        assertThat(vm.customError.value)
            .isEqualTo(R.string.settings_custom_error_https_required)
        coVerify(exactly = 0) { settingsStore.setCustomProvider(any(), any()) }
        assertThat(settingsStore.settings.first().customBaseUrl).isEmpty()
    }

    @Test
    fun custom_provider_rejects_a_malformed_address_without_saving_it() = runTest {
        val vm = newViewModel()

        vm.saveCustom("not a url", "qwen4-max")

        assertThat(vm.customError.value)
            .isEqualTo(R.string.settings_custom_error_invalid_url)
        coVerify(exactly = 0) { settingsStore.setCustomProvider(any(), any()) }
        assertThat(settingsStore.settings.first().customBaseUrl).isEmpty()
    }

    @Test
    fun custom_provider_requires_a_non_blank_model() = runTest {
        val vm = newViewModel()

        vm.saveCustom("https://ws.example.com/v1", "   ")

        assertThat(vm.customError.value)
            .isEqualTo(R.string.settings_custom_error_model_required)
        coVerify(exactly = 0) { settingsStore.setCustomProvider(any(), any()) }
        assertThat(settingsStore.settings.first().customModel).isEmpty()
    }

    @Test
    fun a_valid_custom_provider_is_saved_and_clears_the_previous_error() = runTest {
        val vm = newViewModel()
        vm.saveCustom("ftp://ws.example.com/v1", "qwen4-max")
        assertThat(vm.customError.value).isNotNull()

        vm.saveCustom("  https://ws.example.com/v1/  ", "  qwen4-max  ")

        assertThat(vm.customError.value).isNull()
        val settings = settingsStore.settings.first()
        assertThat(settings.customBaseUrl).isEqualTo("https://ws.example.com/v1")
        assertThat(settings.customModel).isEqualTo("qwen4-max")
    }

    @Test
    fun providers_omit_custom_until_it_is_fully_configured() = runTest {
        val vm = newViewModel()

        assertThat(vm.providers.map { it.id }).containsExactly("deepseek", "zhipu", "bailian")

        vm.saveCustom("https://ws.example.com/v1", "")

        assertThat(vm.providers.map { it.id }).containsExactly("deepseek", "zhipu", "bailian")
    }

    @Test
    fun select_provider_persists_the_provider_and_model() = runTest {
        val vm = newViewModel()

        vm.selectProvider("bailian", "qwen4-max")

        val settings = settingsStore.settings.first()
        assertThat(settings.defaultProviderId).isEqualTo("bailian")
        assertThat(settings.defaultModelId).isEqualTo("qwen4-max")
    }

    @Test
    fun quick_mode_setting_is_persisted() = runTest {
        val vm = newViewModel()

        vm.setQuickMode(true)

        assertThat(settingsStore.settings.first().quickMode).isTrue()
    }

    @Test
    fun theme_selection_is_persisted() = runTest {
        val vm = newViewModel()

        vm.setTheme(followSystem = false, dark = true)

        val settings = settingsStore.settings.first()
        assertThat(settings.followSystemTheme).isFalse()
        assertThat(settings.darkTheme).isTrue()
    }

    @Test
    fun permission_status_loads_granted_partial_and_none_from_the_provider() = runTest {
        permissionProvider.current = PermissionStatus(
            overlayGranted = true,
            notificationsEnabled = true,
            batteryOptimizationIgnored = true,
        )
        val vm = newViewModel()
        assertThat(vm.permissionStatus.value)
            .isEqualTo(PermissionStatus(true, true, true))

        permissionProvider.current = PermissionStatus(
            overlayGranted = true,
            notificationsEnabled = false,
            batteryOptimizationIgnored = false,
        )
        vm.refreshPermissions()
        assertThat(vm.permissionStatus.value)
            .isEqualTo(PermissionStatus(true, false, false))

        permissionProvider.current = PermissionStatus(
            overlayGranted = false,
            notificationsEnabled = false,
            batteryOptimizationIgnored = false,
        )
        vm.refreshPermissions()
        assertThat(vm.permissionStatus.value)
            .isEqualTo(PermissionStatus(false, false, false))
    }

    @Test
    fun permission_rows_open_the_matching_system_page() = runTest {
        val vm = newViewModel()

        vm.openPermissionSettings(PermissionTarget.OVERLAY)
        vm.openPermissionSettings(PermissionTarget.NOTIFICATIONS)
        vm.openPermissionSettings(PermissionTarget.BATTERY)

        assertThat(permissionProvider.opened)
            .containsExactly(
                PermissionTarget.OVERLAY,
                PermissionTarget.NOTIFICATIONS,
                PermissionTarget.BATTERY,
            )
            .inOrder()
    }

    @Test
    fun history_usage_reflects_session_count_and_screenshot_bytes() = runTest {
        sessions.value = listOf(session("a"), session("b"))
        screenshotBytes = 2_400_000L

        val vm = newViewModel()
        advanceUntilIdle()

        assertThat(vm.historyUsage.value).isEqualTo(HistoryUsage(2, 2_400_000L))
    }

    @Test
    fun clear_all_history_runs_once_and_resets_usage() = runTest {
        sessions.value = listOf(session("a"), session("b"), session("c"))
        screenshotBytes = 2_400_000L
        var calls = 0
        val gate = CompletableDeferred<Unit>()
        coEvery { sessionStore.clearAll() } coAnswers {
            calls++
            sessions.value = emptyList()
            screenshotBytes = 0L
            gate.await()
        }
        val vm = newViewModel()
        advanceUntilIdle()
        assertThat(vm.historyUsage.value).isEqualTo(HistoryUsage(3, 2_400_000L))

        vm.clearAllHistory()
        vm.clearAllHistory()

        assertThat(calls).isEqualTo(1)
        assertThat(vm.isClearingHistory.value).isTrue()

        gate.complete(Unit)
        advanceUntilIdle()

        assertThat(vm.isClearingHistory.value).isFalse()
        assertThat(vm.historyUsage.value).isEqualTo(HistoryUsage(0, 0))
    }

    @Test
    fun clear_all_history_stops_an_active_stream_and_dismisses_the_panel_first() = runTest {
        sessions.value = listOf(session("a"))
        // The manager flag is set before the first Streaming state is published; clear-all must
        // key off it so that window is not missed (T18 review F8).
        every { sessionManager.isStreaming } returns true

        val vm = newViewModel()
        vm.clearAllHistory()
        advanceUntilIdle()

        verify { sessionManager.exitAll() }
        verify { overlay.dismissPanel() }
        coVerify { sessionStore.clearAll() }
        assertThat(vm.clearHistoryFailed.value).isFalse()
    }

    @Test
    fun clear_all_history_failure_is_reported_without_crashing() = runTest {
        sessions.value = listOf(session("a"))
        coEvery { sessionStore.clearAll() } throws IllegalStateException("boom")
        val vm = newViewModel()

        vm.clearAllHistory()
        advanceUntilIdle()

        assertThat(vm.clearHistoryFailed.value).isTrue()
        assertThat(vm.isClearingHistory.value).isFalse()

        coEvery { sessionStore.clearAll() } returns Unit
        vm.clearAllHistory()
        advanceUntilIdle()

        assertThat(vm.clearHistoryFailed.value).isFalse()
    }

    @Test
    fun history_usage_degrades_to_zero_bytes_when_the_screenshot_measurement_fails() = runTest {
        sessions.value = listOf(session("a"), session("b"))
        val failingImageStore = mockk<ImageStore>(relaxed = true)
        coEvery { failingImageStore.totalBytes() } throws IllegalStateException("boom")

        val vm = newViewModel(imageStore = failingImageStore)
        advanceUntilIdle()

        assertThat(vm.historyUsage.value).isEqualTo(HistoryUsage(2, 0L))

        // The flow keeps collecting after the failure instead of completing with a stale count.
        sessions.value = listOf(session("c"))
        advanceUntilIdle()
        assertThat(vm.historyUsage.value).isEqualTo(HistoryUsage(1, 0L))
    }

    @Test
    fun history_usage_degrades_to_zero_when_the_sessions_flow_fails() = runTest {
        val failingStore = mockk<SessionStore>(relaxed = true)
        every { failingStore.observeSessions() } returns flow {
            throw IllegalStateException("room closed")
        }

        val vm = newViewModel(sessionStore = failingStore)
        advanceUntilIdle()

        assertThat(vm.historyUsage.value).isEqualTo(HistoryUsage(0, 0))

        // The ViewModel must stay alive after the flow failure: a later clear still works.
        coEvery { failingStore.clearAll() } returns Unit
        vm.clearAllHistory()
        advanceUntilIdle()

        coVerify { failingStore.clearAll() }
        assertThat(vm.clearHistoryFailed.value).isFalse()
        assertThat(vm.isClearingHistory.value).isFalse()
    }

    @Test
    fun a_partial_clear_that_left_screenshots_can_be_retried() = runTest {
        sessions.value = listOf(session("a"))
        screenshotBytes = 4_096L
        // The first attempt deletes the rows and then fails while deleting screenshots.
        coEvery { sessionStore.clearAll() } coAnswers {
            sessions.value = emptyList()
            throw IllegalStateException("screenshots")
        }
        val vm = newViewModel()
        advanceUntilIdle()
        assertThat(vm.historyUsage.value).isEqualTo(HistoryUsage(1, 4_096L))

        vm.clearAllHistory()
        advanceUntilIdle()

        assertThat(vm.clearHistoryFailed.value).isTrue()
        assertThat(vm.historyUsage.value).isEqualTo(HistoryUsage(0, 4_096L))

        // The orphaned screenshots remain, so a retry can still clear them.
        coEvery { sessionStore.clearAll() } coAnswers { screenshotBytes = 0L }
        vm.clearAllHistory()
        advanceUntilIdle()

        assertThat(vm.clearHistoryFailed.value).isFalse()
        assertThat(vm.historyUsage.value).isEqualTo(HistoryUsage(0, 0L))
    }

    @Test
    fun a_manual_update_check_exposes_the_available_release() = runTest {
        coEvery { updateChecker.check() } returns UpdateChecker.Result.Available(updateInfo)
        val vm = newViewModel()

        vm.checkForUpdates(manual = true)

        assertThat(vm.updateState.value).isEqualTo(UpdateUiState.Available(updateInfo))
    }

    @Test
    fun download_and_install_starts_the_shared_install_flow() = runTest {
        coEvery { updateChecker.check() } returns UpdateChecker.Result.Available(updateInfo)
        val vm = newViewModel()
        vm.checkForUpdates(manual = true)

        vm.downloadAndInstall()

        assertThat(updateInstaller.calls).isEqualTo(1)
        assertThat(vm.updateState.value).isEqualTo(UpdateUiState.Installing)
    }

    private class FakeUpdateCheckStore : UpdateCheckStore {
        private var recorded: Long? = null

        override fun lastCheckAt(): Long? = recorded

        override fun recordCheck(at: Long) {
            recorded = at
        }
    }

    private class FakeUpdateInstaller : ApkInstaller {
        var calls = 0
            private set

        override suspend fun downloadAndInstall(
            info: UpdateInfo,
            onProgress: (Int) -> Unit,
        ): InstallResult {
            calls++
            onProgress(100)
            return InstallResult.AwaitingConfirmation
        }
    }

    private class FakePermissionStatusProvider(
        var current: PermissionStatus = PermissionStatus(false, false, false),
    ) : PermissionStatusProvider {
        val opened = mutableListOf<PermissionTarget>()

        override fun status(): PermissionStatus = current

        override fun openSettings(target: PermissionTarget) {
            opened += target
        }
    }

    private class FakeApiKeyStore : ApiKeyStore {
        private val keys = linkedMapOf<String, String>()

        override fun getKey(providerId: String): String? = keys[providerId]

        override fun putKey(providerId: String, key: String) {
            keys[providerId] = key
        }

        override fun removeKey(providerId: String) {
            keys.remove(providerId)
        }

        override fun clear() {
            keys.clear()
        }
    }

    private class FakeAiClient(
        private val events: (ProviderConfig) -> Flow<ChatStreamEvent> = { flowOf(ChatStreamEvent.Done) },
    ) : AiClient {
        var calls = 0
            private set
        var lastConfig: ProviderConfig? = null
            private set
        var lastApiKey: String? = null
            private set
        var lastMessages: List<ChatMessage> = emptyList()
            private set
        var lastQuickMode: Boolean? = null
            private set

        override fun stream(
            config: ProviderConfig,
            apiKey: String,
            messages: List<ChatMessage>,
            quickMode: Boolean,
        ): Flow<ChatStreamEvent> {
            calls++
            lastConfig = config
            lastApiKey = apiKey
            lastMessages = messages
            lastQuickMode = quickMode
            return events(config)
        }
    }
}
