package com.jarvis.iptv.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerVideoLabelsTest {
    @Test
    fun detectsDolbyVisionFromMimeOrCodecString() {
        assertTrue(PlayerVideoLabels.isDolbyVision(VideoFormatInfo(mimeType = "video/dolby-vision", codecs = "dvhe.08.06")))
        assertTrue(PlayerVideoLabels.isDolbyVision(VideoFormatInfo(mimeType = "video/hevc", codecs = "dvh1.05.06")))
        assertTrue(PlayerVideoLabels.isDolbyVision(VideoFormatInfo(mimeType = "video/av01", codecs = "dav1.10.06")))
        assertTrue(PlayerVideoLabels.isDolbyVision(VideoFormatInfo(mimeType = "video/avc", codecs = "dvav.09.06")))
        assertFalse(PlayerVideoLabels.isDolbyVision(VideoFormatInfo(mimeType = "video/hevc", codecs = "hvc1.1.6.L93")))
        assertFalse(PlayerVideoLabels.isDolbyVision(null))
        assertEquals("DOLBY VISION", PlayerVideoLabels.badge(VideoFormatInfo(mimeType = "video/dolby-vision")))
    }

    @Test
    fun hdrTransferFunctionsProduceBadges() {
        assertEquals("HDR10", PlayerVideoLabels.badge(VideoFormatInfo(mimeType = "video/hevc", colorTransfer = 6)))
        assertEquals("HLG", PlayerVideoLabels.badge(VideoFormatInfo(mimeType = "video/hevc", colorTransfer = 7)))
        assertNull(PlayerVideoLabels.badge(VideoFormatInfo(mimeType = "video/avc", colorTransfer = 3)))
        assertNull(PlayerVideoLabels.badge(null))
    }
}
