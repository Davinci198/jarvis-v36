package com.jarvis.iptv.ui.player

import com.jarvis.iptv.data.model.ActiveProviderChannels
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelVisibility
import com.jarvis.iptv.data.model.PlaybackTarget
import com.jarvis.iptv.data.model.ResolvedCustomCategory

enum class MultiScreenLayout {
    SPLIT,
    OVERLAY;

    fun toggled(): MultiScreenLayout = if (this == SPLIT) OVERLAY else SPLIT
}

enum class MultiScreenPane {
    PRIMARY,
    SECONDARY;

    fun other(): MultiScreenPane = if (this == PRIMARY) SECONDARY else PRIMARY
}

enum class MultiScreenSplitAxis {
    ROW,
    COLUMN,
}

data class MultiScreenPaneVolumes(
    val primary: Float,
    val secondary: Float,
)

data class MultiScreenCandidate(
    val listId: String?,
    val providerName: String?,
    val channel: Channel,
    val favorite: Boolean = false,
) {
    val key: String get() = "${listId.orEmpty()}|${channel.id}"
    val providerKey: String get() = listId.orEmpty()
    fun toTarget(): PlaybackTarget = PlaybackTarget(listId, channel)
}

data class MultiScreenProviderGroup(
    val providerKey: String,
    val providerName: String?,
    val candidates: List<MultiScreenCandidate>,
)

enum class MultiScreenPickerGroupKind {
    CATEGORY,
    FAVORITES,
    PROVIDER,
}

data class MultiScreenPickerGroup(
    val id: String,
    val kind: MultiScreenPickerGroupKind,
    val categoryName: String? = null,
    val providerName: String? = null,
    val candidates: List<MultiScreenCandidate>,
)

/** Pure layout, audio and channel-picker rules for the two-stream multi-screen player. */
object MultiScreenModels {
    const val OVERLAY_WIDTH_FRACTION = 0.34f
    const val OVERLAY_ASPECT_RATIO = 16f / 9f

    fun volumesFor(activePane: MultiScreenPane): MultiScreenPaneVolumes = when (activePane) {
        MultiScreenPane.PRIMARY -> MultiScreenPaneVolumes(primary = 1f, secondary = 0f)
        MultiScreenPane.SECONDARY -> MultiScreenPaneVolumes(primary = 0f, secondary = 1f)
    }

    fun togglePane(current: MultiScreenPane): MultiScreenPane = current.other()

    fun nextLayout(current: MultiScreenLayout): MultiScreenLayout = current.toggled()

    fun splitAxis(widthPx: Float, heightPx: Float): MultiScreenSplitAxis =
        if (widthPx > heightPx) MultiScreenSplitAxis.ROW else MultiScreenSplitAxis.COLUMN

    fun isValidPair(primary: Channel?, secondary: Channel?): Boolean =
        primary != null &&
            secondary != null &&
            primary.kind == ChannelKind.LIVE &&
            secondary.kind == ChannelKind.LIVE &&
            primary.id != secondary.id

    fun isValidPair(primary: PlaybackTarget?, secondary: PlaybackTarget?): Boolean {
        if (primary == null || secondary == null) return false
        return primary.channel.kind == ChannelKind.LIVE &&
            secondary.channel.kind == ChannelKind.LIVE &&
            primary.key != secondary.key
    }

    /**
     * Builds the picker list from the current provider plus the cached secondary
     * providers (in provider-list order). Channels are hidden-filtered per provider;
     * favorites sort first inside each provider. Same channel IDs from different
     * providers remain distinct via their composite listId|channelId key.
     */
    fun liveCandidatesAcrossProviders(
        primaryListId: String?,
        primaryProviderName: String?,
        primaryChannels: List<Channel>,
        primaryHiddenChannelIds: Set<String>,
        primaryHiddenLiveGroups: Set<String>,
        primaryFavorites: Set<String>,
        currentChannel: Channel,
        secondaryProviders: List<ActiveProviderChannels>,
    ): List<MultiScreenCandidate> {
        val primaryKey = "${primaryListId.orEmpty()}|${currentChannel.id}"
        val seen = mutableSetOf<String>()
        val result = mutableListOf<MultiScreenCandidate>()
        val primaryChannelsFiltered = liveCandidates(
            channels = primaryChannels,
            currentChannelId = currentChannel.id,
            hiddenChannelIds = primaryHiddenChannelIds,
            hiddenLiveGroups = primaryHiddenLiveGroups,
            favorites = primaryFavorites,
        )
        for (channel in primaryChannelsFiltered) {
            val key = "${primaryListId.orEmpty()}|${channel.id}"
            if (key == primaryKey || !seen.add(key)) continue
            result += MultiScreenCandidate(
                listId = primaryListId,
                providerName = primaryProviderName,
                channel = channel,
                favorite = channel.id in primaryFavorites,
            )
        }
        for (provider in secondaryProviders) {
            if (provider.listId == primaryListId) continue
            val candidates = liveCandidates(
                channels = provider.channels,
                currentChannelId = "\u0000",
                hiddenChannelIds = provider.hiddenChannelIds,
                hiddenLiveGroups = provider.hiddenLiveGroups,
                favorites = provider.favorites,
            )
            for (channel in candidates) {
                val key = "${provider.listId}|${channel.id}"
                if (key == primaryKey || !seen.add(key)) continue
                result += MultiScreenCandidate(
                    listId = provider.listId,
                    providerName = provider.providerName,
                    channel = channel,
                    favorite = channel.id in provider.favorites,
                )
            }
        }
        return result
    }

