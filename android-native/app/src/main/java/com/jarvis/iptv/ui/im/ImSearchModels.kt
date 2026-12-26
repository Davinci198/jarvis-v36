package com.jarvis.iptv.ui.im

import com.jarvis.iptv.data.model.ActiveProviderChannels
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelVisibility

internal data class ImSearchResult(
    val listId: String?,
    val providerName: String?,
    val channel: Channel,
) {
    val key: String get() = "${listId.orEmpty()}|${channel.id}"
}

internal object ImSearchModel {
    /**
     * Flattens every active provider into search candidates. A channel is
     * visible when it is not hidden inside its own provider list. Falls back to
     * the current provider channels until the multi-provider snapshot is ready.
     */
    fun candidates(
        providers: List<ActiveProviderChannels>,
        fallbackChannels: List<Channel>,
        fallbackHiddenIds: Set<String> = emptySet(),
        fallbackProviderName: String? = null,
    ): List<ImSearchResult> {
        if (providers.isNotEmpty()) {
            return providers.flatMap { provider ->
                ChannelVisibility.filterVisible(provider.channels, provider.hiddenChannelIds)
                    .map { channel ->
                        ImSearchResult(
                            listId = provider.listId,
                            providerName = provider.providerName,
                            channel = channel,
                        )
                    }
            }
        }
        return ChannelVisibility.filterVisible(fallbackChannels, fallbackHiddenIds).map { channel ->
            ImSearchResult(
                listId = null,
                providerName = fallbackProviderName,
                channel = channel,
            )
        }
    }

    fun search(
        candidates: List<ImSearchResult>,
        kind: ChannelKind?,
        query: String,
    ): List<ImSearchResult> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return candidates.filter { result ->
            val channel = result.channel
            (kind == null || channel.kind == kind) &&
                (
                    channel.name.contains(trimmed, ignoreCase = true) ||
                        channel.group?.contains(trimmed, ignoreCase = true) == true
                    )
        }
    }
}
