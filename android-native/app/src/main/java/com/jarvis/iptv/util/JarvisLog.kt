package com.jarvis.iptv.util

import android.util.Log
import com.jarvis.iptv.data.remote.UrlSafety

/**
 * Central adb logcat helper (tag "JARVIS").
 *
 * Every line must be safe to read from `adb logcat -s JARVIS`: callers pass already
 * masked URLs/MACs, and [safeError]/[scrub] redact URLs, credentials and MACs from
 * third-party exception messages.
 */
object JarvisLog {
    const val TAG = "JARVIS"

    private val URL_RE = Regex("""https?://[^\s"'<>]+""")
    private val MAC_RE = Regex("""([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}""")

    fun d(message: String) {
        try {
            Log.d(TAG, scrub(message))
        } catch (_: RuntimeException) {
            // android.util.Log is stubbed in local JVM unit tests.
        }
    }

    fun i(message: String) {
        try {
            Log.i(TAG, scrub(message))
        } catch (_: RuntimeException) {
            // android.util.Log is stubbed in local JVM unit tests.
        }
    }

    fun w(message: String) {
        try {
            Log.w(TAG, scrub(message))
        } catch (_: RuntimeException) {
            // android.util.Log is stubbed in local JVM unit tests.
        }
    }

    fun e(message: String, error: Throwable? = null) {
        val suffix = if (error != null) " (${error.javaClass.simpleName}: ${scrub(error.message ?: "no message")})" else ""
        try {
            Log.e(TAG, scrub(message + suffix))
        } catch (_: RuntimeException) {
            // android.util.Log is stubbed in local JVM unit tests.
        }
    }

    fun scrub(text: String?): String {
        if (text.isNullOrEmpty()) return ""
        var value = text
        value = URL_RE.replace(value) { UrlSafety.maskUrl(it.value) }
        value = MAC_RE.replace(value) { match -> UrlSafety.maskMac(match.value) }
        return value.replace('\n', ' ').take(400)
    }
}
