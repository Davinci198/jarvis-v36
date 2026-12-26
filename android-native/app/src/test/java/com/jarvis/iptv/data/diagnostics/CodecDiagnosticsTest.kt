package com.jarvis.iptv.data.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodecDiagnosticsTest {
    @Test
    fun summarizeMarksSupportedAudioVideoAndHdr() {
        val report = CodecDiagnostics.summarize(
            audioMimes = setOf("audio/ac3", "audio/eac3", "audio/ac4", "audio/mp4a-latm"),
            videoMimes = setOf("video/dolby-vision", "video/hevc", "video/avc"),
            hdrTypes = setOf(CodecDiagnostics.HDR_DOLBY_VISION, CodecDiagnostics.HDR_HDR10),
        )
        val audio = report.audio.associate { it.label to it.supported }
        assertTrue(audio.getValue("Dolby Digital (AC-3)"))
        assertTrue(audio.getValue("Dolby Digital Plus (E-AC-3)"))
        assertTrue(audio.getValue("Dolby AC-4"))
        assertTrue(audio.getValue("AAC"))
        assertFalse(audio.getValue("Dolby Atmos (E-AC-3 JOC)"))
        assertFalse(audio.getValue("DTS-HD"))

        val video = report.video.associate { it.label to it.supported }
        assertTrue(video.getValue("Dolby Vision"))
        assertTrue(video.getValue("HEVC (H.265)"))
        assertTrue(video.getValue("H.264 (AVC)"))
        assertFalse(video.getValue("AV1"))

        val hdr = report.hdr.associate { it.label to it.supported }
        assertTrue(hdr.getValue("Dolby Vision"))
        assertTrue(hdr.getValue("HDR10"))
        assertFalse(hdr.getValue("HDR10+"))
        assertFalse(hdr.getValue("HLG"))
    }

    @Test
    fun logLineIsSingleLineSummaryWithoutSensitiveData() {
        val report = CodecDiagnostics.summarize(
            audioMimes = setOf("audio/ac3", "audio/eac3"),
            videoMimes = setOf("video/hevc"),
            hdrTypes = emptySet(),
        )
        val line = report.logLine()
        assertTrue(line.startsWith("CODECS "))
        assertTrue(line.contains("audio=Dolby Digital (AC-3),Dolby Digital Plus (E-AC-3)"))
        assertTrue(line.contains("video=HEVC (H.265)"))
        assertTrue(line.contains("hdr=none"))
        assertFalse(line.contains("\n"))
    }

    @Test
    fun hdrConstantsMatchAndroidDisplayCapabilities() {
        assertEquals(1, CodecDiagnostics.HDR_DOLBY_VISION)
        assertEquals(2, CodecDiagnostics.HDR_HDR10)
        assertEquals(3, CodecDiagnostics.HDR_HLG)
        assertEquals(4, CodecDiagnostics.HDR_HDR10_PLUS)
        val report = CodecDiagnostics.summarize(emptySet(), emptySet(), setOf(CodecDiagnostics.HDR_HLG))
        assertEquals(
            listOf("HLG"),
            report.hdr.filter { it.supported }.map { it.label },
        )
    }

    @Test
    fun summarizeNormalizesMimeCaseAndMissingCapabilities() {
        val report = CodecDiagnostics.summarize(
            audioMimes = setOf(" Audio/AC3 "),
            videoMimes = emptySet(),
            hdrTypes = emptySet(),
        )
        assertEquals(CodecDiagnostics.AUDIO_CHECKS.size, report.audio.size)
        assertTrue(report.audio.first().supported)
        assertTrue(report.video.none { it.supported })
        assertTrue(report.hdr.none { it.supported })
    }
}
