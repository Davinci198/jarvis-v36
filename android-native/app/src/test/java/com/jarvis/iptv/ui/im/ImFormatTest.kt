package com.jarvis.iptv.ui.im

import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.util.AppMessages
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.Calendar

class ImFormatTest {
    private var originalLanguage = AppMessages.language

    @Before
    fun setUp() {
        originalLanguage = AppMessages.language
    }

    @After
    fun tearDown() {
        AppMessages.language = originalLanguage
    }

    @Test
    fun minutesLeftRoundsDownAndClampsAtZero() {
        val now = 1_000_000L
        assertEquals(5, ImFormat.minutesLeft(now + 5 * 60_000L + 59_999L, now))
        assertEquals(0, ImFormat.minutesLeft(now, now))
        assertEquals(0, ImFormat.minutesLeft(now - 60_000L, now))
    }

    @Test
    fun formatTimeMsHandlesHoursMinutesSeconds() {
        assertEquals("00:00", ImFormat.formatTimeMs(0L))
        assertEquals("01:05", ImFormat.formatTimeMs(65_000L))
        assertEquals("1:01:01", ImFormat.formatTimeMs(3_661_000L))
        assertEquals("00:00", ImFormat.formatTimeMs(-500L))
    }

    @Test
    fun clockTimeUses12HourSuffix() {
        val midnight = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 5)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals("12:05 a.m.", ImFormat.clockTime(midnight))
        val afternoon = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 19)
            set(Calendar.MINUTE, 52)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals("07:52 p.m.", ImFormat.clockTime(afternoon))
    }

    @Test
    fun kindLabelResMapsKinds() {
        assertEquals(R.string.im_detail_kind_live, ImFormat.kindLabelRes(ChannelKind.LIVE))
        assertEquals(R.string.im_detail_kind_vod, ImFormat.kindLabelRes(ChannelKind.VOD))
        assertEquals(R.string.im_detail_kind_series, ImFormat.kindLabelRes(ChannelKind.SERIES))
    }

    @Test
    fun sourceLabelMapsConfiguredSources() {
        assertEquals("M3U URL", ImFormat.sourceLabel(SourceConfig.M3uUrl("http://x", null, "a")))
        assertEquals("M3U FILE", ImFormat.sourceLabel(SourceConfig.M3uFile(sourceId = "b")))
        assertEquals("XTREAM", ImFormat.sourceLabel(SourceConfig.Xtream("http://x", "u", "p", "c")))
        assertEquals("STALKER", ImFormat.sourceLabel(SourceConfig.Stalker("http://x", "00:1A:79:12:34:56", "d")))
        assertNull(ImFormat.sourceLabel(null))
    }
}
