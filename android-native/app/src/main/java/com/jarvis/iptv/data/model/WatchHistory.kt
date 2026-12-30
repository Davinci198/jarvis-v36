package com.jarvis.iptv.data.model

object WatchHistory {
    const val MAX_ENTRIES = 100

    fun record(
        existing: List<WatchHistoryEntry>,
        channel: Channel,
        watchedAt: Long,
        listId: String? = null,
    ): List<WatchHistoryEntry> {
        val entry = WatchHistoryEntry(
            channelId = channel.id,
            watchedAt = watchedAt,
            name = channel.name,
            kind = channel.kind,
            group = channel.group,
            logo = channel.logo,
            seriesId = channel.seriesId,
            seasonNumber = channel.seasonNumber,
            episodeNumber = channel.episodeNumber,
            listId = listId,
            year = channel.year,
        )
        return (listOf(entry) + existing.filterNot { it.channelId == channel.id && it.listId == listId })
            .take(MAX_ENTRIES)
    }

    fun forList(
        existing: List<WatchHistoryEntry>,
        listId: String?,
    ): List<WatchHistoryEntry> = existing.filter { it.listId == listId }

    fun remove(
        existing: List<WatchHistoryEntry>,
        channelId: String,
        listId: String?,
    ): List<WatchHistoryEntry> = existing.filterNot {
        it.channelId == channelId && it.listId == listId
    }
}