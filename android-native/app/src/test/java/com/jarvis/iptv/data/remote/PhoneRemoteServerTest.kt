package com.jarvis.iptv.data.remote

import java.net.HttpURLConnection
import java.net.InetAddress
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
    fun parsesKnownWireActionsOnly() {
        assertEquals(PhoneRemoteAction.CHANNEL_UP, PhoneRemoteAction.fromWire("channel_up"))
        assertEquals(PhoneRemoteAction.PLAY_PAUSE, PhoneRemoteAction.fromWire(" play_pause "))
        assertNull(PhoneRemoteAction.fromWire("power"))
    }
}
