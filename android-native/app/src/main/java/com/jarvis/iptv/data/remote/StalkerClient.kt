package com.jarvis.iptv.data.remote

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelOrdering
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.data.model.orderedGroupNames
import com.jarvis.iptv.util.JarvisLog
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.io.InterruptedIOException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class StalkerPortal(
    val root: String,
    val apiUrl: String,
    val referer: String,
    val host: String,
)

data class StalkerLoadResult(
    val portal: String,
    val mac: String,
    val channels: List<Channel>,
    val warnings: List<String>,
    val groups: ProviderGroups = ProviderGroups(),
    val expiresAt: Long? = null,
)

internal fun parseStalkerExpireMs(raw: String?): Long? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    val number = text.toLongOrNull() ?: return null
    if (number <= 0L) return null
    return if (number < 10_000_000_000L) number * 1000L else number
}

data class StalkerCategoryLookup(
    val groupByStreamId: Map<String, String>,
    val groupOrder: List<String> = emptyList(),
)

data class StalkerSeason(
    val number: Int,
    val cmd: String,
    val episodes: List<Int>,
)

class StalkerException(message: String) : Exception(message)

interface StalkerRemote {
    suspend fun load(
        portalRaw: String,
        macRaw: String,
        onProgress: (String, String?) -> Unit = { _, _ -> },
    ): StalkerLoadResult

    suspend fun loadLive(
        portalRaw: String,
        macRaw: String,
        onProgress: (String, String?) -> Unit = { _, _ -> },
    ): StalkerLoadResult = load(portalRaw, macRaw, onProgress)

    suspend fun resolveLink(
        portalRaw: String,
        macRaw: String,
        kind: ChannelKind,
        cmd: String,
        episode: Int? = null,
    ): String

    suspend fun loadSeasons(
        portalRaw: String,
        macRaw: String,
        seriesId: String,
    ): List<StalkerSeason>

    suspend fun resolveArchiveLink(
        portalRaw: String,
        macRaw: String,
        cmd: String,
        startMs: Long,
        endMs: Long,
    ): String = throw StalkerException("Archive is not supported by this portal")

    /**
     * Lightweight lookup for MAC playlists: fetches the portal's live genres and
     * channel genres without loading VOD/series sections.
     */
    suspend fun liveCategories(
        portalRaw: String,
        macRaw: String,
    ): StalkerCategoryLookup? = null

    /**
     * Portal-side search for VOD/series items not present in the capped local cache.
     * Returns an empty list when the remote does not support search.
     */
    suspend fun search(
        portalRaw: String,
        macRaw: String,
        kind: ChannelKind?,
        query: String,
    ): List<Channel> = emptyList()
}

object StalkerUtils {
    private const val INVALID_MAC = "MAC invalid (format AA:BB:CC:DD:EE:FF)"
    private val SCHEME_RE = Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE)

    fun normalizeMac(mac: String): String = try {
        MacUtils.normalize(mac)
    } catch (_: IllegalArgumentException) {
        throw StalkerException(INVALID_MAC)
    }

    fun detectMacFromUrl(url: String): String? = MacUtils.detectFromUrl(url)

    fun normalizePortal(raw: String): StalkerPortal {
        val value = raw.trim()
        if (value.isEmpty()) throw StalkerException("Portal URL is empty")
        if (value.length > 2048) throw StalkerException("Portal URL is too long")
        val withScheme = if (SCHEME_RE.containsMatchIn(value)) value else "http://$value"
        val parsed = withScheme.trimEnd('/').toHttpUrlOrNull()
            ?: throw StalkerException("Invalid portal URL")
        if (parsed.scheme != "http" && parsed.scheme != "https") {
            throw StalkerException("Invalid portal URL")
        }
        var path = parsed.encodedPath.trimEnd('/')
        if (path.endsWith("/portal.php", ignoreCase = true)) path = path.dropLast("/portal.php".length)
        if (path.endsWith("/server/load.php", ignoreCase = true)) path = path.dropLast("/server/load.php".length)
        if (path.endsWith("/c", ignoreCase = true)) path = path.dropLast(2)
        val playIndex = path.lastIndexOf("/play/", ignoreCase = true)
        if (playIndex >= 0 && path.endsWith(".php", ignoreCase = true) &&
            path.lastIndexOf('/') == playIndex + "/play/".length - 1
        ) {
            path = path.substring(0, playIndex)
        }
        val defaultPort = if (parsed.scheme == "https") 443 else 80
        val authority = if (parsed.port == defaultPort) parsed.host else "${parsed.host}:${parsed.port}"
        val root = "${parsed.scheme}://$authority$path".trimEnd('/')
        return StalkerPortal(
            root = root,
            apiUrl = "$root/server/load.php",
            referer = "$root/c/",
            host = parsed.host,
        )
    }

    fun deviceIds(mac: String): Triple<String, String, String> {
        val sn = md5Hex(mac).uppercase().take(13)
        val deviceId = sha256Hex(mac).uppercase()
        val deviceId2 = sha256Hex(mac + sn).uppercase()
        return Triple(sn, deviceId, deviceId2)
    }

    private fun md5Hex(input: String): String =
        digestHex("MD5", input)

    private fun sha256Hex(input: String): String =
        digestHex("SHA-256", input)

    private fun digestHex(algorithm: String, input: String): String {
        val bytes = MessageDigest.getInstance(algorithm).digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { byte ->
            (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
        }
    }
}

