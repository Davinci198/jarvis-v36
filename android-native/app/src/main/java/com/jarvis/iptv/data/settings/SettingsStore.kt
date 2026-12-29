package com.jarvis.iptv.data.settings

import android.content.Context
import kotlinx.serialization.json.Json

interface AppSettingsStore {
    fun load(): AppSettings
    fun save(settings: AppSettings)
}

class InMemoryAppSettingsStore(
    initial: AppSettings = AppSettings(),
) : AppSettingsStore {
    private var current: AppSettings = initial

    override fun load(): AppSettings = current

    override fun save(settings: AppSettings) {
        current = settings
    }
}

class SharedPrefsAppSettingsStore(
    context: Context,
    private val profileScope: () -> String? = { null },
) : AppSettingsStore {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun key(): String {
        val scope = profileScope()?.trim().orEmpty()
        return if (scope.isEmpty() || scope == "default") KEY_SETTINGS else "$KEY_SETTINGS.profile.$scope"
    }

    override fun load(): AppSettings {
        val raw = prefs.getString(key(), null) ?: return AppSettings()
        return try {
            json.decodeFromString(AppSettings.serializer(), raw)
        } catch (_: Exception) {
            AppSettings()
        }
    }

    override fun save(settings: AppSettings) {
        prefs.edit()
            .putString(key(), json.encodeToString(AppSettings.serializer(), settings))
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "jarvis_settings"
        const val KEY_SETTINGS = "settings.v1"
    }
}
