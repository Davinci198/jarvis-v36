package com.jarvis.iptv.data.epg

import com.jarvis.iptv.data.remote.STALKER_UA
import com.jarvis.iptv.data.remote.StalkerPortal
import com.jarvis.iptv.data.remote.StalkerUtils
import com.jarvis.iptv.data.remote.UrlSafety
import com.jarvis.iptv.data.remote.encodeUriComponent
import com.jarvis.iptv.data.remote.magHeadersFor
import com.jarvis.iptv.util.JarvisLog
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromStream
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

interface EpgRemote {
    suspend fun fetchPlaylistEpgUrls(playlistUrl: String, mac: String?): List<String>

    suspend fun fetchXmltv(
        url: String,
        headers: Map<String, String>,
        wantedTvgIds: Set<String>,
        nowMs: Long,
        windowMs: Long = XmltvParser.DEFAULT_WINDOW_MS,
        maxPerChannel: Int = XmltvParser.DEFAULT_MAX_PER_CHANNEL,
        wantedChannelNames: Set<String> = emptySet(),
    ): Map<String, List<EpgProgram>>

    suspend fun fetchStalkerShortEpg(
        portal: String,
        mac: String,
        channelId: String,
        nowMs: Long,
    ): List<EpgProgram>

    /**
     * Fetches the portal-wide Stalker EPG (keyed by raw portal channel id).
     * Returns null when the implementation/portal does not support the bulk endpoint,
     * so callers can transparently fall back to per-channel short EPG.
     */
    suspend fun fetchStalkerBulkEpg(
        portal: String,
        mac: String,
        nowMs: Long,
        periodHours: Int = 72,
    ): Map<String, List<EpgProgram>>? = null
}

