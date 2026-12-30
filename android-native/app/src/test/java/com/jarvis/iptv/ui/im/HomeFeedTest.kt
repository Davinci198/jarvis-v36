package com.jarvis.iptv.ui.im

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.PlaybackPositionEntry
import com.jarvis.iptv.data.model.WatchHistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeFeedTest {
    private fun history(
        id: String,
        watchedAt: Long,
        kind: ChannelKind = ChannelKind.VOD,
        seriesId: String? = null,
    ) = WatchHistoryEntry(
        channelId = id,
        watchedAt = watchedAt,
        name = "Name $id",
        kind = kind,
        seriesId = seriesId,
    )

    private fun channel(
        id: String,
        kind: ChannelKind = ChannelKind.LIVE,
        name: String = "Channel $id",
    ) = Channel(
        id = id,
        name = name,
        url = "http://example.test/$id",
        kind = kind,
    )

    @Test
    fun continueWatchingJoinsPositionsWithHistoryNewestFirst() {
        val entries = listOf(
            history("a", watchedAt = 100L),
            history("b", watchedAt = 50L),
            history("c", watchedAt = 75L),
        )
        val positions = listOf(
            PlaybackPositionEntry(channelId = "a", positionMs = 1_000L, updatedAt = 10L),
            PlaybackPositionEntry(channelId = "c", positionMs = 2_000L, updatedAt = 30L),
            PlaybackPositionEntry(channelId = "b", positionMs = 3_000L, updatedAt = 20L),
        )
        val result = HomeFeed.continueWatching(entries, positions)
        assertEquals(listOf("c", "b", "a"), result.map { it.entry.channelId })
        assertEquals(listOf(2_000L, 3_000L, 1_000L), result.map { it.positionMs })
    }

    @Test
    fun continueWatchingSkipsMissingHistoryAndHiddenEntries() {
        val entries = listOf(
            history("a", 1L),
            history("hidden", 2L),
            history("ep", 3L, kind = ChannelKind.SERIES, seriesId = "series-1"),
        )
        val positions = listOf(
            PlaybackPositionEntry(channelId = "a", positionMs = 100L, updatedAt = 1L),
            PlaybackPositionEntry(channelId = "missing", positionMs = 100L, updatedAt = 2L),
            PlaybackPositionEntry(channelId = "hidden", positionMs = 100L, updatedAt = 3L),
            PlaybackPositionEntry(channelId = "ep", positionMs = 100L, updatedAt = 4L),
        )
        val result = HomeFeed.continueWatching(
            entries,
            positions,
            hiddenChannelIds = setOf("hidden", "series-series-1"),
        )
        assertEquals(listOf("a"), result.map { it.entry.channelId })
    }

    @Test
    fun continueWatchingHonoursLimitAndDeduplicatesChannel() {
        val entries = (1..3).map { history("c$it", it.toLong()) }
        val positions = listOf(
            PlaybackPositionEntry(channelId = "c1", positionMs = 1L, updatedAt = 10L),
            PlaybackPositionEntry(channelId = "c1", positionMs = 2L, updatedAt = 9L),
            PlaybackPositionEntry(channelId = "c2", positionMs = 3L, updatedAt = 8L),
            PlaybackPositionEntry(channelId = "c3", positionMs = 4L, updatedAt = 7L),
        )
        val result = HomeFeed.continueWatching(entries, positions, limit = 2)
        assertEquals(listOf("c1", "c2"), result.map { it.entry.channelId })
        assertEquals(1L, result.first().positionMs)
    }

    @Test
    fun recentFiltersHiddenSortsNewestFirstAndLimits() {
        val entries = listOf(
            history("a", 10L),
            history("b", 30L),
            history("hidden", 40L),
            history("c", 20L),
        )
        val result = HomeFeed.recent(entries, hiddenChannelIds = setOf("hidden"), limit = 2)
        assertEquals(listOf("b", "c"), result.map { it.channelId })
    }

    @Test
    fun favoriteChannelsKeepOnlyVisibleFavorites() {
        val channels = listOf(
            channel("live-fav"),
            channel("vod-fav", ChannelKind.VOD),
            channel("not-fav"),
            channel("hidden-fav"),
        )
        val result = HomeFeed.favoriteChannels(
            channels = channels,
            favorites = setOf("live-fav", "vod-fav", "hidden-fav"),
            hiddenChannelIds = setOf("hidden-fav"),
        )
        assertEquals(listOf("live-fav", "vod-fav"), result.map { it.id })
    }

    @Test
    fun favoriteChannelsIncludeOffListSnapshotsAndRespectLimit() {
        val live = channel("live-fav")
        val snapshot = Channel(
            id = "stalker-series-3673:3673",
            name = "Charmed",
            kind = ChannelKind.SERIES,
            year = 2018,
            seriesId = "3673:3673",
            stalker = true,
        )
        val result = HomeFeed.favoriteChannels(
            channels = listOf(live),
            favorites = setOf(live.id, snapshot.id),
            favoriteChannels = listOf(snapshot),
        )
        assertEquals(listOf(live.id, snapshot.id), result.map { it.id })

        val limited = HomeFeed.favoriteChannels(
            channels = listOf(live),
            favorites = setOf(live.id, snapshot.id),
            favoriteChannels = listOf(snapshot),
            limit = 1,
        )
        assertEquals(listOf(live.id), limited.map { it.id })
    }

    @Test
    fun liveChannelsKeepVisibleLiveOnlyWithLimit() {
        val channels = listOf(
            channel("live1"),
            channel("movie", ChannelKind.VOD),
            channel("live2"),
            channel("hidden"),
            channel("live3"),
        )
        val result = HomeFeed.liveChannels(
            channels = channels,
            hiddenChannelIds = setOf("hidden"),
            limit = 2,
        )
        assertEquals(listOf("live1", "live2"), result.map { it.id })
    }
}