class StalkerClient(private val http: HttpFetcher) : StalkerRemote {
    private data class CachedToken(val token: String, val expiresAt: Long)

    private val tokenCache = mutableMapOf<String, CachedToken>()

    override suspend fun load(
        portalRaw: String,
        macRaw: String,
        onProgress: (String, String?) -> Unit,
    ): StalkerLoadResult {
        val mac = StalkerUtils.normalizeMac(macRaw)
        val portal = StalkerUtils.normalizePortal(portalRaw)
        JarvisLog.i(
            "STALKER load start portal=${UrlSafety.maskUrl(portal.root)} mac=${UrlSafety.maskMac(mac)}"
        )
        onProgress("STALKER_STEP", "handshake")
        val token = getToken(portal, mac, force = true)
        onProgress("STALKER_STEP", "profile")
        val profile = getProfile(portal, mac, token)
        val expiresAt = parseStalkerExpireMs(profile["expire"].text())
        JarvisLog.i("STALKER handshake+profile ok")

        val warnings = mutableListOf<String>()
        val channels = mutableListOf<Channel>()
        val liveChannels = mutableListOf<Channel>()
        val vodChannels = mutableListOf<Channel>()
        val seriesChannels = mutableListOf<Channel>()
        var liveGenreOrder: List<String> = emptyList()
        var vodGenreOrder: List<String> = emptyList()
        var seriesGenreOrder: List<String> = emptyList()
        val seen = mutableMapOf<String, Int>()

        try {
            onProgress("STALKER_STEP", "live")
            val liveGenres = categories(portal, mac, token, "itv", "get_genres")
            liveGenreOrder = liveGenres.values.toList()
            for (item in liveItems(portal, mac, token)) {
                mapItem(portal, item, ChannelKind.LIVE, liveGenres, seen)?.let {
                    liveChannels += it
                    channels += it
                }
            }
        } catch (error: StalkerException) {
            JarvisLog.w("STALKER live section failed: ${error.message}")
            warnings += "live: ${error.message}"
        }
        JarvisLog.i("STALKER live done totalChannels=${channels.size}")

        try {
            onProgress("STALKER_STEP", "vod")
            val vodGenres = categories(portal, mac, token, "vod", "get_categories")
            vodGenreOrder = vodGenres.values.toList()
            for (item in pagedList(portal, mac, token, "vod", "get_ordered_list")) {
                mapItem(portal, item, ChannelKind.VOD, vodGenres, seen)?.let {
                    vodChannels += it
                    channels += it
                }
            }
        } catch (error: StalkerException) {
            JarvisLog.w("STALKER vod section failed: ${error.message}")
            warnings += "vod: ${error.message}"
        }
        JarvisLog.i("STALKER vod done totalChannels=${channels.size}")

        try {
            onProgress("STALKER_STEP", "series")
            val seriesGenres = categories(portal, mac, token, "series", "get_categories")
            seriesGenreOrder = seriesGenres.values.toList()
            for (item in pagedList(portal, mac, token, "series", "get_ordered_list")) {
                mapItem(portal, item, ChannelKind.SERIES, seriesGenres, seen)?.let {
                    seriesChannels += it
                    channels += it
                }
            }
        } catch (error: StalkerException) {
            JarvisLog.w("STALKER series section failed: ${error.message}")
            warnings += "series: ${error.message}"
        }
        JarvisLog.i("STALKER series done totalChannels=${channels.size} warnings=${warnings.size}")

        val orderedChannels = ChannelOrdering.normalize(channels)
        val groups = ProviderGroups(
            live = orderedGroupNames(liveChannels, liveGenreOrder),
            vod = orderedGroupNames(vodChannels, vodGenreOrder),
            series = orderedGroupNames(seriesChannels, seriesGenreOrder),
        )
        onProgress("STALKER_DONE", "channels=${orderedChannels.size}")
        return StalkerLoadResult(
            portal = portal.root,
            mac = mac,
            channels = orderedChannels,
            warnings = warnings,
            groups = groups,
            expiresAt = expiresAt,
        )
    }

