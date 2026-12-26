package com.jarvis.iptv.ui.player

import com.jarvis.iptv.data.subtitles.SubtitlePolicy

/** Dolby tier ordering and automatic audio track selection policy. */
object PlayerAudioPolicy {
    const val TIER_NONE = 0
    const val TIER_AC3 = 1
    const val TIER_EAC3_OR_AC4 = 2
    const val TIER_ATMOS_OR_TRUEHD = 3

    fun dolbyTier(format: TrackFormatInfo): Int {
        val mime = format.mimeType?.lowercase()?.substringBefore(';')?.trim().orEmpty()
        val codecs = format.codecs?.lowercase()?.trim().orEmpty()
        return when {
            mime == "audio/eac3-joc" || mime == "audio/true-hd" ||
                codecs.contains("joc") || codecs.startsWith("truehd") ||
                codecs.startsWith("mlp") -> TIER_ATMOS_OR_TRUEHD

            mime == "audio/eac3" || mime == "audio/ac4" ||
                codecs.startsWith("ec-3") || codecs.startsWith("eac3") ||
                codecs.startsWith("ac-4") || codecs.startsWith("ac4") -> TIER_EAC3_OR_AC4

            mime == "audio/ac3" || codecs.startsWith("ac-3") || codecs.startsWith("ac3") -> TIER_AC3
            else -> TIER_NONE
        }
    }

    fun isDolby(format: TrackFormatInfo): Boolean = dolbyTier(format) > 0

    /**
     * Returns the index of the best supported Dolby track, or null when no track is Dolby.
     * Order: Atmos/TrueHD > E-AC-3/AC-4 > AC-3; ties prefer Romanian, then the system
     * language, then the first track in the list.
     */
    fun chooseDolby(tracks: List<TrackFormatInfo>, systemLanguage: String? = null): Int? {
        val systemCode = PlayerTrackLabels.languageCode(systemLanguage)
        var bestIndex: Int? = null
        var bestTier = TIER_NONE
        var bestRomanian = false
        var bestSystem = false
        tracks.forEachIndexed { index, format ->
            val tier = dolbyTier(format)
            if (tier <= TIER_NONE) return@forEachIndexed
            val code = PlayerTrackLabels.languageCode(format.language)
            val romanian = SubtitlePolicy.isRomanianLanguage(code)
            val system = !romanian && systemCode != null && code == systemCode
            val better = when {
                bestIndex == null -> true
                tier != bestTier -> tier > bestTier
                romanian != bestRomanian -> romanian
                system != bestSystem -> system
                else -> false
            }
            if (better) {
                bestIndex = index
                bestTier = tier
                bestRomanian = romanian
                bestSystem = system
            }
        }
        return bestIndex
    }
}
