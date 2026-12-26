package com.jarvis.iptv.data.subtitles

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleCodecTest {
    private fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    @Test
    fun decodeNormalizesNewlinesAndTrailingNewline() {
        val srt = "1\r\n00:00:01,000 --> 00:00:02,000\r\nBună ziua\r\n\r\n2\r00:00:03,000 --> 00:00:04,000\rAl doilea\r"
        val decoded = SubtitleCodec.decode(srt.toByteArray(Charsets.UTF_8))
        assertEquals(
            "1\n00:00:01,000 --> 00:00:02,000\nBună ziua\n\n2\n00:00:03,000 --> 00:00:04,000\nAl doilea\n",
            decoded,
        )
    }

    @Test
    fun decodeDetectsAndDecompressesGzip() {
        val srt = "1\n00:00:01,000 --> 00:00:02,000\nSalut\n"
        val gz = gzip(srt.toByteArray(Charsets.UTF_8))
        assertTrue(SubtitleCodec.isGzip(gz))
        assertFalse(SubtitleCodec.isGzip(srt.toByteArray(Charsets.UTF_8)))
        assertEquals(srt, SubtitleCodec.decode(gz))
    }

    @Test
    fun decodeFallsBackToWindows1250ForRomanianDiacritics() {
        // cp1250 encodes the cedilla forms of sh/tz directly; the comma-below forms are not in cp1250.
        val srt = "1\n00:00:01,000 --> 00:00:02,000\nŞtiinţă şi suflet\n"
        val cp1250 = srt.toByteArray(Charset.forName("windows-1250"))
        assertEquals(srt, SubtitleCodec.decode(cp1250))
    }

    @Test
    fun decodeStripsUtf8BomAndKeepsUtf8() {
        val body = "1\n00:00:01,000 --> 00:00:02,000\nȚară\n".toByteArray(Charsets.UTF_8)
        val withBom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + body
        assertEquals("1\n00:00:01,000 --> 00:00:02,000\nȚară\n", SubtitleCodec.decode(withBom))
    }

    @Test
    fun decodeFallsBackToLatin1WhenOtherDecodersFail() {
        val text = "1\n00:00:01,000 --> 00:00:02,000\ncaf\u00e9\n"
        val latin1 = text.toByteArray(Charset.forName("ISO-8859-1"))
        assertEquals(text, SubtitleCodec.decode(latin1))
    }
}
