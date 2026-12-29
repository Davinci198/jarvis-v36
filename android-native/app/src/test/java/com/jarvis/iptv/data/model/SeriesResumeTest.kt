package com.jarvis.iptv.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeriesResumeTest {
    private fun series(id: String, seriesId: String? = null) = Channel(
        id = id,
        name = "Series $id",
        kind = ChannelKind.SERIES,
        seriesId = seriesId,
    )

    private fun history(
        channelId: String,
        season: Int,
        episode: Int,
        watchedAt: Long,
        seriesId: String? = null,
    ) = WatchHistoryEntry(
        channelId = channelId,
        watchedAt = watchedAt,
        name = "Episode S${season}E${episode}",
        kind = ChannelKind.SERIES,
        seriesId = seriesId,
        seasonNumber = season,
        episodeNumber = episode,
    )

    @Test
    fun seriesKeyUsesExplicitIdOrKnownPrefixes() {
        assertEquals("123", SeriesResume.seriesKey(series("anything", "123")))
        assertEquals("123", SeriesResume.seriesKey(series("series-123")))
        assertEquals("123", SeriesResume.seriesKey(series("stalker-series-123")))
        assertNull(SeriesResume.seriesKey(series("live-1")))
    }

    @Test
    fun seriesKeyOfExtractsFromHistoryChannelId() {
        assertEquals("7", SeriesResume.seriesKeyOf(history("series-7-s3-e16", 3, 16, 10L)))
        assertEquals(
            "80:80",
            SeriesResume.seriesKeyOf(history("stalker-series-80:80-s3-e16", 3, 16, 10L)),
        )
        assertEquals("9", SeriesResume.seriesKeyOf(history("any", 1, 1, 10L, seriesId = "9")))
    }

    @Test
    fun lastWatchedPicksMostRecentEpisodeOfThatSeriesOnly() {
        val target = series("stalker-series-80:80")
        val history = listOf(
            history("stalker-series-80:80-s1-e1", 1, 1, 100L),
            history("stalker-series-80:80-s3-e16", 3, 16, 300L),
            history("stalker-series-80:80-s2-e4", 2, 4, 200L),
            history("stalker-series-99:99-s5-e5", 5, 5, 999L),
        )

        assertEquals(
            SeriesResumeTarget(3, 16),
            SeriesResume.lastWatched(history, target),
        )
        assertNull(SeriesResume.lastWatched(history, series("series-555")))
        assertNull(SeriesResume.lastWatched(emptyList(), target))
    }

    @Test
    fun selectionFindsSeasonAndEpisodeIndices() {
        val seasons = listOf(
            SeasonEpisodes(
                1,
                listOf(
                    SeriesEpisode(1, 1, "Pilot", Channel("s1e1", "S1E1", kind = ChannelKind.SERIES)),
                    SeriesEpisode(1, 2, "Two", Channel("s1e2", "S1E2", kind = ChannelKind.SERIES)),
                ),
            ),
            SeasonEpisodes(
                3,
                listOf(
                    SeriesEpisode(3, 15, "Fifteen", Channel("s3e15", "S3E15", kind = ChannelKind.SERIES)),
                    SeriesEpisode(3, 16, "Sixteen", Channel("s3e16", "S3E16", kind = ChannelKind.SERIES)),
                    SeriesEpisode(3, 17, "Seventeen", Channel("s3e17", "S3E17", kind = ChannelKind.SERIES)),
                ),
            ),
        )

        assertEquals(
            SeriesSelection(seasonIndex = 1, episodeIndex = 1),
            SeriesResume.selection(seasons, SeriesResumeTarget(3, 16)),
        )
    }

    @Test
    fun selectionFallsBackToStartWhenTargetMissing() {
        val seasons = listOf(
            SeasonEpisodes(
                1,
                listOf(SeriesEpisode(1, 1, "Pilot", Channel("s1e1", "S1E1", kind = ChannelKind.SERIES))),
            ),
        )

        assertEquals(SeriesSelection(), SeriesResume.selection(seasons, null))
        assertEquals(SeriesSelection(), SeriesResume.selection(seasons, SeriesResumeTarget(9, 1)))
        assertEquals(SeriesSelection(), SeriesResume.selection(seasons, SeriesResumeTarget(1, 99)))
        assertEquals(SeriesSelection(), SeriesResume.selection(emptyList(), SeriesResumeTarget(1, 1)))
    }
}
