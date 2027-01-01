package com.jarvis.iptv.data.remote

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelOrdering
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

data class MacPlayLink(
    val portal: String,
    val mac: String,
    val kind: ChannelKind?,
    val streamKey: String,
)

object M3uParser {
    private const val EXTINF_PREFIX = "#EXTINF:"
    private const val EXTINF_BARE_PREFIX = "#EXTINF"
    private const val EXTGRP_PREFIX = "#EXTGRP:"
    private val SERIES_RE = Regex(
        "\\b(?:series|serial(?:ul|e)?|sezon(?:ul)?|seasons?|tv[ -]?shows?|shows?)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val EPISODE_RE = Regex("\\bS\\d{1,2}\\s*E\\d{1,3}\\b", RegexOption.IGNORE_CASE)
    private val VOD_RE = Regex(
        "\\b(?:vod|movies?|films?|filme?|cinema|desene|adult|xxx)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val VOD_EXTENSIONS = arrayOf(".mp4", ".mkv", ".avi", ".mov", ".webm", ".m4v")

    fun parse(content: String): List<Channel> {
        val channels = mutableListOf<Channel>()
        var current: Draft? = null
        var pendingGroup: String? = null
        val seen = mutableMapOf<String, Int>()
        val seenChannels = HashSet<Pair<String, String>>()
        val groupKinds = HashMap<String, ChannelKind?>()
        val length = content.length

        var position = 0
        while (position <= length) {
            var lineEnd = content.indexOf('\n', position)
            if (lineEnd < 0) lineEnd = length
            var end = lineEnd
            if (end > position && content[end - 1] == '\r') end--
            var line = content.substring(position, end).trim()
            while (line.startsWith("\uFEFF")) line = line.removePrefix("\uFEFF").trim()
            position = lineEnd + 1

            if (line.isNotEmpty()) {
                if (line.startsWith(EXTINF_PREFIX, ignoreCase = true)) {
                    val (attrsText, name) = splitExtinf(line)
                    var tvgName: String? = null
                    var tvgLogo: String? = null
                    var plainLogo: String? = null
                    var groupTitle: String? = null
                    var tvgId: String? = null
                    forEachAttr(attrsText) { key, value ->
                        when (key.lowercase()) {
                            "tvg-name" -> tvgName = value
                            "tvg-logo" -> tvgLogo = value
                            "logo" -> plainLogo = value
                            "group-title" -> groupTitle = value
                            "tvg-id" -> tvgId = value
                        }
                    }
                    current = Draft(
                        name = name.ifEmpty { tvgName ?: "" }.ifEmpty { "Unknown" },
                        logo = tvgLogo?.ifEmpty { null } ?: plainLogo?.ifEmpty { null },
                        group = groupTitle?.trim()?.ifEmpty { null } ?: pendingGroup,
                        tvgId = tvgId?.ifEmpty { null },
                    )
                    pendingGroup = null
                } else if (line.startsWith(EXTGRP_PREFIX, ignoreCase = true)) {
                    val group = line.substring(line.indexOf(':') + 1).trim().ifEmpty { null }
                    val draft = current
                    if (draft != null && draft.group == null) {
                        draft.group = group
                    } else {
                        pendingGroup = group
                    }
                } else if (line.startsWith("#")) {
                    if (line.startsWith(EXTINF_BARE_PREFIX, ignoreCase = true)) current = null
                } else {
                    val draft = current
                    if (draft != null) {
                        val url = line
                        val group = draft.group ?: pendingGroup
                        val dedupeGroup = group?.trim().orEmpty()
                        if (seenChannels.add(dedupeGroup to dedupeKey(url))) {
                            channels += Channel(
                                id = stableId(draft.tvgId, draft.name, url, seen),
                                name = draft.name,
                                url = url,
                                logo = draft.logo,
                                group = group,
                                tvgId = draft.tvgId,
                                kind = detectKindWithGroup(group.orEmpty(), url, draft.name, groupKinds),
                            )
                        }
                        current = null
                        pendingGroup = null
                    }
                }
            }
            if (lineEnd == length) break
        }
        return ChannelOrdering.normalize(channels)
    }

    fun detectKind(group: String, url: String, name: String = ""): ChannelKind =
        detectKindWithGroup(group, url, name, null)

    /**
     * Recognizes a MAC portal play link such as
     * `http://host:8080/play/live.php?mac=AA:BB:...&stream=123&extension=ts&play_token=...`.
     * The returned portal root can be passed to the Stalker client.
     */
    fun parseMacPlayLink(url: String): MacPlayLink? {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        val parsed = trimmed.toHttpUrlOrNull() ?: return null
        val segments = parsed.pathSegments
        if (segments.size < 2) return null
        val file = segments.last().lowercase()
        if (!file.endsWith(".php")) return null
        val parent = segments[segments.size - 2]
        if (!parent.equals("play", ignoreCase = true)) return null
        val mac = try {
            MacUtils.normalize(queryValue(parsed, "mac") ?: return null)
        } catch (_: IllegalArgumentException) {
            return null
        }
        val stream = queryValue(parsed, "stream")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val page = file.removeSuffix(".php")
        val type = queryValue(parsed, "type")?.trim()?.lowercase().orEmpty()
        val kind = when (page) {
            "live" -> ChannelKind.LIVE
            "movie" -> if (type == "series" || type == "episode") ChannelKind.SERIES else ChannelKind.VOD
            "series" -> ChannelKind.SERIES
            else -> null
        }
        val defaultPort = if (parsed.isHttps) 443 else 80
        val authority = if (parsed.port == defaultPort) parsed.host else "${parsed.host}:${parsed.port}"
        return MacPlayLink(
            portal = "${parsed.scheme}://$authority",
            mac = mac,
            kind = kind,
            streamKey = normalizeStreamKey(stream),
        )
    }

    fun isMacPortalUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return false
        }
        val parsed = trimmed.toHttpUrlOrNull() ?: return false
        if (parseMacPlayLink(trimmed) != null) return true
        val segments = parsed.pathSegments.filter { it.isNotEmpty() }
        if (segments.isEmpty()) return true
        val last = segments.last().lowercase()
        if (last == "c" || last == "portal.php") return true
        return segments.size >= 2 && last == "load.php" &&
            segments[segments.size - 2].equals("server", ignoreCase = true)
    }

