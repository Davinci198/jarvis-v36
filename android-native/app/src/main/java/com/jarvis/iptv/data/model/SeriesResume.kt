package com.jarvis.iptv.data.model

data class SeriesResumeTarget(
    val seasonNumber: Int,
    val episodeNumber: Int,
)

data class SeriesSelection(
    val seasonIndex: Int = 0,
    val episodeIndex: Int = 0,
)

object SeriesResume {
    private const val XTREAM_SERIES_PREFIX = "series-"
    private const val STALKER_SERIES_PREFIX = "stalker-series-"
    private val STALKER_EPISODE_SUFFIX = Regex("-s\\d+-e\\d+$", RegexOption.IGNORE_CASE)
    private val EPISODE_CHANNEL_ID = Regex("^(?:stalker-)?series-(.+)-s\\d+-e\\d+$", RegexOption.IGNORE_CASE)

    fun seriesKey(series: Channel): String? {
        val explicit = series.seriesId?.trim().orEmpty()
        if (explicit.isNotEmpty()) return explicit
        if (series.episodeNumber != null) return null
        val id = series.id.trim()
        return when {
            id.startsWith(STALKER_SERIES_PREFIX) -> id.removePrefix(STALKER_SERIES_PREFIX).takeIf { it.isNotBlank() }
            id.startsWith(XTREAM_SERIES_PREFIX) -> id.removePrefix(XTREAM_SERIES_PREFIX).takeIf { it.isNotBlank() }
            else -> null
        }
    }

    fun seriesKeyOf(entry: WatchHistoryEntry): String? {
        val explicit = entry.seriesId?.trim().orEmpty()
        if (explicit.isNotEmpty()) return explicit
        val rawId = entry.channelId.trim()
        val withoutSuffix = STALKER_EPISODE_SUFFIX.replace(rawId, "")
        return when {
            withoutSuffix.startsWith(STALKER_SERIES_PREFIX) ->
                withoutSuffix.removePrefix(STALKER_SERIES_PREFIX).takeIf { it.isNotBlank() }
            withoutSuffix.startsWith(XTREAM_SERIES_PREFIX) ->
                withoutSuffix.removePrefix(XTREAM_SERIES_PREFIX).takeIf { it.isNotBlank() }
            else -> EPISODE_CHANNEL_ID.matchEntire(rawId)?.groupValues?.getOrNull(1)?.trim()
                ?.takeIf { it.isNotBlank() }
        }
    }

    fun lastWatched(
        history: List<WatchHistoryEntry>,
        series: Channel,
    ): SeriesResumeTarget? {
        val key = seriesKey(series) ?: return null
        return history.asSequence()
            .filter { it.kind == ChannelKind.SERIES }
            .filter { it.seasonNumber != null && it.episodeNumber != null }
            .filter { seriesKeyOf(it) == key }
            .sortedByDescending { it.watchedAt }
            .map { SeriesResumeTarget(it.seasonNumber!!, it.episodeNumber!!) }
            .firstOrNull()
    }

    fun selection(
        seasons: List<SeasonEpisodes>,
        target: SeriesResumeTarget?,
    ): SeriesSelection {
        if (target == null) return SeriesSelection()
        val seasonIndex = seasons.indexOfFirst { it.seasonNumber == target.seasonNumber }
        if (seasonIndex < 0) return SeriesSelection()
        val episodes = seasons[seasonIndex].episodes
        val episodeIndex = episodes.indexOfFirst { it.episodeNumber == target.episodeNumber }
        if (episodeIndex < 0) return SeriesSelection()
        return SeriesSelection(seasonIndex = seasonIndex, episodeIndex = episodeIndex)
    }
}
