package com.jarvis.iptv.data.subtitles

/** A single timed subtitle line/multiline block parsed from an SRT file. */
data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

/**
 * Minimal SRT parser and lookup used to render downloaded subtitles in a Compose overlay.
 * Keeping external subtitles out of ExoPlayer's MediaItem avoids restarting/reopening the
 * network stream when a subtitle is attached mid-playback.
 */
object SubtitleCues {
    private val TIME_RANGE = Regex(
        """(\d{1,3}):(\d{2}):(\d{2})[.,](\d{1,3})\s*-->\s*(\d{1,3}):(\d{2}):(\d{2})[.,](\d{1,3})""",
    )
    private val HTML_TAG = Regex("""<[^>]*>""")
    private val ASS_OVERRIDE = Regex("""\{\\[^}]*\}""")

    fun parse(srt: String): List<SubtitleCue> {
        if (srt.isBlank()) return emptyList()
        val normalized = srt.removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        val blocks = normalized.split(Regex("""\n[ \t]*\n"""))
        val cues = ArrayList<SubtitleCue>()
        for (block in blocks) {
            val lines = block.lines()
            val timeIndex = lines.indexOfFirst { TIME_RANGE.containsMatchIn(it) }
            if (timeIndex < 0) continue
            val match = TIME_RANGE.find(lines[timeIndex]) ?: continue
            val startMs = parseTimestamp(match.groupValues, 1)
            val endMs = parseTimestamp(match.groupValues, 5)
            if (endMs <= startMs) continue
            val textLines = lines.drop(timeIndex + 1)
                .map { cleanText(it) }
                .filter { it.isNotEmpty() }
            if (textLines.isEmpty()) continue
            cues += SubtitleCue(startMs, endMs, textLines.joinToString("\n"))
        }
        return cues.sortedBy { it.startMs }
    }

    /** Returns the text of all cues active at [positionMs], or null outside cues. */
    fun textAt(cues: List<SubtitleCue>, positionMs: Long): String? {
        if (cues.isEmpty() || positionMs < 0L) return null
        var text: StringBuilder? = null
        for (cue in cues) {
            if (cue.startMs > positionMs) break
            if (positionMs < cue.endMs) {
                if (text == null) text = StringBuilder(cue.text) else text.append('\n').append(cue.text)
            }
        }
        return text?.toString()
    }

    /** Positive [delayMs] shows subtitles later (same sign convention as the text renderer offset). */
    fun textAtWithDelay(cues: List<SubtitleCue>, positionMs: Long, delayMs: Long): String? =
        textAt(cues, positionMs - delayMs)

    private fun parseTimestamp(values: List<String>, offset: Int): Long {
        val hours = values[offset].toLong()
        val minutes = values[offset + 1].toLong()
        val seconds = values[offset + 2].toLong()
        val millis = values[offset + 3].padEnd(3, '0').take(3).toLong()
        return hours * 3_600_000L + minutes * 60_000L + seconds * 1_000L + millis
    }

    private fun cleanText(line: String): String =
        line.replace(HTML_TAG, "")
            .replace(ASS_OVERRIDE, "")
            .trim()
}
