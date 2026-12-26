package com.jacob.answerassistant.ui.settings

import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.R
import com.jacob.answerassistant.ai.AiClient
import com.jacob.answerassistant.ai.AiErrorKind
import com.jacob.answerassistant.ai.ChatMessage
import com.jacob.answerassistant.ai.ChatStreamEvent
import com.jacob.answerassistant.ai.ProviderConfig
import com.jacob.answerassistant.data.secure.ApiKeyStore
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.data.settings.SettingsStore
import com.jacob.answerassistant.permission.PermissionStatus
import com.jacob.answerassistant.permission.PermissionStatusProvider
import com.jacob.answerassistant.permission.PermissionTarget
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
import java.time.Clock
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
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

    private val permissionProvider = FakePermissionStatusProvider()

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
        // Nothing to stub: the ViewModel reads only the settings and permission providers.
    }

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
        coEvery { store.setCustomProvider(any(), any(), any()) } answers {
            val select = thirdArg<Boolean>()
            settingsState.value = settingsState.value.copy(
                customBaseUrl = firstArg(),
                customModel = secondArg(),
                defaultProviderId = if (select) "custom" else settingsState.value.defaultProviderId,
                defaultModelId = if (select) secondArg() else settingsState.value.defaultModelId,
            )
        }
        return store
    }

    private fun newViewModel(
        client: AiClient = FakeAiClient(),
        permissionProvider: FakePermissionStatusProvider = this.permissionProvider,
        updateController: UpdateController = this.updateController,
        io: CoroutineDispatcher = mainDispatcherRule.dispatcher,
    ): SettingsViewModel =
        SettingsViewModel(
            keyStore = keyStore,
            settingsStore = settingsStore,
            aiClient = client,
            permissionStatusProvider = permissionProvider,
            ioDispatcher = io,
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
    fun saved_key_hint_preserves_only_the_standard_prefix_and_last_four_characters() = runTest {
        val vm = newViewModel()

        vm.saveKey("deepseek", "sk-secret-1234")

        assertThat(vm.keyHints.value["deepseek"]).isEqualTo("sk-••••1234")
        vm.saveKey("deepseek", "other-secret-1234")
        assertThat(vm.keyHints.value["deepseek"]).isEqualTo("••••1234")
        vm.saveKey("deepseek", "sk-1234")
        assertThat(vm.keyHints.value["deepseek"]).isEqualTo("••••")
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
    fun clear_all_keys_removes_every_key() = runTest {
        keyStore.putKey("deepseek", "sk-a")
        keyStore.putKey("custom", "sk-b")
        val vm = newViewModel()

        vm.clearAllKeys()

        assertThat(keyStore.getKey("deepseek")).isNull()
        assertThat(keyStore.getKey("custom")).isNull()
        assertThat(vm.keyHints.value.values).containsExactly(null, null)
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
        keyStore.putKey("deepseek", "sk-saved")
        val client = FakeAiClient()
        val vm = newViewModel(client)

        vm.testConnection("deepseek", "   ")

        assertThat(vm.testResult.value).isEqualTo(TestResult.Ok)
        assertThat(client.lastApiKey).isEqualTo("sk-saved")
    }

    @Test
    fun test_connection_without_a_key_fails_without_calling_the_client() = runTest {
        val client = FakeAiClient()
        val vm = newViewModel(client)

        vm.testConnection("deepseek", "")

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
    fun a_failed_key_write_does_not_activate_the_new_endpoint() = runTest {
        val vm = newViewModel()
        keyStore.failWrites = true
        val write = vm.saveCustomKey("https://other.example/v1", "vision", "new-key")
        assertThat(runCatching { write.await() }.exceptionOrNull()).isInstanceOf(java.io.IOException::class.java)
        assertThat(vm.settings.value.defaultProviderId).isEqualTo("deepseek")
        assertThat(vm.settings.value.customBaseUrl).isEmpty()
    }

    @Test
    fun a_slow_save_cannot_overtake_a_test_or_a_subsequent_clear() = runTest {
        // Simulate a busy IO pool where newer tasks finish before an older write.
        val pending = ArrayDeque<Runnable>()
        val io = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                pending.addLast(block)
            }
        }
        fun drain() {
            while (pending.isNotEmpty()) pending.removeLast().run()
        }
        val client = FakeAiClient()
        val vm = newViewModel(client, io = io)
        drain()
        val url = "https://current.example/v1"
        vm.saveCustomKey(url, "vision", "sk-new")
        vm.testCustomConnection(url, "vision", "")
        vm.selectProvider("deepseek", "deepseek-flash")
        drain()
        assertThat(client.lastApiKey).isEqualTo("sk-new")
        assertThat(vm.settings.value.defaultProviderId).isEqualTo("deepseek")
        vm.saveCustomKey(url, "vision", "sk-replacement")
        vm.clearAllKeys()
        drain()
        assertThat(keyStore.getKey("custom:$url")).isNull()
        assertThat(vm.keyHints.value.values).containsExactly(null, null)
    }

    @Test
    fun testing_a_draft_does_not_use_stale_saved_settings_or_save_a_temporary_key() = runTest {
        val client = FakeAiClient()
        val vm = newViewModel(client)
        vm.saveCustom("https://previous.example/v1", "previous")
        vm.testCustomConnection(" https://current.example/v1/ ", " vision ", "sk-temp")
        assertThat(client.lastConfig!!.baseUrl).isEqualTo("https://current.example/v1")
        assertThat(client.lastConfig!!.model).isEqualTo("vision")
        assertThat(client.lastApiKey).isEqualTo("sk-temp")
        vm.testCustomConnection("https://current.example/v1", "vision", "")
        assertThat(client.calls).isEqualTo(1)
        vm.testCustomConnection("http://invalid.example", "vision", "sk-temp")
        assertThat(client.calls).isEqualTo(1)
        assertThat(vm.customError.value).isEqualTo(R.string.settings_custom_error_https_required)
    }

    @Test
    fun switching_custom_endpoint_isolates_saved_keys_and_hints() = runTest {
        val client = FakeAiClient()
        val vm = newViewModel(client)
        vm.saveCustom("https://one.example/v1/", "first")
        vm.saveKey("custom", "sk-first-1234")
        assertThat(vm.keyHints.value["custom:https://one.example/v1"]).isEqualTo("sk-••••1234")
        vm.saveCustom("https://one.example/v2", "second")
        vm.testConnection("custom", "")
        assertThat(client.calls).isEqualTo(0)
        assertThat(vm.keyHints.value["custom:https://one.example/v2"]).isNull()
        assertThat(vm.testResult.value).isEqualTo(TestResult.Failed(R.string.settings_test_missing_key))
        vm.saveKey("custom", "sk-second-5678")
        vm.saveCustom("https://one.example/v1", "other-model")
        vm.testConnection("custom", "")
        assertThat(client.lastApiKey).isEqualTo("sk-first-1234")
        assertThat(client.lastConfig!!.model).isEqualTo("other-model")
        assertThat(vm.keyHints.value["custom:https://one.example/v1"]).isEqualTo("sk-••••1234")
        vm.clearAllKeys()
        vm.testConnection("custom", "")
        assertThat(client.calls).isEqualTo(1)
    }

    @Test
    fun an_unbound_legacy_key_cannot_be_used_to_test_a_custom_endpoint() = runTest {
        keyStore.putKey("custom", "sk-legacy")
        val client = FakeAiClient()
        val vm = newViewModel(client)
        vm.saveCustom("https://other.example/v1", "vision")
        vm.testConnection("custom", "")
        assertThat(client.calls).isEqualTo(0)
        assertThat(vm.keyHints.value["custom:https://other.example/v1"]).isNull()
    }

    @Test
    fun completing_custom_configuration_activates_it_and_tracks_the_model() = runTest {
        val vm = newViewModel()
        vm.saveCustom("https://one.example/v1", "first")
        assertThat(vm.settings.value.defaultProviderId).isEqualTo("custom")
        assertThat(vm.settings.value.defaultModelId).isEqualTo("first")
        vm.saveCustom("https://one.example/v1", "next")
        assertThat(vm.settings.value.defaultModelId).isEqualTo("next")
        vm.selectProvider("deepseek", "deepseek-flash")
        assertThat(vm.settings.value.defaultProviderId).isEqualTo("deepseek")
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
    fun saving_custom_provider_persists_normalized_values() = runTest {
        val vm = newViewModel()

        vm.saveCustom("  https://ws.example.com/v1/  ", "  qwen4-max  ")

        val settings = settingsStore.settings.first()
        assertThat(settings.customBaseUrl).isEqualTo("https://ws.example.com/v1")
        assertThat(settings.customModel).isEqualTo("qwen4-max")
    }

    @Test
    fun custom_provider_rejects_a_cleartext_base_url_without_saving_it() = runTest {
        val vm = newViewModel()

        vm.saveCustom("http://ws.example.com/v1", "qwen4-max")

        assertThat(vm.customError.value)
            .isEqualTo(R.string.settings_custom_error_https_required)
        coVerify(exactly = 0) { settingsStore.setCustomProvider(any(), any(), any()) }
        assertThat(settingsStore.settings.first().customBaseUrl).isEmpty()
    }

    @Test
    fun custom_provider_rejects_a_malformed_address_without_saving_it() = runTest {
        val vm = newViewModel()

        vm.saveCustom("not a url", "qwen4-max")

        assertThat(vm.customError.value)
            .isEqualTo(R.string.settings_custom_error_invalid_url)
        coVerify(exactly = 0) { settingsStore.setCustomProvider(any(), any(), any()) }
        assertThat(settingsStore.settings.first().customBaseUrl).isEmpty()
    }

    @Test
    fun custom_provider_requires_a_non_blank_model() = runTest {
        val vm = newViewModel()

        vm.saveCustom("https://ws.example.com/v1", "   ")

        assertThat(vm.customError.value)
            .isEqualTo(R.string.settings_custom_error_model_required)
        coVerify(exactly = 0) { settingsStore.setCustomProvider(any(), any(), any()) }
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
    fun select_provider_persists_the_provider_and_model() = runTest {
        val vm = newViewModel()

        vm.selectProvider("custom", "qwen4-max")

        val settings = settingsStore.settings.first()
        assertThat(settings.defaultProviderId).isEqualTo("custom")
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
        var failWrites = false

        override fun getKey(providerId: String): String? = keys[providerId]

        override fun putKey(providerId: String, key: String) {
            if (failWrites) throw java.io.IOException()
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
