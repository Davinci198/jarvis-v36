package com.jarvis.iptv.ui.player

import com.jarvis.iptv.data.epg.EpgProgram
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.SeriesEpisode
import com.jarvis.iptv.ui.channels.ChannelFilters

internal object PlayerChannels {
    fun forPlayer(
        allChannels: List<Channel>,
        favorites: Set<String>,
        activeChannel: Channel,
        activeTabKind: ChannelKind?,
        isFavoritesTab: Boolean,
        activeGroup: String,
        seriesEpisodes: List<SeriesEpisode> = emptyList(),
    ): List<Channel> {
        if (activeChannel.kind == ChannelKind.SERIES && activeChannel.episodeNumber != null) {
            val season = activeChannel.seasonNumber
            val seasonEpisodes = seriesEpisodes
                .filter { season == null || it.seasonNumber == season }
                .sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }))
                .map { it.channel }
            return if (seasonEpisodes.any { it.id == activeChannel.id }) {
                seasonEpisodes
            } else {
                listOf(activeChannel)
            }
        }
        val kindBase = ChannelFilters.forTab(allChannels, activeChannel.kind, favorites)
        val scoped = when {
            isFavoritesTab && activeChannel.id in favorites ->
                kindBase.filter { it.id in favorites }

            activeTabKind == activeChannel.kind ->
                ChannelFilters.filter(kindBase, search = "", group = activeGroup)

            else -> kindBase
        }
        val withActive = if (scoped.any { it.id == activeChannel.id }) {
            scoped
        } else {
            listOf(activeChannel) + scoped
        }
        return withActive.distinctBy { it.id }
    }

    fun stepIndex(currentIndex: Int, delta: Int, size: Int): Int {
        if (size <= 0) return -1
        val base = currentIndex.coerceIn(0, size - 1)
        return ((base + delta) % size + size) % size
    }

    fun selectablePrograms(programs: List<EpgProgram>, nowMs: Long): List<EpgProgram> =
        programs.filter { it.endMs > nowMs }.sortedBy { it.startMs }
}
