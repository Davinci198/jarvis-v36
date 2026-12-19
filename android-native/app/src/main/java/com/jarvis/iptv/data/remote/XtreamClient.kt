package com.jarvis.iptv.data.remote

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.io.InterruptedIOException

data class XtreamLoadResult(val channels: List<Channel>, val warnings: List<String>)

interface XtreamRemote {
    suspend fun load(
        host: String,
        username: String,
        password: String,
        onProgress: (String, String?) -> Unit = { _, _ -> },
    ): XtreamLoadResult
}

class XtreamClient(private val http: HttpFetcher) : XtreamRemote {
    override suspend fun load(
        host: String,
        username: String,
        password: String,
        onProgress: (String, String?) -> Unit,
    ): XtreamLoadResult {
        val normalizedHost = normalizeHost(host)
        onProgress("XTREAM_STEP", "login")
        authenticate(normalizedHost, username, password)
        onProgress("XTREAM_STEP", "fetch lists")

        val liveCats = call(normalizedHost, username, password, "get_live_categories")
        val vodCats = call(normalizedHost, username, password, "get_vod_categories")
        val seriesCats = call(normalizedHost, username, password, "get_series_categories")
        val liveStreams = call(normalizedHost, username, password, "get_live_streams")
        val vodStreams = call(normalizedHost, username, password, "get_vod_streams")
        val seriesStreams = call(normalizedHost, username, password, "get_series")

        val liveMap = categoryMap(liveCats)
        val vodMap = categoryMap(vodCats)
        val seriesMap = categoryMap(seriesCats)
        val userQ = encodeUriComponent(username)
        val passQ = encodeUriComponent(password)
        val channels = mutableListOf<Channel>()

        for (stream in liveStreams.objects()) {
            val sid = stream.str("stream_id") ?: continue
            channels += Channel(
                id = "live-$sid",
                name = stream.str("name")?.ifEmpty { null } ?: "Unknown",
                url = "$normalizedHost/live/$userQ/$passQ/$sid.m3u8",
                logo = stream.str("stream_icon")?.ifEmpty { null },
                group = liveMap[stream.str("category_id")]?.ifEmpty { null },
                tvgId = stream.str("epg_channel_id")?.ifEmpty { null },
                kind = ChannelKind.LIVE,
                streamId = sid,
            )
        }
        for (stream in vodStreams.objects()) {
            val sid = stream.str("stream_id") ?: continue
            val ext = encodeUriComponent(stream.str("container_extension")?.ifEmpty { null } ?: "mp4")
            channels += Channel(
                id = "vod-$sid",
                name = stream.str("name")?.ifEmpty { null } ?: "Unknown",
                url = "$normalizedHost/movie/$userQ/$passQ/$sid.$ext",
                logo = stream.str("stream_icon")?.ifEmpty { null },
                group = vodMap[stream.str("category_id")]?.ifEmpty { null },
                kind = ChannelKind.VOD,
                streamId = sid,
            )
        }
        for (stream in seriesStreams.objects()) {
            val sid = stream.str("series_id") ?: continue
            channels += Channel(
                id = "series-$sid",
                name = stream.str("name")?.ifEmpty { null } ?: "Unknown",
                url = "",
                logo = stream.str("cover")?.ifEmpty { null },
                group = seriesMap[stream.str("category_id")]?.ifEmpty { null },
                kind = ChannelKind.SERIES,
                seriesId = sid,
            )
        }

        onProgress("XTREAM_DONE", "channels=${channels.size}")
        return XtreamLoadResult(channels = channels, warnings = emptyList())
    }

    private suspend fun authenticate(host: String, username: String, password: String) {
        val info = xtreamGet(host, mapOf("username" to username, "password" to password))
        val userInfo = (info as? JsonObject)?.get("user_info") as? JsonObject
        if (!userInfo?.get("auth").isTruthy()) {
            throw IllegalStateException("Date Xtream invalide (user/par greșite)")
        }
    }

    private suspend fun call(
        host: String,
        username: String,
        password: String,
        action: String,
    ): JsonElement = xtreamGet(
        host,
        mapOf("username" to username, "password" to password, "action" to action),
    )

    private suspend fun xtreamGet(host: String, params: Map<String, String>): JsonElement {
        val query = params.entries.joinToString("&") { (key, value) ->
            "${encodeUriComponent(key)}=${encodeUriComponent(value)}"
        }
        val url = "$host/player_api.php?$query"
        val result = try {
            http.getText(url, headers = mapOf("Accept" to "*/*"))
        } catch (error: InterruptedIOException) {
            throw IllegalStateException("Xtream server timeout", error)
        } catch (error: IOException) {
            throw IllegalStateException(
                "Xtream server unreachable: ${error.message ?: "network error"}",
                error,
            )
        } catch (error: FetchException) {
            throw IllegalStateException(
                "Xtream server unreachable: ${error.message ?: "network error"}",
                error,
            )
        }
        if (!result.ok) {
            throw IllegalStateException("Xtream server HTTP ${result.status}")
        }
        return try {
            Json.parseToJsonElement(result.body)
        } catch (error: Exception) {
            throw IllegalStateException("Xtream server returned invalid JSON", error)
        }
    }

    private fun normalizeHost(raw: String): String {
        var value = raw.trim().trimEnd('/')
        if (value.isEmpty()) throw IllegalArgumentException("Completează hostul Xtream")
        if (!SCHEME_RE.containsMatchIn(value)) value = "http://$value"
        val parsed = value.toHttpUrlOrNull() ?: throw IllegalArgumentException("Host Xtream invalid")
        if (parsed.scheme != "http" && parsed.scheme != "https") {
            throw IllegalArgumentException("Host Xtream invalid")
        }
        return value
    }

    private fun categoryMap(cats: JsonElement?): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (item in cats.objects()) {
            val id = item.str("category_id") ?: continue
            result[id] = item.str("category_name").orEmpty()
        }
        return result
    }

    private fun JsonElement?.objects(): List<JsonObject> =
        (this as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

    private fun JsonObject.str(name: String): String? {
        val element = this[name] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        return primitive.content
    }

    private fun JsonElement?.isTruthy(): Boolean {
        if (this == null || this is JsonNull) return false
        val primitive = this as? JsonPrimitive ?: return false
        val content = primitive.content
        return content.isNotEmpty() && content != "0" && !content.equals("false", ignoreCase = true)
    }

    companion object {
        private val SCHEME_RE = Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE)
    }
}
