package com.jarvis.iptv.data.subtitles

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SubtitleRepositoryTest {
    private lateinit var server: MockWebServer
    private lateinit var dir: File
    private lateinit var repository: SubtitleRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        dir = Files.createTempDirectory("jarvis-subtitle-repo").toFile()
        val client = OpenSubtitlesClient(
            baseUrl = server.url("/").toString().trimEnd('/'),
            userAgent = "JarvisIPTV/test",
            client = OkHttpClient.Builder().build(),
        )
        repository = SubtitleRepository(SubtitleCache(dir), client)
    }

    @After
    fun tearDown() {
        server.shutdown()
        dir.deleteRecursively()
    }

    private fun gzip(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        return out.toByteArray()
    }

    private fun searchJson(downloadUrl: String): String =
        """[{"IDSubtitleFile":"7","SubFileName":"film.srt","MovieReleaseName":"Film.Test.2020.WEB-DL","MovieName":"Film Test","MovieYear":"2020","SubDownloadsCnt":"220","SubFormat":"srt","SubDownloadLink":"$downloadUrl","SubLanguageID":"rum","LanguageName":"Romanian"}]"""

    @Test
    fun autoPickDownloadsDecodesCachesAndReusesCache() = runBlocking {
        val srt = "1\n00:00:01,000 --> 00:00:02,000\nBună ziua\n"
        val downloadUrl = server.url("/dl/7.gz").toString()
        server.enqueue(MockResponse().setResponseCode(200).setBody(searchJson(downloadUrl)))
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(gzip(srt))))
        val query = SubtitleQuery(title = "Film Test", year = 2020, listId = "list-a")
        val first = repository.autoPick(query).getOrThrow()
        assertTrue(first != null && first.exists())
        assertEquals(srt, first!!.readText(Charsets.UTF_8))
        val searchRequest = server.takeRequest()
        assertEquals("/search/sublanguageid-rum/query-film%20test", searchRequest.requestUrl!!.encodedPath)
        val downloadRequest = server.takeRequest()
        assertEquals("/dl/7.gz", downloadRequest.requestUrl!!.encodedPath)

        server.enqueue(MockResponse().setResponseCode(200).setBody(searchJson(downloadUrl)))
        val second = repository.autoPick(query).getOrThrow()
        assertEquals(first.absolutePath, second?.absolutePath)
        assertEquals(3, server.requestCount)
        val secondSearch = server.takeRequest()
        assertEquals("/search/sublanguageid-rum/query-film%20test", secondSearch.requestUrl!!.encodedPath)
    }

    @Test
    fun autoPickReturnsNullWithoutDownloadWhenNoConfidentMatch() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """[{"IDSubtitleFile":"8","SubFileName":"other.srt","MovieName":"Completely Other Movie","MovieYear":"1990","SubDownloadsCnt":"5","SubDownloadLink":"${server.url("/dl/8.gz")}","SubLanguageID":"rum","SubFormat":"srt"}]""",
            ),
        )
        val result = repository.autoPick(SubtitleQuery(title = "Film Test", year = 2020))
        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun searchFailurePropagatesFromAutoPick() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500))
        val result = repository.autoPick(SubtitleQuery(title = "Film Test"))
        assertTrue(result.isFailure)
    }
}
