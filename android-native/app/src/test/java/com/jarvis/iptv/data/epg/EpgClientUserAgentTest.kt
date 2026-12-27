package com.jarvis.iptv.data.epg

import com.jarvis.iptv.data.remote.STALKER_UA
import com.jarvis.iptv.data.settings.UserAgentConfig
import com.jarvis.iptv.data.settings.UserAgentPreset
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class EpgClientUserAgentTest {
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

    @Test
    fun appliesSelectedUserAgentWithoutOverridingMagHeaders() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("#EXTM3U\n"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("#EXTM3U\n"))
        val client = EpgClient(
            userAgentProvider = { UserAgentConfig.requestUserAgent(UserAgentPreset.VLC) },
        )
        val url = server.url("/playlist.m3u").toString()

        client.fetchPlaylistEpgUrls(url, null)
        client.fetchPlaylistEpgUrls(url, "00:1A:79:AA:BB:CC")

        val first = server.takeRequest()
        val second = server.takeRequest()
        assertEquals(UserAgentConfig.VLC_UA, first.getHeader("User-Agent"))
        assertEquals(STALKER_UA, second.getHeader("User-Agent"))
    }
}
