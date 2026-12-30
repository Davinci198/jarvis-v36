package com.jarvis.iptv.ui.channels

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelVisibility
import com.jarvis.iptv.data.model.orderedGroupNames

object ChannelFilters {
    const val ALL = "ALL"
    const val UNCATEGORIZED = "UNCATEGORIZED"

    /**
     * Returns the channels shown by a tab. A non-null [kind] selects that kind
     * (LIVE / VOD / SERIES); a null [kind] is the FAVS tab, which keeps only
     * channels whose id is in [favorites], across all kinds.
     */
    fun forTab(
        channels: List<Channel>,
        kind: ChannelKind?,
        favorites: Set<String>,
        hidden: Set<String> = emptySet(),
        favoriteChannels: List<Channel> = emptyList(),
    ): List<Channel> {
        val visible = ChannelVisibility.filterVisible(channels, hidden)
        return if (kind == null) {
            val fromChannels = visible.filter { it.id in favorites }
            val seen = fromChannels.mapTo(HashSet()) { it.id }
            val extras = ChannelVisibility.filterVisible(favoriteChannels, hidden)
                .filter { it.id in favorites && it.id !in seen }
            fromChannels + extras
        } else {
            visible.filter { it.kind == kind }
        }
    }

    fun groupNames(
        channels: List<Channel>,
        providerOrder: List<String> = emptyList(),
    ): List<String> {
        val names = orderedGroupNames(channels, providerOrder).toMutableList()
        if (UNCATEGORIZED !in names && channels.any { normalizeGroup(it).isEmpty() }) {
            names += UNCATEGORIZED
        }
        return names
    }

    fun groups(
        channels: List<Channel>,
        providerOrder: List<String> = emptyList(),
        hidden: Set<String> = emptySet(),
    ): List<String> {
        val hiddenNames = hidden.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        return (listOf(ALL) + groupNames(channels, providerOrder).filterNot { it in hiddenNames }).distinct()
    }

    fun groupCounts(channels: List<Channel>): Map<String, Int> {
        val counts = LinkedHashMap<String, Int>()
        for (channel in channels) {
            val key = normalizeGroup(channel).ifEmpty { UNCATEGORIZED }
            counts[key] = (counts[key] ?: 0) + 1
        }
        return counts
    }

    fun matchesGroup(channel: Channel, group: String): Boolean = when {
        group.isBlank() || group == ALL -> true
        group == UNCATEGORIZED -> normalizeGroup(channel).isEmpty()
        else -> normalizeGroup(channel) == group.trim()
    }

    fun filter(
        channels: List<Channel>,
        search: String,
        group: String,
        hidden: Set<String> = emptySet(),
    ): List<Channel> {
        val query = search.trim()
        return channels.filter { channel ->
            val visible = !ChannelVisibility.isHidden(channel, hidden)
            val matchesSearch = query.isEmpty() ||
                channel.name.contains(query, ignoreCase = true)
            visible && matchesSearch && matchesGroup(channel, group)
        }
    }

    private fun normalizeGroup(channel: Channel): String = channel.group?.trim().orEmpty()
}
