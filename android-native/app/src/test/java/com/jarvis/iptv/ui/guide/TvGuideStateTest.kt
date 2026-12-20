package com.jarvis.iptv.ui.guide

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class TvGuideStateTest {
    private val utc = TimeZone.getTimeZone("UTC")

    private fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(utc).apply {
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Test
    fun timelineStartsWithNowThenNextHalfHourSlots() {
        val now = utcMillis(2026, Calendar.DECEMBER, 20, 18, 10)

        assertEquals(
            listOf("ACUM ÎN DIRECT", "18:30", "19:00", "19:30", "20:00"),
            TvGuideState.timelineLabels(now, utc, Locale.US),
        )
    }

    @Test
    fun timelineOnBoundaryStartsAtNextHalfHour() {
        val now = utcMillis(2026, Calendar.DECEMBER, 20, 18, 30)

        assertEquals(
            listOf("ACUM ÎN DIRECT", "19:00", "19:30", "20:00", "20:30"),
            TvGuideState.timelineLabels(now, utc, Locale.US),
        )
    }

    @Test
    fun clockAndDateUseRequestedZoneAndLocale() {
        val now = utcMillis(2026, Calendar.DECEMBER, 20, 18, 5)

        assertEquals("18:05", TvGuideState.formatClock(now, utc, Locale.US))
        assertEquals("Sun, 20 Dec 2026", TvGuideState.formatGuideDate(now, utc, Locale.US))
    }

    @Test
    fun resolveGroupKeepsSelectedOrFallsBackToAll() {
        val groups = listOf("ALL", "Romania", "News")

        assertEquals("News", TvGuideState.resolveGroup("News", groups))
        assertEquals("ALL", TvGuideState.resolveGroup("Missing", groups))
        assertEquals("ALL", TvGuideState.resolveGroup("ALL", emptyList()))
    }

    @Test
    fun resolveFocusIndexPrefersRememberedThenCurrentThenFirst() {
        val channels = listOf(
            channel("live-1"),
            channel("live-2"),
            channel("live-3"),
        )

        assertEquals(2, TvGuideState.resolveFocusIndex(channels, "live-3", "live-2"))
        assertEquals(1, TvGuideState.resolveFocusIndex(channels, "missing", "live-2"))
        assertEquals(0, TvGuideState.resolveFocusIndex(channels, null, null))
        assertEquals(-1, TvGuideState.resolveFocusIndex(emptyList(), "live-1", "live-2"))
    }

    @Test
    fun epgCellTextShowsPlaceholderWithChannelName() {
        val channel = channel("live-1", name = "Pro TV HD")

        assertEquals("Fără informații · Pro TV HD", TvGuideState.epgCellText(channel))
    }

    private fun channel(id: String, name: String = "Channel $id"): Channel = Channel(
        id = id,
        name = name,
        url = "https://example.test/$id.m3u8",
        group = "Romania",
        kind = ChannelKind.LIVE,
    )
}
