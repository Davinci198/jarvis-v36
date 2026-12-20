package com.jarvis.iptv.ui

import com.jarvis.iptv.ui.channels.ChannelFilters
import org.junit.Assert.assertEquals
import org.junit.Test

class PanelMenuActionsTest {
    @Test
    fun regularGroupMenuIncludesToggleHidden() {
        assertEquals(
            listOf(
                PanelMenuAction.OPEN,
                PanelMenuAction.TOGGLE_HIDDEN,
                PanelMenuAction.MULTI_SELECT,
                PanelMenuAction.HIDE_ALL,
                PanelMenuAction.SHOW_ALL,
                PanelMenuAction.CANCEL,
            ),
            panelMenuActions("News"),
        )
    }

    @Test
    fun allGroupMenuSkipsToggleHidden() {
        assertEquals(
            listOf(
                PanelMenuAction.OPEN,
                PanelMenuAction.MULTI_SELECT,
                PanelMenuAction.HIDE_ALL,
                PanelMenuAction.SHOW_ALL,
                PanelMenuAction.CANCEL,
            ),
            panelMenuActions(ChannelFilters.ALL),
        )
    }
}
