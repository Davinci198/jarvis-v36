package com.jarvis.iptv.data.tmdb

import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

enum class TmdbMediaType { MOVIE, TV }

data class TmdbQuery(val title: String, val year: Int?)

data class TmdbSearchResult(
    val id: Int,
    val mediaType: TmdbMediaType,
    val title: String,
    val year: String?,
    val overview: String?,
    val rating: Double?,
    val posterPath: String?,
)

data class TmdbMetadata(
    val id: Int,
    val mediaType: TmdbMediaType,
    val title: String,
    val year: String?,
    val overview: String?,
    val rating: Double?,
    val genres: List<String>,
    val posterUrl: String?,
    val backdropUrl: String?,
    val runtimeMinutes: Int?,
)

sealed interface TmdbAuth {
    data class ApiKey(val key: String) : TmdbAuth
    data class Bearer(val token: String) : TmdbAuth
}

enum class TmdbConnectResult { CONNECTED, INVALID_KEY, REJECTED, NETWORK_ERROR }

/**
 * Pure TMDB helpers: channel-name parsing, auth/URL construction, JSON mapping
 * and best-match scoring. No Android dependencies, fully unit-tested.
 */
object TmdbModels {
    const val API_BASE = "https://api.themoviedb.org/3"
    const val POSTER_BASE = "https://image.tmdb.org/t/p/w500"
    const val BACKDROP_BASE = "https://image.tmdb.org/t/p/w780"

    private val YEAR_PAREN = Regex("""\((\d{4})\)""")
    private val YEAR_TRAILING = Regex("""(?:^|[\s._-])((?:19|20)\d{2})$""")
    private val BRACKETS = Regex("""\[[^\]]*]|\{[^}]*}""")
    private val EDGE_SEPARATORS = Regex("""^[\s\-_.:•|]+|[\s\-_.:•|]+$""")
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
     * e.g. "Avatar (2009) FHD RO" -> TmdbQuery("Avatar", 2009).
     */
    fun parseQuery(rawName: String): TmdbQuery {
        val original = rawName.trim()
        if (original.isEmpty()) return TmdbQuery("", null)
        var text = BRACKETS.replace(original, " ").trim()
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
        return TmdbQuery(title.ifEmpty { original }, year)
    }

    /**
     * Accepts a TMDB v3 API key (32 hex chars) or a v4 Read Access Token (JWT).
     */
    fun authFor(input: String): TmdbAuth? {
        var trimmed = input.trim()
        if (trimmed.startsWith("Bearer ", ignoreCase = true)) {
            trimmed = trimmed.substring("Bearer ".length).trim()
        }
        if (trimmed.isEmpty() || trimmed.length > 512) return null
        if (trimmed.any { it.isWhitespace() }) return null
        return if (trimmed.startsWith("eyJ")) {
            if (trimmed.length < 40 || !trimmed.contains('.')) null else TmdbAuth.Bearer(trimmed)
        } else {
            if (trimmed.length < 16 || !trimmed.all { it.isLetterOrDigit() || it == '_' || it == '-' }) {
                null
            } else {
                TmdbAuth.ApiKey(trimmed)
            }
        }
    }

    fun endpointUrl(path: String, params: Map<String, String>, auth: TmdbAuth): String {
        val all = LinkedHashMap<String, String>()
        all.putAll(params)
        if (auth is TmdbAuth.ApiKey) all["api_key"] = auth.key
        val normalizedPath = path.trimStart('/')
        val query = all.entries.joinToString("&") { (key, value) -> "${encode(key)}=${encode(value)}" }
        val base = "${API_BASE.trimEnd('/')}/$normalizedPath"
        return if (query.isEmpty()) base else "$base?$query"
    }

    fun headersFor(auth: TmdbAuth): Map<String, String> = when (auth) {
        is TmdbAuth.ApiKey -> mapOf("Accept" to "application/json")
        is TmdbAuth.Bearer -> mapOf(
            "Accept" to "application/json",
            "Authorization" to "Bearer ${auth.token}",
        )
    }

