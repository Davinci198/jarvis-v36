package com.jarvis.iptv.data.remote

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelOrdering
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.data.model.orderedGroupNames
import com.jarvis.iptv.util.AppMessages
import com.jarvis.iptv.util.JarvisLog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.io.InterruptedIOException

data class XtreamLoadResult(
    val channels: List<Channel>,
    val warnings: List<String>,
    val groups: ProviderGroups = ProviderGroups(),
)

data class XtreamEpisode(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String?,
    val url: String,
)

interface XtreamRemote {
    suspend fun load(
        host: String,
        username: String,
        password: String,
        onProgress: (String, String?) -> Unit = { _, _ -> },
    ): XtreamLoadResult

    suspend fun loadEpisodes(
        host: String,
        username: String,
        password: String,
        seriesId: String,
    ): List<XtreamEpisode>
}

class XtreamClient(private val http: HttpFetcher) : XtreamRemote {
    override suspend fun load(
        host: String,
        username: String,
        password: String,
        onProgress: (String, String?) -> Unit,
    ): XtreamLoadResult {
        val normalizedHost = normalizeHost(host)
        JarvisLog.i("XTREAM load start host=${UrlSafety.maskUrl(normalizedHost)}")
        onProgress("XTREAM_STEP", "login")
        authenticate(normalizedHost, username, password)
        onProgress("XTREAM_STEP", "fetch lists")

        val liveCats = call(normalizedHost, username, password, "get_live_categories")
        val vodCats = call(normalizedHost, username, password, "get_vod_categories")
        val seriesCats = call(normalizedHost, username, password, "get_series_categories")
        val liveStreams = call(normalizedHost, username, password, "get_live_streams")
        val vodStreams = call(normalizedHost, username, password, "get_vod_streams")
        val seriesStreams = call(normalizedHost, username, password, "get_series")
        JarvisLog.i(
            "XTREAM lists live=${liveStreams.objects().size} vod=${vodStreams.objects().size} " +
                "series=${seriesStreams.objects().size}"
        )

        val liveMap = categoryMap(liveCats)
        val vodMap = categoryMap(vodCats)
        val seriesMap = categoryMap(seriesCats)
        val userQ = encodeUriComponent(username)
        val passQ = encodeUriComponent(password)

        val liveChannels = liveStreams.objects().mapNotNull { stream ->
            val sid = stream.str("stream_id") ?: return@mapNotNull null
            Channel(
                id = "live-$sid",
                name = stream.str("name")?.ifEmpty { null } ?: "Unknown",
                url = "$normalizedHost/live/$userQ/$passQ/$sid.m3u8",
                logo = stream.str("stream_icon")?.ifEmpty { null },
                group = liveMap[stream.str("category_id")]?.trim()?.ifEmpty { null },
                tvgId = stream.str("epg_channel_id")?.ifEmpty { null },
                kind = ChannelKind.LIVE,
                streamId = sid,
            )
        }
        val vodChannels = vodStreams.objects().mapNotNull { stream ->
            val sid = stream.str("stream_id") ?: return@mapNotNull null
            val ext = encodeUriComponent(stream.str("container_extension")?.ifEmpty { null } ?: "mp4")
            Channel(
                id = "vod-$sid",
                name = stream.str("name")?.ifEmpty { null } ?: "Unknown",
                url = "$normalizedHost/movie/$userQ/$passQ/$sid.$ext",
                logo = stream.str("stream_icon")?.ifEmpty { null },
                group = vodMap[stream.str("category_id")]?.trim()?.ifEmpty { null },
                kind = ChannelKind.VOD,
                streamId = sid,
            )
        }
        val seriesChannels = seriesStreams.objects().mapNotNull { stream ->
            val sid = stream.str("series_id") ?: return@mapNotNull null
            Channel(
                id = "series-$sid",
                name = stream.str("name")?.ifEmpty { null } ?: "Unknown",
                url = "",
                logo = stream.str("cover")?.ifEmpty { null },
                group = seriesMap[stream.str("category_id")]?.trim()?.ifEmpty { null },
                kind = ChannelKind.SERIES,
                seriesId = sid,
            )
        }
        val channels = ChannelOrdering.normalize(liveChannels + vodChannels + seriesChannels)
        val groups = ProviderGroups(
            live = orderedGroupNames(liveChannels, categoryNames(liveCats)),
            vod = orderedGroupNames(vodChannels, categoryNames(vodCats)),
            series = orderedGroupNames(seriesChannels, categoryNames(seriesCats)),
        )

        JarvisLog.i("XTREAM load done channels=${channels.size}")
        onProgress("XTREAM_DONE", "channels=${channels.size}")
        return XtreamLoadResult(channels = channels, warnings = emptyList(), groups = groups)
    }

