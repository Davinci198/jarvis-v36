package com.jarvis.iptv.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPositionsTest {
    @Test
    fun recordKeepsLatestPositionPerChannel() {
        val first = PlaybackPositions.record(emptyList(), "ch-1", 10_000L, 1000L)
        val second = PlaybackPositions.record(first, "ch-2", 20_000L, 2000L)
        val updated = PlaybackPositions.record(second, "ch-1", 30_000L, 3000L)

        assertEquals(listOf("ch-1", "ch-2"), updated.map { it.channelId })
        assertEquals(30_000L, updated.first().positionMs)
        assertEquals(3_000L, updated.first().updatedAt)
        assertEquals(20_000L, updated[1].positionMs)
    }

    @Test
    fun recordCapsEntriesAtMax() {
        var entries = emptyList<PlaybackPositionEntry>()
        for (i in 0 until PlaybackPositions.MAX_ENTRIES + 5) {
            entries = PlaybackPositions.record(entries, "ch-$i", i.toLong(), i.toLong())
        }

        assertEquals(PlaybackPositions.MAX_ENTRIES, entries.size)
        assertEquals("ch-${PlaybackPositions.MAX_ENTRIES + 4}", entries.first().channelId)
        assertTrue(entries.none { it.channelId == "ch-0" })
    }

    @Test
    fun positionForReturnsSavedValueOrZero() {
        val entries = listOf(PlaybackPositionEntry("ch-1", 42_000L, 1000L))

        assertEquals(42_000L, PlaybackPositions.positionFor(entries, "ch-1"))
        assertEquals(0L, PlaybackPositions.positionFor(entries, "missing"))
    }

    @Test
    fun clearRemovesOnlyMatchingChannel() {
        val entries = listOf(
            PlaybackPositionEntry("ch-1", 42_000L, 1000L),
            PlaybackPositionEntry("ch-2", 15_000L, 2000L),
        )

        assertEquals(listOf("ch-2"), PlaybackPositions.clear(entries, "ch-1").map { it.channelId })
    }

    @Test
    fun playbackPositionsAreIsolatedByListId() {
        val first = PlaybackPositions.record(emptyList(), "same", 100L, 10L, "A")
        val second = PlaybackPositions.record(first, "same", 200L, 20L, "B")

        assertEquals(100L, PlaybackPositions.positionFor(second, "same", "A"))
        assertEquals(200L, PlaybackPositions.positionFor(second, "same", "B"))
        val cleared = PlaybackPositions.clear(second, "same", "A")
        assertEquals(0L, PlaybackPositions.positionFor(cleared, "same", "A"))
        assertEquals(200L, PlaybackPositions.positionFor(cleared, "same", "B"))
        assertEquals(listOf("same"), PlaybackPositions.forList(cleared, "B").map { it.channelId })
    }
}
