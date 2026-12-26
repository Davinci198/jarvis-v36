package com.jarvis.iptv.ui.player

import com.jarvis.iptv.util.AppMessages

/** Plain snapshot of the media3 Format fields needed for labels and policies. */
data class TrackFormatInfo(
    val language: String? = null,
    val label: String? = null,
    val mimeType: String? = null,
    val codecs: String? = null,
    val channelCount: Int = -1,
)

/** Human friendly audio/subtitle track labels: language · codec · channels. */
object PlayerTrackLabels {
    private val LANGUAGE_NAMES = mapOf(
        "ro" to ("Romanian" to "Română"),
        "ron" to ("Romanian" to "Română"),
        "rum" to ("Romanian" to "Română"),
        "en" to ("English" to "Engleză"),
        "eng" to ("English" to "Engleză"),
        "fr" to ("French" to "Franceză"),
        "fra" to ("French" to "Franceză"),
        "fre" to ("French" to "Franceză"),
        "de" to ("German" to "Germană"),
        "deu" to ("German" to "Germană"),
        "ger" to ("German" to "Germană"),
        "es" to ("Spanish" to "Spaniolă"),
        "spa" to ("Spanish" to "Spaniolă"),
        "it" to ("Italian" to "Italiană"),
        "ita" to ("Italian" to "Italiană"),
        "hu" to ("Hungarian" to "Maghiară"),
        "hun" to ("Hungarian" to "Maghiară"),
        "ru" to ("Russian" to "Rusă"),
        "rus" to ("Russian" to "Rusă"),
        "uk" to ("Ukrainian" to "Ucraineană"),
        "ukr" to ("Ukrainian" to "Ucraineană"),
        "bg" to ("Bulgarian" to "Bulgară"),
        "bul" to ("Bulgarian" to "Bulgară"),
        "tr" to ("Turkish" to "Turcă"),
        "tur" to ("Turkish" to "Turcă"),
        "pl" to ("Polish" to "Poloneză"),
        "pol" to ("Polish" to "Poloneză"),
        "pt" to ("Portuguese" to "Portugheză"),
        "por" to ("Portuguese" to "Portugheză"),
        "nl" to ("Dutch" to "Olandeză"),
        "nld" to ("Dutch" to "Olandeză"),
        "dut" to ("Dutch" to "Olandeză"),
        "el" to ("Greek" to "Greacă"),
        "ell" to ("Greek" to "Greacă"),
        "gre" to ("Greek" to "Greacă"),
        "ar" to ("Arabic" to "Arabă"),
        "ara" to ("Arabic" to "Arabă"),
        "zh" to ("Chinese" to "Chineză"),
        "zho" to ("Chinese" to "Chineză"),
        "chi" to ("Chinese" to "Chineză"),
        "ja" to ("Japanese" to "Japoneză"),
        "jpn" to ("Japanese" to "Japoneză"),
        "ko" to ("Korean" to "Coreeană"),
        "kor" to ("Korean" to "Coreeană"),
        "sv" to ("Swedish" to "Suedeză"),
        "swe" to ("Swedish" to "Suedeză"),
        "no" to ("Norwegian" to "Norvegiană"),
        "nor" to ("Norwegian" to "Norvegiană"),
        "da" to ("Danish" to "Daneză"),
        "dan" to ("Danish" to "Daneză"),
        "fi" to ("Finnish" to "Finlandeză"),
        "fin" to ("Finnish" to "Finlandeză"),
        "cs" to ("Czech" to "Cehă"),
        "ces" to ("Czech" to "Cehă"),
        "cze" to ("Czech" to "Cehă"),
        "sk" to ("Slovak" to "Slovacă"),
        "slk" to ("Slovak" to "Slovacă"),
        "slo" to ("Slovak" to "Slovacă"),
        "sr" to ("Serbian" to "Sârbă"),
        "srp" to ("Serbian" to "Sârbă"),
        "hr" to ("Croatian" to "Croată"),
        "hrv" to ("Croatian" to "Croată"),
        "he" to ("Hebrew" to "Ebraică"),
        "heb" to ("Hebrew" to "Ebraică"),
        "hi" to ("Hindi" to "Hindi"),
        "hin" to ("Hindi" to "Hindi"),
    )

    fun languageName(language: String?): String? {
        val code = languageCode(language) ?: return null
        LANGUAGE_NAMES[code]?.let { (english, romanian) -> return AppMessages.t(english, romanian) }
        return code.uppercase()
    }

    fun languageCode(language: String?): String? {
        val code = language?.trim()?.lowercase()
            ?.substringBefore(' ')
            ?.substringBefore('-')
            ?.substringBefore('_')
            .orEmpty()
        if (code.isEmpty() || code == "und" || code == "unknown") return null
        return code
    }

    fun codecName(mimeType: String?, codecs: String?): String? {
        val mime = mimeType?.lowercase()?.substringBefore(';')?.trim().orEmpty()
        val mapped = when (mime) {
            "audio/ac3" -> "Dolby Digital (AC-3)"
            "audio/eac3" -> "Dolby Digital Plus"
            "audio/eac3-joc" -> "Dolby Atmos"
            "audio/ac4" -> "Dolby AC-4"
            "audio/true-hd" -> "Dolby TrueHD"
            "audio/vnd.dts" -> "DTS"
            "audio/vnd.dts.hd" -> "DTS-HD"
            "audio/mp4a-latm" -> "AAC"
            "audio/opus" -> "Opus"
            "audio/flac" -> "FLAC"
            "audio/mpeg" -> "MP3"
            "audio/raw" -> "PCM"
            "audio/alac" -> "ALAC"
            "audio/vorbis" -> "Vorbis"
            else -> null
        }
        if (mapped != null) return mapped
        val codec = codecs?.trim().orEmpty()
        if (codec.isNotEmpty()) return codec.uppercase()
        val subtype = mime.substringAfter('/', "").trim()
        return subtype.takeIf { it.isNotEmpty() }?.uppercase()
    }

    fun channelLabel(channelCount: Int): String? = when (channelCount) {
        1 -> "1.0"
        2 -> "2.0"
        3 -> "2.1"
        4 -> "4.0"
        6 -> "5.1"
        7 -> "6.1"
        8 -> "7.1"
        in 1..64 -> "$channelCount.0"
        else -> null
    }

    fun audioLabel(format: TrackFormatInfo, fallbackIndex: Int): String {
        val parts = mutableListOf<String>()
        languageName(format.language)?.let { parts += it }
        codecName(format.mimeType, format.codecs)?.let { parts += it }
        channelLabel(format.channelCount)?.let { parts += it }
        if (parts.isNotEmpty()) return parts.joinToString(" · ")
        val explicit = format.label?.trim().orEmpty()
        if (explicit.isNotEmpty()) return explicit
        return AppMessages.t("Track $fallbackIndex", "Pistă $fallbackIndex")
    }

    fun subtitleLabel(format: TrackFormatInfo, fallbackIndex: Int): String {
        languageName(format.language)?.let { return it }
        val explicit = format.label?.trim().orEmpty()
        if (explicit.isNotEmpty()) return explicit
        return AppMessages.t("Track $fallbackIndex", "Pistă $fallbackIndex")
    }
}
