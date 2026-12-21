package com.jarvis.iptv.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import java.util.Locale

object AppLocale {
    const val EN = "en"
    const val RO = "ro"

    private const val PREFS = "jarvis_locale"
    private const val KEY = "language"

    fun currentLanguage(context: Context): String {
        val stored = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
        return when (stored) {
            RO -> RO
            EN -> EN
            else -> EN
        }
    }

    fun setLanguage(context: Context, language: String) {
        val normalized = if (language == RO) RO else EN
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, normalized)
            .apply()
        applyCurrent(context)
    }

    fun applyCurrent(context: Context) {
        val language = currentLanguage(context)
        Locale.setDefault(Locale.forLanguageTag(language))
        AppMessages.language = language
    }

    fun wrap(base: Context): Context {
        val language = currentLanguage(base)
        val locale = Locale.forLanguageTag(language)
        Locale.setDefault(locale)
        AppMessages.language = language
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(locale)
        configuration.setLayoutDirection(locale)
        return base.createConfigurationContext(configuration)
    }
}

fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
