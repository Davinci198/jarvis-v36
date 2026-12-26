package com.jarvis.iptv.data.model

object ChannelVisibility {
    private const val XTREAM_SERIES_PREFIX = "series-"
    private const val STALKER_SERIES_PREFIX = "stalker-series-"

    /** Channel ids that represent the parent series of [seriesId]. */
    fun seriesParentIds(seriesId: String?): Set<String> {
        val sid = seriesId?.trim().orEmpty()
        if (sid.isEmpty()) return emptySet()
        return setOf(sid, "$XTREAM_SERIES_PREFIX$sid", "$STALKER_SERIES_PREFIX$sid")
    }

    fun isHidden(channel: Channel, hidden: Set<String>): Boolean {
        if (hidden.isEmpty()) return false
        if (channel.id in hidden) return true
        val sid = channel.seriesId?.trim().orEmpty()
        if (sid.isEmpty()) return false
        return seriesParentIds(sid).any { it in hidden }
    }

    fun filterVisible(channels: List<Channel>, hidden: Set<String>): List<Channel> {
        if (hidden.isEmpty()) return channels
        return channels.filterNot { isHidden(it, hidden) }
    }

    fun filterHidden(channels: List<Channel>, hidden: Set<String>): List<Channel> {
        if (hidden.isEmpty()) return emptyList()
        return channels.filter { isHidden(it, hidden) }
    }

    fun filterHistory(
        entries: List<WatchHistoryEntry>,
        hidden: Set<String>,
    ): List<WatchHistoryEntry> {
        if (hidden.isEmpty()) return entries
        return entries.filterNot { entry ->
            entry.channelId in hidden ||
                seriesParentIds(entry.seriesId).any { it in hidden } ||
                (!entry.seriesId.isNullOrBlank() && entry.seriesId in hidden)
        }
    }
}
