package com.jarvis.iptv.ui.player

import java.util.Locale

internal object PlayerSeek {
    const val STEP_MS = 10_000L
    const val END_MARGIN_MS = 15_000L
    const val HOLD_START_DELAY_MS = 450L
    const val HOLD_REPEAT_MS = 300L

    fun seekTarget(currentMs: Long, deltaMs: Long, durationMs: Long): Long {
        val raw = (currentMs.coerceAtLeast(0L) + deltaMs).coerceAtLeast(0L)
        return if (durationMs > 0L) raw.coerceAtMost(durationMs) else raw
    }

    fun progress(positionMs: Long, durationMs: Long): Float {
        if (durationMs <= 0L) return 0f
        return (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    fun positionAt(fraction: Float, durationMs: Long): Long {
        if (durationMs <= 0L) return 0L
        val clamped = fraction.coerceIn(0f, 1f)
        return (clamped * durationMs.toFloat()).toLong().coerceIn(0L, durationMs)
    }

    fun resumePosition(savedMs: Long, durationMs: Long): Long {
        if (savedMs <= 0L) return 0L
        if (durationMs > 0L && savedMs >= durationMs - END_MARGIN_MS) return 0L
        return savedMs
    }

    fun saveablePosition(positionMs: Long, durationMs: Long): Long? {
        if (positionMs <= 0L || durationMs <= 0L) return null
        if (positionMs >= durationMs - END_MARGIN_MS) return null
        return positionMs
    }

    fun formatTime(ms: Long): String {
        val totalSeconds = ms.coerceAtLeast(0L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}
