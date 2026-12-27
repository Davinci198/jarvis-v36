package com.jarvis.iptv.ui.player

/** Detects Dolby Vision / HDR badges for the selected video format. */
data class VideoFormatInfo(
    val mimeType: String? = null,
    val codecs: String? = null,
    val colorTransfer: Int? = null,
)

object PlayerVideoLabels {
    const val BADGE_DOLBY_VISION = "DOLBY VISION"
    const val BADGE_HDR10 = "HDR10"
    const val BADGE_HLG = "HLG"

    // Values mirror androidx.media3.common.C / android.media.MediaFormat.
    const val COLOR_TRANSFER_ST2084 = 6
    const val COLOR_TRANSFER_HLG = 7

    fun isDolbyVision(format: VideoFormatInfo?): Boolean {
        format ?: return false
        val mime = format.mimeType?.lowercase()?.substringBefore(';')?.trim().orEmpty()
        if (mime == "video/dolby-vision") return true
        val codecs = format.codecs?.lowercase()?.trim().orEmpty()
        return codecs.startsWith("dvhe") ||
            codecs.startsWith("dvh1") ||
            codecs.startsWith("dvav") ||
            codecs.startsWith("dav1") ||
            codecs.contains("dolby-vision") ||
            codecs.contains("dolby.vision")
    }

    fun badge(format: VideoFormatInfo?): String? {
        format ?: return null
        if (isDolbyVision(format)) return BADGE_DOLBY_VISION
        return when (format.colorTransfer) {
            COLOR_TRANSFER_ST2084 -> BADGE_HDR10
            COLOR_TRANSFER_HLG -> BADGE_HLG
            else -> null
        }
    }
}
