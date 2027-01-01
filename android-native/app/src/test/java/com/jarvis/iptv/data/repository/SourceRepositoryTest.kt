package com.jarvis.iptv.data.repository

import com.jarvis.iptv.data.backup.BackupListEntry
import com.jarvis.iptv.data.backup.BackupPayload
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelRef
import com.jarvis.iptv.data.model.CustomCategory
import com.jarvis.iptv.data.model.FormDraft
import com.jarvis.iptv.data.model.PlaybackPositionEntry
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.data.model.SavedList
import com.jarvis.iptv.data.model.SavedListEdit
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.model.SourceMode
import com.jarvis.iptv.data.model.WatchHistory
import com.jarvis.iptv.data.model.WatchHistoryEntry
import com.jarvis.iptv.data.remote.M3uParser
import com.jarvis.iptv.data.remote.M3uRemote
import com.jarvis.iptv.data.remote.StalkerCategoryLookup
import com.jarvis.iptv.data.remote.StalkerLoadResult
import com.jarvis.iptv.data.remote.StalkerRemote
import com.jarvis.iptv.data.remote.StalkerSeason
import com.jarvis.iptv.data.remote.XtreamEpisode
import com.jarvis.iptv.data.remote.XtreamLoadResult
import com.jarvis.iptv.data.remote.XtreamRemote
import com.jarvis.iptv.data.storage.PersistedData
import com.jarvis.iptv.data.storage.SourceStorage
import com.jarvis.iptv.data.storage.StoredChannels
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SourceRepositoryTest {
    private class FakeStorage(
        initial: PersistedData = PersistedData(null, emptyList(), emptySet(), null),
    ) : SourceStorage {
        var data: PersistedData = initial
        var loadAllCalls = 0
        val savedDrafts = mutableListOf<FormDraft>()
        val savedSources = mutableListOf<SourceConfig?>()
        val savedChannels = mutableListOf<Triple<SourceConfig?, List<Channel>, ProviderGroups>>()
        val savedFavorites = mutableListOf<Set<String>>()
        val savedHiddenGroups = mutableListOf<ProviderGroups>()
        val savedActiveStates = mutableListOf<Pair<Set<String>, String?>>()
        val savedFavoritesByList = mutableListOf<Map<String, Set<String>>>()
        val savedFavoriteChannelsByList = mutableListOf<Map<String, List<Channel>>>()
        val savedHiddenGroupsByList = mutableListOf<Map<String, ProviderGroups>>()
        val savedHiddenChannelsByList = mutableListOf<Map<String, Set<String>>>()
        val savedCategories = mutableListOf<List<CustomCategory>>()
        val listLoads = mutableListOf<String>()
        val savedHistory = mutableListOf<List<WatchHistoryEntry>>()
        val savedListsWrites = mutableListOf<List<SavedList>>()
        val listChannelWrites = mutableListOf<Triple<SavedList, List<Channel>, ProviderGroups>>()
        val deletedListIds = mutableListOf<String>()
        val listFiles = mutableMapOf<String, StoredChannels>()
        val order = mutableListOf<String>()
        var clearCount = 0
        var failingListId: String? = null
        var gatedListId: String? = null
        var gateEntered: CompletableDeferred<Unit>? = null
        var gateRelease: CompletableDeferred<Unit>? = null

        override suspend fun loadAll(): PersistedData {
            loadAllCalls++
            return data
        }

        override suspend fun saveDraft(draft: FormDraft) {
            savedDrafts += draft
            data = data.copy(draft = draft)
        }

        override suspend fun saveSource(source: SourceConfig?) {
            order += "source"
            savedSources += source
            data = data.copy(source = source)
        }

        override suspend fun saveChannels(
            source: SourceConfig?,
            channels: List<Channel>,
            groups: ProviderGroups,
        ) {
            order += "channels"
            savedChannels += Triple(source, channels, groups)
            data = data.copy(channels = channels, providerGroups = groups)
        }

        override suspend fun saveFavorites(ids: Set<String>) {
            savedFavorites += ids
            data = data.copy(favorites = ids)
        }

        override suspend fun saveHiddenGroups(groups: ProviderGroups) {
            savedHiddenGroups += groups
            data = data.copy(hiddenGroups = groups)
        }

        override suspend fun saveActiveState(activeListIds: Set<String>, currentListId: String?) {
            savedActiveStates += activeListIds to currentListId
            data = data.copy(activeListIds = activeListIds, currentListId = currentListId)
        }

        override suspend fun saveFavoritesByList(favorites: Map<String, Set<String>>) {
            savedFavoritesByList += favorites
            data = data.copy(favoritesByList = favorites)
        }

        override suspend fun saveFavoriteChannelsByList(channels: Map<String, List<Channel>>) {
            savedFavoriteChannelsByList += channels
            data = data.copy(favoriteChannelsByList = channels)
        }

        override suspend fun saveHiddenGroupsByList(groups: Map<String, ProviderGroups>) {
            savedHiddenGroupsByList += groups
            data = data.copy(hiddenGroupsByList = groups)
        }

        override suspend fun saveHiddenChannelsByList(hidden: Map<String, Set<String>>) {
            savedHiddenChannelsByList += hidden
            data = data.copy(hiddenChannelsByList = hidden)
        }

        override suspend fun saveCustomCategories(categories: List<CustomCategory>) {
            savedCategories += categories
            data = data.copy(customCategories = categories)
        }

        override suspend fun saveHistory(entries: List<WatchHistoryEntry>) {
            savedHistory += entries
            data = data.copy(history = entries)
        }

        override suspend fun savePlaybackPositions(entries: List<PlaybackPositionEntry>) {
            data = data.copy(playbackPositions = entries)
        }

        override suspend fun clearSourceAndChannels() {
            clearCount++
            data = data.copy(source = null, channels = emptyList())
        }

        override suspend fun saveSavedLists(lists: List<SavedList>) {
            savedListsWrites += lists
            data = data.copy(savedLists = lists)
        }

        override suspend fun saveListChannels(
            list: SavedList,
            channels: List<Channel>,
            groups: ProviderGroups,
        ) {
            listChannelWrites += Triple(list, channels, groups)
            listFiles[list.id] = StoredChannels(channels, groups)
        }

        override suspend fun loadListChannels(list: SavedList): StoredChannels? {
            listLoads += list.id
            if (list.id == failingListId) {
                throw IllegalStateException("simulated list load failure")
            }
            if (list.id == gatedListId) {
                gateEntered?.complete(Unit)
                gateRelease?.await()
            }
            return listFiles[list.id]
        }

        override suspend fun deleteListChannels(listId: String) {
            deletedListIds += listId
            listFiles.remove(listId)
        }
    }

    private class FakeM3u : M3uRemote {
        var content: String = ""
        var error: Throwable? = null
        val calls = mutableListOf<Pair<String, String?>>()

        override suspend fun fetch(url: String, mac: String?): String {
            calls += url to mac
            error?.let { throw it }
            return content
        }
    }

    private class FakeXtream : XtreamRemote {
        var result: XtreamLoadResult = XtreamLoadResult(emptyList(), emptyList())
        var error: Throwable? = null
        val calls = mutableListOf<Triple<String, String, String>>()
        var episodes: List<XtreamEpisode> = emptyList()
        var episodesError: Throwable? = null
        val episodeCalls = mutableListOf<String>()

        override suspend fun load(
            host: String,
            username: String,
            password: String,
            onProgress: (String, String?) -> Unit,
        ): XtreamLoadResult {
            calls += Triple(host, username, password)
            error?.let { throw it }
            return result
        }

        override suspend fun loadEpisodes(
            host: String,
            username: String,
            password: String,
            seriesId: String,
        ): List<XtreamEpisode> {
            episodeCalls += seriesId
            episodesError?.let { throw it }
            return episodes
        }
    }

    data class ResolveCall(
        val portal: String,
        val mac: String,
        val kind: ChannelKind,
        val cmd: String,
        val episode: Int? = null,
    )

    private class FakeStalker : StalkerRemote {
        var result: StalkerLoadResult = StalkerLoadResult("", "", emptyList(), emptyList())
        var error: Throwable? = null
        var resolvedLink: String = ""
        val loadCalls = mutableListOf<Pair<String, String>>()
        val resolveCalls = mutableListOf<ResolveCall>()
        var seasons: List<StalkerSeason> = emptyList()
        var seasonsError: Throwable? = null
        val seasonCalls = mutableListOf<Triple<String, String, String>>()

        override suspend fun load(
            portalRaw: String,
            macRaw: String,
            onProgress: (String, String?) -> Unit,
        ): StalkerLoadResult {
            loadCalls += portalRaw to macRaw
            error?.let { throw it }
            return result
        }

        override suspend fun resolveLink(
            portalRaw: String,
            macRaw: String,
            kind: ChannelKind,
            cmd: String,
            episode: Int?,
        ): String {
            resolveCalls += ResolveCall(portalRaw, macRaw, kind, cmd, episode)
            return resolvedLink
        }

        override suspend fun loadSeasons(
            portalRaw: String,
            macRaw: String,
            seriesId: String,
        ): List<StalkerSeason> {
            seasonCalls += Triple(portalRaw, macRaw, seriesId)
            seasonsError?.let { throw it }
            return seasons
        }

        var archiveLink: String = ""
        val archiveCalls = mutableListOf<ArchiveCall>()
        var searchResult: List<Channel> = emptyList()
        var searchError: Throwable? = null
        val searchCalls = mutableListOf<SearchCall>()
        var liveCategoriesResult: StalkerCategoryLookup? = null
        var liveCategoriesError: Throwable? = null
        val categoryCalls = mutableListOf<Pair<String, String>>()

        override suspend fun liveCategories(
            portalRaw: String,
            macRaw: String,
        ): StalkerCategoryLookup? {
            categoryCalls += portalRaw to macRaw
            liveCategoriesError?.let { throw it }
            return liveCategoriesResult
        }

        override suspend fun resolveArchiveLink(
            portalRaw: String,
            macRaw: String,
            cmd: String,
            startMs: Long,
            endMs: Long,
        ): String {
            archiveCalls += ArchiveCall(portalRaw, macRaw, cmd, startMs, endMs)
            return archiveLink
        }

        override suspend fun search(
            portalRaw: String,
            macRaw: String,
            kind: ChannelKind?,
            query: String,
        ): List<Channel> {
            searchCalls += SearchCall(portalRaw, macRaw, kind, query)
            searchError?.let { throw it }
            return searchResult
        }
    }

    data class SearchCall(
        val portal: String,
        val mac: String,
        val kind: ChannelKind?,
        val query: String,
    )

    data class ArchiveCall(
        val portal: String,
        val mac: String,
        val cmd: String,
        val startMs: Long,
        val endMs: Long,
    )

    private fun channel(
        id: String,
        name: String = id,
        url: String = "",
        kind: ChannelKind = ChannelKind.LIVE,
        cmd: String? = null,
        stalker: Boolean = false,
    ) = Channel(id = id, name = name, url = url, kind = kind, cmd = cmd, stalker = stalker)

    private val m3uContent = """
        #EXTINF:-1 tvg-id="one",One
        http://example.com/one
        #EXTINF:-1 tvg-id="two",Two
        http://example.com/two
    """.trimIndent()

    private val xtreamSource = SourceConfig.Xtream(
        host = "http://xtream.example:8080",
        username = "user",
        password = "pass",
        sourceId = "xtream-old",
    )

    @Test
    fun hydrateLoadsStoredStateAndRestoresXtream() = runTest {
        val channels = listOf(
            channel("live-1", "One", "http://xtream.example/live/1.m3u8"),
            channel("vod-2", "Two", "http://xtream.example/movie/2.mp4", ChannelKind.VOD),
        )
        val draft = FormDraft(
            mode = SourceMode.XTREAM,
            host = xtreamSource.host,
            username = xtreamSource.username,
            password = xtreamSource.password,
        )
        val storage = FakeStorage(
            PersistedData(
                source = xtreamSource,
                channels = channels,
                favorites = setOf("live-1", "vod-2"),
                draft = draft,
            ),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)

        repo.hydrate()

        val state = repo.state.value
        assertTrue(state.hydrated)
        assertEquals(xtreamSource, state.source)
        assertEquals(channels, state.channels)
        assertEquals(setOf("live-1", "vod-2"), state.favorites)
        assertFalse(state.loading)
        assertNull(state.error)
        assertEquals(draft, repo.loadStoredDraft())
        assertEquals(1, storage.loadAllCalls)
    }

    @Test
    fun loadM3uUrlSuccessPersistsAndClearsError() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        val url = "http://example.com/list.m3u"

        val result = repo.loadM3uUrl(url, "00:1a:79:aa:bb:cc")

        assertTrue(result.isSuccess)
        val state = repo.state.value
        val source = state.source as SourceConfig.M3uUrl
        assertEquals(url, source.url)
        assertEquals("00:1A:79:AA:BB:CC", source.mac)
        assertTrue(source.sourceId.startsWith("local-m3u-"))
        assertEquals(2, state.channels.size)
        assertEquals(listOf("One", "Two"), state.channels.map { it.name })
        assertFalse(state.loading)
        assertNull(state.error)
        assertEquals(listOf(url to "00:1A:79:AA:BB:CC"), m3u.calls)
        assertEquals(listOf("channels", "source"), storage.order)
        assertEquals(listOf(source), storage.savedSources)
        assertEquals(
            listOf(Triple(source, state.channels, state.providerGroups)),
            storage.savedChannels,
        )
    }

    @Test
    fun loadM3uSeriesExposesGroupedSeriesAndEmbeddedEpisodes() = runTest {
        val storage = FakeStorage()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        val content = """
            #EXTINF:-1 group-title="Seriale",Beta Show S01 E02
            http://example.com/series/u/p/2.mp4
            #EXTINF:-1 group-title="Seriale",Alpha Show S01 E02
            http://example.com/series/u/p/4.mp4
            #EXTINF:-1 group-title="Seriale",Beta Show S01 E01
            http://example.com/series/u/p/1.mp4
            #EXTINF:-1 group-title="Seriale",Alpha Show S01 E01
            http://example.com/series/u/p/3.mp4
        """.trimIndent()

        assertTrue(repo.loadM3uRaw(content).isSuccess)
        val state = repo.state.value
        assertEquals(listOf("Alpha Show", "Beta Show"), state.channels.map { it.name })
        assertEquals(ChannelKind.SERIES, state.channels[0].kind)

        val alpha = state.channels[0]
        val episodes = repo.loadEpisodes(alpha)
        assertEquals(
            listOf(
                "http://example.com/series/u/p/3.mp4",
                "http://example.com/series/u/p/4.mp4",
            ),
            episodes.map { it.channel.url },
        )
        assertEquals(listOf(1 to 1, 1 to 2), episodes.map { it.seasonNumber to it.episodeNumber })
        assertTrue(episodes.all { it.channel.seriesId == alpha.seriesId })

        val first = episodes.first().channel
        val syntheticParent = first.copy(
            id = "series-${first.seriesId}",
            name = alpha.name,
            seasonNumber = null,
            episodeNumber = null,
        )
        assertEquals(
            episodes.map { it.channel.url },
            repo.loadEpisodes(syntheticParent).map { it.channel.url },
        )

        val entry = WatchHistory.record(
            existing = emptyList(),
            channel = first,
            watchedAt = 1_000L,
            listId = state.currentListId,
        ).single()
        val resolved = repo.resolveHistoryEpisodeWithEpisodes(entry)
        assertNotNull(resolved)
        assertEquals(first.url, resolved?.channel?.url)
        assertEquals(2, resolved?.episodes?.size)
    }

    @Test
    fun loadM3uUrlFailureKeepsPreviousSource() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        assertTrue(repo.loadM3uUrl("http://example.com/list.m3u", null).isSuccess)
        val previous = repo.state.value
        m3u.error = IllegalStateException("Playlist-ul a răspuns HTTP 454")

        val result = repo.loadM3uUrl("http://example.com/other.m3u", null)

        assertTrue(result.isFailure)
        assertEquals("Playlist-ul a răspuns HTTP 454", result.exceptionOrNull()?.message)
        val state = repo.state.value
        assertEquals(previous.source, state.source)
        assertEquals(previous.channels, state.channels)
        assertEquals("Playlist-ul a răspuns HTTP 454", state.error)
        assertFalse(state.loading)
        assertEquals(1, storage.savedSources.size)
        assertEquals(1, storage.savedChannels.size)
    }

    @Test
    fun loadStalkerFailureKeepsPreviousSourceAndMessage() = runTest {
        val previousSource = SourceConfig.M3uUrl(
            url = "http://example.com/list.m3u",
            mac = "00:1A:79:AA:BB:CC",
            sourceId = "local-m3u-1",
        )
        val previousChannels = listOf(channel("one", "One", "http://example.com/one"))
        val storage = FakeStorage(
            PersistedData(previousSource, previousChannels, setOf("one"), null),
        )
        val stalker = FakeStalker().apply {
            error = IllegalStateException("Portalul a răspuns HTTP 503")
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        repo.hydrate()

        val result = repo.loadStalker("http://portal.example/c/", "00:1A:79:AA:BB:CC")

        assertTrue(result.isFailure)
        assertEquals("Portalul a răspuns HTTP 503", result.exceptionOrNull()?.message)
        val state = repo.state.value
        assertEquals(previousSource, state.source)
        assertEquals(previousChannels, state.channels)
        assertEquals("Portalul a răspuns HTTP 503", state.error)
        assertFalse(state.loading)
        assertTrue(storage.savedSources.isEmpty())
    }

    @Test
    fun clearSourceRemovesOnlySourceAndChannels() = runTest {
        val source = SourceConfig.Xtream("http://x", "u", "p", "xtream-1")
        val channels = listOf(channel("live-1", "One", "http://x/1"))
        val storage = FakeStorage(
            PersistedData(source, channels, setOf("live-1", "live-2"), null),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        repo.clearSource()

        val state = repo.state.value
        assertNull(state.source)
        assertTrue(state.channels.isEmpty())
        assertTrue(state.favorites.isEmpty())
        assertTrue(state.hydrated)
        assertEquals(1, storage.clearCount)
        assertNull(storage.data.source)
        assertTrue(storage.data.channels.isEmpty())
    }

    @Test
    fun resolveStreamHandlesDirectStalkerAndMissing() = runTest {
        val portal = "http://portal.example/c/"
        val mac = "00:1A:79:AA:BB:CC"
        val source = SourceConfig.Stalker(portal = portal, mac = mac, sourceId = "stalker-1")
        val storage = FakeStorage(
            PersistedData(source, emptyList(), emptySet(), null),
        )
        val stalker = FakeStalker().apply { resolvedLink = "http://cdn.example/live/1.m3u8" }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        repo.hydrate()

        val direct = channel("direct", "Direct", "http://example.com/stream.m3u8")
        assertEquals("http://example.com/stream.m3u8", repo.resolveStream(direct))
        assertTrue(stalker.resolveCalls.isEmpty())

        val cmd = "create_link ffrt http://portal.example/1"
        val stalkerChannel = channel("stalker-1", "Stalker", kind = ChannelKind.VOD, cmd = cmd, stalker = true)
        assertEquals("http://cdn.example/live/1.m3u8", repo.resolveStream(stalkerChannel))
        assertEquals(listOf(ResolveCall(portal, mac, ChannelKind.VOD, cmd)), stalker.resolveCalls)

        val missing = channel("missing", "Missing")
        val missingError = runCatching { repo.resolveStream(missing) }.exceptionOrNull()
        assertEquals("Canalul nu are un stream valid.", missingError?.message)

        val series = channel("series", "Series", kind = ChannelKind.SERIES, stalker = true)
        val seriesError = runCatching { repo.resolveStream(series) }.exceptionOrNull()
        assertEquals("Serialul nu are episoade disponibile.", seriesError?.message)

        stalker.resolvedLink = ""
        val blankLinkError = runCatching { repo.resolveStream(stalkerChannel) }.exceptionOrNull()
        assertEquals("Portalul nu a returnat un link de redare.", blankLinkError?.message)
    }

    @Test
    fun resolveStreamPassesEpisodeNumberForSeriesEpisodes() = runTest {
        val portal = "http://portal.example/c/"
        val mac = "00:1A:79:AA:BB:CC"
        val source = SourceConfig.Stalker(portal = portal, mac = mac, sourceId = "stalker-1")
        val storage = FakeStorage(PersistedData(source, emptyList(), emptySet(), null))
        val stalker = FakeStalker().apply { resolvedLink = "http://cdn.example/series/e2.mp4" }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        repo.hydrate()
        val episode = Channel(
            id = "stalker-series-6461:6461-s1-e2",
            name = "Show · S01E02",
            kind = ChannelKind.SERIES,
            cmd = "c2Vhc29uMQ==",
            stalker = true,
            seriesId = "6461:6461",
            seasonNumber = 1,
            episodeNumber = 2,
        )

        assertEquals("http://cdn.example/series/e2.mp4", repo.resolveStream(episode))
        assertEquals(
            listOf(ResolveCall(portal, mac, ChannelKind.SERIES, "c2Vhc29uMQ==", 2)),
            stalker.resolveCalls,
        )
    }

    @Test
    fun resolveStreamAndHeadersUseSecondaryListSource() = runTest {
        val portalA = "http://portal-a.example/c/"
        val portalB = "http://portal-b.example/c/"
        val macA = "00:1A:79:AA:BB:CC"
        val macB = "00:1A:79:11:22:33"
        val sourceA = SourceConfig.Stalker(portal = portalA, mac = macA, sourceId = "stalker-a")
        val sourceB = SourceConfig.Stalker(portal = portalB, mac = macB, sourceId = "stalker-b")
        val listA = SavedList("list-a", "Alpha", sourceA, channelCount = 1)
        val listB = SavedList("list-b", "Beta", sourceB, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = sourceA,
                channels = listOf(channel("a-1", "A1", "http://cdn.example/a.m3u8")),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(listA, listB),
                activeListIds = setOf("list-a"),
                currentListId = "list-a",
            ),
        )
        val stalker = FakeStalker().apply { resolvedLink = "http://cdn.example/b.m3u8" }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        repo.hydrate()

        val secondaryChannel = channel(
            "b-stalker",
            "B Stalker",
            kind = ChannelKind.LIVE,
            cmd = "create_link x",
            stalker = true,
        )
        assertEquals("http://cdn.example/b.m3u8", repo.resolveStream(secondaryChannel, "list-b"))
        assertEquals(
            listOf(ResolveCall(portalB, macB, ChannelKind.LIVE, "create_link x")),
            stalker.resolveCalls,
        )

        val headers = repo.streamHeaders(secondaryChannel, "list-b")
        assertEquals("mac=$macB; stb_lang=en; timezone=Europe/Bucharest", headers["Cookie"])
        assertEquals("http://portal-b.example/c/", headers["Referer"])

        // The active provider stays untouched when resolving the cached secondary list.
        assertEquals("list-a", repo.state.value.currentListId)
        assertEquals(sourceA, repo.state.value.source)
    }

    @Test
    fun loadEpisodesBuildsStalkerEpisodeChannels() = runTest {
        val portal = "http://portal.example/c/"
        val mac = "00:1A:79:AA:BB:CC"
        val source = SourceConfig.Stalker(portal = portal, mac = mac, sourceId = "stalker-1")
        val storage = FakeStorage(PersistedData(source, emptyList(), emptySet(), null))
        val stalker = FakeStalker().apply {
            seasons = listOf(
                StalkerSeason(1, "cmd-season-1", listOf(1, 2)),
                StalkerSeason(2, "cmd-season-2", listOf(1)),
            )
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        repo.hydrate()
        val series = Channel(
            id = "stalker-series-6461:6461",
            name = "A Show",
            logo = "http://img/show.jpg",
            group = "Shows",
            kind = ChannelKind.SERIES,
            year = 2018,
            seriesId = "6461:6461",
            stalker = true,
        )

        val episodes = repo.loadEpisodes(series)

        assertEquals(
            listOf(1 to 1, 1 to 2, 2 to 1),
            episodes.map { it.seasonNumber to it.episodeNumber },
        )
        assertTrue(episodes.all { it.channel.year == 2018 })
        assertEquals(
            listOf("A Show · S01E01", "A Show · S01E02", "A Show · S02E01"),
            episodes.map { it.channel.name },
        )
        val first = episodes.first()
        assertEquals("stalker-series-6461:6461-s1-e1", first.channel.id)
        assertEquals("cmd-season-1", first.channel.cmd)
        assertEquals(ChannelKind.SERIES, first.channel.kind)
        assertEquals("6461:6461", first.channel.seriesId)
        assertEquals(1, first.channel.seasonNumber)
        assertEquals(1, first.channel.episodeNumber)
        assertTrue(first.channel.stalker)
        assertEquals("http://img/show.jpg", first.channel.logo)
        assertEquals("Shows", first.channel.group)
        assertEquals("", first.channel.url)
        assertEquals("cmd-season-2", episodes.last().channel.cmd)
        assertEquals(listOf(Triple(portal, mac, "6461:6461")), stalker.seasonCalls)
    }

    @Test
    fun loadEpisodesBackfillsMissingSeriesYearFromPortalSearch() = runTest {
        val portal = "http://portal.example/c/"
        val mac = "00:1A:79:AA:BB:CC"
        val source = SourceConfig.Stalker(portal = portal, mac = mac, sourceId = "stalker-1")
        val storage = FakeStorage(PersistedData(source, emptyList(), emptySet(), null))
        val stalker = FakeStalker().apply {
            seasons = listOf(StalkerSeason(4, "cmd-season-4", listOf(1, 2)))
            searchResult = listOf(
                Channel(
                    id = "stalker-series-3673:3673",
                    name = "Charmed",
                    kind = ChannelKind.SERIES,
                    year = 2018,
                    seriesId = "3673:3673",
                    stalker = true,
                ),
            )
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        repo.hydrate()
        val legacySeries = Channel(
            id = "stalker-series-3673:3673",
            name = "Charmed",
            kind = ChannelKind.SERIES,
            seriesId = "3673:3673",
            stalker = true,
        )

        val episodes = repo.loadEpisodes(legacySeries)

        assertEquals(listOf(2018, 2018), episodes.map { it.channel.year })
        assertEquals(
            listOf(SearchCall(portal, mac, ChannelKind.SERIES, "Charmed")),
            stalker.searchCalls,
        )

        val again = repo.loadEpisodes(legacySeries)
        assertEquals(listOf(2018, 2018), again.map { it.channel.year })
        assertEquals(1, stalker.searchCalls.size)
    }

    @Test
    fun resolveChannelYearBackfillsLegacyChannelOnceAndIgnoresErrors() = runTest {
        val portal = "http://portal.example/c/"
        val mac = "00:1A:79:AA:BB:CC"
        val source = SourceConfig.Stalker(portal = portal, mac = mac, sourceId = "stalker-1")
        val storage = FakeStorage(PersistedData(source, emptyList(), emptySet(), null))
        val stalker = FakeStalker().apply {
            searchResult = listOf(
                Channel(
                    id = "stalker-series-3673:3673",
                    name = "Charmed",
                    kind = ChannelKind.SERIES,
                    year = 2018,
                    seriesId = "3673:3673",
                    stalker = true,
                ),
            )
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        repo.hydrate()
        val legacy = Channel(
            id = "stalker-series-3673:3673",
            name = "Charmed",
            kind = ChannelKind.SERIES,
            seriesId = "3673:3673",
            stalker = true,
        )

        assertEquals(2018, repo.resolveChannelYear(legacy).year)
        assertEquals(2018, repo.resolveChannelYear(legacy).year)
        assertEquals(1, stalker.searchCalls.size)
        assertEquals(ChannelKind.SERIES, stalker.searchCalls.single().kind)
        assertEquals("Charmed", stalker.searchCalls.single().query)

        val known = legacy.copy(year = 2018)
        assertEquals(known, repo.resolveChannelYear(known))
        assertEquals(1, stalker.searchCalls.size)

        stalker.searchError = IllegalStateException("portal offline")
        val other = legacy.copy(id = "stalker-series-999", seriesId = "999", name = "Other Show")
        assertEquals(other, repo.resolveChannelYear(other))
    }

    @Test
    fun loadEpisodesBuildsXtreamEpisodeChannels() = runTest {
        val storage = FakeStorage(PersistedData(xtreamSource, emptyList(), emptySet(), null))
        val xtream = FakeXtream().apply {
            episodes = listOf(
                XtreamEpisode(1, 1, "Pilot", "http://xtream.example:8080/series/user/pass/9001.mkv"),
                XtreamEpisode(1, 2, null, "http://xtream.example:8080/series/user/pass/9002.mp4"),
            )
        }
        val repo = SourceRepository(storage, FakeM3u(), xtream, FakeStalker(), scope = this)
        repo.hydrate()
        val series = Channel(
            id = "series-301",
            name = "Show One",
            logo = "http://i/3.jpg",
            group = "Shows",
            kind = ChannelKind.SERIES,
            year = 2020,
            seriesId = "301",
        )

        val episodes = repo.loadEpisodes(series)

        assertEquals(2, episodes.size)
        assertTrue(episodes.all { it.channel.year == 2020 })
        val first = episodes.first()
        assertEquals("series-301-s1-e1", first.channel.id)
        assertEquals("Show One · S01E01 · Pilot", first.channel.name)
        assertEquals("Pilot", first.title)
        assertEquals("http://xtream.example:8080/series/user/pass/9001.mkv", first.channel.url)
        assertEquals(ChannelKind.SERIES, first.channel.kind)
        assertEquals("301", first.channel.seriesId)
        assertEquals(1, first.channel.seasonNumber)
        assertEquals(1, first.channel.episodeNumber)
        assertFalse(first.channel.stalker)
        assertEquals("Show One · S01E02", episodes.last().channel.name)
        assertNull(episodes.last().title)
        assertEquals(listOf("301"), xtream.episodeCalls)
    }

    @Test
    fun loadEpisodesRejectsSeriesWithoutId() = runTest {
        val repo = SourceRepository(FakeStorage(), FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()
        val series = channel("series", "Series", kind = ChannelKind.SERIES, stalker = true)

        val error = runCatching { repo.loadEpisodes(series) }.exceptionOrNull()

        assertEquals("Serialul nu are un ID valid.", error?.message)
    }

    @Test
    fun resolveHistoryEpisodeReturnsCachedChannelWithoutNetwork() = runTest {
        val portal = "http://portal.example/c/"
        val mac = "00:1A:79:AA:BB:CC"
        val source = SourceConfig.Stalker(portal = portal, mac = mac, sourceId = "stalker-1")
        val live = channel("live-1", "One", "http://example.com/one")
        val storage = FakeStorage(PersistedData(source, listOf(live), emptySet(), null))
        val stalker = FakeStalker()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        repo.hydrate()
        val entry = WatchHistoryEntry("live-1", 1000L, "One", ChannelKind.LIVE)

        assertEquals(live, repo.resolveHistoryEpisode(entry))
        assertTrue(stalker.seasonCalls.isEmpty())
    }

    @Test
    fun resolveHistoryEpisodeRefetchesSeriesEpisodesForStoredEpisodeEntry() = runTest {
        val portal = "http://portal.example/c/"
        val mac = "00:1A:79:AA:BB:CC"
        val source = SourceConfig.Stalker(portal = portal, mac = mac, sourceId = "stalker-1")
        val parent = Channel(
            id = "stalker-series-6461:6461",
            name = "A Show",
            group = "Shows",
            kind = ChannelKind.SERIES,
            seriesId = "6461:6461",
            stalker = true,
        )
        val storage = FakeStorage(PersistedData(source, listOf(parent), emptySet(), null))
        val stalker = FakeStalker().apply {
            seasons = listOf(StalkerSeason(1, "cmd-season-1", listOf(1, 2)))
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        repo.hydrate()
        val entry = WatchHistoryEntry(
            channelId = "stalker-series-6461:6461-s1-e2",
            watchedAt = 2000L,
            name = "A Show · S01E02",
            kind = ChannelKind.SERIES,
            group = "Shows",
            logo = null,
            seriesId = "6461:6461",
            seasonNumber = 1,
            episodeNumber = 2,
            year = 2018,
        )

        val resolved = repo.resolveHistoryEpisode(entry)

        assertEquals("stalker-series-6461:6461-s1-e2", resolved?.id)
        assertEquals("cmd-season-1", resolved?.cmd)
        assertEquals(2, resolved?.episodeNumber)
        assertEquals(2018, resolved?.year)
        assertEquals(listOf(Triple(portal, mac, "6461:6461")), stalker.seasonCalls)
    }

    @Test
    fun resolveHistoryEpisodeWithEpisodesReturnsWholeSeriesList() = runTest {
        val portal = "http://portal.example/c/"
        val mac = "00:1A:79:AA:BB:CC"
        val source = SourceConfig.Stalker(portal = portal, mac = mac, sourceId = "stalker-1")
        val parent = Channel(
            id = "stalker-series-6461:6461",
            name = "A Show",
            group = "Shows",
            kind = ChannelKind.SERIES,
            seriesId = "6461:6461",
            stalker = true,
        )
        val storage = FakeStorage(PersistedData(source, listOf(parent), emptySet(), null))
        val stalker = FakeStalker().apply {
            seasons = listOf(StalkerSeason(1, "cmd-season-1", listOf(1, 2)))
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        repo.hydrate()
        val entry = WatchHistoryEntry(
            channelId = "stalker-series-6461:6461-s1-e2",
            watchedAt = 2000L,
            name = "A Show · S01E02",
            kind = ChannelKind.SERIES,
            group = "Shows",
            logo = null,
            seriesId = "6461:6461",
            seasonNumber = 1,
            episodeNumber = 2,
        )

        val resolved = repo.resolveHistoryEpisodeWithEpisodes(entry)

        assertEquals("stalker-series-6461:6461-s1-e2", resolved?.channel?.id)
        assertEquals(listOf(1, 2), resolved?.episodes?.map { it.episodeNumber })
        assertEquals(1, stalker.seasonCalls.size)
    }

    @Test
    fun resolveHistoryEpisodeReturnsNullWithoutSeriesMetadata() = runTest {
        val repo = SourceRepository(FakeStorage(), FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()
        val entry = WatchHistoryEntry("missing", 1000L, "Gone", ChannelKind.SERIES)

        assertNull(repo.resolveHistoryEpisode(entry))
    }

    @Test
    fun loadEpisodesDerivesSeriesIdFromLegacyStalkerChannelId() = runTest {
        val portal = "http://portal.example/c/"
        val mac = "00:1A:79:AA:BB:CC"
        val source = SourceConfig.Stalker(portal = portal, mac = mac, sourceId = "stalker-1")
        val storage = FakeStorage(PersistedData(source, emptyList(), emptySet(), null))
        val stalker = FakeStalker().apply {
            seasons = listOf(StalkerSeason(1, "cmd-season-1", listOf(1, 2)))
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        repo.hydrate()
        val legacySeries = Channel(
            id = "stalker-series-6461:6461",
            name = "Legacy Show",
            group = "Shows",
            kind = ChannelKind.SERIES,
            seriesId = null,
            stalker = true,
        )

        val episodes = repo.loadEpisodes(legacySeries)

        assertEquals(listOf(1, 2), episodes.map { it.episodeNumber })
        assertEquals("stalker-series-6461:6461-s1-e1", episodes.first().channel.id)
        assertEquals("6461:6461", episodes.first().channel.seriesId)
        assertEquals(listOf(Triple(portal, mac, "6461:6461")), stalker.seasonCalls)
    }

    @Test
    fun loadEpisodesDerivesSeriesIdFromLegacyXtreamChannelId() = runTest {
        val storage = FakeStorage(PersistedData(xtreamSource, emptyList(), emptySet(), null))
        val xtream = FakeXtream().apply {
            episodes = listOf(
                XtreamEpisode(1, 1, "Pilot", "http://xtream.example:8080/series/user/pass/9001.mkv"),
            )
        }
        val repo = SourceRepository(storage, FakeM3u(), xtream, FakeStalker(), scope = this)
        repo.hydrate()
        val legacySeries = Channel(
            id = "series-301",
            name = "Show One",
            kind = ChannelKind.SERIES,
            seriesId = null,
        )

        val episodes = repo.loadEpisodes(legacySeries)

        assertEquals(1, episodes.size)
        assertEquals("series-301-s1-e1", episodes.first().channel.id)
        assertEquals("301", episodes.first().channel.seriesId)
        assertEquals(listOf("301"), xtream.episodeCalls)
    }

    @Test
    fun resolveHistoryEpisodeFindsLegacyParentById() = runTest {
        val portal = "http://portal.example/c/"
        val mac = "00:1A:79:AA:BB:CC"
        val source = SourceConfig.Stalker(portal = portal, mac = mac, sourceId = "stalker-1")
        val legacyParent = Channel(
            id = "stalker-series-6461:6461",
            name = "A Show",
            logo = "http://img/show.jpg",
            group = "Shows",
            kind = ChannelKind.SERIES,
            seriesId = null,
            stalker = true,
        )
        val storage = FakeStorage(PersistedData(source, listOf(legacyParent), emptySet(), null))
        val stalker = FakeStalker().apply {
            seasons = listOf(StalkerSeason(1, "cmd-season-1", listOf(1, 2)))
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        repo.hydrate()
        val entry = WatchHistoryEntry(
            channelId = "stalker-series-6461:6461-s1-e2",
            watchedAt = 2000L,
            name = "A Show · S01E02",
            kind = ChannelKind.SERIES,
            group = "Shows",
            logo = null,
            seriesId = "6461:6461",
            seasonNumber = 1,
            episodeNumber = 2,
        )

        val resolved = repo.resolveHistoryEpisode(entry)

        assertEquals("stalker-series-6461:6461-s1-e2", resolved?.id)
        assertEquals("cmd-season-1", resolved?.cmd)
        assertEquals("http://img/show.jpg", resolved?.logo)
        assertEquals(1, stalker.seasonCalls.size)
    }

    @Test
    fun resolveStreamRequiresActiveStalkerSource() = runTest {
        val repo = SourceRepository(FakeStorage(), FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        val stalkerChannel = channel("s", "Stalker", kind = ChannelKind.LIVE, cmd = "create_link x", stalker = true)

        val error = runCatching { repo.resolveStream(stalkerChannel) }.exceptionOrNull()

        assertEquals("Sursa Stalker nu este activă — reîncarcă portalul din SRC.", error?.message)
    }

    @Test
    fun toggleGroupHiddenPersistsAndHydrates() = runTest {
        val storage = FakeStorage()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        repo.toggleGroupHidden(ChannelKind.LIVE, " News ")
        advanceUntilIdle()
        assertEquals(listOf("News"), repo.state.value.hiddenGroups.live)
        assertEquals(listOf("News"), storage.data.hiddenGroups.live)

        repo.setHiddenGroups(ChannelKind.VOD, listOf("Filme", " Filme ", "Sport"))
        advanceUntilIdle()
        assertEquals(listOf("Filme", "Sport"), repo.state.value.hiddenGroups.vod)

        val restored = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        restored.hydrate()
        assertEquals(listOf("News"), restored.state.value.hiddenGroups.live)
        assertEquals(listOf("Filme", "Sport"), restored.state.value.hiddenGroups.vod)

        restored.toggleGroupHidden(ChannelKind.LIVE, "News")
        advanceUntilIdle()
        assertTrue(restored.state.value.hiddenGroups.live.isEmpty())

        restored.setHiddenGroups(ChannelKind.VOD, emptyList())
        advanceUntilIdle()
        assertTrue(restored.state.value.hiddenGroups.vod.isEmpty())
    }

    @Test
    fun toggleFavoritePersists() = runTest {
        val storage = FakeStorage()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)

        repo.toggleFavorite("a")
        assertTrue(repo.isFavorite("a"))
        assertEquals(setOf("a"), repo.state.value.favorites)
        advanceUntilIdle()
        assertEquals(listOf(setOf("a")), storage.savedFavorites)

        repo.toggleFavorite("b")
        advanceUntilIdle()
        assertEquals(setOf("a", "b"), storage.savedFavorites.last())

        repo.toggleFavorite("a")
        assertFalse(repo.isFavorite("a"))
        advanceUntilIdle()
        assertEquals(setOf("b"), repo.state.value.favorites)
        assertEquals(setOf("b"), storage.savedFavorites.last())
        assertEquals(setOf("b"), storage.data.favorites)
    }

    @Test
    fun toggleFavoriteChannelPersistsSnapshotForOffListChannel() = runTest {
        val storage = FakeStorage()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()
        val series = Channel(
            id = "stalker-series-3673:3673",
            name = "Charmed",
            kind = ChannelKind.SERIES,
            year = 2018,
            seriesId = "3673:3673",
            stalker = true,
        )

        repo.toggleFavoriteChannel(series)
        advanceUntilIdle()

        assertEquals(setOf(series.id), repo.state.value.favorites)
        assertEquals(listOf(series), repo.state.value.favoriteChannels)
        assertEquals(mapOf("legacy" to listOf(series)), storage.data.favoriteChannelsByList)
        assertEquals(storage.data.favoriteChannelsByList, storage.savedFavoriteChannelsByList.last())

        val restored = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        restored.hydrate()
        assertEquals(setOf(series.id), restored.state.value.favorites)
        assertEquals(listOf(series), restored.state.value.favoriteChannels)

        restored.toggleFavoriteChannel(series)
        advanceUntilIdle()
        assertTrue(restored.state.value.favorites.isEmpty())
        assertTrue(restored.state.value.favoriteChannels.isEmpty())
        assertTrue(storage.data.favoriteChannelsByList.isEmpty())
    }

    @Test
    fun favoriteSnapshotsAreScopedPerProviderAndRestoredOnSwitch() = runTest {
        val sourceA = xtreamSource.copy(sourceId = "xtream-a")
        val sourceB = xtreamSource.copy(sourceId = "xtream-b")
        val listA = SavedList(id = "list-a", name = "A", source = sourceA, channelCount = 1)
        val listB = SavedList(id = "list-b", name = "B", source = sourceB, channelCount = 1)
        val snapA = Channel(
            id = "stalker-series-111",
            name = "A Show",
            kind = ChannelKind.SERIES,
            year = 2010,
            seriesId = "111",
            stalker = true,
        )
        val snapB = Channel(
            id = "stalker-series-3673:3673",
            name = "Charmed",
            kind = ChannelKind.SERIES,
            year = 2018,
            seriesId = "3673:3673",
            stalker = true,
        )
        val newSeries = Channel(
            id = "stalker-series-999",
            name = "New Show",
            kind = ChannelKind.SERIES,
            year = 2021,
            seriesId = "999",
            stalker = true,
        )
        val storage = FakeStorage(
            PersistedData(
                source = sourceB,
                channels = listOf(channel("b-ch", "B")),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(listA, listB),
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-b",
                favoritesByList = mapOf(
                    "list-a" to setOf(snapA.id),
                    "list-b" to setOf(snapB.id),
                ),
                favoriteChannelsByList = mapOf(
                    "list-a" to listOf(snapA),
                    "list-b" to listOf(snapB),
                ),
            ),
        )
        storage.listFiles["list-a"] = StoredChannels(listOf(channel("a-ch", "A")), ProviderGroups())
        storage.listFiles["list-b"] = StoredChannels(listOf(channel("b-ch", "B")), ProviderGroups())
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        assertEquals(listOf(snapB), repo.state.value.favoriteChannels)

        repo.toggleFavoriteChannel(newSeries)
        advanceUntilIdle()
        assertEquals(listOf(snapB, newSeries), repo.state.value.favoriteChannels)
        assertEquals(setOf(snapB.id, newSeries.id), storage.data.favoritesByList["list-b"])
        assertEquals(listOf(snapB, newSeries), storage.data.favoriteChannelsByList["list-b"])
        assertEquals(listOf(snapA), storage.data.favoriteChannelsByList["list-a"])

        assertTrue(repo.activateSavedList("list-a").isSuccess)
        assertEquals(setOf(snapA.id), repo.state.value.favorites)
        assertEquals(listOf(snapA), repo.state.value.favoriteChannels)
        assertTrue(repo.state.value.favoriteChannels.none { it.id == newSeries.id })
    }

    @Test
    fun recordWatchPrependsDedupesPersistsAndClears() = runTest {
        val storage = FakeStorage()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        val a = Channel(
            id = "a",
            name = "Alpha",
            url = "https://example.test/a.m3u8",
            group = "News",
            kind = ChannelKind.LIVE,
        )
        val b = Channel(
            id = "b",
            name = "Beta",
            url = "https://example.test/b.m3u8",
            group = "Movies",
            kind = ChannelKind.VOD,
        )

        repo.recordWatch(a)
        advanceUntilIdle()
        repo.recordWatch(b)
        advanceUntilIdle()
        assertEquals(listOf("b", "a"), repo.state.value.history.map { it.channelId })

        repo.recordWatch(a)
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), repo.state.value.history.map { it.channelId })
        assertEquals("Alpha", repo.state.value.history.first().name)
        assertEquals(listOf("a", "b"), storage.data.history.map { it.channelId })
        assertEquals(3, storage.savedHistory.size)

        repo.clearHistory()
        advanceUntilIdle()
        assertTrue(repo.state.value.history.isEmpty())
        assertTrue(storage.data.history.isEmpty())
    }

    @Test
    fun playbackPositionsPersistUpdateClearAndHydrate() = runTest {
        val storage = FakeStorage()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        repo.recordPlaybackPosition("vod-1", 45_000L)
        advanceUntilIdle()
        assertEquals(45_000L, repo.playbackPosition("vod-1"))
        assertEquals(45_000L, storage.data.playbackPositions.single().positionMs)

        repo.recordPlaybackPosition("vod-1", 90_000L)
        advanceUntilIdle()
        assertEquals(90_000L, repo.playbackPosition("vod-1"))
        assertEquals(1, storage.data.playbackPositions.size)

        repo.clearPlaybackPosition("vod-1")
        advanceUntilIdle()
        assertEquals(0L, repo.playbackPosition("vod-1"))
        assertTrue(storage.data.playbackPositions.isEmpty())

        repo.recordPlaybackPosition("vod-2", 12_000L)
        advanceUntilIdle()
        val hydrated = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        hydrated.hydrate()
        assertEquals(12_000L, hydrated.playbackPosition("vod-2"))
    }

    @Test
    fun hydrateLoadsStoredHistory() = runTest {
        val entries = listOf(
            WatchHistoryEntry(
                channelId = "ch-1",
                watchedAt = 1_700_000_000_000L,
                name = "Stored One",
                kind = ChannelKind.LIVE,
                group = "News",
            ),
        )
        val storage = FakeStorage(
            PersistedData(
                source = null,
                channels = emptyList(),
                favorites = emptySet(),
                draft = null,
                history = entries,
            ),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)

        repo.hydrate()

        assertEquals(entries, repo.state.value.history)
    }

    @Test
    fun draftDelegatesToStorage() = runTest {
        val storage = FakeStorage()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        val draft = FormDraft(
            mode = SourceMode.STALKER,
            portal = "http://portal.example/c/",
            mac = "00:1A:79:AA:BB:CC",
        )

        repo.saveDraft(draft)

        assertEquals(listOf(draft), storage.savedDrafts)
        assertEquals(draft, repo.loadStoredDraft())
        assertEquals(1, storage.loadAllCalls)
    }

    @Test
    fun loadM3uRawParsesAndPersistsLocalFile() = runTest {
        val storage = FakeStorage()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)

        val result = repo.loadM3uRaw(m3uContent)

        assertTrue(result.isSuccess)
        val state = repo.state.value
        val source = state.source as SourceConfig.M3uFile
        assertEquals("local-file", source.url)
        assertTrue(source.sourceId.startsWith("local-file-"))
        assertEquals(2, state.channels.size)
        assertEquals(listOf("channels", "source"), storage.order)
        assertFalse(state.loading)
        assertNull(state.error)
    }

    @Test
    fun loadM3uUrlStoresManualEpgUrlAndRejectsInvalidOne() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)

        val ok = repo.loadM3uUrl(
            "http://example.com/list.m3u",
            null,
            listName = "Cu EPG",
            epgUrl = " https://epg.test/manual.xml ",
        )
        assertTrue(ok.isSuccess)
        val source = repo.state.value.source as SourceConfig.M3uUrl
        assertEquals("https://epg.test/manual.xml", source.epgUrl)

        val bad = repo.loadM3uUrl(
            "http://example.com/list2.m3u",
            null,
            listName = "Fara EPG",
            epgUrl = "ftp://bad.test/epg.xml",
        )
        assertTrue(bad.isFailure)
        assertTrue(repo.state.value.error.orEmpty().contains("EPG"))
    }

    @Test
    fun loadM3uRawCombinesManualAndEmbeddedEpgUrlsAndRejectsInvalidManual() = runTest {
        val storage = FakeStorage()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        val content = "#EXTM3U url-tvg=\"https://epg.test/header.xml\"\n$m3uContent"

        val ok = repo.loadM3uRaw(
            content,
            listName = "Local",
            epgUrl = "https://epg.test/manual.xml",
        )
        assertTrue(ok.isSuccess)
        val source = repo.state.value.source as SourceConfig.M3uFile
        assertEquals(
            listOf("https://epg.test/manual.xml", "https://epg.test/header.xml"),
            source.epgUrls,
        )

        val bad = repo.loadM3uRaw(
            content,
            listName = "Local rau",
            epgUrl = "https://",
        )
        assertTrue(bad.isFailure)
        assertTrue(repo.state.value.error.orEmpty().contains("EPG"))
    }

    @Test
    fun loadM3uRawStoresEmbeddedEpgUrls() = runTest {
        val storage = FakeStorage()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        val content = "#EXTM3U url-tvg=\"https://epg.test/guide.xml\"\n$m3uContent"

        assertTrue(repo.loadM3uRaw(content).isSuccess)
        val source = repo.state.value.source as SourceConfig.M3uFile
        assertEquals(listOf("https://epg.test/guide.xml"), source.epgUrls)
        assertEquals(2, repo.state.value.channels.size)
    }

    @Test
    fun loadM3uUrlStoresAutoXtreamEpgUrls() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply {
            content = """
                #EXTINF:-1 tvg-id="one",One
                http://stream.test/live/u/p/1.ts
            """.trimIndent()
        }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)

        val result = repo.loadM3uUrl(
            "http://portal.test/get.php?username=u&password=p&type=m3u_plus",
            null,
            listName = "Auto EPG",
        )

        assertTrue(result.isSuccess)
        val source = repo.state.value.source as SourceConfig.M3uUrl
        assertEquals(
            listOf(
                "http://portal.test/xmltv.php?username=u&password=p",
                "http://stream.test/xmltv.php?username=u&password=p",
            ),
            source.epgUrls,
        )
    }

    @Test
    fun loadM3uRawStoresAutoXtreamEpgUrlsFromChannels() = runTest {
        val storage = FakeStorage()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        val content = """
            #EXTINF:-1 tvg-id="one",One
            http://stream.test/live/u/p/1.ts
        """.trimIndent()

        assertTrue(repo.loadM3uRaw(content, listName = "Local auto").isSuccess)
        val source = repo.state.value.source as SourceConfig.M3uFile
        assertEquals(
            listOf("http://stream.test/xmltv.php?username=u&password=p"),
            source.epgUrls,
        )
    }

    @Test
    fun loadM3uRawRejectsInvalidContent() = runTest {
        val storage = FakeStorage()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)

        val result = repo.loadM3uRaw("not a playlist")

        assertTrue(result.isFailure)
        val state = repo.state.value
        assertNull(state.source)
        assertTrue(state.channels.isEmpty())
        assertEquals("Fișierul nu conține canale M3U valide (#EXTINF + URL).", state.error)
        assertFalse(state.loading)
    }

    @Test
    fun loadM3uRawDeduplicatesMacLinksAndFillsProviderCategories() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u()
        val stalker = FakeStalker().apply {
            liveCategoriesResult = StalkerCategoryLookup(
                groupByStreamId = mapOf("101" to "News", "102" to "Docs"),
                groupOrder = listOf("News", "Docs"),
            )
        }
        val repo = SourceRepository(storage, m3u, FakeXtream(), stalker, scope = this)
        val content = """
            #EXTINF:-1,First
            http://portal.test:8080/play/live.php?mac=00:1A:79:AA:BB:CC&stream=102&extension=ts&play_token=A
            #EXTINF:-1,First duplicate
            http://portal.test:8080/play/live.php?mac=00-1A-79-AA-BB-CC&stream=102&extension=m3u8&play_token=B
            #EXTINF:-1,Second
            http://portal.test:8080/play/live.php?mac=00:1A:79:AA:BB:CC&stream=101&extension=ts&play_token=C
        """.trimIndent()

        val result = repo.loadM3uRaw(content)

        assertTrue(result.isSuccess)
        val state = repo.state.value
        assertEquals(2, state.channels.size)
        assertEquals(listOf("First", "Second"), state.channels.map { it.name })
        assertEquals(listOf("Docs", "News"), state.channels.map { it.group })
        assertEquals(listOf("News", "Docs"), state.providerGroups.live)
        assertEquals(1, stalker.categoryCalls.size)
        assertEquals("http://portal.test:8080" to "00:1A:79:AA:BB:CC", stalker.categoryCalls.single())
        assertTrue(m3u.calls.isEmpty())
        assertNull(state.error)
    }

    @Test
    fun loadM3uRawStillLoadsWhenProviderCategoryLookupFails() = runTest {
        val storage = FakeStorage()
        val stalker = FakeStalker().apply {
            liveCategoriesError = IllegalStateException("offline")
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        val content = """
            #EXTINF:-1,Only
            http://portal.test:8080/play/live.php?mac=00:1A:79:AA:BB:CC&stream=101&extension=ts&play_token=A
        """.trimIndent()

        val result = repo.loadM3uRaw(content)

        assertTrue(result.isSuccess)
        val state = repo.state.value
        assertEquals(1, state.channels.size)
        assertNull(state.channels.single().group)
        assertTrue(state.providerGroups.live.isEmpty())
    }

    @Test
    fun loadM3uUrlRecognizesMacPlayLinkAndLoadsProviderPortal() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u()
        val portalChannels = listOf(
            channel("stalker-live-101", "News HD", kind = ChannelKind.LIVE, cmd = "create_link x", stalker = true),
        )
        val stalker = FakeStalker().apply {
            result = StalkerLoadResult(
                portal = "http://portal.test:8080",
                mac = "00:1A:79:AA:BB:CC",
                channels = portalChannels,
                warnings = emptyList(),
                groups = ProviderGroups(live = listOf("News")),
            )
        }
        val repo = SourceRepository(storage, m3u, FakeXtream(), stalker, scope = this)
        val playLink = "http://portal.test:8080/play/live.php?mac=00-1A-79-AA-BB-CC&stream=375215&extension=ts&play_token=x"

        val result = repo.loadM3uUrl(playLink, null)

        assertTrue(result.isSuccess)
        val state = repo.state.value
        val source = state.source as SourceConfig.Stalker
        assertEquals("http://portal.test:8080", source.portal)
        assertEquals("00:1A:79:AA:BB:CC", source.mac)
        assertEquals(portalChannels, state.channels)
        assertEquals(listOf("News"), state.providerGroups.live)
        assertEquals(listOf("http://portal.test:8080" to "00:1A:79:AA:BB:CC"), stalker.loadCalls)
        assertTrue(m3u.calls.isEmpty())
    }

    @Test
    fun loadM3uUrlRecognizesPortalUrlWithMacField() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u()
        val stalker = FakeStalker().apply {
            result = StalkerLoadResult(
                portal = "http://portal.test:8080",
                mac = "00:1A:79:AA:BB:CC",
                channels = listOf(channel("stalker-live-1", "One", kind = ChannelKind.LIVE, stalker = true)),
                warnings = emptyList(),
            )
        }
        val repo = SourceRepository(storage, m3u, FakeXtream(), stalker, scope = this)

        val result = repo.loadM3uUrl("http://portal.test:8080/c/", "00-1a-79-aa-bb-cc")

        assertTrue(result.isSuccess)
        val source = repo.state.value.source as SourceConfig.Stalker
        assertEquals("http://portal.test:8080", source.portal)
        assertEquals("00:1A:79:AA:BB:CC", source.mac)
        assertEquals(listOf("http://portal.test:8080" to "00:1A:79:AA:BB:CC"), stalker.loadCalls)
        assertTrue(m3u.calls.isEmpty())
    }

    @Test
    fun loadM3uUrlRecognizesBarePortalHostWithMacField() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u()
        val stalker = FakeStalker().apply {
            result = StalkerLoadResult(
                portal = "http://portal.test:8080",
                mac = "00:1A:79:AA:BB:CC",
                channels = listOf(channel("stalker-live-1", "One", kind = ChannelKind.LIVE, stalker = true)),
                warnings = emptyList(),
            )
        }
        val repo = SourceRepository(storage, m3u, FakeXtream(), stalker, scope = this)

        val result = repo.loadM3uUrl("http://portal.test:8080/", "00-1a-79-aa-bb-cc")

        assertTrue(result.isSuccess)
        val source = repo.state.value.source as SourceConfig.Stalker
        assertEquals("http://portal.test:8080", source.portal)
        assertEquals("00:1A:79:AA:BB:CC", source.mac)
        assertEquals(listOf("http://portal.test:8080" to "00:1A:79:AA:BB:CC"), stalker.loadCalls)
        assertTrue(m3u.calls.isEmpty())
    }

    @Test
    fun loadM3uUrlMacPlayLinkReusesCurrentStalkerChannels() = runTest {
        val portal = SourceConfig.Stalker(
            portal = "http://portal.test:8080/",
            mac = "00:1A:79:AA:BB:CC",
            sourceId = "stalker-old",
        )
        val channels = listOf(
            channel(
                id = "stalker-live-101",
                name = "News HD",
                kind = ChannelKind.LIVE,
                cmd = "create_link x",
                stalker = true,
            ).copy(group = "News"),
        )
        val storage = FakeStorage(
            PersistedData(
                source = portal,
                channels = channels,
                favorites = emptySet(),
                draft = null,
                providerGroups = ProviderGroups(live = listOf("News")),
            ),
        )
        val m3u = FakeM3u()
        val stalker = FakeStalker()
        val repo = SourceRepository(storage, m3u, FakeXtream(), stalker, scope = this)
        repo.hydrate()
        val playLink = "http://portal.test:8080/play/live.php?mac=00-1A-79-AA-BB-CC&stream=101&extension=ts&play_token=x"

        val result = repo.loadM3uUrl(playLink, null)

        assertTrue(result.isSuccess)
        assertEquals(channels, repo.state.value.channels)
        assertEquals(listOf("News"), repo.state.value.providerGroups.live)
        assertTrue(stalker.loadCalls.isEmpty())
        assertTrue(m3u.calls.isEmpty())
    }

    @Test
    fun loadM3uRawUsesStalkerCacheForCategories() = runTest {
        val portal = SourceConfig.Stalker(
            portal = "http://portal.test:8080",
            mac = "00:1A:79:AA:BB:CC",
            sourceId = "stalker-old",
        )
        val portalChannels = listOf(
            channel(
                id = "stalker-live-101",
                name = "News HD",
                kind = ChannelKind.LIVE,
                cmd = "create_link x",
                stalker = true,
            ).copy(group = "News"),
        )
        val storage = FakeStorage(
            PersistedData(
                source = portal,
                channels = portalChannels,
                favorites = emptySet(),
                draft = null,
                providerGroups = ProviderGroups(live = listOf("News")),
            ),
        )
        val stalker = FakeStalker()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        repo.hydrate()
        val content = """
            #EXTINF:-1,Only
            http://portal.test:8080/play/live.php?mac=00:1A:79:AA:BB:CC&stream=101&extension=ts&play_token=A
        """.trimIndent()

        val result = repo.loadM3uRaw(content)

        assertTrue(result.isSuccess)
        val state = repo.state.value
        assertEquals(1, state.channels.size)
        assertEquals("News", state.channels.single().group)
        assertEquals(listOf("News"), state.providerGroups.live)
        assertTrue(stalker.categoryCalls.isEmpty())
    }

    @Test
    fun loadXtreamPersistsSource() = runTest {
        val storage = FakeStorage()
        val channels = listOf(channel("live-1", "One", "http://xtream.example/live/1.m3u8"))
        val xtream = FakeXtream().apply { result = XtreamLoadResult(channels, emptyList()) }
        val repo = SourceRepository(storage, FakeM3u(), xtream, FakeStalker(), scope = this)

        val result = repo.loadXtream("http://xtream.example:8080", "user", "pass")

        assertTrue(result.isSuccess)
        val state = repo.state.value
        val source = state.source as SourceConfig.Xtream
        assertEquals("http://xtream.example:8080", source.host)
        assertEquals("user", source.username)
        assertEquals("pass", source.password)
        assertTrue(source.sourceId.startsWith("xtream-"))
        assertEquals(channels, state.channels)
        assertEquals(listOf(Triple("http://xtream.example:8080", "user", "pass")), xtream.calls)
        assertEquals(listOf("channels", "source"), storage.order)
    }

    @Test
    fun loadStalkerPersistsNormalizedResult() = runTest {
        val storage = FakeStorage()
        val channels = listOf(
            channel("stalker-live-1", "One", kind = ChannelKind.LIVE, cmd = "create_link x", stalker = true),
            channel("stalker-series-2", "Two", kind = ChannelKind.SERIES, stalker = true),
        )
        val stalker = FakeStalker().apply {
            result = StalkerLoadResult(
                portal = "http://portal.example/c/",
                mac = "00:1A:79:AA:BB:CC",
                channels = channels,
                warnings = listOf("series: empty"),
            )
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)

        val result = repo.loadStalker("portal.example/c/", "00-1a-79-aa-bb-cc")

        assertTrue(result.isSuccess)
        val state = repo.state.value
        val source = state.source as SourceConfig.Stalker
        assertEquals("http://portal.example/c/", source.portal)
        assertEquals("00:1A:79:AA:BB:CC", source.mac)
        assertTrue(source.sourceId.startsWith("stalker-"))
        assertEquals(channels, state.channels)
        assertNull(state.error)
        assertEquals(listOf("portal.example/c/" to "00-1a-79-aa-bb-cc"), stalker.loadCalls)
        assertEquals(listOf("channels", "source"), storage.order)
    }

    @Test
    fun searchStalkerProvidersQueriesOnlyActiveStalkerLists() = runTest {
        val activeStalker = SourceConfig.Stalker(
            portal = "http://portal.example",
            mac = "00:1A:79:AA:BB:CC",
            sourceId = "stalker-active",
        )
        val inactiveStalker = activeStalker.copy(sourceId = "stalker-inactive")
        val m3uSource = SourceConfig.M3uUrl(url = "http://example.com/a.m3u", sourceId = "m3u-active")
        val activeList = SavedList("list-s", "Stalker", activeStalker, channelCount = 1)
        val m3uList = SavedList("list-m", "M3U", m3uSource, channelCount = 1)
        val inactiveList = SavedList("list-off", "Off", inactiveStalker, channelCount = 1)
        val hit = Channel(
            id = "stalker-series-4836:4836",
            name = "Krapopolis",
            group = "Shows",
            kind = ChannelKind.SERIES,
            seriesId = "4836:4836",
            stalker = true,
        )
        val stalker = FakeStalker().apply { searchResult = listOf(hit) }
        val storage = FakeStorage(
            PersistedData(
                source = activeStalker,
                channels = emptyList(),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(activeList, m3uList, inactiveList),
                activeListIds = setOf("list-s", "list-m"),
                currentListId = "list-s",
            ),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        repo.hydrate()

        val result = repo.searchStalkerProviders("  Krapopolis  ", ChannelKind.SERIES)

        assertTrue(result.isSuccess)
        val hits = result.getOrThrow()
        assertEquals(1, hits.size)
        assertEquals("list-s", hits.single().listId)
        assertEquals("Stalker", hits.single().providerName)
        assertEquals(hit, hits.single().channel)
        assertEquals(
            listOf(SearchCall("http://portal.example", "00:1A:79:AA:BB:CC", ChannelKind.SERIES, "Krapopolis")),
            stalker.searchCalls,
        )

        stalker.searchError = IllegalStateException("portal down")
        val failed = repo.searchStalkerProviders("Krapopolis", ChannelKind.VOD)
        assertTrue(failed.isFailure)
        assertEquals("portal down", failed.exceptionOrNull()?.message)
    }

    @Test
    fun loadXtreamPreservesProviderGroupOrder() = runTest {
        val storage = FakeStorage()
        val channels = listOf(
            channel("live-1", "One", "http://xtream.example/live/1.m3u8").copy(group = "News"),
        )
        val groups = ProviderGroups(live = listOf("News"), vod = emptyList(), series = emptyList())
        val xtream = FakeXtream().apply { result = XtreamLoadResult(channels, emptyList(), groups) }
        val repo = SourceRepository(storage, FakeM3u(), xtream, FakeStalker(), scope = this)

        val result = repo.loadXtream("http://xtream.example:8080", "user", "pass")

        assertTrue(result.isSuccess)
        assertEquals(groups, repo.state.value.providerGroups)
        assertEquals(groups, storage.data.providerGroups)
        assertEquals(groups, storage.savedChannels.single().third)
    }

    @Test
    fun hydrateDerivesProviderGroupsWhenMissing() = runTest {
        val channels = listOf(
            channel("live-1", "One", "http://x/1").copy(group = "Romania"),
            channel("live-2", "Two", "http://x/2").copy(group = "News"),
            channel("vod-1", "Three", "http://x/3.mp4", ChannelKind.VOD).copy(group = "Filme 4K"),
        )
        val storage = FakeStorage(
            PersistedData(xtreamSource, channels, emptySet(), null),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)

        repo.hydrate()

        assertEquals(listOf("Romania", "News"), repo.state.value.providerGroups.live)
        assertEquals(listOf("Filme 4K"), repo.state.value.providerGroups.vod)
    }

    @Test
    fun loadWithNameAutoSavesNamedListAndBlankUsesAutoNames() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)

        assertTrue(repo.loadM3uUrl("http://example.com/a.m3u", null, "Netflix").isSuccess)
        val first = repo.state.value.savedLists.single()
        assertEquals("Netflix", first.name)
        assertEquals(2, first.channelCount)
        assertEquals(repo.state.value.source, first.source)
        assertEquals(2, storage.listFiles[first.id]?.channels?.size)
        assertEquals(repo.state.value.providerGroups, storage.listFiles[first.id]?.groups)

        assertTrue(repo.loadM3uUrl("http://example.com/b.m3u", null, null).isSuccess)
        assertTrue(repo.loadM3uUrl("http://example.com/c.m3u", null, "   ").isSuccess)
        assertEquals(
            listOf("Netflix", "Listă 1", "Listă 2"),
            repo.state.value.savedLists.map { it.name },
        )
    }

    @Test
    fun sameListNameUpdatesExistingListKeepingId() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        assertTrue(repo.loadM3uUrl("http://example.com/a.m3u", null, "Netflix").isSuccess)
        val original = repo.state.value.savedLists.single()
        m3u.content = "#EXTINF:-1,Only\nhttp://example.com/only"

        assertTrue(repo.loadM3uUrl("http://example.com/b.m3u", null, "  netflix ").isSuccess)

        val updated = repo.state.value.savedLists.single()
        assertEquals(original.id, updated.id)
        assertEquals("Netflix", updated.name)
        assertEquals(original.createdAt, updated.createdAt)
        assertEquals(1, updated.channelCount)
        assertEquals(repo.state.value.source, updated.source)
        assertEquals(1, storage.listFiles[original.id]?.channels?.size)
        assertEquals(2, storage.savedListsWrites.size)
    }

    @Test
    fun saveCurrentListStoresActiveSourceWithoutNetwork() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        assertTrue(repo.loadM3uRaw(m3uContent, "Local").isSuccess)
        m3u.calls.clear()
        val original = repo.state.value.savedLists.single()

        assertTrue(repo.saveCurrentList("Copia").isSuccess)
        assertEquals(
            listOf("Local", "Copia"),
            repo.state.value.savedLists.map { it.name },
        )
        assertTrue(m3u.calls.isEmpty())
        assertEquals(2, storage.listFiles.size)

        assertTrue(repo.saveCurrentList(" local ").isSuccess)
        assertEquals(2, repo.state.value.savedLists.size)
        assertEquals(
            original.id,
            repo.state.value.savedLists.first { it.name == "Local" }.id,
        )
        assertEquals(
            2,
            repo.state.value.savedLists.map { it.source.sourceId }.distinct().size,
        )

        val copia = repo.state.value.savedLists.first { it.name == "Copia" }
        assertTrue(repo.deleteSavedList(copia.id).isSuccess)
        assertTrue(repo.state.value.source != null)
        assertEquals(listOf("Local"), repo.state.value.savedLists.map { it.name })
    }

    @Test
    fun saveCurrentListFailsWithoutActiveSource() = runTest {
        val repo = SourceRepository(FakeStorage(), FakeM3u(), FakeXtream(), FakeStalker(), scope = this)

        val result = repo.saveCurrentList("X")

        assertTrue(result.isFailure)
        assertEquals("Nu există o sursă activă de salvat.", result.exceptionOrNull()?.message)
    }

    @Test
    fun activateAndDeleteSavedListsUpdatesActiveSource() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        assertTrue(repo.loadM3uUrl("http://example.com/a.m3u", null, "A").isSuccess)
        val listA = repo.state.value.savedLists.single()
        m3u.content = "#EXTINF:-1,Bee\nhttp://example.com/bee"
        assertTrue(repo.loadM3uUrl("http://example.com/b.m3u", null, "B").isSuccess)
        val listB = repo.state.value.savedLists.first { it.name == "B" }
        val sourceB = repo.state.value.source

        assertTrue(repo.activateSavedList(listA.id).isSuccess)
        advanceUntilIdle()
        assertEquals(listA.source, repo.state.value.source)
        assertEquals(2, repo.state.value.channels.size)
        assertEquals(listA.source, storage.data.source)
        assertEquals(2, storage.data.channels.size)

        assertTrue(repo.deleteSavedList(listA.id).isSuccess)
        advanceUntilIdle()
        assertEquals(sourceB, repo.state.value.source)
        assertEquals(1, repo.state.value.channels.size)
        assertEquals(listOf("B"), repo.state.value.savedLists.map { it.name })
        assertTrue(listA.id in storage.deletedListIds)

        assertTrue(repo.deleteSavedList(listB.id).isSuccess)
        assertNull(repo.state.value.source)
        assertTrue(repo.state.value.channels.isEmpty())
        assertTrue(repo.state.value.savedLists.isEmpty())

        assertTrue(repo.deleteSavedList("missing").isFailure)
        assertTrue(repo.activateSavedList("missing").isFailure)
    }

    @Test
    fun moveSavedListReordersAndPersistsOrder() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        assertTrue(repo.loadM3uUrl("http://example.com/a.m3u", null, "A").isSuccess)
        assertTrue(repo.loadM3uUrl("http://example.com/b.m3u", null, "B").isSuccess)
        assertTrue(repo.loadM3uUrl("http://example.com/c.m3u", null, "C").isSuccess)
        val ids = repo.state.value.savedLists.map { it.id }
        assertEquals(listOf("A", "B", "C"), repo.state.value.savedLists.map { it.name })

        assertTrue(repo.moveSavedList(ids[2], -1).isSuccess)
        assertEquals(listOf("A", "C", "B"), repo.state.value.savedLists.map { it.name })
        assertEquals(listOf("A", "C", "B"), storage.data.savedLists.map { it.name })

        assertTrue(repo.moveSavedList(ids[0], 1).isSuccess)
        assertEquals(listOf("C", "A", "B"), repo.state.value.savedLists.map { it.name })

        val writesBeforeNoop = storage.savedListsWrites.size
        assertTrue(repo.moveSavedList(ids[2], -1).isSuccess)
        assertTrue(repo.moveSavedList(ids[1], 1).isSuccess)
        assertEquals(writesBeforeNoop, storage.savedListsWrites.size)
        assertEquals(listOf("C", "A", "B"), repo.state.value.savedLists.map { it.name })

        assertTrue(repo.moveSavedList("missing", 1).isFailure)
    }

    @Test
    fun hydrateLoadsSavedLists() = runTest {
        val list = SavedList(
            id = "list-1",
            name = "Netflix",
            source = xtreamSource,
            channelCount = 2,
        )
        val storage = FakeStorage(
            PersistedData(
                source = xtreamSource,
                channels = emptyList(),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(list),
            ),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)

        repo.hydrate()

        assertEquals(listOf(list), repo.state.value.savedLists)
    }

    @Test
    fun concurrentSaveCurrentListKeepsConsistentSavedLists() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        assertTrue(repo.loadM3uUrl("http://example.com/list.m3u", null).isSuccess)
        val initialNames = repo.state.value.savedLists.map { it.name }

        val j1 = launch { repo.saveCurrentList("A") }
        val j2 = launch { repo.saveCurrentList("B") }
        j1.join()
        j2.join()
        advanceUntilIdle()

        val expectedNames = (initialNames + listOf("A", "B")).sorted()
        val names = repo.state.value.savedLists.map { it.name }.sorted()
        assertEquals(expectedNames, names)
        assertEquals(expectedNames, storage.data.savedLists.map { it.name }.sorted())
    }

    @Test
    fun resolveStreamArchiveUsesArchiveLink() = runTest {
        val stalker = FakeStalker().apply { archiveLink = "http://archive.example/play" }
        val source = SourceConfig.Stalker(
            portal = "http://portal.test/c/",
            mac = "AA:BB:CC:DD:EE:FF",
            sourceId = "src-s",
        )
        val storage = FakeStorage(PersistedData(source, emptyList(), emptySet(), null))
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        repo.hydrate()
        val archiveChannel = Channel(
            id = "archive-1",
            name = "One",
            kind = ChannelKind.LIVE,
            cmd = "ffmpeg http://portal/ch",
            stalker = true,
            archiveDays = 3,
            archiveStartMs = 1000L,
            archiveEndMs = 2000L,
        )

        assertEquals("http://archive.example/play", repo.resolveStream(archiveChannel))
        assertEquals(1, stalker.archiveCalls.size)
        assertEquals(1000L, stalker.archiveCalls.single().startMs)
        assertEquals(2000L, stalker.archiveCalls.single().endMs)
        assertTrue(stalker.resolveCalls.isEmpty())
    }

    @Test
    fun refreshActiveReloadsM3uAndUpdatesSavedList() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        assertTrue(repo.loadM3uUrl("http://example.com/list.m3u", null, "Main").isSuccess)
        val sourceId = repo.state.value.source?.sourceId
        assertEquals(2, repo.state.value.channels.size)

        m3u.content = m3uContent + "\n#EXTINF:-1 tvg-id=\"three\",Three\nhttp://example.com/three\n"
        assertTrue(repo.refreshActive().isSuccess)

        assertEquals(sourceId, repo.state.value.source?.sourceId)
        assertEquals(3, repo.state.value.channels.size)
        assertEquals(3, repo.state.value.savedLists.single().channelCount)
        assertEquals(2, m3u.calls.size)
    }

    @Test
    fun backupRoundTripRestoresStateAndListChannels() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        assertTrue(repo.loadM3uUrl("http://example.com/list.m3u", null, "Main").isSuccess)
        val channelId = repo.state.value.channels.first().id
        repo.toggleFavorite(channelId)
        repo.setHiddenGroups(ChannelKind.LIVE, listOf("News"))
        repo.recordPlaybackPosition("vod-1", 5000L)
        advanceUntilIdle()

        val payload = repo.buildBackup(com.jarvis.iptv.data.settings.AppSettings(bufferMs = 60_000))
        assertEquals(2, payload.channels.size)
        assertEquals(1, payload.savedLists.size)
        assertEquals(2, payload.savedLists.single().channels.size)
        assertTrue(channelId in payload.favorites)
        assertEquals(listOf("News"), payload.hiddenGroups.live)
        assertEquals(60_000, payload.settings?.bufferMs)

        val targetStorage = FakeStorage()
        val target = SourceRepository(targetStorage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        target.hydrate()
        assertTrue(target.restoreBackup(payload).isSuccess)

        assertEquals(payload.channels, target.state.value.channels)
        assertTrue(channelId in target.state.value.favorites)
        assertEquals(listOf("News"), target.state.value.hiddenGroups.live)
        assertEquals(5000L, target.playbackPosition("vod-1"))
        assertEquals(1, target.state.value.savedLists.size)
        val listId = target.state.value.savedLists.single().id
        assertEquals(2, targetStorage.listFiles[listId]?.channels?.size)
    }

    @Test
    fun hydrateMigratesLegacySourceStateOnceAndIsIdempotent() = runTest {
        val legacySeries = Channel(
            id = "stalker-series-3673:3673",
            name = "Charmed",
            kind = ChannelKind.SERIES,
            year = 2018,
            seriesId = "3673:3673",
            stalker = true,
        )
        val storage = FakeStorage(
            PersistedData(
                source = xtreamSource,
                channels = listOf(channel("same", "One", kind = ChannelKind.LIVE)),
                favorites = setOf("same", legacySeries.id),
                draft = FormDraft(listName = "Legacy"),
                hiddenGroups = ProviderGroups(live = listOf("News")),
                history = listOf(WatchHistoryEntry("same", 1000L, "One", ChannelKind.LIVE)),
                playbackPositions = listOf(PlaybackPositionEntry("same", 5000L, 2000L)),
                favoriteChannelsByList = mapOf("legacy" to listOf(legacySeries)),
            ),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        val state = repo.state.value
        assertEquals(1, state.savedLists.size)
        val list = state.savedLists.single()
        assertEquals("Legacy", list.name)
        assertEquals(xtreamSource, list.source)
        assertEquals(setOf(list.id), state.activeListIds)
        assertEquals(list.id, state.currentListId)
        assertEquals(setOf("same", "stalker-series-3673:3673"), state.favorites)
        assertEquals(listOf(legacySeries), state.favoriteChannels)
        assertEquals(listOf("News"), state.hiddenGroups.live)
        assertEquals(listOf(list.id), state.history.map { it.listId })
        assertEquals(listOf(list.id), state.playbackPositions.map { it.listId })
        assertEquals(setOf("same", "stalker-series-3673:3673"), storage.data.favoritesByList[list.id])
        assertEquals(listOf(legacySeries), storage.data.favoriteChannelsByList[list.id])
        assertFalse(storage.data.favoriteChannelsByList.containsKey("legacy"))
        assertTrue(storage.data.favorites.isEmpty())
        assertEquals(1, storage.listChannelWrites.size)

        val writesBefore = storage.listChannelWrites.size
        val repo2 = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo2.hydrate()
        assertEquals(list.id, repo2.state.value.savedLists.single().id)
        assertEquals(1, repo2.state.value.savedLists.size)
        assertEquals(setOf(list.id), repo2.state.value.activeListIds)
        assertEquals(list.id, repo2.state.value.currentListId)
        assertEquals(writesBefore, storage.listChannelWrites.size)
    }

    @Test
    fun hydrateMatchesExistingSavedListForCurrentSource() = runTest {
        val list = SavedList(id = "list-1", name = "Existing", source = xtreamSource, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = xtreamSource,
                channels = listOf(channel("same", "One")),
                favorites = setOf("same"),
                draft = null,
                savedLists = listOf(list),
            ),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        assertEquals(1, repo.state.value.savedLists.size)
        assertEquals(list.id, repo.state.value.savedLists.single().id)
        assertEquals(list.id, repo.state.value.currentListId)
        assertEquals(setOf("same"), storage.data.favoritesByList[list.id])
    }

    @Test
    fun hydrateRestoresPersistedActiveProvidersAndFiltersVisibleState() = runTest {
        val sourceA = xtreamSource.copy(sourceId = "xtream-a")
        val sourceB = xtreamSource.copy(sourceId = "xtream-b")
        val listA = SavedList(id = "list-a", name = "A", source = sourceA, channelCount = 1)
        val listB = SavedList(id = "list-b", name = "B", source = sourceB, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = sourceB,
                channels = listOf(channel("b-ch", "B")),
                favorites = emptySet(),
                draft = null,
                providerGroups = ProviderGroups(),
                savedLists = listOf(listA, listB),
                hiddenGroups = ProviderGroups(),
                history = listOf(
                    WatchHistoryEntry("same", 1000L, "A", ChannelKind.LIVE, listId = "list-a"),
                    WatchHistoryEntry("same", 2000L, "B", ChannelKind.LIVE, listId = "list-b"),
                ),
                playbackPositions = listOf(
                    PlaybackPositionEntry("same", 100L, 1L, listId = "list-a"),
                    PlaybackPositionEntry("same", 200L, 2L, listId = "list-b"),
                ),
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-b",
                favoritesByList = mapOf("list-a" to setOf("a-fav"), "list-b" to setOf("b-fav")),
                hiddenGroupsByList = mapOf(
                    "list-a" to ProviderGroups(live = listOf("AHidden")),
                    "list-b" to ProviderGroups(live = listOf("BHidden")),
                ),
                hiddenChannelsByList = mapOf("list-a" to setOf("a-hidden"), "list-b" to setOf("b-hidden")),
            ),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        val state = repo.state.value
        assertEquals(setOf("b-fav"), state.favorites)
        assertEquals(listOf("BHidden"), state.hiddenGroups.live)
        assertEquals(setOf("b-hidden"), state.hiddenChannelIds)
        assertEquals(listOf("same"), state.history.map { it.channelId })
        assertEquals(listOf("same"), state.playbackPositions.map { it.channelId })
        assertEquals(listOf("list-a", "list-b"), state.activeProviders.map { it.id })
    }

    @Test
    fun sameIdsStayIsolatedAcrossProviderScopedMutations() = runTest {
        val sourceA = xtreamSource.copy(sourceId = "xtream-a")
        val sourceB = xtreamSource.copy(sourceId = "xtream-b")
        val listA = SavedList(id = "list-a", name = "A", source = sourceA, channelCount = 1)
        val listB = SavedList(id = "list-b", name = "B", source = sourceB, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = sourceB,
                channels = listOf(channel("b-ch", "B")),
                favorites = emptySet(),
                draft = null,
                providerGroups = ProviderGroups(),
                savedLists = listOf(listA, listB),
                hiddenGroups = ProviderGroups(),
                history = listOf(
                    WatchHistoryEntry("same", 1000L, "A", ChannelKind.LIVE, listId = "list-a"),
                    WatchHistoryEntry("same", 2000L, "B", ChannelKind.LIVE, listId = "list-b"),
                ),
                playbackPositions = listOf(
                    PlaybackPositionEntry("same", 100L, 1L, listId = "list-a"),
                    PlaybackPositionEntry("same", 200L, 2L, listId = "list-b"),
                ),
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-b",
                favoritesByList = mapOf("list-a" to setOf("a-fav"), "list-b" to setOf("b-fav")),
                hiddenGroupsByList = mapOf(
                    "list-a" to ProviderGroups(live = listOf("AHidden")),
                    "list-b" to ProviderGroups(live = listOf("BHidden")),
                ),
                hiddenChannelsByList = mapOf("list-a" to setOf("a-hidden"), "list-b" to setOf("b-hidden")),
            ),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        repo.toggleFavorite("same")
        repo.toggleGroupHidden(ChannelKind.LIVE, "News")
        repo.setHiddenGroups(ChannelKind.VOD, listOf("Films"))
        repo.toggleHiddenChannel("same")
        repo.recordWatch(channel("same", "B"))
        repo.recordPlaybackPosition("same", 9000L)
        advanceUntilIdle()

        assertEquals(setOf("a-fav"), storage.data.favoritesByList["list-a"])
        assertEquals(setOf("b-fav", "same"), storage.data.favoritesByList["list-b"])
        assertEquals(listOf("AHidden"), storage.data.hiddenGroupsByList["list-a"]?.live)
        assertTrue(storage.data.hiddenGroupsByList["list-b"]?.live?.contains("News") == true)
        assertEquals(listOf("Films"), storage.data.hiddenGroupsByList["list-b"]?.vod)
        assertEquals(setOf("a-hidden"), storage.data.hiddenChannelsByList["list-a"])
        assertEquals(setOf("b-hidden", "same"), storage.data.hiddenChannelsByList["list-b"])
        val historyA = storage.data.history.filter { it.listId == "list-a" }
        val historyB = storage.data.history.filter { it.listId == "list-b" }
        assertEquals(1, historyA.size)
        assertEquals(1, historyB.size)
        assertEquals("same", historyA.single().channelId)
        assertEquals("same", historyB.single().channelId)
        val playbackA = storage.data.playbackPositions.filter { it.listId == "list-a" }
        val playbackB = storage.data.playbackPositions.filter { it.listId == "list-b" }
        assertEquals(1, playbackA.size)
        assertEquals(1, playbackB.size)
        assertEquals(100L, playbackA.single().positionMs)
        assertEquals(9000L, playbackB.single().positionMs)
        assertEquals(setOf("same", "b-fav"), repo.state.value.favorites)
    }

    @Test
    fun hydrateClearsStaleLegacyValuesWhenProviderMapAlreadyExists() = runTest {
        val list = SavedList(id = "list-1", name = "Existing", source = xtreamSource, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = xtreamSource,
                channels = listOf(channel("same", "One")),
                favorites = setOf("stale-fav"),
                draft = null,
                savedLists = listOf(list),
                hiddenGroups = ProviderGroups(live = listOf("StaleHidden")),
                history = listOf(WatchHistoryEntry("same", 1000L, "One", ChannelKind.LIVE)),
                activeListIds = setOf(list.id),
                currentListId = list.id,
                favoritesByList = mapOf(list.id to setOf("map-fav")),
                hiddenGroupsByList = mapOf(list.id to ProviderGroups(live = listOf("MapHidden"))),
            ),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        assertEquals(setOf("map-fav"), repo.state.value.favorites)
        assertEquals(listOf("MapHidden"), repo.state.value.hiddenGroups.live)
        assertTrue(storage.data.favorites.isEmpty())
        assertTrue(storage.data.hiddenGroups.live.isEmpty())
        assertEquals(setOf("map-fav"), storage.data.favoritesByList[list.id])
        assertEquals(listOf("MapHidden"), storage.data.hiddenGroupsByList[list.id]?.live)
    }

    @Test
    fun persistLoadMakesSavedListActiveAndCurrent() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)

        assertTrue(repo.loadM3uUrl("http://example.com/list.m3u", null, "Main").isSuccess)
        val listId = repo.state.value.savedLists.single().id
        assertEquals(setOf(listId), repo.state.value.activeListIds)
        assertEquals(listId, repo.state.value.currentListId)
        assertEquals(listId, storage.savedActiveStates.last().second)
        assertTrue(repo.state.value.favorites.isEmpty())
    }

    @Test
    fun clearSourceClearsCurrentProviderViewButKeepsSavedListAndMaps() = runTest {
        val storage = FakeStorage(
            PersistedData(
                source = xtreamSource,
                channels = listOf(channel("live-1", "One", "http://x/1")),
                favorites = setOf("live-1", "live-2"),
                draft = null,
            ),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()
        val listId = repo.state.value.savedLists.single().id

        repo.clearSource()

        val state = repo.state.value
        assertNull(state.source)
        assertTrue(state.channels.isEmpty())
        assertTrue(state.activeListIds.isEmpty())
        assertNull(state.currentListId)
        assertTrue(state.favorites.isEmpty())
        assertTrue(state.hiddenGroups.live.isEmpty())
        assertTrue(state.history.isEmpty())
        assertTrue(state.playbackPositions.isEmpty())
        assertEquals(1, storage.clearCount)
        assertEquals(1, storage.data.savedLists.size)
        assertEquals(setOf("live-1", "live-2"), storage.data.favoritesByList[listId])
    }

    @Test
    fun lifecycleSmokeActivateDeactivateSelect() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        assertTrue(repo.loadM3uUrl("http://example.com/a.m3u", null, "A").isSuccess)
        val listA = repo.state.value.savedLists.single()
        m3u.content = "#EXTINF:-1,Bee\nhttp://example.com/bee"
        assertTrue(repo.loadM3uUrl("http://example.com/b.m3u", null, "B").isSuccess)
        val listB = repo.state.value.savedLists.first { it.name == "B" }
        assertTrue(repo.activateSavedList(listA.id).isSuccess)
        assertEquals(listA.source, repo.state.value.source)
        assertTrue(repo.selectProvider(listA.id).isSuccess)
        assertTrue(repo.deactivateSavedList(listB.id).isSuccess)
        assertTrue(repo.state.value.activeListIds.contains(listA.id))
    }

    @Test
    fun activateKeepsOtherProvidersActiveAndSelectsAlreadyActiveWithoutReload() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        assertTrue(repo.loadM3uUrl("http://example.com/a.m3u", null, "A").isSuccess)
        val listA = repo.state.value.savedLists.single()
        m3u.content = "#EXTINF:-1,Bee\nhttp://example.com/bee"
        assertTrue(repo.loadM3uUrl("http://example.com/b.m3u", null, "B").isSuccess)
        val listB = repo.state.value.savedLists.first { it.name == "B" }

        assertEquals(setOf(listA.id, listB.id), repo.state.value.activeListIds)
        assertEquals(listB.id, repo.state.value.currentListId)

        val activeWritesBefore = storage.savedActiveStates.size
        val listWritesBefore = storage.listChannelWrites.size
        assertTrue(repo.activateSavedList(listA.id).isSuccess)
        assertEquals(listA.id, repo.state.value.currentListId)
        assertEquals(setOf(listA.id, listB.id), repo.state.value.activeListIds)
        assertEquals(listA.source, repo.state.value.source)
        assertEquals(2, repo.state.value.channels.size)
        assertTrue(storage.savedActiveStates.size > activeWritesBefore)

        val activeWritesBefore2 = storage.savedActiveStates.size
        val listWritesBefore2 = storage.listChannelWrites.size
        assertTrue(repo.activateSavedList(listA.id).isSuccess)
        assertEquals(listA.id, repo.state.value.currentListId)
        assertEquals(setOf(listA.id, listB.id), repo.state.value.activeListIds)
        assertEquals(2, repo.state.value.activeListIds.size)
        assertEquals(listWritesBefore2, storage.listChannelWrites.size)
        assertEquals(activeWritesBefore2, storage.savedActiveStates.size)
    }

    @Test
    fun activateLoadFailureRollsBackNewActivation() = runTest {
        val sourceA = SourceConfig.M3uUrl(url = "http://example.com/a.m3u", sourceId = "m3u-list-a")
        val sourceB = SourceConfig.M3uUrl(url = "http://example.com/b.m3u", sourceId = "m3u-list-b")
        val listA = SavedList(id = "list-a", name = "A", source = sourceA, channelCount = 1)
        val listB = SavedList(id = "list-b", name = "B", source = sourceB, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = sourceA,
                channels = listOf(channel("a-1", "Aee")),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(listA, listB),
                activeListIds = setOf("list-a"),
                currentListId = "list-a",
            ),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        val beforeActive = repo.state.value.activeListIds
        val beforeCurrent = repo.state.value.currentListId
        val beforeSource = repo.state.value.source
        val beforeChannels = repo.state.value.channels
        val activeWritesBefore = storage.savedActiveStates.size

        val result = repo.activateSavedList(listB.id)
        assertTrue(result.isFailure)
        assertEquals(beforeActive, repo.state.value.activeListIds)
        assertEquals(beforeCurrent, repo.state.value.currentListId)
        assertEquals(beforeSource, repo.state.value.source)
        assertEquals(beforeChannels, repo.state.value.channels)
        assertEquals(activeWritesBefore, storage.savedActiveStates.size)
        assertFalse(repo.state.value.loading)
    }

    @Test
    fun deactivateRefusesLastActiveAndSwitchesToNextInOrder() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        assertTrue(repo.loadM3uUrl("http://example.com/a.m3u", null, "A").isSuccess)
        val listA = repo.state.value.savedLists.single()
        m3u.content = "#EXTINF:-1,Bee\nhttp://example.com/bee"
        assertTrue(repo.loadM3uUrl("http://example.com/b.m3u", null, "B").isSuccess)
        val listB = repo.state.value.savedLists.first { it.name == "B" }

        repo.toggleFavorite("b-fav")
        advanceUntilIdle()

        assertTrue(repo.deactivateSavedList(listB.id).isSuccess)
        assertEquals(setOf(listA.id), repo.state.value.activeListIds)
        assertEquals(listA.id, repo.state.value.currentListId)
        assertEquals(listA.source, repo.state.value.source)
        assertEquals(2, repo.state.value.channels.size)
        assertEquals(setOf("b-fav"), storage.data.favoritesByList[listB.id])

        val result = repo.deactivateSavedList(listA.id)
        assertTrue(result.isFailure)
        assertEquals("Trebuie să rămână cel puțin un provider activ.", result.exceptionOrNull()?.message)
        assertEquals(setOf(listA.id), repo.state.value.activeListIds)
        assertEquals(listA.id, repo.state.value.currentListId)
        assertEquals(listA.source, repo.state.value.source)

        assertTrue(repo.deactivateSavedList(listB.id).isSuccess)
        assertTrue(repo.deactivateSavedList("missing").isFailure)
    }

    @Test
    fun selectProviderLoadsChannelsUsesCacheAndRejectsInactive() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        assertTrue(repo.loadM3uUrl("http://example.com/a.m3u", null, "A").isSuccess)
        val listA = repo.state.value.savedLists.single()
        m3u.content = "#EXTINF:-1,Bee\nhttp://example.com/bee"
        assertTrue(repo.loadM3uUrl("http://example.com/b.m3u", null, "B").isSuccess)
        val listB = repo.state.value.savedLists.first { it.name == "B" }

        assertTrue(repo.selectProvider(listA.id).isSuccess)
        assertEquals(listA.id, repo.state.value.currentListId)
        assertEquals(listA.source, repo.state.value.source)
        assertEquals(2, repo.state.value.channels.size)
        assertTrue(repo.state.value.favorites.isEmpty())
        assertEquals(setOf(listA.id, listB.id), repo.state.value.activeListIds)

        assertTrue(repo.selectProvider(listB.id).isSuccess)
        storage.listFiles.remove(listA.id)
        val result = repo.selectProvider(listA.id)
        assertTrue(result.isSuccess)
        assertEquals(listA.id, repo.state.value.currentListId)
        assertEquals(2, repo.state.value.channels.size)
        assertFalse(repo.state.value.loading)

        assertTrue(repo.deactivateSavedList(listA.id).isSuccess)

        m3u.content = "#EXTINF:-1,Cee\nhttp://example.com/cee"
        assertTrue(repo.loadM3uUrl("http://example.com/c.m3u", null, "C").isSuccess)
        val listC = repo.state.value.savedLists.first { it.name == "C" }
        assertTrue(repo.deactivateSavedList(listC.id).isSuccess)

        val inactiveResult = repo.selectProvider(listC.id)
        assertTrue(inactiveResult.isFailure)
        assertEquals("Providerul selectat nu este activ.", inactiveResult.exceptionOrNull()?.message)

        assertTrue(repo.selectProvider(repo.state.value.currentListId!!).isSuccess)
    }

    @Test
    fun selectProviderMissingUncachedListRollsBack() = runTest {
        val sourceA = xtreamSource.copy(sourceId = "xtream-a")
        val sourceB = SourceConfig.M3uUrl(url = "http://example.com/b.m3u", sourceId = "m3u-list-b")
        val listA = SavedList(id = "list-a", name = "Alpha", source = sourceA, channelCount = 1)
        val listB = SavedList(id = "list-b", name = "Beta", source = sourceB, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = sourceB,
                channels = listOf(channel("b-1", "B1")),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(listA, listB),
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-b",
            ),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()
        val before = repo.state.value
        val result = repo.selectProvider("list-a")
        assertTrue(result.isFailure)
        assertEquals(before.currentListId, repo.state.value.currentListId)
        assertEquals(before.source, repo.state.value.source)
        assertEquals(before.channels, repo.state.value.channels)
        assertEquals(before.activeListIds, repo.state.value.activeListIds)
        assertFalse(repo.state.value.loading)
    }

    @Test
    fun hydratePrefersCurrentListFileWhenLegacyChannelsAreStale() = runTest {
        val sourceA = SourceConfig.M3uUrl(url = "http://example.com/a.m3u", sourceId = "m3u-list-a")
        val sourceB = SourceConfig.M3uUrl(url = "http://example.com/b.m3u", sourceId = "m3u-list-b")
        val listA = SavedList(id = "list-a", name = "Alpha", source = sourceA, channelCount = 1)
        val listB = SavedList(id = "list-b", name = "Beta", source = sourceB, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = sourceA,
                channels = listOf(channel("a-stale", "A")),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(listA, listB),
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-b",
            ),
        )
        storage.listFiles["list-b"] = StoredChannels(
            listOf(channel("b-1", "B1")),
            ProviderGroups(live = listOf("News")),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()
        assertEquals(sourceB, repo.state.value.source)
        assertEquals(listOf("b-1"), repo.state.value.channels.map { it.id })
        assertEquals(listOf("News"), repo.state.value.providerGroups.live)
    }

    @Test
    fun resolveActiveProviderChannelsDoesNotBlockProviderSwitch() = runTest {
        val sourceA = SourceConfig.M3uUrl(url = "http://example.com/a.m3u", sourceId = "m3u-list-a")
        val sourceB = SourceConfig.M3uUrl(url = "http://example.com/b.m3u", sourceId = "m3u-list-b")
        val sourceC = SourceConfig.M3uUrl(url = "http://example.com/c.m3u", sourceId = "m3u-list-c")
        val listA = SavedList(id = "list-a", name = "Alpha", source = sourceA, channelCount = 1)
        val listB = SavedList(id = "list-b", name = "Beta", source = sourceB, channelCount = 1)
        val listC = SavedList(id = "list-c", name = "Gamma", source = sourceC, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = sourceA,
                channels = listOf(channel("a-1", "A1")),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(listA, listB, listC),
                activeListIds = setOf("list-a", "list-b", "list-c"),
                currentListId = "list-a",
            ),
        )
        storage.listFiles["list-b"] = StoredChannels(listOf(channel("b-1", "B1")), ProviderGroups())
        storage.listFiles["list-c"] = StoredChannels(listOf(channel("c-1", "C1")), ProviderGroups())
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        storage.gatedListId = "list-b"
        storage.gateEntered = entered
        storage.gateRelease = release
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        val prefetch = async { repo.resolveActiveProviderChannels() }
        entered.await()
        val switched = withTimeout(2_000) { repo.selectProvider("list-c") }
        assertTrue(switched.isSuccess)
        assertEquals("list-c", repo.state.value.currentListId)
        assertEquals(listOf("c-1"), repo.state.value.channels.map { it.id })
        assertFalse(repo.state.value.loading)

        release.complete(Unit)
        val providers = prefetch.await()
        assertEquals(listOf("list-a", "list-b", "list-c"), providers.map { it.listId })
        assertTrue(repo.selectProvider("list-b").isSuccess)
        assertEquals("list-b", repo.state.value.currentListId)
        assertEquals(listOf("b-1"), repo.state.value.channels.map { it.id })
    }

    @Test
    fun refreshActiveInBackgroundDoesNotBlockProviderSwitch() = runTest {
        val sourceA = SourceConfig.M3uUrl(url = "http://example.com/a.m3u", sourceId = "m3u-list-a")
        val sourceB = SourceConfig.M3uUrl(url = "http://example.com/b.m3u", sourceId = "m3u-list-b")
        val listA = SavedList(id = "list-a", name = "Alpha", source = sourceA, channelCount = 1)
        val listB = SavedList(id = "list-b", name = "Beta", source = sourceB, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = sourceA,
                channels = listOf(channel("a-old", "A old")),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(listA, listB),
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-a",
            ),
        )
        storage.listFiles["list-b"] = StoredChannels(listOf(channel("b-1", "B1")), ProviderGroups())
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val m3u = object : M3uRemote {
            override suspend fun fetch(url: String, mac: String?): String {
                started.complete(Unit)
                release.await()
                return "#EXTINF:-1,New A\nhttp://x/new-a"
            }
        }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        val refresh = async { repo.refreshActiveInBackground("list-a") }
        started.await()
        assertTrue(repo.selectProvider("list-b").isSuccess)
        assertEquals("list-b", repo.state.value.currentListId)
        assertEquals(listOf("b-1"), repo.state.value.channels.map { it.id })
        assertFalse(repo.state.value.loading)

        release.complete(Unit)
        assertTrue(refresh.await().isSuccess)
        assertEquals("list-b", repo.state.value.currentListId)
        assertEquals(listOf("b-1"), repo.state.value.channels.map { it.id })
        assertEquals(listOf("New A"), storage.listFiles["list-a"]?.channels?.map { it.name })

        assertTrue(repo.selectProvider("list-a").isSuccess)
        assertEquals(listOf("New A"), repo.state.value.channels.map { it.name })
    }

    @Test
    fun persistLoadActivatesNewListWithoutDeactivatingExisting() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        assertTrue(repo.loadM3uUrl("http://example.com/a.m3u", null, "A").isSuccess)
        val listA = repo.state.value.savedLists.single()
        m3u.content = "#EXTINF:-1,Bee\nhttp://example.com/bee"
        assertTrue(repo.loadM3uUrl("http://example.com/b.m3u", null, "B").isSuccess)
        val listB = repo.state.value.savedLists.first { it.name == "B" }

        assertEquals(setOf(listA.id, listB.id), repo.state.value.activeListIds)
        assertEquals(listB.id, repo.state.value.currentListId)
        assertEquals(2, repo.state.value.savedLists.size)
        assertEquals(1, repo.state.value.channels.size)
    }

    @Test
    fun saveCurrentListMakesSavedListActiveAndCurrent() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        assertTrue(repo.loadM3uRaw(m3uContent, "A").isSuccess)
        val original = repo.state.value.savedLists.single()

        assertTrue(repo.saveCurrentList("Copy").isSuccess)
        assertEquals(listOf("A", "Copy"), repo.state.value.savedLists.map { it.name })
        val copy = repo.state.value.savedLists.first { it.name == "Copy" }
        assertTrue(copy.source.sourceId != original.source.sourceId)
        assertTrue(repo.state.value.activeListIds.contains(original.id))
        assertTrue(repo.state.value.activeListIds.contains(copy.id))
        assertEquals(copy.id, repo.state.value.currentListId)
        assertEquals(copy.source, repo.state.value.source)
        assertTrue(storage.listFiles.containsKey(copy.id))
        assertEquals(copy.id, storage.savedActiveStates.last().second)

        assertTrue(repo.saveCurrentList(" A ").isSuccess)
        assertEquals(2, repo.state.value.savedLists.size)
        val aUpdated = repo.state.value.savedLists.first { it.name == "A" }
        assertEquals(original.id, aUpdated.id)
        val sourceIds = repo.state.value.savedLists.map { it.source.sourceId }
        assertEquals(2, sourceIds.distinct().size)
        assertEquals(original.id, repo.state.value.currentListId)

        assertTrue(repo.deleteSavedList(copy.id).isSuccess)
        assertEquals(original.id, repo.state.value.currentListId)
        assertTrue(repo.state.value.source != null)
        assertEquals(listOf("A"), repo.state.value.savedLists.map { it.name })
    }

    @Test
    fun deleteSavedListCleansProviderDataAndSelectsRemaining() = runTest {
        val sourceA = xtreamSource.copy(sourceId = "xtream-a")
        val sourceB = xtreamSource.copy(sourceId = "xtream-b")
        val listA = SavedList(id = "list-a", name = "A", source = sourceA, channelCount = 1)
        val listB = SavedList(id = "list-b", name = "B", source = sourceB, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = sourceB,
                channels = listOf(channel("b-ch", "B")),
                favorites = emptySet(),
                draft = null,
                providerGroups = ProviderGroups(),
                savedLists = listOf(listA, listB),
                hiddenGroups = ProviderGroups(),
                history = listOf(
                    WatchHistoryEntry("same", 1000L, "A", ChannelKind.LIVE, listId = "list-a"),
                    WatchHistoryEntry("same", 2000L, "B", ChannelKind.LIVE, listId = "list-b"),
                ),
                playbackPositions = listOf(
                    PlaybackPositionEntry("same", 100L, 1L, listId = "list-a"),
                    PlaybackPositionEntry("same", 200L, 2L, listId = "list-b"),
                ),
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-b",
                favoritesByList = mapOf("list-a" to setOf("a-fav"), "list-b" to setOf("b-fav")),
                hiddenGroupsByList = mapOf(
                    "list-a" to ProviderGroups(live = listOf("AHidden")),
                    "list-b" to ProviderGroups(live = listOf("BHidden")),
                ),
                hiddenChannelsByList = mapOf("list-a" to setOf("a-hidden"), "list-b" to setOf("b-hidden")),
            ),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        assertTrue(repo.deleteSavedList("list-a").isSuccess)
        assertFalse(storage.listFiles.containsKey("list-a"))
        assertFalse(storage.data.favoritesByList.containsKey("list-a"))
        assertFalse(storage.data.hiddenGroupsByList.containsKey("list-a"))
        assertFalse(storage.data.hiddenChannelsByList.containsKey("list-a"))
        assertTrue(storage.data.history.none { it.listId == "list-a" })
        assertTrue(storage.data.playbackPositions.none { it.listId == "list-a" })
        assertTrue("list-a" in storage.deletedListIds)
        assertEquals(setOf("list-b"), repo.state.value.activeListIds)
        assertEquals("list-b", repo.state.value.currentListId)
        assertEquals(setOf("b-fav"), repo.state.value.favorites)
        assertEquals(listOf("BHidden"), repo.state.value.hiddenGroups.live)
        assertEquals(setOf("b-hidden"), repo.state.value.hiddenChannelIds)

        assertTrue(repo.deleteSavedList("list-b").isSuccess)
        assertTrue(repo.state.value.savedLists.isEmpty())
        assertTrue(repo.state.value.activeListIds.isEmpty())
        assertNull(repo.state.value.currentListId)
        assertNull(repo.state.value.source)
        assertTrue(repo.state.value.channels.isEmpty())
        assertTrue(storage.data.favoritesByList.isEmpty())
        assertTrue(storage.data.hiddenGroupsByList.isEmpty())
        assertTrue(storage.data.hiddenChannelsByList.isEmpty())
        assertTrue(storage.data.history.isEmpty())
        assertTrue(storage.data.playbackPositions.isEmpty())
        assertTrue(storage.clearCount >= 1)
    }

    @Test
    fun sameChannelIdsStayIsolatedWhenSwitchingProviders() = runTest {
        val sourceA = xtreamSource.copy(sourceId = "xtream-a")
        val sourceB = xtreamSource.copy(sourceId = "xtream-b")
        val listA = SavedList(id = "list-a", name = "A", source = sourceA, channelCount = 1)
        val listB = SavedList(id = "list-b", name = "B", source = sourceB, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = sourceB,
                channels = listOf(channel("b-ch", "B")),
                favorites = emptySet(),
                draft = null,
                providerGroups = ProviderGroups(),
                savedLists = listOf(listA, listB),
                hiddenGroups = ProviderGroups(),
                history = listOf(
                    WatchHistoryEntry("same", 1000L, "A", ChannelKind.LIVE, listId = "list-a"),
                    WatchHistoryEntry("same", 2000L, "B", ChannelKind.LIVE, listId = "list-b"),
                ),
                playbackPositions = listOf(
                    PlaybackPositionEntry("same", 100L, 1L, listId = "list-a"),
                    PlaybackPositionEntry("same", 200L, 2L, listId = "list-b"),
                ),
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-b",
                favoritesByList = mapOf("list-a" to setOf("a-fav"), "list-b" to setOf("b-fav")),
                hiddenGroupsByList = mapOf(
                    "list-a" to ProviderGroups(live = listOf("AHidden")),
                    "list-b" to ProviderGroups(live = listOf("BHidden")),
                ),
                hiddenChannelsByList = mapOf("list-a" to setOf("a-hidden"), "list-b" to setOf("b-hidden")),
            ),
        )
        storage.listFiles["list-a"] = StoredChannels(listOf(channel("a-ch", "A")), ProviderGroups())
        storage.listFiles["list-b"] = StoredChannels(listOf(channel("b-ch", "B")), ProviderGroups())
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        assertTrue(repo.selectProvider("list-a").isSuccess)
        repo.toggleFavorite("same")
        repo.toggleHiddenChannel("same")
        repo.recordPlaybackPosition("same", 9999L)
        repo.recordWatch(channel("same", "A"))
        advanceUntilIdle()

        assertTrue(repo.selectProvider("list-b").isSuccess)
        assertFalse(repo.isFavorite("same"))
        assertFalse(repo.isChannelHidden("same"))
        assertEquals(200L, repo.playbackPosition("same"))

        repo.toggleFavorite("same")
        repo.toggleHiddenChannel("same")
        repo.recordPlaybackPosition("same", 8888L)
        repo.recordWatch(channel("same", "B"))
        advanceUntilIdle()

        assertTrue(repo.selectProvider("list-a").isSuccess)
        assertTrue(repo.isFavorite("same"))
        assertTrue(repo.isChannelHidden("same"))
        assertEquals(9999L, repo.playbackPosition("same"))

        assertTrue(repo.selectProvider("list-b").isSuccess)
        assertTrue(repo.isFavorite("same"))
        assertTrue(repo.isChannelHidden("same"))
        assertEquals(8888L, repo.playbackPosition("same"))
    }

    @Test
    fun renameSavedListKeepsIdentityStateAndRejectsDuplicates() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        assertTrue(repo.loadM3uUrl("http://example.com/a.m3u", null, "A").isSuccess)
        val idA = repo.state.value.currentListId!!
        assertTrue(repo.loadM3uUrl("http://example.com/b.m3u", null, "B").isSuccess)
        assertTrue(repo.activateSavedList(idA).isSuccess)

        repo.toggleFavorite("fav-chan")
        repo.toggleHiddenChannel("hid-chan")
        repo.setHiddenGroups(ChannelKind.LIVE, listOf("News"))

        val beforeSource = repo.state.value.source
        val beforeChannels = repo.state.value.channels
        val beforeActive = repo.state.value.activeListIds
        val beforeCurrent = repo.state.value.currentListId
        val beforeFavorites = repo.state.value.favorites
        val idB = repo.state.value.savedLists.first { it.name == "B" }.id

        assertTrue(repo.renameSavedList(idA, "  Renamed  ").isSuccess)
        assertEquals(listOf("Renamed", "B"), repo.state.value.savedLists.map { it.name })
        val renamed = repo.state.value.savedLists.first { it.id == idA }
        assertEquals(idA, renamed.id)
        assertEquals(beforeSource, renamed.source)
        assertEquals(2, renamed.channelCount)
        assertEquals(beforeActive, repo.state.value.activeListIds)
        assertEquals(beforeCurrent, repo.state.value.currentListId)
        assertEquals(beforeFavorites, repo.state.value.favorites)
        assertEquals("Renamed", storage.data.savedLists.first { it.id == idA }.name)

        assertTrue(repo.renameSavedList(idB, "renamed").isFailure)
        assertEquals(listOf("Renamed", "B"), repo.state.value.savedLists.map { it.name })

        assertTrue(repo.renameSavedList(idA, "   ").isFailure)
        assertTrue(repo.renameSavedList(idA, "a".repeat(61)).isFailure)
        assertTrue(repo.renameSavedList("missing", "X").isFailure)
        assertEquals(listOf("Renamed", "B"), repo.state.value.savedLists.map { it.name })
    }

    @Test
    fun updateSavedListChangesStalkerMacAndUpdatesCurrentSource() = runTest {
        val storage = FakeStorage()
        val channels = listOf(
            channel("stalker-live-1", "One", kind = ChannelKind.LIVE, cmd = "create_link x", stalker = true),
        )
        val stalker = FakeStalker().apply {
            result = StalkerLoadResult(
                portal = "http://portal.example/c/",
                mac = "00:1A:79:AA:BB:CC",
                channels = channels,
                warnings = emptyList(),
            )
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        assertTrue(repo.loadStalker("portal.example/c/", "00:1A:79:AA:BB:CC", "Stalker A").isSuccess)
        val id = repo.state.value.currentListId!!
        assertTrue(repo.updateSavedList(id, "  Stalker B  ", "11-22-33-44-55-66").isSuccess)
        val saved = repo.state.value.savedLists.first { it.id == id }
        assertEquals("Stalker B", saved.name)
        val savedSource = saved.source as SourceConfig.Stalker
        assertEquals("11:22:33:44:55:66", savedSource.mac)
        assertEquals("http://portal.example/c/", savedSource.portal)
        val currentSource = repo.state.value.source as SourceConfig.Stalker
        assertEquals("11:22:33:44:55:66", currentSource.mac)
        assertEquals("11:22:33:44:55:66", (storage.data.source as SourceConfig.Stalker).mac)
        assertEquals("Stalker B", storage.data.savedLists.first { it.id == id }.name)
        val invalid = repo.updateSavedList(id, "Stalker C", "not-a-mac")
        assertTrue(invalid.isFailure)
        assertEquals("Stalker B", repo.state.value.savedLists.first { it.id == id }.name)
        assertEquals("11:22:33:44:55:66", (repo.state.value.source as SourceConfig.Stalker).mac)
    }
    @Test
    fun stalkerLoadStoresExpiryAndRefreshUpdatesIt() = runTest {
        val storage = FakeStorage()
        val channels = listOf(
            channel("stalker-live-1", "One", kind = ChannelKind.LIVE, cmd = "create_link x", stalker = true),
        )
        val stalker = FakeStalker().apply {
            result = StalkerLoadResult(
                portal = "http://portal.example/c/",
                mac = "00:1A:79:AA:BB:CC",
                channels = channels,
                warnings = emptyList(),
                expiresAt = 1_767_225_600_000L,
            )
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        assertTrue(repo.loadStalker("portal.example/c/", "00:1A:79:AA:BB:CC", "Stalker A").isSuccess)
        val id = repo.state.value.currentListId!!
        assertEquals(1_767_225_600_000L, repo.state.value.savedLists.first { it.id == id }.expiresAt)

        stalker.result = stalker.result.copy(expiresAt = 1_800_000_000_000L)
        assertTrue(repo.refreshSavedList(id).isSuccess)
        assertEquals(1_800_000_000_000L, repo.state.value.savedLists.first { it.id == id }.expiresAt)
        assertEquals(1_800_000_000_000L, storage.data.savedLists.first { it.id == id }.expiresAt)
    }

    @Test
    fun updateSavedListEditsStalkerPortalMacAndClearsExpiry() = runTest {
        val storage = FakeStorage()
        val channels = listOf(
            channel("stalker-live-1", "One", kind = ChannelKind.LIVE, cmd = "create_link x", stalker = true),
        )
        val stalker = FakeStalker().apply {
            result = StalkerLoadResult(
                portal = "http://portal.example/c/",
                mac = "00:1A:79:AA:BB:CC",
                channels = channels,
                warnings = emptyList(),
                expiresAt = 1_767_225_600_000L,
            )
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        assertTrue(repo.loadStalker("portal.example/c/", "00:1A:79:AA:BB:CC", "Stalker A").isSuccess)
        val id = repo.state.value.currentListId!!
        assertTrue(
            repo.updateSavedList(
                id,
                SavedListEdit(
                    name = "Stalker B",
                    portal = "http://new.example:8080/c/",
                    mac = "11-22-33-44-55-66",
                ),
            ).isSuccess,
        )
        val saved = repo.state.value.savedLists.first { it.id == id }
        val source = saved.source as SourceConfig.Stalker
        assertEquals("Stalker B", saved.name)
        assertEquals("http://new.example:8080", source.portal)
        assertEquals("11:22:33:44:55:66", source.mac)
        assertNull(saved.expiresAt)
        assertEquals("http://new.example:8080", (repo.state.value.source as SourceConfig.Stalker).portal)
        assertEquals("11:22:33:44:55:66", (storage.data.source as SourceConfig.Stalker).mac)

        val invalidPortal = repo.updateSavedList(id, SavedListEdit(name = "Stalker B", portal = "ftp://bad"))
        assertTrue(invalidPortal.isFailure)
        val invalidMac = repo.updateSavedList(id, SavedListEdit(name = "Stalker B", mac = "bad"))
        assertTrue(invalidMac.isFailure)
        assertEquals("http://new.example:8080", (repo.state.value.source as SourceConfig.Stalker).portal)
        assertEquals("11:22:33:44:55:66", (repo.state.value.source as SourceConfig.Stalker).mac)
    }

    @Test
    fun updateSavedListEditsM3uAndXtreamFields() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        assertTrue(repo.loadM3uUrl("http://old.example/a.m3u", null, "M3U A").isSuccess)
        val m3uId = repo.state.value.currentListId!!
        assertTrue(
            repo.updateSavedList(
                m3uId,
                SavedListEdit(
                    name = "M3U B",
                    url = "http://new.example/b.m3u",
                    mac = "11-22-33-44-55-66",
                    epgUrl = "http://epg.example/guide.xml",
                ),
            ).isSuccess,
        )
        val updatedM3u = repo.state.value.savedLists.first { it.id == m3uId }.source as SourceConfig.M3uUrl
        assertEquals("http://new.example/b.m3u", updatedM3u.url)
        assertEquals("11:22:33:44:55:66", updatedM3u.mac)
        assertEquals("http://epg.example/guide.xml", updatedM3u.epgUrl)
        assertEquals("http://new.example/b.m3u", (repo.state.value.source as SourceConfig.M3uUrl).url)
        assertTrue(repo.updateSavedList(m3uId, SavedListEdit(name = "M3U B", url = "ftp://bad")).isFailure)
        assertTrue(repo.updateSavedList(m3uId, SavedListEdit(name = "M3U B", mac = "bad")).isFailure)

        val channels = listOf(channel("x1", "One"))
        val xtream = FakeXtream().apply { result = XtreamLoadResult(channels, emptyList()) }
        val repo2 = SourceRepository(FakeStorage(), FakeM3u(), xtream, FakeStalker(), scope = this)
        assertTrue(repo2.loadXtream("http://old.example:8080", "u1", "p1", "XT A").isSuccess)
        val xtreamId = repo2.state.value.currentListId!!
        assertTrue(
            repo2.updateSavedList(
                xtreamId,
                SavedListEdit(
                    name = "XT B",
                    host = "http://new.example:9090",
                    username = "u2",
                    password = "p2",
                ),
            ).isSuccess,
        )
        val updatedXtream = repo2.state.value.savedLists.first { it.id == xtreamId }.source as SourceConfig.Xtream
        assertEquals("http://new.example:9090", updatedXtream.host)
        assertEquals("u2", updatedXtream.username)
        assertEquals("p2", updatedXtream.password)
        assertTrue(
            repo2.updateSavedList(xtreamId, SavedListEdit(name = "XT B", host = "not-a-url")).isFailure,
        )
        assertTrue(
            repo2.updateSavedList(xtreamId, SavedListEdit(name = "XT B", username = " ")).isFailure,
        )
    }

    @Test
    fun renameSavedListKeepsExpiry() = runTest {
        val storage = FakeStorage()
        val channels = listOf(
            channel("stalker-live-1", "One", kind = ChannelKind.LIVE, cmd = "create_link x", stalker = true),
        )
        val stalker = FakeStalker().apply {
            result = StalkerLoadResult(
                portal = "http://portal.example/c/",
                mac = "00:1A:79:AA:BB:CC",
                channels = channels,
                warnings = emptyList(),
                expiresAt = 1_767_225_600_000L,
            )
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        assertTrue(repo.loadStalker("portal.example/c/", "00:1A:79:AA:BB:CC", "Stalker A").isSuccess)
        val id = repo.state.value.currentListId!!
        assertTrue(repo.renameSavedList(id, "Stalker Renamed").isSuccess)
        assertEquals(1_767_225_600_000L, repo.state.value.savedLists.first { it.id == id }.expiresAt)
    }

    @Test
    fun refreshSavedListUpdatesOnlyTargetAndKeepsOldOnFailure() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        assertTrue(repo.loadM3uUrl("http://example.com/a.m3u", null, "A").isSuccess)
        val idA = repo.state.value.currentListId!!
        assertTrue(repo.loadM3uUrl("http://example.com/b.m3u", null, "B").isSuccess)
        val idB = repo.state.value.currentListId!!
        assertEquals(2, repo.state.value.channels.size)

        val savedChannelsBefore = storage.savedChannels.size
        m3u.content = m3uContent + "\n#EXTINF:-1 tvg-id=\"three\",Three\nhttp://example.com/three\n"
        assertTrue(repo.refreshSavedList(idA).isSuccess)
        assertEquals(3, repo.state.value.savedLists.first { it.id == idA }.channelCount)
        assertEquals(3, storage.listFiles[idA]?.channels?.size)
        assertEquals(idB, repo.state.value.currentListId)
        assertEquals(2, repo.state.value.channels.size)
        assertEquals(savedChannelsBefore, storage.savedChannels.size)

        m3u.error = IllegalStateException("network down")
        val beforeCount = repo.state.value.savedLists.first { it.id == idA }.channelCount
        val beforeFile = storage.listFiles[idA]?.channels?.size
        assertTrue(repo.refreshSavedList(idA).isFailure)
        assertEquals("network down", repo.state.value.error)
        assertEquals(beforeCount, repo.state.value.savedLists.first { it.id == idA }.channelCount)
        assertEquals(beforeFile, storage.listFiles[idA]?.channels?.size)
        assertEquals(2, repo.state.value.channels.size)
        m3u.error = null

        m3u.calls.clear()
        assertTrue(repo.loadM3uRaw(m3uContent, "Local").isSuccess)
        val idLocal = repo.state.value.currentListId!!
        val callsBefore = m3u.calls.size
        val result = repo.refreshSavedList(idLocal)
        assertTrue(result.isFailure)
        assertEquals("Listele din fișier local nu pot fi actualizate automat.", result.exceptionOrNull()?.message)
        assertEquals(callsBefore, m3u.calls.size)
    }

    @Test
    fun backupV2RoundTripsMultipleProvidersAndFiltersUnknownState() = runTest {
        val sourceA = xtreamSource.copy(sourceId = "xtream-a")
        val sourceB = xtreamSource.copy(sourceId = "xtream-b")
        val listA = SavedList(id = "list-a", name = "A", source = sourceA, channelCount = 1)
        val listB = SavedList(id = "list-b", name = "B", source = sourceB, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = sourceB,
                channels = listOf(channel("b-ch", "B")),
                favorites = emptySet(),
                draft = null,
                providerGroups = ProviderGroups(),
                savedLists = listOf(listA, listB),
                hiddenGroups = ProviderGroups(),
                history = listOf(
                    WatchHistoryEntry("same", 1000L, "A", ChannelKind.LIVE, listId = "list-a"),
                    WatchHistoryEntry("same", 2000L, "B", ChannelKind.LIVE, listId = "list-b"),
                ),
                playbackPositions = listOf(
                    PlaybackPositionEntry("same", 100L, 1L, listId = "list-a"),
                    PlaybackPositionEntry("same", 200L, 2L, listId = "list-b"),
                ),
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-b",
                favoritesByList = mapOf("list-a" to setOf("a-fav"), "list-b" to setOf("b-fav")),
                hiddenGroupsByList = mapOf(
                    "list-a" to ProviderGroups(live = listOf("AHidden")),
                    "list-b" to ProviderGroups(live = listOf("BHidden")),
                ),
                hiddenChannelsByList = mapOf("list-a" to setOf("a-hidden"), "list-b" to setOf("b-hidden")),
            ),
        )
        storage.listFiles["list-a"] = StoredChannels(listOf(channel("a-ch", "A")), ProviderGroups())
        storage.listFiles["list-b"] = StoredChannels(listOf(channel("b-ch", "B")), ProviderGroups())
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        val settings = com.jarvis.iptv.data.settings.AppSettings()
            .withGroupSelection("list-ghost", com.jarvis.iptv.data.settings.GroupSelection(live = "G"))
            .copy(
                lastPlaylistRefreshByList = mapOf("list-ghost" to 123L),
                lastEpgRefreshBySource = mapOf("ghost" to 456L),
                reminders = listOf(
                    com.jarvis.iptv.data.settings.EpgReminder(
                        id = "r",
                        channelId = "c",
                        channelName = "n",
                        programTitle = "t",
                        startMs = System.currentTimeMillis() + 100_000L,
                        listId = "list-ghost",
                    ),
                ),
            )
        val payload = repo.buildBackup(settings)
        assertEquals(3, payload.formatVersion)
        assertEquals(setOf("list-a", "list-b"), payload.activeListIds)
        assertEquals("list-b", payload.currentListId)
        assertEquals(setOf("list-a", "list-b"), payload.favoritesByList.keys)
        assertEquals(setOf("list-a", "list-b"), payload.hiddenGroupsByList.keys)
        assertEquals(setOf("list-a", "list-b"), payload.hiddenChannelsByList.keys)
        assertEquals(2, payload.history.size)
        assertEquals(2, payload.playbackPositions.size)
        assertFalse(payload.settings!!.groupSelections.containsKey("list-ghost"))
        assertFalse(payload.settings.lastPlaylistRefreshByList.containsKey("list-ghost"))
        assertFalse(payload.settings.lastEpgRefreshBySource.containsKey("ghost"))
        assertTrue(payload.settings.reminders.isEmpty())

        val targetStorage = FakeStorage()
        val target = SourceRepository(targetStorage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        target.hydrate()
        assertTrue(target.restoreBackup(payload).isSuccess)
        assertEquals(setOf("list-a", "list-b"), target.state.value.activeListIds)
        assertEquals("list-b", target.state.value.currentListId)
        assertEquals(2, target.state.value.savedLists.size)
        assertEquals(payload.channels, target.state.value.channels)

        val listBEntry = payload.savedLists.first { it.list.id == "list-b" }
        assertEquals(listBEntry.channels, targetStorage.listFiles["list-b"]?.channels)

        assertTrue(target.selectProvider("list-a").isSuccess)
        assertEquals(setOf("a-fav"), target.state.value.favorites)
        assertEquals(listOf("AHidden"), target.state.value.hiddenGroups.live)
        assertEquals(setOf("a-hidden"), target.state.value.hiddenChannelIds)
        assertEquals(listOf("same"), target.state.value.history.map { it.channelId })
        assertEquals(100L, target.playbackPosition("same"))

        assertTrue(target.selectProvider("list-b").isSuccess)
        assertEquals(setOf("b-fav"), target.state.value.favorites)
        assertEquals(listOf("BHidden"), target.state.value.hiddenGroups.live)
        assertEquals(setOf("b-hidden"), target.state.value.hiddenChannelIds)
    }

    private fun categoryStorage(): PersistedData {
        val sourceB = SourceConfig.M3uUrl(
            url = "http://example.com/b.m3u",
            sourceId = "m3u-list-b",
        )
        val listA = SavedList(id = "list-a", name = "Alpha", source = xtreamSource, channelCount = 1)
        val listB = SavedList(id = "list-b", name = "Beta", source = sourceB, channelCount = 1)
        return PersistedData(
            source = xtreamSource,
            channels = listOf(channel("a-1", "A1", "http://x/a1")),
            favorites = emptySet(),
            draft = null,
            savedLists = listOf(listA, listB),
            activeListIds = setOf("list-a", "list-b"),
            currentListId = "list-a",
        )
    }

    @Test
    fun categoryCrudValidatesNamesAndPersists() = runTest {
        val storage = FakeStorage(categoryStorage())
        storage.listFiles["list-b"] = StoredChannels(
            listOf(channel("b-1", "B1", "http://x/b1")),
            ProviderGroups(),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        assertTrue(repo.createCategory("  Mix  ").isSuccess)
        val created = repo.state.value.customCategories.single()
        assertEquals("Mix", created.name)
        assertEquals(listOf(created), storage.savedCategories.last())

        val dup = repo.createCategory("mix")
        assertTrue(dup.isFailure)
        assertEquals("Există deja o categorie cu acest nume.", dup.exceptionOrNull()?.message)
        assertTrue(repo.createCategory("   ").isFailure)
        assertTrue(repo.createCategory("x".repeat(61)).isFailure)

        val id = created.id
        assertTrue(repo.createCategory("Other").isSuccess)
        val otherId = repo.state.value.customCategories.first { it.name == "Other" }.id
        assertTrue(repo.renameCategory(id, "other").isFailure)
        assertTrue(repo.deleteCategory(otherId).isSuccess)
        assertTrue(repo.renameCategory(id, "MIX").isSuccess)
        assertEquals("MIX", repo.state.value.customCategories.single().name)
        assertTrue(repo.renameCategory(id, "x".repeat(61)).isFailure)
        assertTrue(repo.renameCategory(id, "Mix2").isSuccess)
        assertEquals("Mix2", repo.state.value.customCategories.single().name)

        val addA = repo.toggleCategoryMembership(id, "list-a", "a-1")
        assertTrue(addA.isSuccess)
        assertEquals(true, addA.getOrNull())
        val addB = repo.toggleCategoryMembership(id, "list-b", "b-1")
        assertEquals(true, addB.getOrNull())
        assertEquals(
            listOf(ChannelRef("list-a", "a-1"), ChannelRef("list-b", "b-1")),
            repo.state.value.customCategories.single().entries,
        )

        val removed = repo.toggleCategoryMembership(id, "list-a", "a-1")
        assertTrue(removed.isSuccess)
        assertEquals(false, removed.getOrNull())
        assertEquals(
            listOf(ChannelRef("list-b", "b-1")),
            repo.state.value.customCategories.single().entries,
        )
        assertTrue(repo.removeFromCategory(id, "list-b", "b-1").isSuccess)
        assertTrue(repo.state.value.customCategories.single().entries.isEmpty())
        assertTrue(repo.removeFromCategory(id, "list-b", "b-1").isSuccess)

        assertTrue(repo.deleteCategory("missing").isFailure)
        assertTrue(repo.toggleCategoryMembership("missing", "list-a", "a-1").isFailure)
        assertTrue(repo.renameCategory("missing", "Other").isFailure)
        assertTrue(repo.deleteCategory(id).isSuccess)
        assertTrue(repo.state.value.customCategories.isEmpty())
        assertTrue(storage.savedCategories.last().isEmpty())
    }

    @Test
    fun resolveCategoriesHandlesMixedProvidersInactiveHiddenAndMissing() = runTest {
        val sourceB = SourceConfig.M3uUrl(url = "http://example.com/b.m3u", sourceId = "m3u-list-b")
        val sourceC = SourceConfig.M3uUrl(url = "http://example.com/c.m3u", sourceId = "m3u-list-c")
        val listA = SavedList(id = "list-a", name = "Alpha", source = xtreamSource, channelCount = 3)
        val listB = SavedList(id = "list-b", name = "Beta", source = sourceB, channelCount = 3)
        val listC = SavedList(id = "list-c", name = "Gamma", source = sourceC, channelCount = 1)
        val channelsA = listOf(
            channel("same", "A same", "http://x/a-same"),
            Channel(
                id = "series-7",
                name = "Series 7",
                kind = ChannelKind.SERIES,
                seriesId = "7",
            ),
            Channel(
                id = "series-7-s1-e1",
                name = "Series 7 Ep 1",
                kind = ChannelKind.SERIES,
                seriesId = "7",
                seasonNumber = 1,
                episodeNumber = 1,
            ),
        )
        val storage = FakeStorage(
            PersistedData(
                source = xtreamSource,
                channels = channelsA,
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(listA, listB, listC),
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-a",
                hiddenChannelsByList = mapOf("list-b" to setOf("b-hidden")),
            ),
        )
        storage.listFiles["list-b"] = StoredChannels(
            listOf(
                channel("same", "B same", "http://x/b-same"),
                channel("b-hidden", "Hidden", "http://x/hidden"),
                channel("b-ok", "OK", "http://x/ok"),
            ),
            ProviderGroups(),
        )
        storage.listFiles["list-c"] = StoredChannels(
            listOf(channel("c-1", "C1", "http://x/c1")),
            ProviderGroups(),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        assertTrue(repo.createCategory("Mix").isSuccess)
        val id = repo.state.value.customCategories.single().id
        listOf(
            "list-a" to "same",
            "list-b" to "same",
            "list-a" to "series-7-s1-e1",
            "list-b" to "b-ok",
            "list-b" to "b-hidden",
            "list-b" to "missing",
            "list-c" to "c-1",
        ).forEach { (listId, channelId) ->
            assertTrue(repo.toggleCategoryMembership(id, listId, channelId).isSuccess)
        }

        val resolved = repo.resolveCategories().single()
        assertEquals("Mix", resolved.name)
        assertEquals(
            listOf(
                "list-a|same",
                "list-b|same",
                "list-a|series-7-s1-e1",
                "list-b|b-ok",
                "list-b|missing",
                "list-c|c-1",
            ),
            resolved.entries.map { it.key },
        )

        val aSame = resolved.entries.first { it.key == "list-a|same" }
        assertTrue(aSame.available)
        assertEquals("A same", aSame.channel?.name)
        assertEquals("Alpha", aSame.providerName)
        assertTrue(aSame.providerActive)

        val bSame = resolved.entries.first { it.key == "list-b|same" }
        assertTrue(bSame.available)
        assertEquals("B same", bSame.channel?.name)
        assertEquals("Beta", bSame.providerName)
        assertTrue(bSame.providerActive)

        val missing = resolved.entries.first { it.key == "list-b|missing" }
        assertNull(missing.channel)
        assertFalse(missing.available)

        val inactive = resolved.entries.first { it.key == "list-c|c-1" }
        assertFalse(inactive.providerActive)
        assertFalse(inactive.available)
        assertEquals("C1", inactive.channel?.name)

        // The non-current provider file is read once and cached.
        val bLoadsBefore = storage.listLoads.count { it == "list-b" }
        repo.resolveCategories()
        assertEquals(bLoadsBefore, storage.listLoads.count { it == "list-b" })

        // Hiding a channel (or its parent series) removes it from resolved entries
        // without erasing the stored reference.
        repo.toggleHiddenChannel("same")
        assertTrue(repo.resolveCategories().single().entries.none { it.key == "list-a|same" })
        assertEquals(7, repo.state.value.customCategories.single().entries.size)
        repo.toggleHiddenChannel("same")
        assertTrue(repo.resolveCategories().single().entries.any { it.key == "list-a|same" })

        repo.toggleHiddenChannel("series-7")
        assertTrue(repo.resolveCategories().single().entries.none { it.key == "list-a|series-7-s1-e1" })
        repo.toggleHiddenChannel("series-7")
        assertTrue(repo.resolveCategories().single().entries.any { it.key == "list-a|series-7-s1-e1" })
    }

    @Test
    fun resolveCategoriesFallsBackToListOwningChannelWhenStoredListIdIsWrong() = runTest {
        val sourceB = SourceConfig.M3uUrl(url = "http://example.com/b.m3u", sourceId = "m3u-list-b")
        val listA = SavedList(id = "list-a", name = "Alpha", source = xtreamSource, channelCount = 1)
        val listB = SavedList(id = "list-b", name = "Beta", source = sourceB, channelCount = 2)
        val storage = FakeStorage(
            PersistedData(
                source = xtreamSource,
                channels = listOf(channel("a-1", "A1", "http://x/a1")),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(listA, listB),
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-a",
                customCategories = listOf(
                    CustomCategory(
                        id = "cat-1",
                        name = "Mix",
                        entries = listOf(
                            ChannelRef("list-a", "b-1"),
                            ChannelRef("list-a", "b-hidden"),
                            ChannelRef("list-b", "b-1"),
                        ),
                    ),
                ),
                hiddenChannelsByList = mapOf("list-b" to setOf("b-hidden")),
            ),
        )
        storage.listFiles["list-a"] = StoredChannels(
            listOf(channel("a-1", "A1", "http://x/a1")),
            ProviderGroups(),
        )
        storage.listFiles["list-b"] = StoredChannels(
            listOf(
                channel("b-1", "B1", "http://x/b1"),
                channel("b-hidden", "Hidden", "http://x/b-hidden"),
            ),
            ProviderGroups(),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        val entries = repo.resolveCategories().single().entries
        assertEquals(listOf("list-b|b-1", "list-b|b-1"), entries.map { it.key })
        val remapped = entries.first()
        assertEquals("B1", remapped.channel?.name)
        assertEquals("Beta", remapped.providerName)
        assertEquals("list-a", remapped.refListId)
        assertTrue(remapped.providerActive)
        assertTrue(remapped.available)
        // Stored category references stay untouched for diagnostics/removal.
        assertEquals(3, repo.state.value.customCategories.single().entries.size)
    }

    @Test
    fun resolveCategoriesRetriesAfterTransientListLoadFailure() = runTest {
        val sourceB = SourceConfig.M3uUrl(url = "http://example.com/b.m3u", sourceId = "m3u-list-b")
        val listA = SavedList(id = "list-a", name = "Alpha", source = xtreamSource, channelCount = 1)
        val listB = SavedList(id = "list-b", name = "Beta", source = sourceB, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = xtreamSource,
                channels = listOf(channel("a-1", "A1", "http://x/a1")),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(listA, listB),
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-a",
                customCategories = listOf(
                    CustomCategory(
                        id = "cat-1",
                        name = "Mix",
                        entries = listOf(ChannelRef("list-b", "b-1")),
                    ),
                ),
            ),
        )
        storage.listFiles["list-b"] = StoredChannels(
            listOf(channel("b-1", "B1", "http://x/b1")),
            ProviderGroups(),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        storage.failingListId = "list-b"
        val failed = repo.resolveCategories().single().entries.single()
        assertNull(failed.channel)
        assertFalse(failed.available)

        storage.failingListId = null
        val retried = repo.resolveCategories().single().entries.single()
        assertEquals("B1", retried.channel?.name)
        assertTrue(retried.available)
        assertEquals("list-b", retried.listId)
    }

    @Test
    fun resolveActiveProviderChannelsReturnsOnlyActiveListsInSavedOrder() = runTest {
        val sourceB = SourceConfig.M3uUrl(url = "http://example.com/b.m3u", sourceId = "m3u-list-b")
        val sourceC = SourceConfig.M3uUrl(url = "http://example.com/c.m3u", sourceId = "m3u-list-c")
        val listA = SavedList(id = "list-a", name = "Alpha", source = xtreamSource, channelCount = 2)
        val listB = SavedList(id = "list-b", name = "Beta", source = sourceB, channelCount = 2)
        val listC = SavedList(id = "list-c", name = "Gamma", source = sourceC, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = xtreamSource,
                channels = listOf(
                    channel("a-1", "A1", "http://x/a1"),
                    channel("a-hidden", "A Hidden", "http://x/a-hidden"),
                ),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(listA, listB, listC),
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-a",
                hiddenChannelsByList = mapOf(
                    "list-a" to setOf("a-hidden"),
                    "list-b" to setOf("b-hidden"),
                    "list-c" to setOf("c-1"),
                ),
            ),
        )
        storage.listFiles["list-b"] = StoredChannels(
            listOf(
                channel("b-1", "B1", "http://x/b1"),
                channel("b-hidden", "B Hidden", "http://x/b-hidden"),
            ),
            ProviderGroups(),
        )
        storage.listFiles["list-c"] = StoredChannels(
            listOf(channel("c-1", "C1", "http://x/c1")),
            ProviderGroups(),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        val providers = repo.resolveActiveProviderChannels()
        assertEquals(listOf("list-a", "list-b"), providers.map { it.listId })
        assertEquals(listOf("Alpha", "Beta"), providers.map { it.providerName })
        assertEquals(listOf("a-1", "a-hidden"), providers[0].channels.map { it.id })
        assertEquals(setOf("a-hidden"), providers[0].hiddenChannelIds)
        assertEquals(listOf("b-1", "b-hidden"), providers[1].channels.map { it.id })
        assertEquals(setOf("b-hidden"), providers[1].hiddenChannelIds)
        assertTrue(storage.listLoads.none { it == "list-c" })
        assertEquals(1, storage.listLoads.count { it == "list-a" })

        // Cached per-list snapshot is reused until the list changes.
        val loadsBefore = storage.listLoads.count { it == "list-b" }
        repo.resolveActiveProviderChannels()
        assertEquals(loadsBefore, storage.listLoads.count { it == "list-b" })
    }

    @Test
    fun resolveSecondaryProviderChannelsUsesNextTwoCachedListsOnly() = runTest {
        val sourceA = SourceConfig.M3uUrl(url = "http://example.com/a.m3u", sourceId = "src-a")
        val sourceB = SourceConfig.M3uUrl(url = "http://example.com/b.m3u", sourceId = "src-b")
        val sourceC = SourceConfig.M3uUrl(url = "http://example.com/c.m3u", sourceId = "src-c")
        val sourceD = SourceConfig.M3uUrl(url = "http://example.com/d.m3u", sourceId = "src-d")
        val listA = SavedList("list-a", "Alpha", sourceA, channelCount = 1)
        val listB = SavedList("list-b", "Beta", sourceB, channelCount = 2)
        val listC = SavedList("list-c", "Gamma", sourceC, channelCount = 1)
        val listD = SavedList("list-d", "Delta", sourceD, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = sourceA,
                channels = listOf(channel("a-1", "A1", "http://x/a1")),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(listA, listB, listC, listD),
                activeListIds = setOf("list-a", "list-d"),
                currentListId = "list-a",
                favoritesByList = mapOf("list-b" to setOf("b-fav")),
                hiddenGroupsByList = mapOf(
                    "list-b" to ProviderGroups(live = listOf(" Adult ", " ")),
                ),
                hiddenChannelsByList = mapOf("list-b" to setOf("b-hidden")),
            ),
        )
        storage.listFiles["list-b"] = StoredChannels(
            listOf(
                channel("b-1", "B1", "http://x/b1"),
                channel("b-hidden", "B Hidden", "http://x/b-hidden"),
                channel("b-fav", "B Fav", "http://x/b-fav"),
            ),
            ProviderGroups(),
        )
        storage.listFiles["list-c"] = StoredChannels(
            listOf(channel("c-1", "C1", "http://x/c1")),
            ProviderGroups(),
        )
        storage.listFiles["list-d"] = StoredChannels(
            listOf(channel("d-1", "D1", "http://x/d1")),
            ProviderGroups(),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        val secondary = repo.resolveSecondaryProviderChannels()
        assertEquals(listOf("list-b", "list-c"), secondary.map { it.listId })
        assertEquals(listOf("Beta", "Gamma"), secondary.map { it.providerName })
        assertEquals(listOf("b-1", "b-hidden", "b-fav"), secondary[0].channels.map { it.id })
        assertEquals(setOf("b-hidden"), secondary[0].hiddenChannelIds)
        assertEquals(setOf("Adult"), secondary[0].hiddenLiveGroups)
        assertEquals(setOf("b-fav"), secondary[0].favorites)
        assertEquals(listOf("c-1"), secondary[1].channels.map { it.id })
        assertTrue(storage.listLoads.none { it == "list-d" })

        val loadsBefore = storage.listLoads.count { it == "list-b" }
        repo.resolveSecondaryProviderChannels()
        assertEquals(loadsBefore, storage.listLoads.count { it == "list-b" })

        // Custom categories reuse the warmed secondary cache without another disk read.
        assertTrue(repo.createCategory("Mix").isSuccess)
        val categoryId = repo.state.value.customCategories.single().id
        assertTrue(repo.toggleCategoryMembership(categoryId, "list-c", "c-1").isSuccess)
        val categoryLoadsBefore = storage.listLoads.size
        val entries = repo.resolveCategories().single().entries
        assertEquals("C1", entries.single().channel?.name)
        assertEquals(categoryLoadsBefore, storage.listLoads.size)
    }

    @Test
    fun resolveSecondaryProviderChannelsHonorsPreferredSlots() = runTest {
        val sourceA = SourceConfig.M3uUrl(url = "http://example.com/a.m3u", sourceId = "src-a")
        val sourceB = SourceConfig.M3uUrl(url = "http://example.com/b.m3u", sourceId = "src-b")
        val sourceC = SourceConfig.M3uUrl(url = "http://example.com/c.m3u", sourceId = "src-c")
        val sourceD = SourceConfig.M3uUrl(url = "http://example.com/d.m3u", sourceId = "src-d")
        val listA = SavedList("list-a", "Alpha", sourceA, channelCount = 1)
        val listB = SavedList("list-b", "Beta", sourceB, channelCount = 1)
        val listC = SavedList("list-c", "Gamma", sourceC, channelCount = 1)
        val listD = SavedList("list-d", "Delta", sourceD, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = sourceA,
                channels = listOf(channel("a-1", "A1", "http://x/a1")),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(listA, listB, listC, listD),
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-a",
            ),
        )
        storage.listFiles["list-b"] = StoredChannels(listOf(channel("b-1", "B1")), ProviderGroups())
        storage.listFiles["list-c"] = StoredChannels(listOf(channel("c-1", "C1")), ProviderGroups())
        storage.listFiles["list-d"] = StoredChannels(listOf(channel("d-1", "D1")), ProviderGroups())
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        val ordered = repo.resolveSecondaryProviderChannels(
            preferredListIds = listOf("list-c", "list-a", "list-missing", "list-b"),
        )
        assertEquals(listOf("list-c", "list-b"), ordered.map { it.listId })
        assertEquals(listOf("Gamma", "Beta"), ordered.map { it.providerName })

        // Explicit selection is not auto-filled with remaining saved lists.
        val single = repo.resolveSecondaryProviderChannels(preferredListIds = listOf("list-d"))
        assertEquals(listOf("list-d"), single.map { it.listId })

        val none = repo.resolveSecondaryProviderChannels(preferredListIds = emptyList())
        assertTrue(none.isEmpty())
    }

    @Test
    fun cacheSavedListBuildsEncryptedListCacheWithoutSwitchingProvider() = runTest {
        val sourceA = SourceConfig.M3uUrl(url = "http://example.com/a.m3u", sourceId = "src-a")
        val sourceB = SourceConfig.M3uUrl(url = "http://example.com/b.m3u", sourceId = "src-b")
        val listA = SavedList("list-a", "Alpha", sourceA, channelCount = 1)
        val listB = SavedList("list-b", "Beta", sourceB, channelCount = 0)
        val storage = FakeStorage(
            PersistedData(
                source = sourceA,
                channels = listOf(channel("a-1", "A1", "http://x/a1")),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(listA, listB),
                activeListIds = setOf("list-a"),
                currentListId = "list-a",
            ),
        )
        val m3u = FakeM3u().apply { content = m3uContent }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()

        val result = repo.cacheSavedList("list-b")
        assertTrue(result.isSuccess)
        assertEquals(2, result.getOrThrow())
        assertEquals("list-a", repo.state.value.currentListId)
        assertEquals(sourceA, repo.state.value.source)
        assertEquals(2, repo.state.value.savedLists.first { it.id == "list-b" }.channelCount)
        assertEquals(1, storage.listChannelWrites.size)
        assertEquals("list-b", storage.listChannelWrites.single().first.id)
        assertEquals(2, storage.listChannelWrites.single().second.size)
        assertEquals(1, m3u.calls.size)

        val loadsBefore = storage.listLoads.size
        val secondary = repo.resolveSecondaryProviderChannels(preferredListIds = listOf("list-b"))
        assertEquals(listOf("list-b"), secondary.map { it.listId })
        assertEquals(2, secondary.single().channels.size)
        assertEquals(loadsBefore, storage.listLoads.size)
    }

    @Test
    fun refreshInvalidatesCategoryChannelCache() = runTest {
        val sourceB = SourceConfig.M3uUrl(url = "http://example.com/b.m3u", sourceId = "m3u-list-b")
        val listA = SavedList(id = "list-a", name = "Alpha", source = xtreamSource, channelCount = 1)
        val listB = SavedList(id = "list-b", name = "Beta", source = sourceB, channelCount = 1)
        val storage = FakeStorage(
            PersistedData(
                source = xtreamSource,
                channels = listOf(channel("a-1", "A1", "http://x/a1")),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(listA, listB),
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-a",
            ),
        )
        storage.listFiles["list-b"] = StoredChannels(
            listOf(channel("b-old", "Old", "http://x/old")),
            ProviderGroups(),
        )
        val m3u = FakeM3u().apply {
            content = "#EXTINF:-1,New\nhttp://x/new"
        }
        val newChannel = M3uParser.parse(m3u.content).single()
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()
        assertTrue(repo.createCategory("Mix").isSuccess)
        val id = repo.state.value.customCategories.single().id
        assertTrue(repo.toggleCategoryMembership(id, "list-b", newChannel.id).isSuccess)

        assertNull(repo.resolveCategories().single().entries.single().channel)
        val loadsAfterFirst = storage.listLoads.count { it == "list-b" }

        assertTrue(repo.refreshSavedList("list-b").isSuccess)

        val resolved = repo.resolveCategories().single()
        assertEquals("New", resolved.entries.single().channel?.name)
        assertEquals(newChannel.id, resolved.entries.single().channel?.id)
        assertEquals(loadsAfterFirst, storage.listLoads.count { it == "list-b" })
    }

    @Test
    fun categoriesSurviveBackupRestoreAndPruneOnProviderDelete() = runTest {
        val storage = FakeStorage(categoryStorage())
        storage.listFiles["list-b"] = StoredChannels(
            listOf(channel("b-1", "B1", "http://x/b1")),
            ProviderGroups(),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        repo.hydrate()
        assertTrue(repo.createCategory("Mix").isSuccess)
        val id = repo.state.value.customCategories.single().id
        assertTrue(repo.toggleCategoryMembership(id, "list-a", "a-1").isSuccess)
        assertTrue(repo.toggleCategoryMembership(id, "list-b", "b-1").isSuccess)

        val payload = repo.buildBackup(com.jarvis.iptv.data.settings.AppSettings())
        assertEquals(3, payload.formatVersion)
        assertEquals(
            listOf(ChannelRef("list-a", "a-1"), ChannelRef("list-b", "b-1")),
            payload.customCategories.single().entries,
        )

        val targetStorage = FakeStorage()
        val target = SourceRepository(targetStorage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        target.hydrate()
        assertTrue(target.restoreBackup(payload).isSuccess)
        assertEquals(repo.state.value.customCategories, target.state.value.customCategories)
        assertEquals(repo.state.value.customCategories, targetStorage.savedCategories.last())
        val restoredEntries = target.resolveCategories().single().entries
        assertEquals(2, restoredEntries.size)
        assertTrue(restoredEntries.all { it.available })

        // Deleting a provider prunes its references but keeps the category.
        assertTrue(repo.deleteSavedList("list-b").isSuccess)
        assertEquals(
            listOf(ChannelRef("list-a", "a-1")),
            repo.state.value.customCategories.single().entries,
        )
        assertEquals(repo.state.value.customCategories, storage.savedCategories.last())

        // A v2 backup without categories still restores.
        val v2 = BackupPayload(
            formatVersion = 2,
            source = xtreamSource,
            channels = listOf(channel("a-1", "A1", "http://x/a1")),
            providerGroups = ProviderGroups(),
            savedLists = payload.savedLists,
            activeListIds = setOf("list-a", "list-b"),
            currentListId = "list-a",
        )
        val v2Storage = FakeStorage()
        val v2Repo = SourceRepository(v2Storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        v2Repo.hydrate()
        assertTrue(v2Repo.restoreBackup(v2).isSuccess)
        assertTrue(v2Repo.state.value.customCategories.isEmpty())

        // A v3 backup with unknown list/channel refs is sanitized on restore.
        val ghost = BackupPayload(
            formatVersion = 3,
            source = xtreamSource,
            channels = listOf(channel("a-1", "A1", "http://x/a1")),
            providerGroups = ProviderGroups(),
            savedLists = payload.savedLists,
            activeListIds = setOf("list-a"),
            currentListId = "list-a",
            customCategories = listOf(
                CustomCategory(
                    id = "cat-ghost",
                    name = "Ghost",
                    entries = listOf(
                        ChannelRef("list-a", "a-1"),
                        ChannelRef("list-a", "a-1"),
                        ChannelRef("list-gone", "x"),
                    ),
                ),
            ),
        )
        val ghostRepo = SourceRepository(FakeStorage(), FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        ghostRepo.hydrate()
        assertTrue(ghostRepo.restoreBackup(ghost).isSuccess)
        assertEquals(
            listOf(ChannelRef("list-a", "a-1")),
            ghostRepo.state.value.customCategories.single().entries,
        )
    }

    @Test
    fun restoreV1BackupMigratesToCurrentProvider() = runTest {
        val payload = BackupPayload(
            formatVersion = 1,
            source = xtreamSource,
            channels = listOf(channel("same", "One")),
            favorites = setOf("same"),
            hiddenGroups = ProviderGroups(live = listOf("News")),
            savedLists = emptyList(),
            history = listOf(WatchHistoryEntry("same", 1000L, "One", ChannelKind.LIVE)),
            playbackPositions = listOf(PlaybackPositionEntry("same", 5000L, 2000L)),
        )
        val targetStorage = FakeStorage()
        val target = SourceRepository(targetStorage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        target.hydrate()
        assertTrue(target.restoreBackup(payload).isSuccess)
        val list = target.state.value.savedLists.single()
        assertEquals(setOf(list.id), target.state.value.activeListIds)
        assertEquals(list.id, target.state.value.currentListId)
        assertEquals(setOf("same"), target.state.value.favorites)
        assertEquals(listOf("News"), target.state.value.hiddenGroups.live)
        assertEquals(listOf(list.id), target.state.value.history.map { it.listId })
        assertEquals(listOf(list.id), target.state.value.playbackPositions.map { it.listId })
        assertEquals(setOf("same"), targetStorage.data.favoritesByList[list.id])
        assertNotNull(targetStorage.listFiles[list.id])

        val existingList = SavedList(id = "list-existing", name = "Existing", source = xtreamSource, channelCount = 1)
        val payload2 = BackupPayload(
            formatVersion = 1,
            source = xtreamSource,
            channels = listOf(channel("same", "One")),
            favorites = setOf("same"),
            savedLists = listOf(
                BackupListEntry(
                    list = existingList,
                    channels = listOf(channel("same", "One")),
                    groups = ProviderGroups(),
                ),
            ),
            history = emptyList(),
            playbackPositions = emptyList(),
        )
        val targetStorage2 = FakeStorage()
        val target2 = SourceRepository(targetStorage2, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        target2.hydrate()
        assertTrue(target2.restoreBackup(payload2).isSuccess)
        assertEquals(1, target2.state.value.savedLists.size)
        assertEquals(existingList.id, target2.state.value.savedLists.single().id)
        assertEquals(existingList.id, target2.state.value.currentListId)
    }
}
