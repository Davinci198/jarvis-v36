package com.jarvis.iptv.data.subtitles

import com.jarvis.iptv.data.model.ChannelKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitlePolicyTest {
    @Test
    fun romanianLanguageCodesAreRecognised() {
        assertTrue(SubtitlePolicy.isRomanianLanguage("ro"))
        assertTrue(SubtitlePolicy.isRomanianLanguage("RON"))
        assertTrue(SubtitlePolicy.isRomanianLanguage("rum"))
        assertTrue(SubtitlePolicy.isRomanianLanguage("ro-RO"))
        assertFalse(SubtitlePolicy.isRomanianLanguage("en"))
        assertFalse(SubtitlePolicy.isRomanianLanguage(null))
    }

    @Test
    fun romanianLabelsAreRecognised() {
        assertTrue(SubtitlePolicy.isRomanianLabel("Română (stream)"))
        assertTrue(SubtitlePolicy.isRomanianLabel("Românească"))
        assertTrue(SubtitlePolicy.isRomanianLabel("Romanian"))
        assertTrue(SubtitlePolicy.isRomanianLabel("ro"))
        assertFalse(SubtitlePolicy.isRomanianLabel("English"))
        assertFalse(SubtitlePolicy.isRomanianLabel(null))
    }

    @Test
    fun choosesFirstEmbeddedRomanianTrack() {
        val tracks = listOf(
            SubtitleTrackInfo(language = "en", label = "English"),
            SubtitleTrackInfo(language = "ron", label = "Stream"),
            SubtitleTrackInfo(language = "ro", label = "Romanian"),
        )
        assertEquals(1, SubtitlePolicy.chooseEmbeddedRomanian(tracks))
        assertEquals(-1, SubtitlePolicy.chooseEmbeddedRomanian(listOf(SubtitleTrackInfo(language = "fr"))))
    }

    @Test
    fun autoDecisionFollowsPolicyOrder() {
        assertEquals(
            AutoSubtitleAction.None,
            SubtitlePolicy.decide(enabled = false, manualChoiceMade = false, kind = ChannelKind.VOD, embeddedRomanianIndex = 0),
        )
        assertEquals(
            AutoSubtitleAction.None,
            SubtitlePolicy.decide(enabled = true, manualChoiceMade = true, kind = ChannelKind.VOD, embeddedRomanianIndex = 0),
        )
        assertEquals(
            AutoSubtitleAction.SelectEmbedded(0),
            SubtitlePolicy.decide(enabled = true, manualChoiceMade = false, kind = ChannelKind.LIVE, embeddedRomanianIndex = 0),
        )
        assertEquals(
            AutoSubtitleAction.SearchOnline,
            SubtitlePolicy.decide(enabled = true, manualChoiceMade = false, kind = ChannelKind.VOD, embeddedRomanianIndex = -1),
        )
        assertEquals(
            AutoSubtitleAction.SearchOnline,
            SubtitlePolicy.decide(enabled = true, manualChoiceMade = false, kind = ChannelKind.SERIES, embeddedRomanianIndex = -1),
        )
        assertEquals(
            AutoSubtitleAction.None,
            SubtitlePolicy.decide(enabled = true, manualChoiceMade = false, kind = ChannelKind.LIVE, embeddedRomanianIndex = -1),
        )
        assertEquals(
            AutoSubtitleAction.None,
            SubtitlePolicy.decide(
                enabled = true,
                manualChoiceMade = false,
                kind = ChannelKind.VOD,
                embeddedRomanianIndex = -1,
                hasExternalSubtitle = true,
            ),
        )
    }

    @Test
    fun delayStepsClampAndFormat() {
        assertEquals(500L, SubtitleDelay.adjust(0L, SubtitleDelay.STEP_MS))
        assertEquals(-500L, SubtitleDelay.adjust(0L, -SubtitleDelay.STEP_MS))
        assertEquals(10_000L, SubtitleDelay.adjustSteps(9_800L, 1))
        assertEquals(-10_000L, SubtitleDelay.adjustSteps(-9_800L, -1))
        assertEquals("+0.5", SubtitleDelay.format(500L))
        assertEquals("-1.0", SubtitleDelay.format(-1_000L))
        assertEquals("0.0", SubtitleDelay.format(0L))
        assertEquals(500_000L, SubtitleDelay.offsetUs(500L))
    }
}