    override suspend fun loadEpisodes(
        host: String,
        username: String,
        password: String,
        seriesId: String,
    ): List<XtreamEpisode> {
        val normalizedHost = normalizeHost(host)
        val sid = seriesId.trim()
        if (sid.isEmpty()) throw IllegalArgumentException("ID serial invalid")
        val payload = xtreamGet(
            normalizedHost,
            mapOf(
                "username" to username,
                "password" to password,
                "action" to "get_series_info",
                "series_id" to sid,
            ),
        )
        val episodesObj = (payload as? JsonObject)?.get("episodes") as? JsonObject
            ?: return emptyList()
        val userQ = encodeUriComponent(username)
        val passQ = encodeUriComponent(password)
        val collected = mutableListOf<XtreamEpisode>()
        for ((seasonKey, seasonValue) in episodesObj) {
            val seasonFallback = seasonKey.toIntOrNull()?.takeIf { it > 0 } ?: 1
            val array = seasonValue as? JsonArray ?: continue
            for (entry in array) {
                val item = entry as? JsonObject ?: continue
                val id = item.str("id") ?: item.str("stream_id") ?: continue
                val epNum = item.str("episode_num")?.toIntOrNull()
                    ?: item.str("episode")?.toIntOrNull()
                    ?: continue
                if (epNum <= 0) continue
                val season = item.str("season")?.toIntOrNull()?.takeIf { it > 0 } ?: seasonFallback
                val ext = encodeUriComponent(
                    item.str("container_extension")?.ifEmpty { null } ?: "mp4"
                )
                val url = "$normalizedHost/series/$userQ/$passQ/${encodeUriComponent(id)}.$ext"
                val title = item.str("title")?.trim()?.ifEmpty { null }
                collected += XtreamEpisode(
                    seasonNumber = season,
                    episodeNumber = epNum,
                    title = title,
                    url = url,
                )
            }
        }
        val episodes = collected
            .distinctBy { it.seasonNumber to it.episodeNumber }
            .sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }))
        JarvisLog.i("XTREAM loadEpisodes series=$sid count=${episodes.size}")
        return episodes
    }

    private suspend fun authenticate(host: String, username: String, password: String) {
        val info = xtreamGet(host, mapOf("username" to username, "password" to password))
        val userInfo = (info as? JsonObject)?.get("user_info") as? JsonObject
        if (!userInfo?.get("auth").isTruthy()) {
            JarvisLog.w("XTREAM login rejected by server")
            throw IllegalStateException(AppMessages.t("Invalid Xtream credentials (user/password wrong)", "Date Xtream invalide (user/par greșite)"))
        }
        JarvisLog.i("XTREAM login ok")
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
        val action = params["action"] ?: "login"
        val query = params.entries.joinToString("&") { (key, value) ->
            "${encodeUriComponent(key)}=${encodeUriComponent(value)}"
        }
        val url = "$host/player_api.php?$query"
        JarvisLog.i("XTREAM request action=$action host=${UrlSafety.maskUrl(host)}")
        val result = try {
            http.getText(url, headers = mapOf("Accept" to "*/*"))
        } catch (error: InterruptedIOException) {
            JarvisLog.e("XTREAM timeout action=$action", error)
            throw IllegalStateException("Xtream server timeout", error)
        } catch (error: IOException) {
            JarvisLog.e("XTREAM io failure action=$action", error)
            throw IllegalStateException(
                "Xtream server unreachable: ${error.message ?: "network error"}",
                error,
            )
        } catch (error: FetchException) {
            JarvisLog.e("XTREAM fetch limit action=$action", error)
            throw IllegalStateException(
                "Xtream server unreachable: ${error.message ?: "network error"}",
                error,
            )
        }
        if (!result.ok) {
            JarvisLog.w("XTREAM HTTP ${result.status} action=$action")
            throw IllegalStateException("Xtream server HTTP ${result.status}")
        }
        JarvisLog.i("XTREAM HTTP ${result.status} action=$action chars=${result.body.length}")
        return try {
            Json.parseToJsonElement(result.body)
        } catch (error: Exception) {
            JarvisLog.e("XTREAM invalid JSON action=$action", error)
            throw IllegalStateException("Xtream server returned invalid JSON", error)
        }
    }

    private fun normalizeHost(raw: String): String {
        var value = raw.trim().trimEnd('/')
        if (value.isEmpty()) throw IllegalArgumentException(AppMessages.t("Fill in the Xtream host", "Completează hostul Xtream"))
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

    private fun categoryNames(cats: JsonElement?): List<String> =
        cats.objects().mapNotNull { it.str("category_name")?.trim()?.takeIf(String::isNotEmpty) }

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
