package com.jarvis.iptv.ui

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.FormDraft
import com.jarvis.iptv.data.model.PlaybackPositionEntry
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.data.model.SavedList
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.model.SourceMode
import com.jarvis.iptv.data.model.WatchHistoryEntry
import com.jarvis.iptv.data.remote.M3uRemote
import com.jarvis.iptv.data.remote.StalkerLoadResult
import com.jarvis.iptv.data.remote.StalkerRemote
import com.jarvis.iptv.data.remote.StalkerSeason
import com.jarvis.iptv.data.remote.XtreamEpisode
import com.jarvis.iptv.data.remote.XtreamLoadResult
import com.jarvis.iptv.data.remote.XtreamRemote
import com.jarvis.iptv.data.repository.SourceRepository
import com.jarvis.iptv.data.storage.PersistedData
import com.jarvis.iptv.data.storage.SourceStorage
import com.jarvis.iptv.data.storage.StoredChannels
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val testDispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(testDispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class JarvisViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class FakeStorage(
        initial: PersistedData = PersistedData(null, emptyList(), emptySet(), null),
    ) : SourceStorage {
        var data: PersistedData = initial
        var loadAllCalls = 0
        var loadGate: CompletableDeferred<Unit>? = null
        val savedDrafts = mutableListOf<FormDraft>()
        val events = mutableListOf<String>()
        val listFiles = mutableMapOf<String, StoredChannels>()
        val deletedListIds = mutableListOf<String>()

        override suspend fun loadAll(): PersistedData {
            loadAllCalls++
            loadGate?.await()
            return data
        }

        override suspend fun saveDraft(draft: FormDraft) {
            events += "saveDraft"
            savedDrafts += draft
            data = data.copy(draft = draft)
        }

        override suspend fun saveSource(source: SourceConfig?) {
            data = data.copy(source = source)
        }

        override suspend fun saveChannels(
            source: SourceConfig?,
            channels: List<Channel>,
            groups: ProviderGroups,
        ) {
            data = data.copy(channels = channels, providerGroups = groups)
        }

        override suspend fun saveFavorites(ids: Set<String>) {
            data = data.copy(favorites = ids)
        }

        override suspend fun saveHiddenGroups(groups: ProviderGroups) {
            data = data.copy(hiddenGroups = groups)
        }

        override suspend fun saveHistory(entries: List<WatchHistoryEntry>) {
            data = data.copy(history = entries)
        }

        override suspend fun savePlaybackPositions(entries: List<PlaybackPositionEntry>) {
            data = data.copy(playbackPositions = entries)
        }

        override suspend fun clearSourceAndChannels() {
            data = data.copy(source = null, channels = emptyList())
        }

        override suspend fun saveSavedLists(lists: List<SavedList>) {
            data = data.copy(savedLists = lists)
        }

        override suspend fun saveListChannels(
            list: SavedList,
            channels: List<Channel>,
            groups: ProviderGroups,
        ) {
            listFiles[list.id] = StoredChannels(channels, groups)
        }

        override suspend fun loadListChannels(list: SavedList): StoredChannels? = listFiles[list.id]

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
        ): List<XtreamEpisode> = emptyList()
    }

    private class FakeStalker(
        private val events: MutableList<String>? = null,
    ) : StalkerRemote {
        var result: StalkerLoadResult = StalkerLoadResult("", "", emptyList(), emptyList())
        var error: Throwable? = null
        val loadCalls = mutableListOf<Pair<String, String>>()
        val loadSerials = mutableListOf<String?>()
        var seasons: List<StalkerSeason> = emptyList()

        override suspend fun load(
            portalRaw: String,
            macRaw: String,
            serial: String?,
            onProgress: (String, String?) -> Unit,
        ): StalkerLoadResult {
            events?.add("stalker.load")
            loadCalls += portalRaw to macRaw
            loadSerials += serial
            error?.let { throw it }
            return result
        }

        override suspend fun resolveLink(
            portalRaw: String,
            macRaw: String,
            kind: ChannelKind,
            cmd: String,
            episode: Int?,
        ): String = ""

        override suspend fun loadSeasons(
            portalRaw: String,
            macRaw: String,
            seriesId: String,
        ): List<StalkerSeason> = seasons
    }

    @Test
    fun restoresSavedDraftOverActiveSource() = runTest {
        val activeSource = SourceConfig.M3uUrl(
            url = "http://old.example/playlist.m3u",
            mac = "00:1A:79:11:22:33",
            sourceId = "m3u-old",
        )
        val savedDraft = FormDraft(
            mode = SourceMode.STALKER,
            portal = "http://portal.example/c/",
            mac = "00:1A:79:AA:BB:CC",
        )
        val storage = FakeStorage(
            PersistedData(
                source = activeSource,
                channels = emptyList(),
                favorites = emptySet(),
                draft = savedDraft,
            ),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)

        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        val draft = vm.ui.value.draft
        assertTrue(draft.formReady)
        assertEquals(SourceMode.STALKER, draft.mode)
        assertEquals("http://portal.example/c/", draft.portal)
        assertEquals("00:1A:79:AA:BB:CC", draft.mac)
        assertEquals(activeSource, vm.ui.value.source.source)
        assertTrue(storage.savedDrafts.isEmpty())
    }

    @Test
    fun prefillsFormFromActiveSourceWhenNoDraft() = runTest {
        val activeSource = SourceConfig.M3uUrl(
            url = "http://active.example/list.m3u",
            mac = "00:1A:79:11:22:33",
            sourceId = "m3u-active",
        )
        val storage = FakeStorage(
            PersistedData(
                source = activeSource,
                channels = emptyList(),
                favorites = emptySet(),
                draft = null,
            ),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)

        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        val draft = vm.ui.value.draft
        assertTrue(draft.formReady)
        assertEquals(SourceMode.M3U_URL, draft.mode)
        assertEquals("http://active.example/list.m3u", draft.m3uUrl)
        assertEquals("00:1A:79:11:22:33", draft.m3uMac)
        assertTrue(storage.savedDrafts.isEmpty())
    }

    @Test
    fun doesNotPersistBlankDraftBeforeHydration() = runTest {
        val storedDraft = FormDraft(
            mode = SourceMode.STALKER,
            portal = "http://portal.example/c/",
            mac = "00:1A:79:AA:BB:CC",
        )
        val storage = FakeStorage(
            PersistedData(
                source = null,
                channels = emptyList(),
                favorites = emptySet(),
                draft = storedDraft,
            ),
        ).apply {
            loadGate = CompletableDeferred()
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)

        val vm = JarvisViewModel(repo)
        runCurrent()
        advanceTimeBy(1_000)
        runCurrent()

        assertFalse(vm.ui.value.draft.formReady)
        assertTrue(storage.savedDrafts.isEmpty())

        storage.loadGate?.complete(Unit)
        advanceUntilIdle()

        val restored = vm.ui.value.draft
        assertTrue(restored.formReady)
        assertEquals(SourceMode.STALKER, restored.mode)
        assertEquals("http://portal.example/c/", restored.portal)
        assertEquals("00:1A:79:AA:BB:CC", restored.mac)

        vm.onPortalChange("http://portal2.example/c/")
        advanceUntilIdle()

        val saved = storage.savedDrafts.last()
        assertEquals(SourceMode.STALKER, saved.mode)
        assertEquals("http://portal2.example/c/", saved.portal)
        assertEquals("00:1A:79:AA:BB:CC", saved.mac)
    }

    @Test
    fun keepsPreHydrationEditsAndMergesStoredDraft() = runTest {
        val storedDraft = FormDraft(
            mode = SourceMode.STALKER,
            portal = "http://portal.example/c/",
            mac = "00:1A:79:AA:BB:CC",
        )
        val storage = FakeStorage(
            PersistedData(
                source = null,
                channels = emptyList(),
                favorites = emptySet(),
                draft = storedDraft,
            ),
        ).apply {
            loadGate = CompletableDeferred()
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)

        val vm = JarvisViewModel(repo)
        runCurrent()
        assertFalse(vm.ui.value.draft.formReady)

        vm.onPortalChange("http://typed.example/c/")
        vm.onListNameChange("Typed List")
        storage.loadGate?.complete(Unit)
        advanceUntilIdle()

        val draft = vm.ui.value.draft
        assertTrue(draft.formReady)
        assertEquals(SourceMode.STALKER, draft.mode)
        assertEquals("http://typed.example/c/", draft.portal)
        assertEquals("00:1A:79:AA:BB:CC", draft.mac)
        assertEquals("Typed List", draft.listName)
        val saved = storage.savedDrafts.last()
        assertEquals("http://typed.example/c/", saved.portal)
        assertEquals("00:1A:79:AA:BB:CC", saved.mac)
        assertEquals("Typed List", saved.listName)
    }

    @Test
    fun debouncesAndPersistsDraftEdits() = runTest {
        val storage = FakeStorage()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        vm.onMacChange("00:1A:79:AA:BB:CC")
        assertEquals("00:1A:79:AA:BB:CC", vm.ui.value.draft.mac)

        advanceTimeBy(299)
        runCurrent()
        assertTrue(storage.savedDrafts.isEmpty())

        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, storage.savedDrafts.size)
        assertEquals("00:1A:79:AA:BB:CC", storage.savedDrafts.single().mac)
    }

    @Test
    fun failedStalkerSubmitStillSavesDraft() = runTest {
        val portal = "http://portal.example/c/"
        val mac = "00:1A:79:AA:BB:CC"
        val storedDraft = FormDraft(
            mode = SourceMode.STALKER,
            portal = portal,
            mac = mac,
        )
        val storage = FakeStorage(
            PersistedData(
                source = null,
                channels = emptyList(),
                favorites = emptySet(),
                draft = storedDraft,
            ),
        )
        val stalker = FakeStalker(events = storage.events).apply {
            error = IllegalStateException("HTTP 503")
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        vm.submit()
        advanceUntilIdle()

        assertTrue(storage.savedDrafts.isNotEmpty())
        assertEquals(storedDraft, storage.savedDrafts.last())
        val saveEvent = storage.events.indexOf("saveDraft")
        val loadEvent = storage.events.indexOf("stalker.load")
        assertTrue(saveEvent >= 0)
        assertTrue(loadEvent >= 0)
        assertTrue(saveEvent < loadEvent)
        assertTrue(vm.ui.value.source.error.orEmpty().contains("HTTP 503"))
        assertTrue(vm.ui.value.draft.toast.orEmpty().contains("HTTP 503"))
        val draft = vm.ui.value.draft
        assertEquals(SourceMode.STALKER, draft.mode)
        assertEquals(portal, draft.portal)
        assertEquals(mac, draft.mac)
        assertNull(vm.ui.value.source.source)
    }

    @Test
    fun successfulSubmitUpdatesSourceAndToast() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply {
            content = """
                #EXTINF:-1 tvg-id="one",One
                http://example.com/one
                #EXTINF:-1 tvg-id="two",Two
                http://example.com/two
            """.trimIndent()
        }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        vm.onM3uUrlChange("http://example.com/list.m3u")
        vm.submit()
        advanceUntilIdle()

        val ui = vm.ui.value
        assertEquals("Playlist loaded", ui.draft.toast)
        val source = ui.source.source as SourceConfig.M3uUrl
        assertEquals("http://example.com/list.m3u", source.url)
        assertEquals(2, ui.source.channels.size)
        assertNull(ui.source.error)
        assertFalse(ui.source.loading)
        assertEquals("http://example.com/list.m3u", storage.savedDrafts.last().m3uUrl)
    }

    @Test
    fun persistsListNameDraftAndRestoresIt() = runTest {
        val storedDraft = FormDraft(mode = SourceMode.M3U_URL, listName = "Netflix")
        val storage = FakeStorage(
            PersistedData(null, emptyList(), emptySet(), storedDraft),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        assertEquals("Netflix", vm.ui.value.draft.listName)

        vm.onListNameChange("Digi")
        advanceTimeBy(301)
        runCurrent()

        assertEquals("Digi", storage.savedDrafts.last().listName)
    }

    @Test
    fun stalkerSerialIsPrefilledPersistedAndSubmitted() = runTest {
        val portal = "http://portal.example/c/"
        val mac = "00:1A:79:AA:BB:CC"
        val storedDraft = FormDraft(
            mode = SourceMode.STALKER,
            portal = portal,
            mac = mac,
            serial = "7ad8a00bf1039",
        )
        val storage = FakeStorage(
            PersistedData(null, emptyList(), emptySet(), storedDraft),
        )
        val stalker = FakeStalker().apply {
            result = StalkerLoadResult(
                portal = portal,
                mac = mac,
                channels = listOf(
                    Channel(
                        id = "stalker-live-1",
                        name = "One",
                        kind = ChannelKind.LIVE,
                        cmd = "create_link x",
                        stalker = true,
                    ),
                ),
                warnings = emptyList(),
            )
        }
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), stalker, scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        assertEquals("7ad8a00bf1039", vm.ui.value.draft.serial)

        vm.onSerialChange("bad serial!")
        vm.submit()
        advanceUntilIdle()
        assertTrue(vm.ui.value.draft.toast.orEmpty().contains("Număr de serie invalid"))
        assertTrue(stalker.loadCalls.isEmpty())

        vm.onSerialChange("7ad8a00bf1039")
        advanceTimeBy(301)
        runCurrent()
        assertEquals("7ad8a00bf1039", storage.savedDrafts.last().serial)
        vm.submit()
        advanceUntilIdle()

        val source = vm.ui.value.source.source as SourceConfig.Stalker
        assertEquals("7AD8A00BF1039", source.serial)
        assertEquals(listOf<String?>("7AD8A00BF1039"), stalker.loadSerials)
    }

    @Test
    fun moveSavedListDelegatesToRepository() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = "#EXTINF:-1,One\nhttp://example.com/one" }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        vm.onM3uUrlChange("http://example.com/a.m3u")
        vm.onListNameChange("A")
        vm.submit()
        advanceUntilIdle()
        vm.onM3uUrlChange("http://example.com/b.m3u")
        vm.onListNameChange("B")
        vm.submit()
        advanceUntilIdle()
        val second = vm.ui.value.source.savedLists.first { it.name == "B" }

        vm.moveSavedList(second.id, -1)
        advanceUntilIdle()

        assertEquals(
            listOf("B", "A"),
            vm.ui.value.source.savedLists.map { it.name },
        )
        assertEquals(listOf("B", "A"), storage.data.savedLists.map { it.name })
    }

    @Test
    fun successfulSubmitSavesNamedListAndSyncsAutoName() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply {
            content = "#EXTINF:-1,One\nhttp://example.com/one"
        }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        vm.onM3uUrlChange("http://example.com/list.m3u")
        vm.onListNameChange("Netflix")
        vm.submit()
        advanceUntilIdle()

        assertEquals("Playlist loaded", vm.ui.value.draft.toast)
        assertEquals("Netflix", vm.ui.value.source.savedLists.single().name)
        assertEquals("Netflix", vm.ui.value.draft.listName)

        vm.onM3uUrlChange("http://example.com/list2.m3u")
        vm.onListNameChange("")
        vm.submit()
        advanceUntilIdle()

        assertEquals(
            listOf("Netflix", "Listă 1"),
            vm.ui.value.source.savedLists.map { it.name },
        )
        assertEquals("Listă 1", vm.ui.value.draft.listName)
    }

    @Test
    fun savedListActionsDelegateAndShowToasts() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply {
            content = "#EXTINF:-1,One\nhttp://example.com/one"
        }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        vm.onM3uUrlChange("http://example.com/list.m3u")
        vm.onListNameChange("A")
        vm.submit()
        advanceUntilIdle()
        val listA = vm.ui.value.source.savedLists.single()

        vm.onM3uUrlChange("http://example.com/list2.m3u")
        vm.onListNameChange("B")
        vm.submit()
        advanceUntilIdle()
        assertEquals("B", vm.ui.value.draft.listName)

        vm.activateSavedList(listA.id)
        advanceUntilIdle()
        assertEquals("A", vm.ui.value.draft.listName)
        assertEquals(listA.source, vm.ui.value.source.source)
        assertEquals("Listă activată: A", vm.ui.value.draft.toast)

        vm.onListNameChange("A2")
        vm.saveCurrentList()
        advanceUntilIdle()
        assertEquals("Listă salvată", vm.ui.value.draft.toast)
        assertEquals("A2", vm.ui.value.draft.listName)
        assertTrue(vm.ui.value.source.savedLists.any { it.name == "A2" })

        vm.deleteSavedList(listA.id)
        advanceUntilIdle()
        assertEquals("Listă ștearsă", vm.ui.value.draft.toast)
        assertTrue(vm.ui.value.source.savedLists.none { it.id == listA.id })
    }

    @Test
    fun playChannelRecordsHistoryAndClearHistoryEmptiesIt() = runTest {
        val storage = FakeStorage()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()
        val channel = Channel(
            id = "hist-1",
            name = "History One",
            url = "https://example.test/hist-1.m3u8",
            group = "News",
            kind = ChannelKind.LIVE,
        )

        vm.playChannel(channel)
        advanceUntilIdle()

        assertEquals(channel, vm.ui.value.activeChannel)
        assertEquals(listOf("hist-1"), vm.ui.value.source.history.map { it.channelId })
        assertEquals("History One", vm.ui.value.source.history.first().name)
        assertEquals(listOf("hist-1"), storage.data.history.map { it.channelId })

        vm.clearHistory()
        advanceUntilIdle()

        assertTrue(vm.ui.value.source.history.isEmpty())
        assertTrue(storage.data.history.isEmpty())
    }

    @Test
    fun playbackPositionDelegatesToRepository() = runTest {
        val storage = FakeStorage()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        vm.savePlaybackPosition("vod-1", 60_000L)
        advanceUntilIdle()
        assertEquals(60_000L, vm.playbackPosition("vod-1"))

        vm.clearPlaybackPosition("vod-1")
        advanceUntilIdle()
        assertEquals(0L, vm.playbackPosition("vod-1"))
    }

    @Test
    fun loadEpisodesAndResolveHistoryEpisodeDelegateToRepository() = runTest {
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
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        val episodes = vm.loadEpisodes(parent).getOrThrow()
        assertEquals(listOf(1, 2), episodes.map { it.episodeNumber })
        assertEquals(episodes, vm.ui.value.activeSeriesEpisodes)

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
        val resolved = vm.resolveHistoryEpisode(entry)
        assertEquals("stalker-series-6461:6461-s1-e2", resolved?.id)
        assertEquals("cmd-season-1", resolved?.cmd)
        assertEquals(
            listOf(1, 2),
            vm.ui.value.activeSeriesEpisodes.map { it.episodeNumber },
        )
    }
}
