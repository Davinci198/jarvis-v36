package com.jarvis.iptv.data.epg

import com.jarvis.iptv.data.settings.EpgReminder

/** A single scheduled alarm derived from an [EpgReminder]. */
data class EpgReminderAlarm(
    val reminderId: String,
    val requestCode: Int,
    val triggerAtMs: Long,
    val autoStart: Boolean,
)

/**
 * Pure alarm planning for EPG reminders. Keeps timing and request-code rules unit-testable
 * without touching Android's AlarmManager.
 */
object EpgReminderPlanner {
    const val LEAD_MS = 5L * 60L * 1000L
    private const val MIN_DELAY_MS = 1000L

    /** Warning notification alarm: fires [LEAD_MS] before the program starts. */
    fun warningRequestCode(reminderId: String): Int = reminderId.hashCode()

    /** Auto-switch alarm: fires exactly at program start. Distinct from the warning code. */
    fun autoStartRequestCode(reminderId: String): Int = reminderId.hashCode() xor 0x5A5A5A5A

    fun warningTriggerAt(reminder: EpgReminder, nowMs: Long): Long =
        (reminder.startMs - LEAD_MS).coerceAtLeast(nowMs + MIN_DELAY_MS)

    fun autoStartTriggerAt(reminder: EpgReminder, nowMs: Long): Long =
        reminder.startMs.coerceAtLeast(nowMs + MIN_DELAY_MS)

    fun activeReminders(reminders: List<EpgReminder>, nowMs: Long): List<EpgReminder> =
        reminders.filter { it.startMs > nowMs }

    fun plan(
        reminders: List<EpgReminder>,
        nowMs: Long,
        autoSwitchOnReminder: Boolean,
    ): List<EpgReminderAlarm> {
        val active = activeReminders(reminders, nowMs)
        val alarms = mutableListOf<EpgReminderAlarm>()
        active.forEach { reminder ->
            alarms += EpgReminderAlarm(
                reminderId = reminder.id,
                requestCode = warningRequestCode(reminder.id),
                triggerAtMs = warningTriggerAt(reminder, nowMs),
                autoStart = false,
            )
        }
        if (autoSwitchOnReminder) {
            active.forEach { reminder ->
                alarms += EpgReminderAlarm(
                    reminderId = reminder.id,
                    requestCode = autoStartRequestCode(reminder.id),
                    triggerAtMs = autoStartTriggerAt(reminder, nowMs),
                    autoStart = true,
                )
            }
        }
        return alarms
    }
}
