package com.jarvis.iptv.data.omdb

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

class OmdbRepositoryTest {
    private data class LookupCall(
        val key: String,
        val title: String,
        val year: Int?,
        val mediaType: OmdbMediaType,
    )

    private data class SearchCall(
        val key: String,
        val title: String,
        val year: Int?,
        val mediaType: OmdbMediaType,
    )

    private class FakeKeyStore(var value: String? = null) : OmdbKeyStore {
        override fun load(): String? = value
        override fun save(key: String) {
            value = key
        }
        override fun clear() {
            value = null
        }
    }

    private class FakeRemote : OmdbRemote {
        val validateKeys = mutableListOf<String>()
        var validateResult: () -> Boolean = { true }
        val lookupCalls = mutableListOf<LookupCall>()
        var lookupHandler: (String, Int?, OmdbMediaType) -> OmdbMetadata? = { _, _, _ -> null }
        val searchCalls = mutableListOf<SearchCall>()
        var searchHandler: (String, Int?, OmdbMediaType) -> List<OmdbSearchResult> = { _, _, _ -> emptyList() }
        val byIdCalls = mutableListOf<String>()
        var byIdHandler: (String) -> OmdbMetadata? = { null }

        override suspend fun validate(key: String): Boolean {
            validateKeys += key
            return validateResult()
        }

        override suspend fun lookupByTitle(
            key: String,
            title: String,
            year: Int?,
            mediaType: OmdbMediaType,
        ): OmdbMetadata? {
            lookupCalls += LookupCall(key, title, year, mediaType)
            return lookupHandler(title, year, mediaType)
        }

        override suspend fun search(
            key: String,
            title: String,
            year: Int?,
            mediaType: OmdbMediaType,
        ): List<OmdbSearchResult> {
            searchCalls += SearchCall(key, title, year, mediaType)
            return searchHandler(title, year, mediaType)
        }

        override suspend fun lookupById(key: String, imdbId: String): OmdbMetadata? {
            byIdCalls += imdbId
            return byIdHandler(imdbId)
        }
    }

    private val key = "b9a5e69d"

    private fun movie(id: String = "m1", name: String = "Film (2020)") = Channel(
        id = id,
        name = name,
        url = "http://example/stream",
        kind = ChannelKind.VOD,
    )

    private fun metadata(title: String = "Film", overview: String? = "Descriere") = OmdbMetadata(
        imdbId = "tt7",
        title = title,
        year = "2020",
        overview = overview,
        rating = 7.5,
        genres = listOf("Drama"),
        posterUrl = "https://example.com/p.jpg",
    )

    @Test
    fun connectRejectsMalformedKeyWithoutNetwork() = runBlocking {
        val remote = FakeRemote()
        val keys = FakeKeyStore()
        val repo = OmdbRepository(remote, keys)
        assertEquals(OmdbConnectResult.INVALID_KEY, repo.connect("bad"))
        assertTrue(remote.validateKeys.isEmpty())
        assertFalse(repo.isConnected())
    }

    @Test
    fun connectSavesTrimmedKeyOnSuccess() = runBlocking {
        val remote = FakeRemote()
        val keys = FakeKeyStore()
        val repo = OmdbRepository(remote, keys)
        assertEquals(OmdbConnectResult.CONNECTED, repo.connect("  $key  "))
        assertEquals(key, keys.value)
        assertTrue(repo.isConnected())
        assertEquals(listOf(key), remote.validateKeys)
    }

    @Test
    fun connectRejectedAndNetworkErrorDoNotSaveKey() = runBlocking {
        val remote = FakeRemote()
        val keys = FakeKeyStore()
        val repo = OmdbRepository(remote, keys)

        remote.validateResult = { false }
        assertEquals(OmdbConnectResult.REJECTED, repo.connect(key))
        assertNull(keys.value)

        remote.validateResult = { throw IOException("offline") }
        assertEquals(OmdbConnectResult.NETWORK_ERROR, repo.connect(key))
        assertNull(keys.value)
    }

    @Test
    fun metadataForLiveChannelDoesNothing() = runBlocking {
        val remote = FakeRemote()
        val repo = OmdbRepository(remote, FakeKeyStore(key))
        val live = Channel(id = "l1", name = "News", url = "http://example/live", kind = ChannelKind.LIVE)
        assertNull(repo.metadataFor(live))
        assertTrue(remote.lookupCalls.isEmpty())
        assertTrue(remote.searchCalls.isEmpty())
    }

    @Test
    fun metadataWithoutKeyReturnsNull() = runBlocking {
        val remote = FakeRemote()
        val repo = OmdbRepository(remote, FakeKeyStore(null))
        assertNull(repo.metadataFor(movie()))
        assertTrue(remote.lookupCalls.isEmpty())
    }

    @Test
    fun metadataForMovieUsesDirectLookupAndCaches() = runBlocking {
        val remote = FakeRemote()
        remote.lookupHandler = { _, year, type ->
            if (year == 2020 && type == OmdbMediaType.MOVIE) metadata() else null
        }
        val repo = OmdbRepository(remote, FakeKeyStore(key))

        val first = repo.metadataFor(movie())
        assertNotNull(first)
        assertEquals("Descriere", first!!.overview)
        assertEquals(
            listOf(LookupCall(key, "Film", 2020, OmdbMediaType.MOVIE)),
            remote.lookupCalls,
        )

        val second = repo.metadataFor(movie("m2"))
        assertEquals(first, second)
        assertEquals(1, remote.lookupCalls.size)
        assertTrue(remote.searchCalls.isEmpty())
    }