    override suspend fun loadLive(
        portalRaw: String,
        macRaw: String,
        onProgress: (String, String?) -> Unit,
    ): StalkerLoadResult {
        val mac = StalkerUtils.normalizeMac(macRaw)
        val portal = StalkerUtils.normalizePortal(portalRaw)
        JarvisLog.i(
            "STALKER loadLive start portal=${UrlSafety.maskUrl(portal.root)} mac=${UrlSafety.maskMac(mac)}"
        )
        onProgress("STALKER_STEP", "handshake")
        val token = getToken(portal, mac, force = true)
        onProgress("STALKER_STEP", "profile")
        val profile = getProfile(portal, mac, token)
        val expiresAt = parseStalkerExpireMs(profile["expire"].text())
        val warnings = mutableListOf<String>()
        val channels = mutableListOf<Channel>()
        var genreOrder: List<String> = emptyList()
        val seen = mutableMapOf<String, Int>()
        try {
            onProgress("STALKER_STEP", "live")
            val genres = categories(portal, mac, token, "itv", "get_genres")
            genreOrder = genres.values.toList()
            for (item in liveItems(portal, mac, token)) {
                mapItem(portal, item, ChannelKind.LIVE, genres, seen)?.let { channels += it }
            }
        } catch (error: StalkerException) {
            JarvisLog.w("STALKER live section failed: ${error.message}")
            warnings += "live: ${error.message}"
        }
        val groups = ProviderGroups(live = orderedGroupNames(channels, genreOrder))
        JarvisLog.i("STALKER loadLive done channels=${channels.size} warnings=${warnings.size}")
        onProgress("STALKER_DONE", "channels=${channels.size}")
        return StalkerLoadResult(
            portal = portal.root,
            mac = mac,
            channels = channels,
            warnings = warnings,
            groups = groups,
            expiresAt = expiresAt,
        )
    }

    override suspend fun liveCategories(
        portalRaw: String,
        macRaw: String,
    ): StalkerCategoryLookup? {
        val mac = StalkerUtils.normalizeMac(macRaw)
        val portal = StalkerUtils.normalizePortal(portalRaw)
        val token = getToken(portal, mac)
        getProfile(portal, mac, token)
        val genres = categories(portal, mac, token, "itv", "get_genres")
        val items = liveItems(portal, mac, token)
        if (items.isEmpty()) return null
        val order = LinkedHashSet<String>()
        for ((id, title) in genres) {
            if (id == "*" || title.isBlank()) continue
            order += title
        }
        val groups = LinkedHashMap<String, String>()
        for (item in items) {
            val genreKey = item["tv_genre_id"].truthyString()
                ?: item["category_id"].truthyString()
                ?: item["genre_id"].truthyString()
                ?: continue
            val group = genres[genreKey]?.takeIf { it.isNotBlank() } ?: continue
            val ids = listOf(item["id"], item["stream_id"])
            for (element in ids) {
                val id = element.truthyString()?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                groups.putIfAbsent(id, group)
                val dot = id.lastIndexOf('.')
                if (dot > 0 && dot < id.length - 1) {
                    val ext = id.substring(dot + 1)
                    if (ext.length in 2..5 && ext.all { it.isLetterOrDigit() }) {
                        groups.putIfAbsent(id.substring(0, dot), group)
                    }
                }
            }
        }
        if (groups.isEmpty()) return null
        JarvisLog.i("STALKER liveCategories mapped=${groups.size} order=${order.size}")
        return StalkerCategoryLookup(groups, order.toList())
    }

    override suspend fun search(
        portalRaw: String,
        macRaw: String,
        kind: ChannelKind?,
        query: String,
    ): List<Channel> {
        val cleanedQuery = query.trim()
        if (cleanedQuery.isEmpty() || cleanedQuery.length > 100 || kind == ChannelKind.LIVE) {
            return emptyList()
        }
        val mac = StalkerUtils.normalizeMac(macRaw)
        val portal = StalkerUtils.normalizePortal(portalRaw)
        val sections = when (kind) {
            ChannelKind.VOD -> listOf("vod")
            ChannelKind.SERIES -> listOf("series")
            null -> listOf("vod", "series")
            ChannelKind.LIVE -> return emptyList()
        }
        val token = getToken(portal, mac)
        val seen = mutableMapOf<String, Int>()
        val results = mutableListOf<Channel>()
        for (stype in sections) {
            val channelKind = if (stype == "vod") ChannelKind.VOD else ChannelKind.SERIES
            val genres = try {
                categories(portal, mac, token, stype, "get_categories")
            } catch (_: StalkerException) {
                emptyMap()
            }
            val items = pagedList(
                portal = portal,
                mac = mac,
                token = token,
                stype = stype,
                action = "get_ordered_list",
                extra = mapOf("search" to cleanedQuery),
                maxPages = MAX_SEARCH_PAGES,
            )
            for (item in items) {
                mapItem(portal, item, channelKind, genres, seen)?.let { results += it }
            }
        }
        JarvisLog.i(
            "STALKER search done kind=${kind?.name ?: "all"} results=${results.size} " +
                "portal=${UrlSafety.maskUrl(portal.root)}",
        )
        return results
    }

