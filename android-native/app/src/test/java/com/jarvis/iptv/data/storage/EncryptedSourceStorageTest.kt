package com.jarvis.iptv.data.storage

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelRef
import com.jarvis.iptv.data.model.CustomCategory
import com.jarvis.iptv.data.model.FormDraft
import com.jarvis.iptv.data.model.PlaybackPositionEntry
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.data.model.SavedList
import com.jarvis.iptv.data.model.SeriesEpisode
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.model.SourceMode
import com.jarvis.iptv.data.model.WatchHistoryEntry
import com.jarvis.iptv.data.remote.XtreamUrls
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EncryptedSourceStorageTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeCrypto : Crypto {
        override fun encrypt(plain: ByteArray): ByteArray =
            ByteArray(plain.size) { i -> (plain[i].toInt() xor 0x5A).toByte() }

        override fun decrypt(cipher: ByteArray): ByteArray =
            ByteArray(cipher.size) { i -> (cipher[i].toInt() xor 0x5A).toByte() }
    }

    private class MapKeyValueStore : KeyValueStore {
        val values = mutableMapOf<String, String>()

        override fun get(key: String): String? = values[key]

        override fun put(key: String, value: String) {
            values[key] = value
        }

        override fun remove(key: String) {
            values.remove(key)
        }
    }

    private fun newStorage(
        crypto: Crypto = FakeCrypto(),
        prefs: KeyValueStore = MapKeyValueStore(),
        filesDir: File = tempFolder.root,
    ) = EncryptedSourceStorage(crypto, prefs, filesDir, Dispatchers.Unconfined)

    @Test
    fun roundTripsEncryptedSourceDraftChannelsFavorites() = runBlocking {
        val prefs = MapKeyValueStore()
        val storage = newStorage(prefs = prefs)
        val portal = "http://portal.example:8080/c/"
        val mac = "00:1A:79:AA:BB:CC"
        val source = SourceConfig.Stalker(portal = portal, mac = mac, sourceId = "stalker-1")
        val draft = FormDraft(
            mode = SourceMode.STALKER,
            m3uUrl = "http://m3u.example/list.m3u",
            m3uMac = "00:1A:79:11:22:33",
            host = "http://portal.example:8080",
            username = "alice",
            password = "s3cr3t",
            portal = portal,
            mac = mac,
        )
        val channels = (0 until 5000).map { i ->
            Channel(
                id = "ch-$i",
                name = if (i == 0) "Canal Secret One" else "Channel $i",
                url = if (i == 0) {
                    "http://portal.example:8080/live/secret/1.ts"
                } else {
                    "http://portal.example:8080/live/$i.ts"
                },
                logo = if (i % 2 == 0) "http://portal.example:8080/logo/$i.png" else null,
                group = if (i % 3 == 0) "News" else "Sports",
                tvgId = "tvg-$i",
                kind = when (i % 3) {
                    0 -> ChannelKind.LIVE
                    1 -> ChannelKind.VOD
                    else -> ChannelKind.SERIES
                },
                streamId = "stream-$i",
                seriesId = if (i % 3 == 2) "series-$i" else null,
                cmd = if (i % 5 == 0) "cmd-$i" else null,
                stalker = i % 7 == 0,
            )
        }
        val favorites = setOf("ch-0", "ch-17", "ch-4999")

        storage.saveSource(source)
        storage.saveDraft(draft)
        storage.saveChannels(source, channels)
        storage.saveFavorites(favorites)

        val loaded = newStorage(prefs = prefs).loadAll()

        assertEquals(source, loaded.source)
        assertEquals(draft, loaded.draft)
        assertEquals(channels, loaded.channels)
        assertEquals(favorites, loaded.favorites)
        assertEquals(5000, loaded.channels.size)

        val channelsFile = File(tempFolder.root, "channels.enc")
        assertTrue(channelsFile.exists())
        val rawFile = channelsFile.readBytes().toString(Charsets.ISO_8859_1)
        val rawPrefs = prefs.values.values.joinToString("\n")
        val storedText = rawFile + "\n" + rawPrefs
        assertFalse(storedText.contains("00:1A:79"))
        assertFalse(storedText.contains(portal))
        assertFalse(storedText.contains("Canal Secret One"))
    }

    @Test
    fun nestedSeriesEpisodesRoundTrip() = runBlocking {
        val prefs = MapKeyValueStore()
        val storage = newStorage(prefs = prefs)
        val source = SourceConfig.M3uUrl(
            url = "http://m3u.example/list.m3u",
            sourceId = "m3u-series-1",
        )
        val episode = Channel(
            id = "episode-1",
            name = "Show · S01E01",
            url = "http://m3u.example/series/u/p/1.mp4",
            group = "Seriale",
            kind = ChannelKind.SERIES,
            seriesId = "sid-1",
            seasonNumber = 1,
            episodeNumber = 1,
        )
        val parent = Channel(
            id = "series-sid-1",
            name = "Show",
            group = "Seriale",
            kind = ChannelKind.SERIES,
            seriesId = "sid-1",
            episodes = listOf(
                SeriesEpisode(
                    seasonNumber = 1,
                    episodeNumber = 1,
                    title = "Pilot",
                    channel = episode,
                ),
            ),
        )

        storage.saveSource(source)
        storage.saveChannels(source, listOf(parent))

        val loaded = newStorage(prefs = prefs).loadAll()
        assertEquals(listOf(parent), loaded.channels)
        assertEquals("Pilot", loaded.channels.single().episodes.single().title)
        assertEquals(episode.url, loaded.channels.single().episodes.single().channel.url)
    }

    @Test
    fun historyIsPersistedEncryptedAndRestored() = runBlocking {
        val prefs = MapKeyValueStore()
        val storage = newStorage(prefs = prefs)
        val entries = listOf(
            WatchHistoryEntry(
                channelId = "stalker-live-1",
                watchedAt = 1_700_000_000_000L,
                name = "Canal Privat One",
                kind = ChannelKind.LIVE,
                group = "News",
                logo = "http://portal.example/logo/1.png",
            ),
            WatchHistoryEntry(
                channelId = "vod-2",
                watchedAt = 1_700_000_100_000L,
                name = "Film Two",
                kind = ChannelKind.VOD,
                group = "Movies",
            ),
        )

        storage.saveHistory(entries)
        val loaded = newStorage(prefs = prefs).loadAll()

        assertEquals(entries, loaded.history)
        val stored = prefs.values.values.joinToString("\n")
        assertFalse(stored.contains("Canal Privat One"))
        assertFalse(stored.contains("stalker-live-1"))
    }

    @Test
    fun playbackPositionsArePersistedEncryptedAndRestored() = runBlocking {
        val prefs = MapKeyValueStore()
        val storage = newStorage(prefs = prefs)
        val entries = listOf(
            PlaybackPositionEntry(
                channelId = "stalker-series-80:80-s1-e1",
                positionMs = 123_000L,
                updatedAt = 1_700_000_000_000L,
            ),
        )

        storage.savePlaybackPositions(entries)
        val loaded = newStorage(prefs = prefs).loadAll()

        assertEquals(entries, loaded.playbackPositions)
        val stored = prefs.values.values.joinToString("\n")
        assertFalse(stored.contains("stalker-series-80:80-s1-e1"))
    }

    @Test
    fun hiddenGroupsArePersistedEncryptedAndRestored() = runBlocking {
        val prefs = MapKeyValueStore()
        val storage = newStorage(prefs = prefs)
        val hidden = ProviderGroups(
            live = listOf("News", "Sport"),
            vod = listOf("Filme"),
            series = emptyList(),
        )

        storage.saveHiddenGroups(hidden)
        val loaded = newStorage(prefs = prefs).loadAll()

        assertEquals(hidden, loaded.hiddenGroups)
        val rawPrefs = prefs.values.values.joinToString("\n")
        assertFalse(rawPrefs.contains("News"))
        assertFalse(rawPrefs.contains("Sport"))
        assertFalse(rawPrefs.contains("Filme"))
    }

    @Test
    fun xtreamCredentialsAreRedactedBeforeEncryption() = runBlocking {
        val prefs = MapKeyValueStore()
        val storage = newStorage(prefs = prefs)
        val source = SourceConfig.Xtream(
            host = "http://h",
            username = "u",
            password = "p",
            sourceId = "xtream-1",
        )
        val channel = Channel(
            id = "xt-1",
            name = "Xtream One",
            url = "http://h/live/u/p/1.m3u8",
            kind = ChannelKind.LIVE,
        )

        storage.saveSource(source)
        storage.saveChannels(source, listOf(channel))

        val loaded = newStorage(prefs = prefs).loadAll()

        assertEquals(source, loaded.source)
        assertEquals(listOf(channel), loaded.channels)
        assertEquals("http://h/live/u/p/1.m3u8", loaded.channels.single().url)

        val decrypted = FakeCrypto()
            .decrypt(File(tempFolder.root, "channels.enc").readBytes())
            .toString(Charsets.UTF_8)
        assertTrue(decrypted.contains(XtreamUrls.USER_TOKEN))
        assertTrue(decrypted.contains(XtreamUrls.PASS_TOKEN))
        assertTrue(
            decrypted.contains(
                "http://h/live/${XtreamUrls.USER_TOKEN}/${XtreamUrls.PASS_TOKEN}/1.m3u8"
            )
        )
        assertFalse(decrypted.contains("u/p"))
    }

    @Test
    fun corruptDataReturnsEmptyInsteadOfCrashing() = runBlocking {
        val prefs = MapKeyValueStore()
        prefs.put("jarvis.source.v3", "%%%not-base64%%%")
        prefs.put("jarvis.draft.v1", "also-not-valid")
        prefs.put("jarvis.favorites.v1", "not-json")
        File(tempFolder.root, "channels.enc").writeBytes(
            byteArrayOf(0x13, 0x37, 0x00, 0x7F, 0x42, 0x01, 0x02, 0x03)
        )

        val loaded = newStorage(prefs = prefs).loadAll()

        assertNull(loaded.source)
        assertTrue(loaded.channels.isEmpty())
        assertTrue(loaded.favorites.isEmpty())
        assertNull(loaded.draft)
    }

    @Test
    fun clearSourceKeepsDraftAndFavorites() = runBlocking {
        val prefs = MapKeyValueStore()
        val storage = newStorage(prefs = prefs)
        val source = SourceConfig.Stalker(
            portal = "http://portal.example/c/",
            mac = "00:1A:79:AA:BB:CC",
            sourceId = "stalker-1",
        )
        val draft = FormDraft(
            mode = SourceMode.M3U_URL,
            m3uUrl = "http://m3u.example/list.m3u",
            m3uMac = "00:1A:79:AA:BB:CC",
        )
        val channels = listOf(
            Channel(
                id = "ch-1",
                name = "One",
                url = "http://portal.example/live/1.ts",
                kind = ChannelKind.LIVE,
            )
        )
        val favorites = setOf("ch-1")

        storage.saveSource(source)
        storage.saveDraft(draft)
        storage.saveChannels(source, channels)
        storage.saveFavorites(favorites)

        storage.clearSourceAndChannels()

        val loaded = newStorage(prefs = prefs).loadAll()

        assertNull(loaded.source)
        assertTrue(loaded.channels.isEmpty())
        assertEquals(draft, loaded.draft)
        assertEquals(favorites, loaded.favorites)
        assertFalse(File(tempFolder.root, "channels.enc").exists())
    }

    @Test
    fun channelsFromAnotherSourceGenerationAreDiscarded() = runBlocking {
        val prefs = MapKeyValueStore()
        val storage = newStorage(prefs = prefs)
        val sourceA = SourceConfig.Xtream(
            host = "http://h",
            username = "old-user",
            password = "old-pass",
            sourceId = "xtream-old",
        )
        val sourceB = SourceConfig.Xtream(
            host = "http://h",
            username = "new-user",
            password = "new-pass",
            sourceId = "xtream-new",
        )
        val channel = Channel(
            id = "live-1",
            name = "One",
            url = "http://h/live/old-user/old-pass/1.m3u8",
            kind = ChannelKind.LIVE,
        )

        storage.saveChannels(sourceA, listOf(channel))
        storage.saveSource(sourceB)

        val loaded = newStorage(prefs = prefs).loadAll()

        assertEquals(sourceB, loaded.source)
        assertTrue(loaded.channels.isEmpty())
    }

    @Test
    fun providerGroupsRoundTripAndLegacyEnvelopeDerivesThem() = runBlocking {
        val prefs = MapKeyValueStore()
        val storage = newStorage(prefs = prefs)
        val source = SourceConfig.M3uUrl(
            url = "http://m3u.example/list.m3u",
            sourceId = "local-m3u-1",
        )
        val channels = listOf(
            Channel(id = "1", name = "One", url = "http://e/1", group = "Romania", kind = ChannelKind.LIVE),
            Channel(id = "2", name = "Two", url = "http://e/2", group = "News", kind = ChannelKind.LIVE),
            Channel(id = "3", name = "Three", url = "http://e/3.mp4", group = "Filme 4K", kind = ChannelKind.VOD),
        )
        val groups = ProviderGroups(
            live = listOf("News", "Romania"),
            vod = listOf("Filme 4K"),
            series = emptyList(),
        )

        storage.saveSource(source)
        storage.saveChannels(source, channels, groups)

        val loaded = newStorage(prefs = prefs).loadAll()
        assertEquals(groups, loaded.providerGroups)

        // Legacy envelope written before groups existed: derive from channel order.
        val legacyPlain =
            """{"sourceId":"local-m3u-1","channels":[""" +
                """{"id":"1","name":"One","url":"http://e/1","group":"Romania","kind":"LIVE"},""" +
                """{"id":"2","name":"Two","url":"http://e/2","group":"News","kind":"LIVE"},""" +
                """{"id":"3","name":"Three","url":"http://e/3.mp4","group":"Filme 4K","kind":"VOD"}]}"""
        File(tempFolder.root, "channels.enc").writeBytes(
            FakeCrypto().encrypt(legacyPlain.toByteArray(Charsets.UTF_8))
        )

        val legacy = newStorage(prefs = prefs).loadAll()
        assertEquals(listOf("Romania", "News"), legacy.providerGroups.live)
        assertEquals(listOf("Filme 4K"), legacy.providerGroups.vod)
        assertEquals(3, legacy.channels.size)
    }

    @Test
    fun savedListsRoundTripEncryptedAndIsolatedPerList() = runBlocking {
        val prefs = MapKeyValueStore()
        val storage = newStorage(prefs = prefs)
        val sourceA = SourceConfig.Xtream(
            host = "http://a.example",
            username = "alice",
            password = "secret-a",
            sourceId = "xtream-a",
        )
        val sourceB = SourceConfig.Stalker(
            portal = "http://portal.example/c/",
            mac = "00:1A:79:AA:BB:CC",
            sourceId = "stalker-b",
        )
        val listA = SavedList(
            id = "list-a",
            name = "Netflix",
            source = sourceA,
            channelCount = 1,
            createdAt = 1L,
            updatedAt = 2L,
        )
        val listB = SavedList(
            id = "list-b",
            name = "Portal",
            source = sourceB,
            channelCount = 2,
            createdAt = 3L,
            updatedAt = 4L,
        )
        val channelsA = listOf(
            Channel(
                id = "a1",
                name = "A One",
                url = "http://a.example/live/alice/secret-a/1.m3u8",
                kind = ChannelKind.LIVE,
            ),
        )
        val channelsB = listOf(
            Channel(id = "b1", name = "B One", url = "http://portal.example/live/1.ts", kind = ChannelKind.LIVE),
            Channel(id = "b2", name = "B Two", url = "http://portal.example/vod/2.mp4", kind = ChannelKind.VOD),
        )
        val groupsA = ProviderGroups(live = listOf("Live"))
        val groupsB = ProviderGroups(live = listOf("News"), vod = listOf("Filme"))

        storage.saveSavedLists(listOf(listA, listB))
        storage.saveListChannels(listA, channelsA, groupsA)
        storage.saveListChannels(listB, channelsB, groupsB)

        val loaded = newStorage(prefs = prefs).loadAll()
        assertEquals(listOf(listA, listB), loaded.savedLists)
        assertEquals(channelsA, newStorage(prefs = prefs).loadListChannels(listA)?.channels)
        assertEquals(groupsA, newStorage(prefs = prefs).loadListChannels(listA)?.groups)
        assertEquals(channelsB, newStorage(prefs = prefs).loadListChannels(listB)?.channels)
        assertEquals(groupsB, newStorage(prefs = prefs).loadListChannels(listB)?.groups)

        val rawPrefs = prefs.values.values.joinToString("\n")
        assertFalse(rawPrefs.contains("secret-a"))
        assertFalse(rawPrefs.contains("Netflix"))
        assertFalse(rawPrefs.contains("00:1A:79"))

        val fileA = File(tempFolder.root, "lists/list-a.enc")
        assertTrue(fileA.exists())
        val decryptedA = FakeCrypto().decrypt(fileA.readBytes()).toString(Charsets.UTF_8)
        assertFalse(decryptedA.contains("alice"))
        assertFalse(decryptedA.contains("secret-a"))

        storage.deleteListChannels("list-a")
        assertFalse(fileA.exists())
        assertNull(newStorage(prefs = prefs).loadListChannels(listA))
        assertTrue(File(tempFolder.root, "lists/list-b.enc").exists())
    }

    @Test
    fun savedListRejectsInvalidIds() = runBlocking {
        val storage = newStorage()
        val bad = SavedList(
            id = "../evil",
            name = "Bad",
            source = SourceConfig.M3uFile(sourceId = "file-1"),
        )

        assertNull(storage.loadListChannels(bad))
        val result = runCatching {
            storage.saveListChannels(bad, emptyList(), ProviderGroups())
        }
        assertTrue(result.isFailure)
        storage.deleteListChannels("../evil")
        assertFalse(File(tempFolder.root.parentFile, "evil.enc").exists())
    }

    @Test
    fun activeAndPerProviderStateRoundTripEncrypted() = runBlocking {
        val prefs = MapKeyValueStore()
        val storage = newStorage(prefs = prefs)
        val activeListIds = setOf("list-a", "list-b")
        val currentListId = "list-b"
        val favoriteChannel = Channel(
            id = "stalker-series-3673:3673",
            name = "Charmed",
            kind = ChannelKind.SERIES,
            year = 2018,
            seriesId = "3673:3673",
            stalker = true,
        )
        val favorites = mapOf(
            "list-a" to setOf("fav-a"),
            "list-b" to setOf(favoriteChannel.id),
        )
        val favoriteChannels = mapOf("list-b" to listOf(favoriteChannel))
        val hiddenGroups = mapOf("list-a" to ProviderGroups(live = listOf("News")))
        val hiddenChannels = mapOf("list-b" to setOf("chan-1"))

        storage.saveActiveState(activeListIds, currentListId)
        storage.saveFavoritesByList(favorites)
        storage.saveFavoriteChannelsByList(favoriteChannels)
        storage.saveHiddenGroupsByList(hiddenGroups)
        storage.saveHiddenChannelsByList(hiddenChannels)

        val loaded = newStorage(prefs = prefs).loadAll()

        assertEquals(activeListIds, loaded.activeListIds)
        assertEquals(currentListId, loaded.currentListId)
        assertEquals(favorites, loaded.favoritesByList)
        assertEquals(favoriteChannels, loaded.favoriteChannelsByList)
        assertEquals(hiddenGroups, loaded.hiddenGroupsByList)
        assertEquals(hiddenChannels, loaded.hiddenChannelsByList)

        val rawPrefs = prefs.values.values.joinToString("\n")
        assertFalse(rawPrefs.contains("fav-a"))
        assertFalse(rawPrefs.contains("Charmed"))
        assertFalse(rawPrefs.contains("chan-1"))
    }

    @Test
    fun legacyFavoritesAndHiddenGroupsStillReadable() = runBlocking {
        val prefs = MapKeyValueStore()
        val storage = newStorage(prefs = prefs)
        storage.saveFavorites(setOf("old"))
        storage.saveHiddenGroups(ProviderGroups(live = listOf("Old")))

        val loaded = newStorage(prefs = prefs).loadAll()

        assertEquals(setOf("old"), loaded.favorites)
        assertEquals(ProviderGroups(live = listOf("Old")), loaded.hiddenGroups)
        assertTrue(loaded.favoritesByList.isEmpty())
        assertTrue(loaded.hiddenGroupsByList.isEmpty())
        assertTrue(loaded.hiddenChannelsByList.isEmpty())
        assertTrue(loaded.activeListIds.isEmpty())
        assertNull(loaded.currentListId)
    }

    @Test
    fun customCategoriesRoundTripEncrypted() = runBlocking {
        val prefs = MapKeyValueStore()
        val storage = newStorage(prefs = prefs)
        val categories = listOf(
            CustomCategory(
                id = "cat-1",
                name = "Mix Secret Category",
                entries = listOf(
                    ChannelRef("list-a", "ch-1"),
                    ChannelRef("list-b", "ch-2"),
                ),
                createdAt = 10L,
                updatedAt = 20L,
            ),
        )

        storage.saveCustomCategories(categories)

        val loaded = newStorage(prefs = prefs).loadAll()
        assertEquals(categories, loaded.customCategories)
        val rawPrefs = prefs.values.values.joinToString("\n")
        assertFalse(rawPrefs.contains("Mix Secret Category"))
        assertFalse(rawPrefs.contains("list-a|ch-1"))

        storage.saveCustomCategories(emptyList())
        assertFalse(prefs.values.containsKey("jarvis.customCategories.v1"))
    }

    @Test
    fun activeStateEmptyClearsKey() = runBlocking {
        val prefs = MapKeyValueStore()
        val storage = newStorage(prefs = prefs)
        storage.saveActiveState(setOf("list-a"), "list-a")
        assertTrue(prefs.values.containsKey("jarvis.active.state.v1"))

        storage.saveActiveState(emptySet(), null)

        val loaded = newStorage(prefs = prefs).loadAll()
        assertTrue(loaded.activeListIds.isEmpty())
        assertNull(loaded.currentListId)
        assertFalse(prefs.values.containsKey("jarvis.active.state.v1"))
    }

    @Test
    fun profileScopeIsolatesPersonalDataFromDefaultProfile() = runBlocking {
        val prefs = MapKeyValueStore()
        var scope: String? = null
        val storage = EncryptedSourceStorage(
            FakeCrypto(),
            prefs,
            tempFolder.root,
            Dispatchers.Unconfined,
        ) { scope }
        storage.saveFavorites(setOf("fav-default"))
        storage.saveActiveState(setOf("list-a"), "list-a")

        scope = "p-guest"
        val guest = EncryptedSourceStorage(
            FakeCrypto(),
            prefs,
            tempFolder.root,
            Dispatchers.Unconfined,
        ) { scope }
        assertTrue(guest.loadAll().favorites.isEmpty())
        assertNull(guest.loadAll().currentListId)
        guest.saveFavorites(setOf("fav-guest"))
        guest.saveActiveState(setOf("list-b"), "list-b")

        val guestData = guest.loadAll()
        assertEquals(setOf("fav-guest"), guestData.favorites)
        assertEquals("list-b", guestData.currentListId)
        assertTrue(prefs.values.keys.any { it.contains(".profile.p-guest") })

        scope = null
        val defaultData = storage.loadAll()
        assertEquals(setOf("fav-default"), defaultData.favorites)
        assertEquals("list-a", defaultData.currentListId)
    }
}
