package com.jarvis.iptv.ui.player

import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerArchiveDialogTest {
    private val utc = TimeZone.getTimeZone("UTC")

    private fun millis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(utc).apply {
            clear()
            set(year, month, day, hour, minute, 0)
        }.timeInMillis

    @Test
    fun dayStartAndSlotRangeUseLocalMidnight() {
        val now = millis(2026, Calendar.DECEMBER, 23, 14, 35)
        val todayStart = archiveDayStart(now, 0, utc)
        assertEquals(millis(2026, Calendar.DECEMBER, 23, 0, 0), todayStart)
        val yesterdayStart = archiveDayStart(now, 1, utc)
        assertEquals(millis(2026, Calendar.DECEMBER, 22, 0, 0), yesterdayStart)

        val (start, end) = archiveSlotRange(now, 0, 10, utc)
        assertEquals(millis(2026, Calendar.DECEMBER, 23, 10, 0), start)
        assertEquals(millis(2026, Calendar.DECEMBER, 23, 11, 0), end)

        val (currentStart, currentEnd) = archiveSlotRange(now, 0, 14, utc)
        assertEquals(millis(2026, Calendar.DECEMBER, 23, 14, 0), currentStart)
        assertEquals(now, currentEnd)

        val (pastStart, pastEnd) = archiveSlotRange(now, 1, 20, utc)
        assertEquals(millis(2026, Calendar.DECEMBER, 22, 20, 0), pastStart)
        assertEquals(millis(2026, Calendar.DECEMBER, 22, 21, 0), pastEnd)
    }

    @Test
    fun currentSlotClampsEndToNow() {
        val now = millis(2026, Calendar.DECEMBER, 23, 14, 35)
        val (start, end) = archiveSlotRange(now, 0, 14, utc)
        assertEquals(now, end)
        assertTrue(end > start)
        val (_, clampedSlot) = archiveSlotRange(now, 0, 99, utc)
        assertTrue(clampedSlot > now)
    }
}