    override suspend fun resolveLink(
        portalRaw: String,
        macRaw: String,
        kind: ChannelKind,
        cmd: String,
        episode: Int?,
    ): String = resolveLinkForKind(portalRaw, macRaw, kindKey(kind), cmd, episode)

    suspend fun resolveLink(
        portalRaw: String,
        macRaw: String,
        kind: String,
        cmd: String,
        episode: Int? = null,
    ): String = resolveLinkForKind(portalRaw, macRaw, kind, cmd, episode)

    override suspend fun loadSeasons(
        portalRaw: String,
        macRaw: String,
        seriesId: String,
    ): List<StalkerSeason> {
        val mac = StalkerUtils.normalizeMac(macRaw)
        val portal = StalkerUtils.normalizePortal(portalRaw)
        val sid = seriesId.trim()
        if (sid.isEmpty() || sid.length > 128) {
            throw StalkerException("Invalid series id")
        }
        JarvisLog.i(
            "STALKER loadSeasons start portal=${UrlSafety.maskUrl(portal.root)} series=$sid"
        )
        var lastError: StalkerException? = null
        for (attempt in 0..1) {
            try {
                val token = getToken(portal, mac, force = attempt == 1)
                val items = pagedList(
                    portal,
                    mac,
                    token,
                    "series",
                    "get_ordered_list",
                    extra = mapOf(
                        "movie_id" to sid,
                        "season_id" to "0",
                        "episode_id" to "0",
                    ),
                )
                val seasons = items.mapIndexedNotNull { index, item -> mapSeason(item, index) }
                JarvisLog.i(
                    "STALKER loadSeasons done series=$sid seasons=${seasons.size} " +
                        "episodes=${seasons.sumOf { it.episodes.size }}"
                )
                return seasons
            } catch (error: StalkerException) {
                lastError = error
                if (attempt == 0) {
                    JarvisLog.w("STALKER loadSeasons retry with fresh token series=$sid")
                }
            }
        }
        throw lastError ?: StalkerException("Could not load seasons")
    }

    override suspend fun resolveArchiveLink(
        portalRaw: String,
        macRaw: String,
        cmd: String,
        startMs: Long,
        endMs: Long,
    ): String {
        val mac = StalkerUtils.normalizeMac(macRaw)
        val portal = StalkerUtils.normalizePortal(portalRaw)
        if (cmd.isBlank() || cmd.length > 4096) {
            throw StalkerException("Invalid channel command")
        }
        if (endMs <= startMs) {
            throw StalkerException("Invalid archive interval")
        }
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
        val start = formatter.format(Date(startMs))
        val end = formatter.format(Date(endMs))
        JarvisLog.i(
            "STALKER resolveArchive start=$start end=$end portal=${UrlSafety.maskUrl(portal.root)}"
        )
        var lastError: StalkerException? = null
        for (attempt in 0..1) {
            val payload = try {
                val token = getToken(portal, mac, force = attempt == 1)
                portalCall(
                    portal,
                    mac,
                    token,
                    linkedMapOf(
                        "type" to "itv",
                        "action" to "create_link",
                        "cmd" to cmd.trim(),
                        "series" to "",
                        "forced_storage" to "archive",
                        "disable_ad" to "0",
                        "download" to "0",
                        "force_ch_link_check" to "0",
                        "start" to start,
                        "end" to end,
                    ),
                )
            } catch (error: StalkerException) {
                lastError = error
                continue
            }
            val link: String? = when (payload) {
                is JsonObject -> payload["cmd"].truthyString()
                    ?: payload["url"].truthyString()
                    ?: payload["link"].truthyString()

                is JsonPrimitive -> if (payload.isString) payload.content.ifEmpty { null } else null
                else -> null
            }
            if (link == null) {
                lastError = StalkerException("Portal did not return a playable archive link")
                continue
            }
            val linkStr = link.trim().replace(LINK_PREFIX_RE, "").trim()
            if (!HTTP_URL_RE.containsMatchIn(linkStr)) {
                throw StalkerException("Portal returned an archive link with an unsupported scheme")
            }
            JarvisLog.i("STALKER resolveArchive ok url=${UrlSafety.maskUrl(linkStr)}")
            return linkStr
        }
        throw lastError ?: StalkerException("Could not resolve the archive link")
    }

