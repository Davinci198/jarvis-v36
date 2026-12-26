package com.jarvis.iptv.ui.im

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.CustomCategory
import com.jarvis.iptv.data.model.ResolvedCategoryEntry
import com.jarvis.iptv.data.model.ResolvedCustomCategory
import com.jarvis.iptv.ui.channels.ChannelFilters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImGroupDialogModelTest {
    private fun category(id: String, name: String, count: Int, createdAt: Long = 0L) = ResolvedCustomCategory(
        category = CustomCategory(id = id, name = name, createdAt = createdAt, updatedAt = createdAt),
        entries = (0 until count).map { index ->
            ResolvedCategoryEntry(
                listId = "list-a",
                channelId = "ch-$index",
                channel = Channel(id = "ch-$index", name = "Ch $index", kind = ChannelKind.LIVE),
                providerName = "Alpha",
                providerActive = true,
            )
        },
    )

    private val categories = listOf(category("cat-1", "Mix", 2))
    private val groups = listOf(ChannelFilters.ALL, "News", "Sport")

    @Test
    fun buildRowsSelectModeStartsWithCategoriesThenAllAndFavorites() {
        val rows = ImGroupDialogModel.buildRows(
            tab = ImGroupTab.LIVE,
            manage = false,
            allGroups = groups,
            visibleGroups = listOf("News", "Sport"),
            hiddenGroups = emptySet(),
            counts = mapOf("News" to 3, "Sport" to 1),
            allCount = 4,
            activeSelection = "News",
            categories = categories,
            favoriteCount = 5,
        )

        assertEquals(
            listOf(
                ImGroupRowAction.OpenCategory("cat-1"),
                ImGroupRowAction.CreateCategory,
                ImGroupRowAction.Manage,
                ImGroupRowAction.SelectAll,
                ImGroupRowAction.OpenFavorites,
                ImGroupRowAction.SelectGroup("News"),
                ImGroupRowAction.SelectGroup("Sport"),
            ),
            rows.map { it.action },
        )
        assertEquals("Mix", rows[0].categoryName)
        assertEquals(2, rows[0].count)
        assertEquals(4, rows[3].count)
        assertFalse(rows[3].selected)
        assertEquals(5, rows[4].count)
        assertTrue(rows[5].selected)
        assertEquals(3, rows[5].count)
        assertEquals(6, ImGroupDialogModel.initialIndex(rows, false, "Sport"))
        assertEquals(3, ImGroupDialogModel.initialIndex(rows, false, ChannelFilters.ALL))
        // Missing selection falls back to the "All" row.
        assertEquals(3, ImGroupDialogModel.initialIndex(rows, false, "Missing"))
    }

    @Test
    fun buildRowsOrdersNewestCategoryFirst() {
        val rows = ImGroupDialogModel.buildRows(
            tab = ImGroupTab.LIVE,
            manage = false,
            allGroups = groups,
            visibleGroups = listOf("News", "Sport"),
            hiddenGroups = emptySet(),
            counts = emptyMap(),
            allCount = 4,
            activeSelection = ChannelFilters.ALL,
            categories = listOf(
                category("older", "Older", 1, createdAt = 10L),
                category("newer", "Newer", 1, createdAt = 20L),
            ),
        )

        assertEquals(
            listOf(
                ImGroupRowAction.OpenCategory("newer"),
                ImGroupRowAction.OpenCategory("older"),
            ),
            rows.take(2).map { it.action },
        )
    }

    @Test
    fun buildRowsManageModeContainsDoneAllGroupsAndBulkActions() {
        val rows = ImGroupDialogModel.buildRows(
            tab = ImGroupTab.LIVE,
            manage = true,
            allGroups = groups,
            visibleGroups = listOf("News", "Sport"),
            hiddenGroups = setOf("Sport"),
            counts = mapOf("News" to 3, "Sport" to 1),
            allCount = 4,
            activeSelection = ChannelFilters.ALL,
            categories = categories,
        )

        assertEquals(
            listOf(
                ImGroupRowAction.Done,
                ImGroupRowAction.ToggleHidden("News"),
                ImGroupRowAction.ToggleHidden("Sport"),
                ImGroupRowAction.HideAll,
                ImGroupRowAction.ShowAll,
            ),
            rows.map { it.action },
        )
        assertFalse(rows[1].hidden)
        assertTrue(rows[2].hidden)
        assertEquals(0, ImGroupDialogModel.initialIndex(rows, true, "News"))
    }

    @Test
    fun activeSelectionFallsBackToAllWhenGroupMissingOrHidden() {
        assertEquals(ChannelFilters.ALL, ImGroupDialogModel.activeSelectionFor("", listOf("News")))
        assertEquals(ChannelFilters.ALL, ImGroupDialogModel.activeSelectionFor("Sport", listOf("News")))
        assertEquals("News", ImGroupDialogModel.activeSelectionFor(" News ", listOf("News")))
    }

    private fun rowsForTab(tab: ImGroupTab, manage: Boolean): List<ImGroupRow> =
        ImGroupDialogModel.buildRows(
            tab = tab,
            manage = manage,
            allGroups = groups,
            visibleGroups = listOf("News", "Sport"),
            hiddenGroups = setOf("Sport"),
            counts = mapOf("News" to 3, "Sport" to 1),
            allCount = 4,
            activeSelection = if (tab == ImGroupTab.MOVIES) "News" else ChannelFilters.ALL,
            categories = categories,
        )

    private fun activeForTab(tab: ImGroupTab): String =
        if (tab == ImGroupTab.MOVIES) "News" else ChannelFilters.ALL

    private fun key(state: ImGroupDialogState, key: ImGroupKey): ImGroupNavResult =
        ImGroupDialogModel.onKey(state, key, ::rowsForTab, ::activeForTab)

    @Test
    fun dpadMovesBetweenListTabsAndHeader() {
        val start = ImGroupDialogState(tab = ImGroupTab.LIVE)
        val toHeader = key(start.copy(index = 3), ImGroupKey.RIGHT)
        assertEquals(ImGroupZone.HEADER, toHeader.state.zone)
        assertEquals(3, toHeader.state.index)

        val backToList = key(toHeader.state, ImGroupKey.LEFT)
        assertEquals(ImGroupZone.LIST, backToList.state.zone)
        assertEquals(3, backToList.state.index)

        val toTabs = key(toHeader.state, ImGroupKey.DOWN)
        assertEquals(ImGroupZone.TABS, toTabs.state.zone)

        val nextTab = key(toTabs.state, ImGroupKey.RIGHT)
        assertEquals(ImGroupTab.MOVIES, nextTab.state.tab)
        assertTrue(nextTab.tabChanged)
        val prevTab = key(nextTab.state, ImGroupKey.LEFT)
        assertEquals(ImGroupTab.LIVE, prevTab.state.tab)

        val confirmTab = key(nextTab.state, ImGroupKey.CENTER)
        assertEquals(ImGroupZone.LIST, confirmTab.state.zone)
        // Movies has active group News in this fixture.
        assertEquals(rowsForTab(ImGroupTab.MOVIES, false).indexOfFirst {
            it.action == ImGroupRowAction.SelectGroup("News")
        }, confirmTab.state.index)

        val upFromFirst = key(start.copy(index = 0), ImGroupKey.UP)
        assertEquals(ImGroupZone.TABS, upFromFirst.state.zone)

        val downFromTabs = key(start.copy(zone = ImGroupZone.TABS), ImGroupKey.DOWN)
        assertEquals(ImGroupZone.LIST, downFromTabs.state.zone)
        assertEquals(3, downFromTabs.state.index)
    }

    @Test
    fun centerTogglesManageAndActivatesRows() {
        val start = ImGroupDialogState(tab = ImGroupTab.LIVE)
        val header = start.copy(zone = ImGroupZone.HEADER)
        val manage = key(header, ImGroupKey.CENTER)
        assertTrue(manage.state.manage)
        assertEquals(ImGroupZone.LIST, manage.state.zone)
        assertEquals(0, manage.state.index)

        val done = key(manage.state, ImGroupKey.CENTER)
        assertFalse(done.state.manage)
        assertEquals(ImGroupZone.LIST, done.state.zone)
        assertEquals(3, done.state.index)
        val manageRow = key(done.state.copy(index = 2), ImGroupKey.CENTER)
        assertTrue(manageRow.state.manage)
        assertEquals(0, manageRow.state.index)

        val selectRow = key(start.copy(index = 5), ImGroupKey.CENTER)
        assertEquals(ImGroupRowAction.SelectGroup("News"), selectRow.activate?.action)
        assertEquals(ImGroupZone.LIST, selectRow.state.zone)

        val categoryRow = key(start.copy(index = 0), ImGroupKey.CENTER)
        assertEquals(ImGroupRowAction.OpenCategory("cat-1"), categoryRow.activate?.action)

        val favoritesRow = key(start.copy(index = 4), ImGroupKey.CENTER)
        assertEquals(ImGroupRowAction.OpenFavorites, favoritesRow.activate?.action)

        val hiddenRow = key(
            start.copy(manage = true, index = 2),
            ImGroupKey.CENTER,
        )
        assertEquals(ImGroupRowAction.ToggleHidden("Sport"), hiddenRow.activate?.action)
    }

    @Test
    fun backExitsManageThenDismisses() {
        val start = ImGroupDialogState(tab = ImGroupTab.LIVE, manage = true, index = 2)
        val exit = key(start, ImGroupKey.BACK)
        assertFalse(exit.dismissed)
        assertFalse(exit.state.manage)
        assertEquals(ImGroupZone.LIST, exit.state.zone)
        assertEquals(3, exit.state.index)

        val dismiss = key(exit.state, ImGroupKey.BACK)
        assertTrue(dismiss.dismissed)
        assertNull(dismiss.activate)
    }
}