class EpgClient(
    private val client: OkHttpClient = defaultClient(),
    private val userAgentProvider: () -> String? = { null },
) : EpgRemote {
    private val authMutex = Mutex()
    private var cachedAuthKey: String? = null
    private var cachedToken: String? = null
    private var cachedExpiryMs: Long = 0L

    override suspend fun fetchPlaylistEpgUrls(playlistUrl: String, mac: String?): List<String> =
        withContext(Dispatchers.IO) {
            val headers = if (!mac.isNullOrBlank()) magHeadersFor(playlistUrl, mac) else emptyMap()
            val response = execute(playlistUrl, headers)
            response.use { resp ->
                if (!resp.isSuccessful) {
                    JarvisLog.w("EPG playlist header HTTP ${resp.code} url=${UrlSafety.maskUrl(playlistUrl)}")
                    emptyList()
                } else {
                    val body = resp.body
                    if (body == null) {
                        emptyList()
                    } else {
                        val source = body.source()
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(8 * 1024)
                        var total = 0
                        while (total < HEADER_MAX_BYTES) {
                            val toRead = minOf(buffer.size, HEADER_MAX_BYTES - total)
                            val read = source.read(buffer, 0, toRead)
                            if (read == -1) break
                            out.write(buffer, 0, read)
                            total += read
                        }
                        val content = out.toString(Charsets.UTF_8.name())
                        val urls = M3uEpgHeader.parse(content)
                        JarvisLog.i("EPG playlist header urls=${urls.size}")
                        urls
                    }
                }
            }
        }

    override suspend fun fetchXmltv(
        url: String,
        headers: Map<String, String>,
        wantedTvgIds: Set<String>,
        nowMs: Long,
        windowMs: Long,
        maxPerChannel: Int,
        wantedChannelNames: Set<String>,
    ): Map<String, List<EpgProgram>> = withContext(Dispatchers.IO) {
        JarvisLog.i(
            "EPG xmltv fetch url=${UrlSafety.maskUrl(url)} wanted=${wantedTvgIds.size} " +
                "names=${wantedChannelNames.size}",
        )
        val response = execute(url, headers)
        response.use { resp ->
            if (!resp.isSuccessful) throw IOException("EPG HTTP ${resp.code}")
            val body = resp.body ?: throw IOException("EPG response empty")
            val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
            val buffered = BufferedInputStream(body.byteStream())
            buffered.mark(4)
            val first = buffered.read()
            val second = buffered.read()
            buffered.reset()
            val xmlStream: InputStream = if (first == 0x1f && second == 0x8b) {
                GZIPInputStream(buffered)
            } else {
                buffered
            }
            val limited = LimitedInputStream(xmlStream, MAX_XMLTV_BYTES)
            InputStreamReader(limited, charset).use { reader ->
                val parsed = XmltvParser.parse(
                    reader = reader,
                    wantedTvgIds = wantedTvgIds,
                    options = XmltvParser.Options(
                        nowMs = nowMs,
                        windowMs = windowMs,
                        maxPerChannel = maxPerChannel,
                        wantedChannelNames = wantedChannelNames,
                    ),
                )
                JarvisLog.i(
                    "EPG xmltv parsed ids=${parsed.size} programs=${parsed.values.sumOf { it.size }}"
                )
                parsed
            }
        }
    }

    override suspend fun fetchStalkerShortEpg(
        portalRaw: String,
        macRaw: String,
        channelId: String,
        nowMs: Long,
    ): List<EpgProgram> = withContext(Dispatchers.IO) {
        val portal = StalkerUtils.normalizePortal(portalRaw)
        val mac = StalkerUtils.normalizeMac(macRaw)
        val rawId = EpgSourceUrls.stalkerRawChannelId(channelId)
        if (rawId.isEmpty()) return@withContext emptyList()
        val token = ensureAuth(portal, mac)
        JarvisLog.i("EPG stalker request action=get_short_epg")
        val payload = portalCall(
            portal,
            mac,
            token,
            linkedMapOf(
                "type" to "itv",
                "action" to "get_short_epg",
                "ch_id" to rawId,
                "size" to "24",
            ),
        )
        StalkerEpgParser.parse(payload, nowMs)
    }

    @OptIn(ExperimentalSerializationApi::class)
    override suspend fun fetchStalkerBulkEpg(
        portalRaw: String,
        macRaw: String,
        nowMs: Long,
        periodHours: Int,
    ): Map<String, List<EpgProgram>>? = withContext(Dispatchers.IO) {
        val portal = StalkerUtils.normalizePortal(portalRaw)
        val mac = StalkerUtils.normalizeMac(macRaw)
        val token = ensureAuth(portal, mac)
        val safePeriod = periodHours.coerceIn(1, 168)
        val url = "${portal.apiUrl}?JsHttpRequest=1-xml&type=itv&action=get_epg_info&period=$safePeriod"
        val headers = linkedMapOf(
            "User-Agent" to STALKER_UA,
            "Referer" to portal.referer,
            "Accept" to "*/*",
            "X-User-Agent" to "Model: MAG250; Link: WiFi",
            "Cookie" to "mac=$mac; stb_lang=en; timezone=Europe/Bucharest",
            "Authorization" to "Bearer $token",
        )
        JarvisLog.i("EPG stalker bulk request period=$safePeriod")
        val response = execute(url, headers)
        response.use { resp ->
            if (!resp.isSuccessful) {
                JarvisLog.w("EPG stalker bulk HTTP ${resp.code}")
                throw IOException("Portal bulk EPG HTTP ${resp.code}")
            }
            val body = resp.body ?: throw IOException("Portal bulk EPG empty response")
            val limited = LimitedInputStream(body.byteStream(), BULK_EPG_MAX_BYTES)
            val decoded = try {
                BULK_JSON.decodeFromStream(StalkerBulkEpgEnvelope.serializer(), limited)
            } catch (error: Exception) {
                JarvisLog.w("EPG stalker bulk invalid JSON: ${error.javaClass.simpleName}")
                throw IOException("Portal bulk EPG invalid JSON", error)
            }
            val data = decoded.js?.data ?: return@use null
            val mapped = LinkedHashMap<String, List<EpgProgram>>()
            for ((rawId, rows) in data) {
                val id = rawId.trim().trim('"')
                if (id.isEmpty() || rows.isNullOrEmpty()) continue
                val entries = rows.mapNotNull { row ->
                    row ?: return@mapNotNull null
                    StalkerEpgParser.Entry(
                        title = row.name?.primitiveText(),
                        description = row.descr?.primitiveText(),
                        start = row.startTimestamp?.primitiveText() ?: row.time?.primitiveText(),
                        end = row.stopTimestamp?.primitiveText() ?: row.timeTo?.primitiveText(),
                        durationSeconds = row.duration?.primitiveText(),
                    )
                }
                val programs = StalkerEpgParser.parseEntries(
                    entries = entries,
                    nowMs = nowMs,
                    maxPrograms = BULK_MAX_PROGRAMS,
                )
                if (programs.isNotEmpty()) mapped[id] = programs
            }
            JarvisLog.i("EPG stalker bulk ready channels=${mapped.size} programs=${mapped.values.sumOf { it.size }}")
            mapped
        }
    }

    private fun JsonPrimitive.primitiveText(): String? {
        val value = content.trim()
        return value.takeIf { it.isNotEmpty() && it != "null" }
    }

    private suspend fun ensureAuth(portal: StalkerPortal, mac: String): String =
        authMutex.withLock {
            val key = "${portal.apiUrl}|$mac"
            val now = System.currentTimeMillis()
            val existing = cachedToken
            if (cachedAuthKey == key && existing != null && now < cachedExpiryMs) {
                return@withLock existing
            }
            val token = handshake(portal, mac)
            getProfile(portal, mac, token)
            cachedAuthKey = key
            cachedToken = token
            cachedExpiryMs = now + TOKEN_TTL_MS
            JarvisLog.i("EPG stalker auth ok")
            token
        }

    private suspend fun handshake(portal: StalkerPortal, mac: String): String {
        val payload = portalCall(
            portal,
            mac,
            null,
            linkedMapOf(
                "type" to "stb",
                "action" to "handshake",
                "token" to "",
                "prehash" to "0",
            ),
        )
        val token = ((payload as? JsonObject)?.get("token") as? JsonPrimitive)
            ?.content
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: throw IOException("Stalker EPG auth failed")
        return token
    }

    private suspend fun getProfile(portal: StalkerPortal, mac: String, token: String) {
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
            throw IOException("Stalker EPG profile rejected")
        }
    }

    private suspend fun portalCall(
        portal: StalkerPortal,
        mac: String,
        token: String?,
        params: Map<String, String>,
    ): JsonElement {
        val query = buildString {
            append("JsHttpRequest=").append("1-xml")
            for ((key, value) in params) {
                append('&')
                append(encodeUriComponent(key))
                append('=')
                append(encodeUriComponent(value))
            }
        }
        val url = "${portal.apiUrl}?$query"
        val action = params["action"] ?: "call"
        val headers = linkedMapOf(
            "User-Agent" to STALKER_UA,
            "Referer" to portal.referer,
            "Accept" to "*/*",
            "X-User-Agent" to "Model: MAG250; Link: WiFi",
            "Cookie" to "mac=$mac; stb_lang=en; timezone=Europe/Bucharest",
        )
        if (token != null) headers["Authorization"] = "Bearer $token"
        val response = execute(url, headers)
        return response.use { resp ->
            if (!resp.isSuccessful) {
                JarvisLog.w("EPG stalker action=$action HTTP ${resp.code}")
                throw IOException("Portal HTTP ${resp.code}")
            }
            val text = readTextLimited(resp, PORTAL_MAX_BYTES)
            if (text.isBlank()) {
                JarvisLog.w("EPG stalker action=$action empty response")
                throw IOException("Portal empty response")
            }
            val parsed = try {
                Json.parseToJsonElement(text)
            } catch (_: Exception) {
                throw IOException("Portal non-JSON response")
            }
            JarvisLog.d("EPG stalker action=$action ok chars=${text.length}")
            if (parsed is JsonObject && parsed.containsKey("js")) {
                parsed["js"] ?: JsonNull
            } else {
                parsed
            }
        }
    }

    private fun execute(url: String, headers: Map<String, String>): Response {
        var currentUrl = url.trim()
        if (!UrlSafety.isHttpUrl(currentUrl)) throw IllegalArgumentException("URL EPG invalid")
        var currentHeaders = headers
        var redirects = 0
        while (true) {
            val builder = Request.Builder().url(currentUrl).get()
            if (currentHeaders.isEmpty()) {
                builder.header("Accept", "*/*")
            } else {
                for ((name, value) in currentHeaders) builder.header(name, value)
            }
            if (currentHeaders.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                userAgentProvider()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { builder.header("User-Agent", it) }
            }
            val response = client.newCall(builder.build()).execute()
            if (!response.isRedirect) return response
            val nextUrl: String
            try {
                val location = response.header("Location")
                val resolved = if (location.isNullOrBlank()) {
                    null
                } else {
                    response.request.url.resolve(location)
                } ?: throw IOException("EPG redirect invalid")
                if (++redirects > MAX_REDIRECTS) throw IOException("EPG too many redirects")
                val crossOrigin = !sameOrigin(response.request.url, resolved)
                JarvisLog.i(
                    "EPG HTTP redirect ${response.code} ${UrlSafety.maskUrl(response.request.url.toString())} -> " +
                        "${UrlSafety.maskUrl(resolved.toString())} crossOrigin=$crossOrigin"
                )
                if (crossOrigin) currentHeaders = stripSensitive(currentHeaders)
                nextUrl = resolved.toString()
            } finally {
                response.close()
            }
            currentUrl = nextUrl
        }
    }

    private fun sameOrigin(a: HttpUrl, b: HttpUrl): Boolean =
        a.scheme == b.scheme && a.host == b.host && a.port == b.port

    private fun stripSensitive(headers: Map<String, String>): Map<String, String> =
        headers.filterKeys { it.lowercase() !in SENSITIVE_HEADERS }

    private fun readTextLimited(response: Response, maxBytes: Int): String {
        val body = response.body ?: return ""
        val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
        val limited = LimitedInputStream(body.byteStream(), maxBytes.toLong())
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = limited.read(buffer)
            if (read == -1) break
            out.write(buffer, 0, read)
        }
        return String(out.toByteArray(), charset)
    }

    private class LimitedInputStream(
        private val delegate: InputStream,
        private val maxBytes: Long,
    ) : InputStream() {
        private var total = 0L

        override fun read(): Int {
            val value = delegate.read()
            if (value >= 0) {
                total += 1
                if (total > maxBytes) throw IOException("EPG response too large")
            }
            return value
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val read = delegate.read(b, off, len)
            if (read > 0) {
                total += read
                if (total > maxBytes) throw IOException("EPG response too large")
            }
            return read
        }

        override fun close() = delegate.close()
    }

    companion object {
        private const val HEADER_MAX_BYTES = 64 * 1024
        private const val MAX_XMLTV_BYTES = 64L * 1024 * 1024
        private const val PORTAL_MAX_BYTES = 2 * 1024 * 1024
        private const val BULK_EPG_MAX_BYTES = 64L * 1024 * 1024
        private const val BULK_MAX_PROGRAMS = 120
        private const val MAX_REDIRECTS = 5
        private val BULK_JSON = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }
        private const val TOKEN_TTL_MS = 10 * 60 * 1000L
        private val SENSITIVE_HEADERS = setOf(
            "cookie",
            "authorization",
            "proxy-authorization",
            "x-user-agent",
            "referer",
        )
        private const val STB_VER =
            "ImageDescription: 0.2.18-r23-250; ImageDate: Fri Aug 31 10:56:56 EEST 2018; " +
                "Portal version: 5.6.1; API Version: JS API version: 343; " +
                "STB API version: 146; Player Engine version: 0x58c"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(120, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}

@Serializable
private data class StalkerBulkEpgEnvelope(
    val js: StalkerBulkEpgPayload? = null,
)

@Serializable
private data class StalkerBulkEpgPayload(
    val data: Map<String, List<StalkerBulkEpgRow?>?>? = null,
)

@Serializable
private data class StalkerBulkEpgRow(
    val name: JsonPrimitive? = null,
    val descr: JsonPrimitive? = null,
    @SerialName("start_timestamp") val startTimestamp: JsonPrimitive? = null,
    @SerialName("stop_timestamp") val stopTimestamp: JsonPrimitive? = null,
    val duration: JsonPrimitive? = null,
    val time: JsonPrimitive? = null,
    @SerialName("time_to") val timeTo: JsonPrimitive? = null,
)