    private fun mapSeason(item: JsonObject, index: Int): StalkerSeason? {
        val cmd = item["cmd"].truthyString() ?: return null
        val number = item["season_num"].text()?.toIntOrNull()
            ?: item["season_number"].text()?.toIntOrNull()
            ?: item["id"].text()?.substringAfterLast(':')?.toIntOrNull()
            ?: SEASON_NUM_RE.find(item["name"].text().orEmpty())
                ?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: (index + 1)
        val episodes = episodeNumbers(item["series"])
        if (episodes.isEmpty()) return null
        return StalkerSeason(number = number, cmd = cmd, episodes = episodes)
    }

    private fun episodeNumbers(element: JsonElement?): List<Int> {
        val array = element as? JsonArray ?: return emptyList()
        return array.mapNotNull { entry ->
            when (entry) {
                is JsonPrimitive -> entry.content.toIntOrNull()
                is JsonObject -> entry["series_number"].text()?.toIntOrNull()
                    ?: entry["episode_num"].text()?.toIntOrNull()
                    ?: entry["number"].text()?.toIntOrNull()
                    ?: entry["episode"].text()?.toIntOrNull()
                else -> null
            }
        }.filter { it > 0 }.distinct().sorted()
    }

    private suspend fun resolveLinkForKind(
        portalRaw: String,
        macRaw: String,
        kind: String,
        cmd: String,
        episode: Int?,
    ): String {
        val mac = StalkerUtils.normalizeMac(macRaw)
        val portal = StalkerUtils.normalizePortal(portalRaw)
        JarvisLog.i(
            "STALKER resolveLink start kind=$kind episode=${episode ?: 0} " +
                "portal=${UrlSafety.maskUrl(portal.root)}"
        )
        if (episode != null && episode <= 0) {
            throw StalkerException("Invalid episode number")
        }
        val stype = when {
            kind == "series" && episode != null -> "vod"
            kind == "live" -> "itv"
            kind == "vod" -> "vod"
            kind == "series" -> "series"
            else -> {
                JarvisLog.w("STALKER resolveLink invalid kind=$kind")
                throw StalkerException("Invalid channel kind")
            }
        }
        if (cmd.isBlank() || cmd.length > 4096) {
            throw StalkerException("Invalid channel command")
        }
        var lastError: StalkerException? = null
        for (attempt in 0..2) {
            if (attempt > 0) {
                val backoffMs = if (attempt == 1) 500L else 1500L
                JarvisLog.w(
                    "STALKER resolveLink retry attempt=$attempt in ${backoffMs}ms " +
                        "lastError=${lastError?.message}"
                )
                delay(backoffMs)
            }
            val payload = try {
                val token = getToken(portal, mac, force = attempt > 0)
                portalCall(
                    portal,
                    mac,
                    token,
                    mapOf(
                        "type" to stype,
                        "action" to "create_link",
                        "cmd" to cmd.trim(),
                        "series" to (episode?.toString() ?: ""),
                        "forced_storage" to "",
                        "disable_ad" to "0",
                        "download" to "0",
                        "force_ch_link_check" to "0",
                    ),
                )
            } catch (error: StalkerException) {
                lastError = error
                continue
            }
            val link: String? = when (payload) {
                is JsonObject -> payload["cmd"].truthyString()
                    ?: payload["url"].truthyString()
                    ?: payload["link"].truthyString()
                is JsonPrimitive -> if (payload.isString) payload.content.ifEmpty { null } else null
                else -> null
            }
            if (link == null) {
                lastError = StalkerException("Portal did not return a playable link")
                continue
            }
            val linkStr = link.trim().replace(LINK_PREFIX_RE, "").trim()
            if (!HTTP_URL_RE.containsMatchIn(linkStr)) {
                JarvisLog.w("STALKER resolveLink unsupported scheme kind=$kind")
                throw StalkerException("Portal returned a link with an unsupported scheme")
            }
            JarvisLog.i("STALKER resolveLink ok kind=$kind url=${UrlSafety.maskUrl(linkStr)}")
            return linkStr
        }
        JarvisLog.w("STALKER resolveLink failed kind=$kind lastError=${lastError?.message}")
        throw lastError ?: StalkerException("Could not resolve the stream link")
    }

