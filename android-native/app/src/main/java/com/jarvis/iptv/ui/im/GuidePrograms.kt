package com.jarvis.iptv.ui.im

import com.jarvis.iptv.data.epg.EpgProgram
import com.jarvis.iptv.data.model.Channel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal object GuidePrograms {
    private const val DAY_MS = 24L * 60L * 60L * 1000L

    fun dayStartMs(nowMs: Long, timeZone: TimeZone = TimeZone.getDefault()): Long {
        val calendar = Calendar.getInstance(timeZone, Locale.US).apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return calendar.timeInMillis
    }

    fun dayLabel(
        dayStartMs: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        val format = SimpleDateFormat("EEE d MMM", locale)
        format.timeZone = timeZone
        return format.format(Date(dayStartMs))
    }

    fun programForSlot(
        programs: List<EpgProgram>,
        slotStartMs: Long,
        slotMs: Long,
    ): EpgProgram? {
        if (slotMs <= 0L) return null
        val slotEnd = slotStartMs + slotMs
        return programs.firstOrNull { it.startMs < slotEnd && it.endMs > slotStartMs }
    }

    fun catchupProgram(
        channel: Channel,
        programs: List<EpgProgram>,
        slotStartMs: Long,
        slotMs: Long,
        nowMs: Long,
    ): EpgProgram? {
        if (!channel.hasArchive) return null
        val program = programForSlot(programs, slotStartMs, slotMs) ?: return null
        if (program.endMs > nowMs) return null
        if (program.endMs <= program.startMs) return null
        val oldestMs = nowMs - channel.archiveDays.coerceAtLeast(1) * DAY_MS
        if (program.startMs < oldestMs) return null
        return program
    }

    fun archiveChannel(channel: Channel, program: EpgProgram): Channel = channel.copy(
        id = "${channel.id}-archive-${program.startMs}",
        name = "${channel.name} · ${program.title.take(60)}",
        archiveStartMs = program.startMs,
        archiveEndMs = program.endMs,
    )
}