    fun parseSearch(body: String, mediaType: TmdbMediaType): List<TmdbSearchResult> {
        return try {
            val root = Json.parseToJsonElement(body).jsonObject
            val results = root["results"] as? JsonArray ?: return emptyList()
            results.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val id = obj.int("id") ?: return@mapNotNull null
                val titleKey = if (mediaType == TmdbMediaType.MOVIE) "title" else "name"
                val originalKey = if (mediaType == TmdbMediaType.MOVIE) "original_title" else "original_name"
                val dateKey = if (mediaType == TmdbMediaType.MOVIE) "release_date" else "first_air_date"
                val title = obj.str(titleKey) ?: obj.str(originalKey) ?: return@mapNotNull null
                TmdbSearchResult(
                    id = id,
                    mediaType = mediaType,
                    title = title,
                    year = yearOf(obj.str(dateKey)),
                    overview = obj.str("overview")?.trim()?.takeIf { it.isNotEmpty() },
                    rating = obj.double("vote_average")?.takeIf { it > 0.0 },
                    posterPath = obj.str("poster_path")?.takeIf { it.isNotBlank() },
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun parseDetails(body: String, mediaType: TmdbMediaType): TmdbMetadata? {
        return try {
            val obj = Json.parseToJsonElement(body).jsonObject
            val id = obj.int("id") ?: return null
            val titleKey = if (mediaType == TmdbMediaType.MOVIE) "title" else "name"
            val dateKey = if (mediaType == TmdbMediaType.MOVIE) "release_date" else "first_air_date"
            val title = obj.str(titleKey) ?: return null
            val genres = (obj["genres"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.str("name") }
                .filter { it.isNotBlank() }
            val runtime = obj.int("runtime") ?: (obj["episode_run_time"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
                ?.firstOrNull()
            TmdbMetadata(
                id = id,
                mediaType = mediaType,
                title = title,
                year = yearOf(obj.str(dateKey)),
                overview = obj.str("overview")?.trim()?.takeIf { it.isNotEmpty() },
                rating = obj.double("vote_average")?.takeIf { it > 0.0 },
                genres = genres,
                posterUrl = obj.str("poster_path")?.takeIf { it.isNotBlank() }?.let { "$POSTER_BASE$it" },
                backdropUrl = obj.str("backdrop_path")?.takeIf { it.isNotBlank() }?.let { "$BACKDROP_BASE$it" },
                runtimeMinutes = runtime?.takeIf { it > 0 },
            )
        } catch (_: Exception) {
            null
        }
    }

    fun metadataFromSearch(result: TmdbSearchResult): TmdbMetadata = TmdbMetadata(
        id = result.id,
        mediaType = result.mediaType,
        title = result.title,
        year = result.year,
        overview = result.overview,
        rating = result.rating,
        genres = emptyList(),
        posterUrl = result.posterPath?.let { "$POSTER_BASE$it" },
        backdropUrl = null,
        runtimeMinutes = null,
    )

    fun bestMatch(
        results: List<TmdbSearchResult>,
        queryTitle: String,
        year: Int?,
    ): TmdbSearchResult? {
        if (results.isEmpty()) return null
        val wanted = normalizeTitle(queryTitle)
        if (wanted.isEmpty()) return null
        var best: TmdbSearchResult? = null
        var bestScore = 0
        for (result in results) {
            val candidate = normalizeTitle(result.title)
            var score = 0
            when {
                candidate == wanted -> score += 6
                candidate.startsWith(wanted) || wanted.startsWith(candidate) -> score += 4
                candidate.contains(wanted) || wanted.contains(candidate) -> score += 2
            }
            val candidateYear = result.year?.toIntOrNull()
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

    fun metaLine(metadata: TmdbMetadata?): String? {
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

    private fun yearOf(date: String?): String? {
        val year = date?.trim()?.take(4) ?: return null
        return year.takeIf { it.length == 4 && it.all(Char::isDigit) }
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun JsonObject.str(name: String): String? {
        val primitive = this[name] as? JsonPrimitive ?: return null
        if (!primitive.isString) return null
        return primitive.contentOrNull
    }

    private fun JsonObject.int(name: String): Int? =
        (this[name] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.double(name: String): Double? =
        (this[name] as? JsonPrimitive)?.doubleOrNull
}
