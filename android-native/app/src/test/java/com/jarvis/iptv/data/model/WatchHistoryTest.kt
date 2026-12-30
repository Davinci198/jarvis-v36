package com.jarvis.iptv.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun recordKeepsSeriesEpisodeMetadata() {
        val episode = Channel(
            id = "stalker-series-6461:6461-s1-e2",
            name = "A Show · S01E02",
            kind = ChannelKind.SERIES,
            seriesId = "6461:6461",
            seasonNumber = 1,
            episodeNumber = 2,
            year = 2018,
            cmd = "c2Vhc29uMQ==",
            stalker = true,
        )

        val history = WatchHistory.record(emptyList(), episode, watchedAt = 5000L)

        assertEquals(1, history.size)
        val entry = history.single()
        assertEquals(episode.id, entry.channelId)
        assertEquals("A Show · S01E02", entry.name)
        assertEquals(ChannelKind.SERIES, entry.kind)
        assertEquals("6461:6461", entry.seriesId)
        assertEquals(1, entry.seasonNumber)
        assertEquals(2, entry.episodeNumber)
        assertEquals(2018, entry.year)
    }

    @Test
    fun historyIsIsolatedByListId() {
        val ch = channel("same")
        val first = WatchHistory.record(emptyList(), ch, watchedAt = 1000L, listId = "A")
        val second = WatchHistory.record(first, ch, watchedAt = 2000L, listId = "B")

        assertEquals(2, second.size)
        assertEquals(listOf("same"), WatchHistory.forList(second, "A").map { it.channelId })

        val updated = WatchHistory.record(second, ch.copy(name = "Renamed"), watchedAt = 3000L, listId = "A")
        val aEntries = WatchHistory.forList(updated, "A")
        assertEquals(1, aEntries.size)
        assertEquals(3000L, aEntries.first().watchedAt)
        assertEquals("Renamed", aEntries.first().name)
        val bEntries = WatchHistory.forList(updated, "B")
        assertEquals(1, bEntries.size)
        assertEquals(2000L, bEntries.first().watchedAt)
    }

    @Test
    fun removeDropsSingleChannelFromMatchingListOnly() {
        val ch = channel("same")
        val other = channel("other")
        var history = emptyList<WatchHistoryEntry>()
        history = WatchHistory.record(history, ch, watchedAt = 1000L, listId = "A")
        history = WatchHistory.record(history, other, watchedAt = 2000L, listId = "A")
        history = WatchHistory.record(history, ch, watchedAt = 3000L, listId = "B")

        val removedA = WatchHistory.remove(history, "same", listId = "A")
        assertEquals(
            listOf("same" to "B", "other" to "A"),
            removedA.map { it.channelId to it.listId },
        )
        assertEquals(removedA, WatchHistory.remove(removedA, "missing", listId = "A"))

        val removedB = WatchHistory.remove(removedA, "same", listId = "B")
        assertEquals(listOf("other"), removedB.map { it.channelId })

        val nullList = WatchHistory.record(emptyList(), ch, watchedAt = 1L, listId = null)
        assertTrue(WatchHistory.remove(nullList, "same", listId = null).isEmpty())
        assertEquals(1, WatchHistory.remove(nullList, "same", listId = "A").size)
    }
}
