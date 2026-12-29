package com.jarvis.iptv.data.epg

import com.jarvis.iptv.data.settings.AppSettings
import com.jarvis.iptv.data.settings.EpgReminder
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpgReminderPlannerTest {
    private fun reminder(
        id: String = "r1",
        startMs: Long = 1_800_000_000_000L,
        listId: String? = "list-a",
    ) = EpgReminder(
        id = id,
        channelId = "ch1",
        channelName = "One",
        programTitle = "Film",
        startMs = startMs,
        listId = listId,
    )

    @Test
    fun warningAlarmFiresFiveMinutesBeforeStart() {
        val now = 1_000_000L
        val item = reminder(startMs = now + 600_000L)
        val alarms = EpgReminderPlanner.plan(listOf(item), now, autoSwitchOnReminder = false)

        assertEquals(1, alarms.size)
        val warning = alarms.single()
        assertFalse(warning.autoStart)
        assertEquals(item.startMs - EpgReminderPlanner.LEAD_MS, warning.triggerAtMs)
        assertEquals(item.id, warning.reminderId)
        assertEquals(EpgReminderPlanner.warningRequestCode(item.id), warning.requestCode)
    }

    @Test
    fun autoStartAddsSecondAlarmExactlyAtStartWithDistinctRequestCode() {
        val now = 1_000_000L
        val item = reminder(startMs = now + 600_000L)
        val alarms = EpgReminderPlanner.plan(listOf(item), now, autoSwitchOnReminder = true)

        assertEquals(2, alarms.size)
        val warning = alarms.first { !it.autoStart }
        val auto = alarms.first { it.autoStart }
        assertEquals(item.startMs - EpgReminderPlanner.LEAD_MS, warning.triggerAtMs)
        assertEquals(item.startMs, auto.triggerAtMs)
        assertNotEquals(warning.requestCode, auto.requestCode)
        assertEquals(EpgReminderPlanner.autoStartRequestCode(item.id), auto.requestCode)
    }

    @Test
    fun pastAndImminentRemindersAreFilteredAndClamped() {
        val now = 1_000_000L
        val past = reminder(id = "past", startMs = now - 1_000L)
        val imminent = reminder(id = "soon", startMs = now + 30_000L)
        val alarms = EpgReminderPlanner.plan(listOf(past, imminent), now, autoSwitchOnReminder = true)

        assertTrue(alarms.none { it.reminderId == "past" })
        val warning = alarms.first { it.reminderId == "soon" && !it.autoStart }
        assertEquals(now + 1_000L, warning.triggerAtMs)
        val auto = alarms.first { it.reminderId == "soon" && it.autoStart }
        assertEquals(now + 30_000L, auto.triggerAtMs)
    }

    @Test
    fun requestCodesAreStableAndSeparateForWarningAndAuto() {
        val id = "list-a|ch1|1800000000000"
        assertEquals(
            EpgReminderPlanner.warningRequestCode(id),
            EpgReminderPlanner.warningRequestCode(id),
        )
        assertNotEquals(
            EpgReminderPlanner.warningRequestCode(id),
            EpgReminderPlanner.autoStartRequestCode(id),
        )
    }

    @Test
    fun autoSwitchSettingDefaultsOffAndLegacyJsonLoads() {
        val fresh = AppSettings()
        assertFalse(fresh.autoSwitchOnReminder)
        val legacy = Json { ignoreUnknownKeys = true }
            .decodeFromString(AppSettings.serializer(), """{"bufferMs":15000}""")
        assertFalse(legacy.autoSwitchOnReminder)
        val encoded = Json.encodeToString(
            AppSettings.serializer(),
            fresh.copy(autoSwitchOnReminder = true),
        )
        val decoded = Json { ignoreUnknownKeys = true }
            .decodeFromString(AppSettings.serializer(), encoded)
        assertTrue(decoded.autoSwitchOnReminder)
    }
}
