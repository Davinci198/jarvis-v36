package com.jarvis.iptv.data.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpgSourceTest {
    @Test
    fun m3uHeaderExtractsAndDeduplicatesEpgUrls() {
        val content = """
            #EXTM3U url-tvg="http://epg.test/a.xml, http://epg.test/b.xml" x-tvg-url="http://epg.test/c.xml"
            #EXTINF:-1 tvg-id="pro.ro",Pro TV
            http://list.test/live/pro.m3u8
        """.trimIndent()

        assertEquals(
            listOf(
                "http://epg.test/a.xml",
                "http://epg.test/b.xml",
                "http://epg.test/c.xml",
            ),
            M3uEpgHeader.parse(content),
        )
    }

    @Test
    fun m3uHeaderIgnoresMissingOrInvalidUrls() {
        assertTrue(M3uEpgHeader.parse("#EXTINF:-1,No Header\nhttp://x").isEmpty())
        assertTrue(M3uEpgHeader.parse("#EXTM3U url-tvg=\"ftp://bad/a.xml\"").isEmpty())
        assertEquals(
            listOf("https://epg.test/a.xml"),
            M3uEpgHeader.parse("#EXTM3U url-tvg=\"https://epg.test/a.xml ftp://bad\""),
        )
    }

    @Test
    fun xtreamXmltvUrlEncodesCredentialsAndNormalizesHost() {
        assertEquals(
            "http://example.test/xmltv.php?username=user%20name&password=p%26ss",
            EpgSourceUrls.xtreamXmltvUrl("example.test", "user name", "p&ss"),
        )
        assertEquals(
            "https://example.test:8443/xmltv.php?username=u&password=p",
            EpgSourceUrls.xtreamXmltvUrl("https://example.test:8443/", "u", "p"),
        )
    }

    @Test
    fun combineEpgUrlsPrefersManualUrlAndFiltersInvalidDuplicates() {
        assertEquals(
            listOf("https://manual.test/epg.xml", "https://header.test/a.xml"),
            EpgSourceUrls.combineEpgUrls(
                manual = " https://manual.test/epg.xml ",
                embedded = listOf(
                    "ftp://bad.test/a.xml",
                    "https://header.test/a.xml",
                    "https://manual.test/epg.xml",
                ),
            ),
        )
        assertEquals(
            listOf("https://header.test/a.xml"),
            EpgSourceUrls.combineEpgUrls(manual = "not-a-url", embedded = listOf("https://header.test/a.xml")),
        )
        assertTrue(EpgSourceUrls.combineEpgUrls(manual = null, embedded = emptyList()).isEmpty())
    }

    @Test
    fun m3uHeaderParsesUnquotedEpgUrls() {
        assertEquals(
            listOf("http://epg.test/unquoted.xml"),
            M3uEpgHeader.parse("#EXTM3U url-tvg=http://epg.test/unquoted.xml"),
        )
        assertEquals(
            listOf("http://epg.test/a.xml", "https://epg.test/b.xml"),
            M3uEpgHeader.parse("#EXTM3U x-tvg-url=http://epg.test/a.xml tvg-url='https://epg.test/b.xml'"),
        )
    }

    @Test
    fun m3uDiscoveryDerivesXtreamXmltvFromGetPhpUrl() {
        assertEquals(
            "http://portal.test:8080/xmltv.php?username=user%20name&password=p%26ss",
            M3uEpgDiscovery.xtreamFromPlaylistUrl(
                "http://portal.test:8080/get.php?username=user%20name&password=p%26ss&type=m3u_plus",
            ),
        )
        assertEquals(
            "http://portal.test/iptv/xmltv.php?username=u&password=p",
            M3uEpgDiscovery.xtreamFromPlaylistUrl("http://portal.test/iptv/get.php?username=u&password=p"),
        )
        assertNull(M3uEpgDiscovery.xtreamFromPlaylistUrl("http://portal.test/list.m3u?username=u&password=p"))
        assertNull(M3uEpgDiscovery.xtreamFromPlaylistUrl("http://portal.test/get.php?username=u"))
    }

    @Test
    fun m3uDiscoveryDerivesXtreamXmltvFromChannelUrls() {
        assertEquals(
            "http://stream.test:8080/xmltv.php?username=us%20er&password=p%2Fss",
            M3uEpgDiscovery.xtreamFromChannelUrls(
                sequenceOf(
                    "https://cdn.test/logo.png",
                    "http://stream.test:8080/live/us%20er/p%2Fss/123.ts",
                ),
            ),
        )
        assertEquals(
            "http://stream.test/iptv/xmltv.php?username=u&password=p",
            M3uEpgDiscovery.xtreamFromChannelUrls(
                sequenceOf("http://stream.test/iptv/series/u/p/55.mp4"),
            ),
        )
        assertNull(
            M3uEpgDiscovery.xtreamFromChannelUrls(
                sequenceOf("http://stream.test/other/u/p/123.ts"),
            ),
        )
    }

    @Test
    fun m3uDiscoveryCombinesEmbeddedAndXtreamAndProbesOnlyWhenEmpty() {
        assertEquals(
            listOf(
                "https://header.test/a.xml",
                "http://portal.test/xmltv.php?username=u&password=p",
                "http://stream.test/xmltv.php?username=u2&password=p2",
            ),
            M3uEpgDiscovery.discover(
                playlistUrl = "http://portal.test/get.php?username=u&password=p",
                channelUrls = listOf("http://stream.test/live/u2/p2/1.ts"),
                embedded = listOf("https://header.test/a.xml"),
            ),
        )
        assertEquals(
            listOf(
                "http://probe.test/iptv/epg.xml",
                "http://probe.test/iptv/xmltv.xml",
                "http://probe.test/iptv/epg.xml.gz",
            ),
            M3uEpgDiscovery.discover(
                playlistUrl = "http://probe.test/iptv/list.m3u",
                channelUrls = emptyList(),
                embedded = emptyList(),
            ),
        )
        assertEquals(
            listOf("http://header.test/a.xml"),
            M3uEpgDiscovery.discover(
                playlistUrl = "http://probe.test/list.m3u",
                channelUrls = emptyList(),
                embedded = listOf("http://header.test/a.xml"),
            ),
        )
    }

    @Test
    fun normalizeTvgIdAndStalkerRawId() {
        assertEquals("pro.ro", EpgSourceUrls.normalizeTvgId("  Pro.RO "))
        assertNull(EpgSourceUrls.normalizeTvgId(""))
        assertNull(EpgSourceUrls.normalizeTvgId(null))
        assertEquals("42", EpgSourceUrls.stalkerRawChannelId("stalker-live-42"))
        assertEquals("abc", EpgSourceUrls.stalkerRawChannelId("abc"))
    }
}