    private suspend fun portalCall(
        portal: StalkerPortal,
        mac: String,
        token: String?,
        params: Map<String, String>,
    ): JsonElement {
        val query = buildString {
            append("JsHttpRequest=").append(encodeUriComponent("1-xml"))
            for ((key, value) in params) {
                append('&')
                append(encodeUriComponent(key))
                append('=')
                append(encodeUriComponent(value))
            }
        }
        val url = "${portal.apiUrl}?$query"
        val action = params["action"] ?: "call"
        JarvisLog.d("STALKER portal call action=$action")
        val result = try {
            http.getText(url, headers = magHeaders(portal, mac, token), maxBytes = STALKER_MAX_BYTES)
        } catch (_: InterruptedIOException) {
            JarvisLog.w("STALKER portal action=$action timeout")
            throw StalkerException("Portal request timed out")
        } catch (error: IOException) {
            JarvisLog.e("STALKER portal action=$action io failure", error)
            throw StalkerException("Portal request failed: ${error.message ?: "network error"}")
        } catch (error: FetchException) {
            JarvisLog.e("STALKER portal action=$action fetch failure", error)
            throw StalkerException("Portal request failed: ${error.message ?: "network error"}")
        }
        if (!result.ok) {
            JarvisLog.w("STALKER portal action=$action HTTP ${result.status}")
            throw StalkerException("Portal request failed: HTTP ${result.status}")
        }
        val body = result.body.trim()
        JarvisLog.d("STALKER portal action=$action HTTP ${result.status} chars=${body.length}")
        if (body.isEmpty()) {
            JarvisLog.w("STALKER portal action=$action empty response")
            throw StalkerException("Portal returned an empty response")
        }
        val payload = try {
            Json.parseToJsonElement(body)
        } catch (_: Exception) {
            JarvisLog.e("STALKER portal action=$action non-JSON response")
            throw StalkerException("Portal returned a non-JSON response")
        }
        return if (payload is JsonObject && payload.containsKey("js")) {
            payload["js"] ?: JsonNull
        } else {
            payload
        }
    }

    private fun magHeaders(portal: StalkerPortal, mac: String, token: String?): Map<String, String> {
        val headers = linkedMapOf(
            "User-Agent" to STALKER_UA,
            "Referer" to portal.referer,
            "Accept" to "*/*",
            "X-User-Agent" to "Model: MAG250; Link: WiFi",
            "Cookie" to "mac=$mac; stb_lang=en; timezone=Europe/Bucharest",
        )
        if (token != null) headers["Authorization"] = "Bearer $token"
        return headers
    }

    private suspend fun handshake(portal: StalkerPortal, mac: String): String {
        val payload = portalCall(
            portal,
            mac,
            null,
            mapOf(
                "type" to "stb",
                "action" to "handshake",
                "token" to "",
                "prehash" to "0",
            ),
        )
        val token = (payload as? JsonObject)?.get("token").truthyString()
        if (token == null) {
            JarvisLog.w("STALKER handshake did not return token portal=${UrlSafety.maskUrl(portal.root)}")
            throw StalkerException("Portal did not return an auth token (is this a Stalker/MAG portal?)")
        }
        JarvisLog.i("STALKER handshake ok tokenChars=${token.length}")
        return token
    }

    private suspend fun getProfile(portal: StalkerPortal, mac: String, token: String): JsonObject {
        val (sn, deviceId, deviceId2) = StalkerUtils.deviceIds(mac)
        val payload = portalCall(
            portal,
            mac,
            token,
            linkedMapOf(
                "type" to "stb",
                "action" to "get_profile",
                "hd" to "1",
                "ver" to STB_VER,
                "num_banks" to "2",
                "sn" to sn,
                "stb_type" to "MAG250",
                "client_type" to "STB",
                "image_version" to "218",
                "video_out" to "hdmi",
                "device_id" to deviceId,
                "device_id2" to deviceId2,
                "signature" to "",
                "auth_second_step" to "1",
                "hw_version" to "1.7-BD-00",
                "not_valid_token" to "0",
            ),
        )
        val profile = payload as? JsonObject
        if (profile == null || profile.isEmpty()) {
            JarvisLog.w("STALKER profile rejected empty portal=${UrlSafety.maskUrl(portal.root)}")
            throw StalkerException("Portal rejected the MAC address or returned an empty profile")
        }
        if (profile["blocked"].text() == "1") {
            JarvisLog.w("STALKER profile blocked portal=${UrlSafety.maskUrl(portal.root)}")
            throw StalkerException("This MAC address is blocked on the portal")
        }
        val hasIdentity = listOf("id", "mac", "status", "expire").any { profile[it].isTruthy() }
        if (!hasIdentity) {
            JarvisLog.w("STALKER profile has no identity portal=${UrlSafety.maskUrl(portal.root)}")
            throw StalkerException("Portal rejected the MAC address (empty profile identity)")
        }
        JarvisLog.i(
            "STALKER profile ok status=${profile["status"].text().orEmpty()} " +
                "expire=${profile["expire"].isTruthy()}"
        )
        return profile
    }

