package com.jarvis.iptv.ui

import com.jarvis.iptv.data.backup.BackupCodec
import com.jarvis.iptv.data.backup.BackupPayload
import com.jarvis.iptv.data.epg.EpgProgram
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelRef
import com.jarvis.iptv.data.model.CustomCategory
import com.jarvis.iptv.data.model.PlaybackTarget
import com.jarvis.iptv.data.settings.AppSettings
import com.jarvis.iptv.data.settings.DisplayMode
import com.jarvis.iptv.data.settings.EpgReminder
import com.jarvis.iptv.data.settings.GroupSelection
import com.jarvis.iptv.data.settings.InMemoryAppSettingsStore
import com.jarvis.iptv.data.settings.UserAgentConfig
import com.jarvis.iptv.data.settings.UserAgentPreset
import com.jarvis.iptv.data.subtitles.SubtitleCache
import com.jarvis.iptv.data.model.FormDraft
import com.jarvis.iptv.data.model.PlaybackPositionEntry
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.data.model.SavedList
import com.jarvis.iptv.data.model.SavedListEdit
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.model.SourceMode
import com.jarvis.iptv.data.model.WatchHistoryEntry
import com.jarvis.iptv.data.remote.M3uRemote
import com.jarvis.iptv.data.remote.PhoneListPayload
import com.jarvis.iptv.data.remote.StalkerLoadResult
import com.jarvis.iptv.data.remote.StalkerRemote
import com.jarvis.iptv.data.remote.StalkerSeason
import com.jarvis.iptv.data.remote.XtreamEpisode
import com.jarvis.iptv.data.remote.XtreamLoadResult
import com.jarvis.iptv.data.remote.XtreamRemote
import com.jarvis.iptv.data.repository.SourceRepository
import com.jarvis.iptv.ui.player.MultiScreenPane
import com.jarvis.iptv.data.storage.PersistedData
import com.jarvis.iptv.data.storage.SourceStorage
import com.jarvis.iptv.data.storage.StoredChannels
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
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
import java.nio.file.Files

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
        val savedActiveStates = mutableListOf<Pair<Set<String>, String?>>()
        val savedFavoritesByList = mutableListOf<Map<String, Set<String>>>()
        val savedHiddenGroupsByList = mutableListOf<Map<String, ProviderGroups>>()
        val savedHiddenChannelsByList = mutableListOf<Map<String, Set<String>>>()
        val savedCategories = mutableListOf<List<CustomCategory>>()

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

        override suspend fun saveActiveState(activeListIds: Set<String>, currentListId: String?) {
            savedActiveStates += activeListIds to currentListId
            data = data.copy(activeListIds = activeListIds, currentListId = currentListId)
        }

        override suspend fun saveFavoritesByList(favorites: Map<String, Set<String>>) {
            savedFavoritesByList += favorites
            data = data.copy(favoritesByList = favorites)
        }

        override suspend fun saveFavoriteChannelsByList(channels: Map<String, List<Channel>>) {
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
        var seasons: List<StalkerSeason> = emptyList()
        var searchResults: List<Channel> = emptyList()
        var searchError: Throwable? = null
        val searchCalls = mutableListOf<Triple<String, ChannelKind?, String>>()

        override suspend fun load(
            portalRaw: String,
            macRaw: String,
            onProgress: (String, String?) -> Unit,
        ): StalkerLoadResult {
            events?.add("stalker.load")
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
        ): String = ""

        override suspend fun loadSeasons(
            portalRaw: String,
            macRaw: String,
            seriesId: String,
        ): List<StalkerSeason> = seasons

        override suspend fun search(
            portalRaw: String,
            macRaw: String,
            kind: ChannelKind?,
            query: String,
        ): List<Channel> {
            searchCalls += Triple(portalRaw, kind, query)
            searchError?.let { throw it }
            return searchResults
        }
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
    fun startsBlankDraftWhenNoStoredDraft() = runTest {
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
        assertEquals("", draft.m3uUrl)
        assertEquals("", draft.m3uMac)
        assertEquals("", draft.listName)
        assertTrue(storage.savedDrafts.isEmpty())
    }

    @Test
    fun startNewListClearsPreviousDraft() = runTest {
        val storedDraft = FormDraft(
            mode = SourceMode.STALKER,
            portal = "http://portal.example/c/",
            mac = "00:1A:79:AA:BB:CC",
            listName = "My provider",
        )
        val storage = FakeStorage(
            PersistedData(
                source = null,
                channels = emptyList(),
                favorites = emptySet(),
                draft = storedDraft,
            ),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()
        assertEquals(SourceMode.STALKER, vm.ui.value.draft.mode)
        assertEquals("00:1A:79:AA:BB:CC", vm.ui.value.draft.mac)

        vm.startNewList()
        advanceUntilIdle()

        val draft = vm.ui.value.draft
        assertTrue(draft.formReady)
        assertEquals(SourceMode.M3U_URL, draft.mode)
        assertEquals("", draft.m3uUrl)
        assertEquals("", draft.m3uMac)
        assertEquals("", draft.epgUrl)
        assertEquals("", draft.host)
        assertEquals("", draft.username)
        assertEquals("", draft.password)
        assertEquals("", draft.portal)
        assertEquals("", draft.mac)
        assertEquals("", draft.listName)
        val saved = storage.savedDrafts.last()
        assertEquals(FormDraft(), saved)
    }

    @Test
    fun activatingProviderDoesNotPrefillAddForm() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = "#EXTINF:-1,One\nhttp://example.com/one" }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        vm.onM3uUrlChange("http://example.com/a.m3u")
        vm.onListNameChange("A")
        vm.submit()
        advanceUntilIdle()
        val idA = vm.ui.value.source.savedLists.single().id
        vm.onM3uUrlChange("http://example.com/b.m3u")
        vm.onListNameChange("B")
        vm.submit()
        advanceUntilIdle()

        vm.startNewList()
        advanceUntilIdle()
        vm.activateSavedList(idA)
        advanceUntilIdle()

        val draft = vm.ui.value.draft
        assertEquals("", draft.m3uUrl)
        assertEquals("", draft.listName)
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
    fun manualEpgUrlIsPersistedInDraftAndSourceOnSubmit() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply {
            content = "#EXTINF:-1 tvg-id=\"one\",One\nhttp://example.com/one"
        }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        vm.onM3uUrlChange("http://example.com/list.m3u")
        vm.onEpgUrlChange("https://epg.test/manual.xml")
        vm.submit()
        advanceUntilIdle()

        val source = vm.ui.value.source.source as SourceConfig.M3uUrl
        assertEquals("https://epg.test/manual.xml", source.epgUrl)
        assertEquals("https://epg.test/manual.xml", storage.savedDrafts.last().epgUrl)
        assertEquals("https://epg.test/manual.xml", vm.ui.value.draft.epgUrl)
    }

    @Test
    fun receiveListFromPhoneLoadsLinkAndShowsToast() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = "#EXTINF:-1,One\nhttp://example.com/one" }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        vm.receiveListFromPhone(
            PhoneListPayload(name = "Telefon", link = " http://example.com/phone.m3u "),
        )
        advanceUntilIdle()

        val ui = vm.ui.value
        assertEquals("Listă primită de pe telefon", ui.draft.toast)
        assertEquals(SourceMode.M3U_URL, ui.draft.mode)
        assertEquals("http://example.com/phone.m3u", ui.draft.m3uUrl)
        assertEquals("Telefon", ui.draft.listName)
        val source = ui.source.source as SourceConfig.M3uUrl
        assertEquals("http://example.com/phone.m3u", source.url)
        assertEquals("http://example.com/phone.m3u" to null, m3u.calls.last())
        assertEquals("Telefon", storage.savedDrafts.last().listName)
    }

    @Test
    fun receiveListFromPhonePassesMacToStalkerPortal() = runTest {
        val storage = FakeStorage()
        val stalker = FakeStalker().apply {
            result = StalkerLoadResult(
                portal = "http://portal.example/c/",
                mac = "00:1A:79:AA:BB:CC",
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

        vm.receiveListFromPhone(
            PhoneListPayload(
                name = "Portal",
                link = "http://portal.example/c/",
                mac = "00:1a:79:aa:bb:cc",
            ),
        )
        advanceUntilIdle()

        val ui = vm.ui.value
        assertEquals("00:1A:79:AA:BB:CC", stalker.loadCalls.last().second)
        val source = ui.source.source as SourceConfig.Stalker
        assertEquals("00:1A:79:AA:BB:CC", source.mac)
        assertEquals("00:1A:79:AA:BB:CC", ui.draft.m3uMac)
    }

    @Test
    fun receiveListFromPhonePassesMacToM3uFetch() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = "#EXTINF:-1,One\nhttp://example.com/one" }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        vm.receiveListFromPhone(
            PhoneListPayload(
                name = "M3U",
                link = "http://example.com/phone.m3u",
                mac = "00-1a-79-aa-bb-cc",
            ),
        )
        advanceUntilIdle()

        val ui = vm.ui.value
        assertEquals("http://example.com/phone.m3u" to "00:1A:79:AA:BB:CC", m3u.calls.last())
        assertEquals("00:1A:79:AA:BB:CC", ui.draft.m3uMac)
    }

    @Test
    fun receiveListFromPhoneLoadsXtreamCredentials() = runTest {
        val storage = FakeStorage()
        val xtream = FakeXtream()
        val repo = SourceRepository(storage, FakeM3u(), xtream, FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        vm.receiveListFromPhone(
            PhoneListPayload(
                name = "Phone Xtream",
                xtreamHost = "http://xtream.example:8080",
                xtreamUser = "user1",
                xtreamPassword = "pass1",
            ),
        )
        advanceUntilIdle()

        val ui = vm.ui.value
        assertEquals("Listă primită de pe telefon", ui.draft.toast)
        assertEquals(SourceMode.XTREAM, ui.draft.mode)
        assertEquals("http://xtream.example:8080", ui.draft.host)
        assertEquals("user1", ui.draft.username)
        assertEquals("pass1", ui.draft.password)
        assertEquals(
            Triple("http://xtream.example:8080", "user1", "pass1"),
            xtream.calls.last(),
        )
        val source = ui.source.source as SourceConfig.Xtream
        assertEquals("http://xtream.example:8080", source.host)
    }

    @Test
    fun receiveListFromPhoneRejectsInvalidPayload() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u()
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        vm.receiveListFromPhone(PhoneListPayload(link = "ftp://example.com/list.m3u"))
        advanceUntilIdle()

        assertEquals("Telefonul nu a trimis o listă validă.", vm.ui.value.draft.toast)
        assertNull(vm.ui.value.source.source)
        assertTrue(m3u.calls.isEmpty())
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
        assertEquals("B", vm.ui.value.draft.listName)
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

    // Task 7 tests

    @Test
    fun startupMigratesLegacySettingsToCurrentProvider() = runTest {
        val source = SourceConfig.M3uUrl(
            url = "http://example.com/list.m3u",
            mac = null,
            sourceId = "src-1",
        )
        val channel = Channel(
            id = "ch1",
            name = "One",
            url = "http://example.com/one",
            group = "News",
            kind = ChannelKind.LIVE,
        )
        val storage = FakeStorage(
            PersistedData(
                source = source,
                channels = listOf(channel),
                favorites = setOf("ch1"),
                draft = null,
            ),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        val store = InMemoryAppSettingsStore(
            AppSettings(
                liveGroup = "News",
                lastPlaylistRefreshAtMs = 111L,
                lastEpgRefreshAtMs = 222L,
                reminders = listOf(EpgReminder("ch1|5000", "ch1", "One", "Film", 5000L)),
            ),
        )
        val vm = JarvisViewModel(repo, settingsStore = store)
        advanceUntilIdle()

        val currentId = repo.state.value.currentListId
        val sourceId = repo.state.value.source?.sourceId
        val migrated = store.load()
        assertEquals("News", migrated.groupSelections[currentId!!]!!.live)
        assertEquals(111L, migrated.lastPlaylistRefreshByList[currentId])
        assertEquals(222L, migrated.lastEpgRefreshBySource[sourceId!!])
        val rem = migrated.reminders.single()
        assertEquals(currentId, rem.listId)
        assertEquals(EpgReminder.idFor(currentId, "ch1", 5000L), rem.id)

        val vm2 = JarvisViewModel(repo, settingsStore = store)
        advanceUntilIdle()
        assertEquals(1, store.load().reminders.size)
    }

    @Test
    fun toggleReminderUsesCurrentProviderId() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = "#EXTINF:-1,One\nhttp://example.com/one" }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        // create two providers
        vm.onM3uUrlChange("http://example.com/a.m3u")
        vm.onListNameChange("A")
        vm.submit()
        advanceUntilIdle()
        vm.onM3uUrlChange("http://example.com/b.m3u")
        vm.onListNameChange("B")
        vm.submit()
        advanceUntilIdle()
        val listB = vm.ui.value.source.savedLists.first { it.name == "B" }
        vm.activateSavedList(listB.id)
        advanceUntilIdle()

        val channel = Channel(
            id = "ch-rem",
            name = "Reminder Channel",
            url = "http://example.com/ch",
            group = "News",
            kind = ChannelKind.LIVE,
        )
        val futureProgram = com.jarvis.iptv.data.epg.EpgProgram(
            title = "Show",
            startMs = System.currentTimeMillis() + 60_000L,
            endMs = System.currentTimeMillis() + 120_000L,
        )
        val bId = vm.ui.value.source.currentListId!!
        vm.toggleReminder(channel, futureProgram)
        advanceUntilIdle()
        val stored = vm.ui.value.settings.reminders.single()
        assertEquals(bId, stored.listId)
        assertEquals(EpgReminder.idFor(bId, channel.id, futureProgram.startMs), stored.id)

        vm.toggleReminder(channel, futureProgram)
        advanceUntilIdle()
        assertTrue(vm.ui.value.settings.reminders.isEmpty())
    }

    @Test
    fun renameAndRefreshSavedListUpdateDraftAndTimestamp() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = "#EXTINF:-1,One\nhttp://example.com/one" }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        vm.onM3uUrlChange("http://example.com/list.m3u")
        vm.onListNameChange("A")
        vm.submit()
        advanceUntilIdle()

        val id = vm.ui.value.source.savedLists.single().id
        val renamed = vm.renameSavedList(id, "Renamed")
        advanceUntilIdle()
        assertTrue(renamed.isSuccess)
        assertEquals("Renamed", vm.ui.value.draft.listName)
        assertEquals("Nume actualizat", vm.ui.value.draft.toast)

        val dup = vm.renameSavedList(id, "")
        advanceUntilIdle()
        assertTrue(dup.isFailure)

        // refresh non-current? make a second list
        vm.onM3uUrlChange("http://example.com/list2.m3u")
        vm.onListNameChange("B")
        vm.submit()
        advanceUntilIdle()
        val idB = vm.ui.value.source.savedLists.first { it.name == "B" }.id
        // ensure current is B; refresh A (non-current)
        val res = vm.refreshSavedList(id)
        advanceUntilIdle()
        assertTrue(res.isSuccess)
        assertTrue(vm.ui.value.settings.lastPlaylistRefreshByList[id]!! > 0L)
        assertEquals("Listă actualizată", vm.ui.value.draft.toast)
    }

    @Test
    fun updateSavedListChangesStalkerMacAndDraft() = runTest {
        val storage = FakeStorage()
        val stalker = FakeStalker().apply {
            result = StalkerLoadResult(
                portal = "http://portal.example/c/",
                mac = "00:1A:79:AA:BB:CC",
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
        vm.onModeChange(SourceMode.STALKER)
        vm.onPortalChange("http://portal.example/c/")
        vm.onMacChange("00:1A:79:AA:BB:CC")
        vm.onListNameChange("A")
        vm.submit()
        advanceUntilIdle()
        val id = vm.ui.value.source.savedLists.single().id
        val updated = vm.updateSavedList(id, "Renamed", "11-22-33-44-55-66")
        advanceUntilIdle()
        assertTrue(updated.isSuccess)
        val saved = vm.ui.value.source.savedLists.single()
        assertEquals("Renamed", saved.name)
        assertEquals("11:22:33:44:55:66", (saved.source as SourceConfig.Stalker).mac)
        assertEquals("Renamed", vm.ui.value.draft.listName)
        assertEquals("11:22:33:44:55:66", vm.ui.value.draft.mac)
        assertEquals("Listă actualizată", vm.ui.value.draft.toast)
        val invalid = vm.updateSavedList(id, "Renamed", "bad")
        advanceUntilIdle()
        assertTrue(invalid.isFailure)
    }
    @Test
    fun updateSavedListEditSyncsStalkerPortalMacAndDraft() = runTest {
        val storage = FakeStorage()
        val stalker = FakeStalker().apply {
            result = StalkerLoadResult(
                portal = "http://portal.example/c/",
                mac = "00:1A:79:AA:BB:CC",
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
        vm.onModeChange(SourceMode.STALKER)
        vm.onPortalChange("http://portal.example/c/")
        vm.onMacChange("00:1A:79:AA:BB:CC")
        vm.onListNameChange("A")
        vm.submit()
        advanceUntilIdle()
        val id = vm.ui.value.source.savedLists.single().id
        val updated = vm.updateSavedList(
            id,
            SavedListEdit(
                name = "Renamed",
                portal = "http://new.example:8080/c/",
                mac = "11-22-33-44-55-66",
            ),
        )
        advanceUntilIdle()
        assertTrue(updated.isSuccess)
        val savedSource = vm.ui.value.source.savedLists.single().source as SourceConfig.Stalker
        assertEquals("http://new.example:8080", savedSource.portal)
        assertEquals("11:22:33:44:55:66", savedSource.mac)
        val draft = vm.ui.value.draft
        assertEquals("Renamed", draft.listName)
        assertEquals("http://new.example:8080", draft.portal)
        assertEquals("11:22:33:44:55:66", draft.mac)
    }

    @Test
    fun updateSavedListEditSyncsM3uFieldsToDraft() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = "#EXTINF:-1,One\nhttp://example.com/one" }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()
        vm.onM3uUrlChange("http://old.example/a.m3u")
        vm.onListNameChange("A")
        vm.submit()
        advanceUntilIdle()
        val id = vm.ui.value.source.savedLists.single().id
        val updated = vm.updateSavedList(
            id,
            SavedListEdit(
                name = "B",
                url = "http://new.example/b.m3u",
                mac = "11-22-33-44-55-66",
                epgUrl = "http://epg.example/e.xml",
            ),
        )
        advanceUntilIdle()
        assertTrue(updated.isSuccess)
        val draft = vm.ui.value.draft
        assertEquals("B", draft.listName)
        assertEquals("http://new.example/b.m3u", draft.m3uUrl)
        assertEquals("11:22:33:44:55:66", draft.m3uMac)
        assertEquals("http://epg.example/e.xml", draft.epgUrl)
    }

    @Test
    fun updateSavedListEditSyncsXtreamFieldsToDraft() = runTest {
        val storage = FakeStorage()
        val xtream = FakeXtream().apply {
            result = XtreamLoadResult(
                channels = listOf(Channel(id = "x1", name = "One", kind = ChannelKind.LIVE, url = "http://x/1")),
                warnings = emptyList(),
            )
        }
        val repo = SourceRepository(storage, FakeM3u(), xtream, FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()
        vm.onModeChange(SourceMode.XTREAM)
        vm.onHostChange("http://old.example:8080")
        vm.onUsernameChange("u1")
        vm.onPasswordChange("p1")
        vm.onListNameChange("XT A")
        vm.submit()
        advanceUntilIdle()
        val id = vm.ui.value.source.savedLists.single().id
        val updated = vm.updateSavedList(
            id,
            SavedListEdit(
                name = "XT B",
                host = "http://new.example:9090",
                username = "u2",
                password = "p2",
            ),
        )
        advanceUntilIdle()
        assertTrue(updated.isSuccess)
        val draft = vm.ui.value.draft
        assertEquals("XT B", draft.listName)
        assertEquals("http://new.example:9090", draft.host)
        assertEquals("u2", draft.username)
        assertEquals("p2", draft.password)
    }

    @Test
    fun remoteSearchUpdatesStateAndHandlesErrorsAndLiveSkip() = runTest {
        val storage = FakeStorage()
        val stalker = FakeStalker().apply {
            result = StalkerLoadResult(
                portal = "http://portal.example/c/",
                mac = "00:1A:79:AA:BB:CC",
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
        vm.onModeChange(SourceMode.STALKER)
        vm.onPortalChange("http://portal.example/c/")
        vm.onMacChange("00:1A:79:AA:BB:CC")
        vm.onListNameChange("Portal")
        vm.submit()
        advanceUntilIdle()

        val hit = Channel(
            id = "stalker-series-4836:4836",
            name = "Krapopolis",
            group = "Shows",
            kind = ChannelKind.SERIES,
            seriesId = "4836:4836",
            stalker = true,
        )
        stalker.searchResults = listOf(hit)
        vm.searchRemote("  Krapopolis  ", ChannelKind.SERIES)
        advanceUntilIdle()

        val state = vm.ui.value.remoteSearch
        assertEquals("Krapopolis", state.query)
        assertEquals(ChannelKind.SERIES, state.kind)
        assertFalse(state.loading)
        assertNull(state.error)
        assertEquals(1, state.results.size)
        assertEquals("Portal", state.results.single().providerName)
        assertEquals(hit, state.results.single().channel)
        assertEquals(ChannelKind.SERIES, stalker.searchCalls.last().second)
        assertEquals("Krapopolis", stalker.searchCalls.last().third)

        val callsBeforeLive = stalker.searchCalls.size
        vm.searchRemote("One", ChannelKind.LIVE)
        advanceUntilIdle()
        assertEquals(callsBeforeLive, stalker.searchCalls.size)

        vm.clearRemoteSearch()
        advanceUntilIdle()
        assertTrue(vm.ui.value.remoteSearch.results.isEmpty())
        assertEquals("", vm.ui.value.remoteSearch.query)
        assertFalse(vm.ui.value.remoteSearch.loading)

        stalker.searchError = IllegalStateException("boom")
        vm.searchRemote("Matrix", ChannelKind.VOD)
        advanceUntilIdle()
        val failed = vm.ui.value.remoteSearch
        assertEquals("Matrix", failed.query)
        assertFalse(failed.loading)
        assertEquals("boom", failed.error)
        assertTrue(failed.results.isEmpty())
    }

    @Test
    fun deactivateSwitchesOrShowsLastActiveError() = runTest {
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

        val listB = vm.ui.value.source.savedLists.first { it.name == "B" }
        vm.activateSavedList(listB.id)
        advanceUntilIdle()

        vm.deactivateSavedList(listB.id)
        advanceUntilIdle()
        assertEquals("A", vm.ui.value.source.savedLists.first { it.id == vm.ui.value.source.currentListId }.name)
        assertEquals("B", vm.ui.value.draft.listName)
        assertEquals("Provider dezactivat", vm.ui.value.draft.toast)

        val currentA = vm.ui.value.source.currentListId!!
        vm.deactivateSavedList(currentA)
        advanceUntilIdle()
        assertEquals(currentA, vm.ui.value.source.currentListId)
        assertEquals("Trebuie să rămână cel puțin un provider activ.", vm.ui.value.draft.toast)
    }

    @Test
    fun deleteSavedListCleansSettingsAndSwitchesDraft() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = "#EXTINF:-1,One\nhttp://example.com/one" }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        val store = InMemoryAppSettingsStore()
        val vm = JarvisViewModel(repo, settingsStore = store)
        advanceUntilIdle()

        vm.onM3uUrlChange("http://example.com/a.m3u")
        vm.onListNameChange("A")
        vm.submit()
        advanceUntilIdle()
        vm.onM3uUrlChange("http://example.com/b.m3u")
        vm.onListNameChange("B")
        vm.submit()
        advanceUntilIdle()

        val listA = vm.ui.value.source.savedLists.first { it.name == "A" }
        val listB = vm.ui.value.source.savedLists.first { it.name == "B" }
        vm.activateSavedList(listB.id)
        advanceUntilIdle()

        // set settings for both
        val srcA = listA.source.sourceId
        val srcB = listB.source.sourceId
        vm.updateSettings { s ->
            s.copy(
                groupSelections = mapOf(listA.id to GroupSelection(live = "GA"), listB.id to GroupSelection(live = "GB")),
                lastPlaylistRefreshByList = mapOf(listA.id to 10L, listB.id to 20L),
                lastEpgRefreshBySource = mapOf(srcA to 30L, srcB to 40L),
                reminders = listOf(
                    EpgReminder("rA", "c", "t", "g", 5000L, listId = listA.id),
                    EpgReminder("rB", "c", "t", "g", 6000L, listId = listB.id),
                ),
            )
        }
        advanceUntilIdle()

        vm.deleteSavedList(listA.id)
        advanceUntilIdle()

        val s = vm.ui.value.settings
        assertFalse(s.groupSelections.containsKey(listA.id))
        assertTrue(s.groupSelections.containsKey(listB.id))
        assertFalse(s.lastPlaylistRefreshByList.containsKey(listA.id))
        assertTrue(s.lastPlaylistRefreshByList.containsKey(listB.id))
        assertFalse(s.lastEpgRefreshBySource.containsKey(srcA))
        assertTrue(s.lastEpgRefreshBySource.containsKey(srcB))
        assertTrue(s.reminders.none { it.listId == listA.id })
        assertTrue(s.reminders.any { it.listId == listB.id })
    }

    @Test
    fun selectProviderAutoRefreshesStaleProviderWithoutRefillingDraft() = runTest {
        val storage = FakeStorage()
        val m3u = FakeM3u().apply { content = "#EXTINF:-1,One\nhttp://example.com/one\n#EXTINF:-1,Two\nhttp://example.com/two" }
        val repo = SourceRepository(storage, m3u, FakeXtream(), FakeStalker(), scope = this)
        val store = InMemoryAppSettingsStore(AppSettings(autoRefreshHours = 12))
        val vm = JarvisViewModel(repo, settingsStore = store)
        advanceUntilIdle()

        // create two providers
        vm.onM3uUrlChange("http://example.com/a.m3u")
        vm.onListNameChange("A")
        vm.submit()
        advanceUntilIdle()
        vm.onM3uUrlChange("http://example.com/b.m3u")
        vm.onListNameChange("B")
        vm.submit()
        advanceUntilIdle()

        val listA = vm.ui.value.source.savedLists.first { it.name == "A" }
        val listB = vm.ui.value.source.savedLists.first { it.name == "B" }
        // current B? submit last makes B current. ensure active both
        // Make B current
        vm.activateSavedList(listB.id)
        advanceUntilIdle()

        val callsBefore = m3u.calls.size
        // init already refreshed B; timestamp B > 0
        assertTrue(vm.ui.value.settings.lastPlaylistRefreshByList[listB.id]!! > 0L)

        // set A stale/absent
        vm.updateSettings { it.copy(lastPlaylistRefreshByList = it.lastPlaylistRefreshByList - listA.id) }
        advanceUntilIdle()

        vm.selectProvider(listA.id)
        advanceUntilIdle()
        assertEquals("B", vm.ui.value.draft.listName)
        assertEquals(listA.id, vm.ui.value.source.currentListId)
        assertTrue(vm.ui.value.settings.lastPlaylistRefreshByList[listA.id]!! > 0L)
        assertTrue(m3u.calls.size > callsBefore)

        // switch back to B with fresh timestamp does not fetch
        val callsBefore2 = m3u.calls.size
        vm.selectProvider(listB.id)
        advanceUntilIdle()
        // B timestamp fresh -> no fetch
        assertEquals(callsBefore2, m3u.calls.size)
    }

    private fun TestScope.categoryViewModelFixture(
        includeInactive: Boolean = false,
    ): Triple<JarvisViewModel, SourceRepository, Pair<Channel, Channel>> {
        val sourceA = SourceConfig.M3uUrl(url = "http://example.com/a.m3u", sourceId = "src-a")
        val sourceB = SourceConfig.M3uUrl(url = "http://example.com/b.m3u", sourceId = "src-b")
        val sourceC = SourceConfig.M3uUrl(url = "http://example.com/c.m3u", sourceId = "src-c")
        val listA = SavedList(id = "list-a", name = "Alpha", source = sourceA, channelCount = 1)
        val listB = SavedList(id = "list-b", name = "Beta", source = sourceB, channelCount = 1)
        val listC = SavedList(id = "list-c", name = "Gamma", source = sourceC, channelCount = 1)
        val chanA = Channel(id = "a-1", name = "A1", url = "http://x/a1", kind = ChannelKind.LIVE)
        val chanB = Channel(id = "b-1", name = "B1", url = "http://x/b1", kind = ChannelKind.LIVE)
        val lists = if (includeInactive) listOf(listA, listB, listC) else listOf(listA, listB)
        val storage = FakeStorage(
            PersistedData(
                source = sourceA,
                channels = listOf(chanA),
                favorites = emptySet(),
                draft = null,
                savedLists = lists,
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-a",
                customCategories = listOf(
                    CustomCategory(
                        id = "cat-1",
                        name = "Mix",
                        entries = listOf(ChannelRef(if (includeInactive) "list-c" else "list-b", if (includeInactive) "c-1" else "b-1")),
                        createdAt = 1L,
                        updatedAt = 1L,
                    ),
                ),
            ),
        )
        storage.listFiles["list-a"] = StoredChannels(listOf(chanA), ProviderGroups())
        storage.listFiles["list-b"] = StoredChannels(listOf(chanB), ProviderGroups())
        storage.listFiles["list-c"] = StoredChannels(
            listOf(Channel(id = "c-1", name = "C1", url = "http://x/c1", kind = ChannelKind.LIVE)),
            ProviderGroups(),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()
        return Triple(vm, repo, chanA to chanB)
    }

    @Test
    fun playCategoryEntrySwitchesProviderAndStartsChannel() = runTest {
        val (vm, repo, _) = categoryViewModelFixture()
        assertEquals("list-a", vm.ui.value.activeListId)
        val entry = vm.ui.value.resolvedCategories.single().entries.single()
        assertTrue(entry.available)
        assertEquals("B1", entry.channel?.name)
        assertEquals("Beta", entry.providerName)

        var started = false
        vm.playCategoryEntry(entry) { started = true }
        advanceUntilIdle()

        assertTrue(started)
        assertEquals("list-b", repo.state.value.currentListId)
        assertEquals("list-b", vm.ui.value.activeListId)
        assertEquals("b-1", vm.ui.value.activeChannel?.id)
        assertEquals(listOf("b-1"), repo.state.value.history.map { it.channelId })
        assertEquals(listOf("list-b"), repo.state.value.history.map { it.listId })
    }

    @Test
    fun playCategoryEntryRejectsInactiveProviderAndMissingChannel() = runTest {
        val (vm, repo, _) = categoryViewModelFixture(includeInactive = true)
        val entry = vm.ui.value.resolvedCategories.single().entries.single()
        assertFalse(entry.providerActive)
        assertFalse(entry.available)

        var started = false
        vm.playCategoryEntry(entry) { started = true }
        advanceUntilIdle()
        assertFalse(started)
        assertEquals("list-a", repo.state.value.currentListId)
        assertNull(vm.ui.value.activeChannel)
        assertTrue(vm.ui.value.draft.toast != null)

        var startedMissing = false
        vm.playCategoryEntry(entry.copy(channel = null)) { startedMissing = true }
        advanceUntilIdle()
        assertFalse(startedMissing)
        assertEquals("list-a", repo.state.value.currentListId)
    }

    @Test
    fun startMultiScreenUsesCachedSecondaryProviderWithoutSwitchingActiveList() = runTest {
        val (vm, repo, chans) = categoryViewModelFixture()
        val (chanA, chanB) = chans
        vm.playChannel(chanA)
        val secondaryCache = vm.ui.value.secondaryProviderChannels.single()
        assertEquals("list-b", secondaryCache.listId)
        assertEquals("Beta", secondaryCache.providerName)
        assertEquals(listOf("b-1"), secondaryCache.channels.map { it.id })

        val target = PlaybackTarget(secondaryCache.listId, chanB)
        vm.startMultiScreen(target)
        advanceUntilIdle()

        assertEquals("list-a", repo.state.value.currentListId)
        assertEquals("list-a", vm.ui.value.activeListId)
        assertEquals("a-1", vm.ui.value.activeChannel?.id)
        assertEquals("list-b", vm.ui.value.multiScreenTarget?.listId)
        assertEquals("b-1", vm.ui.value.multiScreenTarget?.channel?.id)
        assertEquals(listOf("list-a"), repo.state.value.history.map { it.listId })

        vm.stopMultiScreen()
        assertNull(vm.ui.value.multiScreenTarget)
    }

    @Test
    fun secondaryCacheSlotsAreManualAndControlSecondaryProviders() = runTest {
        val (vm, _, _) = categoryViewModelFixture(includeInactive = true)
        assertEquals(
            listOf("list-b", "list-c"),
            vm.ui.value.secondaryProviderChannels.map { it.listId },
        )

        vm.setSecondaryCacheSlot(1, "list-b")
        advanceUntilIdle()
        assertTrue(vm.ui.value.settings.secondaryCacheSelectionManual)
        assertEquals("", vm.ui.value.settings.secondaryCacheSlot1Id)
        assertEquals("list-b", vm.ui.value.settings.secondaryCacheSlot2Id)
        assertEquals(
            listOf("list-b"),
            vm.ui.value.secondaryProviderChannels.map { it.listId },
        )

        vm.setSecondaryCacheSlot(0, "list-c")
        advanceUntilIdle()
        assertEquals("list-c", vm.ui.value.settings.secondaryCacheSlot1Id)
        assertEquals("list-b", vm.ui.value.settings.secondaryCacheSlot2Id)
        assertEquals(
            listOf("list-c", "list-b"),
            vm.ui.value.secondaryProviderChannels.map { it.listId },
        )

        vm.resetSecondaryCacheSelection()
        advanceUntilIdle()
        assertFalse(vm.ui.value.settings.secondaryCacheSelectionManual)
        assertEquals("", vm.ui.value.settings.secondaryCacheSlot1Id)
        assertEquals("", vm.ui.value.settings.secondaryCacheSlot2Id)
        assertEquals(
            listOf("list-b", "list-c"),
            vm.ui.value.secondaryProviderChannels.map { it.listId },
        )
    }

    @Test
    fun stepMultiScreenChannelZapsActivePaneWithinItsProvider() = runTest {
        val sourceA = SourceConfig.M3uUrl(url = "http://example.com/a.m3u", sourceId = "src-a")
        val sourceB = SourceConfig.M3uUrl(url = "http://example.com/b.m3u", sourceId = "src-b")
        val listA = SavedList("list-a", "Alpha", sourceA, channelCount = 2)
        val listB = SavedList("list-b", "Beta", sourceB, channelCount = 2)
        val a1 = Channel(id = "a-1", name = "A1", url = "http://x/a1", kind = ChannelKind.LIVE)
        val a2 = Channel(id = "a-2", name = "A2", url = "http://x/a2", kind = ChannelKind.LIVE)
        val b1 = Channel(id = "b-1", name = "B1", url = "http://x/b1", kind = ChannelKind.LIVE)
        val b2 = Channel(id = "b-2", name = "B2", url = "http://x/b2", kind = ChannelKind.LIVE)
        val storage = FakeStorage(
            PersistedData(
                source = sourceA,
                channels = listOf(a1, a2),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(listA, listB),
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-a",
            ),
        )
        storage.listFiles["list-b"] = StoredChannels(listOf(b1, b2), ProviderGroups())
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        vm.playChannel(a1)
        vm.startMultiScreen(PlaybackTarget("list-b", b1))
        advanceUntilIdle()
        assertEquals("a-1", vm.ui.value.activeChannel?.id)
        assertEquals("b-1", vm.ui.value.multiScreenTarget?.channel?.id)

        vm.stepMultiScreenChannel(MultiScreenPane.PRIMARY, 1)
        assertEquals("a-2", vm.ui.value.activeChannel?.id)
        assertEquals("b-1", vm.ui.value.multiScreenTarget?.channel?.id)

        vm.stepMultiScreenChannel(MultiScreenPane.SECONDARY, 1)
        assertEquals("b-2", vm.ui.value.multiScreenTarget?.channel?.id)
        assertEquals("list-b", vm.ui.value.multiScreenTarget?.listId)
        assertEquals("list-a", repo.state.value.currentListId)
        advanceUntilIdle()
        assertTrue(repo.state.value.history.any { it.channelId == "a-2" && it.listId == "list-a" })
        assertTrue(storage.data.history.any { it.channelId == "b-2" && it.listId == "list-b" })
    }

    @Test
    fun selectPrimaryCacheListSwitchesActiveProvider() = runTest {
        val (vm, repo, _) = categoryViewModelFixture(includeInactive = true)
        vm.selectPrimaryCacheList("list-b")
        advanceUntilIdle()
        assertEquals("list-b", repo.state.value.currentListId)
        assertEquals("list-b", vm.ui.value.activeListId)
        assertEquals("Alpha", vm.ui.value.secondaryProviderChannels.first().providerName)
        assertEquals("list-a", vm.ui.value.secondaryProviderChannels.first().listId)
    }

    @Test
    fun playTargetAndWithProviderSwitchOnlyWhenNeeded() = runTest {
        val (vm, repo, chans) = categoryViewModelFixture()
        val (chanA, _) = chans
        var ready = 0

        vm.withProvider("list-a") { ready++ }
        assertEquals(1, ready)
        assertEquals("list-a", repo.state.value.currentListId)

        vm.withProvider("list-b") { ready++ }
        advanceUntilIdle()
        assertEquals(2, ready)
        assertEquals("list-b", repo.state.value.currentListId)

        vm.withProvider("list-b") { ready++ }
        assertEquals(3, ready)

        vm.playTarget(PlaybackTarget("list-a", chanA))
        advanceUntilIdle()
        assertEquals("list-a", repo.state.value.currentListId)
        assertEquals("list-a", vm.ui.value.activeListId)
        assertEquals("a-1", vm.ui.value.activeChannel?.id)
        assertEquals(listOf("list-a"), repo.state.value.history.map { it.listId })
    }

    @Test
    fun activeProviderChannelsExposeActiveListsAndFollowParentalSetting() = runTest {
        val sourceA = SourceConfig.M3uUrl(url = "http://example.com/a.m3u", sourceId = "src-a")
        val sourceB = SourceConfig.M3uUrl(url = "http://example.com/b.m3u", sourceId = "src-b")
        val listA = SavedList(id = "list-a", name = "Alpha", source = sourceA, channelCount = 2)
        val listB = SavedList(id = "list-b", name = "Beta", source = sourceB, channelCount = 3)
        val chanA = Channel(id = "a-1", name = "A1", url = "http://x/a1", kind = ChannelKind.LIVE)
        val chanAdult = Channel(
            id = "a-adult",
            name = "A Adult",
            url = "http://x/a2",
            group = "Adult",
            kind = ChannelKind.LIVE,
        )
        val chanB = Channel(id = "b-1", name = "B1", url = "http://x/b1", kind = ChannelKind.LIVE)
        val chanBAdult = Channel(
            id = "b-adult",
            name = "B Adult",
            url = "http://x/b2",
            group = "XXX",
            kind = ChannelKind.LIVE,
        )
        val chanBHidden = Channel(id = "b-hidden", name = "B Hidden", url = "http://x/bh", kind = ChannelKind.LIVE)
        val storage = FakeStorage(
            PersistedData(
                source = sourceA,
                channels = listOf(chanA, chanAdult),
                favorites = emptySet(),
                draft = null,
                savedLists = listOf(listA, listB),
                activeListIds = setOf("list-a", "list-b"),
                currentListId = "list-a",
                hiddenChannelsByList = mapOf("list-b" to setOf("b-hidden")),
            ),
        )
        storage.listFiles["list-b"] = StoredChannels(
            listOf(chanB, chanBAdult, chanBHidden),
            ProviderGroups(),
        )
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        val vm = JarvisViewModel(repo)
        advanceUntilIdle()

        var providers = vm.ui.value.activeProviderChannels
        assertEquals(listOf("list-a", "list-b"), providers.map { it.listId })
        assertEquals(listOf("Alpha", "Beta"), providers.map { it.providerName })
        assertEquals(listOf("a-1", "a-adult"), providers[0].channels.map { it.id })
        assertEquals(listOf("b-1", "b-adult", "b-hidden"), providers[1].channels.map { it.id })
        assertEquals(setOf("b-hidden"), providers[1].hiddenChannelIds)

        vm.updateSettings { it.copy(parentalLockEnabled = true) }
        advanceUntilIdle()
        providers = vm.ui.value.activeProviderChannels
        assertEquals(listOf("a-1"), providers[0].channels.map { it.id })
        assertEquals(listOf("b-1", "b-hidden"), providers[1].channels.map { it.id })
        assertTrue(vm.ui.value.source.channels.none { it.id == "a-adult" })

        vm.updateSettings { it.copy(parentalLockEnabled = false) }
        advanceUntilIdle()
        assertEquals(listOf("a-1", "a-adult"), vm.ui.value.activeProviderChannels[0].channels.map { it.id })
        assertEquals(listOf("b-1", "b-adult", "b-hidden"), vm.ui.value.activeProviderChannels[1].channels.map { it.id })
    }

    @Test
    fun playTargetRunsCallbackAfterSwitchingProvider() = runTest {
        val (vm, repo, chans) = categoryViewModelFixture()
        val (chanA, chanB) = chans
        var started = 0
        vm.playTarget(PlaybackTarget("list-a", chanA)) { started++ }
        assertEquals(1, started)
        assertEquals("a-1", vm.ui.value.activeChannel?.id)

        vm.playTarget(PlaybackTarget("list-b", chanB)) { started++ }
        assertEquals(1, started)
        advanceUntilIdle()
        assertEquals(2, started)
        assertEquals("list-b", repo.state.value.currentListId)
        assertEquals("list-b", vm.ui.value.activeListId)
        assertEquals("b-1", vm.ui.value.activeChannel?.id)
        assertEquals(listOf("b-1"), repo.state.value.history.map { it.channelId })
        assertEquals(listOf("list-b"), repo.state.value.history.map { it.listId })
    }

    @Test
    fun createRenameToggleDeleteCategoryThroughViewModel() = runTest {
        val (vm, repo, _) = categoryViewModelFixture()
        repo.deleteCategory("cat-1")
        advanceUntilIdle()
        assertTrue(vm.ui.value.resolvedCategories.isEmpty())

        assertTrue(vm.createCategory("Favorites Mix", ChannelRef("list-a", "a-1")).isSuccess)
        advanceUntilIdle()
        val created = vm.ui.value.resolvedCategories.single()
        assertEquals("Favorites Mix", created.name)
        assertEquals(1, created.entries.size)

        vm.toggleChannelInCategory(created.id, "list-a", "a-1")
        advanceUntilIdle()
        assertTrue(vm.ui.value.resolvedCategories.single().entries.isEmpty())
        vm.toggleChannelInCategory(created.id, "list-a", "a-1")
        advanceUntilIdle()
        assertEquals(1, vm.ui.value.resolvedCategories.single().entries.size)

        assertTrue(vm.createCategory("Second").isSuccess)
        advanceUntilIdle()
        assertTrue(vm.createCategory("second").isFailure)
        val second = vm.ui.value.resolvedCategories.first { it.name == "Second" }
        assertTrue(vm.renameCategory(second.id, "Secondo").isSuccess)
        advanceUntilIdle()
        assertEquals("Secondo", vm.ui.value.resolvedCategories.first { it.id == second.id }.name)

        assertTrue(vm.deleteCategory(created.id).isSuccess)
        advanceUntilIdle()
        assertTrue(vm.ui.value.resolvedCategories.none { it.id == created.id })
    }

    @Test
    fun restoreBackupMigratesLegacySettings() = runTest {
        val source = SourceConfig.M3uUrl(
            url = "http://example.com/list.m3u",
            mac = null,
            sourceId = "src-restore",
        )
        val channel = Channel(
            id = "ch1",
            name = "One",
            url = "http://example.com/one",
            group = "News",
            kind = ChannelKind.LIVE,
        )
        val legacyReminder = EpgReminder("ch1|5000", "ch1", "One", "Film", 5000L)
        val payload = BackupPayload(
            formatVersion = 1,
            source = source,
            channels = listOf(channel),
            favorites = setOf("ch1"),
            settings = AppSettings(
                liveGroup = "News",
                lastPlaylistRefreshAtMs = 111L,
                reminders = listOf(legacyReminder),
            ),
        )
        val bytes = BackupCodec.encode(payload, "passphrase")
        val storage = FakeStorage()
        val repo = SourceRepository(storage, FakeM3u(), FakeXtream(), FakeStalker(), scope = this)
        val store = InMemoryAppSettingsStore()
        val vm = JarvisViewModel(repo, settingsStore = store)
        advanceUntilIdle()

        val res = vm.restoreBackup(bytes, "passphrase")
        advanceUntilIdle()
        assertTrue(res.isSuccess)

        val currentId = repo.state.value.currentListId!!
        val sourceId = repo.state.value.source?.sourceId!!
        val settings = store.load()
        assertEquals("News", settings.groupSelections[currentId]?.live)
        // reminder migrated
        assertTrue(settings.reminders.any { it.listId == currentId })
    }

    @Test
    fun clearSavedSubtitlesRemovesCacheFilesAndUpdatesCount() = runTest {
        val dir = Files.createTempDirectory("jarvis-vm-subtitles").toFile()
        try {
            val cache = SubtitleCache(dir)
            cache.write("one", "1\n")
            cache.write("two", "1\n")
            val repo = SourceRepository(
                FakeStorage(),
                FakeM3u(),
                FakeXtream(),
                FakeStalker(),
                scope = this,
            )
            val vm = JarvisViewModel(repo, subtitleCache = cache)
            advanceUntilIdle()

            assertEquals(2, vm.ui.value.savedSubtitlesCount)
            vm.refreshSavedSubtitlesCount()
            assertEquals(2, vm.ui.value.savedSubtitlesCount)

            vm.clearSavedSubtitles()
            assertEquals(0, vm.ui.value.savedSubtitlesCount)
            assertTrue(cache.list().isEmpty())
            assertEquals("Subtitrările salvate au fost șterse.", vm.ui.value.draft.toast)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun updateSettingsAppliesUserAgentAndDisplayMode() = runTest {
        val previous = UserAgentConfig.current
        try {
            val repo = SourceRepository(
                FakeStorage(),
                FakeM3u(),
                FakeXtream(),
                FakeStalker(),
                scope = this,
            )
            val store = InMemoryAppSettingsStore()
            val vm = JarvisViewModel(repo, settingsStore = store)
            advanceUntilIdle()

            vm.updateSettings {
                it.copy(
                    userAgent = UserAgentPreset.IPTV_SMARTERS,
                    displayMode = DisplayMode.TV,
                )
            }

            assertEquals(UserAgentPreset.IPTV_SMARTERS, UserAgentConfig.current)
            assertEquals(UserAgentPreset.IPTV_SMARTERS, store.load().userAgent)
            assertEquals(DisplayMode.TV, store.load().displayMode)
        } finally {
            UserAgentConfig.update(previous)
        }
    }
}
