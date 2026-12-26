package com.jarvis.iptv.ui.im

import org.junit.Assert.assertEquals
import org.junit.Test

class ImCenterHoldTest {
    @Test
    fun shortPressReportsTapOnRelease() {
        val hold = ImCenterHold(550L)
        assertEquals(ImHoldEvent.CONSUMED, hold.onDown(1000L, 0))
        assertEquals(ImHoldEvent.CONSUMED, hold.onDown(1200L, 1))
        assertEquals(ImHoldEvent.TAP, hold.onUp(1400L))
    }

    @Test
    fun repeatAfterThresholdReportsLongPressOnce() {
        val hold = ImCenterHold(550L)
        assertEquals(ImHoldEvent.CONSUMED, hold.onDown(1000L, 0))
        assertEquals(ImHoldEvent.CONSUMED, hold.onDown(1400L, 1))
        assertEquals(ImHoldEvent.LONG_PRESS, hold.onDown(1600L, 2))
        assertEquals(ImHoldEvent.CONSUMED, hold.onDown(1700L, 3))
        assertEquals(ImHoldEvent.CONSUMED, hold.onUp(1800L))
        // State was reset, so a stray key-up is ignored.
        assertEquals(ImHoldEvent.NONE, hold.onUp(1900L))
    }

    @Test
    fun holdingWithoutRepeatReportsLongPressOnRelease() {
        val hold = ImCenterHold(550L)
        assertEquals(ImHoldEvent.CONSUMED, hold.onDown(1000L, 0))
        assertEquals(ImHoldEvent.LONG_PRESS, hold.onUp(1600L))
    }

    @Test
    fun strayReleaseWithoutDownIsIgnored() {
        val hold = ImCenterHold()
        assertEquals(ImHoldEvent.NONE, hold.onUp(100L))
    }

    @Test
    fun resetClearsHeldKey() {
        val hold = ImCenterHold(550L)
        hold.onDown(1000L, 0)
        hold.reset()
        assertEquals(ImHoldEvent.NONE, hold.onUp(2000L))
    }
}
