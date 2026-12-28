package com.jarvis.iptv.data.settings

import kotlinx.serialization.Serializable

/** Accent palettes available in Settings -> General. Default keeps the original blue. */
@Serializable
enum class AppAccent(
    val key: String,
    val accentArgb: Long,
    val dimArgb: Long,
) {
    BLUE("BLUE", 0xFF3974F4, 0xFF2A4E9E),
    GREEN("GREEN", 0xFF22B573, 0xFF167A4E),
    PURPLE("PURPLE", 0xFF8B5CF6, 0xFF5B3BB0),
    PINK("PINK", 0xFFEC4899, 0xFF9D2F66),
    ORANGE("ORANGE", 0xFFF97316, 0xFFA84E0F),
    RED("RED", 0xFFEF4444, 0xFF9E2D2D),
    TEAL("TEAL", 0xFF14B8A6, 0xFF0D7C71),
    GOLD("GOLD", 0xFFF5C742, 0xFFA8851C);

    companion object {
        fun fromKey(key: String?): AppAccent =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: BLUE
    }
}
