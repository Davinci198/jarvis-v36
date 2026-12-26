package com.jarvis.iptv.ui.player

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.CustomCategory
import com.jarvis.iptv.data.model.PlaybackTarget
import com.jarvis.iptv.data.model.ResolvedCategoryEntry
import com.jarvis.iptv.data.model.ResolvedCustomCategory
import com.jarvis.iptv.ui.channels.ChannelFilters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerPickerGroupsTest {
    private fun channel(
        id: String,
        name: String = "Channel $id",
        group: String? = null,
        kind: ChannelKind = ChannelKind.LIVE,
    ) = Channel(id = id, name = name, group = group, kind = kind)

    private fun entry(
        listId: String,
        channel: Channel?,
        active: Boolean = true,
    ) = ResolvedCategoryEntry(
        listId = listId,
        channelId = channel?.id ?: "missing",
        channel = channel,
        providerName = "Provider $listId",
        providerActive = active,
    )

    private fun category(
        id: String,
        name: String = id,
        createdAt: Long = 0L,
        entries: List<ResolvedCategoryEntry> = emptyList(),
    ) = ResolvedCustomCategory(
        category = CustomCategory(id = id, name = name, createdAt = createdAt, updatedAt = createdAt),
        entries = entries,
    )

    @Test
    fun groupIdsPutCustomGroupsFirstThenAllFavoritesAndProviderGroups() {
        val categories = listOf(
            category("old", "Old", createdAt = 10L),
            category("new", "New", createdAt = 20L),
        )
        val providerGroups = listOf(ChannelFilters.ALL, "News", "Sport", ChannelFilters.UNCATEGORIZED)

        assertEquals(
            listOf(
                PlayerPickerGroups.categoryGroupId("new"),
                PlayerPickerGroups.categoryGroupId("old"),
                ChannelFilters.ALL,
                PlayerPickerGroups.FAVORITES,
                "News",
                "Sport",
                ChannelFilters.UNCATEGORIZED,
            ),
            PlayerPickerGroups.groupIds(categories, providerGroups),
        )
    }

    @Test
    fun categoryScopeStillBrowsesGroupsAndSelectsTheCategoryGroup() {
        val categories = listOf(category("mix", "Mixed"))
        val groupIds = PlayerPickerGroups.groupIds(categories, listOf(ChannelFilters.ALL, "News"))

        assertTrue(PlayerPickerGroups.canBrowseGroups(ChannelKind.LIVE, groupIds))
        assertFalse(PlayerPickerGroups.canBrowseGroups(ChannelKind.VOD, groupIds))
        assertEquals(
            PlayerPickerGroups.categoryGroupId("mix"),
            PlayerPickerGroups.activeGroup(null, "mix"),
        )
        assertEquals("News", PlayerPickerGroups.activeGroup("News", "mix"))
        assertNull(PlayerPickerGroups.activeGroup(null, null))
    }

    @Test
    fun favoritesGroupKeepsOnlyFavoriteLiveTargets() {
        val one = PlaybackTarget("list-a", channel("1"))
        val two = PlaybackTarget("list-a", channel("2"))
        val targets = listOf(one, two)

        assertEquals(
            listOf(two),
            PlayerPickerGroups.targetsForGroup(
                group = PlayerPickerGroups.FAVORITES,
                currentLiveTargets = targets,
                favorites = setOf("2"),
                categories = emptyList(),
            ),
        )
        assertEquals(
            1,
            PlayerPickerGroups.groupCount(
                group = PlayerPickerGroups.FAVORITES,
                currentLiveTargets = targets,
                favorites = setOf("2"),
                categories = emptyList(),
            ),
        )
    }

    @Test
    fun categoryGroupShowsOnlyAvailableLiveEntries() {
        val live = channel("live", "Live", kind = ChannelKind.LIVE)
        val otherLive = channel("other-live", "Other live", kind = ChannelKind.LIVE)
        val vod = channel("vod", "Movie", kind = ChannelKind.VOD)
        val categories = listOf(
            category(
                id = "mix",
                entries = listOf(
                    entry("list-b", live),
                    entry("list-b", vod),
                    entry("list-c", otherLive, active = false),
                    entry("list-c", null),
                ),
            ),
        )
        val currentTargets = listOf(PlaybackTarget("list-a", channel("active")))

        assertEquals(
            listOf(PlaybackTarget("list-b", live)),
            PlayerPickerGroups.targetsForGroup(
                group = PlayerPickerGroups.categoryGroupId("mix"),
                currentLiveTargets = currentTargets,
                favorites = emptySet(),
                categories = categories,
            ),
        )
        assertEquals(
            emptyList<PlaybackTarget>(),
            PlayerPickerGroups.targetsForGroup(
                group = PlayerPickerGroups.categoryGroupId("empty"),
                currentLiveTargets = currentTargets,
                favorites = emptySet(),
                categories = categories,
            ),
        )
        assertEquals(
            emptyList<PlaybackTarget>(),
            PlayerPickerGroups.targetsForGroup(
                group = PlayerPickerGroups.FAVORITES,
                currentLiveTargets = currentTargets,
                favorites = emptySet(),
                categories = categories,
            ),
        )
    }

    @Test
    fun providerGroupKeepsFallbackWhenNoChannelMatches() {
        val news = PlaybackTarget("list-a", channel("1", group = "News"))
        val sport = PlaybackTarget("list-a", channel("2", group = "Sport"))
        val targets = listOf(news, sport)

        assertEquals(
            listOf(sport),
            PlayerPickerGroups.targetsForGroup(
                group = "Sport",
                currentLiveTargets = targets,
                favorites = emptySet(),
                categories = emptyList(),
            ),
        )
        assertEquals(
            targets,
            PlayerPickerGroups.targetsForGroup(
                group = "Missing",
                currentLiveTargets = targets,
                favorites = emptySet(),
                categories = emptyList(),
            ),
        )
        assertEquals(
            targets,
            PlayerPickerGroups.targetsForGroup(
                group = ChannelFilters.ALL,
                currentLiveTargets = targets,
                favorites = emptySet(),
                categories = emptyList(),
            ),
        )
    }
}
