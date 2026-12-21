package com.jarvis.iptv.ui.guide

import com.jarvis.iptv.data.epg.EpgProgram
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.ui.channels.ChannelFilters
import com.jarvis.iptv.util.AppMessages
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal object TvGuideState {
    val NOW_LABEL: String
        get() = AppMessages.t("NOW LIVE", "ACUM ÎN DIRECT")
    val EPG_EMPTY: String
        get() = AppMessages.t("No information", "Fără informații")
    const val SLOT_MINUTES = 30
    const val VISIBLE_SLOTS = 4

    fun timelineLabels(
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.US,
    ): List<String> {
        val cursor = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val minute = cursor.get(Calendar.MINUTE)
        val addMinutes = if (minute < SLOT_MINUTES) SLOT_MINUTES - minute else 60 - minute
        cursor.add(Calendar.MINUTE, addMinutes)
        val formatter = SimpleDateFormat("HH:mm", locale).apply {
            this.timeZone = timeZone
        }
        return buildList {
            add(NOW_LABEL)
            repeat(VISIBLE_SLOTS) {
                add(formatter.format(cursor.time))
                cursor.add(Calendar.MINUTE, SLOT_MINUTES)
            }
        }
    }

    fun formatClock(
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.US,
    ): String = SimpleDateFormat("HH:mm", locale).apply {
        this.timeZone = timeZone
    }.format(Date(nowMillis))

    fun formatGuideDate(
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.US,
    ): String = SimpleDateFormat("EEE, d MMM yyyy", locale).apply {
        this.timeZone = timeZone
    }.format(Date(nowMillis))

    fun resolveGroup(selected: String, groups: List<String>): String =
        if (selected in groups) selected else ChannelFilters.ALL

    fun resolveFocusIndex(
        channels: List<Channel>,
        rememberedId: String?,
        currentId: String?,
    ): Int {
        val remembered = rememberedId?.let { id -> channels.indexOfFirst { it.id == id } } ?: -1
        if (remembered >= 0) return remembered
        val current = currentId?.let { id -> channels.indexOfFirst { it.id == id } } ?: -1
        if (current >= 0) return current
        return if (channels.isNotEmpty()) 0 else -1
    }

    fun epgCellText(channel: Channel): String = "$EPG_EMPTY · ${channel.name}"

    fun currentProgram(programs: List<EpgProgram>, nowMs: Long): EpgProgram? =
        programs.firstOrNull { nowMs >= it.startMs && nowMs < it.endMs }

    fun nextProgram(programs: List<EpgProgram>, nowMs: Long): EpgProgram? =
        programs.filter { it.startMs > nowMs }.minByOrNull { it.startMs }

    fun formatRange(
        program: EpgProgram,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.US,
    ): String = "${formatClock(program.startMs, timeZone, locale)}–" +
        formatClock(program.endMs, timeZone, locale)

    fun epgCellText(
        channel: Channel,
        programs: List<EpgProgram>,
        nowMs: Long,
        loading: Boolean = false,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.US,
    ): String {
        val current = currentProgram(programs, nowMs)
        if (current != null) return "${current.title} · ${formatRange(current, timeZone, locale)}"
        val next = nextProgram(programs, nowMs)
        if (next != null) return AppMessages.t("Next: ", "Următor: ") + "${next.title} · ${formatClock(next.startMs, timeZone, locale)}"
        if (loading) return AppMessages.t("Loading EPG...", "Se încarcă EPG...")
        return epgCellText(channel)
    }

    fun epgSecondaryText(
        programs: List<EpgProgram>,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.US,
    ): String? {
        val current = currentProgram(programs, nowMs)
        val description = current?.description?.trim()?.takeIf { it.isNotEmpty() }
        if (description != null) return description
        return epgNextText(programs, nowMs, timeZone, locale)
    }

    fun epgNextText(
        programs: List<EpgProgram>,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.US,
    ): String? = nextProgram(programs, nowMs)?.let { next ->
        AppMessages.t("Next: ", "Următor: ") + "${next.title} · ${formatRange(next, timeZone, locale)}"
    }
}
