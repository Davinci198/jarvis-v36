package com.jarvis.iptv.data.tmdb

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmdbRepositoryTest {
    private class FakeKeyStore(var value: String? = null) : TmdbKeyStore {
        override fun load(): String? = value
        override fun save(key: String) {
            value = key
        }
        override fun clear() {
            value = null
        }
    }

    private class FakeRemote : TmdbRemote {
        val validateAuths = mutableListOf<TmdbAuth>()
        var validateResult: () -> Boolean = { true }
        var searchHandler: (TmdbMediaType, String, Int?) -> List<TmdbSearchResult> = { _, _, _ -> emptyList() }
        var detailsHandler: (TmdbMediaType, Int, String) -> TmdbMetadata? = { _, _, _ -> null }
        val searchCalls = mutableListOf<Triple<TmdbMediaType, String, Int?>>()
        val detailsCalls = mutableListOf<Pair<Int, String>>()

        override suspend fun validate(auth: TmdbAuth): Boolean {
            validateAuths += auth
            return validateResult()
        }

        override suspend fun search(
            auth: TmdbAuth,
            mediaType: TmdbMediaType,
            query: String,
            year: Int?,
        ): List<TmdbSearchResult> {
            searchCalls += Triple(mediaType, query, year)
            return searchHandler(mediaType, query, year)
        }

        override suspend fun details(
            auth: TmdbAuth,
            mediaType: TmdbMediaType,
            id: Int,
            language: String,
        ): TmdbMetadata? {
            detailsCalls += id to language
            return detailsHandler(mediaType, id, language)
        }
    }

    private val v3Key = "0123456789abcdef0123456789abcdef"

    private fun movie(id: String = "m1", name: String = "Film (2020)") = Channel(
        id = id,
        name = name,
        url = "http://example/stream",
        kind = ChannelKind.VOD,
    )

    private fun metadata(overview: String? = "Descriere") = TmdbMetadata(
        id = 7,
        mediaType = TmdbMediaType.MOVIE,
        title = "Film",
        year = "2020",
        overview = overview,
        rating = 7.5,
        genres = listOf("Drama"),
        posterUrl = "https://image.tmdb.org/t/p/w500/p.jpg",
        backdropUrl = null,
        runtimeMinutes = 110,
    )

    @Test
    fun connectRejectsMalformedKeyWithoutNetwork() = runBlocking {
        val remote = FakeRemote()
        val keys = FakeKeyStore()
        val repo = TmdbRepository(remote, keys)
        assertEquals(TmdbConnectResult.INVALID_KEY, repo.connect("not a key"))
        assertTrue(remote.validateAuths.isEmpty())
        assertFalse(repo.isConnected())
    }

    @Test
    fun connectSavesTrimmedKeyOnSuccess() = runBlocking {
        val remote = FakeRemote()
        val keys = FakeKeyStore()
        val repo = TmdbRepository(remote, keys)
        assertEquals(TmdbConnectResult.CONNECTED, repo.connect("  $v3Key  "))
        assertEquals(v3Key, keys.value)
        assertTrue(repo.isConnected())
        assertEquals(TmdbAuth.ApiKey(v3Key), remote.validateAuths.single())
    }

    @Test
    fun connectRejectedAndNetworkErrorDoNotSaveKey() = runBlocking {
        val remote = FakeRemote()
        val keys = FakeKeyStore()
        val repo = TmdbRepository(remote, keys)

        remote.validateResult = { false }
        assertEquals(TmdbConnectResult.REJECTED, repo.connect(v3Key))
        assertNull(keys.value)

        remote.validateResult = { throw IOException("offline") }
        assertEquals(TmdbConnectResult.NETWORK_ERROR, repo.connect(v3Key))
        assertNull(keys.value)
    }

    @Test
    fun metadataForLiveChannelDoesNothing() = runBlocking {
        val remote = FakeRemote()
        val repo = TmdbRepository(remote, FakeKeyStore(v3Key))
        val live = Channel(id = "l1", name = "News", url = "http://example/live", kind = ChannelKind.LIVE)
        assertNull(repo.metadataFor(live))
        assertTrue(remote.searchCalls.isEmpty())
    }

    @Test
    fun metadataWithoutKeyReturnsNull() = runBlocking {
        val remote = FakeRemote()
        val repo = TmdbRepository(remote, FakeKeyStore(null))
        assertNull(repo.metadataFor(movie()))
        assertTrue(remote.searchCalls.isEmpty())
    }

    @Test
    fun metadataForMovieSearchesDetailsAndCaches() = runBlocking {
        val remote = FakeRemote()
        remote.searchHandler = { _, _, _ ->
            listOf(
                TmdbSearchResult(7, TmdbMediaType.MOVIE, "Film", "2020", "Search desc", 7.5, "/p.jpg"),
                TmdbSearchResult(8, TmdbMediaType.MOVIE, "Other", "2019", null, 6.0, null),
            )
        }
        remote.detailsHandler = { _, id, _ -> if (id == 7) metadata() else null }
        val repo = TmdbRepository(remote, FakeKeyStore(v3Key))

        val first = repo.metadataFor(movie())
        assertNotNull(first)
        assertEquals("Descriere", first!!.overview)
        assertEquals(listOf(Triple(TmdbMediaType.MOVIE, "Film", 2020)), remote.searchCalls)
        assertEquals(listOf(7 to "ro-RO"), remote.detailsCalls)

        val second = repo.metadataFor(movie("m2"))
        assertEquals(first, second)
        assertEquals(1, remote.searchCalls.size)
        assertEquals(1, remote.detailsCalls.size)
    }

    @Test
    fun metadataRetriesWithoutYearAndFallsBackToEnglishOverview() = runBlocking {
        val remote = FakeRemote()
        remote.searchHandler = { _, _, year ->
            if (year == 2020) {
                emptyList()
            } else {
                listOf(TmdbSearchResult(7, TmdbMediaType.MOVIE, "Film", "2020", null, 7.5, null))
            }
        }
        remote.detailsHandler = { _, _, language ->
            if (language == "ro-RO") metadata(overview = "  ") else metadata(overview = "English plot")
        }
        val repo = TmdbRepository(remote, FakeKeyStore(v3Key))

        val result = repo.metadataFor(movie())
        assertEquals("English plot", result?.overview)
        assertEquals(
            listOf(
                Triple(TmdbMediaType.MOVIE, "Film", 2020),
                Triple(TmdbMediaType.MOVIE, "Film", null),
            ),
            remote.searchCalls,
        )
        assertEquals(listOf(7 to "ro-RO", 7 to "en-US"), remote.detailsCalls)
    }

    @Test
    fun metadataFallsBackToSearchFieldsWhenDetailsUnavailable() = runBlocking {
        val remote = FakeRemote()
        remote.searchHandler = { _, _, _ ->
            listOf(TmdbSearchResult(9, TmdbMediaType.MOVIE, "Film", "2020", "Search desc", 7.1, "/p.jpg"))
        }
        remote.detailsHandler = { _, _, _ -> null }
        val repo = TmdbRepository(remote, FakeKeyStore(v3Key))

        val result = repo.metadataFor(movie())
        assertEquals("Search desc", result?.overview)
        assertEquals("https://image.tmdb.org/t/p/w500/p.jpg", result?.posterUrl)
    }

    @Test
    fun seriesUsesTvEndpointsAndEmptySearchIsCached() = runBlocking {
        val remote = FakeRemote()
        val repo = TmdbRepository(remote, FakeKeyStore(v3Key))
        val series = Channel(
            id = "s1",
            name = "Breaking Bad",
            url = "http://example/series",
            kind = ChannelKind.SERIES,
        )
        assertNull(repo.metadataFor(series))
        assertNull(repo.metadataFor(series))
        assertEquals(listOf(Triple(TmdbMediaType.TV, "Breaking Bad", null)), remote.searchCalls)
    }

    @Test
    fun disconnectClearsKeyAndCache() = runBlocking {
        val remote = FakeRemote()
        remote.searchHandler = { _, _, _ ->
            listOf(TmdbSearchResult(7, TmdbMediaType.MOVIE, "Film", "2020", null, null, null))
        }
        remote.detailsHandler = { _, _, _ -> metadata() }
        val keys = FakeKeyStore(v3Key)
        val repo = TmdbRepository(remote, keys)

        assertNotNull(repo.metadataFor(movie()))
        repo.disconnect()
        assertNull(keys.value)
        assertNull(repo.metadataFor(movie()))

        repo.connect(v3Key)
        assertNotNull(repo.metadataFor(movie()))
        assertEquals(2, remote.searchCalls.size)
    }
}
