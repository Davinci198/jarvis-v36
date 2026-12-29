package com.jarvis.iptv.data.diagnostics

import com.jarvis.iptv.data.model.SourceConfig
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.NoRouteToHostException
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkDiagnosticsTest {
    @Test
    fun parsesTargetsFromUrlsHostsAndSources() {
        assertEquals(
            NetworkDiagnostics.ProbeTarget("example.com", 443),
            NetworkDiagnostics.targetForUrl("https://example.com/live.m3u8"),
        )
        assertEquals(
            NetworkDiagnostics.ProbeTarget("example.com", 8080),
            NetworkDiagnostics.targetForUrl("http://example.com:8080/path?x=1"),
        )
        assertEquals(
            NetworkDiagnostics.ProbeTarget("example.com", 443),
            NetworkDiagnostics.targetForUrl("https://user:pass@example.com/path"),
        )
        assertEquals(
            NetworkDiagnostics.ProbeTarget("example.com", 2095),
            NetworkDiagnostics.targetForUrl("example.com:2095"),
        )
        assertNull(NetworkDiagnostics.targetForUrl(null))
        assertNull(NetworkDiagnostics.targetForUrl("   "))
        assertEquals(
            NetworkDiagnostics.ProbeTarget("portal.example", 8080),
            NetworkDiagnostics.targetForSource(
                SourceConfig.Stalker(
                    portal = "http://portal.example:8080/c/",
                    mac = "00:11:22:33:44:55",
                    sourceId = "s1",
                ),
            ),
        )
        assertEquals(
            NetworkDiagnostics.ProbeTarget("xtream.example", 443),
            NetworkDiagnostics.targetForSource(
                SourceConfig.Xtream(
                    host = "https://xtream.example",
                    username = "u",
                    password = "p",
                    sourceId = "s2",
                ),
            ),
        )
        assertEquals(
            NetworkDiagnostics.ProbeTarget(NetworkDiagnostics.DEFAULT_HOST, NetworkDiagnostics.DEFAULT_PORT),
            NetworkDiagnostics.targetForSource(null),
        )
    }

    @Test
    fun classifiesCommonNetworkFailures() {
        assertEquals(
            NetworkProbeReason.DNS_FAILURE,
            NetworkDiagnostics.classifyException(UnknownHostException("no such host")),
        )
        assertEquals(
            NetworkProbeReason.TIMEOUT,
            NetworkDiagnostics.classifyException(SocketTimeoutException("timeout")),
        )
        assertEquals(
            NetworkProbeReason.UNREACHABLE,
            NetworkDiagnostics.classifyException(NoRouteToHostException("no route")),
        )
        assertEquals(
            NetworkProbeReason.CONNECT_REFUSED,
            NetworkDiagnostics.classifyException(ConnectException("Connection refused")),
        )
        assertEquals(
            NetworkProbeReason.UNREACHABLE,
            NetworkDiagnostics.classifyException(ConnectException("Network is unreachable")),
        )
        assertEquals(
            NetworkProbeReason.CONNECT_FAILED,
            NetworkDiagnostics.classifyException(ConnectException("failed")),
        )
        assertEquals(
            NetworkProbeReason.UNKNOWN,
            NetworkDiagnostics.classifyException(IOException("boom")),
        )
    }

    @Test
    fun formatsSummariesAndExportLines() {
        val ok = NetworkProbeResult(
            target = "example.com:443",
            host = "example.com",
            port = 443,
            dnsMs = 12L,
            connectMs = 34L,
            reachable = true,
            reason = NetworkProbeReason.OK,
        )
        val summary = NetworkDiagnostics.describe(ok)
        assertTrue(summary.contains("example.com:443"))
        assertTrue(summary.contains("DNS 12 ms"))
        assertTrue(summary.contains("TCP 34 ms"))
        val exported = NetworkDiagnostics.exportLine(ok)
        assertTrue(exported.contains("reason=ok"))
        assertTrue(exported.contains("reachable=true"))

        val dnsFailure = NetworkProbeResult(
            target = "bad.invalid:443",
            host = "bad.invalid",
            port = 443,
            reason = NetworkProbeReason.DNS_FAILURE,
        )
        assertTrue(NetworkDiagnostics.describe(dnsFailure).contains("DNS failed"))
        assertTrue(NetworkDiagnostics.exportLine(dnsFailure).contains("reason=dns_failure"))
        assertTrue(NetworkDiagnostics.exportLine(dnsFailure).contains("reachable=false"))
    }

    @Test
    fun probeMeasuresLoopbackServer() {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val accepted = thread(isDaemon = true) {
            runCatching {
                server.accept().use { socket ->
                    socket.getOutputStream().write(1)
                    socket.getOutputStream().flush()
                }
            }
            runCatching { server.close() }
        }
        try {
            val result = NetworkDiagnostics.probe("127.0.0.1", port, timeoutMs = 2000)
            assertTrue(result.reachable)
            assertEquals(NetworkProbeReason.OK, result.reason)
            assertNotNull(result.dnsMs)
            assertNotNull(result.connectMs)
            assertTrue((result.connectMs ?: -1L) >= 0L)
            assertFalse(NetworkDiagnostics.describe(result).contains("failed"))
        } finally {
            runCatching { server.close() }
            accepted.join(2000)
        }
    }
}
