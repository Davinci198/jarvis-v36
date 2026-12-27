package com.jarvis.iptv.data.tmdb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmdbModelsTest {
    @Test
    fun parseQueryStripsYearAndQualityTags() {
        assertEquals(TmdbQuery("Avatar", 2009), TmdbModels.parseQuery("Avatar (2009) FHD RO"))
        assertEquals(TmdbQuery("Inception", 2010), TmdbModels.parseQuery("Inception 2010 1080p MULTI"))
        assertEquals(TmdbQuery("The Godfather", 1972), TmdbModels.parseQuery("The Godfather - 1972 [BluRay]"))
        assertEquals(TmdbQuery("Dune Part Two", 2024), TmdbModels.parseQuery("Dune Part Two (2024) HDR"))
        assertEquals(TmdbQuery("Breaking Bad", null), TmdbModels.parseQuery("Breaking Bad"))
        assertEquals(TmdbQuery("Amélie", null), TmdbModels.parseQuery("Amélie"))
        assertEquals(TmdbQuery("", null), TmdbModels.parseQuery("   "))
        assertEquals(TmdbQuery("The 100", null), TmdbModels.parseQuery("The 100"))
    }

    @Test
    fun parseQueryKeepsNumericTitleAsFallback() {
        val query = TmdbModels.parseQuery("1917")
        assertEquals("1917", query.title)
        assertEquals(1917, query.year)
    }

    @Test
    fun authForAcceptsV3KeyAndV4Token() {
        val v3 = "0123456789abcdef0123456789abcdef"
        assertEquals(TmdbAuth.ApiKey(v3), TmdbModels.authFor("  $v3  "))

        val v4 = "eyJhbGciOiJIUzI1NiJ9.eyJhdWQiOiJ0ZXN0In0.signaturelongenough123456"
        assertEquals(TmdbAuth.Bearer(v4), TmdbModels.authFor(v4))
        assertEquals(TmdbAuth.Bearer(v4), TmdbModels.authFor("Bearer $v4"))
    }

    @Test
    fun authForRejectsBlankShortAndSpacedValues() {
        assertNull(TmdbModels.authFor(""))
        assertNull(TmdbModels.authFor("    "))
        assertNull(TmdbModels.authFor("short"))
        assertNull(TmdbModels.authFor("0123456789abcdef 0123456789abcdef"))
        assertNull(TmdbModels.authFor("eyJshort.token"))
        assertNull(TmdbModels.authFor("key-with-spaces inside-1234567890"))
    }

    @Test
    fun endpointUrlPutsV3KeyInQueryAndEncodesParams() {
        val auth = TmdbAuth.ApiKey("0123456789abcdef0123456789abcdef")
        val url = TmdbModels.endpointUrl(
            path = "/search/movie",
            params = mapOf("query" to "Amélie & Co", "language" to "ro-RO"),
            auth = auth,
        )
        assertTrue(url.startsWith("https://api.themoviedb.org/3/search/movie?"))
        assertTrue(url.contains("api_key=0123456789abcdef0123456789abcdef"))
        assertTrue(url.contains("query=Am%C3%A9lie%20%26%20Co"))
        assertTrue(url.contains("language=ro-RO"))
    }

    @Test
    fun endpointUrlAndHeadersUseBearerWithoutQueryKey() {
        val auth = TmdbAuth.Bearer("eyJhbGciOiJIUzI1NiJ9.payload.signature1234567890")
        val url = TmdbModels.endpointUrl("/configuration", mapOf("language" to "en-US"), auth)
        assertTrue(!url.contains("api_key="))
        assertTrue(url.contains("language=en-US"))

        val headers = TmdbModels.headersFor(auth)
        assertEquals("Bearer ${auth.token}", headers["Authorization"])
        assertNull(TmdbModels.headersFor(TmdbAuth.ApiKey("x")).get("Authorization"))
    }

    @Test
    fun parseSearchMapsMovieFieldsAndSkipsInvalidEntries() {
        val body = """
            {
              "results": [
                {
                  "id": 19995,
                  "title": "Avatar",
                  "release_date": "2009-12-18",
                  "overview": "  Blue moon  ",
                  "vote_average": 7.6,
                  "poster_path": "/avatar.jpg"
                },
                { "title": "No id" },
                {
                  "id": 2,
                  "title": "Second",
                  "release_date": "2020-01-01",
                  "overview": "",
                  "vote_average": 0,
                  "poster_path": ""
                }
              ]
            }
        """.trimIndent()
        val results = TmdbModels.parseSearch(body, TmdbMediaType.MOVIE)
        assertEquals(2, results.size)
        val first = results[0]
        assertEquals(19995, first.id)
        assertEquals("Avatar", first.title)
        assertEquals("2009", first.year)
        assertEquals("Blue moon", first.overview)
        assertEquals(7.6, first.rating!!, 0.001)
        assertEquals("/avatar.jpg", first.posterPath)

        val second = results[1]
        assertEquals("Second", second.title)
        assertEquals("2020", second.year)
        assertNull(second.overview)
        assertNull(second.rating)
        assertNull(second.posterPath)
    }

    @Test
    fun parseSearchTvUsesNameAndFirstAirDate() {
        val body = """
            { "results": [ { "id": 1396, "name": "Breaking Bad", "first_air_date": "2008-01-20", "vote_average": 8.9 } ] }
        """.trimIndent()
        val results = TmdbModels.parseSearch(body, TmdbMediaType.TV)
        assertEquals(1, results.size)
        assertEquals("Breaking Bad", results.single().title)
        assertEquals("2008", results.single().year)
    }

    @Test
    fun parseSearchHandlesMalformedJson() {
        assertTrue(TmdbModels.parseSearch("not json", TmdbMediaType.MOVIE).isEmpty())
        assertTrue(TmdbModels.parseSearch("{}", TmdbMediaType.MOVIE).isEmpty())
    }

    @Test
    fun parseDetailsMapsMovieMetadata() {
        val body = """
            {
              "id": 603,
              "title": "The Matrix",
              "release_date": "1999-03-31",
              "overview": "Neo discovers the truth.",
              "vote_average": 8.2,
              "genres": [ {"name": "Action"}, {"name": "Science Fiction"} ],
              "poster_path": "/matrix.jpg",
              "backdrop_path": "/backdrop.jpg",
              "runtime": 136
            }
        """.trimIndent()
        val meta = TmdbModels.parseDetails(body, TmdbMediaType.MOVIE)
        assertNotNull(meta)
        meta!!
        assertEquals(603, meta.id)
        assertEquals("The Matrix", meta.title)
        assertEquals("1999", meta.year)
        assertEquals("Neo discovers the truth.", meta.overview)
        assertEquals(8.2, meta.rating!!, 0.001)
        assertEquals(listOf("Action", "Science Fiction"), meta.genres)
        assertEquals("https://image.tmdb.org/t/p/w500/matrix.jpg", meta.posterUrl)
        assertEquals("https://image.tmdb.org/t/p/w780/backdrop.jpg", meta.backdropUrl)
        assertEquals(136, meta.runtimeMinutes)
    }

    @Test
    fun parseDetailsMapsTvAndHandlesInvalidPayloads() {
        val body = """
            {
              "id": 1396,
              "name": "Breaking Bad",
              "first_air_date": "2008-01-20",
              "vote_average": 8.9,
              "genres": [ {"name": "Drama"} ],
              "episode_run_time": [47],
              "overview": ""
            }
        """.trimIndent()
        val meta = TmdbModels.parseDetails(body, TmdbMediaType.TV)!!
        assertEquals("Breaking Bad", meta.title)
        assertEquals("2008", meta.year)
        assertEquals(47, meta.runtimeMinutes)
        assertNull(meta.overview)
        assertNull(meta.posterUrl)
        assertNull(TmdbModels.parseDetails("{broken", TmdbMediaType.TV))
        assertNull(TmdbModels.parseDetails("""{"title":"No id"}""", TmdbMediaType.MOVIE))
    }

    @Test
    fun bestMatchPrefersExactTitleAndYear() {
        val results = listOf(
            TmdbSearchResult(1, TmdbMediaType.MOVIE, "Avatar", "2009", null, 7.6, "/a.jpg"),
            TmdbSearchResult(2, TmdbMediaType.MOVIE, "Avatar: The Way of Water", "2022", null, 7.7, "/b.jpg"),
        )
        assertEquals(1, TmdbModels.bestMatch(results, "Avatar", 2009)?.id)
        assertEquals(2, TmdbModels.bestMatch(results, "Avatar", 2022)?.id)
        assertNull(TmdbModels.bestMatch(results, "Nonexistent", 2000))
        assertNull(TmdbModels.bestMatch(emptyList(), "Avatar", 2009))
    }

    @Test
    fun bestMatchNormalizesDiacriticsAndPunctuation() {
        val results = listOf(
            TmdbSearchResult(10, TmdbMediaType.MOVIE, "Amélie", "2001", null, 7.9, null),
            TmdbSearchResult(11, TmdbMediaType.MOVIE, "Amelie: The Musical", "2020", null, null, null),
        )
        assertEquals(10, TmdbModels.bestMatch(results, "Amelie", 2001)?.id)
    }

    @Test
    fun metaLineFormatsYearRatingAndGenres() {
        val meta = TmdbMetadata(
            id = 1,
            mediaType = TmdbMediaType.MOVIE,
            title = "Film",
            year = "2020",
            overview = null,
            rating = 7.25,
            genres = listOf("Drama", "Action", "Comedy", "Horror"),
            posterUrl = null,
            backdropUrl = null,
            runtimeMinutes = 100,
        )
        assertEquals("2020 · ★ 7.3 · Drama, Action, Comedy", TmdbModels.metaLine(meta))
        assertNull(TmdbModels.metaLine(null))
        assertEquals(
            "★ 8.0",
            TmdbModels.metaLine(meta.copy(year = null, rating = 8.0, genres = emptyList())),
        )
    }

    @Test
    fun metadataFromSearchBuildsPosterUrl() {
        val result = TmdbSearchResult(5, TmdbMediaType.TV, "Show", "2021", "Desc", 8.1, "/show.jpg")
        val meta = TmdbModels.metadataFromSearch(result)
        assertEquals("https://image.tmdb.org/t/p/w500/show.jpg", meta.posterUrl)
        assertEquals("Desc", meta.overview)
        assertEquals("2021", meta.year)
    }
}
