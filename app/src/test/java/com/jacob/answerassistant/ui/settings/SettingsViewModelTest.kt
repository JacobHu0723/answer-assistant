package com.jacob.answerassistant.ui.settings

import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.ai.AiClient
import com.jacob.answerassistant.ai.AiErrorKind
import com.jacob.answerassistant.ai.ChatMessage
import com.jacob.answerassistant.ai.ChatStreamEvent
import com.jacob.answerassistant.ai.ProviderConfig
import com.jacob.answerassistant.data.secure.ApiKeyStore
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.data.settings.SettingsStore
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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
        private val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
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

    private fun newViewModel(client: AiClient = FakeAiClient()): SettingsViewModel =
        SettingsViewModel(keyStore = keyStore, settingsStore = settingsStore, aiClient = client)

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
            FakeAiClient { listOf(ChatStreamEvent.Failure(AiErrorKind.AUTH, "401 Unauthorized")) },
        )

        vm.testConnection("deepseek", "sk-x")

        val result = vm.testResult.value
        assertThat(result).isInstanceOf(TestResult.Failed::class.java)
        assertThat((result as TestResult.Failed).message).contains("API Key")
    }

    @Test
    fun test_connection_maps_network_and_rate_limit_failures() = runTest {
        val network = newViewModel(
            FakeAiClient { listOf(ChatStreamEvent.Failure(AiErrorKind.NETWORK, "boom")) },
        )
        network.testConnection("deepseek", "sk-x")
        assertThat((network.testResult.value as TestResult.Failed).message).contains("网络")

        val rateLimited = newViewModel(
            FakeAiClient { listOf(ChatStreamEvent.Failure(AiErrorKind.RATE_LIMIT, "429")) },
        )
        rateLimited.testConnection("deepseek", "sk-x")
        assertThat((rateLimited.testResult.value as TestResult.Failed).message).contains("频繁")
    }

    @Test
    fun test_connection_success_sets_ok() = runTest {
        val client = FakeAiClient { listOf(ChatStreamEvent.Content("OK")) }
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

        assertThat(vm.testResult.value).isInstanceOf(TestResult.Failed::class.java)
        assertThat(client.calls).isEqualTo(0)
    }

    @Test
    fun test_result_is_replaced_by_the_next_attempt() = runTest {
        var call = 0
        val client = FakeAiClient {
            call++
            if (call == 1) {
                listOf(ChatStreamEvent.Failure(AiErrorKind.SERVER, "500"))
            } else {
                listOf(ChatStreamEvent.Done)
            }
        }
        val vm = newViewModel(client)
        vm.testConnection("deepseek", "sk-x")
        assertThat(vm.testResult.value).isInstanceOf(TestResult.Failed::class.java)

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

        assertThat(vm.testResult.value).isInstanceOf(TestResult.Failed::class.java)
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
        private val events: (ProviderConfig) -> List<ChatStreamEvent> = { listOf(ChatStreamEvent.Done) },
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
            return flowOf(*events(config).toTypedArray())
        }
    }
}
