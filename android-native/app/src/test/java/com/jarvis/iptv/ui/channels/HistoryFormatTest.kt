package com.jarvis.iptv.ui.channels

import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryFormatTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    @Test
    fun formatsRelativeHistoryTimes() {
        val now = 10 * day
        assertEquals("ACUM", formatHistoryTime(now - 30_000L, now))
        assertEquals("ACUM 5 MIN", formatHistoryTime(now - 5 * minute, now))
        assertEquals("ACUM 2 H", formatHistoryTime(now - 2 * hour, now))
        assertEquals("IERI", formatHistoryTime(now - 30 * hour, now))
        assertEquals("ACUM 3 ZILE", formatHistoryTime(now - 3 * day, now))
        assertEquals("ACUM", formatHistoryTime(now + 5 * minute, now))
    }
}
