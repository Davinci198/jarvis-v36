package com.jarvis.iptv.util

/**
 * Lightweight two-language text lookup for non-Compose code (repositories,
 * view models, network errors). Compose UI strings live in Android resources.
 *
 * Defaults to Romanian so JVM unit tests keep the existing message contracts
 * until the app sets the selected language in Application/Activity startup.
 */
object AppMessages {
    @Volatile
    var language: String = AppLocale.RO

    fun t(english: String, romanian: String): String =
        if (language == AppLocale.RO) romanian else english
}
