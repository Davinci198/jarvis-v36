package com.jarvis.iptv.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerGesturesTest {
    @Test
    fun horizontalSwipeSeeksOnlyForResumableWithDuration() {
        assertEquals(
            PlayerGestureKind.SEEK,
            PlayerGestures.classify(80f, 4f, 20f, 400f, resumable = true, durationMs = 120_000L),
        )
        assertEquals(
            PlayerGestureKind.NONE,
            PlayerGestures.classify(80f, 4f, 20f, 400f, resumable = false, durationMs = 120_000L),
        )
        assertEquals(
            PlayerGestureKind.NONE,
            PlayerGestures.classify(80f, 4f, 20f, 400f, resumable = true, durationMs = 0L),
        )
        assertEquals(
            PlayerGestureKind.NONE,
            PlayerGestures.classify(80f, 4f, 20f, 0f, resumable = true, durationMs = 120_000L),
        )
    }

    @Test
    fun verticalSwipeUsesLeftHalfForBrightnessAndRightHalfForVolume() {
        assertEquals(
            PlayerGestureKind.BRIGHTNESS,
            PlayerGestures.classify(3f, -90f, 100f, 400f, resumable = true, durationMs = 0L),
        )
        assertEquals(
            PlayerGestureKind.VOLUME,
            PlayerGestures.classify(3f, -90f, 300f, 400f, resumable = true, durationMs = 0L),
        )
        assertEquals(
            PlayerGestureKind.VOLUME,
            PlayerGestures.classify(3f, -90f, 200f, 400f, resumable = true, durationMs = 0L),
        )
    }

    @Test
    fun tinyMovementIsIgnored() {
        assertEquals(
            PlayerGestureKind.NONE,
            PlayerGestures.classify(0.4f, 0.4f, 10f, 400f, resumable = true, durationMs = 10_000L),
        )
    }

    @Test
    fun horizontalTravelMapsFullWidthTo120Seconds() {
        assertEquals(120_000L, PlayerGestures.seekDeltaMs(400f, 400f))
        assertEquals(-60_000L, PlayerGestures.seekDeltaMs(-200f, 400f))
        assertEquals(0L, PlayerGestures.seekDeltaMs(10f, 0f))
    }

    @Test
    fun seekPreviewClampsToDuration() {
        assertEquals(0L, PlayerGestures.seekPreviewMs(10_000L, -300f, 400f, 300_000L))
        assertEquals(300_000L, PlayerGestures.seekPreviewMs(290_000L, 300f, 400f, 300_000L))
        assertEquals(150_000L, PlayerGestures.seekPreviewMs(100_000L, 166.66667f, 400f, 300_000L))
        assertEquals(70_000L, PlayerGestures.seekPreviewMs(70_000L, 100f, 400f, 0L))
    }

    @Test
    fun verticalFractionIsPositiveForUpwardSwipe() {
        assertEquals(0.5f, PlayerGestures.verticalFraction(-200f, 400f), 0.001f)
        assertEquals(-0.25f, PlayerGestures.verticalFraction(100f, 400f), 0.001f)
        assertEquals(0f, PlayerGestures.verticalFraction(-200f, 0f), 0.001f)
    }

    @Test
    fun volumeIndexAndPercentClampToRange() {
        assertEquals(7, PlayerGestures.volumeIndex(5, 0.2f, 10))
        assertEquals(0, PlayerGestures.volumeIndex(1, -0.5f, 10))
        assertEquals(10, PlayerGestures.volumeIndex(9, 0.5f, 10))
        assertEquals(0, PlayerGestures.volumeIndex(5, 0.5f, 0))
        assertEquals(70, PlayerGestures.volumePercent(7, 10))
        assertEquals(100, PlayerGestures.volumePercent(12, 10))
        assertEquals(0, PlayerGestures.volumePercent(1, 0))
    }

    @Test
    fun brightnessUsesHalfDefaultAndClampsToVisibleRange() {
        assertEquals(0.7f, PlayerGestures.brightnessFor(-1f, 0.2f), 0.001f)
        assertEquals(1f, PlayerGestures.brightnessFor(0.9f, 0.5f), 0.001f)
        assertEquals(PlayerGestures.MIN_BRIGHTNESS, PlayerGestures.brightnessFor(0.2f, -0.5f), 0.001f)
        assertEquals(60, PlayerGestures.brightnessPercent(0.6f))
        assertEquals(100, PlayerGestures.brightnessPercent(1.4f))
    }
}
