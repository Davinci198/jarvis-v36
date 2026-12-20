package com.jarvis.iptv.ui.channels

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind

object ChannelFilters {
    /**
     * Returns the channels shown by a tab. A non-null [kind] selects that kind
     * (LIVE / VOD / SERIES); a null [kind] is the FAVS tab, which keeps only
     * channels whose id is in [favorites], across all kinds.
     */
    fun forTab(
        channels: List<Channel>,
        kind: ChannelKind?,
        favorites: Set<String>,
    ): List<Channel> = if (kind == null) {
        channels.filter { it.id in favorites }
    } else {
        channels.filter { it.kind == kind }
    }

    fun groups(channels: List<Channel>): List<String> {
        val groups = channels
            .mapNotNull { it.group?.trim()?.takeIf { group -> group.isNotEmpty() } }
            .distinct()
            .sorted()
        return listOf("ALL") + groups
    }

    fun filter(channels: List<Channel>, search: String, group: String): List<Channel> {
        val query = search.trim()
        return channels.filter { channel ->
            val matchesSearch = query.isEmpty() ||
                channel.name.contains(query, ignoreCase = true)
            val matchesGroup = group.isBlank() ||
                group == "ALL" ||
                channel.group == group
            matchesSearch && matchesGroup
        }
    }
}
