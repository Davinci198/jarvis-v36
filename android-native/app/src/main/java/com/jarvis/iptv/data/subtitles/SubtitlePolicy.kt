package com.jarvis.iptv.data.subtitles

import com.jarvis.iptv.data.model.ChannelKind

/** Minimal view of a text track used by the automatic subtitle policy. */
data class SubtitleTrackInfo(
    val language: String? = null,
    val label: String? = null,
    val mimeType: String? = null,
)

sealed interface AutoSubtitleAction {
    data class SelectEmbedded(val index: Int) : AutoSubtitleAction
    data object SearchOnline : AutoSubtitleAction
    data object None : AutoSubtitleAction
}

object SubtitlePolicy {
    private val ROMANIAN_CODES = setOf("ro", "ron", "rum")
    private val ROMANIAN_LABEL_WORDS = setOf(
        "romana", "romanian", "romanește", "romaneste", "romanesc", "românesc", "românească",
    )

    fun isRomanianLanguage(language: String?): Boolean {
        val code = language?.trim()?.lowercase()
            ?.substringBefore(' ')
            ?.substringBefore('-')
            ?.substringBefore('_')
            .orEmpty()
        return code in ROMANIAN_CODES
    }

    fun isRomanianLabel(label: String?): Boolean {
        val normalized = SubtitleTitle.normalizeForMatch(label.orEmpty())
        if (normalized.isEmpty()) return false
        val tokens = normalized.split(' ').filter { it.isNotEmpty() }
        return tokens.any { it in ROMANIAN_LABEL_WORDS || it == "ro" }
    }

    fun isRomanian(track: SubtitleTrackInfo): Boolean =
        isRomanianLanguage(track.language) || isRomanianLabel(track.label)

    fun chooseEmbeddedRomanian(tracks: List<SubtitleTrackInfo>): Int =
        tracks.indexOfFirst { isRomanian(it) }

    fun canAttachExternal(kind: ChannelKind?): Boolean = kind != null && kind != ChannelKind.LIVE

    fun decide(
        enabled: Boolean,
        manualChoiceMade: Boolean,
        kind: ChannelKind?,
        embeddedRomanianIndex: Int,
        hasExternalSubtitle: Boolean = false,
    ): AutoSubtitleAction {
        if (!enabled || manualChoiceMade) return AutoSubtitleAction.None
        if (embeddedRomanianIndex >= 0) return AutoSubtitleAction.SelectEmbedded(embeddedRomanianIndex)
        if (hasExternalSubtitle) return AutoSubtitleAction.None
        return if (canAttachExternal(kind)) AutoSubtitleAction.SearchOnline else AutoSubtitleAction.None
    }
}

object SubtitleDelay {
    const val STEP_MS = 500L
    const val MAX_MS = 10_000L

    fun adjust(currentMs: Long, deltaMs: Long): Long =
        (currentMs + deltaMs).coerceIn(-MAX_MS, MAX_MS)

    fun adjustSteps(currentMs: Long, steps: Int): Long =
        adjust(currentMs, steps * STEP_MS)

    fun format(ms: Long): String {
        val clamped = ms.coerceIn(-MAX_MS, MAX_MS)
        val sign = when {
            clamped > 0L -> "+"
            clamped < 0L -> "-"
            else -> ""
        }
        val tenths = kotlin.math.abs(clamped) / 100L
        return "$sign${tenths / 10}.${tenths % 10}"
    }

    fun offsetUs(ms: Long): Long = ms * 1000L
}
