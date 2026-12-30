package com.jarvis.iptv.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class PhoneListServerTest {
    private fun post(url: String, fields: List<Pair<String, String>>): Pair<Int, String> {
        val body = fields.joinToString("&") { (key, value) ->
            URLEncoder.encode(key, "UTF-8") + "=" + URLEncoder.encode(value, "UTF-8")
        }.toByteArray(Charsets.UTF_8)
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 3_000
            readTimeout = 3_000
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setFixedLengthStreamingMode(body.size)
        }
        connection.outputStream.use { it.write(body) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        connection.disconnect()
        return code to text
    }

    private fun get(url: String): Pair<Int, String> {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 3_000
            readTimeout = 3_000
        }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        connection.disconnect()
        return code to text
    }

    @Test
    fun servesFormAndReceivesPlaylistLink() {
        val received = AtomicReference<PhoneListPayload?>(null)
        val latch = CountDownLatch(1)
        val server = PhoneListServer(
            bindAddress = InetAddress.getByName("127.0.0.1"),
            fixedToken = "token123",
            onReceived = {
                received.set(it)
                latch.countDown()
            },
        )
        val session = server.start()
        try {
            assertNotNull(session)
            val resolved = session!!
            assertEquals("http://127.0.0.1:${resolved.port}/r/token123", resolved.url)

            val (pageCode, page) = get(resolved.url)
            assertEquals(200, pageCode)
            assertTrue(page.contains("action=\"/r/token123/submit\""))

            val (code, response) = post(
                resolved.url + "/submit",
                listOf(
                    "name" to "Lista de pe telefon",
                    "link" to "http://example.com/live.m3u",
                ),
            )
            assertEquals(200, code)
            assertTrue(response.contains("ok"))
            assertTrue(latch.await(3, TimeUnit.SECONDS))
            val payload = received.get()
            assertNotNull(payload)
            assertEquals("Lista de pe telefon", payload!!.name)
            assertEquals("http://example.com/live.m3u", payload.link)
            assertTrue(payload.validLink)
            assertFalse(payload.hasXtream)
        } finally {
            server.stop()
        }
    }

    @Test
    fun rejectsWrongTokenAndInvalidPayloadThenAcceptsXtream() {
        val received = AtomicReference<PhoneListPayload?>(null)
        val latch = CountDownLatch(1)
        val server = PhoneListServer(
            bindAddress = InetAddress.getByName("127.0.0.1"),
            fixedToken = "right",
            onReceived = {
                received.set(it)
                latch.countDown()
            },
        )
        val session = server.start()
        try {
            assertNotNull(session)
            val resolved = session!!
            val (wrongCode, _) = get("http://127.0.0.1:${resolved.port}/r/wrong")
            assertEquals(404, wrongCode)

            val (badCode, badPage) = post(
                resolved.url + "/submit",
                listOf("link" to "ftp://example.com/list.m3u"),
            )
            assertEquals(400, badCode)
            assertTrue(badPage.contains("error"))
            assertEquals(1L, latch.count)

            val (code, _) = post(
                resolved.url + "/submit",
                listOf(
                    "name" to "Phone Xtream",
                    "xhost" to "http://xtream.example:8080",
                    "xuser" to "user1",
                    "xpass" to "pass1",
                ),
            )
            assertEquals(200, code)
            assertTrue(latch.await(3, TimeUnit.SECONDS))
            val payload = received.get()
            assertNotNull(payload)
            assertEquals("", payload!!.link)
            assertEquals("http://xtream.example:8080", payload.xtreamHost)
            assertEquals("user1", payload.xtreamUser)
            assertEquals("pass1", payload.xtreamPassword)
            assertTrue(payload.validXtream)
        } finally {
            server.stop()
        }
    }

    @Test
    fun acceptsMacWithPlaylistLinkAndNormalizesIt() {
        val received = AtomicReference<PhoneListPayload?>(null)
        val latch = CountDownLatch(1)
        val server = PhoneListServer(
            bindAddress = InetAddress.getByName("127.0.0.1"),
            fixedToken = "mac-token",
            onReceived = {
                received.set(it)
                latch.countDown()
            },
        )
        val session = server.start()
        try {
            assertNotNull(session)
            val resolved = session!!
            val (pageCode, page) = get(resolved.url)
            assertEquals(200, pageCode)
            assertTrue(page.contains("name=\"mac\""))
            val (code, _) = post(
                resolved.url + "/submit",
                listOf(
                    "link" to "http://example.com/list.m3u",
                    "mac" to "00:1a:79:aa:bb:cc",
                ),
            )
            assertEquals(200, code)
            assertTrue(latch.await(3, TimeUnit.SECONDS))
            val payload = received.get()
            assertNotNull(payload)
            assertEquals("00:1A:79:AA:BB:CC", payload!!.mac)
            assertTrue(payload.validLink)
            assertTrue(payload.validMac)
        } finally {
            server.stop()
        }
    }

    @Test
    fun rejectsInvalidMacAndPreservesValueInForm() {
        val received = AtomicReference<PhoneListPayload?>(null)
        val latch = CountDownLatch(1)
        val server = PhoneListServer(
            bindAddress = InetAddress.getByName("127.0.0.1"),
            fixedToken = "bad-mac",
            onReceived = {
                received.set(it)
                latch.countDown()
            },
        )
        val session = server.start()
        try {
            assertNotNull(session)
            val resolved = session!!
            val (code, page) = post(
                resolved.url + "/submit",
                listOf(
                    "link" to "http://example.com/list.m3u",
                    "mac" to "bad",
                ),
            )
            assertEquals(400, code)
            assertTrue(page.contains("error"))
            assertTrue(page.contains("name=\"mac\""))
            assertTrue(page.contains("value=\"bad\""))
            assertEquals(1L, latch.count)
            assertNull(received.get())
        } finally {
            server.stop()
        }
    }

    @Test
    fun payloadValidationRequiresHttpAndCompleteXtream() {
        assertFalse(PhoneListPayload(link = "myvipmedia.com:8080/play/live.php").isValid)
        assertFalse(PhoneListPayload(link = "http://example.com/a b").isValid)
        assertTrue(PhoneListPayload(link = " https://example.com/list.m3u ").normalized().isValid)
        assertFalse(PhoneListPayload(link = "http://example.com/list.m3u", mac = "bad").isValid)
        assertTrue(
            PhoneListPayload(link = "http://example.com/list.m3u", mac = "00:1a:79:aa:bb:cc")
                .normalized()
                .let { it.isValid && it.mac == "00:1A:79:AA:BB:CC" },
        )
        assertFalse(PhoneListPayload(xtreamHost = "http://x", xtreamUser = "u").isValid)
        assertFalse(
            PhoneListPayload(
                link = "http://example.com/list.m3u",
                xtreamHost = "http://x",
                xtreamUser = "u",
                xtreamPassword = "p",
            ).let { it.validXtream },
        )
        assertTrue(
            PhoneListPayload(
                name = "a".repeat(80),
                xtreamHost = "http://x.test:8080",
                xtreamUser = "u",
                xtreamPassword = "p",
            ).normalized().let { it.isValid && it.name.length == 60 },
        )
    }
}
