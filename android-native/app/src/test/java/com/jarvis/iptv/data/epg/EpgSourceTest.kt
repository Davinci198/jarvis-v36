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
    fun normalizeTvgIdAndStalkerRawId() {
        assertEquals("pro.ro", EpgSourceUrls.normalizeTvgId("  Pro.RO "))
        assertNull(EpgSourceUrls.normalizeTvgId(""))
        assertNull(EpgSourceUrls.normalizeTvgId(null))
        assertEquals("42", EpgSourceUrls.stalkerRawChannelId("stalker-live-42"))
        assertEquals("abc", EpgSourceUrls.stalkerRawChannelId("abc"))
    }
}
