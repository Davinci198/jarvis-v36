package com.jarvis.iptv.data.settings

import com.jarvis.iptv.data.epg.EpgProgram
import com.jarvis.iptv.data.epg.EpgState
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpgShiftTest {
    @Test
    fun normalizeClampsToTwelveHours() {
        assertEquals(0, EpgShift.normalize(0))
        assertEquals(30, EpgShift.normalize(30))
        assertEquals(-90, EpgShift.normalize(-90))
        assertEquals(-720, EpgShift.normalize(-999))
        assertEquals(720, EpgShift.normalize(999))
    }

    @Test
    fun adjustAccumulatesAndClamps() {
        assertEquals(60, EpgShift.adjust(0, 60))
        assertEquals(30, EpgShift.adjust(60, -30))
        assertEquals(0, EpgShift.adjust(-30, 30))
        assertEquals(720, EpgShift.adjust(690, 60))
        assertEquals(-720, EpgShift.adjust(-690, -60))
    }

    @Test
    fun shiftMsConvertsMinutesAndClamps() {
        assertEquals(0L, EpgShift.shiftMs(0))
        assertEquals(1_800_000L, EpgShift.shiftMs(30))
        assertEquals(-5_400_000L, EpgShift.shiftMs(-90))
        assertEquals(43_200_000L, EpgShift.shiftMs(999))
    }

    @Test
    fun labelFormatsSignsHoursAndMinutes() {
        assertEquals("0 min", EpgShift.label(0))
        assertEquals("+30 min", EpgShift.label(30))
        assertEquals("-1 h", EpgShift.label(-60))
        assertEquals("+1 h 30 min", EpgShift.label(90))
        assertEquals("-2 h", EpgShift.label(-120))
        assertEquals("+12 h", EpgShift.label(999))
    }

    @Test
    fun programsForAppliesShiftWithoutChangingStoredTimes() {
        val channel = Channel(id = "live-1", name = "TV 1", kind = ChannelKind.LIVE)
        val original = listOf(
            EpgProgram(startMs = 1_000_000L, endMs = 2_800_000L, title = "Știri"),
            EpgProgram(startMs = 2_800_000L, endMs = 4_600_000L, title = "Film"),
        )
        val raw = EpgState(channelPrograms = mapOf(channel.id to original))
        assertEquals(original, raw.programsFor(channel))

        val shifted = raw.copy(shiftMs = EpgShift.shiftMs(60))
        val visible = shifted.programsFor(channel)
        assertEquals(2, visible.size)
        assertEquals(4_600_000L, visible[0].startMs)
        assertEquals(6_400_000L, visible[0].endMs)
        assertEquals("Știri", visible[0].title)
        assertEquals(6_400_000L, visible[1].startMs)
        assertEquals(8_200_000L, visible[1].endMs)
        assertEquals(original, shifted.channelPrograms[channel.id])
        assertTrue(shifted.programsFor(Channel(id = "missing", name = "X", kind = ChannelKind.LIVE)).isEmpty())
    }

    @Test
    fun appSettingsDefaultZeroShiftAndLegacyDecode() {
        assertEquals(0, AppSettings().epgShiftMinutes)
        val legacy = Json { ignoreUnknownKeys = true }.decodeFromString(
            AppSettings.serializer(),
            """{"bufferMs":30000}""",
        )
        assertEquals(0, legacy.epgShiftMinutes)
        val encoded = Json.encodeToString(
            AppSettings.serializer(),
            AppSettings(epgShiftMinutes = 90),
        )
        val decoded = Json.decodeFromString(AppSettings.serializer(), encoded)
        assertEquals(90, decoded.epgShiftMinutes)
    }
}