    private suspend fun getToken(portal: StalkerPortal, mac: String, force: Boolean = false): String {
        val key = "${portal.apiUrl}|$mac"
        if (!force) {
            val cached = synchronized(tokenCache) { tokenCache[key] }
            if (cached != null && System.currentTimeMillis() < cached.expiresAt) {
                JarvisLog.d("STALKER token cache hit portal=${UrlSafety.maskUrl(portal.root)}")
                return cached.token
            }
        }
        JarvisLog.i("STALKER token fetch force=$force portal=${UrlSafety.maskUrl(portal.root)}")
        val token = handshake(portal, mac)
        synchronized(tokenCache) {
            tokenCache[key] = CachedToken(token, System.currentTimeMillis() + TOKEN_TTL_MS)
        }
        return token
    }

    private fun extractItems(payload: JsonElement?): Pair<List<JsonObject>, JsonObject?> {
        if (payload is JsonArray) {
            return payload.filterIsInstance<JsonObject>() to null
        }
        if (payload is JsonObject) {
            for (key in ITEM_KEYS) {
                val value = payload[key]
                if (value is JsonArray) {
                    return value.filterIsInstance<JsonObject>() to payload
                }
                if (value is JsonObject) {
                    val nested = extractItems(value)
                    if (nested.first.isNotEmpty()) return nested.first to (nested.second ?: payload)
                }
            }
            return emptyList<JsonObject>() to payload
        }
        return emptyList<JsonObject>() to null
    }

    private suspend fun categories(
        portal: StalkerPortal,
        mac: String,
        token: String,
        stype: String,
        action: String,
    ): Map<String, String> {
        val payload = portalCall(portal, mac, token, mapOf("type" to stype, "action" to action))
        val result = linkedMapOf<String, String>()
        val items = extractItems(payload).first
        if (items.isEmpty() && payload is JsonObject) {
            // Map-shaped responses keyed by category id, e.g. {"1":{"title":"News"}}
            for ((key, value) in payload) {
                if (value !is JsonObject || !value.containsKey("title")) continue
                val innerId = value["id"]?.takeIf { it !is JsonNull }?.text()?.takeIf { it.isNotEmpty() }
                result[innerId ?: key] =
                    value["title"].truthyString() ?: value["name"].truthyString() ?: ""
            }
            return result
        }
        for (item in items) {
            val id = item["id"]
            if (id != null && id !is JsonNull) {
                val key = id.text() ?: continue
                result[key] = item["title"].truthyString() ?: item["name"].truthyString() ?: ""
            }
        }
        return result
    }

    private suspend fun pagedList(
        portal: StalkerPortal,
        mac: String,
        token: String,
        stype: String,
        action: String,
        extra: Map<String, String> = emptyMap(),
        maxPages: Int = MAX_PAGES,
    ): List<JsonObject> {
        val collected = mutableListOf<JsonObject>()
        var page = 1
        while (page <= maxPages) {
            val params = linkedMapOf(
                "type" to stype,
                "action" to action,
                "category" to "*",
                "p" to page.toString(),
                "sortby" to "added",
                "fav" to "0",
            )
            params.putAll(extra)
            val payload = portalCall(portal, mac, token, params)
            val (items, meta) = extractItems(payload)
            if (items.isEmpty()) break
            collected += items
            val total = asInt(meta?.get("total_items"))
            val perPage = asInt(meta?.get("max_page_items"))
            if (total > 0 && collected.size >= total) break
            if (perPage > 0 && items.size < perPage) break
            if (total <= 0) break
            page += 1
        }
        return collected
    }

    private suspend fun liveItems(
        portal: StalkerPortal,
        mac: String,
        token: String,
    ): List<JsonObject> {
        val payload = portalCall(
            portal,
            mac,
            token,
            mapOf("type" to "itv", "action" to "get_all_channels"),
        )
        val (items, meta) = extractItems(payload)
        val total = asInt(meta?.get("total_items"))
        if (items.isEmpty() || (total > 0 && total > items.size)) {
            return pagedList(portal, mac, token, "itv", "get_ordered_list")
        }
        return items
    }

