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

class SharedPrefsAppSettingsStore(context: Context) : AppSettingsStore {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override fun load(): AppSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return AppSettings()
        return try {
            json.decodeFromString(AppSettings.serializer(), raw)
        } catch (_: Exception) {
            AppSettings()
        }
    }

    override fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_SETTINGS, json.encodeToString(AppSettings.serializer(), settings))
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "jarvis_settings"
        const val KEY_SETTINGS = "settings.v1"
    }
}