    fun dedupeKey(url: String): String {
        val link = parseMacPlayLink(url)
        if (link != null) {
            return "mac|${link.portal}|${link.mac}|${link.kind?.name.orEmpty()}|${link.streamKey}"
        }
        val trimmed = url.trim()
        val parsed = trimmed.toHttpUrlOrNull()
        return parsed?.newBuilder()?.fragment(null)?.build()?.toString() ?: trimmed
    }

    private fun queryValue(url: HttpUrl, name: String): String? {
        for (key in url.queryParameterNames) {
            if (key.equals(name, ignoreCase = true)) return url.queryParameter(key)
        }
        return null
    }

    private fun normalizeStreamKey(raw: String): String {
        val dot = raw.lastIndexOf('.')
        if (dot > 0 && dot < raw.length - 1) {
            val ext = raw.substring(dot + 1)
            if (ext.length in 2..5 && ext.all { it.isLetterOrDigit() }) {
                return raw.substring(0, dot)
            }
        }
        return raw
    }

    private fun detectKindWithGroup(
        group: String,
        url: String,
        name: String,
        groupKinds: MutableMap<String, ChannelKind?>?,
    ): ChannelKind {
        parseMacPlayLink(url)?.kind?.let { return it }
        detectUrlPathKind(url)?.let { return it }
        val groupKind = if (groupKinds != null) {
            if (groupKinds.containsKey(group)) {
                groupKinds[group]
            } else {
                detectGroupKind(group).also { groupKinds[group] = it }
            }
        } else {
            detectGroupKind(group)
        }
        if (EPISODE_RE.containsMatchIn(name)) return ChannelKind.SERIES
        if (groupKind != null) return groupKind
        if (hasVodExtension(url)) return ChannelKind.VOD
        return ChannelKind.LIVE
    }

    private fun detectUrlPathKind(url: String): ChannelKind? {
        val parsed = url.trim().toHttpUrlOrNull() ?: return null
        for (segment in parsed.pathSegments) {
            when (segment.lowercase(Locale.ROOT)) {
                "live" -> return ChannelKind.LIVE
                "movie" -> return ChannelKind.VOD
                "series" -> return ChannelKind.SERIES
            }
        }
        return null
    }

