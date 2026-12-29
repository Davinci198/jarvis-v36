package com.jarvis.iptv.data.epg

import com.jarvis.iptv.data.remote.UrlSafety
import com.jarvis.iptv.data.remote.encodeUriComponent
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Finds EPG/XMLTV endpoints automatically for M3U sources:
 *  - URLs declared in the `#EXTM3U` header (`url-tvg` / `x-tvg-url`);
 *  - Xtream-style `xmltv.php` derived from a `get.php?username=...&password=...` playlist link;
 *  - Xtream-style `xmltv.php` derived from channel stream URLs (`/live/<user>/<pass>/<id>`);
 *  - common same-host EPG paths when nothing else is declared.
 */
object M3uEpgDiscovery {
    private const val MAX_XMLTV_PATHS = 3
    private val PROBE_PATHS = listOf("epg.xml", "xmltv.xml", "epg.xml.gz")
    private val STREAM_KINDS = setOf("live", "movie", "series")

    fun discover(
        playlistUrl: String?,
        channelUrls: List<String>,
        embedded: List<String>,
        includeProbe: Boolean = true,
    ): List<String> {
        val result = LinkedHashSet<String>()
        fun add(raw: String?) {
            val url = raw?.trim().orEmpty()
            if (url.isNotEmpty() && UrlSafety.isHttpUrl(url)) result += url
        }

        embedded.forEach { add(it) }
        add(xtreamFromPlaylistUrl(playlistUrl))
        add(xtreamFromChannelUrls(channelUrls.asSequence()))

        if (result.isEmpty() && includeProbe) {
            val probes = playlistUrl?.let { probeCandidates(it, keepDirectory = true) }
                ?: channelUrls.asSequence()
                    .map { it.trim() }
                    .firstOrNull { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
                    ?.let { probeCandidates(it, keepDirectory = false) }
            probes?.forEach { add(it) }
        }
        return result.toList()
    }

    fun xtreamFromPlaylistUrl(rawUrl: String?): String? {
        val parsed = rawUrl?.trim()?.takeIf { it.isNotEmpty() }?.toHttpUrlOrNull() ?: return null
        val segments = parsed.pathSegments.filter { it.isNotEmpty() }
        if (segments.isEmpty() || !segments.last().equals("get.php", ignoreCase = true)) return null
        val username = queryValue(parsed, "username")?.takeIf { it.isNotBlank() } ?: return null
        val password = queryValue(parsed, "password")?.takeIf { it.isNotBlank() } ?: return null
        val prefix = segments.dropLast(1)
        val base = originWithSegments(parsed, prefix)
        return xmltvUrl(base, username, password)
    }

    fun xtreamFromChannelUrls(urls: Sequence<String>): String? {
        for (raw in urls) {
            val url = raw.trim()
            if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
                continue
            }
            val lower = url.lowercase()
            if (!lower.contains("/live/") && !lower.contains("/movie/") && !lower.contains("/series/")) {
                continue
            }
            val parsed = url.toHttpUrlOrNull() ?: continue
            val segments = parsed.pathSegments.filter { it.isNotEmpty() }
            val kindIndex = segments.indexOfFirst { it.lowercase() in STREAM_KINDS }
            if (kindIndex < 0 || kindIndex + 3 >= segments.size) continue
            val username = segments[kindIndex + 1]
            val password = segments[kindIndex + 2]
            val streamId = segments[kindIndex + 3]
            if (username.isBlank() || password.isBlank() || streamId.isBlank()) continue
            val base = originWithSegments(parsed, segments.take(kindIndex))
            val derived = xmltvUrl(base, username, password)
            if (derived != null) return derived
        }
        return null
    }

    private fun xmltvUrl(base: String, username: String, password: String): String? {
        val url = runCatching { EpgSourceUrls.xtreamXmltvUrl(base, username, password) }.getOrNull() ?: return null
        return url.takeIf { UrlSafety.isHttpUrl(it) }
    }

    private fun queryValue(url: HttpUrl, name: String): String? {
        for (key in url.queryParameterNames) {
            if (key.equals(name, ignoreCase = true)) return url.queryParameter(key)
        }
        return null
    }

    private fun probeCandidates(rawUrl: String, keepDirectory: Boolean): List<String> {
        val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return emptyList()
        val segments = parsed.pathSegments.filter { it.isNotEmpty() }
        val directory = when {
            !keepDirectory -> emptyList()
            parsed.encodedPath.endsWith("/") -> segments
            else -> segments.dropLast(1)
        }
        val base = originWithSegments(parsed, directory)
        return PROBE_PATHS.take(MAX_XMLTV_PATHS).map { "$base/$it" }
    }

    private fun originWithSegments(parsed: HttpUrl, segments: List<String>): String {
        val origin = parsed.newBuilder()
            .encodedPath("/")
            .query(null)
            .fragment(null)
            .build()
            .toString()
            .trimEnd('/')
        if (segments.isEmpty()) return origin
        return origin + segments.joinToString(separator = "") { "/${encodeUriComponent(it)}" }
    }
}
