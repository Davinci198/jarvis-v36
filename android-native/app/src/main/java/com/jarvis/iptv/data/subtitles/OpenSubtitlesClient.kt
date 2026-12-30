package com.jarvis.iptv.data.subtitles

import com.jarvis.iptv.util.JarvisLog
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody

/**
 * Minimal client for the public legacy OpenSubtitles REST API
 * (https://rest.opensubtitles.org/search/...), no account or API key.
 */
class OpenSubtitlesClient(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val userAgent: String = DEFAULT_USER_AGENT,
    private val client: OkHttpClient = defaultHttpClient(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun searchUrl(query: SubtitleQuery): String {
        val builder = StringBuilder(baseUrl.trim().trimEnd('/'))
        builder.append("/search/sublanguageid-").append(legacyLanguageId(query.language))
        val imdbId = SubtitleTitle.normalizeImdbId(query.imdbId)
        if (imdbId != null) {
            builder.append("/imdbid-").append(imdbId)
        } else {
            val queryText = SubtitleTitle.normalizeForSearch(query.title)
            if (queryText.isNotEmpty()) {
                builder.append("/query-").append(encodePathSegment(queryText))
            }
        }
        val season = query.season
        val episode = query.episode
        if (query.isSeries && season != null && episode != null) {
            builder.append("/season-").append(season).append("/episode-").append(episode)
        }
        return builder.toString()
    }

    suspend fun search(query: SubtitleQuery): Result<List<SubtitleSearchResult>> = runIo("search") {
        val url = searchUrl(query)
        val body = executeText(url)
        val results = parseSearchResponse(body)
        JarvisLog.i("SUBTITLES search results=${results.size} lang=${query.language}")
        results
    }

    suspend fun download(
        result: SubtitleSearchResult,
        maxBytes: Int = SubtitleCodec.MAX_SUBTITLE_BYTES,
    ): Result<ByteArray> {
        if (!result.downloadUrl.startsWith("http://") && !result.downloadUrl.startsWith("https://")) {
            return Result.failure(IOException("Unsupported subtitle download URL"))
        }
        return runIo("download") {
            val request = Request.Builder()
                .url(result.downloadUrl)
                .header("User-Agent", userAgent)
                .header("Accept", "*/*")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val declared = response.body?.contentLength() ?: -1L
                if (declared > maxBytes) throw IOException("Subtitle payload is too large")
                val bytes = readBytesLimited(response.body, maxBytes)
                JarvisLog.i("SUBTITLES download bytes=${bytes.size} format=${result.format.take(12)}")
                bytes
            }
        }
    }

    fun parseSearchResponse(body: String): List<SubtitleSearchResult> {
        val root = try {
            json.parseToJsonElement(body)
        } catch (_: Exception) {
            return emptyList()
        }
        val array = root as? JsonArray ?: return emptyList()
        return array.mapNotNull { element -> parseResult(element) }
            .sortedWith(compareByDescending<SubtitleSearchResult> { it.downloads }.thenBy { it.id })
    }

    private fun parseResult(element: JsonElement): SubtitleSearchResult? {
        val obj = element as? JsonObject ?: return null
        return try {
            parseResultObject(obj)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseResultObject(obj: JsonObject): SubtitleSearchResult? {
        val id = obj.str("IDSubtitleFile") ?: obj.str("IDSubtitle") ?: return null
        val downloadUrl = obj.str("SubDownloadLink") ?: return null
        if (!downloadUrl.startsWith("http://") && !downloadUrl.startsWith("https://")) return null
        val language = (obj.str("SubLanguageID") ?: obj.str("ISO639") ?: "").lowercase()
        val languageName = obj.str("LanguageName") ?: obj.str("SubLanguageID") ?: ""
        if (!isRomanianResult(language, languageName)) return null
        val fileName = obj.str("SubFileName") ?: obj.str("MovieReleaseName") ?: "$id.srt"
        val releaseName = obj.str("MovieReleaseName") ?: obj.str("MovieName") ?: fileName
        val movieName = obj.str("MovieName") ?: releaseName
        return SubtitleSearchResult(
            id = id,
            fileName = fileName,
            releaseName = releaseName,
            movieName = movieName,
            year = SubtitleTitle.parseYear(obj.str("MovieYear")),
            season = obj.int("SeriesSeason")?.takeIf { it > 0 },
            episode = obj.int("SeriesEpisode")?.takeIf { it > 0 },
            downloads = obj.int("SubDownloadsCnt") ?: 0,
            format = obj.str("SubFormat") ?: "",
            downloadUrl = downloadUrl,
            language = language.ifEmpty { "rum" },
        )
    }

    private fun isRomanianResult(languageId: String, languageName: String): Boolean {
        if (languageId in ROMANIAN_IDS) return true
        if (SubtitlePolicy.isRomanianLanguage(languageId)) return true
        return SubtitlePolicy.isRomanianLabel(languageName)
    }

    private fun executeText(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json")
            .get()
            .build()
        JarvisLog.i("SUBTITLES GET path=${url.substringAfter(baseUrl.trimEnd('/'), "")}")
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body ?: return@use ""
            val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
            String(readBytesLimited(body, MAX_SEARCH_BYTES), charset)
        }
    }

    private fun readBytesLimited(body: ResponseBody?, maxBytes: Int): ByteArray {
        val stream = body?.byteStream() ?: throw IOException("Empty subtitle response")
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) throw IOException("Subtitle payload is too large")
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private suspend fun <T> runIo(label: String, block: () -> T): Result<T> = withContext(Dispatchers.IO) {
        try {
            Result.success(block())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            JarvisLog.w("SUBTITLES $label failed: ${error.javaClass.simpleName}")
            Result.failure(error)
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://rest.opensubtitles.org"
        const val DEFAULT_USER_AGENT = "JarvisIPTV/71.0.0"
        private const val MAX_SEARCH_BYTES = 8 * 1024 * 1024
        private val ROMANIAN_IDS = setOf("rum", "ron", "ro")

        fun userAgentFor(versionName: String?): String =
            "JarvisIPTV/${versionName?.trim()?.takeIf { it.isNotEmpty() } ?: "1.0"}"

        fun legacyLanguageId(language: String?): String {
            val normalized = SubtitleTitle.normalizeLanguage(language)
            return if (normalized == "ro") "rum" else normalized
        }

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(35, TimeUnit.SECONDS)
            .build()

        private fun encodePathSegment(value: String): String =
            URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}

private fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf {
        it.isNotEmpty() && !it.equals("null", ignoreCase = true)
    }

private fun JsonObject.int(key: String): Int? =
    str(key)?.toDoubleOrNull()?.toInt()
