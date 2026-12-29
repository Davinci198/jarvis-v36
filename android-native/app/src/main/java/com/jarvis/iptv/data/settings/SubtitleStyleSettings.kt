package com.jarvis.iptv.data.settings

/** Text color choices for both embedded and external subtitles. */
enum class SubtitleColor(val key: String, val argb: Int) {
    WHITE("white", 0xFFFFFFFF.toInt()),
    YELLOW("yellow", 0xFFFFEB3B.toInt()),
    CYAN("cyan", 0xFF00E5FF.toInt()),
    GREEN("green", 0xFF76FF03.toInt()),
    ORANGE("orange", 0xFFFF9800.toInt());

    companion object {
        fun fromKey(key: String?): SubtitleColor =
            entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: WHITE
    }
}

/** Vertical placement of subtitles, from close to the bottom edge to higher up. */
enum class SubtitlePosition(
    val key: String,
    val bottomPaddingFraction: Float,
    val overlayBottomPaddingDp: Int,
) {
    LOW("low", 0.02f, 10),
    NORMAL("normal", 0.08f, 28),
    HIGH("high", 0.20f, 92);

    companion object {
        fun fromKey(key: String?): SubtitlePosition =
            entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: NORMAL
    }
}

/**
 * Pure helpers for subtitle styling. AppSettings stores the keys as plain strings so
 * unknown or corrupted values always normalize to safe defaults.
 */
object SubtitleStyleSettings {
    const val DEFAULT_TEXT_COLOR_KEY = "white"
    const val DEFAULT_POSITION_KEY = "normal"
    const val DEFAULT_OUTLINE = true
    const val DEFAULT_BACKGROUND = true

    val DEFAULT_COLOR: SubtitleColor = SubtitleColor.WHITE
    val DEFAULT_POSITION: SubtitlePosition = SubtitlePosition.NORMAL

    val BACKGROUND_ARGB: Int = 0xB3000000.toInt()
    val OUTLINE_ARGB: Int = 0xFF000000.toInt()
    val NO_COLOR_ARGB: Int = 0x00000000

    fun color(value: String?): SubtitleColor = SubtitleColor.fromKey(value)

    fun position(value: String?): SubtitlePosition = SubtitlePosition.fromKey(value)

    fun normalizeColorKey(value: String?): String = color(value).key

    fun normalizePositionKey(value: String?): String = position(value).key

    fun backgroundArgb(enabled: Boolean): Int = if (enabled) BACKGROUND_ARGB else NO_COLOR_ARGB
}
