package com.jarvis.iptv.ui.im

import com.jarvis.iptv.data.epg.EpgProgram
import com.jarvis.iptv.data.epg.EpgState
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

internal data class ImProgramResult(
    val listId: String?,
    val providerName: String?,
    val channel: Channel,
    val program: EpgProgram,
) {
    val key: String get() = "${listId.orEmpty()}|${channel.id}|${program.startMs}|${program.title}"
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

    fun merge(
        local: List<ImSearchResult>,
        remote: List<ImSearchResult>,
        kind: ChannelKind?,
    ): List<ImSearchResult> {
        if (remote.isEmpty()) return local
        val seen = local.mapTo(HashSet()) { it.key }
        val extra = remote.filter { result ->
            (kind == null || result.channel.kind == kind) && seen.add(result.key)
        }
        return if (extra.isEmpty()) local else local + extra
    }

    fun searchPrograms(
        candidates: List<ImSearchResult>,
        epg: EpgState,
        kind: ChannelKind?,
        query: String,
        nowMs: Long,
        limit: Int = 60,
    ): List<ImProgramResult> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (kind != null && kind != ChannelKind.LIVE) return emptyList()
        val results = ArrayList<ImProgramResult>()
        val seen = HashSet<String>()
        for (candidate in candidates) {
            val channel = candidate.channel
            if (channel.kind != ChannelKind.LIVE) continue
            for (program in epg.programsFor(channel)) {
                if (program.endMs <= nowMs) continue
                val matches = program.title.contains(trimmed, ignoreCase = true) ||
                    program.description?.contains(trimmed, ignoreCase = true) == true
                if (!matches) continue
                val result = ImProgramResult(
                    listId = candidate.listId,
                    providerName = candidate.providerName,
                    channel = channel,
                    program = program,
                )
                if (!seen.add(result.key)) continue
                results += result
            }
        }
        return results
            .sortedWith(
                compareBy<ImProgramResult> { it.program.startMs }
                    .thenBy { it.channel.name.lowercase() }
                    .thenBy { it.listId.orEmpty() },
            )
            .take(limit.coerceAtLeast(0))
    }
}
