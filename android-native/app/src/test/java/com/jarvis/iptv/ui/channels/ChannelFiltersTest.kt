package com.jarvis.iptv.ui.channels

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelFiltersTest {
    private fun channel(
        id: String,
        name: String,
        kind: ChannelKind,
        group: String? = null,
    ) = Channel(
        id = id,
        name = name,
        url = "https://example.test/$id.m3u8",
        group = group,
        kind = kind,
    )

    @Test
    fun favoritesTabShowsOnlyFavoritedLiveVodSeries() {
        val live = channel("live-1", "ProTV HD", ChannelKind.LIVE, "News")
        val vod = channel("vod-1", "PRO Cinema", ChannelKind.VOD, "Movies")
        val series = channel("series-1", "Dark", ChannelKind.SERIES, "Drama")
        val channels = listOf(live, vod, series)
        val favorites = setOf(live.id, vod.id)

        // FAVS tab (kind == null) keeps favorited channels of every kind.
        assertEquals(
            listOf(live, vod),
            ChannelFilters.forTab(channels, null, favorites),
        )
        // Kind tabs restrict to the requested kind regardless of favorites.
        assertEquals(
            listOf(live),
            ChannelFilters.forTab(channels, ChannelKind.LIVE, favorites),
        )
        assertEquals(
            listOf(vod),
            ChannelFilters.forTab(channels, ChannelKind.VOD, favorites),
        )
        assertEquals(
            listOf(series),
            ChannelFilters.forTab(channels, ChannelKind.SERIES, favorites),
        )
        // A non-favorited live channel is not shown in FAVS.
        val otherLive = channel("live-2", "Antena 1", ChannelKind.LIVE, "News")
        assertEquals(
            listOf(live, vod),
            ChannelFilters.forTab(listOf(live, vod, series, otherLive), null, favorites),
        )
    }

    @Test
    fun favoritesTabMergesOffListFavoriteSnapshotsOnlyForFavoritesTab() {
        val live = channel("live-1", "ProTV HD", ChannelKind.LIVE, "News")
        val offListSeries = Channel(
            id = "stalker-series-3673:3673",
            name = "Charmed",
            kind = ChannelKind.SERIES,
            group = "Drama",
            year = 2018,
            seriesId = "3673:3673",
            stalker = true,
        )
        val favorites = setOf(live.id, offListSeries.id)

        assertEquals(
            listOf(live, offListSeries),
            ChannelFilters.forTab(
                channels = listOf(live),
                kind = null,
                favorites = favorites,
                favoriteChannels = listOf(offListSeries),
            ),
        )
        assertEquals(
            listOf(offListSeries),
            ChannelFilters.forTab(
                channels = listOf(live),
                kind = null,
                favorites = favorites,
                hidden = setOf(live.id),
                favoriteChannels = listOf(offListSeries),
            ),
        )
        assertEquals(
            listOf(live),
            ChannelFilters.forTab(
                channels = listOf(live),
                kind = null,
                favorites = favorites,
                hidden = setOf(offListSeries.id),
                favoriteChannels = listOf(offListSeries),
            ),
        )
        assertTrue(
            ChannelFilters.forTab(
                channels = listOf(live),
                kind = ChannelKind.SERIES,
                favorites = favorites,
                favoriteChannels = listOf(offListSeries),
            ).isEmpty(),
        )
        // Snapshots whose id is no longer favorited are ignored.
        assertTrue(
            ChannelFilters.forTab(
                channels = emptyList(),
                kind = null,
                favorites = emptySet(),
                favoriteChannels = listOf(offListSeries),
            ).isEmpty(),
        )
        // A channel already present in the list is not duplicated from the snapshot.
        assertEquals(
            listOf(offListSeries),
            ChannelFilters.forTab(
                channels = listOf(offListSeries),
                kind = null,
                favorites = setOf(offListSeries.id),
                favoriteChannels = listOf(offListSeries),
            ),
        )
    }

    @Test
    fun filterIsCaseInsensitiveAndAppliesGroup() {
        val proTv = channel("1", "ProTV HD", ChannelKind.LIVE, "News")
        val proCinema = channel("2", "PRO Cinema", ChannelKind.VOD, "Movies")
        val otherNews = channel("3", "BBC News", ChannelKind.LIVE, "News")
        val channels = listOf(proTv, proCinema, otherNews)

        assertEquals(
            listOf(proTv, proCinema),
            ChannelFilters.filter(channels, search = "pro", group = "ALL"),
        )
        assertEquals(
            listOf(proTv),
            ChannelFilters.filter(channels, search = "pro", group = "News"),
        )
        assertEquals(
            listOf(proTv, otherNews),
            ChannelFilters.filter(channels, search = "  ", group = "News"),
        )
        assertEquals(
            emptyList<Channel>(),
            ChannelFilters.filter(channels, search = "nothing", group = "ALL"),
        )
    }

    @Test
    fun groupsKeepsProviderOrderAndMarksUncategorized() {
        val channels = listOf(
            channel("1", "One", ChannelKind.LIVE, "Romania "),
            channel("2", "Two", ChannelKind.LIVE, "News"),
            channel("3", "Three", ChannelKind.LIVE, "Movies"),
            channel("4", "Four", ChannelKind.LIVE, null),
            channel("5", "Five", ChannelKind.LIVE, "Romania"),
            channel("6", "Six", ChannelKind.LIVE, "  "),
        )

        assertEquals(
            listOf("ALL", "Movies", "Romania", "News", "UNCATEGORIZED"),
            ChannelFilters.groups(channels, providerOrder = listOf("Movies", "Romania", "News")),
        )
        assertEquals(listOf("ALL"), ChannelFilters.groups(emptyList()))
        assertEquals(
            listOf("ALL", "Romania", "News"),
            ChannelFilters.groups(
                channels,
                providerOrder = listOf("Movies", "Romania", "News"),
                hidden = setOf(" Movies ", "UNCATEGORIZED"),
            ),
        )
        assertEquals(
            listOf("ALL"),
            ChannelFilters.groups(
                channels,
                providerOrder = listOf("Movies", "Romania", "News"),
                hidden = setOf("Movies", "Romania", "News", "UNCATEGORIZED"),
            ),
        )
    }

    @Test
    fun filterMatchesTrimmedGroupsAndUncategorized() {
        val roman = channel("1", "One", ChannelKind.LIVE, "Romania ")
        val news = channel("2", "Two", ChannelKind.LIVE, "News")
        val uncategorized = channel("3", "Three", ChannelKind.LIVE, null)
        val channels = listOf(roman, news, uncategorized)

        assertEquals(listOf(roman), ChannelFilters.filter(channels, "", "Romania"))
        assertEquals(listOf(uncategorized), ChannelFilters.filter(channels, "", "UNCATEGORIZED"))
        assertEquals(listOf(roman, news, uncategorized), ChannelFilters.filter(channels, "", "ALL"))
    }

    @Test
    fun groupCountsNormalizesWhitespaceAndBlankGroups() {
        val channels = listOf(
            channel("1", "One", ChannelKind.LIVE, "Romania "),
            channel("2", "Two", ChannelKind.LIVE, "Romania"),
            channel("3", "Three", ChannelKind.LIVE, null),
        )

        assertEquals(
            mapOf("Romania" to 2, "UNCATEGORIZED" to 1),
            ChannelFilters.groupCounts(channels),
        )
    }

    @Test
    fun orderedGroupNamesUsesProviderOrderThenAppendsMissingGroups() {
        val channels = listOf(
            channel("1", "One", ChannelKind.LIVE, "B "),
            channel("2", "Two", ChannelKind.LIVE, "A"),
            channel("3", "Three", ChannelKind.LIVE, "C"),
            channel("4", "Four", ChannelKind.LIVE, "A"),
        )

        assertEquals(
            listOf("C", "A", "B"),
            ChannelFilters.groupNames(channels, providerOrder = listOf("C", "Missing", "A")),
        )
    }

    @Test
    fun forTabAndFilterExcludeHiddenChannels() {
        val live = channel("live-1", "ProTV", ChannelKind.LIVE, "News")
        val hidden = channel("live-2", "Hidden", ChannelKind.LIVE, "News")
        val vod = channel("vod-1", "Film", ChannelKind.VOD, "Movies")
        val channels = listOf(live, hidden, vod)

        assertEquals(
            listOf(live),
            ChannelFilters.forTab(channels, ChannelKind.LIVE, setOf(live.id, hidden.id), hidden = setOf(hidden.id)),
        )
        assertEquals(
            listOf(live),
            ChannelFilters.forTab(channels, null, setOf(live.id, hidden.id), hidden = setOf(hidden.id)),
        )
        assertEquals(
            listOf(live, vod),
            ChannelFilters.filter(channels, search = "", group = "ALL", hidden = setOf(hidden.id)),
        )
    }
}
