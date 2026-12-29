package com.jarvis.iptv.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTransferCodecTest {
    @Test
    fun exportStripsDeviceSpecificAndSensitiveFields() {
        val settings = AppSettings(
            bufferMs = 60_000,
            accentColor = AppAccent.TEAL,
            subtitleLanguage = "en",
            subtitleScalePercent = 115,
            remoteKeyMap = mapOf(RemoteKey.UP.name to RemoteAction.SHOW_HUD),
            parentalLockEnabled = true,
            parentalPinHash = "secret-hash",
            reminders = listOf(
                EpgReminder(
                    id = "r1",
                    channelId = "ch1",
                    channelName = "TV",
                    programTitle = "Secret program",
                    startMs = 1234L,
                    listId = "list-a",
                ),
            ),
            epgChannelMap = mapOf("src|ch" to "pro.ro"),
            groupSelections = mapOf("list-a" to GroupSelection(live = "News")),
            lastPlaylistRefreshByList = mapOf("list-a" to 111L),
            lastEpgRefreshBySource = mapOf("src" to 222L),
            lastPlaylistRefreshAtMs = 333L,
            lastEpgRefreshAtMs = 444L,
        )

        val exported = SettingsTransferCodec.export(settings, nowMs = 999L)
        assertFalse(exported.contains("secret-hash"))
        assertFalse(exported.contains("Secret program"))
        assertFalse(exported.contains("pro.ro"))

        val imported = SettingsTransferCodec.import(exported).getOrThrow()
        assertEquals(60_000, imported.bufferMs)
        assertEquals(AppAccent.TEAL, imported.accentColor)
        assertEquals("en", imported.subtitleLanguage)
        assertEquals(115, imported.subtitleScalePercent)
        assertEquals(mapOf("UP" to RemoteAction.SHOW_HUD), imported.remoteKeyMap)
        assertFalse(imported.parentalLockEnabled)
        assertNull(imported.parentalPinHash)
        assertTrue(imported.reminders.isEmpty())
        assertTrue(imported.epgChannelMap.isEmpty())
        assertTrue(imported.groupSelections.isEmpty())
        assertTrue(imported.lastPlaylistRefreshByList.isEmpty())
        assertTrue(imported.lastEpgRefreshBySource.isEmpty())
    }

    @Test
    fun importSanitizesOutOfRangeValues() {
        val raw = """
            {
              "format": "jarvis-settings",
              "version": 1,
              "settings": {
                "bufferMs": 123,
                "subtitleLanguage": "../../etc",
                "subtitleScalePercent": 9999,
                "seekBackStepMs": 777,
                "seekForwardStepMs": 60000,
                "recentChannelsLimit": 999,
                "epgShiftMinutes": 5000,
                "autoRefreshHours": 13,
                "liveGroup": "${"x".repeat(300)}",
                "parentalLockEnabled": true,
                "parentalPinHash": "abc",
                "reminders": [{"id":"r","channelId":"c","channelName":"n","programTitle":"t","startMs":1}]
              }
            }
        """.trimIndent()

        val imported = SettingsTransferCodec.import(raw).getOrThrow()
        assertEquals(AppSettings.DEFAULT_BUFFER_MS, imported.bufferMs)
        assertEquals("ro", imported.subtitleLanguage)
        assertEquals(200, imported.subtitleScalePercent)
        assertEquals(PlayerSeekSteps.DEFAULT_MS, imported.seekBackStepMs)
        assertEquals(60_000, imported.seekForwardStepMs)
        assertEquals(RecentChannels.DEFAULT_LIMIT, imported.recentChannelsLimit)
        assertEquals(EpgShift.MAX_MINUTES, imported.epgShiftMinutes)
        assertEquals(0, imported.autoRefreshHours)
        assertEquals(200, imported.liveGroup.length)
        assertFalse(imported.parentalLockEnabled)
        assertNull(imported.parentalPinHash)
        assertTrue(imported.reminders.isEmpty())
    }

    @Test
    fun importAcceptsLegacyPlainAppSettingsAndRejectsInvalidInput() {
        val raw = """{"bufferMs":15000,"subtitleEnabled":false,"subtitleLanguage":"EN"}"""
        // Unknown field is ignored; known fields decode and sanitize.
        val imported = SettingsTransferCodec.import(raw).getOrThrow()
        assertEquals(15_000, imported.bufferMs)
        assertEquals("en", imported.subtitleLanguage)

        assertTrue(SettingsTransferCodec.import("").isFailure)
        assertTrue(SettingsTransferCodec.import("{bad").isFailure)
        assertTrue(
            SettingsTransferCodec.import("""{"format":"other","version":1,"settings":{}}""").isFailure,
        )
        assertTrue(
            SettingsTransferCodec.import("""{"format":"jarvis-settings","version":99,"settings":{}}""").isFailure,
        )
        assertTrue(SettingsTransferCodec.import("x".repeat(SettingsTransferCodec.MAX_BYTES + 1)).isFailure)
    }

    @Test
    fun subtitleStyleFieldsRoundTripAndNormalize() {
        val settings = AppSettings(
            subtitleTextColor = "YELLOW",
            subtitleOutline = false,
            subtitleBackground = false,
            subtitleVerticalPosition = "High",
        )
        val imported = SettingsTransferCodec.import(SettingsTransferCodec.export(settings)).getOrThrow()
        assertEquals("yellow", imported.subtitleTextColor)
        assertFalse(imported.subtitleOutline)
        assertFalse(imported.subtitleBackground)
        assertEquals("high", imported.subtitleVerticalPosition)
    }

    @Test
    fun importSanitizesInvalidSubtitleStyleValuesToDefaults() {
        val raw = """
            {
              "format": "jarvis-settings",
              "version": 1,
              "settings": {
                "subtitleTextColor": "neon",
                "subtitleOutline": false,
                "subtitleBackground": false,
                "subtitleVerticalPosition": "ceiling"
              }
            }
        """.trimIndent()
        val imported = SettingsTransferCodec.import(raw).getOrThrow()
        assertEquals("white", imported.subtitleTextColor)
        assertFalse(imported.subtitleOutline)
        assertFalse(imported.subtitleBackground)
        assertEquals("normal", imported.subtitleVerticalPosition)
        assertEquals(SubtitleColor.WHITE, imported.subtitleColor)
        assertEquals(SubtitlePosition.NORMAL, imported.subtitlePosition)

        val exportedWithBadValues = AppSettings(
            subtitleTextColor = "purple",
            subtitleVerticalPosition = "midair",
        )
        val sanitizedRoundTrip =
            SettingsTransferCodec.import(SettingsTransferCodec.export(exportedWithBadValues)).getOrThrow()
        assertEquals("white", sanitizedRoundTrip.subtitleTextColor)
        assertEquals("normal", sanitizedRoundTrip.subtitleVerticalPosition)
    }

    @Test
    fun legacySettingsWithoutSubtitleStyleUseDefaults() {
        val raw = """{"subtitleScalePercent":120}"""
        val imported = SettingsTransferCodec.import(raw).getOrThrow()
        assertEquals(120, imported.subtitleScalePercent)
        assertEquals("white", imported.subtitleTextColor)
        assertTrue(imported.subtitleOutline)
        assertTrue(imported.subtitleBackground)
        assertEquals("normal", imported.subtitleVerticalPosition)
    }
}
