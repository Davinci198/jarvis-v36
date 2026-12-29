package com.jarvis.iptv.data.deeplink

import java.net.URLDecoder
import java.net.URLEncoder

/** Parsed deep link request: open a channel (optionally scoped to a saved list/provider). */
data class JarvisDeepLinkRequest(
    val channelId: String,
    val listId: String? = null,
    val host: String = JarvisDeepLink.HOST_WATCH,
)

/**
 * Pure parser/builder for `jarvis://watch?channel=<id>&list=<id>` (and `jarvis://live`).
 * Kept free of android.net.Uri so it is unit-testable on the JVM.
 */
object JarvisDeepLink {
    const val SCHEME = "jarvis"
    const val HOST_WATCH = "watch"
    const val HOST_LIVE = "live"
    val HOSTS = setOf(HOST_WATCH, HOST_LIVE)

    fun build(channelId: String, listId: String? = null): String {
        val channel = encode(channelId)
        val base = "$SCHEME://$HOST_WATCH?channel=$channel"
        val list = listId?.trim().orEmpty()
        return if (list.isEmpty()) base else "$base&list=${encode(list)}"
    }

    fun parse(raw: String?): JarvisDeepLinkRequest? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val schemeEnd = text.indexOf("://")
        if (schemeEnd <= 0) return null
        val scheme = text.substring(0, schemeEnd).lowercase()
        if (scheme != SCHEME) return null
        val rest = text.substring(schemeEnd + 3)
        val queryStart = rest.indexOf('?')
        val hostPart = (if (queryStart >= 0) rest.substring(0, queryStart) else rest)
            .substringBefore('/')
            .lowercase()
        if (hostPart !in HOSTS) return null
        val query = if (queryStart >= 0) {
            rest.substring(queryStart + 1).substringBefore('#')
        } else {
            ""
        }
        val params = parseQuery(query)
        val channelId = params["channel"]?.trim().orEmpty()
        if (channelId.isEmpty()) return null
        val listId = params["list"]?.trim()?.takeIf { it.isNotEmpty() }
        return JarvisDeepLinkRequest(channelId = channelId, listId = listId, host = hostPart)
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        query.split('&').forEach { part ->
            if (part.isEmpty()) return@forEach
            val index = part.indexOf('=')
            val rawKey = if (index >= 0) part.substring(0, index) else part
            val rawValue = if (index >= 0) part.substring(index + 1) else ""
            val key = decode(rawKey).lowercase()
            if (key.isNotEmpty() && key !in result) {
                result[key] = decode(rawValue)
            }
        }
        return result
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
}
