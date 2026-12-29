package com.jarvis.iptv.ui.player

import com.jarvis.iptv.data.model.ActiveProviderChannels
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.CustomCategory
import com.jarvis.iptv.data.model.PlaybackTarget
import com.jarvis.iptv.data.model.ResolvedCategoryEntry
import com.jarvis.iptv.data.model.ResolvedCustomCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiScreenModelsTest {
    private fun channel(
        id: String,
        name: String = id,
        kind: ChannelKind = ChannelKind.LIVE,
        group: String? = null,
        archiveStartMs: Long? = null,
        archiveEndMs: Long? = null,
    ) = Channel(
        id = id,
        name = name,
        url = "https://example.test/$id.m3u8",
        group = group,
        kind = kind,
        archiveStartMs = archiveStartMs,
        archiveEndMs = archiveEndMs,
    )

    @Test
    fun volumesMuteOnlyInactivePane() {
        val primary = MultiScreenModels.volumesFor(MultiScreenPane.PRIMARY)
        assertEquals(1f, primary.primary, 0.001f)
        assertEquals(0f, primary.secondary, 0.001f)

        val secondary = MultiScreenModels.volumesFor(MultiScreenPane.SECONDARY)
        assertEquals(0f, secondary.primary, 0.001f)
        assertEquals(1f, secondary.secondary, 0.001f)
    }

    @Test
    fun toggleSwitchesPaneAndLayout() {
        assertEquals(MultiScreenPane.SECONDARY, MultiScreenModels.togglePane(MultiScreenPane.PRIMARY))
        assertEquals(MultiScreenPane.PRIMARY, MultiScreenModels.togglePane(MultiScreenPane.SECONDARY))
        assertEquals(MultiScreenLayout.OVERLAY, MultiScreenModels.nextLayout(MultiScreenLayout.SPLIT))
        assertEquals(MultiScreenLayout.SPLIT, MultiScreenModels.nextLayout(MultiScreenLayout.OVERLAY))
    }

    @Test
    fun splitAxisUsesRowOnLandscapeAndColumnOnPortrait() {
        assertEquals(MultiScreenSplitAxis.ROW, MultiScreenModels.splitAxis(1280f, 720f))
        assertEquals(MultiScreenSplitAxis.COLUMN, MultiScreenModels.splitAxis(360f, 800f))
        assertEquals(MultiScreenSplitAxis.COLUMN, MultiScreenModels.splitAxis(600f, 600f))
    }

    @Test
    fun validPairRequiresTwoDifferentLiveChannels() {
        val liveA = channel("a")
        val liveB = channel("b")
        val vod = channel("v", kind = ChannelKind.VOD)
        assertTrue(MultiScreenModels.isValidPair(liveA, liveB))
        assertFalse(MultiScreenModels.isValidPair(liveA, liveA))
        assertFalse(MultiScreenModels.isValidPair(liveA, vod))
        assertFalse(MultiScreenModels.isValidPair(vod, liveA))
        assertFalse(MultiScreenModels.isValidPair(null, liveB))
        assertFalse(MultiScreenModels.isValidPair(liveA, null))
    }

    @Test
    fun liveCandidatesFilterHiddenAndSortFavoritesFirst() {
        val channels = listOf(
            channel("z", name = "Zeta", group = "News"),
            channel("b", name = "Beta", group = "Sports"),
            channel("a", name = "Alpha", group = "News"),
            channel("fav", name = "Zulu", group = "Sports"),
            channel("hidden-id", name = "Hidden Id", group = "News"),
            channel("hidden-group", name = "Hidden Group", group = " Adult "),
            channel("current", name = "Current", group = "News"),
            channel("movie", name = "Movie", kind = ChannelKind.VOD, group = "News"),
            channel("archive", name = "Archive", group = "News", archiveStartMs = 1L, archiveEndMs = 2L),
        )

        val result = MultiScreenModels.liveCandidates(
            channels = channels,
            currentChannelId = "current",
            hiddenChannelIds = setOf("hidden-id"),
            hiddenLiveGroups = setOf("Adult", " "),
            favorites = setOf("fav"),
        )

        assertEquals(
            listOf("fav", "a", "b", "z"),
            result.map { it.id },
        )
    }

    @Test
    fun liveCandidatesEmptyWhenNoOtherLiveChannel() {
        val channels = listOf(channel("a"), channel("b", kind = ChannelKind.SERIES))
        val result = MultiScreenModels.liveCandidates(
            channels = channels,
            currentChannelId = "a",
            hiddenChannelIds = emptySet(),
            hiddenLiveGroups = emptySet(),
            favorites = emptySet(),
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun targetPairAllowsSameChannelIdFromDifferentProviders() {
        val fromA = PlaybackTarget("list-a", channel("same"))
        val fromA2 = PlaybackTarget("list-a", channel("same"))
        val fromB = PlaybackTarget("list-b", channel("same"))
        val otherB = PlaybackTarget("list-b", channel("other"))
        assertTrue(MultiScreenModels.isValidPair(fromA, fromB))
        assertFalse(MultiScreenModels.isValidPair(fromA, fromA2))
        assertTrue(MultiScreenModels.isValidPair(fromA, otherB))
        assertFalse(MultiScreenModels.isValidPair(null, fromB))
    }

    @Test
    fun crossProviderCandidatesIncludeSecondaryCacheWithCompositeKeys() {
        val primaryCurrent = channel("same", name = "Primary Current", group = "News")
        val primaryOther = channel("a", name = "Alpha", group = "News")
        val primaryHidden = channel("hidden", name = "Hidden")
        val primaryFavorite = channel("fav", name = "Fav", group = "News")
        val secondary = ActiveProviderChannels(
            listId = "list-b",
            providerName = "Beta",
            channels = listOf(
                channel("same", name = "Beta Same", group = "Sport"),
                channel("b", name = "Beta B", group = "HiddenGroup"),
                channel("b-fav", name = "Beta Fav", group = "Sport"),
                channel("b-hidden", name = "Beta Hidden", group = "Sport"),
            ),
            hiddenChannelIds = setOf("b-hidden"),
            hiddenLiveGroups = setOf("HiddenGroup"),
            favorites = setOf("b-fav"),
        )

        val result = MultiScreenModels.liveCandidatesAcrossProviders(
            primaryListId = "list-a",
            primaryProviderName = "Alpha",
            primaryChannels = listOf(primaryCurrent, primaryOther, primaryHidden, primaryFavorite),
            primaryHiddenChannelIds = setOf("hidden"),
            primaryHiddenLiveGroups = emptySet(),
            primaryFavorites = setOf("fav"),
            currentChannel = primaryCurrent,
            secondaryProviders = listOf(secondary),
        )

        assertEquals(
            listOf("list-a|fav", "list-a|a", "list-b|b-fav", "list-b|same"),
            result.map { it.key },
        )
        assertEquals(listOf("Alpha", "Alpha", "Beta", "Beta"), result.map { it.providerName })
        assertTrue(result[0].favorite)
        assertTrue(result[2].favorite)
        assertEquals("Beta Same", result.last().channel.name)
        assertEquals("list-b", result.last().toTarget().listId)

        val groups = MultiScreenModels.groupCandidatesByProvider(result)
        assertEquals(listOf("list-a", "list-b"), groups.map { it.providerKey })
        assertEquals(listOf("Alpha", "Beta"), groups.map { it.providerName })
        assertEquals(listOf("list-a|fav", "list-a|a"), groups[0].candidates.map { it.key })
        assertEquals(listOf("list-b|b-fav", "list-b|same"), groups[1].candidates.map { it.key })
    }

    @Test
    fun pickerGroupsIncludeSpecialListsFavoritesAndProviders() {
        val candidateA = channel("a", name = "A")
        val candidateFav = channel("fav", name = "Fav")
        val candidateB = channel("b", name = "B")
        val candidateB2 = channel("b2", name = "B2")
        val candidates = listOf(
            MultiScreenCandidate("list-a", "Alpha", candidateFav, favorite = true),
            MultiScreenCandidate("list-a", "Alpha", candidateA),
            MultiScreenCandidate("list-b", "Beta", candidateB, favorite = true),
            MultiScreenCandidate("list-b", "Beta", candidateB2),
        )
        val older = ResolvedCustomCategory(
            category = CustomCategory(id = "cat-old", name = "Old list", createdAt = 1L),
            entries = listOf(
                ResolvedCategoryEntry("list-a", "a", candidateA, "Alpha", providerActive = true),
                ResolvedCategoryEntry("list-b", "b", candidateB, "Beta", providerActive = true),
                ResolvedCategoryEntry("list-b", "missing", null, "Beta", providerActive = true),
            ),
        )
        val newer = ResolvedCustomCategory(
            category = CustomCategory(id = "cat-new", name = "New list", createdAt = 2L),
            entries = listOf(
                ResolvedCategoryEntry("list-a", "fav", candidateFav, "Alpha", providerActive = true),
                ResolvedCategoryEntry("list-b", "b2", candidateB2, "Beta", providerActive = false),
            ),
        )

        val groups = MultiScreenModels.pickerGroups(candidates, listOf(older, newer))

        assertEquals(
            listOf(
                MultiScreenPickerGroupKind.CATEGORY,
                MultiScreenPickerGroupKind.CATEGORY,
                MultiScreenPickerGroupKind.FAVORITES,
                MultiScreenPickerGroupKind.PROVIDER,
                MultiScreenPickerGroupKind.PROVIDER,
            ),
            groups.map { it.kind },
        )
        assertEquals(listOf("New list", "Old list"), groups.take(2).map { it.categoryName })
        assertEquals(listOf("list-a|fav"), groups[0].candidates.map { it.key })
        assertEquals(listOf("list-a|a", "list-b|b"), groups[1].candidates.map { it.key })
        assertEquals(listOf("list-a|fav", "list-b|b"), groups[2].candidates.map { it.key })
        assertEquals(listOf("Alpha", "Beta"), groups.drop(3).map { it.providerName })
        assertEquals(
            listOf("list-a|fav", "list-a|a"),
            groups[3].candidates.map { it.key },
        )
        assertEquals(
            listOf("list-b|b", "list-b|b2"),
            groups[4].candidates.map { it.key },
        )
    }

    @Test
    fun zapChannelsFilterHiddenAndCycleWithinProviderSkippingOtherPane() {
        val channels = listOf(
            channel("a"),
            channel("b"),
            channel("c"),
            channel("hidden"),
            channel("adult", group = "Adult"),
            channel("series", kind = ChannelKind.SERIES),
            channel("archive", archiveStartMs = 1L, archiveEndMs = 2L),
        )
        val zappable = MultiScreenModels.zapChannels(
            channels = channels,
            hiddenChannelIds = setOf("hidden"),
            hiddenLiveGroups = setOf("Adult"),
        )
        assertEquals(listOf("a", "b", "c"), zappable.map { it.id })

        val fromA = PlaybackTarget("list-a", zappable[0])
        val otherSameProvider = PlaybackTarget("list-a", zappable[1])
        val otherProvider = PlaybackTarget("list-b", zappable[1])
        assertEquals("c", MultiScreenModels.nextZapTarget(fromA, zappable, otherSameProvider, 1)?.channel?.id)
        assertEquals("b", MultiScreenModels.nextZapTarget(fromA, zappable, otherProvider, 1)?.channel?.id)
        assertEquals("c", MultiScreenModels.nextZapTarget(fromA, zappable, null, -1)?.channel?.id)
        assertEquals(
            "a",
            MultiScreenModels.nextZapTarget(
                PlaybackTarget("list-a", zappable[2]),
                zappable,
                null,
                1,
            )?.channel?.id,
        )
        assertEquals(
            "list-a",
            MultiScreenModels.nextZapTarget(fromA, zappable, null, 1)?.listId,
        )
        assertNull(MultiScreenModels.nextZapTarget(fromA, listOf(zappable[0]), null, 1))
    }
}
