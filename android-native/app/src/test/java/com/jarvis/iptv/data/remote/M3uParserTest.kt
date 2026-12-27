package com.jarvis.iptv.data.remote

import com.jarvis.iptv.data.model.ChannelKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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

    @Test fun idsAreStableAndDuplicatesGetSuffix() {
        val p = "#EXTINF:-1,Dup\nhttp://e/1\n#EXTINF:-1,Dup\nhttp://e/1"
        val a = M3uParser.parse(p)
        val b = M3uParser.parse(p)
        assertEquals(a.map { it.id }, b.map { it.id })
        assertNotEquals(a[0].id, a[1].id)
        assertTrue(a[1].id.endsWith("-1"))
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
