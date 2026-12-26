package com.jarvis.iptv.ui.channels

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelVisibility
import com.jarvis.iptv.data.model.WatchHistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelVisibilityTest {
    private fun channel(
        id: String,
        kind: ChannelKind = ChannelKind.LIVE,
        seriesId: String? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
    ) = Channel(
        id = id,
        name = id,
        kind = kind,
        seriesId = seriesId,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
    )

    @Test
    fun hidesDirectChannelAndParentSeriesEpisodes() {
        val live = channel("live-1")
        val series = channel("series-7", ChannelKind.SERIES, seriesId = "7")
        val episode = channel(
            id = "series-7-s1-e1",
            kind = ChannelKind.SERIES,
            seriesId = "7",
            seasonNumber = 1,
            episodeNumber = 1,
        )
        val stalkerEpisode = channel(
            id = "stalker-series-9-s1-e1",
            kind = ChannelKind.SERIES,
            seriesId = "9",
            seasonNumber = 1,
            episodeNumber = 1,
        )

        assertTrue(ChannelVisibility.isHidden(live, setOf("live-1")))
        assertFalse(ChannelVisibility.isHidden(live, setOf("other")))
        assertTrue(ChannelVisibility.isHidden(series, setOf("series-7")))
        assertTrue(ChannelVisibility.isHidden(episode, setOf("series-7")))
        assertTrue(ChannelVisibility.isHidden(episode, setOf("7")))
        assertFalse(ChannelVisibility.isHidden(episode, setOf("series-8")))
        assertTrue(ChannelVisibility.isHidden(stalkerEpisode, setOf("stalker-series-9")))
        // Hiding only the episode leaves the parent series visible.
        assertFalse(ChannelVisibility.isHidden(series, setOf("series-7-s1-e1")))
    }

    @Test
    fun filterVisibleAndHiddenSplitChannels() {
        val a = channel("a")
        val b = channel("b")
        val hidden = setOf("b")

        assertEquals(listOf(a), ChannelVisibility.filterVisible(listOf(a, b), hidden))
        assertEquals(listOf(b), ChannelVisibility.filterHidden(listOf(a, b), hidden))
        assertEquals(listOf(a), ChannelVisibility.filterVisible(listOf(a), emptySet()))
    }

    @Test
    fun filterHistoryDropsHiddenChannelsAndHiddenSeriesEntries() {
        val entries = listOf(
            WatchHistoryEntry("live-1", 10L, "Live", ChannelKind.LIVE),
            WatchHistoryEntry(
                channelId = "series-7-s1-e1",
                watchedAt = 20L,
                name = "Ep",
                kind = ChannelKind.SERIES,
                seriesId = "7",
            ),
            WatchHistoryEntry("series-8", 30L, "Other", ChannelKind.SERIES, seriesId = "8"),
        )

        assertEquals(
            listOf("series-8"),
            ChannelVisibility.filterHistory(entries, setOf("live-1", "series-7")).map { it.channelId },
        )
        assertEquals(entries, ChannelVisibility.filterHistory(entries, emptySet()))
    }
}
