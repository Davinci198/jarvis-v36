package com.jarvis.iptv.ui.player

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelVisibility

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
