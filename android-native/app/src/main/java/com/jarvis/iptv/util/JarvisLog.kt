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
    private const val MAX_BUFFER_LINES = 600

    private val URL_RE = Regex("""https?://[^\s"'<>]+""")
    private val MAC_RE = Regex("""([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}""")
    private val buffer = ArrayDeque<String>()
    private val bufferLock = Any()

    fun d(message: String) {
        val safe = scrub(message)
        record("D", safe)
        try {
            Log.d(TAG, safe)
        } catch (_: RuntimeException) {
            // android.util.Log is stubbed in local JVM unit tests.
        }
    }

    fun i(message: String) {
        val safe = scrub(message)
        record("I", safe)
        try {
            Log.i(TAG, safe)
        } catch (_: RuntimeException) {
            // android.util.Log is stubbed in local JVM unit tests.
        }
    }

    fun w(message: String) {
        val safe = scrub(message)
        record("W", safe)
        try {
            Log.w(TAG, safe)
        } catch (_: RuntimeException) {
            // android.util.Log is stubbed in local JVM unit tests.
        }
    }

    fun e(message: String, error: Throwable? = null) {
        val suffix = if (error != null) " (${error.javaClass.simpleName}: ${scrub(error.message ?: "no message")})" else ""
        val safe = scrub(message + suffix)
        record("E", safe)
        try {
            Log.e(TAG, safe)
        } catch (_: RuntimeException) {
            // android.util.Log is stubbed in local JVM unit tests.
        }
    }

    fun dump(): String = synchronized(bufferLock) {
        if (buffer.isEmpty()) "" else buffer.joinToString("\n")
    }

    fun clearBuffer() {
        synchronized(bufferLock) { buffer.clear() }
    }

    private fun record(level: String, message: String) {
        val line = "${System.currentTimeMillis()} $level $message"
        synchronized(bufferLock) {
            if (buffer.size >= MAX_BUFFER_LINES) buffer.removeFirst()
            buffer.addLast(line)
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
