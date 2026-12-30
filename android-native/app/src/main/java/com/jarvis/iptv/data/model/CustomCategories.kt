package com.jarvis.iptv.data.model

import kotlinx.serialization.Serializable

/**
 * Stable reference to a channel owned by a provider list. Channel IDs are only
 * unique inside one provider, so categories store the composite reference and
 * resolve the live [Channel] at render/play time.
 */
@Serializable
data class ChannelRef(
    val listId: String,
    val channelId: String,
) {
    val key: String get() = "$listId|$channelId"
}

@Serializable
data class CustomCategory(
    val id: String,
    val name: String,
    val entries: List<ChannelRef> = emptyList(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

data class ResolvedCategoryEntry(
    val listId: String,
    val channelId: String,
    val channel: Channel?,
    val providerName: String,
    val providerActive: Boolean,
    /** Original list id stored in the category reference; differs when the entry was remapped. */
    val refListId: String = listId,
) {
    val key: String get() = "$listId|$channelId"
    val available: Boolean get() = channel != null && providerActive
}

data class ResolvedCustomCategory(
    val category: CustomCategory,
    val entries: List<ResolvedCategoryEntry>,
) {
    val id: String get() = category.id
    val name: String get() = category.name
}

/** Playback identity that keeps the owning provider alongside the channel. */
data class PlaybackTarget(
    val listId: String?,
    val channel: Channel,
) {
    val key: String get() = "${listId.orEmpty()}|${channel.id}"
}

/**
 * Full channel snapshot for one active provider list, used by cross-provider
 * search and other global views. [hiddenChannelIds] belongs to that provider.
 */
data class ActiveProviderChannels(
    val listId: String,
    val providerName: String,
    val channels: List<Channel>,
    val hiddenChannelIds: Set<String> = emptySet(),
    val hiddenLiveGroups: Set<String> = emptySet(),
    val favorites: Set<String> = emptySet(),
)

/** A channel returned by a live portal-side search, tied to its owning provider list. */
data class RemoteSearchResult(
    val listId: String,
    val providerName: String,
    val channel: Channel,
)
