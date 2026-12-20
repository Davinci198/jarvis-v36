package com.jarvis.iptv.data.epg

import com.jarvis.iptv.data.remote.UrlSafety

object M3uEpgHeader {
    private val ATTR_RE = Regex(
        "(?i)(?:x-tvg-url|url-tvg|tvg-url)\\s*=\\s*[\"']([^\"']*)[\"']",
    )

    fun parse(content: String): List<String> {
        val header = content.lineSequence()
            .map { it.trim().removePrefix("\uFEFF").trim() }
            .firstOrNull { it.startsWith("#EXTM3U", ignoreCase = true) }
            ?: return emptyList()
        val result = linkedSetOf<String>()
        val separator = Regex("[,\\s]+")
        for (match in ATTR_RE.findAll(header)) {
            match.groupValues[1].split(separator).forEach { raw ->
                val url = raw.trim()
                if (url.isNotEmpty() && UrlSafety.isHttpUrl(url)) result += url
            }
        }
        return result.toList()
    }
}
