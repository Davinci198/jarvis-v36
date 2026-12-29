package com.jarvis.iptv.data.epg

import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class EpgClientXmltvTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun nowMs(): Long = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        set(2026, Calendar.DECEMBER, 20, 18, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private val xml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <tv>
          <programme start="20261220173000 +0000" stop="20261220190000 +0000" channel="pro.ro">
            <title lang="ro">Știri</title>
          </programme>
        </tv>
    """.trimIndent()

    @Test
    fun fetchXmltvReadsGzipXmltvFile() = runBlocking {
        val gz = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(xml.toByteArray(Charsets.UTF_8)) }
        }.toByteArray()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/gzip")
                .setBody(Buffer().write(gz)),
        )
        val client = EpgClient()

        val result = client.fetchXmltv(
            url = server.url("/epg.xml.gz").toString(),
            headers = emptyMap(),
            wantedTvgIds = setOf("pro.ro"),
            nowMs = nowMs(),
            windowMs = 6L * 60 * 60 * 1000,
            maxPerChannel = 8,
        )

        assertEquals("Știri", result["pro.ro"]?.single()?.title)
    }
}
