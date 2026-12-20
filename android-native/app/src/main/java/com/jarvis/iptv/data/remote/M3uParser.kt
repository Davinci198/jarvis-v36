package com.jarvis.iptv.data.remote

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind

object M3uParser {
    private const val EXTINF_PREFIX = "#EXTINF:"
    private const val EXTGRP_PREFIX = "#EXTGRP:"
    private val ATTR_RE = Regex("([A-Za-z0-9_-]+)\\s*=\\s*\"([^\"]*)\"")
    private val SERIES_RE = Regex(
        "\\b(?:series|serial(?:ul|e)?|sezon(?:ul)?|seasons?|tv[ -]?shows?|shows?)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val EPISODE_RE = Regex("\\bS\\d{1,2}\\s*E\\d{1,3}\\b", RegexOption.IGNORE_CASE)
    private val VOD_RE = Regex(
        "\\b(?:vod|movies?|films?|filme?|cinema|desene|adult|xxx)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val VOD_EXT_RE = Regex("\\.(?:mp4|mkv|avi|mov|webm|m4v)$", RegexOption.IGNORE_CASE)
    private val DURATION_RE = Regex("^\\s*-?\\d+(?:\\.\\d+)?\\b")
    private val SEPARATORS_RE = Regex("[?#]")

    fun parse(content: String): List<Channel> {
        val channels = mutableListOf<Channel>()
        var current: Draft? = null
        var pendingGroup: String? = null
        val seen = mutableMapOf<String, Int>()

        for (raw in content.split(Regex("\\r?\\n"))) {
            val line = raw.trim().replace(Regex("^\\uFEFF"), "")
            if (line.isEmpty()) continue
            val upper = line.uppercase()
            if (upper.startsWith(EXTINF_PREFIX)) {
                val (attrsText, name) = splitExtinf(line)
                val attrs = mutableMapOf<String, String>()
                for (match in ATTR_RE.findAll(attrsText)) {
                    attrs[match.groupValues[1]] = match.groupValues[2]
                }
                current = Draft(
                    name = name.ifEmpty { attrs["tvg-name"] ?: "" }.ifEmpty { "Unknown" },
                    logo = attrs["tvg-logo"]?.ifEmpty { null } ?: attrs["logo"]?.ifEmpty { null },
                    group = attrs["group-title"]?.trim()?.ifEmpty { null } ?: pendingGroup,
                    tvgId = attrs["tvg-id"]?.ifEmpty { null },
                )
                pendingGroup = null
            } else if (upper.startsWith(EXTGRP_PREFIX)) {
                val group = line.substring(line.indexOf(':') + 1).trim().ifEmpty { null }
                val draft = current
                if (draft != null && draft.group == null) {
                    draft.group = group
                } else {
                    pendingGroup = group
                }
            } else if (line.startsWith("#")) {
                if (upper.startsWith("#EXTINF")) current = null
            } else {
                val draft = current ?: continue
                val url = line
                val group = draft.group ?: pendingGroup
                channels += Channel(
                    id = stableId(draft.tvgId, draft.name, url, seen),
                    name = draft.name,
                    url = url,
                    logo = draft.logo,
                    group = group,
                    tvgId = draft.tvgId,
                    kind = detectKind(group.orEmpty(), url, draft.name),
                )
                current = null
                pendingGroup = null
            }
        }
        return channels
    }

    fun detectKind(group: String, url: String, name: String = ""): ChannelKind {
        if (SERIES_RE.containsMatchIn(group)) return ChannelKind.SERIES
        if (EPISODE_RE.containsMatchIn(name)) return ChannelKind.SERIES
        if (VOD_RE.containsMatchIn(group)) return ChannelKind.VOD
        val path = url.split(SEPARATORS_RE).first().lowercase()
        if (VOD_EXT_RE.containsMatchIn(path)) return ChannelKind.VOD
        return ChannelKind.LIVE
    }

    private fun splitExtinf(line: String): Pair<String, String> {
        val body = line.substring(EXTINF_PREFIX.length)
        var inQuotes = false
        for (index in body.indices) {
            val char = body[index]
            if (char == '"') {
                inQuotes = !inQuotes
            } else if (char == ',' && !inQuotes) {
                val left = body.substring(0, index).replaceFirst(DURATION_RE, "")
                val right = body.substring(index + 1).trim()
                return left to right
            }
        }
        return body.replaceFirst(DURATION_RE, "") to ""
    }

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