    private fun mapItem(
        portal: StalkerPortal,
        item: JsonObject,
        kind: ChannelKind,
        genres: Map<String, String>,
        seen: MutableMap<String, Int>,
    ): Channel? {
        val kindKey = kindKey(kind)
        val rawId = when {
            item.hasNonNull("id") -> item["id"].text()
            kind == ChannelKind.SERIES && item.hasNonNull("series_id") -> item["series_id"].text()
            kind != ChannelKind.SERIES && item.hasNonNull("stream_id") -> item["stream_id"].text()
            else -> item["cmd"].truthyString() ?: item["name"].truthyString()
        }
        if (rawId == null) return null
        var baseId = "stalker-$kindKey-$rawId"
        baseId = WHITESPACE_RE.replace(baseId, "-").take(160)
        val count = seen[baseId] ?: 0
        seen[baseId] = count + 1
        val channelId = if (count == 0) baseId else "$baseId-$count"

        val name = item["name"].truthyString()
            ?: item["title"].truthyString()
            ?: item["o_name"].truthyString()
            ?: "Unknown"
        val genreKey = item["tv_genre_id"].truthyString()
            ?: item["category_id"].truthyString()
            ?: item["genre_id"].truthyString()
            ?: ""
        val rawLogo = item["logo"].truthyString()
            ?: item["screenshot_uri"].truthyString()
            ?: item["cover"].truthyString()
            ?: item["tv_icon"].truthyString()
        val logo = rawLogo?.let { value ->
            when {
                value.startsWith("/") -> portal.root + value
                !HTTP_URL_RE.containsMatchIn(value) -> "${portal.root}/$value"
                else -> value
            }
        }
        val tvgId = item["xmltv_id"].truthyString() ?: item["epg_channel_id"].truthyString()
        val cmd = if (kind != ChannelKind.SERIES) item["cmd"].truthyString() else null
        val seriesId = if (kind == ChannelKind.SERIES) {
            item["series_id"].truthyString() ?: rawId
        } else {
            null
        }
        val archiveFlag = item["tv_archive"].isTruthy() || item["has_archive"].isTruthy()
        val archiveDays = if (kind == ChannelKind.LIVE && archiveFlag) {
            listOf("tv_archive_duration", "archive_duration", "archive_days")
                .firstNotNullOfOrNull { key -> asInt(item[key]).takeIf { it > 0 } }
                ?: 1
        } else {
            0
        }
        return Channel(
            id = channelId,
            name = name,
            url = "",
            logo = logo,
            group = genres[genreKey]?.takeIf { it.isNotEmpty() },
            tvgId = tvgId,
            kind = kind,
            year = itemYear(item),
            seriesId = seriesId,
            cmd = cmd,
            stalker = true,
            archiveDays = archiveDays,
        )
    }

    private fun itemYear(item: JsonObject): Int? {
        val raw = listOf("year", "release_year", "releaseYear", "year_start")
            .firstNotNullOfOrNull { key ->
                item[key].text()?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            } ?: return null
        return YEAR_IN_TEXT.find(raw)?.value?.toIntOrNull()
    }

    private fun kindKey(kind: ChannelKind): String = when (kind) {
        ChannelKind.LIVE -> "live"
        ChannelKind.VOD -> "vod"
        ChannelKind.SERIES -> "series"
    }

    private fun asInt(element: JsonElement?): Int {
        val raw = element.text()?.trim() ?: return -1
        return raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt() ?: -1
    }

    private fun JsonObject.hasNonNull(key: String): Boolean {
        val value = this[key]
        return value != null && value !is JsonNull
    }

    companion object {
        private const val TOKEN_TTL_MS = 10 * 60 * 1000L
        private const val MAX_PAGES = 50
        private const val MAX_SEARCH_PAGES = 3
        private const val STALKER_MAX_BYTES = 32 * 1024 * 1024
        private val ITEM_KEYS = listOf("data", "results", "channels", "items")
        private val WHITESPACE_RE = Regex("\\s+")
        private val SEASON_NUM_RE = Regex("(\\d+)")
        private val YEAR_IN_TEXT = Regex("""(?<!\d)((?:19|20)\d{2})(?!\d)""")
        private val LINK_PREFIX_RE = Regex("^(?:ffmpeg|ffrt\\d*|ffmpegv\\d*|auto)\\s+", RegexOption.IGNORE_CASE)
        private val HTTP_URL_RE = Regex("^https?://", RegexOption.IGNORE_CASE)
        private const val STB_VER =
            "ImageDescription: 0.2.18-r23-250; ImageDate: Fri Aug 31 10:56:56 EEST 2018; " +
                "Portal version: 5.6.1; API Version: JS API version: 343; " +
                "STB API version: 146; Player Engine version: 0x58c"
    }
}

private fun JsonElement?.text(): String? {
    if (this == null || this is JsonNull) return null
    return (this as? JsonPrimitive)?.content
}

private fun JsonElement?.isTruthy(): Boolean {
    if (this == null || this is JsonNull) return false
    if (this is JsonObject || this is JsonArray) return true
    val primitive = this as? JsonPrimitive ?: return false
    val content = primitive.content.trim()
    if (content.isEmpty()) return false
    if (content.equals("false", ignoreCase = true)) return false
    val number = content.toDoubleOrNull()
    return if (number != null) number != 0.0 else true
}

private fun JsonElement?.truthyString(): String? {
    if (!isTruthy()) return null
    return text()?.takeIf { it.isNotEmpty() }
}
