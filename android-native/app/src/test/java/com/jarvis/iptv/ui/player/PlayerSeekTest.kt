package com.jarvis.iptv.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerSeekTest {
    @Test
    fun seekTargetClampsWithinDuration() {
        assertEquals(0L, PlayerSeek.seekTarget(5_000L, -10_000L, 120_000L))
        assertEquals(20_000L, PlayerSeek.seekTarget(10_000L, 10_000L, 120_000L))
        assertEquals(120_000L, PlayerSeek.seekTarget(115_000L, 10_000L, 120_000L))
        assertEquals(0L, PlayerSeek.seekTarget(0L, -10_000L, 0L))
    }

    @Test
    fun seekTargetWithoutDurationNeverGoesNegative() {
        assertEquals(0L, PlayerSeek.seekTarget(3_000L, -10_000L, 0L))
        assertEquals(13_000L, PlayerSeek.seekTarget(3_000L, 10_000L, 0L))
    }

    @Test
    fun formatTimeHandlesMinutesAndHours() {
        assertEquals("00:00", PlayerSeek.formatTime(0L))
        assertEquals("00:09", PlayerSeek.formatTime(9_000L))
        assertEquals("01:05", PlayerSeek.formatTime(65_000L))
        assertEquals("1:01:05", PlayerSeek.formatTime(3_665_000L))
        assertEquals("00:00", PlayerSeek.formatTime(-500L))
    }

    @Test
    fun progressFractionIsClamped() {
        assertEquals(0f, PlayerSeek.progress(0L, 0L), 0.001f)
        assertEquals(0.5f, PlayerSeek.progress(60_000L, 120_000L), 0.001f)
        assertEquals(1f, PlayerSeek.progress(130_000L, 120_000L), 0.001f)
    }

    @Test
    fun positionAtMapsBarFractionToDuration() {
        assertEquals(60_000L, PlayerSeek.positionAt(0.5f, 120_000L))
        assertEquals(0L, PlayerSeek.positionAt(-0.2f, 120_000L))
        assertEquals(120_000L, PlayerSeek.positionAt(1.5f, 120_000L))
        assertEquals(0L, PlayerSeek.positionAt(0.5f, 0L))
    }
}
