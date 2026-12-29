package com.jarvis.iptv.data.diagnostics

import com.jarvis.iptv.data.model.SourceConfig
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

enum class NetworkProbeReason(val key: String) {
    OK("ok"),
    DNS_FAILURE("dns_failure"),
    TIMEOUT("timeout"),
    UNREACHABLE("unreachable"),
    CONNECT_REFUSED("connect_refused"),
    CONNECT_FAILED("connect_failed"),
    UNKNOWN("unknown"),
}

data class NetworkProbeResult(
    val target: String,
    val host: String,
    val port: Int,
    val dnsMs: Long? = null,
    val connectMs: Long? = null,
    val reachable: Boolean = false,
    val reason: NetworkProbeReason = NetworkProbeReason.UNKNOWN,
    val detail: String? = null,
)

/**
 * Pure-Kotlin network diagnostics: target parsing from the active source, DNS + TCP
 * probe, and failure classification/formatting. Uses only java.net so it stays
 * unit-testable on the JVM.
 */
object NetworkDiagnostics {
    const val DEFAULT_HOST = "1.1.1.1"
    const val DEFAULT_PORT = 443
    const val DEFAULT_TIMEOUT_MS = 4000

    data class ProbeTarget(val host: String, val port: Int) {
        val label: String get() = "$host:$port"
    }

    fun parseTarget(raw: String?, defaultPort: Int = 80): ProbeTarget? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        var remainder = text
        var scheme = ""
        val schemeIndex = remainder.indexOf("://")
        if (schemeIndex > 0) {
            scheme = remainder.substring(0, schemeIndex).lowercase()
            remainder = remainder.substring(schemeIndex + 3)
        }
        if (remainder.startsWith("//")) remainder = remainder.substring(2)
        remainder = remainder
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
        if (remainder.contains("@")) remainder = remainder.substringAfterLast('@')
        if (remainder.isEmpty()) return null