    /**
     * Splits the flat picker list into one group per provider, preserving first-seen
     * provider order (primary provider first, then cached secondary providers).
     */
    fun groupCandidatesByProvider(candidates: List<MultiScreenCandidate>): List<MultiScreenProviderGroup> {
        val grouped = LinkedHashMap<String, MutableList<MultiScreenCandidate>>()
        for (candidate in candidates) {
            grouped.getOrPut(candidate.providerKey) { mutableListOf() }.add(candidate)
        }
        return grouped.map { (providerKey, items) ->
            MultiScreenProviderGroup(
                providerKey = providerKey,
                providerName = items.firstNotNullOfOrNull { it.providerName?.takeIf(String::isNotBlank) },
                candidates = items,
            )
        }
    }

    private const val PICKER_CATEGORY_PREFIX = "__multi_category__:"
    private const val PICKER_PROVIDER_PREFIX = "__multi_provider__:"
    const val PICKER_FAVORITES = "__multi_favorites__"

    /**
     * Filter chips for the multi-screen picker: custom categories ("special lists",
     * newest first), Favorites across all cached providers, then provider groups.
     * Category entries only keep channels present in [candidates], so hidden,
     * inactive, non-live and current-channel entries are already filtered out.
     */
    fun pickerGroups(
        candidates: List<MultiScreenCandidate>,
        categories: List<ResolvedCustomCategory>,
    ): List<MultiScreenPickerGroup> {
        val result = mutableListOf<MultiScreenPickerGroup>()
        for (category in categories.sortedByDescending { it.category.createdAt }) {
            val categoryKeys = category.entries.asSequence()
                .filter { it.providerActive }
                .filter { entry ->
                    val channel = entry.channel
                    channel != null && channel.kind == ChannelKind.LIVE && !channel.isArchivePlayback
                }
                .map { entry -> "${entry.listId}|${entry.channel?.id ?: entry.channelId}" }
                .toSet()
            result += MultiScreenPickerGroup(
                id = PICKER_CATEGORY_PREFIX + category.id,
                kind = MultiScreenPickerGroupKind.CATEGORY,
                categoryName = category.name,
                candidates = candidates.filter { it.key in categoryKeys },
            )
        }
        result += MultiScreenPickerGroup(
            id = PICKER_FAVORITES,
            kind = MultiScreenPickerGroupKind.FAVORITES,
            candidates = candidates.filter { it.favorite },
        )
        for (provider in groupCandidatesByProvider(candidates)) {
            result += MultiScreenPickerGroup(
                id = PICKER_PROVIDER_PREFIX + provider.providerKey,
                kind = MultiScreenPickerGroupKind.PROVIDER,
                providerName = provider.providerName,
                candidates = provider.candidates,
            )
        }
        return result
    }

    /** Live visible channels of a provider in provider order, used for multi-screen zapping. */
    fun zapChannels(
        channels: List<Channel>,
        hiddenChannelIds: Set<String>,
        hiddenLiveGroups: Set<String>,
    ): List<Channel> {
        val hiddenGroups = hiddenLiveGroups
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        return channels.asSequence()
            .filter { it.kind == ChannelKind.LIVE }
            .filter { !it.isArchivePlayback }
            .filterNot { ChannelVisibility.isHidden(it, hiddenChannelIds) }
            .filterNot { channel ->
                val group = channel.group?.trim().orEmpty()
                group.isNotEmpty() && group in hiddenGroups
            }
            .toList()
    }

    /**
     * Steps through [zapChannels] from [current] by [delta] (±1), wrapping around and
     * skipping the channel already shown in the other multi-screen pane.
     */
    fun nextZapTarget(
        current: PlaybackTarget,
        zapChannels: List<Channel>,
        other: PlaybackTarget?,
        delta: Int,
    ): PlaybackTarget? {
        if (zapChannels.isEmpty() || delta == 0) return null
        val currentIndex = zapChannels.indexOfFirst { it.id == current.channel.id }
        val step = if (delta > 0) 1 else -1
        var index = when {
            currentIndex >= 0 -> currentIndex
            step > 0 -> -1
            else -> 0
        }
        var tries = 0
        while (tries < zapChannels.size) {
            index = ((index + step) % zapChannels.size + zapChannels.size) % zapChannels.size
            val candidate = PlaybackTarget(current.listId, zapChannels[index])
            if (candidate.key != current.key && candidate.key != other?.key) {
                return candidate
            }
            tries += 1
        }
        return null
    }

    fun liveCandidates(
        channels: List<Channel>,
        currentChannelId: String,
        hiddenChannelIds: Set<String>,
        hiddenLiveGroups: Set<String>,
        favorites: Set<String>,
    ): List<Channel> {
        val hiddenGroups = hiddenLiveGroups
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        return channels
            .asSequence()
            .filter { it.kind == ChannelKind.LIVE }
            .filter { !it.isArchivePlayback }
            .filter { it.id != currentChannelId }
            .filterNot { ChannelVisibility.isHidden(it, hiddenChannelIds) }
            .filterNot { channel ->
                val group = channel.group?.trim().orEmpty()
                group.isNotEmpty() && group in hiddenGroups
            }
            .sortedWith(
                compareByDescending<Channel> { it.id in favorites }
                    .thenBy { it.name.lowercase() }
                    .thenBy { it.id },
            )
            .toList()
    }
}
