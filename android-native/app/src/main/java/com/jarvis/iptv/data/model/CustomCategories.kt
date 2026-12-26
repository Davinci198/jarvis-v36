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
