package com.jacob.answerassistant.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.data.settings.SettingsStore
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var store: SettingsStore

    @Before
    fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempFolder.root, "settings.preferences_pb") },
        )
        store = SettingsStore(dataStore)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun settings_emitsDeclaredDefaults() = runTest {
        val settings = store.settings.first()

        assertThat(settings).isEqualTo(
            AppSettings(
                defaultProviderId = "deepseek",
                defaultModelId = "deepseek-flash",
                quickMode = false,
                followSystemTheme = true,
                darkTheme = false,
            ),
        )
    }

    @Test
    fun setDefaultModel_updatesProviderAndModel() = runTest {
        store.setDefaultModel("zhipu", "glm-4-flash")

        val settings = store.settings.first()

        assertThat(settings.defaultProviderId).isEqualTo("zhipu")
        assertThat(settings.defaultModelId).isEqualTo("glm-4-flash")
    }

    @Test
    fun setQuickMode_updatesOnlyQuickMode() = runTest {
        store.setQuickMode(true)

        val settings = store.settings.first()

        assertThat(settings.quickMode).isTrue()
        assertThat(settings.defaultProviderId).isEqualTo("deepseek")
        assertThat(settings.defaultModelId).isEqualTo("deepseek-flash")
        assertThat(settings.followSystemTheme).isTrue()
        assertThat(settings.darkTheme).isFalse()
    }

    @Test
    fun setTheme_updatesBothThemeFlags() = runTest {
        store.setTheme(followSystem = false, dark = true)

        val settings = store.settings.first()

        assertThat(settings.followSystemTheme).isFalse()
        assertThat(settings.darkTheme).isTrue()
    }

    @Test
    fun settings_reflectsEachUpdate() = runTest {
        store.setDefaultModel("bailian", "qwen-plus")
        store.setQuickMode(true)
        store.setTheme(followSystem = false, dark = false)

        val settings = store.settings.first()

        assertThat(settings).isEqualTo(
            AppSettings(
                defaultProviderId = "bailian",
                defaultModelId = "qwen-plus",
                quickMode = true,
                followSystemTheme = false,
                darkTheme = false,
            ),
        )
    }
}
