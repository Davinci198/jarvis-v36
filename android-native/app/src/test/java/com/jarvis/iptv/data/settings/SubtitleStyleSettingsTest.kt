package com.jarvis.iptv.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleStyleSettingsTest {
    @Test
    fun appSettingsDefaultsMatchSubtitleDefaults() {
        val settings = AppSettings()
        assertEquals("white", settings.subtitleTextColor)
        assertTrue(settings.subtitleOutline)
        assertTrue(settings.subtitleBackground)
        assertEquals("normal", settings.subtitleVerticalPosition)
        assertEquals(SubtitleColor.WHITE, settings.subtitleColor)
        assertEquals(SubtitlePosition.NORMAL, settings.subtitlePosition)
    }

    @Test
    fun colorFromKeyAcceptsAllOptionsCaseInsensitiveAndNormalizesUnknown() {
        assertEquals(SubtitleColor.WHITE, SubtitleStyleSettings.color("white"))
        assertEquals(SubtitleColor.YELLOW, SubtitleStyleSettings.color(" YELLOW "))
        assertEquals(SubtitleColor.CYAN, SubtitleStyleSettings.color("Cyan"))
        assertEquals(SubtitleColor.GREEN, SubtitleStyleSettings.color("green"))
        assertEquals(SubtitleColor.ORANGE, SubtitleStyleSettings.color("orange"))
        assertEquals(SubtitleColor.WHITE, SubtitleStyleSettings.color("neon"))
        assertEquals(SubtitleColor.WHITE, SubtitleStyleSettings.color(""))
        assertEquals(SubtitleColor.WHITE, SubtitleStyleSettings.color(null))
        assertEquals("yellow", SubtitleStyleSettings.normalizeColorKey("YELLOW"))
        assertEquals("white", SubtitleStyleSettings.normalizeColorKey("bogus"))
    }

    @Test
    fun positionFromKeyAcceptsAllOptionsAndNormalizesUnknown() {
        assertEquals(SubtitlePosition.LOW, SubtitleStyleSettings.position("low"))
        assertEquals(SubtitlePosition.NORMAL, SubtitleStyleSettings.position(" Normal "))
        assertEquals(SubtitlePosition.HIGH, SubtitleStyleSettings.position("HIGH"))
        assertEquals(SubtitlePosition.NORMAL, SubtitleStyleSettings.position("ceiling"))
        assertEquals(SubtitlePosition.NORMAL, SubtitleStyleSettings.position(null))
        assertEquals("high", SubtitleStyleSettings.normalizePositionKey("High"))
        assertEquals("normal", SubtitleStyleSettings.normalizePositionKey("top-ish"))
    }

    @Test
    fun colorsAreDistinctArgbValues() {
        val colors = SubtitleColor.entries.map { it.argb }
        assertEquals(colors.size, colors.toSet().size)
        assertNotEquals(SubtitleColor.WHITE.argb, SubtitleColor.YELLOW.argb)
        assertNotEquals(SubtitleColor.CYAN.argb, SubtitleColor.GREEN.argb)
        assertEquals(0xFFFFEB3B.toInt(), SubtitleColor.YELLOW.argb)
    }

    @Test
    fun positionsOrderBottomPaddingFromLowToHigh() {
        assertTrue(SubtitlePosition.LOW.bottomPaddingFraction < SubtitlePosition.NORMAL.bottomPaddingFraction)
        assertTrue(SubtitlePosition.NORMAL.bottomPaddingFraction < SubtitlePosition.HIGH.bottomPaddingFraction)
        assertTrue(SubtitlePosition.HIGH.bottomPaddingFraction in 0f..1f)
        assertTrue(SubtitlePosition.LOW.overlayBottomPaddingDp < SubtitlePosition.NORMAL.overlayBottomPaddingDp)
        assertTrue(SubtitlePosition.NORMAL.overlayBottomPaddingDp < SubtitlePosition.HIGH.overlayBottomPaddingDp)
    }

    @Test
    fun backgroundArgbFollowsToggle() {
        assertEquals(SubtitleStyleSettings.BACKGROUND_ARGB, SubtitleStyleSettings.backgroundArgb(true))
        assertEquals(0, SubtitleStyleSettings.backgroundArgb(false))
    }

    @Test
    fun invalidStoredKeysFallBackViaComputedGetters() {
        val settings = AppSettings(
            subtitleTextColor = "magenta",
            subtitleVerticalPosition = "middle",
            subtitleOutline = false,
            subtitleBackground = false,
        )
        assertEquals(SubtitleColor.WHITE, settings.subtitleColor)
        assertEquals(SubtitlePosition.NORMAL, settings.subtitlePosition)
        assertFalse(settings.subtitleOutline)
        assertFalse(settings.subtitleBackground)
    }
}
