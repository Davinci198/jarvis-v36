package com.jarvis.iptv.ui.guide

import com.jarvis.iptv.data.epg.EpgProgram
import com.jarvis.iptv.data.epg.EpgState
import com.jarvis.iptv.data.epg.EpgStatus
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvGuideEpgStateTest {
    private val utc = TimeZone.getTimeZone("UTC")

    private fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(utc).apply {
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun channel(id: String = "live-1", name: String = "Pro TV HD") = Channel(
        id = id,
        name = name,
        url = "https://example.test/$id.m3u8",
        kind = ChannelKind.LIVE,
        tvgId = "pro.ro",
    )

    private fun program(title: String, start: Long, end: Long, desc: String? = null) =
        EpgProgram(startMs = start, endMs = end, title = title, description = desc)

    @Test
    fun currentAndNextProgramAndFormattedTexts() {
        val now = utcMillis(2026, Calendar.DECEMBER, 20, 18, 30)
        val current = program(
            "Știri",
            utcMillis(2026, Calendar.DECEMBER, 20, 18, 0),
            utcMillis(2026, Calendar.DECEMBER, 20, 19, 0),
            "Descriere",
        )
        val next = program(
            "Film",
            utcMillis(2026, Calendar.DECEMBER, 20, 19, 0),
            utcMillis(2026, Calendar.DECEMBER, 20, 20, 0),
        )
        val programs = listOf(current, next)
        val ch = channel()

        assertEquals(current, TvGuideState.currentProgram(programs, now))
        assertEquals(next, TvGuideState.nextProgram(programs, now))
        assertEquals("18:00–19:00", TvGuideState.formatRange(current, utc, Locale.US))
        assertEquals(
            "Știri · 18:00–19:00",
            TvGuideState.epgCellText(ch, programs, now, false, utc, Locale.US),
        )
        assertEquals("Descriere", TvGuideState.epgSecondaryText(programs, now, utc, Locale.US))
        assertEquals(
            "Următor: Film · 19:00–20:00",
            TvGuideState.epgNextText(programs, now, utc, Locale.US),
        )
    }

    @Test
    fun cellTextFallsBackToNextLoadingAndPlaceholder() {
        val now = utcMillis(2026, Calendar.DECEMBER, 20, 18, 30)
        val future = program(
            "Film",
            utcMillis(2026, Calendar.DECEMBER, 20, 19, 30),
            utcMillis(2026, Calendar.DECEMBER, 20, 21, 0),
        )
        val ch = channel()

        assertNull(TvGuideState.currentProgram(listOf(future), now))
        assertEquals(future, TvGuideState.nextProgram(listOf(future), now))
        assertEquals(
            "Următor: Film · 19:30",
            TvGuideState.epgCellText(ch, listOf(future), now, false, utc, Locale.US),
        )
        assertEquals(
            "Se încarcă EPG...",
            TvGuideState.epgCellText(ch, emptyList(), now, true, utc, Locale.US),
        )
        assertEquals(
            "Fără informații · Pro TV HD",
            TvGuideState.epgCellText(ch, emptyList(), now, false, utc, Locale.US),
        )
        assertEquals(TvGuideState.epgCellText(ch), TvGuideState.epgCellText(ch, emptyList(), now, false, utc, Locale.US))
    }

    @Test
    fun epgStateLooksUpProgramsAndLoadingByChannelId() {
        val ch = channel()
        val programs = listOf(program("Știri", 1000L, 2000L))
        val state = EpgState(
            sourceId = "src-1",
            status = EpgStatus.LOADING,
            channelPrograms = mapOf(ch.id to programs),
            loadingChannelIds = setOf("live-2"),
        )

        assertEquals(programs, state.programsFor(ch))
        assertTrue(state.programsFor(channel("missing")).isEmpty())
        assertTrue(state.programsFor(null).isEmpty())
        assertFalse(state.isLoadingFor(ch))
        assertTrue(state.isLoadingFor(channel("live-2")))
        assertTrue(state.isLoadingFor(channel("live-3")))
        assertTrue(EpgState(status = EpgStatus.LOADING).isLoadingFor(null))
        assertFalse(EpgState().isLoadingFor(null))
    }
}
