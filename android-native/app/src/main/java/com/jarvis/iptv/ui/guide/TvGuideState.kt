package com.jarvis.iptv.ui.guide

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.ui.channels.ChannelFilters
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal object TvGuideState {
    const val NOW_LABEL = "ACUM ÎN DIRECT"
    const val EPG_EMPTY = "Fără informații"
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
}
