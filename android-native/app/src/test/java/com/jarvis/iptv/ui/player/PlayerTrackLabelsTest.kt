package com.jarvis.iptv.ui.player

import com.jarvis.iptv.util.AppLocale
import com.jarvis.iptv.util.AppMessages
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class PlayerTrackLabelsTest {
    private var originalLanguage = AppMessages.language

    @Before
    fun setUp() {
        originalLanguage = AppMessages.language
        AppMessages.language = AppLocale.RO
    }

    @After
    fun tearDown() {
        AppMessages.language = originalLanguage
    }

    @Test
    fun audioLabelsComposeLanguageCodecAndChannels() {
        assertEquals(
            "Română · Dolby Atmos · 5.1",
            PlayerTrackLabels.audioLabel(
                TrackFormatInfo(language = "ro", mimeType = "audio/eac3-joc", channelCount = 6),
                fallbackIndex = 1,
            ),
        )
        assertEquals(
            "Engleză · Dolby Digital Plus · 2.0",
            PlayerTrackLabels.audioLabel(
                TrackFormatInfo(language = "en", mimeType = "audio/eac3", channelCount = 2),
                fallbackIndex = 2,
            ),
        )
        assertEquals(
            "Română · AAC · 2.0",
            PlayerTrackLabels.audioLabel(
                TrackFormatInfo(language = "ron", mimeType = "audio/mp4a-latm", channelCount = 2),
                fallbackIndex = 1,
            ),
        )
        assertEquals(
            "Română · Dolby Digital (AC-3) · 5.1",
            PlayerTrackLabels.audioLabel(
                TrackFormatInfo(language = "rum", mimeType = "audio/ac3", channelCount = 6),
                fallbackIndex = 1,
            ),
        )
        assertEquals(
            "Dolby TrueHD · 7.1",
            PlayerTrackLabels.audioLabel(
                TrackFormatInfo(mimeType = "audio/true-hd", channelCount = 8),
                fallbackIndex = 1,
            ),
        )
        assertEquals(
            "DTS-HD · 6.1",
            PlayerTrackLabels.audioLabel(
                TrackFormatInfo(mimeType = "audio/vnd.dts.hd", channelCount = 7),
                fallbackIndex = 1,
            ),
        )
    }

    @Test
    fun audioLabelFallsBackToExplicitLabelThenTrackNumber() {
        assertEquals(
            "Comentariu regizor",
            PlayerTrackLabels.audioLabel(
                TrackFormatInfo(language = "und", label = "Comentariu regizor"),
                fallbackIndex = 3,
            ),
        )
        assertEquals(
            "Pistă 3",
            PlayerTrackLabels.audioLabel(TrackFormatInfo(), fallbackIndex = 3),
        )
        assertEquals(
            "ZZ",
            PlayerTrackLabels.audioLabel(TrackFormatInfo(language = "zz"), fallbackIndex = 1),
        )
    }

    @Test
    fun subtitleLabelsUseLanguageThenExplicitLabel() {
        assertEquals(
            "Română",
            PlayerTrackLabels.subtitleLabel(TrackFormatInfo(language = "ro", label = "Stream"), fallbackIndex = 1),
        )
        assertEquals(
            "Engleză",
            PlayerTrackLabels.subtitleLabel(TrackFormatInfo(language = "eng"), fallbackIndex = 1),
        )
        assertEquals(
            "Forced",
            PlayerTrackLabels.subtitleLabel(TrackFormatInfo(label = "Forced"), fallbackIndex = 2),
        )
        assertEquals(
            "Pistă 4",
            PlayerTrackLabels.subtitleLabel(TrackFormatInfo(), fallbackIndex = 4),
        )
    }

    @Test
    fun mimeAndCodecMappingsCoverDolbyAndCommonCodecs() {
        assertEquals("Dolby AC-4", PlayerTrackLabels.codecName("audio/ac4", null))
        assertEquals("DTS", PlayerTrackLabels.codecName("audio/vnd.dts", null))
        assertEquals("Opus", PlayerTrackLabels.codecName("audio/opus", null))
        assertEquals("FLAC", PlayerTrackLabels.codecName("audio/flac", null))
        assertEquals("MP3", PlayerTrackLabels.codecName("audio/mpeg", null))
        assertEquals("AC-3", PlayerTrackLabels.codecName("audio/custom", "ac-3"))
        assertNull(PlayerTrackLabels.codecName(null, null))
        assertNull(PlayerTrackLabels.languageName("und"))
        assertNull(PlayerTrackLabels.languageName(null))
        assertEquals("5.1", PlayerTrackLabels.channelLabel(6))
        assertEquals("1.0", PlayerTrackLabels.channelLabel(1))
        assertNull(PlayerTrackLabels.channelLabel(-1))
    }
}
