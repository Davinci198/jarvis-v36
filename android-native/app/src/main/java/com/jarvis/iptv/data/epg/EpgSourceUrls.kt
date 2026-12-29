package com.jarvis.iptv.data.epg

import com.jarvis.iptv.data.remote.UrlSafety
import com.jarvis.iptv.data.remote.encodeUriComponent
import java.text.Normalizer
import java.util.Locale
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object EpgSourceUrls {
    private val SCHEME_RE = Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE)
    private val DIACRITICS_RE = Regex("\\p{M}+")
    private val NON_WORD_RE = Regex("[^\\p{L}\\p{N}]+")
    private val QUALITY_SUFFIXES = setOf(
        "hd", "fhd", "uhd", "4k", "8k", "sd", "hq", "h265", "h264", "hevc", "raw",
        "ro", "romania", "românia",
    )
    private const val NAME_LOOKUP_PREFIX = "name:"

    fun normalizeTvgId(raw: String?): String? =
        raw?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

    /**
     * Normalizes a channel/display name for fallback EPG matching when the playlist has no
     * tvg-id (or the tvg-id is missing from the XMLTV file). Diacritics, punctuation and
     * common trailing quality/country tags are ignored.
     */
    fun normalizeChannelName(raw: String?): String {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return ""
        val folded = Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(DIACRITICS_RE, "")
            .lowercase(Locale.ROOT)
        val tokens = folded.split(NON_WORD_RE).filter { it.isNotEmpty() }.toMutableList()
        while (tokens.size > 1 && tokens.last() in QUALITY_SUFFIXES) {
            tokens.removeAt(tokens.lastIndex)
        }
        return tokens.joinToString(" ")
    }

    fun nameLookupKey(normalizedName: String): String =
        NAME_LOOKUP_PREFIX + normalizedName

    fun epgMapKey(sourceId: String?, channelId: String): String =
        "${sourceId.orEmpty()}|$channelId"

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
