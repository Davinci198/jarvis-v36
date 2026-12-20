package com.jarvis.iptv.ui.channels

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.WatchHistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelHistoryTest {
    private fun channel(id: String, name: String, kind: ChannelKind) = Channel(
        id = id,
        name = name,
        url = "https://example.test/$id.m3u8",
        kind = kind,
    )

    private fun entry(
        channelId: String,
        watchedAt: Long,
        kind: ChannelKind = ChannelKind.LIVE,
    ) = WatchHistoryEntry(
        channelId = channelId,
        watchedAt = watchedAt,
        name = "Entry $channelId",
        kind = kind,
    )

    @Test
    fun recentLiveOrdersByWatchedAtKeepsOnlyLiveResolvedChannels() {
        val live1 = channel("live-1", "Live 1", ChannelKind.LIVE)
        val live2 = channel("live-2", "Live 2", ChannelKind.LIVE)
        val vod = channel("vod-1", "Vod 1", ChannelKind.VOD)
        val channels = listOf(live1, live2, vod)
        val entries = listOf(
            entry("live-1", 100L),
            entry("vod-1", 250L, ChannelKind.VOD),
            entry("live-2", 300L),
            entry("missing", 500L),
        )

        assertEquals(
            listOf(live2, live1),
            ChannelHistory.recentLive(entries, channels),
        )
    }

    @Test
    fun recentLiveDeduplicatesAndRespectsLimit() {
        val live1 = channel("live-1", "Live 1", ChannelKind.LIVE)
        val live2 = channel("live-2", "Live 2", ChannelKind.LIVE)
        val channels = listOf(live1, live2)
        val entries = listOf(
            entry("live-1", 100L),
            entry("live-2", 200L),
            entry("live-1", 400L),
        )

        assertEquals(listOf(live1, live2), ChannelHistory.recentLive(entries, channels, limit = 10))
        assertEquals(listOf(live1), ChannelHistory.recentLive(entries, channels, limit = 1))
    }

    @Test
    fun recentLiveEmptyInputsReturnEmptyList() {
        val live = channel("live-1", "Live 1", ChannelKind.LIVE)
        assertTrue(ChannelHistory.recentLive(emptyList(), listOf(live)).isEmpty())
        assertTrue(ChannelHistory.recentLive(listOf(entry("live-1", 1L)), emptyList()).isEmpty())
        assertTrue(ChannelHistory.recentLive(listOf(entry("live-1", 1L)), listOf(live), limit = 0).isEmpty())
    }
}