    @Test
    fun metadataForChannelWithoutNameYearUsesChannelYear() = runBlocking {
        val remote = FakeRemote()
        remote.lookupHandler = { title, year, type ->
            if (title == "Charmed" && year == 2018 && type == OmdbMediaType.SERIES) {
                metadata(title = "Charmed").copy(imdbId = "tt6394324")
            } else {
                null
            }
        }
        val repo = OmdbRepository(remote, FakeKeyStore(key))
        val series = Channel(
            id = "stalker-series-3673:3673",
            name = "Charmed",
            url = "",
            kind = ChannelKind.SERIES,
            year = 2018,
        )

        val result = repo.metadataFor(series)
        assertEquals("tt6394324", result?.imdbId)
        assertEquals(
            listOf(LookupCall(key, "Charmed", 2018, OmdbMediaType.SERIES)),
            remote.lookupCalls,
        )
        assertTrue(remote.searchCalls.isEmpty())
    }

    @Test
    fun metadataRetriesWithoutYearWhenYearFails() = runBlocking {
        val remote = FakeRemote()
        remote.lookupHandler = { title, year, _ ->
            if (title == "Film" && year == null) metadata() else null
        }
        val repo = OmdbRepository(remote, FakeKeyStore(key))

        val result = repo.metadataFor(movie())
        assertEquals("Descriere", result?.overview)
        assertEquals(
            listOf(
                LookupCall(key, "Film", 2020, OmdbMediaType.MOVIE),
                LookupCall(key, "Film", null, OmdbMediaType.MOVIE),
            ),
            remote.lookupCalls,
        )
        assertTrue(remote.searchCalls.isEmpty())
    }

    @Test
    fun metadataFallsBackToSearchAndDetailsById() = runBlocking {
        val remote = FakeRemote()
        remote.searchHandler = { _, year, _ ->
            if (year == null) {
                listOf(OmdbSearchResult("tt1", "Film", "2020", OmdbMediaType.MOVIE, null))
            } else {
                emptyList()
            }
        }
        remote.byIdHandler = { id -> if (id == "tt1") metadata(overview = "Full plot") else null }
        val repo = OmdbRepository(remote, FakeKeyStore(key))

        val result = repo.metadataFor(movie())
        assertEquals("Full plot", result?.overview)
        assertEquals(
            listOf(
                SearchCall(key, "Film", 2020, OmdbMediaType.MOVIE),
                SearchCall(key, "Film", null, OmdbMediaType.MOVIE),
            ),
            remote.searchCalls,
        )
        assertEquals(listOf("tt1"), remote.byIdCalls)
    }

    @Test
    fun metadataFallsBackToSearchFieldsWhenDetailsMissing() = runBlocking {
        val remote = FakeRemote()
        remote.searchHandler = { _, year, _ ->
            if (year != null) {
                emptyList()
            } else {
                listOf(
                    OmdbSearchResult(
                        imdbId = "tt9",
                        title = "Film",
                        year = "2020",
                        mediaType = OmdbMediaType.MOVIE,
                        posterUrl = "https://example.com/search.jpg",
                    ),
                )
            }
        }
        remote.byIdHandler = { null }
        val repo = OmdbRepository(remote, FakeKeyStore(key))

        val result = repo.metadataFor(movie())
        assertEquals("tt9", result?.imdbId)
        assertEquals("Film", result?.title)
        assertEquals("https://example.com/search.jpg", result?.posterUrl)
        assertNull(result?.overview)
        assertTrue(result?.genres?.isEmpty() == true)
    }

    @Test
    fun metadataSeriesUsesSeriesTypeAndCachesEmptyResult() = runBlocking {
        val remote = FakeRemote()
        var lookupAnswer: OmdbMetadata? = metadata(title = "Breaking Bad")
        remote.lookupHandler = { _, _, type ->
            if (type == OmdbMediaType.SERIES) lookupAnswer else null
        }
        val repo = OmdbRepository(remote, FakeKeyStore(key))
        val series = Channel(
            id = "s1",
            name = "Breaking Bad",
            url = "http://example/series",
            kind = ChannelKind.SERIES,
        )

        val found = repo.metadataFor(series)
        assertEquals("Breaking Bad", found?.title)
        assertEquals(
            listOf(LookupCall(key, "Breaking Bad", null, OmdbMediaType.SERIES)),
            remote.lookupCalls,
        )

        lookupAnswer = null
        remote.lookupCalls.clear()
        remote.searchHandler = { _, _, _ -> emptyList() }
        val missing = Channel(
            id = "s2",
            name = "No Show",
            url = "http://example/series2",
            kind = ChannelKind.SERIES,
        )
        assertNull(repo.metadataFor(missing))
        assertNull(repo.metadataFor(missing))
        assertEquals(
            listOf(LookupCall(key, "No Show", null, OmdbMediaType.SERIES)),
            remote.lookupCalls,
        )
        assertEquals(1, remote.searchCalls.size)
    }

    @Test
    fun disconnectClearsKeyAndCache() = runBlocking {
        val remote = FakeRemote()
        remote.lookupHandler = { _, _, _ -> metadata() }
        val keys = FakeKeyStore(key)
        val repo = OmdbRepository(remote, keys)

        assertNotNull(repo.metadataFor(movie()))
        repo.disconnect()
        assertNull(keys.value)
        assertNull(repo.metadataFor(movie()))

        assertEquals(OmdbConnectResult.CONNECTED, repo.connect(key))
        assertNotNull(repo.metadataFor(movie()))
        assertEquals(2, remote.lookupCalls.size)
    }
}
