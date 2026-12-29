package com.jarvis.iptv.ui.im

import com.jarvis.iptv.data.epg.EpgProgram
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuideProgramsTest {
    private val hour = 3_600_000L

    private fun channel(archiveDays: Int = 3, cmd: String? = "cmd") = Channel(
        id = "live-1",
        name = "One",
        url = "",
        kind = ChannelKind.LIVE,
        streamId = "cmd",
        cmd = cmd,
        stalker = archiveDays > 0,
        archiveDays = archiveDays,
    )

    private fun program(start: Long, end: Long, title: String = "Show") =
        EpgProgram(startMs = start, endMs = end, title = title, description = "Desc")

    @Test
    fun programForSlotFindsOverlappingProgram() {
        val programs = listOf(
            program(0, hour, "A"),
            program(hour, hour * 2, "B"),
        )
        assertEquals("B", GuidePrograms.programForSlot(programs, hour + 5, hour)?.title)
        assertNull(GuidePrograms.programForSlot(programs, hour * 3, hour))
    }

    @Test
    fun catchupRequiresArchiveAndEndedProgramInsideWindow() {
        val now = hour * 10
        val ch = channel(archiveDays = 1)
        val oldStart = now - hour * 30
        val old = program(oldStart, oldStart + hour, "Old") // older than 24h window
        val recent = program(now - hour * 2, now - hour, "Recent")
        val live = program(now - hour, now + hour, "Live")

        assertNull(GuidePrograms.catchupProgram(ch, listOf(old), oldStart, hour, now))
        assertNull(GuidePrograms.catchupProgram(ch, listOf(live), now - hour, hour, now))
        assertEquals(
            "Recent",
            GuidePrograms.catchupProgram(ch, listOf(recent), now - hour * 2, hour, now)?.title,
        )
    }

    @Test
    fun catchupRejectsChannelWithoutArchive() {
        val now = hour * 10
        val noArchive = channel(archiveDays = 0, cmd = null)
        val recent = program(now - hour * 2, now - hour, "Recent")
        assertNull(GuidePrograms.catchupProgram(noArchive, listOf(recent), now - hour * 2, hour, now))
    }

    @Test
    fun archiveChannelKeepsSourceFieldsAndSetsInterval() {
        val ch = channel()
        val program = program(hour, hour * 2, "Film")
        val archive = GuidePrograms.archiveChannel(ch, program)
        assertEquals("${ch.id}-archive-$hour", archive.id)
        assertEquals(hour, archive.archiveStartMs)
        assertEquals(hour * 2, archive.archiveEndMs)
        assertEquals(ch.cmd, archive.cmd)
        assertEquals(ch.stalker, archive.stalker)
        assertEquals(true, archive.isArchivePlayback)
    }

    @Test
    fun dayStartAnchorsToLocalMidnight() {
        val zone = java.util.TimeZone.getTimeZone("Europe/Bucharest")
        val calendar = java.util.Calendar.getInstance(zone).apply {
            clear()
            set(2026, java.util.Calendar.DECEMBER, 21, 15, 45, 30)
        }
        val dayStart = GuidePrograms.dayStartMs(calendar.timeInMillis, zone)
        val expected = java.util.Calendar.getInstance(zone).apply {
            clear()
            set(2026, java.util.Calendar.DECEMBER, 21, 0, 0, 0)
        }.timeInMillis
        assertEquals(expected, dayStart)
        val nextDay = GuidePrograms.dayStartMs(expected + 30L * 60L * 60L * 1000L, zone)
        assertEquals(24L * 60L * 60L * 1000L, nextDay - dayStart)
    }
}
