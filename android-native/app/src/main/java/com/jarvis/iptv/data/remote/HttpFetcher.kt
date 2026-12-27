package com.jarvis.iptv.data.remote

import com.jarvis.iptv.util.AppMessages
import com.jarvis.iptv.util.JarvisLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlin.math.min

const val STALKER_UA =
    "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 " +
        "(KHTML, like Gecko) Mag200 stbapp ver: 2 rev: 250 Safari/533.3"

data class TextResponse(val status: Int, val ok: Boolean, val body: String)

internal fun magHeadersFor(url: String, mac: String): Map<String, String> {
    val parsed = url.trim().toHttpUrlOrNull() ?: return emptyMap()
    val normalized = MacUtils.normalize(mac)
    val defaultPort = if (parsed.isHttps) 443 else 80
    val host = if (parsed.port == defaultPort) parsed.host else "${parsed.host}:${parsed.port}"
    val origin = "${parsed.scheme}://$host"
    return mapOf(
        "User-Agent" to STALKER_UA,
        "Referer" to "$origin/c/",
        "X-User-Agent" to "Model: MAG250; Link: WiFi",
        "Cookie" to "mac=$normalized; stb_lang=en; timezone=Europe/Bucharest",
    )
}

class FetchException(message: String, cause: Throwable? = null) : Exception(message, cause)

class HttpFetcher(
    private val client: OkHttpClient = defaultClient(),
    private val userAgentProvider: () -> String? = { null },
) {
    suspend fun getText(
        url: String,
        headers: Map<String, String> = emptyMap(),
        maxBytes: Int = 25 * 1024 * 1024,
        retries: Int = 3,
    ): TextResponse {
        val target = url.trim()
        if (!UrlSafety.isHttpUrl(target)) {
            throw IllegalArgumentException(AppMessages.t("Only http/https URLs are allowed.", "Doar URL-urile http/https sunt permise."))
        }
        var attempt = 0
        val masked = UrlSafety.maskUrl(target)
        while (true) {
            JarvisLog.i("HTTP GET $masked attempt=${attempt + 1} headers=${headers.keys.sorted()}")
            val result = try {
                withContext(Dispatchers.IO) { executeOnce(target, headers, maxBytes) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                JarvisLog.e("HTTP GET failed $masked", error)
                throw error
            }
            JarvisLog.i("HTTP ${result.response.status} $masked chars=${result.response.body.length}")
            if (result.response.status in RETRYABLE_STATUSES && attempt < retries) {
                val waitSeconds = retryDelaySeconds(result.retryAfter, attempt)
                JarvisLog.w("HTTP retry status=${result.response.status} in ${waitSeconds}s $masked")
                delay(waitSeconds * 1000)
                attempt += 1
                continue
            }
            return result.response
        }
    }

    fun buildMagHeaders(url: String, mac: String): Map<String, String> = magHeadersFor(url, mac)

    private fun executeOnce(
        url: String,
        headers: Map<String, String>,
        maxBytes: Int,
    ): Attempt {
        // Redirects are followed manually so MAG/Stalker credentials (Cookie, X-User-Agent)
        // are stripped whenever the redirect crosses origin.
        val callClient = client.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        var currentUrl = url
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
            val call = callClient.newCall(builder.build())
            val response = call.execute()
            var nextUrl: String? = null
            try {
                if (response.isRedirect) {
                    val location = response.header("Location")
                    val resolved = if (location.isNullOrBlank()) {
                        null
                    } else {
                        response.request.url.resolve(location)
                    }
                    if (resolved == null) throw FetchException(AppMessages.t("Redirect without a valid Location.", "Redirect fără Location valid."))
                    if (++redirects > MAX_REDIRECTS) throw FetchException(AppMessages.t("Too many redirects.", "Prea multe redirecturi."))
                    val crossOrigin = !sameOrigin(response.request.url, resolved)
                    JarvisLog.i(
                        "HTTP redirect ${response.code} ${UrlSafety.maskUrl(response.request.url.toString())} -> " +
                            "${UrlSafety.maskUrl(resolved.toString())} crossOrigin=$crossOrigin"
                    )
                    if (crossOrigin) {
                        currentHeaders = stripSensitiveHeaders(currentHeaders)
                    }
                    nextUrl = resolved.toString()
                } else {
                    return readResponse(response, maxBytes)
                }
            } finally {
                response.close()
            }
            currentUrl = nextUrl ?: throw FetchException(AppMessages.t("Redirect without a valid destination.", "Redirect fără destinație validă."))
        }
    }

    private fun readResponse(response: Response, maxBytes: Int): Attempt {
        val responseBody = response.body
        if (responseBody != null && responseBody.contentLength() > maxBytes) {
            throw FetchException(AppMessages.t("The response exceeds the limit of $maxBytes bytes.", "Răspunsul depășește limita de $maxBytes bytes."))
        }
        val contentType = responseBody?.contentType()
        val source = responseBody?.source()
        val out = ByteArrayOutputStream()
        if (source != null) {
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val read = source.read(buffer, 0, buffer.size)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    throw FetchException(AppMessages.t("The response exceeds the limit of $maxBytes bytes.", "Răspunsul depășește limita de $maxBytes bytes."))
                }
                out.write(buffer, 0, read)
            }
        }
        val charset = contentType?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
        return Attempt(
            response = TextResponse(
                status = response.code,
                ok = response.isSuccessful,
                body = String(out.toByteArray(), charset),
            ),
            retryAfter = response.header("Retry-After"),
        )
    }

    private fun sameOrigin(a: HttpUrl, b: HttpUrl): Boolean =
        a.scheme == b.scheme && a.host == b.host && a.port == b.port

    private fun stripSensitiveHeaders(headers: Map<String, String>): Map<String, String> =
        headers.filterKeys { it.lowercase() !in SENSITIVE_REDIRECT_HEADERS }

    private fun retryDelaySeconds(retryAfter: String?, attempt: Int): Long {
        val seconds = retryAfter?.trim()?.toLongOrNull()
        if (seconds != null && seconds >= 0) return min(seconds, MAX_RETRY_DELAY_SECONDS)
        val backoff = 1L shl min(attempt, 10)
        return min(backoff, MAX_RETRY_DELAY_SECONDS)
    }

    private data class Attempt(val response: TextResponse, val retryAfter: String?)

    companion object {
        private val RETRYABLE_STATUSES = setOf(429, 502, 503, 504)
        private const val MAX_RETRY_DELAY_SECONDS = 5L
        private const val MAX_REDIRECTS = 5
        private val SENSITIVE_REDIRECT_HEADERS = setOf(
            "cookie",
            "authorization",
            "proxy-authorization",
            "x-user-agent",
            "referer",
        )

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}
