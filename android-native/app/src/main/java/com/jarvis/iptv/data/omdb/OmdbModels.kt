package com.jarvis.iptv.data.omdb

import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

enum class OmdbMediaType(val apiType: String) {
    MOVIE("movie"),
    SERIES("series"),
}

data class OmdbQuery(val title: String, val year: Int?)

data class OmdbSearchResult(
    val imdbId: String,
    val title: String,
    val year: String?,
    val mediaType: OmdbMediaType?,
    val posterUrl: String?,
)

data class OmdbMetadata(
    val imdbId: String?,
    val title: String,
    val year: String?,
    val overview: String?,
    val rating: Double?,
    val genres: List<String>,
    val posterUrl: String?,
)

enum class OmdbConnectResult { CONNECTED, INVALID_KEY, REJECTED, NETWORK_ERROR }

/**
 * Pure OMDb helpers: channel-name parsing, key validation, URL construction,
 * JSON mapping and best-match scoring. No Android dependencies.
 */
object OmdbModels {
    const val API_BASE = "https://www.omdbapi.com/"

    private val YEAR_PAREN = Regex("""\((\d{4})\)""")
    private val YEAR_TRAILING = Regex("""(?:^|[\s._-])((?:19|20)\d{2})$""")
    private val EDGE_SEPARATORS = Regex("""^[\s_.:•|-]+|[\s_.:•|-]+$""")
    private val WHITESPACE = Regex("""\s+""")
    private val TAG_CHARS = charArrayOf('(', ')', '[', ']', '-', '_', '.', ':')

    private val TAGS = setOf(
        "4k", "uhd", "fhd", "hd", "sd", "hdr", "hdr10", "dv", "hevc", "x265", "x264",
        "1080p", "720p", "480p", "2160p", "1080", "720", "h264", "h265",
        "multi", "ro", "en", "fr", "de", "it", "es", "hu", "ru", "eng", "rom",
        "dublat", "subtitrat", "sub", "dub", "vo", "vf", "vostfr",
        "remux", "bluray", "bdrip", "web-dl", "webdl", "webrip", "hdtv", "dvdrip",
        "ac3", "aac", "dd5.1", "dts", "10bit", "8bit", "romania", "romanesc", "romaneasca",
    )

    /**
     * Extracts a searchable title and optional year from a playlist channel name,
     * e.g. "Avatar (2009) FHD RO" -> OmdbQuery("Avatar", 2009).
     */
    fun parseQuery(rawName: String, fallbackYear: Int? = null): OmdbQuery {
        val original = rawName.trim()
        if (original.isEmpty()) return OmdbQuery("", fallbackYear)
        var text = stripBrackets(original).trim()
        var year: Int? = null
        YEAR_PAREN.find(text)?.let { match ->
            year = match.groupValues[1].toIntOrNull()
            text = text.removeRange(match.range).trim()
        }
        var changed = true
        while (changed) {
            changed = false
            val parts = text.split(WHITESPACE)
            val last = parts.lastOrNull()?.trim() ?: ""
            val tag = last.trim(*TAG_CHARS).lowercase(Locale.ROOT)
            if (tag in TAGS) {
                text = parts.dropLast(1).joinToString(" ").trim()
                changed = true
                continue
            }
            if (year == null) {
                YEAR_TRAILING.find(text)?.let { match ->
                    year = match.groupValues[1].toIntOrNull()
                    text = text.substring(0, match.groups[1]?.range?.first ?: 0).trim()
                    changed = true
                }
                if (changed) continue
            }
            val cleaned = EDGE_SEPARATORS.replace(text, "")
            if (cleaned != text) {
                text = cleaned
                changed = true
            }
        }
        val title = text.replace(WHITESPACE, " ").trim()
        return OmdbQuery(title.ifEmpty { original }, year ?: fallbackYear)
    }

    /**
     * Accepts the free OMDb API key (typically 8 hex chars) sent by email.
     */
    fun apiKeyFor(input: String): String? {
        var trimmed = input.trim()
        if (trimmed.startsWith("apikey=", ignoreCase = true)) {
            trimmed = trimmed.substring("apikey=".length).trim()
        }
        if (trimmed.length !in 6..64) return null
        if (trimmed.any { !it.isLetterOrDigit() && it != '_' && it != '-' }) return null
        return trimmed
    }

    fun endpointUrl(params: Map<String, String>): String {
        val query = params.entries.joinToString("&") { (key, value) ->
            "${encode(key)}=${encode(value)}"
        }
        val base = API_BASE.trimEnd('/')
        return if (query.isEmpty()) base else "$base/?$query"
    }

