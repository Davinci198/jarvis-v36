package com.jarvis.iptv.data.subtitles

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.GZIPInputStream

/**
 * Converts raw OpenSubtitles downloads (gzip or plain SRT) to UTF-8 SRT text.
 * Decoding tries strict UTF-8 first, then Windows-1250 (Romanian diacritics),
 * ISO-8859-2 and finally Latin-1. Never logs subtitle content.
 */
object SubtitleCodec {
    const val MAX_SUBTITLE_BYTES = 5 * 1024 * 1024
    private val WINDOWS_1250: Charset = Charset.forName("windows-1250")
    private val ISO_8859_2: Charset = Charset.forName("ISO-8859-2")
    private val ISO_8859_1: Charset = Charset.forName("ISO-8859-1")
    private val UTF_8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    fun isGzip(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()

    fun gunzip(bytes: ByteArray, maxBytes: Int = MAX_SUBTITLE_BYTES): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (out.size() + read > maxBytes) {
                    throw IllegalArgumentException("Subtitle payload is too large")
                }
                out.write(buffer, 0, read)
            }
        }
        return out.toByteArray()
    }

    fun decode(bytes: ByteArray, maxBytes: Int = MAX_SUBTITLE_BYTES): String {
        val raw = if (isGzip(bytes)) gunzip(bytes, maxBytes) else bytes
        if (raw.size > maxBytes) throw IllegalArgumentException("Subtitle payload is too large")
        return normalize(decodeText(raw))
    }

    fun decodeText(bytes: ByteArray): String {
        val withoutBom = if (startsWith(bytes, UTF_8_BOM)) bytes.copyOfRange(3, bytes.size) else bytes
        strictDecode(withoutBom, Charsets.UTF_8)?.let { return it }
        strictDecode(withoutBom, WINDOWS_1250)?.let { return it }
        strictDecode(withoutBom, ISO_8859_2)?.let { return it }
        return String(withoutBom, ISO_8859_1)
    }

    fun normalize(text: String): String {
        val unified = text.replace("\r\n", "\n").replace('\r', '\n')
            .replace("\u0000", "")
            .removePrefix("\uFEFF")
        val trimmed = unified.trim()
        return if (trimmed.isEmpty()) "" else trimmed + "\n"
    }

    private fun startsWith(bytes: ByteArray, prefix: ByteArray): Boolean {
        if (bytes.size < prefix.size) return false
        for (index in prefix.indices) {
            if (bytes[index] != prefix[index]) return false
        }
        return true
    }

    private fun strictDecode(bytes: ByteArray, charset: Charset): String? {
        return try {
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: Exception) {
            null
        }
    }
}
