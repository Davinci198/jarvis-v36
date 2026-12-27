package com.jarvis.iptv.ui.player

import android.view.KeyEvent
import com.jarvis.iptv.data.epg.EpgProgram
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.PlaybackTarget
import com.jarvis.iptv.data.model.SeriesEpisode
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
    fun forPlayerFavoritesTabShowsOnlyFavoritesWhenActiveNotFavorite() {
        val pro = channel("1", "ProTV")
        val antena = channel("2", "Antena 1")
        val vod = channel("3", "Film", kind = ChannelKind.VOD)
        val all = listOf(pro, antena, vod)
        val favorites = setOf(antena.id, vod.id)

        assertEquals(
            listOf(pro, antena),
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
    fun forPlayerSeriesEpisodeIgnoresEpisodesFromAnotherSeries() {
        fun episode(seriesId: String, id: String, number: Int) = SeriesEpisode(
            seasonNumber = 1,
            episodeNumber = number,
            channel = Channel(
                id = id,
                name = "Show $seriesId · S01E0$number",
                kind = ChannelKind.SERIES,
                seriesId = seriesId,
                seasonNumber = 1,
                episodeNumber = number,
            ),
        )
        val first = episode("301", "series-301-s1-e1", 1)
        val second = episode("301", "series-301-s1-e2", 2)
        val foreign = episode("302", "series-302-s1-e2", 2)

        assertEquals(
            listOf(first.channel.id, second.channel.id),
            PlayerChannels.forPlayer(
                allChannels = emptyList(),
                favorites = emptySet(),
                activeChannel = first.channel,
                activeTabKind = ChannelKind.SERIES,
                isFavoritesTab = false,
                activeGroup = "ALL",
                seriesEpisodes = listOf(first, second, foreign),
            ).map { it.id },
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

    @Test
    fun forPlayerSeriesEpisodeReturnsWholeSeasonEpisodes() {
        fun episode(season: Int, number: Int) = SeriesEpisode(
            seasonNumber = season,
            episodeNumber = number,
            channel = Channel(
                id = "series-301-s$season-e$number",
                name = "Show · S0${season}E0$number",
                kind = ChannelKind.SERIES,
                seriesId = "301",
                seasonNumber = season,
                episodeNumber = number,
            ),
        )
        val episodes = listOf(episode(2, 1), episode(1, 3), episode(1, 1), episode(1, 2))
        val active = episodes.first { it.seasonNumber == 1 && it.episodeNumber == 2 }.channel

        assertEquals(
            listOf("series-301-s1-e1", "series-301-s1-e2", "series-301-s1-e3"),
            PlayerChannels.forPlayer(
                allChannels = emptyList(),
                favorites = emptySet(),
                activeChannel = active,
                activeTabKind = ChannelKind.SERIES,
                isFavoritesTab = false,
                activeGroup = "ALL",
                seriesEpisodes = episodes,
            ).map { it.id },
        )
    }

    @Test
    fun forPlayerSeriesEpisodeFallsBackWhenSeasonEpisodesMissing() {
        val active = Channel(
            id = "series-301-s1-e2",
            name = "Show · S01E02",
            kind = ChannelKind.SERIES,
            seriesId = "301",
            seasonNumber = 1,
            episodeNumber = 2,
        )
        val otherSeason = SeriesEpisode(
            seasonNumber = 2,
            episodeNumber = 1,
            channel = active.copy(
                id = "series-301-s2-e1",
                seasonNumber = 2,
                episodeNumber = 1,
            ),
        )

        assertEquals(
            listOf(active),
            PlayerChannels.forPlayer(
                allChannels = emptyList(),
                favorites = emptySet(),
                activeChannel = active,
                activeTabKind = ChannelKind.SERIES,
                isFavoritesTab = false,
                activeGroup = "ALL",
                seriesEpisodes = listOf(otherSeason),
            ),
        )
    }

    @Test
    fun selectableProgramsExcludesEndedKeepsCurrentAndUpcomingSorted() {
        val now = 1000L
        val ended = EpgProgram(startMs = 0, endMs = 500, title = "Ended")
        val current = EpgProgram(startMs = 800, endMs = 1200, title = "Current")
        val upcoming = EpgProgram(startMs = 1300, endMs = 1500, title = "Upcoming")
        assertEquals(
            listOf(current, upcoming),
            PlayerChannels.selectablePrograms(listOf(upcoming, ended, current), now),
        )
    }

    @Test
    fun selectableProgramsEmptyWhenNoneFuture() {
        val now = 1000L
        val ended = EpgProgram(startMs = 0, endMs = 500, title = "Ended")
        assertEquals(emptyList<EpgProgram>(), PlayerChannels.selectablePrograms(listOf(ended), now))
    }

    @Test
    fun forPlayerExcludesHiddenChannelsAndEpisodesOfHiddenSeries() {
        val pro = channel("1", "ProTV", group = "News")
        val hiddenLive = channel("2", "Hidden", group = "News")
        val otherLive = channel("3", "Other", group = "News")
        val series = channel("series-7", "Show", kind = ChannelKind.SERIES)
        fun episode(number: Int) = SeriesEpisode(
            seasonNumber = 1,
            episodeNumber = number,
            channel = Channel(
                id = "series-7-s1-e$number",
                name = "Show · S01E0$number",
                kind = ChannelKind.SERIES,
                seriesId = "7",
                seasonNumber = 1,
                episodeNumber = number,
            ),
        )
        val ep1 = episode(1)
        val ep2 = episode(2)

        assertEquals(
            listOf(pro, otherLive),
            PlayerChannels.forPlayer(
                allChannels = listOf(pro, hiddenLive, otherLive),
                favorites = emptySet(),
                activeChannel = pro,
                activeTabKind = ChannelKind.LIVE,
                isFavoritesTab = false,
                activeGroup = "ALL",
                hiddenChannelIds = setOf(hiddenLive.id),
            ),
        )
        assertEquals(
            listOf(series),
            PlayerChannels.forPlayer(
                allChannels = listOf(series, hiddenLive),
                favorites = emptySet(),
                activeChannel = series,
                activeTabKind = ChannelKind.SERIES,
                isFavoritesTab = false,
                activeGroup = "ALL",
                hiddenChannelIds = setOf(hiddenLive.id),
            ),
        )
        assertEquals(
            listOf(ep1.channel),
            PlayerChannels.forPlayer(
                allChannels = listOf(series),
                favorites = emptySet(),
                activeChannel = ep1.channel,
                activeTabKind = ChannelKind.SERIES,
                isFavoritesTab = false,
                activeGroup = "ALL",
                seriesEpisodes = listOf(ep1, ep2),
                hiddenChannelIds = setOf("series-7-s1-e2"),
            ),
        )
        // Hiding the parent series removes all its episodes.
        assertEquals(
            listOf(ep1.channel),
            PlayerChannels.forPlayer(
                allChannels = listOf(series),
                favorites = emptySet(),
                activeChannel = ep1.channel,
                activeTabKind = ChannelKind.SERIES,
                isFavoritesTab = false,
                activeGroup = "ALL",
                seriesEpisodes = listOf(ep1, ep2),
                hiddenChannelIds = setOf("series-7"),
            ),
        )
    }

    @Test
    fun sameTargetDistinguishesProvidersByListIdAndTreatsNullAsWildcard() {
        val a = PlaybackTarget("list-a", channel("1", "One"))
        val aOther = PlaybackTarget("list-b", channel("1", "One B"))
        val legacy = PlaybackTarget(null, channel("1", "One"))

        assertTrue(PlayerChannels.sameTarget(a, PlaybackTarget("list-a", channel("1", "Renamed"))))
        assertFalse(PlayerChannels.sameTarget(a, aOther))
        assertTrue(PlayerChannels.sameTarget(legacy, a))
        assertTrue(PlayerChannels.sameTarget(a, PlaybackTarget(null, channel("1", "One"))))
        assertFalse(PlayerChannels.sameTarget(a, PlaybackTarget("list-a", channel("2", "Two"))))
    }

    @Test
    fun targetIndexUsesCompositeIdentityAndKeepsDuplicateIdsApart() {
        val targets = listOf(
            PlaybackTarget("list-a", channel("1", "A1")),
            PlaybackTarget("list-b", channel("1", "B1")),
            PlaybackTarget("list-a", channel("2", "A2")),
        )
        assertEquals(0, PlayerChannels.targetIndex(targets, "list-a", "1"))
        assertEquals(1, PlayerChannels.targetIndex(targets, "list-b", "1"))
        assertEquals(-1, PlayerChannels.targetIndex(targets, "list-c", "1"))
        assertEquals(2, PlayerChannels.targetIndex(targets, PlaybackTarget("list-a", channel("2", "X"))))
        // A null listId matches the first channel with that id.
        assertEquals(0, PlayerChannels.targetIndex(targets, null, "1"))
    }
}