    fun parseError(body: String): String? {
        return try {
            val root = Json.parseToJsonElement(body).jsonObject
            root.str("Error")?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    fun isInvalidApiKey(body: String): Boolean {
        val error = parseError(body) ?: return false
        return error.contains("Invalid API key", ignoreCase = true) ||
            error.contains("No API key", ignoreCase = true)
    }

    fun isLimitReached(body: String): Boolean {
        val error = parseError(body) ?: return false
        return error.contains("limit", ignoreCase = true)
    }

    fun parseDetails(body: String): OmdbMetadata? {
        return try {
            val obj = Json.parseToJsonElement(body).jsonObject
            if (obj.str("Response").equals("False", ignoreCase = true)) return null
            val title = obj.clean("Title") ?: return null
            val rating = obj.clean("imdbRating")?.toDoubleOrNull()?.takeIf { it > 0.0 }
            val genres = obj.clean("Genre")
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() && !it.equals("N/A", ignoreCase = true) }
                .orEmpty()
            OmdbMetadata(
                imdbId = obj.clean("imdbID"),
                title = title,
                year = obj.clean("Year"),
                overview = obj.clean("Plot"),
                rating = rating,
                genres = genres,
                posterUrl = obj.clean("Poster")?.let { url -> url.takeIf { isHttpUrl(url) } },
            )
        } catch (_: Exception) {
            null
        }
    }

    fun parseSearch(body: String): List<OmdbSearchResult> {
        return try {
            val obj = Json.parseToJsonElement(body).jsonObject
            if (obj.str("Response").equals("False", ignoreCase = true)) return emptyList()
            val items = obj["Search"] as? JsonArray ?: return emptyList()
            items.mapNotNull { element ->
                val item = element as? JsonObject ?: return@mapNotNull null
                val imdbId = item.clean("imdbID") ?: return@mapNotNull null
                val title = item.clean("Title") ?: return@mapNotNull null
                val mediaType = when (item.clean("Type")?.lowercase(Locale.ROOT)) {
                    "movie" -> OmdbMediaType.MOVIE
                    "series" -> OmdbMediaType.SERIES
                    else -> null
                }
                OmdbSearchResult(
                    imdbId = imdbId,
                    title = title,
                    year = item.clean("Year"),
                    mediaType = mediaType,
                    posterUrl = item.clean("Poster")?.takeIf { isHttpUrl(it) },
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun metadataFromSearch(result: OmdbSearchResult): OmdbMetadata = OmdbMetadata(
        imdbId = result.imdbId,
        title = result.title,
        year = result.year,
        overview = null,
        rating = null,
        genres = emptyList(),
        posterUrl = result.posterUrl,
    )

    fun bestMatch(
        results: List<OmdbSearchResult>,
        queryTitle: String,
        year: Int?,
    ): OmdbSearchResult? {
        if (results.isEmpty()) return null
        val wanted = normalizeTitle(queryTitle)
        if (wanted.isEmpty()) return null
        var best: OmdbSearchResult? = null
        var bestScore = 0
        for (result in results) {
            val candidate = normalizeTitle(result.title)
            var score = 0
            when {
                candidate == wanted -> score += 6
                candidate.startsWith(wanted) || wanted.startsWith(candidate) -> score += 4
                candidate.contains(wanted) || wanted.contains(candidate) -> score += 2
            }
            val candidateYear = yearOf(result.year)
            if (year != null && candidateYear != null) {
                if (candidateYear == year) {
                    score += 3
                } else if (kotlin.math.abs(candidateYear - year) <= 1) {
                    score += 1
                }
            }
            if (score > bestScore) {
                bestScore = score
                best = result
            }
        }
        return best
    }

    fun metaLine(metadata: OmdbMetadata?): String? {
        if (metadata == null) return null
        val parts = mutableListOf<String>()
        metadata.year?.takeIf { it.isNotBlank() }?.let { parts += it }
        metadata.rating?.let { parts += String.format(Locale.US, "★ %.1f", it) }
        metadata.genres.takeIf { it.isNotEmpty() }?.let { parts += it.take(3).joinToString(", ") }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    fun normalizeTitle(value: String): String {
        val decomposed = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        val stripped = buildString(decomposed.length) {
            for (ch in decomposed) {
                if (!Character.isLetterOrDigit(ch) && ch != ' ') continue
                append(ch)
            }
        }
        return stripped.split(WHITESPACE).filter { it.isNotEmpty() }.joinToString(" ")
    }

    /**
     * Removes [...] and {...} groups without regex character classes, which behave
     * differently between the JVM test runtime and Android's ICU regex engine.
     */
    private fun stripBrackets(value: String): String {
        val out = StringBuilder(value.length)
        var squareDepth = 0
        var braceDepth = 0
        for (ch in value) {
            when (ch) {
                '[' -> squareDepth += 1
                ']' -> if (squareDepth > 0) squareDepth -= 1
                '{' -> braceDepth += 1
                '}' -> if (braceDepth > 0) braceDepth -= 1
                else -> if (squareDepth == 0 && braceDepth == 0) out.append(ch)
            }
        }
        return out.toString()
    }

    private fun yearOf(value: String?): Int? {
        val year = value?.trim()?.take(4) ?: return null
        if (year.length != 4 || !year.all(Char::isDigit)) return null
        return year.toIntOrNull()
    }

    private fun JsonObject.clean(name: String): String? {
        val value = str(name)?.trim() ?: return null
        if (value.isEmpty() || value.equals("N/A", ignoreCase = true)) return null
        return value
    }

    private fun JsonObject.str(name: String): String? {
        val primitive = this[name] as? JsonPrimitive ?: return null
        if (!primitive.isString) return null
        return primitive.contentOrNull
    }

    private fun isHttpUrl(value: String): Boolean =
        value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true)

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
