package com.jarvis.iptv.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchHistoryTest {
    private fun channel(
        id: String,
        name: String = "Channel $id",
        kind: ChannelKind = ChannelKind.LIVE,
        group: String? = null,
        logo: String? = null,
    ) = Channel(
        id = id,
        name = name,
        url = "https://example.test/$id.m3u8",
        group = group,
        logo = logo,
        kind = kind,
    )

    @Test
    fun recordPrependsAndDeduplicatesByChannelId() {
        val a = channel("a", name = "Alpha", group = "News", logo = "http://logo/a.png")
        val b = channel("b", name = "Beta", kind = ChannelKind.VOD, group = "Movies")

        val first = WatchHistory.record(emptyList(), a, watchedAt = 1000L)
        assertEquals(
            listOf(WatchHistoryEntry("a", 1000L, "Alpha", ChannelKind.LIVE, "News", "http://logo/a.png")),
            first,
        )

        val second = WatchHistory.record(first, b, watchedAt = 2000L)
        assertEquals(listOf("b", "a"), second.map { it.channelId })

        val updatedA = a.copy(name = "Alpha Renamed")
        val third = WatchHistory.record(second, updatedA, watchedAt = 3000L)
        assertEquals(listOf("a", "b"), third.map { it.channelId })
        assertEquals(3000L, third.first().watchedAt)
        assertEquals("Alpha Renamed", third.first().name)
        assertEquals(2, third.size)
    }

    @Test
    fun recordKeepsOnlyMostRecentEntries() {
        var history = emptyList<WatchHistoryEntry>()
        for (i in 0 until WatchHistory.MAX_ENTRIES + 5) {
            history = WatchHistory.record(history, channel("ch-$i"), watchedAt = i.toLong())
        }
        assertEquals(WatchHistory.MAX_ENTRIES, history.size)
        assertEquals("ch-${WatchHistory.MAX_ENTRIES + 4}", history.first().channelId)
        assertEquals("ch-5", history.last().channelId)
    }
}
