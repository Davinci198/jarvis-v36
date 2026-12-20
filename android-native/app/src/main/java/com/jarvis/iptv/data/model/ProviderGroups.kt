package com.jarvis.iptv.data.model

import kotlinx.serialization.Serializable

@Serializable
data class ProviderGroups(
    val live: List<String> = emptyList(),
    val vod: List<String> = emptyList(),
    val series: List<String> = emptyList(),
) {
    fun forKind(kind: ChannelKind): List<String> = when (kind) {
        ChannelKind.LIVE -> live
        ChannelKind.VOD -> vod
        ChannelKind.SERIES -> series
    }

    fun isEmpty(): Boolean = live.isEmpty() && vod.isEmpty() && series.isEmpty()
}

fun ProviderGroups.withKind(kind: ChannelKind, names: List<String>): ProviderGroups = when (kind) {
    ChannelKind.LIVE -> copy(live = names)
    ChannelKind.VOD -> copy(vod = names)
    ChannelKind.SERIES -> copy(series = names)
}

fun deriveProviderGroups(channels: List<Channel>): ProviderGroups = ProviderGroups(
    live = groupNamesInOrder(channels, ChannelKind.LIVE),
    vod = groupNamesInOrder(channels, ChannelKind.VOD),
    series = groupNamesInOrder(channels, ChannelKind.SERIES),
)

fun orderedGroupNames(channels: List<Channel>, providerOrder: List<String>): List<String> {
    val present = channels
        .mapNotNull { it.group?.trim()?.takeIf { name -> name.isNotEmpty() } }
        .distinct()
    val presentSet = present.toSet()
    val ordered = LinkedHashSet<String>()
    for (raw in providerOrder) {
        val name = raw.trim()
        if (name.isNotEmpty() && name in presentSet) ordered += name
    }
    ordered += present
    return ordered.toList()
}

private fun groupNamesInOrder(channels: List<Channel>, kind: ChannelKind): List<String> =
    channels.asSequence()
        .filter { it.kind == kind }
        .mapNotNull { it.group?.trim()?.takeIf { name -> name.isNotEmpty() } }
        .distinct()
        .toList()
