package com.jarvis.iptv.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeriesEpisodesTest {
    private fun episode(season: Int, number: Int, title: String? = null) = SeriesEpisode(
        seasonNumber = season,
        episodeNumber = number,
        title = title,
        channel = Channel(
            id = "ep-$season-$number",
            name = "Episode",
            kind = ChannelKind.SERIES,
            seriesId = "1",
            seasonNumber = season,
            episodeNumber = number,
        ),
    )

    @Test
    fun seriesEpisodeNameFormatsSeasonEpisodeAndOptionalTitle() {
        assertEquals("A Show · S01E02", seriesEpisodeName("A Show", 1, 2, null))
        assertEquals("A Show · S02E10", seriesEpisodeName("A Show", 2, 10, "  "))
        assertEquals("A Show · S01E01 · Pilot", seriesEpisodeName("A Show", 1, 1, " Pilot "))
    }

    @Test
    fun groupEpisodesBySeasonSortsSeasonsAndEpisodes() {
        val grouped = groupEpisodesBySeason(
            listOf(episode(2, 1), episode(1, 2), episode(1, 1), episode(2, 2)),
        )

        assertEquals(listOf(1, 2), grouped.map { it.first })
        assertEquals(listOf(1, 2), grouped[0].second.map { it.episodeNumber })
        assertEquals(listOf(1, 2), grouped[1].second.map { it.episodeNumber })
    }

    @Test
    fun seasonsForEpisodesGroupsAndSortsSeasonsAndEpisodes() {
        val seasons = seasonsForEpisodes(
            listOf(episode(2, 2), episode(1, 2), episode(2, 1), episode(1, 1)),
        )

        assertEquals(listOf(1, 2), seasons.map { it.seasonNumber })
        assertEquals(listOf(1, 2), seasons[0].episodes.map { it.episodeNumber })
        assertEquals(listOf(1, 2), seasons[1].episodes.map { it.episodeNumber })
    }

    @Test
    fun resolveSelectedSeasonAutoSelectsSingleSeasonAndRequiresChoiceForMultiple() {
        val one = seasonsForEpisodes(listOf(episode(1, 1), episode(1, 2)))
        val two = seasonsForEpisodes(listOf(episode(1, 1), episode(2, 1)))

        assertEquals(1, resolveSelectedSeason(one, null))
        assertNull(resolveSelectedSeason(two, null))
        assertEquals(2, resolveSelectedSeason(two, 2))
        assertNull(resolveSelectedSeason(two, 9))
        assertNull(resolveSelectedSeason(emptyList(), null))
    }
}
