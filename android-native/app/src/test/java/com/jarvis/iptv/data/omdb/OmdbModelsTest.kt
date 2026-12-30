package com.jarvis.iptv.data.omdb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OmdbModelsTest {
    @Test
    fun parseQueryStripsYearAndQualityTags() {
        assertEquals(OmdbQuery("Avatar", 2009), OmdbModels.parseQuery("Avatar (2009) FHD RO"))
        assertEquals(OmdbQuery("Inception", 2010), OmdbModels.parseQuery("Inception 2010 1080p MULTI"))
        assertEquals(OmdbQuery("The Godfather", 1972), OmdbModels.parseQuery("The Godfather - 1972 [BluRay]"))
        assertEquals(OmdbQuery("Dune Part Two", 2024), OmdbModels.parseQuery("Dune Part Two (2024) HDR"))
        assertEquals(OmdbQuery("Breaking Bad", null), OmdbModels.parseQuery("Breaking Bad"))
        assertEquals(OmdbQuery("Amélie", null), OmdbModels.parseQuery("Amélie"))
        assertEquals(OmdbQuery("", null), OmdbModels.parseQuery("   "))
        assertEquals(OmdbQuery("The 100", null), OmdbModels.parseQuery("The 100"))
    }

    @Test
    fun parseQueryFallsBackToChannelYearOnlyWhenNameHasNoYear() {
        assertEquals(OmdbQuery("Charmed", 2018), OmdbModels.parseQuery("Charmed", fallbackYear = 2018))
        assertEquals(OmdbQuery("Charmed", 1998), OmdbModels.parseQuery("Charmed (1998)", fallbackYear = 2018))
        assertEquals(OmdbQuery("", 2018), OmdbModels.parseQuery("  ", fallbackYear = 2018))
    }

    @Test
    fun parseQueryStripsSquareAndCurlyBracketsWithoutRegex() {
        assertEquals(OmdbQuery("Avatar", 2009), OmdbModels.parseQuery("Avatar [4K] (2009)"))
        assertEquals(OmdbQuery("The Godfather", 1972), OmdbModels.parseQuery("{RO} The Godfather [BluRay] - 1972"))
        assertEquals(OmdbQuery("Movie Name", null), OmdbModels.parseQuery("Movie [with [nested]] Name"))
        assertEquals(OmdbQuery("Only", null), OmdbModels.parseQuery("Only {bracketed}"))
        assertEquals(OmdbQuery("[Unclosed", null), OmdbModels.parseQuery("[Unclosed"))
    }

    @Test
    fun parseQueryKeepsNumericTitleAsFallback() {
        val query = OmdbModels.parseQuery("1917")
        assertEquals("1917", query.title)
        assertEquals(1917, query.year)
    }

    @Test
    fun apiKeyForAcceptsFreeKeyAndTrimsPrefix() {
        assertEquals("b9a5e69d", OmdbModels.apiKeyFor("  b9a5e69d  "))
        assertEquals("1234abcd", OmdbModels.apiKeyFor("apikey=1234abcd"))
        assertEquals("AbCd_12-34", OmdbModels.apiKeyFor("AbCd_12-34"))
    }

    @Test
    fun apiKeyForRejectsBlankShortLongAndSpacedValues() {
        assertNull(OmdbModels.apiKeyFor(""))
        assertNull(OmdbModels.apiKeyFor("   "))
        assertNull(OmdbModels.apiKeyFor("12345"))
        assertNull(OmdbModels.apiKeyFor("a".repeat(65)))
        assertNull(OmdbModels.apiKeyFor("b9a5 e69d"))
        assertNull(OmdbModels.apiKeyFor("b9a5e69d!"))
    }

    @Test
    fun endpointUrlEncodesParamsAndIncludesKey() {
        val url = OmdbModels.endpointUrl(
            mapOf("apikey" to "b9a5e69d", "t" to "Amélie & Co", "y" to "2001"),
        )
        assertTrue(url.startsWith("https://www.omdbapi.com/?"))
        assertTrue(url.contains("apikey=b9a5e69d"))
        assertTrue(url.contains("t=Am%C3%A9lie%20%26%20Co"))
        assertTrue(url.contains("y=2001"))
    }

    @Test
    fun errorHelpersDetectInvalidKeyAndLimit() {
        val invalid = """{"Response":"False","Error":"Invalid API key!"}"""
        assertEquals("Invalid API key!", OmdbModels.parseError(invalid))
        assertTrue(OmdbModels.isInvalidApiKey(invalid))
        assertFalse(OmdbModels.isLimitReached(invalid))

        val limit = """{"Response":"False","Error":"Request limit reached!"}"""
        assertTrue(OmdbModels.isLimitReached(limit))
        assertFalse(OmdbModels.isInvalidApiKey(limit))

        val ok = """{"Response":"True","Title":"Inception"}"""
        assertNull(OmdbModels.parseError(ok))
        assertFalse(OmdbModels.isInvalidApiKey(ok))
        assertNull(OmdbModels.parseError("not json"))
        assertFalse(OmdbModels.isInvalidApiKey("not json"))
    }

    @Test
    fun parseDetailsMapsMovieFields() {
        val body = """
            {
              "Title": "Inception",
              "Year": "2010",
              "Genre": "Action, Adventure, Sci-Fi",
              "Plot": "A thief who steals corporate secrets.",
              "imdbRating": "8.8",
              "Poster": "https://m.media-amazon.com/images/poster.jpg",
              "imdbID": "tt1375666",
              "Response": "True"
            }
        """.trimIndent()
        val meta = OmdbModels.parseDetails(body)
        assertNotNull(meta)
        meta!!
        assertEquals("tt1375666", meta.imdbId)
        assertEquals("Inception", meta.title)
        assertEquals("2010", meta.year)
        assertEquals("A thief who steals corporate secrets.", meta.overview)
        assertEquals(8.8, meta.rating!!, 0.001)
        assertEquals(listOf("Action", "Adventure", "Sci-Fi"), meta.genres)
        assertEquals("https://m.media-amazon.com/images/poster.jpg", meta.posterUrl)
    }

    @Test
    fun parseDetailsHandlesNaValuesAndFalseResponse() {
        val body = """
            {
              "Title": "Unknown",
              "Year": "N/A",
              "Genre": "N/A",
              "Plot": "N/A",
              "imdbRating": "N/A",
              "Poster": "N/A",
              "imdbID": "N/A",
              "Response": "True"
            }
        """.trimIndent()
        val meta = OmdbModels.parseDetails(body)!!
        assertEquals("Unknown", meta.title)
        assertNull(meta.year)
        assertNull(meta.overview)
        assertNull(meta.rating)
        assertNull(meta.posterUrl)
        assertNull(meta.imdbId)
        assertTrue(meta.genres.isEmpty())

        assertNull(OmdbModels.parseDetails("""{"Response":"False","Error":"Movie not found!"}"""))
        assertNull(OmdbModels.parseDetails("{broken"))
        assertNull(OmdbModels.parseDetails("""{"Response":"True","Year":"2020"}"""))
    }

    @Test
    fun parseSearchMapsItemsAndSkipsInvalidEntries() {
        val body = """
            {
              "Search": [
                {
                  "Title": "Avatar",
                  "Year": "2009",
                  "imdbID": "tt0499549",
                  "Type": "movie",
                  "Poster": "https://example.com/avatar.jpg"
                },
                { "Title": "No id", "Year": "2020", "Type": "movie" },
                {
                  "Title": "Breaking Bad",
                  "Year": "2008–2013",
                  "imdbID": "tt0903747",
                  "Type": "series",
                  "Poster": "N/A"
                }
              ],
              "Response": "True"
            }
        """.trimIndent()
        val results = OmdbModels.parseSearch(body)
        assertEquals(2, results.size)
        val first = results[0]
        assertEquals("tt0499549", first.imdbId)
        assertEquals("Avatar", first.title)
        assertEquals("2009", first.year)
        assertEquals(OmdbMediaType.MOVIE, first.mediaType)
        assertEquals("https://example.com/avatar.jpg", first.posterUrl)

        val second = results[1]
        assertEquals("tt0903747", second.imdbId)
        assertEquals("Breaking Bad", second.title)
        assertEquals(OmdbMediaType.SERIES, second.mediaType)
        assertNull(second.posterUrl)

        assertTrue(OmdbModels.parseSearch("""{"Response":"False","Error":"Movie not found!"}""").isEmpty())
        assertTrue(OmdbModels.parseSearch("not json").isEmpty())
        assertTrue(OmdbModels.parseSearch("{}").isEmpty())
    }

    @Test
    fun bestMatchPrefersExactTitleAndYear() {
        val results = listOf(
            OmdbSearchResult("tt1", "Avatar", "2009", OmdbMediaType.MOVIE, null),
            OmdbSearchResult("tt2", "Avatar: The Way of Water", "2022", OmdbMediaType.MOVIE, null),
        )
        assertEquals("tt1", OmdbModels.bestMatch(results, "Avatar", 2009)?.imdbId)
        assertEquals("tt2", OmdbModels.bestMatch(results, "Avatar", 2022)?.imdbId)
        assertNull(OmdbModels.bestMatch(results, "Nonexistent", 2000))
        assertNull(OmdbModels.bestMatch(emptyList(), "Avatar", 2009))
    }

    @Test
    fun bestMatchNormalizesDiacriticsAndSeriesYearRanges() {
        val results = listOf(
            OmdbSearchResult("tt10", "Amélie", "2001", OmdbMediaType.MOVIE, null),
            OmdbSearchResult("tt11", "Amelie: The Musical", "2020", OmdbMediaType.MOVIE, null),
        )
        assertEquals("tt10", OmdbModels.bestMatch(results, "Amelie", 2001)?.imdbId)

        val series = listOf(
            OmdbSearchResult("tt20", "Breaking Bad", "2008–2013", OmdbMediaType.SERIES, null),
            OmdbSearchResult("tt21", "Better Call Saul", "2015–2022", OmdbMediaType.SERIES, null),
        )
        assertEquals("tt20", OmdbModels.bestMatch(series, "Breaking Bad", 2008)?.imdbId)
    }

    @Test
    fun metaLineFormatsYearRatingAndGenres() {
        val meta = OmdbMetadata(
            imdbId = "tt1",
            title = "Film",
            year = "2020",
            overview = null,
            rating = 7.25,
            genres = listOf("Drama", "Action", "Comedy", "Horror"),
            posterUrl = null,
        )
        assertEquals("2020 · ★ 7.3 · Drama, Action, Comedy", OmdbModels.metaLine(meta))
        assertNull(OmdbModels.metaLine(null))
        assertEquals(
            "★ 8.0",
            OmdbModels.metaLine(meta.copy(year = null, rating = 8.0, genres = emptyList())),
        )
    }

    @Test
    fun metadataFromSearchKeepsIdTitleYearAndPoster() {
        val result = OmdbSearchResult(
            imdbId = "tt5",
            title = "Show",
            year = "2021",
            mediaType = OmdbMediaType.SERIES,
            posterUrl = "https://example.com/show.jpg",
        )
        val meta = OmdbModels.metadataFromSearch(result)
        assertEquals("tt5", meta.imdbId)
        assertEquals("Show", meta.title)
        assertEquals("2021", meta.year)
        assertEquals("https://example.com/show.jpg", meta.posterUrl)
        assertNull(meta.overview)
        assertTrue(meta.genres.isEmpty())
    }
}
