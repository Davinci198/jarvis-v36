package com.jarvis.iptv.ui.player

import com.jarvis.iptv.data.epg.EpgProgram
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelVisibility
import com.jarvis.iptv.data.model.PlaybackTarget
import com.jarvis.iptv.data.model.SeriesEpisode
import com.jarvis.iptv.ui.channels.ChannelFilters

internal object PlayerChannels {
    /** True when both targets point at the same channel; a null listId matches any provider. */
    fun sameTarget(a: PlaybackTarget, b: PlaybackTarget): Boolean =
        sameTarget(a.listId, a.channel.id, b)

    fun sameTarget(listId: String?, channelId: String, other: PlaybackTarget): Boolean =
        other.channel.id == channelId && (listId == null || other.listId == null || other.listId == listId)

    fun targetIndex(targets: List<PlaybackTarget>, listId: String?, channelId: String): Int =
        targets.indexOfFirst { sameTarget(listId, channelId, it) }

    fun targetIndex(targets: List<PlaybackTarget>, current: PlaybackTarget): Int =
        targets.indexOfFirst { sameTarget(current, it) }
    fun forPlayer(
        allChannels: List<Channel>,
        favorites: Set<String>,
        activeChannel: Channel,
        activeTabKind: ChannelKind?,
        isFavoritesTab: Boolean,
        activeGroup: String,
        seriesEpisodes: List<SeriesEpisode> = emptyList(),
        hiddenChannelIds: Set<String> = emptySet(),
    ): List<Channel> {
        if (activeChannel.kind == ChannelKind.SERIES && activeChannel.episodeNumber != null) {
            val season = activeChannel.seasonNumber
            val activeSeriesId = activeChannel.seriesId
            val seasonEpisodes = seriesEpisodes
                .filter { it.channel.seriesId == activeSeriesId }
                .filter { !ChannelVisibility.isHidden(it.channel, hiddenChannelIds) }
                .filter { season == null || it.seasonNumber == season }
                .sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }))
                .map { it.channel }
            return if (seasonEpisodes.any { it.id == activeChannel.id }) {
                seasonEpisodes
            } else {
                listOf(activeChannel)
            }
        }
        val visibleAll = ChannelVisibility.filterVisible(allChannels, hiddenChannelIds)
        val kindBase = ChannelFilters.forTab(visibleAll, activeChannel.kind, favorites)
        val scoped = when {
            isFavoritesTab ->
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
