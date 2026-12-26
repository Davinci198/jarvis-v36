package com.jarvis.iptv.ui.channels

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelVisibility
import com.jarvis.iptv.data.model.WatchHistoryEntry

object ChannelHistory {
    const val DEFAULT_LIMIT = 30

    fun recentLive(
        entries: List<WatchHistoryEntry>,
        channels: List<Channel>,
        limit: Int = DEFAULT_LIMIT,
        hidden: Set<String> = emptySet(),
    ): List<Channel> {
        if (entries.isEmpty() || channels.isEmpty() || limit <= 0) return emptyList()
        val visible = ChannelVisibility.filterVisible(channels, hidden)
        val byId = visible.associateBy { it.id }
        return ChannelVisibility.filterHistory(entries, hidden).asSequence()
            .sortedByDescending { it.watchedAt }
            .mapNotNull { byId[it.channelId] }
            .filter { it.kind == ChannelKind.LIVE }
            .distinctBy { it.id }
            .take(limit)
            .toList()
    }
}
