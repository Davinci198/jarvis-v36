package com.jarvis.iptv.data.epg

import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

object StalkerEpgParser {
    private const val DEFAULT_MAX_PROGRAMS = 24
    private const val TITLE_MAX_CHARS = 200
    private const val DESC_MAX_CHARS = 400
    private const val FALLBACK_DURATION_MS = 60L * 60 * 1000
    private val WS_RE = Regex("\\s+")
    private val NUMERIC_RE = Regex("^\\d{9,14}$")
    private val PATTERNS = listOf(
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd HH:mm",
        "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd'T'HH:mm",
        "yyyy-MM-dd HH:mm:ss Z",
        "yyyy-MM-dd HH:mm:ss XXX",
    )

    private data class RawEvent(
        val startMs: Long,
        val endMs: Long?,
        val durationMs: Long?,
        val title: String,
        val description: String?,
    )

    data class Entry(
        val title: String?,
        val description: String? = null,
        val start: String? = null,
        val end: String? = null,
        val durationSeconds: String? = null,
    )

    fun parse(
        payload: JsonElement?,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        maxPrograms: Int = DEFAULT_MAX_PROGRAMS,
    ): List<EpgProgram> {
        val events = findEvents(payload)
        if (events.isEmpty() || maxPrograms <= 0) return emptyList()
        return parseEntries(
            entries = events.map { obj ->
                Entry(
                    title = obj.str("name", "title", "program", "progname"),
                    description = obj.str("descr", "description", "desc"),
                    start = obj.str("time", "start_time", "start", "time_start", "startTime"),
                    end = obj.str("time_to", "end_time", "stop", "end", "time_end", "endTime"),
                    durationSeconds = obj.str("duration", "duration_sec", "length"),
                )
            },
            nowMs = nowMs,
            timeZone = timeZone,
            maxPrograms = maxPrograms,
        )
    }

    fun parseEntries(
        entries: List<Entry>,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        maxPrograms: Int = DEFAULT_MAX_PROGRAMS,
    ): List<EpgProgram> {
        if (entries.isEmpty() || maxPrograms <= 0) return emptyList()
        val raw = entries.mapNotNull { entry ->
            val title = entry.title
                ?.replace(WS_RE, " ")
                ?.trim()
                ?.take(TITLE_MAX_CHARS)
                ?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            val start = parseTime(entry.start, timeZone) ?: return@mapNotNull null
            val end = parseTime(entry.end, timeZone)?.takeIf { it > start }
            val duration = entry.durationSeconds
                ?.trim()
                ?.toLongOrNull()
                ?.takeIf { it > 0 }
                ?.let { it * 1000L }
                ?.takeIf { it > 0 }
            val description = entry.description
                ?.replace(WS_RE, " ")
                ?.trim()
                ?.take(DESC_MAX_CHARS)
                ?.takeIf { it.isNotEmpty() }
            RawEvent(start, end, duration, title, description)
        }.sortedBy { it.startMs }

        val programs = ArrayList<EpgProgram>(raw.size)
        for (index in raw.indices) {
            val item = raw[index]
            val nextStart = raw.getOrNull(index + 1)?.startMs
            val computedEnd = item.endMs
                ?: item.durationMs?.let { item.startMs + it }?.takeIf { it > item.startMs }
                ?: nextStart?.takeIf { it > item.startMs && it <= item.startMs + 12L * 60 * 60 * 1000 }
                ?: (item.startMs + FALLBACK_DURATION_MS)
            if (computedEnd <= nowMs) continue
            programs += EpgProgram(
                startMs = item.startMs,
                endMs = computedEnd,
                title = item.title,
                description = item.description,
            )
            if (programs.size >= maxPrograms) break
        }
        return programs
    }

    fun parseTime(raw: String?, timeZone: TimeZone = TimeZone.getDefault()): Long? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        if (NUMERIC_RE.matches(value)) {
            val number = value.toLongOrNull() ?: return null
            return if (value.length <= 10) number * 1000L else number
        }
        if (value.endsWith("Z", ignoreCase = true)) {
            val withoutZ = value.dropLast(1)
            for (pattern in PATTERNS) {
                parseWithPattern(withoutZ, pattern, TimeZone.getTimeZone("UTC"))?.let { return it }
            }
        }
        for (pattern in PATTERNS) {
            parseWithPattern(value, pattern, timeZone)?.let { return it }
        }
        return null
    }

    private fun parseWithPattern(value: String, pattern: String, zone: TimeZone): Long? {
        val format = SimpleDateFormat(pattern, Locale.US).apply {
            timeZone = zone
            isLenient = false
        }
        val position = ParsePosition(0)
        val date = format.parse(value, position) ?: return null
        if (position.index != value.length) return null
        return date.time
    }

    private fun findEvents(element: JsonElement?, depth: Int = 0): List<JsonObject> {
        if (element == null || element is JsonNull || depth > 4) return emptyList()
        return when (element) {
            is JsonArray -> element.filterIsInstance<JsonObject>()
            is JsonObject -> {
                val preferred = listOf("data", "epg", "events", "programs", "list")
                for (key in preferred) {
                    val child = element[key] ?: continue
                    val found = findEvents(child, depth + 1)
                    if (found.isNotEmpty()) return found
                }
                for (value in element.values) {
                    val found = findEvents(value, depth + 1)
                    if (found.isNotEmpty()) return found
                }
                emptyList()
            }

            else -> emptyList()
        }
    }

    private fun JsonObject.str(vararg keys: String): String? {
        for (key in keys) {
            val element = this[key] ?: continue
            if (element is JsonNull) continue
            val primitive = element as? JsonPrimitive ?: continue
            val content = primitive.content.trim()
            if (content.isNotEmpty()) return content
        }
        return null
    }
}
