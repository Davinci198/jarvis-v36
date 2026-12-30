package com.jarvis.iptv.data.subtitles

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpenSubtitlesClientTest {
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

    private fun client(): OpenSubtitlesClient = OpenSubtitlesClient(
        baseUrl = server.url("/").toString().trimEnd('/'),
        userAgent = "JarvisIPTV/test",
        client = OkHttpClient.Builder().build(),
    )

    @Test
    fun searchUrlBuildsLegacyPathForMoviesAndSeries() {
        val client = client()
        val movie = SubtitleQuery(title = "Film Test", year = 2020)
        assertEquals(
            "${client.searchUrl(movie).substringBefore("/search")}/search/sublanguageid-rum/query-film%20test",
            client.searchUrl(movie),
        )
        val series = SubtitleQuery(title = "Ștefan Test", season = 2, episode = 5)
        assertEquals(
            "${client.searchUrl(series).substringBefore("/search")}/search/sublanguageid-rum/query-stefan%20test/season-2/episode-5",
            client.searchUrl(series),
        )
        assertEquals("rum", OpenSubtitlesClient.legacyLanguageId("ro"))
        assertEquals("JarvisIPTV/1.2.3", OpenSubtitlesClient.userAgentFor("1.2.3"))
    }

    @Test
    fun searchUrlUsesImdbCodeInsteadOfTitleWhenAvailable() {
        val client = client()
        val byImdb = SubtitleQuery(
            title = "Charmed",
            year = 2018,
            season = 4,
            episode = 1,
            imdbId = "tt6394324",
        )
        val url = client.searchUrl(byImdb)
        assertEquals(
            "${client.searchUrl(byImdb).substringBefore("/search")}/search/sublanguageid-rum/imdbid-6394324/season-4/episode-1",
            url,
        )
        assertTrue(!url.contains("/query-"))

        val invalidImdb = SubtitleQuery(
            title = "Charmed",
            season = 4,
            episode = 1,
            imdbId = "not-an-id",
        )
        assertTrue(client.searchUrl(invalidImdb).contains("/query-charmed/season-4/episode-1"))
    }

    @Test
    fun parseSearchResponseFiltersNonRomanianAndMalformedEntries() {
        val body = """
            [
              {"IDSubtitleFile":"111","SubFileName":"film.srt","MovieReleaseName":"Film.Test.2020.WEB-DL",
               "MovieName":"Film Test","MovieYear":"2020","SeriesSeason":"0","SeriesEpisode":"0",
               "SubDownloadsCnt":"150","SubFormat":"srt","SubDownloadLink":"https://dl.example/111.gz",
               "SubLanguageID":"rum","LanguageName":"Romanian"},
              {"IDSubtitleFile":"222","SubFileName":"eng.srt","MovieReleaseName":"Film.Test.2020",
               "MovieName":"Film Test","MovieYear":"2020","SubDownloadsCnt":"900",
               "SubFormat":"srt","SubDownloadLink":"https://dl.example/222.gz",
               "SubLanguageID":"eng","LanguageName":"English"},
              {"IDSubtitleFile":"333","MovieName":"No Link","SubLanguageID":"rum","SubDownloadLink":""},
              {"IDSubtitleFile":"444","MovieName":"Higher","MovieYear":"2020","SubDownloadsCnt":"5000",
               "SubLanguageID":"rum","SubDownloadLink":"https://dl.example/444.gz"},
              {"IDSubtitleFile":"555","MovieName":"Bad Scheme","SubLanguageID":"rum","SubDownloadLink":"ftp://dl/555.gz"}
            ]
        """.trimIndent()
        val results = client().parseSearchResponse(body)
        assertEquals(listOf("444", "111"), results.map { it.id })
        val first = results.last()
        assertEquals("Film Test", first.movieName)
        assertEquals(2020, first.year)
        assertEquals(150, first.downloads)
        assertEquals("rum", first.language)
        assertEquals("film.srt", first.fileName)
        assertTrue(client().parseSearchResponse("not json").isEmpty())
        assertTrue(client().parseSearchResponse("{}").isEmpty())
    }

    @Test
    fun searchCallsMockServerWithUserAgent() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """[{"IDSubtitleFile":"7","MovieName":"Film Test","MovieYear":"2020","SubDownloadsCnt":"12","SubDownloadLink":"https://dl.example/7.gz","SubLanguageID":"rum","SubFormat":"srt","SubFileName":"7.srt","MovieReleaseName":"Film Test 2020"}]""",
            ),
        )
        val results = client().search(SubtitleQuery(title = "Film Test", year = 2020)).getOrThrow()
        assertEquals(listOf("7"), results.map { it.id })
        val request = server.takeRequest()
        assertNotNull(request.requestUrl)
        assertEquals("/search/sublanguageid-rum/query-film%20test", request.requestUrl!!.encodedPath)
        assertEquals("JarvisIPTV/test", request.getHeader("User-Agent"))
    }

    @Test
    fun searchByImdbCodeRequestsImdbEndpoint() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """[{"IDSubtitleFile":"1957771117","MovieName":"Charmed","MovieYear":"2022","SeriesSeason":"4","SeriesEpisode":"1","SubDownloadsCnt":"212","SubDownloadLink":"https://dl.example/1957771117.gz","SubLanguageID":"rum","SubFormat":"srt","SubFileName":"charmed.srt","MovieReleaseName":"Charmed.S04E01.1080p"}]""",
            ),
        )
        val results = client().search(
            SubtitleQuery(
                title = "Charmed",
                year = 2018,
                season = 4,
                episode = 1,
                imdbId = "tt6394324",
            ),
        ).getOrThrow()
        assertEquals(listOf("1957771117"), results.map { it.id })
        val request = server.takeRequest()
        assertEquals(
            "/search/sublanguageid-rum/imdbid-6394324/season-4/episode-1",
            request.requestUrl!!.encodedPath,
        )
    }

    @Test
    fun searchFailureReturnsResultFailure() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503).setBody("unavailable"))
        val result = client().search(SubtitleQuery(title = "Film Test"))
        assertTrue(result.isFailure)
    }

    @Test
    fun downloadFetchesRawBytes() = runBlocking {
        val payload = byteArrayOf(0x1f, 0x8b.toByte(), 0x08, 0x00, 0x01, 0x02)
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(payload)))
        val target = SubtitleSearchResult(
            id = "7",
            fileName = "7.srt",
            releaseName = "Film Test",
            movieName = "Film Test",
            downloadUrl = server.url("/dl/7.gz").toString(),
            language = "rum",
        )
        val bytes = client().download(target).getOrThrow()
        assertArrayEquals(payload, bytes)
        assertEquals("JarvisIPTV/test", server.takeRequest().getHeader("User-Agent"))
    }
}
