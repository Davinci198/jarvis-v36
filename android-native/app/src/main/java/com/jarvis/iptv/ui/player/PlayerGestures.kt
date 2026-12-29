package com.jarvis.iptv.ui.player

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class PlayerGestureKind {
    NONE,
    SEEK,
    VOLUME,
    BRIGHTNESS,
}

/**
 * Pure classification and math for phone player touch gestures.
 * Horizontal drags seek only for resumable items with a known duration;
 * vertical drags control brightness on the left half and media volume on the right half.
 */
object PlayerGestures {
    const val SEEK_FULL_WIDTH_MS = 120_000L
    const val MIN_BRIGHTNESS = 0.05f
    const val DEFAULT_BRIGHTNESS = 0.5f

    fun classify(
        totalDx: Float,
        totalDy: Float,
        startX: Float,
        width: Float,
        resumable: Boolean,
        durationMs: Long,
    ): PlayerGestureKind {
        if (width <= 0f) return PlayerGestureKind.NONE
        val absX = abs(totalDx)
        val absY = abs(totalDy)
        if (absX < 1f && absY < 1f) return PlayerGestureKind.NONE
        return if (absX > absY) {
            if (resumable && durationMs > 0L) PlayerGestureKind.SEEK else PlayerGestureKind.NONE
        } else {
            if (startX < width / 2f) PlayerGestureKind.BRIGHTNESS else PlayerGestureKind.VOLUME
        }
    }

    /** Horizontal travel across the full width equals +/-120 seconds. */
    fun seekDeltaMs(dx: Float, width: Float): Long {
        if (width <= 0f) return 0L
        return (dx / width * SEEK_FULL_WIDTH_MS).roundToLong()
    }

    fun seekPreviewMs(startMs: Long, dx: Float, width: Float, durationMs: Long): Long {
        val start = startMs.coerceAtLeast(0L)
        if (durationMs <= 0L) return start
        return (start + seekDeltaMs(dx, width)).coerceIn(0L, durationMs)
    }

    /** Positive dragFraction means an upward swipe. */
    fun verticalFraction(totalDy: Float, height: Float): Float =
        if (height <= 0f) 0f else (-totalDy / height).coerceIn(-1f, 1f)

    fun volumeIndex(startVolume: Int, dragUpFraction: Float, maxVolume: Int): Int {
        if (maxVolume <= 0) return 0
        return (startVolume + dragUpFraction * maxVolume).roundToInt().coerceIn(0, maxVolume)
    }

    fun volumePercent(volumeIndex: Int, maxVolume: Int): Int {
        if (maxVolume <= 0) return 0
        return (volumeIndex.coerceIn(0, maxVolume) * 100f / maxVolume).roundToInt()
    }

    fun brightnessFor(startBrightness: Float, dragUpFraction: Float): Float {
        val base = if (startBrightness < 0f) DEFAULT_BRIGHTNESS else startBrightness
        return (base + dragUpFraction).coerceIn(MIN_BRIGHTNESS, 1f)
    }

    fun brightnessPercent(brightness: Float): Int =
        (brightness.coerceIn(0f, 1f) * 100f).roundToInt()
}
