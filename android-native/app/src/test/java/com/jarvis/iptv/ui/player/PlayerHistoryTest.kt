package com.jarvis.iptv.ui.player

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.PlaybackPositionEntry
import com.jarvis.iptv.data.model.WatchHistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerHistoryTest {
    private fun channel(id: String, name: String, kind: ChannelKind) = Channel(
        id = id,
        name = name,
        url = "https://example.test/$id.m3u8",
        kind = kind,
    )

    private fun entry(
        channelId: String,
        watchedAt: Long,
        kind: ChannelKind,
        name: String = "Entry $channelId",
        seriesId: String? = null,
        season: Int? = null,
        episode: Int? = null,
    ) = WatchHistoryEntry(
        channelId = channelId,
        watchedAt = watchedAt,
        name = name,
        kind = kind,
        seriesId = seriesId,
        seasonNumber = season,
        episodeNumber = episode,
    )

    @Test
    fun buildKeepsAllKindsOrderedByWatchedAt() {
        val live = channel("live-1", "Live 1", ChannelKind.LIVE)
        val vod = channel("vod-1", "Movie 1", ChannelKind.VOD)
        val history = listOf(
            entry("live-1", 100L, ChannelKind.LIVE),
            entry("vod-1", 300L, ChannelKind.VOD),
            entry("series-7-s1-e1", 200L, ChannelKind.SERIES, seriesId = "7", season = 1, episode = 1),
        )

        val items = PlayerHistory.build(
            history = history,
            channels = listOf(live, vod),
            positions = emptyList(),
        )

        assertEquals(listOf("vod-1", "series-7-s1-e1", "live-1"), items.map { it.entry.channelId })
        assertEquals(live, items[2].channel)
        assertEquals(vod, items[0].channel)
        assertNull(items[1].channel)
        assertTrue(items[1].isResolvable)
    }

    @Test
    fun buildCollapsesSeriesToLatestEpisode() {
        val history = listOf(
            entry("series-7-s1-e1", 100L, ChannelKind.SERIES, seriesId = "7", season = 1, episode = 1),
            entry(
                "series-7-s3-e16",
                500L,
                ChannelKind.SERIES,
                name = "Show S03E16",
                seriesId = "7",
                season = 3,
                episode = 16,
            ),
            entry("series-7-s2-e4", 300L, ChannelKind.SERIES, seriesId = "7", season = 2, episode = 4),
        )

        val items = PlayerHistory.build(history, emptyList(), emptyList())

        assertEquals(1, items.size)
        assertEquals("series-7-s3-e16", items[0].entry.channelId)
        assertEquals(3, items[0].entry.seasonNumber)
        assertEquals(16, items[0].entry.episodeNumber)
    }

    @Test
    fun buildExcludesHiddenAndAttachesProgress() {
        val live = channel("live-1", "Live 1", ChannelKind.LIVE)
        val hid = channel("live-2", "Live 2", ChannelKind.LIVE)
        val vod = channel("vod-1", "Movie 1", ChannelKind.VOD)
        val history = listOf(
            entry("live-1", 100L, ChannelKind.LIVE),
            entry("live-2", 200L, ChannelKind.LIVE),
            entry("vod-1", 300L, ChannelKind.VOD),
            entry("missing", 400L, ChannelKind.VOD),
        )
        val positions = listOf(
            PlaybackPositionEntry("vod-1", 1_000L, 10L, durationMs = 4_000L),
            PlaybackPositionEntry("live-1", 500L, 10L),
        )

        val items = PlayerHistory.build(
            history = history,
            channels = listOf(live, hid, vod),
            positions = positions,
            hidden = setOf("live-2"),
        )

        assertEquals(listOf("vod-1", "live-1"), items.map { it.entry.channelId })
        assertEquals(1_000L, items[0].positionMs)
        assertEquals(4_000L, items[0].durationMs)
        assertEquals(0.25f, items[0].progressFraction ?: 0f, 0.0001f)
        assertNull(items[1].progressFraction)
    }

    @Test
    fun buildRespectsLimitAndEmptyInputs() {
        val live = channel("live-1", "Live 1", ChannelKind.LIVE)
        val history = listOf(
            entry("live-1", 100L, ChannelKind.LIVE),
            entry("series-7-s1-e1", 200L, ChannelKind.SERIES, seriesId = "7", season = 1, episode = 1),
        )

        assertEquals(1, PlayerHistory.build(history, listOf(live), emptyList(), limit = 1).size)
        assertTrue(PlayerHistory.build(emptyList(), listOf(live), emptyList()).isEmpty())
        assertTrue(PlayerHistory.build(history, listOf(live), emptyList(), limit = 0).isEmpty())
    }

    @Test
    fun indexOfMatchesCurrentSeriesBySeriesKey() {
        val history = listOf(
            entry("series-7-s3-e16", 100L, ChannelKind.SERIES, seriesId = "7", season = 3, episode = 16),
        )
        val items = PlayerHistory.build(history, emptyList(), emptyList())
        val current = Channel(
            id = "series-7-s3-e16",
            name = "Show S03E16",
            kind = ChannelKind.SERIES,
            seriesId = "7",
            seasonNumber = 3,
            episodeNumber = 16,
        )

        assertEquals(0, PlayerHistory.indexOf(items, current))
    }

    @Test
    fun exitActionsGridOrderAndMovement() {
        assertEquals(
            listOf(
                PlayerExitAction.STAY,
                PlayerExitAction.HISTORY,
                PlayerExitAction.LIVE,
                PlayerExitAction.MOVIES,
                PlayerExitAction.SERIES,
                PlayerExitAction.EXIT,
            ),
            PlayerExitActions.ordered,
        )
        assertEquals(PlayerExitActions.indexOf(PlayerExitAction.HISTORY), PlayerExitActions.moveHorizontal(0, 1))
        assertEquals(PlayerExitActions.indexOf(PlayerExitAction.STAY), PlayerExitActions.moveHorizontal(0, 2))
        assertEquals(PlayerExitActions.indexOf(PlayerExitAction.EXIT), PlayerExitActions.moveVertical(1, 2))
        assertEquals(PlayerExitActions.indexOf(PlayerExitAction.SERIES), PlayerExitActions.moveVertical(0, 2))
        assertEquals(PlayerExitActions.indexOf(PlayerExitAction.EXIT), PlayerExitActions.moveVertical(5, 1))
        assertEquals(PlayerExitActions.indexOf(PlayerExitAction.STAY), PlayerExitActions.moveVertical(0, -1))
    }
}
