package com.jarvis.iptv.data.subtitles

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import java.text.Normalizer

/** Title and optional year extracted from a channel or release name. */
data class SubtitleTitleInfo(
    val title: String,
    val year: Int? = null,
)

/**
 * Cleans IPTV channel names into a searchable movie/series title:
 * strips provider prefixes, quality tags, bracketed segments and extensions,
 * and extracts the year from parentheses or a standalone 19xx/20xx token.
 */
object SubtitleTitle {
    private const val MIN_YEAR = 1900
    private const val MAX_YEAR = 2099

    private val BRACKETS = Regex("""[\[\(\{]([^\]\)\}]*)[\]\)\}]""")
    private val EXTENSION = Regex(
        """\.(mkv|mp4|avi|mov|ts|m3u8|srt|flv|wmv|webm|mpg|mpeg|m4v)$""",
        RegexOption.IGNORE_CASE,
    )
    private val PREFIX_TAGS = Regex(
        """^(?:(?:ro|en|hd|fhd|uhd|sd|hq|4k|8k|vip|multi|dublat|subtitrat|romanesc|românesc|ro-?hd)[\s\-:|]+)+""",
        RegexOption.IGNORE_CASE,
    )
    private val TOKEN_SEPARATORS = Regex("""[\s._]+""")
    private val YEAR_TOKEN = Regex("""^(?:19|20)\d{2}$""")
    private val MEDIA_TAG = Regex("""^(?:\d{3,4}p|\d{3,4}x\d{3,4}|\d\.\d)$""")
    private val TAG_TOKENS = setOf(
        "4k", "8k", "uhd", "fhd", "hd", "sd", "hq", "vip", "multi", "dublat", "subtitrat",
        "romanesc", "românesc", "hevc", "h264", "h265", "x264", "x265", "10bit", "8bit",
        "hdr", "hdr10", "hdr10plus", "dv", "ac3", "eac3", "aac", "dts", "web", "webrip",
        "web-dl", "webdl", "bluray", "blu-ray", "brrip", "bdrip", "hdtv", "dvdrip", "remux",
        "proper", "repack", "internal", "ro", "romanian", "latino", "dual", "audio",
        "mkv", "mp4", "avi", "ts",
    )
    private val COMBINING_MARKS = Regex("""\p{Mn}+""")
    private val IMDB_TT_ID = Regex("""tt(\d{5,12})""", RegexOption.IGNORE_CASE)

    fun parseYear(raw: String?): Int? {
        val value = raw?.trim().orEmpty()
        if (!YEAR_TOKEN.matches(value)) return null
        val year = value.toIntOrNull() ?: return null
        return year.takeIf { it in MIN_YEAR..MAX_YEAR }
    }

    fun clean(raw: String): SubtitleTitleInfo {
        val original = raw.trim()
        if (original.isEmpty()) return SubtitleTitleInfo("")
        var year: Int? = null
        var text = BRACKETS.replace(original) { match ->
            if (year == null) year = parseYear(firstYearIn(match.groupValues[1]))
            " "
        }
        text = EXTENSION.replace(text, " ")
        text = PREFIX_TAGS.replace(text, " ")
        val tokens = text.split(TOKEN_SEPARATORS).filter { it.isNotBlank() }
        val currentYear = (System.currentTimeMillis() / 31_557_600_000L + 1970L).toInt()
        val kept = ArrayList<String>(tokens.size)
        for (token in tokens) {
            val bare = token.trim('-', '|', ':', ',', '.', '\'', '"')
            if (bare.isEmpty()) continue
            val lower = bare.lowercase()
            if (year == null && tokens.size > 1 && YEAR_TOKEN.matches(bare)) {
                val candidate = bare.toInt()
                if (candidate in MIN_YEAR..currentYear) {
                    year = candidate
                    continue
                }
            }
            if (lower in TAG_TOKENS) continue
            if (MEDIA_TAG.matches(lower)) continue
            kept += bare
        }
        val cleaned = kept.joinToString(" ")
            .replace(Regex("""\s+"""), " ")
            .trim('-', '|', ':', ',', '.')
        val title = if (cleaned.isNotEmpty()) cleaned else fallbackTitle(original)
        return SubtitleTitleInfo(title = title, year = year)
    }

    fun normalizeImdbId(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        IMDB_TT_ID.find(text)?.let { match -> return match.groupValues[1] }
        return text.filter { it.isDigit() }.takeIf { it.length in 5..12 }
    }

    fun fromChannel(
        channel: Channel,
        parentName: String? = null,
        language: String = "ro",
        listId: String? = null,
        imdbId: String? = null,
    ): SubtitleQuery {
        val isSeries = channel.kind == ChannelKind.SERIES && channel.episodeNumber != null
        val rawTitle = if (isSeries) {
            parentName?.trim()?.takeIf { it.isNotEmpty() }
                ?: channel.name.substringBefore(" · ").trim().ifEmpty { channel.name }
        } else {
            channel.name
        }
        val cleaned = clean(rawTitle)
        return SubtitleQuery(
            title = cleaned.title,
            year = cleaned.year ?: channel.year,
            season = if (isSeries) channel.seasonNumber else null,
            episode = if (isSeries) channel.episodeNumber else null,
            language = normalizeLanguage(language),
            listId = listId,
            originalName = channel.name,
            imdbId = normalizeImdbId(imdbId),
        )
    }

    fun normalizeLanguage(language: String?): String {
        val code = language?.trim()?.lowercase().orEmpty()
        return when {
            code.startsWith("ro") || code == "rum" || code == "ron" -> "ro"
            code.isEmpty() -> "ro"
            else -> code.substringBefore('-').substringBefore('_')
        }
    }

    /** Lowercase, diacritics-free, punctuation-separated form used by the scorer. */
    fun normalizeForMatch(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        val stripped = COMBINING_MARKS.replace(decomposed, "")
        return stripped.replace(Regex("""[^a-z0-9]+"""), " ").trim()
    }

    fun tokenize(text: String): Set<String> =
        normalizeForMatch(text).split(' ').filter { it.isNotEmpty() }.toSet()

    /** Search-friendly query text (diacritics stripped, spaces preserved). */
    fun normalizeForSearch(text: String): String = normalizeForMatch(text)

    private fun firstYearIn(text: String): String? =
        Regex("""(?<!\d)((?:19|20)\d{2})(?!\d)""").find(text)?.groupValues?.getOrNull(1)

    private fun fallbackTitle(original: String): String {
        val noBrackets = BRACKETS.replace(original, " ")
        val trimmed = noBrackets.trim(' ', '-', '|', ':', ',', '.')
        return trimmed.ifEmpty { original }
    }
}
