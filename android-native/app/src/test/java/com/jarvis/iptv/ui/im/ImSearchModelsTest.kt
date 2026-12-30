package com.jarvis.iptv.ui.im

import com.jarvis.iptv.data.epg.EpgProgram
import com.jarvis.iptv.data.epg.EpgState
import com.jarvis.iptv.data.model.ActiveProviderChannels
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImSearchModelsTest {
    private fun channel(
        id: String,
        name: String,
        group: String? = null,
        kind: ChannelKind = ChannelKind.LIVE,
    ) = Channel(id = id, name = name, url = "http://example.com/$id", group = group, kind = kind)

    @Test
    fun candidatesFlattenActiveProvidersAndSkipOwnHiddenChannels() {
        val providers = listOf(
            ActiveProviderChannels(
                listId = "list-a",
                providerName = "Alpha",
                channels = listOf(
                    channel("same", "A Same", "News"),
                    channel("a-hidden", "A Hidden", "News"),
                ),
                hiddenChannelIds = setOf("a-hidden"),
            ),
            ActiveProviderChannels(
                listId = "list-b",
                providerName = "Beta",
                channels = listOf(
                    channel("same", "B Same", "Sport"),
                    channel("b-ok", "B OK", "Sport"),
                ),
                hiddenChannelIds = emptySet(),
            ),
        )

        val candidates = ImSearchModel.candidates(providers, fallbackChannels = emptyList())

        assertEquals(listOf("list-a|same", "list-b|same", "list-b|b-ok"), candidates.map { it.key })
        assertEquals(listOf("Alpha", "Beta", "Beta"), candidates.map { it.providerName })
        assertEquals("A Same", candidates[0].channel.name)
        assertEquals("B Same", candidates[1].channel.name)
    }

    @Test
    fun candidatesFallBackToCurrentProviderWhenSnapshotEmpty() {
        val current = listOf(
            channel("a-1", "One"),
            channel("a-hidden", "Hidden"),
        )

        val candidates = ImSearchModel.candidates(
            providers = emptyList(),
            fallbackChannels = current,
            fallbackHiddenIds = setOf("a-hidden"),
            fallbackProviderName = "Alpha",
        )

        assertEquals(listOf("a-1"), candidates.map { it.channel.id })
        assertNull(candidates.single().listId)
        assertEquals("Alpha", candidates.single().providerName)
        assertEquals("|a-1", candidates.single().key)
    }

    @Test
    fun searchMatchesNameAndGroupIgnoringCaseAndTrimsQuery() {
        val candidates = listOf(
            ImSearchResult("list-a", "Alpha", channel("1", "RAI 1 HD", "Italia")),
            ImSearchResult("list-b", "Beta", channel("2", "Digi Sport 1", "Sport")),
            ImSearchResult("list-b", "Beta", channel("3", "Movie", "Italia Cinema", ChannelKind.VOD)),
        )

        assertEquals(listOf("1", "3"), ImSearchModel.search(candidates, null, "  italia ").map { it.channel.id })
        assertEquals(listOf("2"), ImSearchModel.search(candidates, null, "sport").map { it.channel.id })
        assertEquals(emptyList<String>(), ImSearchModel.search(candidates, null, "   ").map { it.channel.id })
        assertTrue(ImSearchModel.search(candidates, null, "missing").isEmpty())
    }

    @Test
    fun searchFiltersByKindIncludingSameNameAcrossKinds() {
        val candidates = listOf(
            ImSearchResult("list-a", "Alpha", channel("live", "Same", "News", ChannelKind.LIVE)),
            ImSearchResult("list-b", "Beta", channel("vod", "Same", "News", ChannelKind.VOD)),
            ImSearchResult("list-b", "Beta", channel("series", "Same", "News", ChannelKind.SERIES)),
        )

        assertEquals(listOf("live"), ImSearchModel.search(candidates, ChannelKind.LIVE, "same").map { it.channel.id })
        assertEquals(listOf("vod"), ImSearchModel.search(candidates, ChannelKind.VOD, "same").map { it.channel.id })
        assertEquals(listOf("series"), ImSearchModel.search(candidates, ChannelKind.SERIES, "same").map { it.channel.id })
        assertEquals(3, ImSearchModel.search(candidates, null, "same").size)
    }

    @Test
    fun mergeAddsRemoteResultsWithoutDuplicatesOrWrongKinds() {
        val local = listOf(
            ImSearchResult("list-a", "Alpha", channel("series-1", "Matrix Show", "Shows", ChannelKind.SERIES)),
        )
        val remote = listOf(
            ImSearchResult("list-a", "Alpha", channel("series-1", "Matrix Show", "Shows", ChannelKind.SERIES)),
            ImSearchResult("list-a", "Alpha", channel("series-2", "Matrix Reloaded", "Shows", ChannelKind.SERIES)),
            ImSearchResult("list-a", "Alpha", channel("movie-1", "Matrix Movie", "Films", ChannelKind.VOD)),
        )

        val merged = ImSearchModel.merge(local, remote, ChannelKind.SERIES)

        assertEquals(listOf("series-1", "series-2"), merged.map { it.channel.id })
        assertEquals(listOf("series-1", "series-2", "movie-1"), ImSearchModel.merge(local, remote, null).map { it.channel.id })
    }

    @Test
    fun searchProgramsMatchesTitleAndDescriptionForUpcomingPrograms() {
        val live = channel("live-1", "Pro TV", "News", ChannelKind.LIVE)
        val vod = channel("vod-1", "Movie", "News", ChannelKind.VOD)
        val candidates = listOf(
            ImSearchResult("list-a", "Alpha", live),
            ImSearchResult("list-a", "Alpha", vod),
        )
        val epg = EpgState(
            sourceId = "src",
            channelPrograms = mapOf(
                "live-1" to listOf(
                    EpgProgram(startMs = 1_000L, endMs = 2_000L, title = "Past show"),
                    EpgProgram(startMs = 5_000L, endMs = 6_000L, title = "Evening News"),
                    EpgProgram(
                        startMs = 7_000L,
                        endMs = 8_000L,
                        title = "Documentary",
                        description = "A story about space",
                    ),
                ),
                "vod-1" to listOf(EpgProgram(startMs = 5_000L, endMs = 6_000L, title = "News movie")),
            ),
        )

        val news = ImSearchModel.searchPrograms(candidates, epg, ChannelKind.LIVE, "news", nowMs = 3_000L)
        assertEquals(listOf("Evening News"), news.map { it.program.title })
        assertEquals("live-1", news.single().channel.id)

        val byDescription = ImSearchModel.searchPrograms(candidates, epg, null, "space", nowMs = 3_000L)
        assertEquals(listOf("Documentary"), byDescription.map { it.program.title })
        assertTrue(ImSearchModel.searchPrograms(candidates, epg, ChannelKind.VOD, "news", nowMs = 3_000L).isEmpty())
        assertTrue(ImSearchModel.searchPrograms(candidates, epg, ChannelKind.LIVE, "past", nowMs = 3_000L).isEmpty())
    }
}
