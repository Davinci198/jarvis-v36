package com.jarvis.iptv.data.epg

import java.io.Reader
import java.io.StringReader
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.EntityResolver
import org.xml.sax.InputSource
import org.xml.sax.XMLReader
import org.xml.sax.helpers.DefaultHandler

object XmltvParser {
    const val DEFAULT_WINDOW_MS = 72L * 60 * 60 * 1000
    const val DEFAULT_MAX_PER_CHANNEL = 120
    private const val MAX_TOTAL_PROGRAMS = 250_000
    private const val TITLE_MAX_CHARS = 200
    private const val DESC_MAX_CHARS = 400
    private val WS_RE = Regex("\\s+")
    private val TIMESTAMP_RE = Regex(
        "^(\\d{4})(\\d{2})(\\d{2})(\\d{2})(\\d{2})(\\d{2})?" +
            "(?:\\s*([+-]\\d{2}:?\\d{2}|[A-Za-z]{1,6}))?$",
    )
    private val OFFSET_RE = Regex("^([+-])(\\d{2}):?(\\d{2})$")

    data class Options(
        val nowMs: Long,
        val windowMs: Long = DEFAULT_WINDOW_MS,
        val maxPerChannel: Int = DEFAULT_MAX_PER_CHANNEL,
        val timeZone: TimeZone = TimeZone.getDefault(),
        val wantedChannelNames: Set<String> = emptySet(),
    )

