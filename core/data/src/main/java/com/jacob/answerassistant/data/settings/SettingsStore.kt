package com.jacob.answerassistant.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/** App-wide Preferences DataStore for [SettingsStore]. */
val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Persists [AppSettings] and exposes them as a hot snapshot flow. */
class SettingsStore(private val dataStore: DataStore<Preferences>) : SettingsSource, SettingsWriter {

    constructor(context: Context) : this(context.settingsDataStore)

    override val settings: Flow<AppSettings> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { prefs ->
            val defaults = AppSettings()
            AppSettings(
                defaultProviderId = prefs[KEY_DEFAULT_PROVIDER] ?: defaults.defaultProviderId,
                defaultModelId = prefs[KEY_DEFAULT_MODEL] ?: defaults.defaultModelId,
                quickMode = prefs[KEY_QUICK_MODE] ?: defaults.quickMode,
                followSystemTheme = prefs[KEY_FOLLOW_SYSTEM_THEME] ?: defaults.followSystemTheme,
                darkTheme = prefs[KEY_DARK_THEME] ?: defaults.darkTheme,
                customBaseUrl = normalizeBaseUrl(prefs[KEY_CUSTOM_BASE_URL] ?: defaults.customBaseUrl),
                customModel = normalizeModel(prefs[KEY_CUSTOM_MODEL] ?: defaults.customModel),
            )
        }

    suspend fun setDefaultModel(providerId: String, modelId: String) {
        dataStore.edit { prefs ->
            prefs[KEY_DEFAULT_PROVIDER] = providerId
            prefs[KEY_DEFAULT_MODEL] = modelId
        }
    }

    override suspend fun setQuickMode(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_QUICK_MODE] = enabled }
    }

    suspend fun setTheme(followSystem: Boolean, dark: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_FOLLOW_SYSTEM_THEME] = followSystem
            prefs[KEY_DARK_THEME] = dark
        }
    }

    /** Optionally activate a validated provider in the same snapshot as its endpoint. */
    suspend fun setCustomProvider(baseUrl: String, model: String, select: Boolean = false) {
        dataStore.edit { prefs ->
            prefs[KEY_CUSTOM_BASE_URL] = normalizeBaseUrl(baseUrl)
            prefs[KEY_CUSTOM_MODEL] = normalizeModel(model)
            if (select) {
                prefs[KEY_DEFAULT_PROVIDER] = "custom"
                prefs[KEY_DEFAULT_MODEL] = normalizeModel(model)
            }
        }
    }

    private companion object {
        val KEY_DEFAULT_PROVIDER = stringPreferencesKey("default_provider_id")
        val KEY_DEFAULT_MODEL = stringPreferencesKey("default_model_id")
        val KEY_QUICK_MODE = booleanPreferencesKey("quick_mode")
        val KEY_FOLLOW_SYSTEM_THEME = booleanPreferencesKey("follow_system_theme")
        val KEY_DARK_THEME = booleanPreferencesKey("dark_theme")
        val KEY_CUSTOM_BASE_URL = stringPreferencesKey("custom_base_url")
        val KEY_CUSTOM_MODEL = stringPreferencesKey("custom_model")

        fun normalizeBaseUrl(value: String): String = value.trim().trimEnd('/')

        fun normalizeModel(value: String): String = value.trim()
    }
}
