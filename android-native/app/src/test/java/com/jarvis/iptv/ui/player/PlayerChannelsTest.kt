package com.jarvis.iptv.ui.player

import android.view.KeyEvent
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerChannelsTest {
    private fun channel(
        id: String,
        name: String,
        kind: ChannelKind = ChannelKind.LIVE,
        group: String? = null,
    ) = Channel(
        id = id,
        name = name,
        url = "https://example.test/$id.m3u8",
        group = group,
        kind = kind,
    )

    @Test
    fun stepIndexWrapsInBothDirections() {
        assertEquals(2, PlayerChannels.stepIndex(0, -1, 3))
        assertEquals(0, PlayerChannels.stepIndex(2, 1, 3))
        assertEquals(1, PlayerChannels.stepIndex(0, 1, 3))
        assertEquals(1, PlayerChannels.stepIndex(2, -1, 3))
        assertEquals(-1, PlayerChannels.stepIndex(0, 1, 0))
    }

    @Test
    fun centerKeyGateIgnoresStrayKeyUpWithoutMatchingDown() {
        val gate = CenterKeyGate()
        assertFalse(gate.onKeyEvent(KeyEvent.ACTION_UP, 0))
    }

    @Test
    fun centerKeyGateClicksOnceOnMatchingDownAndUp() {
        val gate = CenterKeyGate()
        assertFalse(gate.onKeyEvent(KeyEvent.ACTION_DOWN, 0))
        assertTrue(gate.onKeyEvent(KeyEvent.ACTION_UP, 0))
        assertFalse(gate.onKeyEvent(KeyEvent.ACTION_UP, 0))
    }

    @Test
    fun centerKeyGateIgnoresRepeatsAndResetsOnFocusLoss() {
        val gate = CenterKeyGate()
        assertFalse(gate.onKeyEvent(KeyEvent.ACTION_DOWN, 0))
        assertFalse(gate.onKeyEvent(KeyEvent.ACTION_DOWN, 1))
        assertTrue(gate.onKeyEvent(KeyEvent.ACTION_UP, 0))
        assertFalse(gate.onKeyEvent(KeyEvent.ACTION_DOWN, 1))
        assertFalse(gate.onKeyEvent(KeyEvent.ACTION_UP, 0))

        assertFalse(gate.onKeyEvent(KeyEvent.ACTION_DOWN, 0))
        gate.reset()
        assertFalse(gate.onKeyEvent(KeyEvent.ACTION_UP, 0))
    }

    @Test
    fun forPlayerUsesActiveGroupAndKeepsActiveChannel() {
        val pro = channel("1", "ProTV", group = "News")
        val antena = channel("2", "Antena 1", group = "News")
        val sport = channel("3", "Sport", group = "Sport")
        val vod = channel("4", "Film", kind = ChannelKind.VOD, group = "Movies")
        val all = listOf(pro, antena, sport, vod)

        assertEquals(
            listOf(pro, antena),
            PlayerChannels.forPlayer(
                allChannels = all,
                favorites = emptySet(),
                activeChannel = pro,
                activeTabKind = ChannelKind.LIVE,
                isFavoritesTab = false,
                activeGroup = "News",
            ),
        )
        // If the active channel is outside the current filter, it stays selectable.
        assertEquals(
            listOf(sport, pro, antena),
            PlayerChannels.forPlayer(
                allChannels = all,
                favorites = emptySet(),
                activeChannel = sport,
                activeTabKind = ChannelKind.LIVE,
                isFavoritesTab = false,
                activeGroup = "News",
            ),
        )
    }

    @Test
    fun forPlayerFavoritesTabKeepsFavoriteChannelsOfActiveKind() {
        val pro = channel("1", "ProTV")
        val antena = channel("2", "Antena 1")
        val vod = channel("3", "Film", kind = ChannelKind.VOD)
        val all = listOf(pro, antena, vod)
        val favorites = setOf(pro.id, vod.id)

        assertEquals(
            listOf(pro),
            PlayerChannels.forPlayer(
                allChannels = all,
                favorites = favorites,
                activeChannel = pro,
                activeTabKind = null,
                isFavoritesTab = true,
                activeGroup = "ALL",
            ),
        )
    }

    @Test
    fun forPlayerSeriesEpisodeReturnsOnlyActiveEpisode() {
        val show = channel("series-301", "Show", kind = ChannelKind.SERIES)
        val other = channel("series-302", "Other", kind = ChannelKind.SERIES)
        val episode = Channel(
            id = "series-301-s1-e1",
            name = "Show · S01E01",
            kind = ChannelKind.SERIES,
            seriesId = "301",
            seasonNumber = 1,
            episodeNumber = 1,
        )

        assertEquals(
            listOf(episode),
            PlayerChannels.forPlayer(
                allChannels = listOf(show, other),
                favorites = emptySet(),
                activeChannel = episode,
                activeTabKind = ChannelKind.SERIES,
                isFavoritesTab = false,
                activeGroup = "ALL",
            ),
        )
    }
}
