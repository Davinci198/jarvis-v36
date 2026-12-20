package com.jarvis.iptv.data.model

data class SeriesEpisode(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String? = null,
    val channel: Channel,
)

fun seriesEpisodeName(
    seriesName: String,
    season: Int,
    episode: Int,
    title: String?,
): String = seriesName

fun groupEpisodesBySeason(episodes: List<SeriesEpisode>): List<Pair<Int, List<SeriesEpisode>>> =
    emptyList()
