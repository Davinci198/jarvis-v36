package com.jarvis.iptv.data.backup

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelRef
import com.jarvis.iptv.data.model.CustomCategory
import com.jarvis.iptv.data.model.PlaybackPositionEntry
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.data.model.SavedList
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.model.WatchHistoryEntry
import com.jarvis.iptv.data.settings.AppSettings
import com.jarvis.iptv.data.settings.VideoAspect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {
    private fun samplePayload(): BackupPayload {
        val source = SourceConfig.Xtream(
            host = "http://example.test:8080",
            username = "u",
            password = "p",
            sourceId = "xtream-1",
        )
        val channel = Channel(
            id = "live-1",
            name = "One",
            url = "http://example.test/live/1.m3u8",
            kind = ChannelKind.LIVE,
            group = "News",
        )
        val list = SavedList(
            id = "list-1",
            name = "Main",
            source = source,
            channelCount = 1,
        )
        return BackupPayload(
            formatVersion = 2,
            activeListIds = setOf("list-1"),
            currentListId = "list-1",
            favoritesByList = mapOf("list-1" to setOf("live-1")),
            hiddenGroupsByList = mapOf("list-1" to ProviderGroups(vod = listOf("Adult"))),
            hiddenChannelsByList = mapOf("list-1" to setOf("hidden-1")),
            customCategories = listOf(
                CustomCategory(
                    id = "cat-1",
                    name = "Mix",
                    entries = listOf(ChannelRef("list-1", "live-1")),
                    createdAt = 10L,
                    updatedAt = 20L,
                ),
            ),
            createdAtMs = 42L,
            source = source,
            channels = listOf(channel),
            favorites = setOf("live-1"),
            providerGroups = ProviderGroups(live = listOf("News")),
            savedLists = listOf(
                BackupListEntry(
                    list = list,
                    channels = listOf(channel),
                    groups = ProviderGroups(live = listOf("News")),
                ),
            ),
            hiddenGroups = ProviderGroups(vod = listOf("Adult")),
            history = listOf(
                WatchHistoryEntry(
                    channelId = "live-1",
                    watchedAt = 100L,
                    name = "One",
                    kind = ChannelKind.LIVE,
                    group = "News",
                    listId = "list-1",
                ),
            ),
            playbackPositions = listOf(
                PlaybackPositionEntry(channelId = "vod-1", positionMs = 1200L, updatedAt = 99L, listId = "list-1"),
            ),
            settings = AppSettings(
                bufferMs = 60_000,
                aspectMode = VideoAspect.ZOOM.key,
                liveGroup = "News",
                moviesGroup = "Filme",
                seriesGroup = "Seriale",
                autoplayNext = false,
                autoReconnect = false,
                backHidesControlsFirst = false,
                subtitleScalePercent = 115,
                autoRefreshHours = 12,
                parentalLockEnabled = true,
                parentalPinHash = "abc",
                groupSelections = mapOf("list-1" to com.jarvis.iptv.data.settings.GroupSelection(live = "News")),
                lastPlaylistRefreshByList = mapOf("list-1" to 5L),
                lastEpgRefreshBySource = mapOf("xtream-1" to 7L),
                reminders = listOf(
                    com.jarvis.iptv.data.settings.EpgReminder(
                        id = "r1",
                        channelId = "live-1",
                        channelName = "One",
                        programTitle = "Show",
                        startMs = 200L,
                        listId = "list-1",
                    ),
                ),
            ),
        )
    }

    @Test
    fun encodeDecodeRoundTrip() {
        val payload = samplePayload()
        val bytes = BackupCodec.encode(payload, "secret123")
        assertTrue(bytes.size > 20)
        val decoded = BackupCodec.decode(bytes, "secret123")
        assertEquals(payload, decoded)
    }

    @Test
    fun wrongPassphraseFails() {
        val bytes = BackupCodec.encode(samplePayload(), "secret123")
        assertThrows(BackupException::class.java) {
            BackupCodec.decode(bytes, "wrong-pass")
        }
    }

    @Test
    fun invalidHeaderFails() {
        val bytes = BackupCodec.encode(samplePayload(), "secret123").copyOf()
        bytes[0] = 'X'.code.toByte()
        assertThrows(BackupException::class.java) {
            BackupCodec.decode(bytes, "secret123")
        }
        assertThrows(BackupException::class.java) {
            BackupCodec.decode(ByteArray(4), "secret123")
        }
    }

    @Test
    fun shortPassphraseRejectedOnEncode() {
        assertThrows(BackupException::class.java) {
            BackupCodec.encode(samplePayload(), "abc")
        }
    }

    @Test
    fun futureFormatVersionRejectedOnDecode() {
        val bytes = BackupCodec.encode(
            samplePayload().copy(formatVersion = BackupCodec.FORMAT_VERSION + 1),
            "secret123",
        )
        assertThrows(BackupException::class.java) {
            BackupCodec.decode(bytes, "secret123")
        }
    }

    @Test
    fun v1PayloadStillDecodes() {
        val source = SourceConfig.Xtream(
            host = "http://example.test:8080",
            username = "u",
            password = "p",
            sourceId = "xtream-1",
        )
        val channel = Channel(
            id = "live-1",
            name = "One",
            url = "http://example.test/live/1.m3u8",
            kind = ChannelKind.LIVE,
            group = "News",
        )
        val list = SavedList(
            id = "list-1",
            name = "Main",
            source = source,
            channelCount = 1,
        )
        val payload = BackupPayload(
            formatVersion = 1,
            source = source,
            channels = listOf(channel),
            favorites = setOf("live-1"),
            hiddenGroups = ProviderGroups(vod = listOf("Adult")),
            savedLists = listOf(
                BackupListEntry(
                    list = list,
                    channels = listOf(channel),
                    groups = ProviderGroups(live = listOf("News")),
                ),
            ),
            history = listOf(
                WatchHistoryEntry(
                    channelId = "live-1",
                    watchedAt = 100L,
                    name = "One",
                    kind = ChannelKind.LIVE,
                    group = "News",
                ),
            ),
            playbackPositions = listOf(
                PlaybackPositionEntry(channelId = "vod-1", positionMs = 1200L, updatedAt = 99L),
            ),
        )
        val bytes = BackupCodec.encode(payload, "secret123")
        val decoded = BackupCodec.decode(bytes, "secret123")
        assertEquals(payload, decoded)
        assertEquals(1, decoded.formatVersion)
    }
}
