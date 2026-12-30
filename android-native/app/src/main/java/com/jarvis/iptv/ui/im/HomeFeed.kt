package com.jarvis.iptv.ui.im

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelVisibility
import com.jarvis.iptv.data.model.PlaybackPositionEntry
import com.jarvis.iptv.data.model.WatchHistoryEntry
import com.jarvis.iptv.ui.channels.ChannelFilters

internal data class HomeContinueItem(
    val entry: WatchHistoryEntry,
    val positionMs: Long,
    val updatedAt: Long,
)

internal object HomeFeed {
    const val DEFAULT_LIMIT = 12

    fun continueWatching(
        history: List<WatchHistoryEntry>,
        positions: List<PlaybackPositionEntry>,
        hiddenChannelIds: Set<String> = emptySet(),
        limit: Int = DEFAULT_LIMIT,
    ): List<HomeContinueItem> {
        if (limit <= 0) return emptyList()
        val hiddenIds = hiddenChannelIds
        val visibleEntries = ChannelVisibility.filterHistory(history, hiddenIds).associateBy { it.channelId }
        return positions
            .asSequence()
            .sortedByDescending { it.updatedAt }
            .mapNotNull { position ->
                if (position.channelId in hiddenIds) return@mapNotNull null
                val entry = visibleEntries[position.channelId] ?: return@mapNotNull null
                HomeContinueItem(entry = entry, positionMs = position.positionMs, updatedAt = position.updatedAt)
            }
            .distinctBy { it.entry.channelId }
            .take(limit)
            .toList()
    }

    fun recent(
        history: List<WatchHistoryEntry>,
        hiddenChannelIds: Set<String> = emptySet(),
        limit: Int = DEFAULT_LIMIT,
    ): List<WatchHistoryEntry> {
        if (limit <= 0) return emptyList()
        return ChannelVisibility.filterHistory(history, hiddenChannelIds)
            .sortedByDescending { it.watchedAt }
            .distinctBy { it.channelId }
            .take(limit)
    }

    fun favoriteChannels(
        channels: List<Channel>,
        favorites: Set<String>,
        hiddenChannelIds: Set<String> = emptySet(),
        limit: Int = DEFAULT_LIMIT,
        favoriteChannels: List<Channel> = emptyList(),
    ): List<Channel> {
        if (limit <= 0) return emptyList()
        return ChannelFilters.forTab(
            channels,
            null,
            favorites,
            hidden = hiddenChannelIds,
            favoriteChannels = favoriteChannels,
        ).take(limit)
    }

    fun liveChannels(
        channels: List<Channel>,
        hiddenChannelIds: Set<String> = emptySet(),
        limit: Int = DEFAULT_LIMIT,
    ): List<Channel> {
        if (limit <= 0) return emptyList()
        return ChannelFilters.forTab(channels, ChannelKind.LIVE, emptySet(), hidden = hiddenChannelIds).take(limit)
    }
}