    private fun detectGroupKind(group: String): ChannelKind? {
        if (SERIES_RE.containsMatchIn(group)) return ChannelKind.SERIES
        if (VOD_RE.containsMatchIn(group)) return ChannelKind.VOD
        return null
    }

    private fun hasVodExtension(url: String): Boolean {
        var end = url.length
        val query = url.indexOf('?')
        if (query >= 0) end = query
        val hash = url.indexOf('#')
        if (hash >= 0 && hash < end) end = hash
        for (extension in VOD_EXTENSIONS) {
            if (end >= extension.length &&
                url.regionMatches(end - extension.length, extension, 0, extension.length, ignoreCase = true)
            ) {
                return true
            }
        }
        return false
    }

    private fun splitExtinf(line: String): Pair<String, String> {
        val body = line.substring(EXTINF_PREFIX.length)
        var inQuotes = false
        for (index in body.indices) {
            val char = body[index]
            if (char == '"') {
                inQuotes = !inQuotes
            } else if (char == ',' && !inQuotes) {
                val left = stripDurationPrefix(body.substring(0, index))
                val right = body.substring(index + 1).trim()
                return left to right
            }
        }
        return stripDurationPrefix(body) to ""
    }

    private fun stripDurationPrefix(text: String): String {
        val length = text.length
        var index = 0
        while (index < length && text[index].isWhitespace()) index++
        if (index < length && text[index] == '-') index++
        val digitsStart = index
        while (index < length && text[index] in '0'..'9') index++
        if (index == digitsStart) return text
        val integerEnd = index
        var end = integerEnd
        if (index < length && text[index] == '.') {
            var decimal = index + 1
            while (decimal < length && text[decimal] in '0'..'9') decimal++
            if (decimal > index + 1) end = decimal
        }
        if (end >= length || !isWordChar(text[end])) return text.substring(end)
        if (end != integerEnd && (integerEnd >= length || !isWordChar(text[integerEnd]))) {
            return text.substring(integerEnd)
        }
        return text
    }

    private inline fun forEachAttr(text: String, block: (String, String) -> Unit) {
        val length = text.length
        var index = 0
        while (index < length) {
            while (index < length && !isAttrKeyChar(text[index])) index++
            val keyStart = index
            while (index < length && isAttrKeyChar(text[index])) index++
            if (index == keyStart) continue
            val keyEnd = index
            while (index < length && text[index].isWhitespace()) index++
            if (index >= length || text[index] != '=') continue
            index++
            while (index < length && text[index].isWhitespace()) index++
            if (index >= length) return
            val quote = text[index]
            val valueStart: Int
            val valueEnd: Int
            if (quote == '"' || quote == '\'') {
                valueStart = index + 1
                var end = valueStart
                while (end < length && text[end] != quote) end++
                if (end >= length) return
                valueEnd = end
                index = end + 1
            } else {
                valueStart = index
                var end = valueStart
                while (end < length && !text[end].isWhitespace()) end++
                valueEnd = end
                index = end
            }
            block(text.substring(keyStart, keyEnd), text.substring(valueStart, valueEnd))
        }
    }

    private fun isAttrKeyChar(char: Char): Boolean =
        char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char == '_' || char == '-'

    private fun isWordChar(char: Char): Boolean =
        char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char == '_'

    // Two independent 32-bit FNV-1a hashes -> 16 hex chars, deterministic across runs.
    private fun stableHash16(input: String): String {
        var h1 = 0x811c9dc5.toInt()
        var h2 = 0x9e3779b9.toInt()
        for (char in input) {
            val code = char.code
            h1 = h1 xor code
            h1 *= 0x01000193
            h2 = h2 xor code
            h2 *= 0x85ebca6b.toInt()
        }
        return h1.toUInt().toString(16).padStart(8, '0') +
            h2.toUInt().toString(16).padStart(8, '0')
    }

    private fun stableId(
        tvgId: String?,
        name: String,
        url: String,
        seen: MutableMap<String, Int>,
    ): String {
        val digest = stableHash16("${tvgId.orEmpty()}|$name|$url")
        val count = seen[digest] ?: 0
        seen[digest] = count + 1
        return if (count == 0) digest else "$digest-$count"
    }

    private class Draft(
        val name: String,
        val logo: String?,
        var group: String?,
        val tvgId: String?,
    )
}