        var host: String
        var port = when (scheme) {
            "https" -> 443
            "http" -> 80
            else -> defaultPort
        }
        if (remainder.startsWith("[")) {
            val end = remainder.indexOf(']')
            if (end <= 1) return null
            host = remainder.substring(1, end)
            val after = remainder.substring(end + 1)
            if (after.startsWith(":")) {
                after.substring(1).toIntOrNull()?.let { port = it }
            }
        } else {
            val colon = remainder.lastIndexOf(':')
            if (colon > 0 && remainder.indexOf(':') == colon) {
                val parsed = remainder.substring(colon + 1).toIntOrNull()
                if (parsed != null) {
                    host = remainder.substring(0, colon)
                    port = parsed
                } else {
                    host = remainder
                }
            } else {
                host = remainder
            }
        }
        host = host.trim()
        if (host.isBlank() || port !in 1..65535) return null
        return ProbeTarget(host, port)
    }

    fun targetForUrl(url: String?): ProbeTarget? {
        val text = url?.trim().orEmpty()
        if (text.isEmpty()) return null
        return parseTarget(text, defaultPort = 80)
    }

    fun targetForSource(source: SourceConfig?): ProbeTarget {
        val url = when (source) {
            is SourceConfig.M3uUrl -> source.url
            is SourceConfig.Xtream -> source.host
            is SourceConfig.Stalker -> source.portal
            is SourceConfig.M3uFile -> null
            null -> null
        }
        return targetForUrl(url) ?: ProbeTarget(DEFAULT_HOST, DEFAULT_PORT)
    }

    fun classifyException(error: Throwable): NetworkProbeReason {
        val message = (error.message ?: "").lowercase()
        return when (error) {
            is UnknownHostException -> NetworkProbeReason.DNS_FAILURE
            is SocketTimeoutException -> NetworkProbeReason.TIMEOUT
            is NoRouteToHostException -> NetworkProbeReason.UNREACHABLE
            is ConnectException -> when {
                message.contains("refused") -> NetworkProbeReason.CONNECT_REFUSED
                message.contains("timed out") -> NetworkProbeReason.TIMEOUT
                message.contains("unreach") || message.contains("route") ->
                    NetworkProbeReason.UNREACHABLE
                else -> NetworkProbeReason.CONNECT_FAILED
            }
            is SocketException -> when {
                message.contains("timed out") -> NetworkProbeReason.TIMEOUT
                message.contains("unreach") || message.contains("route") ->
                    NetworkProbeReason.UNREACHABLE
                message.contains("refused") -> NetworkProbeReason.CONNECT_REFUSED
                else -> NetworkProbeReason.CONNECT_FAILED
            }
            else -> NetworkProbeReason.UNKNOWN
        }
    }

    fun probe(
        host: String,
        port: Int,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS,
    ): NetworkProbeResult {
        val safeHost = host.trim()
        val safeTimeout = timeoutMs.coerceAtLeast(1)
        if (safeHost.isEmpty() || port !in 1..65535) {
            return NetworkProbeResult(
                target = "$safeHost:$port",
                host = safeHost,
                port = port,
                reachable = false,
                reason = NetworkProbeReason.UNKNOWN,
                detail = "invalid target",
            )
        }
        val target = "$safeHost:$port"
        val dnsStart = System.nanoTime()
        val address = try {
            InetAddress.getByName(safeHost)
        } catch (error: Exception) {
            val reason = if (error is UnknownHostException) {
                NetworkProbeReason.DNS_FAILURE
            } else {
                classifyException(error)
            }
            return NetworkProbeResult(
                target = target,
                host = safeHost,
                port = port,
                reachable = false,
                reason = reason,
                detail = error.javaClass.simpleName,
            )
        }
        val dnsMs = ((System.nanoTime() - dnsStart) / 1_000_000L).coerceAtLeast(0L)
        val connectStart = System.nanoTime()
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(address, port), safeTimeout)
            }
            val connectMs = ((System.nanoTime() - connectStart) / 1_000_000L).coerceAtLeast(0L)
            NetworkProbeResult(
                target = target,
                host = safeHost,
                port = port,
                dnsMs = dnsMs,
                connectMs = connectMs,
                reachable = true,
                reason = NetworkProbeReason.OK,
            )
        } catch (error: Exception) {
            val reason = classifyException(error)
            val connectMs = if (reason == NetworkProbeReason.TIMEOUT) {
                safeTimeout.toLong()
            } else {
                ((System.nanoTime() - connectStart) / 1_000_000L).coerceAtLeast(0L)
            }
            NetworkProbeResult(
                target = target,
                host = safeHost,
                port = port,
                dnsMs = dnsMs,
                connectMs = connectMs,
                reachable = false,
                reason = reason,
                detail = error.javaClass.simpleName,
            )
        }
    }

    fun describe(result: NetworkProbeResult): String = buildString {
        append(result.target)
        when (result.reason) {
            NetworkProbeReason.OK -> {
                append(" · DNS ").append(result.dnsMs ?: 0L).append(" ms")
                append(" · TCP ").append(result.connectMs ?: 0L).append(" ms")
            }
            NetworkProbeReason.DNS_FAILURE -> append(" · DNS failed")
            NetworkProbeReason.TIMEOUT -> append(" · timeout")
            NetworkProbeReason.UNREACHABLE -> append(" · network unreachable")
            NetworkProbeReason.CONNECT_REFUSED -> append(" · connection refused")
            NetworkProbeReason.CONNECT_FAILED -> append(" · connect failed")
            NetworkProbeReason.UNKNOWN -> append(" · unknown error")
        }
    }

    /** Single stable line for logs and the exported diagnostics file. */
    fun exportLine(result: NetworkProbeResult): String =
        "networkProbe=${result.target} reason=${result.reason.key} reachable=${result.reachable} " +
            "dnsMs=${result.dnsMs ?: -1} connectMs=${result.connectMs ?: -1}"
}
