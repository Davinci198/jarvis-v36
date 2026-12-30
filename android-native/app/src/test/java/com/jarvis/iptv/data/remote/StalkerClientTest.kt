package com.jarvis.iptv.data.remote

import com.jarvis.iptv.data.model.ChannelKind
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class StalkerClientTest {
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

    private fun json(body: String): MockResponse =
        MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody(body)

    private fun failureOf(block: suspend () -> Any?): Exception {
        try {
            runBlocking { block() }
        } catch (error: Exception) {
            return error
        }
        throw AssertionError("Expected an exception")
    }

    private fun assertStalkerException(label: String, block: () -> Any?): StalkerException {
        val error = try {
            block()
        } catch (caught: Exception) {
            caught
        }
        assertTrue("$label: expected StalkerException but got $error", error is StalkerException)
        return error as StalkerException
    }

    @Test
    fun normalizeMacAndDetectFromUrl() {
        assertEquals("00:1A:79:AA:BB:CC", StalkerUtils.normalizeMac("00:1a:79:aa:bb:cc"))
        assertEquals("00:1A:79:AA:BB:CC", StalkerUtils.normalizeMac("00-1A-79-AA-BB-CC"))
        for (bad in listOf(
            "",
            "00:1A:79:AA:BB",
            "00:1A:79:AA:BB:CC:DD",
            "zz:1A:79:AA:BB:CC",
            "001A79AABBCC",
        )) {
            assertStalkerException("normalizeMac('$bad')") { StalkerUtils.normalizeMac(bad) }
        }

        assertEquals(
            "00:1A:79:AA:BB:CC",
            StalkerUtils.detectMacFromUrl("http://h/get.php?mac=00-1a-79-aa-bb-cc"),
        )
        assertEquals(
            "00:1A:79:C0:7A:34",
            StalkerUtils.detectMacFromUrl(
                "http://portal.example:8080/get.php?username=play&password=live.php" +
                    "?mac=00:1A:79:C0:7A:34&stream=1&type=m3u_plus",
            ),
        )
        assertEquals(
            "00:1A:79:C0:7A:34",
            StalkerUtils.detectMacFromUrl(
                "http://portal.example/get.php?mac=00%3A1A%3A79%3AC0%3A7A%3A34",
            ),
        )
        assertNull(StalkerUtils.detectMacFromUrl("https://example.com/playlist.m3u"))

        val (sn, deviceId, deviceId2) = StalkerUtils.deviceIds("00:1A:79:AA:BB:CC")
        assertEquals("3BE6C85E09E11", sn)
        assertEquals("21DA59C248805FDF0F36FA2C4CA4569E10D1F80268D8104C7AF8BB776D657ED8", deviceId)
        assertEquals("9B80B1FBBFE2D4EAE9A1DE2EA52FA8409730DEB1C1D27B0FBC8F7F4FF127C85C", deviceId2)
    }

    @Test
    fun normalizePortalStripsKnownSuffixes() {
        val cases = listOf(
            "portal.test:8080" to "http://portal.test:8080",
            "http://portal.test:8080/" to "http://portal.test:8080",
            "http://portal.test:8080/c/" to "http://portal.test:8080",
            "http://portal.test:8080/c/portal.php" to "http://portal.test:8080",
            "http://portal.test:8080/server/load.php" to "http://portal.test:8080",
            "http://portal.test:8080/play/live.php?mac=00:1A:79:8E:D8:A8&stream=375215&extension=ts&play_token=x" to
                "http://portal.test:8080",
            "http://portal.test/stalker_portal/play/movie.php?mac=00:1A:79:8E:D8:A8&stream=1.mp4" to
                "http://portal.test/stalker_portal",
            "http://portal.test/stalker_portal/c/" to "http://portal.test/stalker_portal",
        )
        for ((raw, expectedRoot) in cases) {
            val portal = StalkerUtils.normalizePortal(raw)
            assertEquals(raw, expectedRoot, portal.root)
            assertEquals(raw, "$expectedRoot/server/load.php", portal.apiUrl)
            assertEquals(raw, "$expectedRoot/c/", portal.referer)
            assertEquals(raw, "portal.test", portal.host)
        }

        assertStalkerException("ftp portal") { StalkerUtils.normalizePortal("ftp://x") }
        assertStalkerException("empty portal") { StalkerUtils.normalizePortal("") }
        assertStalkerException("blank portal") { StalkerUtils.normalizePortal("   ") }
        assertStalkerException("oversize portal") { StalkerUtils.normalizePortal("http://" + "a".repeat(2050)) }
    }

    @Test
    fun parseStalkerExpireHandlesSecondsMillisZeroAndBlank() {
        assertEquals(1_767_225_600_000L, parseStalkerExpireMs("1767225600"))
        assertEquals(1_767_225_600_000L, parseStalkerExpireMs("1767225600000"))
        assertNull(parseStalkerExpireMs("0"))
        assertNull(parseStalkerExpireMs(""))
        assertNull(parseStalkerExpireMs(null))
    }

    @Test
    fun loadMapsChannelsAndSendsAuth() = runBlocking {
        val base = server.url("/").toString().trimEnd('/')
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl ?: return MockResponse().setResponseCode(400)
                if (url.encodedPath != "/server/load.php") return MockResponse().setResponseCode(404)
                if (url.queryParameter("JsHttpRequest") != "1-xml") return MockResponse().setResponseCode(400)
                val stype = url.queryParameter("type")
                val action = url.queryParameter("action")
                return when {
                    stype == "stb" && action == "handshake" ->
                        json("""{"js":{"token":"TOKEN123"}}""")
                    stype == "stb" && action == "get_profile" ->
                        json("""{"js":{"id":"42","status":"Active","blocked":"0","expire":"1767225600"}}""")
                    stype == "itv" && action == "get_genres" ->
                        json("""{"js":[{"id":"1","title":"News"}]}""")
                    stype == "itv" && action == "get_all_channels" -> json(
                        """{"js":{"total_items":2,"max_page_items":10,"data":[""" +
                            """{"id":"101","name":"News HD","cmd":"http://localhost/ch/101",""" +
                            """"tv_genre_id":"1","logo":"/stalker_portal/misc/logo.png","xmltv_id":"news1"},""" +
                            """{"id":"102","name":"News SD","cmd":"http://localhost/ch/102",""" +
                            """"tv_genre_id":"1","logo":"logos/102.png"}]}}"""
                    )
                    stype == "vod" && action == "get_categories" ->
                        json("""{"js":[{"id":"5","title":"Films"}]}""")
                    stype == "vod" && action == "get_ordered_list" -> json(
                        """{"js":{"total_items":1,"max_page_items":10,"data":[""" +
                            """{"id":"201","name":"A Movie","cmd":"/media/201","category_id":"5",""" +
                            """"year":"2019","screenshot_uri":"http://img.test/201.jpg"}]}}"""
                    )
                    stype == "series" && action == "get_categories" ->
                        json("""{"js":[{"id":"6","title":"Shows"}]}""")
                    stype == "series" && action == "get_ordered_list" -> json(
                        """{"js":{"total_items":1,"max_page_items":10,"data":[""" +
                            """{"id":"301","name":"A Show","series_id":"301","category_id":"6",""" +
                            """"year":"2018","cover":"covers/301.jpg"}]}}"""
                    )
                    else -> MockResponse().setResponseCode(404).setBody("unexpected $stype/$action")
                }
            }
        }

        val progress = mutableListOf<Pair<String, String?>>()
        val result = StalkerClient(HttpFetcher()).load(
            "$base/c/",
            "00-1a-79-aa-bb-cc",
        ) { event, detail -> progress += event to detail }

        assertEquals(base, result.portal)
        assertEquals("00:1A:79:AA:BB:CC", result.mac)
        assertEquals(1_767_225_600_000L, result.expiresAt)
        assertEquals(4, result.channels.size)
        assertTrue(result.warnings.isEmpty())

        val live = result.channels[0]
        assertEquals("stalker-live-101", live.id)
        assertEquals("News HD", live.name)
        assertEquals(ChannelKind.LIVE, live.kind)
        assertEquals("News", live.group)
        assertEquals("$base/stalker_portal/misc/logo.png", live.logo)
        assertEquals("news1", live.tvgId)
        assertEquals("", live.url)
        assertEquals("http://localhost/ch/101", live.cmd)
        assertTrue(live.stalker)

        val live2 = result.channels[1]
        assertEquals("stalker-live-102", live2.id)
        assertEquals("News SD", live2.name)
        assertEquals("$base/logos/102.png", live2.logo)
        assertEquals(ChannelKind.LIVE, live2.kind)

        val vod = result.channels[2]
        assertEquals("stalker-vod-201", vod.id)
        assertEquals("A Movie", vod.name)
        assertEquals(ChannelKind.VOD, vod.kind)
        assertEquals("Films", vod.group)
        assertEquals("http://img.test/201.jpg", vod.logo)
        assertEquals("/media/201", vod.cmd)
        assertEquals("", vod.url)
        assertEquals(2019, vod.year)

        val series = result.channels[3]
        assertEquals("stalker-series-301", series.id)
        assertEquals("A Show", series.name)
        assertEquals(ChannelKind.SERIES, series.kind)
        assertEquals("Shows", series.group)
        assertEquals("$base/covers/301.jpg", series.logo)
        assertEquals("301", series.seriesId)
        assertEquals(2018, series.year)
        assertNull(series.cmd)
        assertEquals("", series.url)

        val requests = mutableListOf<RecordedRequest>()
        repeat(server.requestCount) { requests += server.takeRequest() }
        val handshakes = requests.filter { it.requestUrl?.queryParameter("action") == "handshake" }
        assertEquals(1, handshakes.size)
        val handshake = handshakes.single()
        assertNull(handshake.getHeader("Authorization"))
        assertEquals(
            "mac=00:1A:79:AA:BB:CC; stb_lang=en; timezone=Europe/Bucharest",
            handshake.getHeader("Cookie"),
        )
        val profiles = requests.filter { it.requestUrl?.queryParameter("action") == "get_profile" }
        assertEquals(1, profiles.size)
        val profile = profiles.single()
        assertEquals("Bearer TOKEN123", profile.getHeader("Authorization"))
        assertTrue(profile.getHeader("Cookie")!!.startsWith("mac=00:1A:79:AA:BB:CC"))
        assertEquals(STALKER_UA, profile.getHeader("User-Agent"))
        assertEquals("Model: MAG250; Link: WiFi", profile.getHeader("X-User-Agent"))
        assertEquals("$base/c/", profile.getHeader("Referer"))
        val (sn, deviceId, deviceId2) = StalkerUtils.deviceIds("00:1A:79:AA:BB:CC")
        assertEquals(sn, profile.requestUrl?.queryParameter("sn"))
        assertEquals(deviceId, profile.requestUrl?.queryParameter("device_id"))
        assertEquals(deviceId2, profile.requestUrl?.queryParameter("device_id2"))
        assertTrue(progress.any { it.first == "STALKER_DONE" && it.second == "channels=4" })
    }

    @Test
    fun searchQueriesPortalForMoviesAndSeries() = runBlocking {
        val base = server.url("/").toString().trimEnd('/')
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl ?: return MockResponse().setResponseCode(400)
                if (url.encodedPath != "/server/load.php") return MockResponse().setResponseCode(404)
                val stype = url.queryParameter("type")
                val action = url.queryParameter("action")
                return when {
                    stype == "stb" && action == "handshake" ->
                        json("""{"js":{"token":"TOKEN123"}}""")
                    stype == "vod" && action == "get_categories" ->
                        json("""{"js":[{"id":"5","title":"Films"}]}""")
                    stype == "series" && action == "get_categories" ->
                        json("""{"js":[{"id":"6","title":"Shows"}]}""")
                    stype == "vod" && action == "get_ordered_list" -> json(
                        """{"js":{"total_items":1,"max_page_items":10,"data":[""" +
                            """{"id":"201","name":"The Matrix","cmd":"/media/201","category_id":"5","year":"1999"}]}}""",
                    )
                    stype == "series" && action == "get_ordered_list" -> json(
                        """{"js":{"total_items":1,"max_page_items":10,"data":[""" +
                            """{"id":"301:301","name":"Matrix Show","series_id":"301","category_id":"6",""" +
                            """"year":"2018"}]}}""",
                    )
                    else -> MockResponse().setResponseCode(404).setBody("unexpected $stype/$action")
                }
            }
        }
        val client = StalkerClient(HttpFetcher())
        val results = client.search(
            "$base/c/",
            "00-1a-79-aa-bb-cc",
            kind = null,
            query = "Matrix",
        )

        assertEquals(listOf("The Matrix", "Matrix Show"), results.map { it.name })
        val movie = results[0]
        assertEquals(ChannelKind.VOD, movie.kind)
        assertEquals("Films", movie.group)
        assertEquals("/media/201", movie.cmd)
        assertEquals(1999, movie.year)
        assertTrue(movie.stalker)
        val series = results[1]
        assertEquals(ChannelKind.SERIES, series.kind)
        assertEquals("Shows", series.group)
        assertEquals("301", series.seriesId)
        assertEquals(2018, series.year)
        assertNull(series.cmd)

        val requests = mutableListOf<RecordedRequest>()
        repeat(server.requestCount) { requests += server.takeRequest() }
        val lists = requests.filter { it.requestUrl?.queryParameter("action") == "get_ordered_list" }
        assertEquals(2, lists.size)
        assertTrue(lists.all { it.requestUrl?.queryParameter("search") == "Matrix" })
        assertEquals(setOf("vod", "series"), lists.map { it.requestUrl?.queryParameter("type") }.toSet())

        val requestsBeforeLive = server.requestCount
        assertTrue(
            client.search("$base/c/", "00:1A:79:AA:BB:CC", ChannelKind.LIVE, "Matrix").isEmpty(),
        )
        assertTrue(client.search("$base/c/", "00:1A:79:AA:BB:CC", null, "   ").isEmpty())
        assertEquals(requestsBeforeLive, server.requestCount)

        val moviesOnly = client.search("$base/c/", "00:1A:79:AA:BB:CC", ChannelKind.VOD, "Matrix")
        assertEquals(listOf("The Matrix"), moviesOnly.map { it.name })
    }

    @Test
    fun loadLiveOnlyFetchesLiveEndpoints() = runBlocking {
        val base = server.url("/").toString().trimEnd('/')
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl ?: return MockResponse().setResponseCode(400)
                if (url.encodedPath != "/server/load.php") return MockResponse().setResponseCode(404)
                val stype = url.queryParameter("type")
                val action = url.queryParameter("action")
                return when {
                    stype == "stb" && action == "handshake" ->
                        json("""{"js":{"token":"TOKEN123"}}""")
                    stype == "stb" && action == "get_profile" ->
                        json("""{"js":{"id":"42","status":"Active","blocked":"0"}}""")
                    stype == "itv" && action == "get_genres" ->
                        json("""{"js":[{"id":"*","title":"All"},{"id":"1","title":"News"}]}""")
                    stype == "itv" && action == "get_all_channels" -> json(
                        """{"js":{"total_items":2,"max_page_items":10,"data":[""" +
                            """{"id":"101","name":"News HD","tv_genre_id":"1"},""" +
                            """{"id":"102","name":"News SD","tv_genre_id":"1"}]}}""",
                    )
                    else -> MockResponse().setResponseCode(404).setBody("unexpected $stype/$action")
                }
            }
        }

        val result = StalkerClient(HttpFetcher()).loadLive("$base/c/", "00-1a-79-aa-bb-cc") { _, _ -> }

        assertEquals("$base", result.portal)
        assertEquals("00:1A:79:AA:BB:CC", result.mac)
        assertEquals(listOf("News HD", "News SD"), result.channels.map { it.name })
        assertEquals(listOf("News"), result.groups.live)
        assertTrue(result.groups.vod.isEmpty())
        assertTrue(result.groups.series.isEmpty())
        assertEquals(4, server.requestCount)
    }

    @Test
    fun liveCategoriesMapsStreamIdsAndKeepsProviderOrder() = runBlocking {
        val base = server.url("/").toString().trimEnd('/')
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl ?: return MockResponse().setResponseCode(400)
                if (url.encodedPath != "/server/load.php") return MockResponse().setResponseCode(404)
                val stype = url.queryParameter("type")
                val action = url.queryParameter("action")
                return when {
                    stype == "stb" && action == "handshake" ->
                        json("""{"js":{"token":"TOKEN123"}}""")
                    stype == "stb" && action == "get_profile" ->
                        json("""{"js":{"id":"42","status":"Active","blocked":"0"}}""")
                    stype == "itv" && action == "get_genres" -> json(
                        """{"js":[{"id":"*","title":"All"},""" +
                            """{"id":"2","title":"Docs"},{"id":"1","title":"News"}]}""",
                    )
                    stype == "itv" && action == "get_all_channels" -> json(
                        """{"js":{"total_items":3,"max_page_items":10,"data":[""" +
                            """{"id":"101","name":"News HD","tv_genre_id":"1"},""" +
                            """{"id":"102","name":"Docs HD","tv_genre_id":"2"},""" +
                            """{"id":"103","name":"Unknown","tv_genre_id":"999"}]}}""",
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val lookup = StalkerClient(HttpFetcher()).liveCategories(
            "$base/c/",
            "00-1a-79-aa-bb-cc",
        )
        assertTrue(lookup != null)
        lookup!!
        assertEquals("News", lookup.groupByStreamId["101"])
        assertEquals("Docs", lookup.groupByStreamId["102"])
        assertNull(lookup.groupByStreamId["103"])
        assertEquals(listOf("Docs", "News"), lookup.groupOrder)
    }

    @Test
    fun rejectsBlockedOrEmptyProfile() = runBlocking {
        val base = server.url("/").toString().trimEnd('/')
        val profile = AtomicReference("""{"js":{}}""")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl ?: return MockResponse().setResponseCode(400)
                return when (url.queryParameter("action")) {
                    "handshake" -> json("""{"js":{"token":"TOKEN123"}}""")
                    "get_profile" -> json(profile.get())
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val emptyError = failureOf {
            StalkerClient(HttpFetcher()).load(base, "00:1A:79:AA:BB:CC")
        }
        assertTrue(emptyError is StalkerException)

        profile.set("""{"js":{"id":"1","blocked":"1"}}""")
        val blockedError = failureOf {
            StalkerClient(HttpFetcher()).load(base, "00:1A:79:AA:BB:CC")
        }
        assertTrue(blockedError is StalkerException)
        assertTrue(blockedError.message!!.contains("blocked", ignoreCase = true))
    }

    @Test
    fun resolveLinkStripsFfmpegPrefixAndRetriesOnce() = runBlocking {
        val base = server.url("/").toString().trimEnd('/')
        val handshakes = AtomicInteger(0)
        val linkCalls = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl ?: return MockResponse().setResponseCode(400)
                return when (url.queryParameter("action")) {
                    "handshake" -> {
                        handshakes.incrementAndGet()
                        json("""{"js":{"token":"TOKEN123"}}""")
                    }
                    "create_link" -> {
                        val call = linkCalls.incrementAndGet()
                        if (call == 1) {
                            json("""{"js":{"error":"expired"}}""")
                        } else {
                            json("""{"js":{"cmd":"ffmpeg http://cdn.test/live/101.m3u8"}}""")
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val client = StalkerClient(HttpFetcher())
        val link = client.resolveLink(
            "$base",
            "00:1A:79:AA:BB:CC",
            ChannelKind.LIVE,
            "http://localhost/ch/101",
        )

        assertEquals("http://cdn.test/live/101.m3u8", link)
        assertEquals(2, handshakes.get())
        assertEquals(2, linkCalls.get())

        val requests = mutableListOf<RecordedRequest>()
        repeat(server.requestCount) { requests += server.takeRequest() }
        val createLinks = requests.filter { it.requestUrl?.queryParameter("action") == "create_link" }
        assertEquals(2, createLinks.size)
        assertTrue(createLinks.all { it.requestUrl?.queryParameter("type") == "itv" })
        assertTrue(createLinks.all { it.requestUrl?.queryParameter("cmd") == "http://localhost/ch/101" })

        val requestCountBeforeInvalid = server.requestCount
        val badKind = failureOf {
            client.resolveLink("$base", "00:1A:79:AA:BB:CC", "bogus", "http://localhost/ch/101")
        }
        assertTrue(badKind is StalkerException)
        val emptyCmd = failureOf {
            client.resolveLink("$base", "00:1A:79:AA:BB:CC", ChannelKind.LIVE, "   ")
        }
        assertTrue(emptyCmd is StalkerException)
        assertEquals(requestCountBeforeInvalid, server.requestCount)
    }

    @Test
    fun resolveLinkRetriesTransientPortalFailuresTwice() = runBlocking {
        val base = server.url("/").toString().trimEnd('/')
        val handshakes = AtomicInteger(0)
        val linkCalls = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl ?: return MockResponse().setResponseCode(400)
                return when (url.queryParameter("action")) {
                    "handshake" -> {
                        handshakes.incrementAndGet()
                        json("""{"js":{"token":"TOKEN123"}}""")
                    }
                    "create_link" -> {
                        if (linkCalls.incrementAndGet() <= 2) {
                            MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START)
                        } else {
                            json("""{"js":{"cmd":"ffmpeg http://cdn.test/live/101.m3u8"}}""")
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val client = StalkerClient(HttpFetcher())
        val link = client.resolveLink(
            "$base",
            "00:1A:79:AA:BB:CC",
            ChannelKind.LIVE,
            "http://localhost/ch/101",
        )

        assertEquals("http://cdn.test/live/101.m3u8", link)
        assertEquals(3, linkCalls.get())
        assertEquals(3, handshakes.get())
    }

    @Test
    fun reusesCachedTokenAcrossResolveCalls() = runBlocking {
        val base = server.url("/").toString().trimEnd('/')
        val handshakes = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl ?: return MockResponse().setResponseCode(400)
                return when (url.queryParameter("action")) {
                    "handshake" -> {
                        handshakes.incrementAndGet()
                        json("""{"js":{"token":"TOKEN123"}}""")
                    }
                    "create_link" -> json("""{"js":{"cmd":"auto http://cdn.test/vod/201.mp4"}}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val client = StalkerClient(HttpFetcher())
        val first = client.resolveLink("$base", "00:1A:79:AA:BB:CC", ChannelKind.VOD, "/media/201")
        val second = client.resolveLink("$base", "00:1A:79:AA:BB:CC", ChannelKind.VOD, "/media/201")

        assertEquals("http://cdn.test/vod/201.mp4", first)
        assertEquals("http://cdn.test/vod/201.mp4", second)
        assertEquals(1, handshakes.get())
    }

    @Test
    fun loadSeasonsMapsSeasonCmdAndEpisodes() = runBlocking {
        val base = server.url("/").toString().trimEnd('/')
        val seriesRequests = mutableListOf<RecordedRequest>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl ?: return MockResponse().setResponseCode(400)
                if (url.encodedPath != "/server/load.php") return MockResponse().setResponseCode(404)
                val stype = url.queryParameter("type")
                val action = url.queryParameter("action")
                return when {
                    stype == "stb" && action == "handshake" ->
                        json("""{"js":{"token":"TOKEN123"}}""")
                    stype == "series" && action == "get_ordered_list" -> {
                        seriesRequests += request
                        json(
                            """{"js":{"total_items":2,"max_page_items":10,"data":[""" +
                                """{"id":"6461:1","name":"Season 1","cmd":"c2Vhc29uMQ==","series":[1,2,3]},""" +
                                """{"id":"6461:2","name":"Season 2","cmd":"c2Vhc29uMg==","series":[1,2]}]}}"""
                        )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val client = StalkerClient(HttpFetcher())
        val seasons = client.loadSeasons("$base/c/", "00-1a-79-aa-bb-cc", "6461:6461")

        assertEquals(
            listOf(
                StalkerSeason(number = 1, cmd = "c2Vhc29uMQ==", episodes = listOf(1, 2, 3)),
                StalkerSeason(number = 2, cmd = "c2Vhc29uMg==", episodes = listOf(1, 2)),
            ),
            seasons,
        )
        val request = seriesRequests.single()
        assertEquals("6461:6461", request.requestUrl?.queryParameter("movie_id"))
        assertEquals("0", request.requestUrl?.queryParameter("season_id"))
        assertEquals("0", request.requestUrl?.queryParameter("episode_id"))
        assertEquals("1", request.requestUrl?.queryParameter("p"))
    }

    @Test
    fun resolveSeriesEpisodeLinkUsesVodCreateLinkWithEpisodeNumber() = runBlocking {
        val base = server.url("/").toString().trimEnd('/')
        val createLinks = mutableListOf<RecordedRequest>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl ?: return MockResponse().setResponseCode(400)
                return when (url.queryParameter("action")) {
                    "handshake" -> json("""{"js":{"token":"TOKEN123"}}""")
                    "create_link" -> {
                        createLinks += request
                        json("""{"js":{"cmd":"ffmpeg http://cdn.test/series/6461-s1e2.mp4"}}""")
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val client = StalkerClient(HttpFetcher())
        val link = client.resolveLink(
            "$base",
            "00:1A:79:AA:BB:CC",
            ChannelKind.SERIES,
            "c2Vhc29uMQ==",
            episode = 2,
        )

        assertEquals("http://cdn.test/series/6461-s1e2.mp4", link)
        val request = createLinks.single()
        assertEquals("vod", request.requestUrl?.queryParameter("type"))
        assertEquals("c2Vhc29uMQ==", request.requestUrl?.queryParameter("cmd"))
        assertEquals("2", request.requestUrl?.queryParameter("series"))
    }
}
