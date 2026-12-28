package com.jarvis.iptv.data.settings

import kotlin.math.abs

object EpgShift {
    const val MIN_MINUTES = -720
    const val MAX_MINUTES = 720
    const val STEP_MINUTES = 30

    fun normalize(minutes: Int): Int = minutes.coerceIn(MIN_MINUTES, MAX_MINUTES)

    fun adjust(currentMinutes: Int, deltaMinutes: Int): Int =
        normalize(normalize(currentMinutes) + deltaMinutes)

    fun shiftMs(minutes: Int): Long = normalize(minutes) * 60_000L

    fun label(minutes: Int): String {
        val safe = normalize(minutes)
        if (safe == 0) return "0 min"
        val sign = if (safe > 0) "+" else "-"
        val total = abs(safe)
        val hours = total / 60
        val mins = total % 60
        return when {
            hours > 0 && mins > 0 -> "$sign$hours h $mins min"
            hours > 0 -> "$sign$hours h"
            else -> "$sign$mins min"
        }
    }
}
