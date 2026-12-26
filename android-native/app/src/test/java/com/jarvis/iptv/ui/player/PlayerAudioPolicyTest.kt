package com.jarvis.iptv.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerAudioPolicyTest {
    @Test
    fun dolbyTiersFollowHierarchy() {
        assertEquals(PlayerAudioPolicy.TIER_ATMOS_OR_TRUEHD, PlayerAudioPolicy.dolbyTier(TrackFormatInfo(mimeType = "audio/eac3-joc")))
        assertEquals(PlayerAudioPolicy.TIER_ATMOS_OR_TRUEHD, PlayerAudioPolicy.dolbyTier(TrackFormatInfo(mimeType = "audio/true-hd")))
        assertEquals(PlayerAudioPolicy.TIER_EAC3_OR_AC4, PlayerAudioPolicy.dolbyTier(TrackFormatInfo(mimeType = "audio/eac3")))
        assertEquals(PlayerAudioPolicy.TIER_EAC3_OR_AC4, PlayerAudioPolicy.dolbyTier(TrackFormatInfo(mimeType = "audio/ac4")))
        assertEquals(PlayerAudioPolicy.TIER_AC3, PlayerAudioPolicy.dolbyTier(TrackFormatInfo(mimeType = "audio/ac3")))
        assertEquals(PlayerAudioPolicy.TIER_NONE, PlayerAudioPolicy.dolbyTier(TrackFormatInfo(mimeType = "audio/mp4a-latm")))
        assertTrue(PlayerAudioPolicy.isDolby(TrackFormatInfo(mimeType = "audio/ac3")))
        assertFalse(PlayerAudioPolicy.isDolby(TrackFormatInfo(mimeType = "audio/opus")))
    }

    @Test
    fun chooseDolbyPrefersHigherTierOverLowerTier() {
        val tracks = listOf(
            TrackFormatInfo(language = "ro", mimeType = "audio/ac3"),
            TrackFormatInfo(language = "en", mimeType = "audio/eac3"),
            TrackFormatInfo(language = "ro", mimeType = "audio/eac3-joc"),
        )
        assertEquals(2, PlayerAudioPolicy.chooseDolby(tracks, systemLanguage = "en"))
    }

    @Test
    fun chooseDolbyTieBreaksRomanianThenSystemThenFirst() {
        val equalTracks = listOf(
            TrackFormatInfo(language = "en", mimeType = "audio/eac3"),
            TrackFormatInfo(language = "ro", mimeType = "audio/eac3"),
            TrackFormatInfo(language = "fr", mimeType = "audio/eac3"),
        )
        assertEquals(1, PlayerAudioPolicy.chooseDolby(equalTracks, systemLanguage = "en"))
        assertEquals(1, PlayerAudioPolicy.chooseDolby(equalTracks, systemLanguage = "fr"))

        val noRomanian = listOf(
            TrackFormatInfo(language = "de", mimeType = "audio/eac3"),
            TrackFormatInfo(language = "en", mimeType = "audio/eac3"),
            TrackFormatInfo(language = "fr", mimeType = "audio/eac3"),
        )
        assertEquals(1, PlayerAudioPolicy.chooseDolby(noRomanian, systemLanguage = "en"))
        assertEquals(2, PlayerAudioPolicy.chooseDolby(noRomanian, systemLanguage = "fr"))
        assertEquals(0, PlayerAudioPolicy.chooseDolby(noRomanian, systemLanguage = "zz"))
    }

    @Test
    fun chooseDolbyReturnsNullWhenNoDolbyTrackExists() {
        val tracks = listOf(
            TrackFormatInfo(language = "ro", mimeType = "audio/mp4a-latm"),
            TrackFormatInfo(language = "en", mimeType = "audio/opus"),
        )
        assertNull(PlayerAudioPolicy.chooseDolby(tracks, systemLanguage = "ro"))
        assertNull(PlayerAudioPolicy.chooseDolby(emptyList(), systemLanguage = "ro"))
    }

    @Test
    fun codecStringAloneCanDetectDolbyTracks() {
        assertEquals(PlayerAudioPolicy.TIER_EAC3_OR_AC4, PlayerAudioPolicy.dolbyTier(TrackFormatInfo(codecs = "ec-3")))
        assertEquals(PlayerAudioPolicy.TIER_AC3, PlayerAudioPolicy.dolbyTier(TrackFormatInfo(codecs = "ac-3")))
        assertEquals(PlayerAudioPolicy.TIER_ATMOS_OR_TRUEHD, PlayerAudioPolicy.dolbyTier(TrackFormatInfo(codecs = "ec-3-joc")))
    }
}
