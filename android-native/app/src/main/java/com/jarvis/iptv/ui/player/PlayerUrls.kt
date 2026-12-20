package com.jarvis.iptv.ui.player

import java.net.URI

object PlayerUrls {
    private const val MASK = "••••"
    private const val EMPTY = "(empty)"
    private val CREDENTIAL_PATH = Regex("/(live|movie|series)/([^/]+)/([^/]+)(?=/[^/]+)")
    private val USER_INFO = Regex("//([^/@]+)@")
    private val SENSITIVE_QUERY = Regex("pass|token|secret|key|auth|mac", RegexOption.IGNORE_CASE)

    fun maskStreamUrl(url: String): String {
        if (url.isEmpty()) return EMPTY
        val parsed = try {
            URI(url)
        } catch (_: Exception) {
            null
        }
        if (parsed == null || parsed.scheme == null || parsed.host.isNullOrEmpty()) {
            return maskFallback(url)
        }
        val auth = if (!parsed.userInfo.isNullOrEmpty()) "$MASK@" else ""
        val port = if (parsed.port != -1) ":${parsed.port}" else ""
        val path = CREDENTIAL_PATH.replace(parsed.rawPath ?: "") { match ->
            "/${match.groupValues[1]}/$MASK/$MASK"
        }
        val query = if (parsed.rawQuery.isNullOrEmpty()) "" else "?${maskQuery(parsed.rawQuery)}"
        return "${parsed.scheme}://$auth${parsed.host}$port$path$query"
    }

    private fun maskFallback(raw: String): String {
        val withAuth = USER_INFO.replace(raw, "//$MASK@")
        val withPath = CREDENTIAL_PATH.replace(withAuth) { match ->
            "/${match.groupValues[1]}/$MASK/$MASK"
        }
        val queryIndex = withPath.indexOf('?')
        if (queryIndex < 0) return withPath
        val base = withPath.substring(0, queryIndex)
        val rawQuery = withPath.substring(queryIndex + 1)
        val query = if (rawQuery.contains('=')) "?${maskQuery(rawQuery)}" else "?$rawQuery"
        return base + query
    }

    private fun maskQuery(rawQuery: String): String =
        rawQuery.split("&").joinToString("&") { part ->
            val eq = part.indexOf('=')
            val key = if (eq >= 0) part.substring(0, eq) else part
            if (SENSITIVE_QUERY.containsMatchIn(key)) "$key=$MASK" else part
        }
}
