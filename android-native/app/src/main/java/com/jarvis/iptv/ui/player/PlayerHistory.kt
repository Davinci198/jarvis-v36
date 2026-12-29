package com.jarvis.iptv.ui.player

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelVisibility
import com.jarvis.iptv.data.model.PlaybackPositionEntry
import com.jarvis.iptv.data.model.SeriesResume
import com.jarvis.iptv.data.model.WatchHistoryEntry

data class PlayerHistoryItem(
    val entry: WatchHistoryEntry,
    val channel: Channel?,
    val positionMs: Long,
    val durationMs: Long,
) {
    val progressFraction: Float?
        get() = if (durationMs > 0L) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            null
        }

    val isResolvable: Boolean
        get() = entry.kind == ChannelKind.SERIES &&
            entry.seasonNumber != null &&
            entry.episodeNumber != null &&
            SeriesResume.seriesKeyOf(entry) != null
}

object PlayerHistory {
    const val DEFAULT_LIMIT = 30

    fun build(
        history: List<WatchHistoryEntry>,
        channels: List<Channel>,
        positions: List<PlaybackPositionEntry>,
        hidden: Set<String> = emptySet(),
        limit: Int = DEFAULT_LIMIT,
    ): List<PlayerHistoryItem> {
        if (history.isEmpty() || limit <= 0) return emptyList()
        val visibleChannels = ChannelVisibility.filterVisible(channels, hidden).associateBy { it.id }
        val positionsById = positions.associateBy { it.channelId }
        return ChannelVisibility.filterHistory(history, hidden)
            .sortedByDescending { it.watchedAt }
            .asSequence()
            .mapNotNull { entry ->
                val channel = visibleChannels[entry.channelId]
                val resolvable = entry.kind == ChannelKind.SERIES &&
                    entry.seasonNumber != null &&
                    entry.episodeNumber != null &&
                    SeriesResume.seriesKeyOf(entry) != null
                if (entry.kind != ChannelKind.SERIES && channel == null) return@mapNotNull null
                if (entry.kind == ChannelKind.SERIES && channel == null && !resolvable) return@mapNotNull null
                val position = positionsById[entry.channelId]
                PlayerHistoryItem(
                    entry = entry,
                    channel = channel,
                    positionMs = position?.positionMs ?: 0L,
                    durationMs = position?.durationMs ?: 0L,
                )
            }
            .distinctBy { item ->
                if (item.entry.kind == ChannelKind.SERIES) {
                    "series:${SeriesResume.seriesKeyOf(item.entry) ?: item.entry.channelId}"
                } else {
                    "channel:${item.entry.channelId}"
                }
            }
            .take(limit)
            .toList()
    }

    fun indexOf(items: List<PlayerHistoryItem>, channel: Channel): Int {
        val seriesKey = if (channel.kind == ChannelKind.SERIES) SeriesResume.seriesKey(channel) else null
        return items.indexOfFirst { item ->
            item.entry.channelId == channel.id ||
                (
                    seriesKey != null &&
                        item.entry.kind == ChannelKind.SERIES &&
                        SeriesResume.seriesKeyOf(item.entry) == seriesKey
                    )
        }
    }
}
