package com.jarvis.iptv.data.diagnostics

data class CodecCheck(
    val key: String,
    val label: String,
    val mime: String,
)

data class CodecRow(
    val label: String,
    val supported: Boolean,
)

data class CodecReport(
    val audio: List<CodecRow>,
    val video: List<CodecRow>,
    val hdr: List<CodecRow>,
) {
    /** Single-line summary safe for logcat (no device or network data). */
    fun logLine(): String = buildString {
        append("CODECS audio=")
        append(audio.filter { it.supported }.joinToString(",") { it.label }.ifEmpty { "none" })
        append(" video=")
        append(video.filter { it.supported }.joinToString(",") { it.label }.ifEmpty { "none" })
        append(" hdr=")
        append(hdr.filter { it.supported }.joinToString(",") { it.label }.ifEmpty { "none" })
    }
}

/** Pure capability report built from MediaCodecList MIME types and display HDR types. */
object CodecDiagnostics {
    // Values mirror android.media.Display.HdrCapabilities.
    const val HDR_DOLBY_VISION = 1
    const val HDR_HDR10 = 2
    const val HDR_HLG = 3
    const val HDR_HDR10_PLUS = 4

    val AUDIO_CHECKS = listOf(
        CodecCheck("ac3", "Dolby Digital (AC-3)", "audio/ac3"),
        CodecCheck("eac3", "Dolby Digital Plus (E-AC-3)", "audio/eac3"),
        CodecCheck("eac3-joc", "Dolby Atmos (E-AC-3 JOC)", "audio/eac3-joc"),
        CodecCheck("ac4", "Dolby AC-4", "audio/ac4"),
        CodecCheck("truehd", "Dolby TrueHD", "audio/true-hd"),
        CodecCheck("dts", "DTS", "audio/vnd.dts"),
        CodecCheck("dts-hd", "DTS-HD", "audio/vnd.dts.hd"),
        CodecCheck("aac", "AAC", "audio/mp4a-latm"),
        CodecCheck("flac", "FLAC", "audio/flac"),
        CodecCheck("opus", "Opus", "audio/opus"),
        CodecCheck("mp3", "MP3", "audio/mpeg"),
    )

    val VIDEO_CHECKS = listOf(
        CodecCheck("dolby-vision", "Dolby Vision", "video/dolby-vision"),
        CodecCheck("hevc", "HEVC (H.265)", "video/hevc"),
        CodecCheck("av1", "AV1", "video/av01"),
        CodecCheck("avc", "H.264 (AVC)", "video/avc"),
        CodecCheck("vp9", "VP9", "video/vp9"),
    )

    private val HDR_CHECKS = listOf(
        HDR_DOLBY_VISION to "Dolby Vision",
        HDR_HDR10 to "HDR10",
        HDR_HLG to "HLG",
        HDR_HDR10_PLUS to "HDR10+",
    )

    fun summarize(
        audioMimes: Set<String>,
        videoMimes: Set<String>,
        hdrTypes: Set<Int>,
    ): CodecReport {
        val audioSet = audioMimes.map { it.trim().lowercase() }.toSet()
        val videoSet = videoMimes.map { it.trim().lowercase() }.toSet()
        return CodecReport(
            audio = AUDIO_CHECKS.map { CodecRow(it.label, it.mime in audioSet) },
            video = VIDEO_CHECKS.map { CodecRow(it.label, it.mime in videoSet) },
            hdr = HDR_CHECKS.map { (type, label) -> CodecRow(label, type in hdrTypes) },
        )
    }
}
