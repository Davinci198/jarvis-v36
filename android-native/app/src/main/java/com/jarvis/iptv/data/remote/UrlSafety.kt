package com.jarvis.iptv.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URI
import java.net.URLDecoder

object UrlSafety {
    private val SENSITIVE_QUERY = Regex("pass|token|secret|key|auth|mac", RegexOption.IGNORE_CASE)
    private val CREDENTIAL_PATH = Regex("/(live|movie|series)/([^/]+)/([^/]+)(?=/|$)")
    private val HTTP_PREFIX = Regex("^https?://", RegexOption.IGNORE_CASE)

    fun maskUrl(url: String): String {
        if (url.isEmpty()) return "(empty)"
        val parsed = try {
            URI(url)
        } catch (_: Exception) {
            null
        }
        if (parsed == null || parsed.scheme == null || parsed.host.isNullOrEmpty()) {
            return truncate(url)
        }
        val auth = if (!parsed.userInfo.isNullOrEmpty()) "***@" else ""
        val port = if (parsed.port != -1) ":${parsed.port}" else ""
        val path = CREDENTIAL_PATH.replace(parsed.rawPath ?: "") { match ->
            "/${match.groupValues[1]}/***/***"
        }
        val query = maskQuery(parsed.rawQuery)
        return "${parsed.scheme}://$auth${parsed.host}$port$path$query"
    }

    fun maskMac(mac: String?): String {
        if (mac.isNullOrBlank()) return "(none)"
        return "${mac.take(8)}:…:${mac.takeLast(5)}"
    }

    fun isHttpUrl(url: String): Boolean {
        val value = url.trim()
        if (!HTTP_PREFIX.containsMatchIn(value)) return false
        return value.toHttpUrlOrNull() != null
    }

    private fun maskQuery(rawQuery: String?): String {
        if (rawQuery.isNullOrEmpty()) return ""
        val masked = rawQuery.split("&").joinToString("&") { part ->
            val eq = part.indexOf('=')
            val key = if (eq >= 0) part.substring(0, eq) else part
            if (SENSITIVE_QUERY.containsMatchIn(key)) "$key=***" else part
        }
        return "?$masked"
    }

    private fun truncate(raw: String): String =
        if (raw.length > 140) raw.take(140) + "…" else raw
}

object MacUtils {
    private const val INVALID = "MAC invalid (format AA:BB:CC:DD:EE:FF)"
    private val MAC_RE = Regex("^[0-9A-Fa-f]{2}([:-][0-9A-Fa-f]{2}){5}$")
    private val URL_MAC_RE = Regex(
        "(?:^|[?&])mac=([0-9A-Fa-f]{2}(?:[:-][0-9A-Fa-f]{2}){5})",
        RegexOption.IGNORE_CASE,
    )

    fun normalize(mac: String): String {
        val trimmed = mac.trim()
        if (!MAC_RE.matches(trimmed)) throw IllegalArgumentException(INVALID)
        return trimmed.replace('-', ':').uppercase()
    }

    fun detectFromUrl(url: String): String? {
        val decoded = try {
            URLDecoder.decode(url, "UTF-8")
        } catch (_: Exception) {
            url
        }
        val match = URL_MAC_RE.find(decoded) ?: return null
        return match.groupValues[1].replace('-', ':').uppercase()
    }
}

// Matches JavaScript encodeURIComponent: UTF-8 percent-encoding, keeping A-Z a-z 0-9 - _ . ! ~ * ' ( )
internal fun encodeUriComponent(value: String): String {
    val safe = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.!~*'()"
    val hex = "0123456789ABCDEF"
    val out = StringBuilder()
    for (byte in value.toByteArray(Charsets.UTF_8)) {
        val code = byte.toInt() and 0xFF
        if (code < 128 && safe.indexOf(code.toChar()) >= 0) {
            out.append(code.toChar())
        } else {
            out.append('%')
            out.append(hex[code shr 4])
            out.append(hex[code and 0x0F])
        }
    }
    return out.toString()
}