    fun parse(
        reader: Reader,
        wantedTvgIds: Set<String>,
        options: Options,
    ): Map<String, List<EpgProgram>> {
        val wanted = wantedTvgIds.mapNotNull { EpgSourceUrls.normalizeTvgId(it) }.toSet()
        val wantedNames = options.wantedChannelNames
            .mapNotNull { name -> EpgSourceUrls.normalizeChannelName(name).takeIf { it.isNotEmpty() } }
            .toSet()
        if (wanted.isEmpty() && wantedNames.isEmpty()) return emptyMap()
        val handler = Handler(wanted, wantedNames, options)
        val xmlReader = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
        }.newSAXParser().xmlReader
        safeSetFeature(xmlReader, "http://apache.org/xml/features/disallow-doctype-decl", true)
        safeSetFeature(xmlReader, "http://xml.org/sax/features/external-general-entities", false)
        safeSetFeature(xmlReader, "http://xml.org/sax/features/external-parameter-entities", false)
        safeSetFeature(xmlReader, "http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        runCatching {
            xmlReader.entityResolver = EntityResolver { _, _ -> InputSource(StringReader("")) }
        }
        xmlReader.contentHandler = handler
        xmlReader.parse(InputSource(reader))
        return handler.result()
    }

    fun parseTimestamp(raw: String?, timeZone: TimeZone = TimeZone.getDefault()): Long? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        val match = TIMESTAMP_RE.matchEntire(value) ?: return null
        val groups = match.groupValues
        val year = groups[1].toIntOrNull() ?: return null
        val month = groups[2].toIntOrNull() ?: return null
        val day = groups[3].toIntOrNull() ?: return null
        val hour = groups[4].toIntOrNull() ?: return null
        val minute = groups[5].toIntOrNull() ?: return null
        val second = groups[6].toIntOrNull() ?: 0
        if (month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) {
            return null
        }
        val zoneToken = groups[7].takeIf { it.isNotEmpty() }
        val offsetMinutes = zoneToken?.let(::parseOffsetMinutes)
        val calendar = Calendar.getInstance(
            if (zoneToken != null && offsetMinutes != null) {
                TimeZone.getTimeZone("UTC")
            } else {
                timeZone
            },
            Locale.US,
        ).apply {
            clear()
            set(year, month - 1, day, hour, minute, second)
        }
        val millis = calendar.timeInMillis
        return if (zoneToken != null && offsetMinutes != null) {
            millis - offsetMinutes * 60_000L
        } else {
            millis
        }
    }

    private fun parseOffsetMinutes(token: String): Int? {
        val value = token.trim()
        if (value.equals("Z", ignoreCase = true) ||
            value.equals("UTC", ignoreCase = true) ||
            value.equals("GMT", ignoreCase = true)
        ) {
            return 0
        }
        val match = OFFSET_RE.matchEntire(value) ?: return null
        val hours = match.groupValues[2].toIntOrNull() ?: return null
        val minutes = match.groupValues[3].toIntOrNull() ?: return null
        if (hours > 14 || minutes > 59) return null
        val sign = if (match.groupValues[1] == "-") -1 else 1
        return sign * (hours * 60 + minutes)
    }

    private fun safeSetFeature(reader: XMLReader, name: String, value: Boolean) {
        runCatching { reader.setFeature(name, value) }
    }

    private class Handler(
        private val wanted: Set<String>,
        private val wantedNames: Set<String>,
        private val options: Options,
    ) : DefaultHandler() {
        private val horizonMs = options.nowMs + options.windowMs
        private val result = LinkedHashMap<String, MutableList<EpgProgram>>()
        private val nameKeysByXmlId = LinkedHashMap<String, MutableSet<String>>()
        private var total = 0

        private var inChannel = false
        private var channelXmlId: String? = null
        private var capturingDisplayName = false
        private var displayNameBuf: StringBuilder? = null

        private var inProgramme = false
        private var channelId: String? = null
        private var programmeKeys: List<String> = emptyList()
        private var startMs = 0L
        private var endMs = 0L
        private var capturingTitle = false
        private var capturingDesc = false
        private var titleBuf: StringBuilder? = null
        private var descBuf: StringBuilder? = null

        override fun startElement(
            uri: String?,
            localName: String?,
            qName: String?,
            attributes: Attributes?,
        ) {
            val name = elementName(localName, qName)
            when (name) {
                "channel" -> {
                    inChannel = true
                    channelXmlId = attributes?.getValue("id")?.let { EpgSourceUrls.normalizeTvgId(it) }
                    capturingDisplayName = false
                    displayNameBuf = null
                }

                "display-name" -> if (inChannel) {
                    capturingDisplayName = true
                    displayNameBuf = StringBuilder()
                }

                "programme" -> {
                    inProgramme = false
                    capturingTitle = false
                    capturingDesc = false
                    titleBuf = null
                    descBuf = null
                    channelId = null
                    programmeKeys = emptyList()
                    val attrs = attributes ?: return
                    val channel = attrs.getValue("channel")
                        ?.let { EpgSourceUrls.normalizeTvgId(it) }
                        ?: return
                    val keys = LinkedHashSet<String>()
                    if (channel in wanted) keys += channel
                    nameKeysByXmlId[channel]?.forEach { nameKey ->
                        keys += EpgSourceUrls.nameLookupKey(nameKey)
                    }
                    if (keys.isEmpty()) return
                    val start = parseTimestamp(attrs.getValue("start"), options.timeZone)
                    val stop = parseTimestamp(attrs.getValue("stop"), options.timeZone)
                    if (start == null || stop == null) return
                    if (stop <= start || stop <= options.nowMs || start >= horizonMs) return
                    inProgramme = true
                    channelId = channel
                    programmeKeys = keys.toList()
                    startMs = start
                    endMs = stop
                }

                "title" -> if (inProgramme) {
                    capturingTitle = true
                    titleBuf = StringBuilder()
                }

                "desc" -> if (inProgramme) {
                    capturingDesc = true
                    descBuf = StringBuilder()
                }
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (capturingDisplayName) displayNameBuf?.append(ch, start, length)
            if (!inProgramme) return
            if (capturingTitle) titleBuf?.append(ch, start, length)
            if (capturingDesc) descBuf?.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            when (elementName(localName, qName)) {
                "display-name" -> {
                    if (inChannel && capturingDisplayName) {
                        val xmlId = channelXmlId
                        val nameKey = EpgSourceUrls.normalizeChannelName(displayNameBuf?.toString())
                        if (xmlId != null && nameKey.isNotEmpty() && nameKey in wantedNames) {
                            nameKeysByXmlId.getOrPut(xmlId) { LinkedHashSet() }.add(nameKey)
                        }
                    }
                    capturingDisplayName = false
                    displayNameBuf = null
                }

                "channel" -> {
                    inChannel = false
                    channelXmlId = null
                    capturingDisplayName = false
                    displayNameBuf = null
                }

                "title" -> capturingTitle = false

                "desc" -> capturingDesc = false

                "programme" -> {
                    if (inProgramme) finishProgramme()
                    inProgramme = false
                    channelId = null
                    programmeKeys = emptyList()
                    capturingTitle = false
                    capturingDesc = false
                    titleBuf = null
                    descBuf = null
                }
            }
        }

        private fun finishProgramme() {
            if (total >= MAX_TOTAL_PROGRAMS) return
            if (programmeKeys.isEmpty()) return
            val title = titleBuf?.toString()
                ?.replace(WS_RE, " ")
                ?.trim()
                ?.take(TITLE_MAX_CHARS)
                ?.takeIf { it.isNotEmpty() }
                ?: return
            val description = descBuf?.toString()
                ?.replace(WS_RE, " ")
                ?.trim()
                ?.take(DESC_MAX_CHARS)
                ?.takeIf { it.isNotEmpty() }
            val program = EpgProgram(
                startMs = startMs,
                endMs = endMs,
                title = title,
                description = description,
            )
            for (key in programmeKeys) {
                if (total >= MAX_TOTAL_PROGRAMS) break
                val list = result.getOrPut(key) { mutableListOf() }
                if (list.size >= options.maxPerChannel) continue
                list += program
                total += 1
            }
        }

        fun result(): Map<String, List<EpgProgram>> =
            result.mapValues { entry -> entry.value.toList() }

        private fun elementName(localName: String?, qName: String?): String =
            (localName?.takeIf { it.isNotEmpty() } ?: qName ?: "")
                .substringAfter(':')
                .lowercase(Locale.ROOT)
    }
}
