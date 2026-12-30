package com.jarvis.iptv.data.remote

import com.jarvis.iptv.data.model.ChannelKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uParserTest {
    @Test fun extinfWithoutCommaUsesTvgName() {
        val c = M3uParser.parse("#EXTINF:-1 tvg-id=\"x\" tvg-name=\"Fallback Name\" group-title=\"News\",\nhttp://e/1")
        assertEquals("Fallback Name", c.single().name)
        assertEquals("News", c.single().group)
        assertEquals(ChannelKind.LIVE, c.single().kind)
    }

    @Test fun attributesAreCaseInsensitiveAndAcceptSingleQuotesAndBom() {
        val c = M3uParser.parse("\uFEFF  #EXTINF:-1 TVG-ID='x' Group-Title='News',Fallback\nhttp://e/1")
        assertEquals("Fallback", c.single().name)
        assertEquals("News", c.single().group)
        assertEquals("x", c.single().tvgId)
    }

    @Test fun nameWithCommaAndQuotesIsKept() {
        val c = M3uParser.parse("#EXTINF:-1 tvg-logo=\"http://l/a,b.png\",Channel, HD\nhttp://e/2")
        assertEquals("Channel, HD", c.single().name)
        assertEquals("http://l/a,b.png", c.single().logo)
    }

    @Test fun extgrpBeforeAndAfterExtinf() {
        val c = M3uParser.parse("#EXTGRP:Docs\n#EXTINF:-1,One\nhttp://e/1\n#EXTINF:-1,Two\n#EXTGRP:News\nhttp://e/2")
        assertEquals("Docs", c[0].group)
        assertEquals("News", c[1].group)
    }

    @Test fun detectKindUsesWholeWordsAndExtensions() {
        assertEquals(ChannelKind.LIVE, M3uParser.detectKind("Discovery", "http://e/live/1"))
        assertEquals(ChannelKind.VOD, M3uParser.detectKind("Movies", "http://e/1"))
        assertEquals(ChannelKind.SERIES, M3uParser.detectKind("TV Shows", "http://e/1"))
        assertEquals(ChannelKind.VOD, M3uParser.detectKind("", "http://e/movie.mp4?x=1"))
    }

    @Test fun detectsRomanianProviderGroupsAndEpisodeNames() {
        assertEquals(ChannelKind.VOD, M3uParser.detectKind("Filme 4K", "http://e/u/p/1.mp4"))
        assertEquals(ChannelKind.VOD, M3uParser.detectKind("Filme 2024", "http://e/u/p/2"))
        assertEquals(ChannelKind.SERIES, M3uParser.detectKind("Serialul Pro ", "http://e/u/p/3.mp4"))
        assertEquals(ChannelKind.SERIES, M3uParser.detectKind("Serial La casa de Papel", "http://e/u/p/4.mp4"))
        assertEquals(ChannelKind.SERIES, M3uParser.detectKind("Black Doves", "http://e/u/p/5.mkv", "Black Doves S01 E01"))
    }

    @Test fun trimsGroupTitleWhitespace() {
        val c = M3uParser.parse("#EXTINF:-1 group-title=\"Romania \",One\nhttp://e/1")
        assertEquals("Romania", c.single().group)
    }

    @Test
    fun duplicateChannelsAreRemovedAndIdsStayStable() {
        val p = """
            #EXTINF:-1 group-title="News",One
            http://e/1
            #EXTINF:-1 group-title="News",One
            http://e/1
            #EXTINF:-1 group-title="Docs",Two
            http://e/2
        """.trimIndent()
        val a = M3uParser.parse(p)
        val b = M3uParser.parse(p)
        assertEquals(listOf("One", "Two"), a.map { it.name })
        assertEquals(a.map { it.id }, b.map { it.id })
        assertEquals(1, a.count { it.name == "One" })
    }

    @Test
    fun macPlayLinksAreParsedAndDeduplicatedByStream() {
        val first = "http://portal.test:8080/play/live.php?mac=00-1a-79-8e-d8-a8&stream=375215&extension=ts&play_token=TOKEN_A"
        val duplicate = "http://portal.test:8080/play/live.php?mac=00:1A:79:8E:D8:A8&stream=375215&extension=m3u8&play_token=TOKEN_B"
        val another = "http://portal.test:8080/play/live.php?mac=00:1A:79:8E:D8:A8&stream=375216&extension=ts&play_token=TOKEN_C"
        val movie = "http://portal.test:8080/play/movie.php?mac=00:1A:79:8E:D8:A8&stream=375830.mp4&play_token=TOKEN_D&type=movie"
        val p = """
            #EXTINF:-1 group-title="[RO] Filme HD 24/7",Christmas Magic HD
            $first
            #EXTINF:-1 group-title="[RO] Altele",Christmas Magic HD
            $duplicate
            #EXTINF:-1 group-title="[RO] Altele",Another
            $another
            #EXTINF:-1,Ballerina (2016)
            $movie
        """.trimIndent()

        assertEquals(
            MacPlayLink(
                portal = "http://portal.test:8080",
                mac = "00:1A:79:8E:D8:A8",
                kind = ChannelKind.LIVE,
                streamKey = "375215",
            ),
            M3uParser.parseMacPlayLink(first),
        )
        assertEquals("375830", M3uParser.parseMacPlayLink(movie)?.streamKey)

        val channels = M3uParser.parse(p)
        assertEquals(3, channels.size)
        val live = channels[0]
        assertEquals("Christmas Magic HD", live.name)
        assertEquals(first, live.url)
        assertEquals("[RO] Filme HD 24/7", live.group)
        assertEquals(ChannelKind.LIVE, live.kind)
        assertEquals("Another", channels[1].name)
        assertEquals(ChannelKind.LIVE, channels[1].kind)
        assertEquals("Ballerina (2016)", channels[2].name)
        assertEquals(ChannelKind.VOD, channels[2].kind)
    }

    @Test
    fun macPlayLinkKindsFollowPortalPathAndQuery() {
        assertEquals(
            ChannelKind.LIVE,
            M3uParser.detectKind(
                "[RO] Filme HD 24/7",
                "http://portal.test/play/live.php?mac=00:1A:79:8E:D8:A8&stream=1",
            ),
        )
        assertEquals(
            ChannelKind.VOD,
            M3uParser.detectKind(
                "News",
                "http://portal.test/play/movie.php?mac=00:1A:79:8E:D8:A8&stream=2.mp4&type=movie",
            ),
        )
        assertEquals(
            ChannelKind.SERIES,
            M3uParser.detectKind(
                "News",
                "http://portal.test/play/movie.php?mac=00:1A:79:8E:D8:A8&stream=3.mp4&type=series",
            ),
        )
        assertEquals(
            ChannelKind.SERIES,
            M3uParser.detectKind(
                "News",
                "http://portal.test/play/series.php?mac=00:1A:79:8E:D8:A8&stream=4",
            ),
        )
        assertNull(
            M3uParser.parseMacPlayLink(
                "http://portal.test/play/live.php?mac=bad&stream=1",
            ),
        )
        assertNull(
            M3uParser.parseMacPlayLink(
                "http://portal.test/get.php?mac=00:1A:79:8E:D8:A8&stream=1",
            ),
        )
    }

    @Test
    fun macPortalUrlRecognizesRootAndPortalPathsButNotPlaylistPaths() {
        assertTrue(M3uParser.isMacPortalUrl("http://portal.test:8080"))
        assertTrue(M3uParser.isMacPortalUrl("http://portal.test:8080/"))
        assertTrue(M3uParser.isMacPortalUrl("http://portal.test:8080/c/"))
        assertTrue(M3uParser.isMacPortalUrl("http://portal.test:8080/portal.php"))
        assertTrue(M3uParser.isMacPortalUrl("http://portal.test:8080/server/load.php"))
        assertFalse(M3uParser.isMacPortalUrl("http://portal.test:8080/playlist.m3u"))
        assertFalse(M3uParser.isMacPortalUrl("http://portal.test:8080/get.php?type=m3u"))
    }

    @Test fun bomAndCrlfAreNormalized() {
        val c = M3uParser.parse("\uFEFF#EXTINF:-1,Bom\r\nhttp://e/1\r\n")
        assertEquals(1, c.size)
        assertEquals("Bom", c.single().name)
        assertEquals("http://e/1", c.single().url)
    }

    @Test fun missingNameFallsBackToUnknown() {
        val c = M3uParser.parse("#EXTINF:-1\nhttp://e/1")
        assertEquals("Unknown", c.single().name)
    }
}
