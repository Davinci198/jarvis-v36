package com.jarvis.iptv.data.settings

object RecentChannels {
    val LIMIT_CHOICES = listOf(5, 10, 20, 30)
    const val DEFAULT_LIMIT = 30

    fun normalize(limit: Int): Int = if (limit in LIMIT_CHOICES) limit else DEFAULT_LIMIT
}

object SleepTimer {
    /** Minutes; 0 turns the timer off. */
    val CHOICE_MINUTES = listOf(0, 15, 30, 60, 120, 180)
    const val WARNING_MS = 60_000L

    fun deadlineFrom(nowMs: Long, minutes: Int): Long =
        if (minutes <= 0) 0L else nowMs + minutes * 60_000L

    fun remainingMs(deadlineMs: Long, nowMs: Long): Long =
        if (deadlineMs <= 0L) 0L else (deadlineMs - nowMs).coerceAtLeast(0L)

    fun isWarning(deadlineMs: Long, nowMs: Long): Boolean {
        if (deadlineMs <= 0L) return false
        val remaining = remainingMs(deadlineMs, nowMs)
        return remaining in 1..WARNING_MS
    }

    fun warningSeconds(remainingMs: Long): Int =
        if (remainingMs <= 0L) 0 else ((remainingMs + 999L) / 1000L).toInt()

    fun hudMinutes(remainingMs: Long): Int =
        if (remainingMs <= 0L) 0 else ((remainingMs + 59_999L) / 60_000L).toInt()

    fun formatRemaining(remainingMs: Long): String {
        val totalSeconds = warningSeconds(remainingMs)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%d:%02d", minutes, seconds)
        }
    }
}
