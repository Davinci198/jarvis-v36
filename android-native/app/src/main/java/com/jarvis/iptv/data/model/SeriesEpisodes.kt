package com.jarvis.iptv.data.model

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

fun seasonsForEpisodes(episodes: List<SeriesEpisode>): List<SeasonEpisodes> = emptyList()

fun resolveSelectedSeason(
    seasons: List<SeasonEpisodes>,
    selectedSeason: Int?,
): Int? = null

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
    episodes.groupBy { it.seasonNumber }
        .toSortedMap()
        .map { (season, list) -> season to list.sortedBy { it.episodeNumber } }
