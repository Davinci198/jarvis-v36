package com.jarvis.iptv.data.epg

import com.jarvis.iptv.data.remote.STALKER_UA
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class EpgClientBulkEpgTest {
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

    private fun json(body: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    @Test
    fun fetchesAndMapsPortalBulkEpg() = runBlocking {
        val nowMs = 1_700_000_000_000L
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl ?: return MockResponse().setResponseCode(400)
                val stype = url.queryParameter("type")
                val action = url.queryParameter("action")
                return when {
                    stype == "stb" && action == "handshake" ->
                        json("""{"js":{"token":"TOKEN123"}}""")
                    stype == "stb" && action == "get_profile" ->
                        json("""{"js":{"id":"42","status":"Active"}}""")
                    stype == "itv" && action == "get_epg_info" ->
                        json(
                            """{"js":{"data":{"42":[""" +
                                """{"name":"Evening News","descr":"Live bulletin",""" +
                                """"start_timestamp":1699999000,"stop_timestamp":1700003600,"duration":3600},""" +
                                """{"name":"Late Show","descr":"Talk",""" +
                                """"start_timestamp":1700003600,"stop_timestamp":1700007200,"duration":3600}],""" +
                                """"43":[{"name":"Broken without timestamps"}]}}}""",
                        )
                    else -> MockResponse().setResponseCode(404).setBody("unexpected $stype/$action")
                }
            }
        }
        val base = server.url("/").toString().trimEnd('/')
        val client = EpgClient()

        val result = client.fetchStalkerBulkEpg(
            portalRaw = "$base/c/",
            macRaw = "00-1a-79-aa-bb-cc",
            nowMs = nowMs,
            periodHours = 72,
        )

        val programs = result?.get("42").orEmpty()
        assertEquals(listOf("Evening News", "Late Show"), programs.map { it.title })
        assertEquals("Live bulletin", programs.first().description)
        assertEquals(1_699_999_000_000L, programs.first().startMs)
        assertTrue(result?.containsKey("43") != true)

        val requests = mutableListOf<RecordedRequest>()
        repeat(server.requestCount) { requests += server.takeRequest() }
        val bulk = requests.single { it.requestUrl?.queryParameter("action") == "get_epg_info" }
        assertEquals("72", bulk.requestUrl?.queryParameter("period"))
        assertEquals("Bearer TOKEN123", bulk.getHeader("Authorization"))
        assertEquals(STALKER_UA, bulk.getHeader("User-Agent"))
        assertEquals("mac=00:1A:79:AA:BB:CC; stb_lang=en; timezone=Europe/Bucharest", bulk.getHeader("Cookie"))
    }
}
