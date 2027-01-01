package com.jarvis.iptv.data.model

import kotlinx.serialization.Serializable

@Serializable
data class SeriesEpisode(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String? = null,
    val channel: Channel,
)

data class SeasonEpisodes(
    val seasonNumber: Int,
    val episodes: List<SeriesEpisode>,
)

fun seasonsForEpisodes(episodes: List<SeriesEpisode>): List<SeasonEpisodes> =
    episodes.groupBy { it.seasonNumber }
        .toSortedMap()
        .map { (season, list) ->
            SeasonEpisodes(
                seasonNumber = season,
                episodes = list.sortedBy { it.episodeNumber },
            )
        }

fun resolveSelectedSeason(
    seasons: List<SeasonEpisodes>,
    selectedSeason: Int?,
): Int? = when {
    seasons.isEmpty() -> null
    seasons.size == 1 -> seasons.first().seasonNumber
    selectedSeason != null && seasons.any { it.seasonNumber == selectedSeason } -> selectedSeason
    else -> null
}

fun seriesEpisodeName(
    seriesName: String,
    season: Int,
    episode: Int,
    title: String?,
): String {
    val base = "$seriesName · S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}"
    val clean = title?.trim().orEmpty()
    return if (clean.isEmpty()) base else "$base · $clean"
}

fun groupEpisodesBySeason(episodes: List<SeriesEpisode>): List<Pair<Int, List<SeriesEpisode>>> =
    seasonsForEpisodes(episodes).map { it.seasonNumber to it.episodes }
