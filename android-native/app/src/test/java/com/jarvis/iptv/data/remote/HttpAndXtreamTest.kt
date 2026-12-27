package com.jarvis.iptv.data.remote

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.settings.UserAgentConfig
import com.jarvis.iptv.data.settings.UserAgentPreset
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HttpAndXtreamTest {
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

    private fun failureOf(block: suspend () -> Any?): Exception {
        try {
            runBlocking { block() }
        } catch (error: Exception) {
            return error
        }
        throw AssertionError("Expected an exception")
    }

    private fun json(body: String): MockResponse =
        MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody(body)

    @Test
    fun retries503ThenSucceeds() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("#EXTINF:-1,X\nhttp://e/1")
        )

        val text = M3uClient(HttpFetcher()).fetch(server.url("/playlist.m3u").toString(), null)

        assertEquals("#EXTINF:-1,X\nhttp://e/1", text)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun addsMagHeadersOnlyWhenMacPresent() = runBlocking {
        server.enqueue(MockResponse().setBody("#EXTINF:-1,A\nhttp://e/1"))
        server.enqueue(MockResponse().setBody("#EXTINF:-1,B\nhttp://e/2"))
        val client = M3uClient(HttpFetcher())
        val url = server.url("/get.php").toString()

        client.fetch(url, null)
        client.fetch(url, "00-1a-79-aa-bb-cc")

        val first = server.takeRequest()
        val second = server.takeRequest()
        assertNull(first.getHeader("Cookie"))
        assertNull(first.getHeader("Referer"))
        assertNull(first.getHeader("X-User-Agent"))
        assertNotEquals(STALKER_UA, first.getHeader("User-Agent"))

        assertTrue(second.getHeader("Cookie")!!.startsWith("mac=00:1A:79:AA:BB:CC"))
        assertEquals(server.url("/").toString().trimEnd('/') + "/c/", second.getHeader("Referer"))
        assertEquals(STALKER_UA, second.getHeader("User-Agent"))
        assertEquals("Model: MAG250; Link: WiFi", second.getHeader("X-User-Agent"))
    }

    @Test
    fun appliesSelectedUserAgentWithoutOverridingMagHeaders() = runBlocking {
        server.enqueue(MockResponse().setBody("#EXTINF:-1,A\nhttp://e/1"))
        server.enqueue(MockResponse().setBody("#EXTINF:-1,B\nhttp://e/2"))
        val fetcher = HttpFetcher(
            userAgentProvider = {
                UserAgentConfig.requestUserAgent(UserAgentPreset.CHROME_ANDROID)
            },
        )
        val client = M3uClient(fetcher)
        val url = server.url("/get.php").toString()

        client.fetch(url, null)
        client.fetch(url, "00-1a-79-aa-bb-cc")

        val first = server.takeRequest()
        val second = server.takeRequest()
        assertEquals(UserAgentConfig.CHROME_ANDROID_UA, first.getHeader("User-Agent"))
        assertEquals(STALKER_UA, second.getHeader("User-Agent"))
    }

    @Test
    fun rejectsOversizeAndFileScheme() {
        server.enqueue(MockResponse().setBody("x".repeat(500)))
        val fetcher = HttpFetcher()

        val oversize = failureOf {
            fetcher.getText(server.url("/big").toString(), maxBytes = 128)
        }
        assertTrue(oversize is Exception)
        assertEquals(1, server.requestCount)

        val fileScheme = failureOf {
            fetcher.getText("file:///etc/passwd")
        }
        assertTrue(fileScheme is Exception)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun xtreamLoadsLiveVodSeries() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl ?: return MockResponse().setResponseCode(400)
                if (url.encodedPath != "/player_api.php") return MockResponse().setResponseCode(404)
                if (url.queryParameter("username") != "u" || url.queryParameter("password") != "p") {
                    return json("""{"user_info":{"auth":0}}""")
                }
                return when (url.queryParameter("action")) {
                    null -> json(
                        """{"user_info":{"auth":1,"status":"Active"},""" +
                            """"server_info":{"url":"cdn.test","port":"8080","https_port":"443"}}"""
                    )
                    "get_live_categories" -> json("""[{"category_id":"1","category_name":"News"}]""")
                    "get_vod_categories" -> json("""[{"category_id":"2","category_name":"Movies"}]""")
                    "get_series_categories" -> json("""[{"category_id":"3","category_name":"Shows"}]""")
                    "get_live_streams" -> json(
                        """[{"stream_id":101,"name":"Live One","category_id":"1",""" +
                            """"stream_icon":"http://i/1.png","epg_channel_id":"epg1"}]"""
                    )
                    "get_vod_streams" -> json(
                        """[{"stream_id":201,"name":"Movie One","category_id":"2","container_extension":"mkv"}]"""
                    )
                    "get_series" -> json(
                        """[{"series_id":301,"name":"Show One","category_id":"3","cover":"http://i/3.jpg"}]"""
                    )
                    else -> json("[]")
                }
            }
        }
        val base = server.url("/").toString().trimEnd('/')
        val host = server.url("/").toString()

        val result = XtreamClient(HttpFetcher()).load(host, "u", "p")

        assertEquals(3, result.channels.size)
        val (live, vod, series) = result.channels
        assertEquals("live-101", live.id)
        assertEquals("Live One", live.name)
        assertEquals("$base/live/u/p/101.m3u8", live.url)
        assertEquals("http://i/1.png", live.logo)
        assertEquals("News", live.group)
        assertEquals("epg1", live.tvgId)
        assertEquals(ChannelKind.LIVE, live.kind)
        assertEquals("101", live.streamId)
        assertEquals(ChannelKind.VOD, vod.kind)
        assertEquals("vod-201", vod.id)
        assertEquals("Movies", vod.group)
        assertEquals("$base/movie/u/p/201.mkv", vod.url)
        assertEquals("series-301", series.id)
        assertEquals(ChannelKind.SERIES, series.kind)
        assertEquals("Shows", series.group)
        assertEquals("", series.url)
        assertTrue(result.warnings.isEmpty())
        assertEquals(7, server.requestCount)

        val again = XtreamClient(HttpFetcher()).load(host, "u", "p")
        assertEquals(result.channels.map { it.id }, again.channels.map { it.id })
    }

    @Test
    fun redactAndRestoreXtreamCredentials() {
        val source = SourceConfig.Xtream(host = "http://h", username = "u", password = "p", sourceId = "xtream-1")
        val xtreamChannel = Channel(
            id = "live-101",
            name = "Live One",
            url = "http://h/live/u/p/101.m3u8",
            kind = ChannelKind.LIVE,
            streamId = "101",
        )
        val plainChannel = Channel(
            id = "other-1",
            name = "Other",
            url = "http://other/stream/1.ts",
            kind = ChannelKind.LIVE,
        )

        val redacted = XtreamUrls.redact(source, listOf(xtreamChannel, plainChannel))

        val redactedUrl = redacted[0].url
        assertEquals(
            "http://h/live/__JARVIS_XTREAM_USER__/__JARVIS_XTREAM_PASS__/101.m3u8",
            redactedUrl,
        )
        assertTrue(redactedUrl.contains("__JARVIS_XTREAM_USER__"))
        assertTrue(redactedUrl.contains("__JARVIS_XTREAM_PASS__"))
        assertFalse(redactedUrl.contains("/u/"))
        assertFalse(redactedUrl.contains("/p/"))
        assertEquals(plainChannel, redacted[1])

        val restored = XtreamUrls.restore(source, redacted)
        assertEquals(listOf(xtreamChannel, plainChannel), restored)
        assertEquals(listOf(xtreamChannel, plainChannel), XtreamUrls.redact(null, listOf(xtreamChannel, plainChannel)))
    }

    @Test
    fun maskUrlHidesCredentialsAndQuery() {
        val masked = UrlSafety.maskUrl("http://u:p@h:8080/live/u/p/1.ts?token=x")

        assertFalse(masked.contains("u:p"))
        assertFalse(masked.contains("u/p"))
        assertFalse(masked.contains("token=x"))
        assertTrue(masked.contains("token=***"))
        assertTrue(masked.startsWith("http://***@h:8080/"))
    }

    @Test
    fun maskUrlHidesUsernameQueryAndNeverEchoesUnparseableUrls() {
        val masked = UrlSafety.maskUrl(
            "http://h/get.php?username=alice&password=secret&type=m3u_plus"
        )
        assertFalse(masked.contains("alice"))
        assertFalse(masked.contains("secret"))
        assertFalse(masked.contains("m3u_plus"))
        assertTrue(masked.contains("username=***"))

        val broken = UrlSafety.maskUrl("http://bad host/secret?password=hunter2")
        assertFalse(broken.contains("bad host"))
        assertFalse(broken.contains("hunter2"))
        assertTrue(broken.startsWith("http://"))
    }

    @Test
    fun xtreamLoadEpisodesBuildsPlayableSeriesUrls() = runBlocking {
        val base = server.url("/").toString().trimEnd('/')
        val host = server.url("/").toString()
        val infoRequests = mutableListOf<RecordedRequest>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl ?: return MockResponse().setResponseCode(400)
                if (url.encodedPath != "/player_api.php") return MockResponse().setResponseCode(404)
                if (url.queryParameter("username") != "u" || url.queryParameter("password") != "p") {
                    return json("""{"user_info":{"auth":0}}""")
                }
                if (url.queryParameter("action") != "get_series_info") {
                    return MockResponse().setResponseCode(404)
                }
                infoRequests += request
                return json(
                    """{"seasons":[{"season_number":1,"name":"Season 1"}],""" +
                        """"episodes":{"2":[{"id":"9003","episode_num":1,"title":"Return",""" +
                        """"container_extension":"mp4","season":2}],""" +
                        """"1":[{"id":"9002","episode_num":2,"title":"","container_extension":"mp4","season":1},""" +
                        """{"id":"9001","episode_num":1,"title":"Pilot","container_extension":"mkv","season":1}]}}"""
                )
            }
        }

        val episodes = XtreamClient(HttpFetcher()).loadEpisodes(host, "u", "p", "301")

        assertEquals(
            listOf(
                XtreamEpisode(1, 1, "Pilot", "$base/series/u/p/9001.mkv"),
                XtreamEpisode(1, 2, null, "$base/series/u/p/9002.mp4"),
                XtreamEpisode(2, 1, "Return", "$base/series/u/p/9003.mp4"),
            ),
            episodes,
        )
        val request = infoRequests.single()
        assertEquals("301", request.requestUrl?.queryParameter("series_id"))
    }

    @Test
    fun crossOriginRedirectStripsMagHeaders() = runBlocking {
        val target = MockWebServer()
        target.start()
        try {
            target.enqueue(MockResponse().setResponseCode(200).setBody("ok"))
            server.enqueue(
                MockResponse()
                    .setResponseCode(302)
                    .setHeader("Location", target.url("/final").toString())
            )
            val fetcher = HttpFetcher()
            val headers = fetcher.buildMagHeaders(
                server.url("/c/").toString(),
                "00:1A:79:AA:BB:CC",
            )

            val response = fetcher.getText(
                server.url("/c/portal.php").toString(),
                headers,
                retries = 0,
            )

            assertEquals(200, response.status)
            assertEquals("ok", response.body)
            val first = server.takeRequest()
            val second = target.takeRequest()
            assertTrue(first.getHeader("Cookie").orEmpty().contains("mac=00:1A:79:AA:BB:CC"))
            assertNull(second.getHeader("Cookie"))
            assertNull(second.getHeader("X-User-Agent"))
            assertNull(second.getHeader("Referer"))
        } finally {
            target.shutdown()
        }
    }
}
