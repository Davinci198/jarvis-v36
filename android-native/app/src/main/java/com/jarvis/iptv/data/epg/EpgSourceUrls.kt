package com.jarvis.iptv.data.epg

import com.jarvis.iptv.data.remote.UrlSafety
import com.jarvis.iptv.data.remote.encodeUriComponent
import java.util.Locale
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object EpgSourceUrls {
    private val SCHEME_RE = Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE)

    fun normalizeTvgId(raw: String?): String? =
        raw?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

    /**
     * Builds the EPG URL list with the manual URL first, followed by URLs declared by the
     * playlist header. Invalid/non-http entries and duplicates are dropped.
     */
    fun combineEpgUrls(manual: String?, embedded: List<String>): List<String> {
        val result = LinkedHashSet<String>()
        fun add(raw: String?) {
            val url = raw?.trim().orEmpty()
            if (url.isNotEmpty() && UrlSafety.isHttpUrl(url)) result += url
        }
        add(manual)
        embedded.forEach { add(it) }
        return result.toList()
    }

    fun stalkerRawChannelId(channelId: String): String =
        channelId.trim().removePrefix("stalker-live-").trim()

    fun xtreamXmltvUrl(host: String, username: String, password: String): String {
        var value = host.trim().trimEnd('/')
        if (value.isEmpty()) throw IllegalArgumentException("Host Xtream invalid")
        if (!SCHEME_RE.containsMatchIn(value)) value = "http://$value"
        val parsed = value.toHttpUrlOrNull() ?: throw IllegalArgumentException("Host Xtream invalid")
        if (parsed.scheme != "http" && parsed.scheme != "https") {
            throw IllegalArgumentException("Host Xtream invalid")
        }
        return "$value/xmltv.php?username=${encodeUriComponent(username)}" +
            "&password=${encodeUriComponent(password)}"
    }

    fun sameOrigin(first: String, second: String): Boolean {
        val a = first.trim().toHttpUrlOrNull() ?: return false
        val b = second.trim().toHttpUrlOrNull() ?: return false
        return a.scheme == b.scheme && a.host == b.host && a.port == b.port
    }
}
