package com.jarvis.iptv.data.remote

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
    fun urlPathKindOverridesGroupTitle() {
        assertEquals(
            ChannelKind.LIVE,
            M3uParser.detectKind("Canale cu Filme", "http://gold.test/live/user/pass/100.ts"),
        )
        assertEquals(
            ChannelKind.LIVE,
            M3uParser.detectKind("Desene Animate", "http://gold.test/live/user/pass/101.ts"),
        )
        assertEquals(
            ChannelKind.VOD,
            M3uParser.detectKind("Seriale", "http://gold.test/movie/user/pass/200.mkv"),
        )
        assertEquals(
            ChannelKind.SERIES,
            M3uParser.detectKind("Filme", "http://gold.test/series/user/pass/300.mp4"),
        )
        assertEquals(
            ChannelKind.LIVE,
            M3uParser.detectKind("Canale cu Filme", "http://gold.test/iptv/live/user/pass/102.ts"),
        )
    }

    @Test
    fun sameUrlIsKeptInDifferentGroupsButDeduplicatedInSameGroup() {
        val p = """
            #EXTINF:-1 group-title="Romania",PRO TV
            http://gold.test/live/u/p/1.ts
            #EXTINF:-1 group-title="Canale Generale",PRO TV
            http://gold.test/live/u/p/1.ts
            #EXTINF:-1 group-title="Romania",PRO TV duplicate
            http://gold.test/live/u/p/1.ts#fragment
        """.trimIndent()

        val channels = M3uParser.parse(p)
        assertEquals(listOf("Romania", "Canale Generale"), channels.map { it.group })
        assertEquals(2, channels.map { it.id }.distinct().size)
        assertEquals(ChannelKind.LIVE, channels[0].kind)
        assertEquals(ChannelKind.LIVE, channels[1].kind)
    }

    @Test
    fun chaoticMoviesAreSortedAlphabeticallyAndDuplicatesAreKept() {
        val p = """
            #EXTINF:-1 group-title="Filme",Zebra (2020)
            http://gold.test/movie/u/p/4.mkv
            #EXTINF:-1 group-title="Filme",Alpha (2019)
            http://gold.test/movie/u/p/1.mkv
            #EXTINF:-1 group-title="Filme",Beta (2021)
            http://gold.test/movie/u/p/3.mkv
            #EXTINF:-1 group-title="Filme",Alpha (2019)
            http://gold.test/movie/u/p/2.mkv
        """.trimIndent()

        val movies = M3uParser.parse(p)
        assertEquals(
            listOf("Alpha (2019)", "Alpha (2019)", "Beta (2021)", "Zebra (2020)"),
            movies.map { it.name },
        )
        assertEquals(
            listOf(
                "http://gold.test/movie/u/p/1.mkv",
                "http://gold.test/movie/u/p/2.mkv",
                "http://gold.test/movie/u/p/3.mkv",
                "http://gold.test/movie/u/p/4.mkv",
            ),
            movies.map { it.url },
        )
    }

    @Test
    fun movieSortIgnoresLeadingPunctuationAndDiacritics() {
        val p = """
            #EXTINF:-1 group-title="Filme","Wuthering Heights" (2026)
            http://gold.test/movie/u/p/1.mkv
            #EXTINF:-1 group-title="Filme",Șapte (2024)
            http://gold.test/movie/u/p/2.mkv
            #EXTINF:-1 group-title="Filme",Zebra (2020)
            http://gold.test/movie/u/p/3.mkv
            #EXTINF:-1 group-title="Filme",#Selfie (2016)
            http://gold.test/movie/u/p/4.mkv
            #EXTINF:-1 group-title="Filme",Întregalde (2021)
            http://gold.test/movie/u/p/5.mkv
            #EXTINF:-1 group-title="Filme",Alpha (2019)
            http://gold.test/movie/u/p/6.mkv
        """.trimIndent()

        assertEquals(
            listOf(
                "Alpha (2019)",
                "Întregalde (2021)",
                "Șapte (2024)",
                "#Selfie (2016)",
                "\"Wuthering Heights\" (2026)",
                "Zebra (2020)",
            ),
            M3uParser.parse(p).map { it.name },
        )
    }

    @Test
    fun alreadySortedMoviesKeepProviderOrder() {
        val p = """
            #EXTINF:-1 group-title="Filme",Alpha (2019)
            http://gold.test/movie/u/p/1.mkv
            #EXTINF:-1 group-title="Filme",Beta (2021)
            http://gold.test/movie/u/p/2.mkv
            #EXTINF:-1 group-title="Filme",Zebra (2020)
            http://gold.test/movie/u/p/3.mkv
        """.trimIndent()

        val names = M3uParser.parse(p).map { it.name }
        assertEquals(listOf("Alpha (2019)", "Beta (2021)", "Zebra (2020)"), names)
    }

    @Test
    fun seriesAreGroupedByShowAndOrderedBySeasonAndEpisode() {
        val p = """
            #EXTINF:-1 group-title="Seriale",Beta Show S02 E02
            http://gold.test/series/u/p/5.mp4
            #EXTINF:-1 group-title="Seriale",Alpha Show S01 E02
            http://gold.test/series/u/p/2.mp4
            #EXTINF:-1 group-title="Seriale",Beta Show S01 E01
            http://gold.test/series/u/p/3.mp4
            #EXTINF:-1 group-title="Seriale",Alpha Show S01 E01
            http://gold.test/series/u/p/1.mp4
            #EXTINF:-1 group-title="Seriale",Beta Show S02 E01
            http://gold.test/series/u/p/4.mp4
        """.trimIndent()

        val series = M3uParser.parse(p)
        assertEquals(listOf("Alpha Show", "Beta Show"), series.map { it.name })
        assertEquals(ChannelKind.SERIES, series[0].kind)
        assertNull(series[0].seasonNumber)
        assertNull(series[0].episodeNumber)
        val alpha = series[0]
        assertNotNull(alpha.seriesId)
        assertEquals("series-${alpha.seriesId}", alpha.id)
        assertEquals("Seriale", alpha.group)
        assertEquals(listOf(1 to 1, 1 to 2), alpha.episodes.map { it.seasonNumber to it.episodeNumber })
        assertEquals(
            listOf("http://gold.test/series/u/p/1.mp4", "http://gold.test/series/u/p/2.mp4"),
            alpha.episodes.map { it.channel.url },
        )
        assertTrue(alpha.episodes.all { it.channel.seriesId == alpha.seriesId })
        assertTrue(alpha.episodes.all { it.channel.kind == ChannelKind.SERIES })
        val beta = series[1]
        assertEquals(
            listOf(1 to 1, 2 to 1, 2 to 2),
            beta.episodes.map { it.seasonNumber to it.episodeNumber },
        )
        assertEquals(
            listOf(
                "http://gold.test/series/u/p/3.mp4",
                "http://gold.test/series/u/p/4.mp4",
                "http://gold.test/series/u/p/5.mp4",
            ),
            beta.episodes.map { it.channel.url },
        )
    }

    @Test
    fun seriesEpisodeTitleAndAlternatePatternsAreGrouped() {
        val p = """
            #EXTINF:-1 group-title="Seriale",My Show 1x02
            http://gold.test/series/u/p/2.mp4
            #EXTINF:-1 group-title="Seriale",My Show S01 E01 - Pilot
            http://gold.test/series/u/p/1.mp4
        """.trimIndent()

        val series = M3uParser.parse(p)
        assertEquals(1, series.size)
        val parent = series.single()
        assertEquals("My Show", parent.name)
        assertEquals(listOf(1 to 1, 1 to 2), parent.episodes.map { it.seasonNumber to it.episodeNumber })
        assertEquals("Pilot", parent.episodes[0].title)
        assertNull(parent.episodes[1].title)
        assertEquals(
            listOf("My Show · S01E01 · Pilot", "My Show · S01E02"),
            parent.episodes.map { it.channel.name },
        )
    }

    @Test
    fun sameShowInDifferentGroupsCreatesSeparateSeriesParents() {
        val p = """
            #EXTINF:-1 group-title="Drama",Same Show S01 E01
            http://gold.test/series/u/p/1.mp4
            #EXTINF:-1 group-title="Comedy",Same Show S01 E01
            http://gold.test/series/u/p/2.mp4
        """.trimIndent()

        val series = M3uParser.parse(p)
        assertEquals(listOf("Drama", "Comedy"), series.map { it.group })
        assertEquals(listOf("Same Show", "Same Show"), series.map { it.name })
        assertEquals(2, series.map { it.id }.distinct().size)
        assertEquals(2, series.map { it.seriesId }.distinct().size)
        assertEquals(1, series[0].episodes.size)
        assertEquals(1, series[1].episodes.size)
        assertEquals("http://gold.test/series/u/p/1.mp4", series[0].episodes.single().channel.url)
        assertEquals("http://gold.test/series/u/p/2.mp4", series[1].episodes.single().channel.url)
    }

    @Test
    fun alreadyGroupedSeriesKeepProviderOrder() {
        val p = """
            #EXTINF:-1 group-title="Seriale",Alpha Show S01 E01
            http://gold.test/series/u/p/1.mp4
            #EXTINF:-1 group-title="Seriale",Alpha Show S01 E02
            http://gold.test/series/u/p/2.mp4
            #EXTINF:-1 group-title="Seriale",Beta Show S01 E01
            http://gold.test/series/u/p/3.mp4
        """.trimIndent()

        val series = M3uParser.parse(p)
        assertEquals(listOf("Alpha Show", "Beta Show"), series.map { it.name })
        assertEquals(listOf(1 to 1, 1 to 2), series[0].episodes.map { it.seasonNumber to it.episodeNumber })
        assertEquals(listOf(1 to 1), series[1].episodes.map { it.seasonNumber to it.episodeNumber })
    }

    @Test
    fun regroupSeriesMigratesLegacyFlatListsAndIsIdempotent() {
        val legacy = listOf(
            Channel(
                id = "legacy-5",
                name = "Beta Show S02 E02",
                url = "http://gold.test/series/u/p/5.mp4",
                group = "Seriale",
                kind = ChannelKind.SERIES,
            ),
            Channel(
                id = "legacy-3",
                name = "Beta Show S01 E01",
                url = "http://gold.test/series/u/p/3.mp4",
                group = "Seriale",
                kind = ChannelKind.SERIES,
            ),
        )

        val migrated = M3uParser.regroupSeries(legacy)
        assertEquals(listOf("Beta Show"), migrated.map { it.name })
        val parent = migrated.single()
        assertEquals("series-${parent.seriesId}", parent.id)
        assertEquals(
            listOf(1 to 1, 2 to 2),
            parent.episodes.map { it.seasonNumber to it.episodeNumber },
        )
        assertEquals(
            listOf("legacy-3", "legacy-5"),
            parent.episodes.map { it.channel.id },
        )
        assertSame(migrated, M3uParser.regroupSeries(migrated))
    }

    @Test
    fun normalizationLeavesLiveChannelsInTheirOriginalOrder() {
        val p = """
            #EXTINF:-1 group-title="News",Z Live
            http://gold.test/live/u/p/9.ts
            #EXTINF:-1 group-title="Filme",Zulu (2020)
            http://gold.test/movie/u/p/2.mkv
            #EXTINF:-1 group-title="News",A Live
            http://gold.test/live/u/p/1.ts
            #EXTINF:-1 group-title="Filme",Alpha (2019)
            http://gold.test/movie/u/p/1.mkv
        """.trimIndent()

        val channels = M3uParser.parse(p)
        assertEquals(
            listOf("Z Live", "Alpha (2019)", "A Live", "Zulu (2020)"),
            channels.map { it.name },
        )
        assertEquals(
            listOf(ChannelKind.LIVE, ChannelKind.VOD, ChannelKind.LIVE, ChannelKind.VOD),
            channels.map { it.kind },
        )
    }

    @Test
    fun macPlayLinksAreParsedAndDeduplicatedPerGroup() {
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
        assertEquals(4, channels.size)
        val live = channels[0]
        assertEquals("Christmas Magic HD", live.name)
        assertEquals(first, live.url)
        assertEquals("[RO] Filme HD 24/7", live.group)
        assertEquals(ChannelKind.LIVE, live.kind)
        assertEquals("Christmas Magic HD", channels[1].name)
        assertEquals(duplicate, channels[1].url)
        assertEquals("[RO] Altele", channels[1].group)
        assertEquals(ChannelKind.LIVE, channels[1].kind)
        assertEquals("Another", channels[2].name)
        assertEquals(ChannelKind.LIVE, channels[2].kind)
        assertEquals("Ballerina (2016)", channels[3].name)
        assertEquals(ChannelKind.VOD, channels[3].kind)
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
