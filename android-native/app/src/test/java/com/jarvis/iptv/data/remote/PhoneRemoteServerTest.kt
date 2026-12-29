package com.jarvis.iptv.data.remote

import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneRemoteServerTest {
    private fun request(
        method: String,
        url: String,
        body: String? = null,
        contentType: String? = null,
    ): Pair<Int, String> {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 3_000
            readTimeout = 3_000
            if (body != null) {
                doOutput = true
                if (contentType != null) setRequestProperty("Content-Type", contentType)
                val bytes = body.toByteArray(Charsets.UTF_8)
                setFixedLengthStreamingMode(bytes.size)
                outputStream.use { it.write(bytes) }
            }
        }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        connection.disconnect()
        return code to text
    }

    @Test
    fun servesRemotePageActionsAndGuardsToken() {
        val received = AtomicReference<PhoneRemoteAction?>(null)
        val latch = CountDownLatch(1)
        val server = PhoneRemoteServer(
            bindAddress = InetAddress.getByName("127.0.0.1"),
            fixedToken = "tok123",
            onAction = {
                received.set(it)
                latch.countDown()
            },
        )
        val session = server.start()
        try {
            assertNotNull(session)
            val resolved = session!!
            assertEquals("http://127.0.0.1:${resolved.port}/r/tok123", resolved.url)

            val (pageCode, page) = request("GET", resolved.url)
            assertEquals(200, pageCode)
            assertTrue(page.contains("data-action=\"up\""))
            assertTrue(page.contains("/r/tok123/settings/export"))
            assertTrue(page.contains("settings/import"))

            val (wrongCode, _) = request("GET", "http://127.0.0.1:${resolved.port}/r/wrong")
            assertEquals(404, wrongCode)

            val (okCode, okBody) = request(
                "POST",
                resolved.url + "/action",
                body = "action=up",
                contentType = "application/x-www-form-urlencoded",
            )
            assertEquals(200, okCode)
            assertEquals("ok", okBody)
            assertTrue(latch.await(3, TimeUnit.SECONDS))
            assertEquals(PhoneRemoteAction.UP, received.get())

            val (badCode, _) = request(
                "POST",
                resolved.url + "/action",
                body = "action=nope",
                contentType = "application/x-www-form-urlencoded",
            )
            assertEquals(400, badCode)

            val (methodCode, _) = request("GET", resolved.url + "/action")
            assertEquals(405, methodCode)
        } finally {
            server.stop()
        }
    }

    @Test
    fun exportsAndImportsSettingsOverLan() {
        val imported = AtomicReference<String?>(null)
        val server = PhoneRemoteServer(
            bindAddress = InetAddress.getByName("127.0.0.1"),
            fixedToken = "settings-token",
            settingsExport = { """{"format":"jarvis-settings","version":1}""" },
            onImportSettings = { body ->
                imported.set(body)
                if (body.contains("good")) null else "Invalid settings file"
            },
            onAction = { },
        )
        val session = server.start()
        try {
            assertNotNull(session)
            val resolved = session!!
            val (exportCode, exportText) = request("GET", resolved.url + "/settings/export")
            assertEquals(200, exportCode)
            assertTrue(exportText.contains("jarvis-settings"))

            val (goodCode, goodBody) = request(
                "POST",
                resolved.url + "/settings/import",
                body = """{"good":true}""",
                contentType = "application/json",
            )
            assertEquals(200, goodCode)
            assertTrue(goodBody.isNotBlank())
            assertEquals("""{"good":true}""", imported.get())

            val (badCode, badBody) = request(
                "POST",
                resolved.url + "/settings/import",
                body = "bad",
                contentType = "application/json",
            )
            assertEquals(400, badCode)
            assertEquals("Invalid settings file", badBody)

            val (emptyCode, _) = request(
                "POST",
                resolved.url + "/settings/import",
                body = "",
                contentType = "application/json",
            )
            assertEquals(400, emptyCode)
        } finally {
            server.stop()
        }
    }

    @Test
    fun expiredSessionRejectsRequests() {
        var now = 1_000L
        val server = PhoneRemoteServer(
            bindAddress = InetAddress.getByName("127.0.0.1"),
            fixedToken = "expiring",
            clock = { now },
            sessionTtlMs = 1_000L,
            onAction = { },
        )
        val session = server.start()
        try {
            assertNotNull(session)
            val resolved = session!!
            assertEquals(200, request("GET", resolved.url).first)
            now = 2_001L
            val (code, body) = request("GET", resolved.url)
            assertEquals(404, code)
            assertTrue(body.isNotBlank())
        } finally {
            server.stop()
        }
    }

    @Test
    fun sendsTextToFocusedFieldAndValidatesInput() {
        val received = AtomicReference<String?>(null)
        val server = PhoneRemoteServer(
            bindAddress = InetAddress.getByName("127.0.0.1"),
            fixedToken = "text-token",
            onAction = { },
            onText = { received.set(it) },
        )
        val session = server.start()
        try {
            assertNotNull(session)
            val resolved = session!!
            val payload = "Căutare: http://x/y?a=1&b=2"
            val (okCode, okBody) = request(
                "POST",
                resolved.url + "/text",
                body = payload,
                contentType = "text/plain; charset=utf-8",
            )
            assertEquals(200, okCode)
            assertEquals("ok", okBody)
            assertEquals(payload, received.get())
            val (emptyCode, _) = request(
                "POST",
                resolved.url + "/text",
                body = "",
                contentType = "text/plain",
            )
            assertEquals(400, emptyCode)
            val (longCode, _) = request(
                "POST",
                resolved.url + "/text",
                body = "x".repeat(4097),
                contentType = "text/plain",
            )
            assertEquals(400, longCode)
            val (methodCode, _) = request("GET", resolved.url + "/text")
            assertEquals(405, methodCode)
            val (wrongTokenCode, _) = request(
                "POST",
                "http://127.0.0.1:${resolved.port}/r/wrong/text",
                body = "hello",
                contentType = "text/plain",
            )
            assertEquals(404, wrongTokenCode)
            assertEquals(payload, received.get())
        } finally {
            server.stop()
        }
    }

    @Test
    fun pageIncludesAllRemoteKeysKeyboardAndCollapsedSettings() {
        val server = PhoneRemoteServer(
            bindAddress = InetAddress.getByName("127.0.0.1"),
            fixedToken = "page-token",
            onAction = { },
        )
        val session = server.start()
        try {
            assertNotNull(session)
            val resolved = session!!
            val (code, page) = request("GET", resolved.url)
            assertEquals(200, code)
            listOf(
                "home", "guide", "menu", "info", "bookmark",
                "up", "down", "left", "right", "ok", "back",
                "rewind", "previous", "play_pause", "next", "forward",
                "channel_up", "channel_down", "volume_up", "volume_down", "mute",
                "red", "green", "yellow", "blue", "backspace",
            ).forEach { action ->
                assertTrue("missing action $action", page.contains("data-action=\"$action\""))
            }
            assertTrue(page.contains("id=\"remote-text\""))
            assertTrue(page.contains("id=\"remote-send\""))
            assertTrue(page.contains("id=\"remote-backspace\""))
            assertTrue(page.contains("autocapitalize=\"none\""))
            assertTrue(page.contains("<details"))
            assertTrue(page.contains("settings/export"))
            assertTrue(page.contains("settings/import"))
            assertTrue(!page.contains("<details open"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun truncatedTextBodyIsIgnored() {
        val received = AtomicReference<String?>(null)
        val server = PhoneRemoteServer(
            bindAddress = InetAddress.getByName("127.0.0.1"),
            fixedToken = "trunc-token",
            onAction = { },
            onText = { received.set(it) },
        )
        val session = server.start()
        try {
            assertNotNull(session)
            val body = "partial"
            val partial = body.substring(0, body.length - 2)
            val raw = "POST /r/trunc-token/text HTTP/1.1\r\n" +
                "Host: 127.0.0.1\r\n" +
                "Content-Type: text/plain\r\n" +
                "Content-Length: ${body.length}\r\n" +
                "Connection: close\r\n\r\n" +
                partial
            Socket("127.0.0.1", session!!.port).use { socket ->
                socket.soTimeout = 3_000
                socket.getOutputStream().write(raw.toByteArray(Charsets.UTF_8))
                socket.getOutputStream().flush()
                socket.shutdownOutput()
                runCatching { socket.getInputStream().readBytes() }
            }
            assertNull(received.get())
        } finally {
            server.stop()
        }
    }

    @Test
    fun textFailureReturnsServerError() {
        val server = PhoneRemoteServer(
            bindAddress = InetAddress.getByName("127.0.0.1"),
            fixedToken = "boom-token",
            onAction = { },
            onText = { throw IllegalStateException("boom") },
        )
        val session = server.start()
        try {
            assertNotNull(session)
            val (code, body) = request(
                "POST",
                session!!.url + "/text",
                body = "hello",
                contentType = "text/plain",
            )
            assertEquals(500, code)
            assertTrue(body.isNotBlank())
        } finally {
            server.stop()
        }
    }

    @Test
    fun parsesKnownWireActionsOnly() {
        assertEquals(PhoneRemoteAction.CHANNEL_UP, PhoneRemoteAction.fromWire("channel_up"))
        assertEquals(PhoneRemoteAction.PLAY_PAUSE, PhoneRemoteAction.fromWire(" play_pause "))
        assertEquals(PhoneRemoteAction.GUIDE, PhoneRemoteAction.fromWire("guide"))
        assertEquals(PhoneRemoteAction.PREVIOUS, PhoneRemoteAction.fromWire("previous"))
        assertEquals(PhoneRemoteAction.NEXT, PhoneRemoteAction.fromWire("next"))
        assertEquals(PhoneRemoteAction.RED, PhoneRemoteAction.fromWire("red"))
        assertEquals(PhoneRemoteAction.GREEN, PhoneRemoteAction.fromWire("green"))
        assertEquals(PhoneRemoteAction.YELLOW, PhoneRemoteAction.fromWire("yellow"))
        assertEquals(PhoneRemoteAction.BLUE, PhoneRemoteAction.fromWire("blue"))
        assertEquals(PhoneRemoteAction.BOOKMARK, PhoneRemoteAction.fromWire("bookmark"))
        assertEquals(PhoneRemoteAction.BACKSPACE, PhoneRemoteAction.fromWire("backspace"))
        assertNull(PhoneRemoteAction.fromWire("power"))
    }
}
