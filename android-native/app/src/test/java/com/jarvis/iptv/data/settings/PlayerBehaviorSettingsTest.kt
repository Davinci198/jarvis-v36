package com.jarvis.iptv.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerBehaviorSettingsTest {
    @Test
    fun recentChannelsLimitChoicesAndDefault() {
        assertEquals(listOf(5, 10, 20, 30), RecentChannels.LIMIT_CHOICES)
        assertEquals(30, RecentChannels.DEFAULT_LIMIT)
        RecentChannels.LIMIT_CHOICES.forEach { limit ->
            assertEquals(limit, RecentChannels.normalize(limit))
        }
    }

    @Test
    fun recentChannelsInvalidLimitFallsBackToDefault() {
        assertEquals(30, RecentChannels.normalize(0))
        assertEquals(30, RecentChannels.normalize(7))
        assertEquals(30, RecentChannels.normalize(-5))
        assertEquals(30, RecentChannels.normalize(100))
    }

    @Test
    fun sleepTimerChoicesIncludeOffAndAllPresets() {
        assertEquals(listOf(0, 15, 30, 60, 120, 180), SleepTimer.CHOICE_MINUTES)
    }

    @Test
    fun sleepTimerDeadlineUsesMinutesAndZeroClears() {
        assertEquals(0L, SleepTimer.deadlineFrom(nowMs = 1_000L, minutes = 0))
        assertEquals(0L, SleepTimer.deadlineFrom(nowMs = 1_000L, minutes = -15))
        assertEquals(1_000L + 15 * 60_000L, SleepTimer.deadlineFrom(1_000L, 15))
        assertEquals(1_000L + 180 * 60_000L, SleepTimer.deadlineFrom(1_000L, 180))
    }

    @Test
    fun sleepTimerRemainingClampsAndWarnsAtSixtySeconds() {
        val deadline = 600_000L
        assertEquals(600_000L, SleepTimer.remainingMs(deadline, 0L))
        assertEquals(60_000L, SleepTimer.remainingMs(deadline, 540_000L))
        assertEquals(0L, SleepTimer.remainingMs(deadline, 700_000L))
        assertEquals(0L, SleepTimer.remainingMs(0L, 123L))

        assertFalse(SleepTimer.isWarning(0L, 0L))
        assertFalse(SleepTimer.isWarning(deadline, 0L))
        assertFalse(SleepTimer.isWarning(deadline, 539_999L))
        assertTrue(SleepTimer.isWarning(deadline, 540_000L))
        assertTrue(SleepTimer.isWarning(deadline, 599_999L))
        assertFalse(SleepTimer.isWarning(deadline, 600_000L))
        assertFalse(SleepTimer.isWarning(deadline, 700_000L))
    }

    @Test
    fun sleepTimerWarningSecondsRoundUp() {
        assertEquals(60, SleepTimer.warningSeconds(60_000L))
        assertEquals(60, SleepTimer.warningSeconds(59_001L))
        assertEquals(59, SleepTimer.warningSeconds(58_001L))
        assertEquals(1, SleepTimer.warningSeconds(1L))
        assertEquals(0, SleepTimer.warningSeconds(0L))
        assertEquals(0, SleepTimer.warningSeconds(-5L))
    }

    @Test
    fun sleepTimerHudMinutesRoundUp() {
        assertEquals(0, SleepTimer.hudMinutes(0L))
        assertEquals(1, SleepTimer.hudMinutes(1L))
        assertEquals(15, SleepTimer.hudMinutes(15 * 60_000L))
        assertEquals(16, SleepTimer.hudMinutes(15 * 60_000L + 1L))
        assertEquals(180, SleepTimer.hudMinutes(180 * 60_000L))
    }

    @Test
    fun sleepTimerFormatsRemainingAsClock() {
        assertEquals("15:00", SleepTimer.formatRemaining(15 * 60_000L))
        assertEquals("1:00", SleepTimer.formatRemaining(59_001L))
        assertEquals("0:59", SleepTimer.formatRemaining(58_001L))
        assertEquals("0:01", SleepTimer.formatRemaining(1L))
        assertEquals("2:00:00", SleepTimer.formatRemaining(120 * 60_000L))
        assertEquals("3:00:00", SleepTimer.formatRemaining(180 * 60_000L))
        assertEquals("0:00", SleepTimer.formatRemaining(0L))
    }
}
