package com.jarvis.iptv.ui.im

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImBrowseGridScrollTest {
    @Test
    fun partiallyVisibleSecondRowScrollsToThatRowNotTheRowAbove() {
        assertEquals(5, browseGridScrollTarget(gridIndex = 5, columns = 5, focusedFullyVisible = false))
        assertEquals(5, browseGridScrollTarget(gridIndex = 8, columns = 5, focusedFullyVisible = false))
    }

    @Test
    fun deeperRowsScrollToTheirOwnFirstItem() {
        assertEquals(10, browseGridScrollTarget(gridIndex = 12, columns = 5, focusedFullyVisible = false))
        assertEquals(0, browseGridScrollTarget(gridIndex = 2, columns = 5, focusedFullyVisible = false))
    }

    @Test
    fun fullyVisibleCardDoesNotScroll() {
        assertNull(browseGridScrollTarget(gridIndex = 3, columns = 5, focusedFullyVisible = true))
    }

    @Test
    fun invalidInputsProduceNoScroll() {
        assertNull(browseGridScrollTarget(gridIndex = 0, columns = 0, focusedFullyVisible = false))
        assertNull(browseGridScrollTarget(gridIndex = -1, columns = 5, focusedFullyVisible = false))
    }
}
