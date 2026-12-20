package com.jarvis.iptv.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerOverlayTest {
    @Test
    fun subtitleFractionReturnsDefaultWithoutMeasurements() {
        assertEquals(
            PlayerOverlay.DEFAULT_SUBTITLE_FRACTION,
            PlayerOverlay.subtitleFraction(0, 1000, 0),
            0.001f,
        )
        assertEquals(
            PlayerOverlay.DEFAULT_SUBTITLE_FRACTION,
            PlayerOverlay.subtitleFraction(200, 0, 0),
            0.001f,
        )
    }

    @Test
    fun subtitleFractionLiftsSubtitlesAbovePanel() {
        assertEquals(0.24f, PlayerOverlay.subtitleFraction(200, 1000, 40), 0.001f)
        assertEquals(0.5f, PlayerOverlay.subtitleFraction(450, 900, 0), 0.001f)
    }

    @Test
    fun subtitleFractionIsClamped() {
        assertEquals(
            PlayerOverlay.DEFAULT_SUBTITLE_FRACTION,
            PlayerOverlay.subtitleFraction(10, 1000, 0),
            0.001f,
        )
        assertEquals(0.6f, PlayerOverlay.subtitleFraction(900, 1000, 100), 0.001f)
    }
}
