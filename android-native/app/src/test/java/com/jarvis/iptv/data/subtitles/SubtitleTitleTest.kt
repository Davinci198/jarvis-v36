package com.jarvis.iptv.data.subtitles

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleTitleTest {
    @Test
    fun cleanStripsProviderPrefixQualityTagsBracketsAndYear() {
        val prefix = SubtitleTitle.clean("RO: Film Test (2020) [1080p]")
        assertEquals("Film Test", prefix.title)
        assertEquals(2020, prefix.year)

        val dotted = SubtitleTitle.clean("4K: Movie.Name.2019.FHD.mkv")
        assertEquals("Movie Name", dotted.title)
        assertEquals(2019, dotted.year)

        val bracketYear = SubtitleTitle.clean("Another Movie [2018] 720p HEVC")
        assertEquals("Another Movie", bracketYear.title)
        assertEquals(2018, bracketYear.year)

        val noYear = SubtitleTitle.clean("No Year Movie")
        assertEquals("No Year Movie", noYear.title)
        assertNull(noYear.year)

        val empty = SubtitleTitle.clean("   ")
        assertEquals("", empty.title)
        assertNull(empty.year)

        val numericTitle = SubtitleTitle.clean("1917")
        assertEquals("1917", numericTitle.title)
        assertNull(numericTitle.year)

        val futureNumberTitle = SubtitleTitle.clean("Blade Runner 2049")
        assertEquals("Blade Runner 2049", futureNumberTitle.title)
        assertNull(futureNumberTitle.year)
    }

    @Test
    fun parseYearAcceptsOnlyPlausibleYears() {
        assertEquals(1999, SubtitleTitle.parseYear("1999"))
        assertEquals(2024, SubtitleTitle.parseYear(" 2024 "))
        assertNull(SubtitleTitle.parseYear("1899"))
        assertNull(SubtitleTitle.parseYear("20x4"))
        assertNull(SubtitleTitle.parseYear("20245"))
        assertNull(SubtitleTitle.parseYear(null))
    }

    @Test
    fun fromChannelBuildsMovieAndSeriesQueries() {
        val movie = Channel(id = "m1", name = "RO: Film (2021) FHD", kind = ChannelKind.VOD)
        val movieQuery = SubtitleTitle.fromChannel(movie, listId = "list-a")
        assertEquals("Film", movieQuery.title)
        assertEquals(2021, movieQuery.year)
        assertNull(movieQuery.season)
        assertNull(movieQuery.episode)
        assertEquals("ro", movieQuery.language)
        assertEquals("list-a", movieQuery.listId)
        assertEquals("RO: Film (2021) FHD", movieQuery.originalName)

        val episode = Channel(
            id = "series-9",
            name = "Breaking Bad · S02E05",
            kind = ChannelKind.SERIES,
            seasonNumber = 2,
            episodeNumber = 5,
        )
        val seriesQuery = SubtitleTitle.fromChannel(episode, parentName = "Breaking Bad", listId = "list-b")
        assertEquals("Breaking Bad", seriesQuery.title)
        assertEquals(2, seriesQuery.season)
        assertEquals(5, seriesQuery.episode)
        assertEquals("list-b", seriesQuery.listId)
        assertEquals("ro", seriesQuery.language)
    }

    @Test
    fun normalizeImdbIdAcceptsCodePrefixAndUrl() {
        assertEquals("6394324", SubtitleTitle.normalizeImdbId("tt6394324"))
        assertEquals("6394324", SubtitleTitle.normalizeImdbId(" TT6394324 "))
        assertEquals("6394324", SubtitleTitle.normalizeImdbId("6394324"))
        assertEquals("6394324", SubtitleTitle.normalizeImdbId("https://www.imdb.com/title/tt6394324/"))
        assertNull(SubtitleTitle.normalizeImdbId(""))
        assertNull(SubtitleTitle.normalizeImdbId("  "))
        assertNull(SubtitleTitle.normalizeImdbId("tt"))
        assertNull(SubtitleTitle.normalizeImdbId("123"))
        assertNull(SubtitleTitle.normalizeImdbId("no code here"))
    }

    @Test
    fun fromChannelCarriesChannelYearAndImdbId() {
        val episode = Channel(
            id = "stalker-series-3673:3673-s4-e1",
            name = "Charmed · S04E01",
            kind = ChannelKind.SERIES,
            year = 2018,
            seriesId = "3673:3673",
            seasonNumber = 4,
            episodeNumber = 1,
            stalker = true,
        )
        val query = SubtitleTitle.fromChannel(
            episode,
            parentName = "Charmed",
            listId = "list-btc",
            imdbId = "tt6394324",
        )
        assertEquals("Charmed", query.title)
        assertEquals(2018, query.year)
        assertEquals(4, query.season)
        assertEquals(1, query.episode)
        assertEquals("6394324", query.imdbId)
        assertEquals("list-btc", query.listId)

        val movie = Channel(id = "vod-1", name = "Film", kind = ChannelKind.VOD, year = 2020)
        assertEquals(2020, SubtitleTitle.fromChannel(movie).year)
        assertNull(SubtitleTitle.fromChannel(movie).imdbId)
    }

    @Test
    fun normalizeForMatchStripsDiacriticsAndPunctuation() {
        assertEquals("stefan cel mare", SubtitleTitle.normalizeForMatch("Ștefan cel Mare!"))
        assertEquals("bucuresti 2020", SubtitleTitle.normalizeForMatch("București_2020"))
        assertEquals(setOf("the", "movie"), SubtitleTitle.tokenize("The.Movie"))
        assertEquals("ro", SubtitleTitle.normalizeLanguage("RO"))
        assertEquals("ro", SubtitleTitle.normalizeLanguage("rum"))
        assertEquals("en", SubtitleTitle.normalizeLanguage("en-US"))
    }
}
