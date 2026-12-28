package com.jarvis.iptv.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeSettingsTest {
    @Test
    fun defaultsKeepOriginalBlueAccent() {
        assertEquals(AppAccent.BLUE, AppSettings().accentColor)
        assertEquals(0xFF3974F4, AppAccent.BLUE.accentArgb)
        assertEquals(0xFF2A4E9E, AppAccent.BLUE.dimArgb)
    }

    @Test
    fun offersSeveralDistinctPalettes() {
        assertTrue(AppAccent.entries.size >= 6)
        assertEquals(AppAccent.entries.size, AppAccent.entries.map { it.accentArgb }.toSet().size)
        assertEquals(AppAccent.entries.size, AppAccent.entries.map { it.dimArgb }.toSet().size)
        for (accent in AppAccent.entries) {
            assertEquals(accent, AppAccent.fromKey(accent.key))
            assertEquals(accent, AppAccent.fromKey(accent.key.lowercase()))
        }
        assertEquals(AppAccent.BLUE, AppAccent.fromKey(null))
        assertEquals(AppAccent.BLUE, AppAccent.fromKey("unknown"))
    }
}
