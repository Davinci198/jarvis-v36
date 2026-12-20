package com.jarvis.iptv.data.model

object WatchHistory {
    const val MAX_ENTRIES = 100

    fun record(
        existing: List<WatchHistoryEntry>,
        channel: Channel,
        watchedAt: Long,
    ): List<WatchHistoryEntry> {
        val entry = WatchHistoryEntry(
            channelId = channel.id,
            watchedAt = watchedAt,
            name = channel.name,
            kind = channel.kind,
            group = channel.group,
            logo = channel.logo,
        )
        return (listOf(entry) + existing.filterNot { it.channelId == channel.id })
            .take(MAX_ENTRIES)
    }
}
