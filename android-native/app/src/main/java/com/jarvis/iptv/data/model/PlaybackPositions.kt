package com.jarvis.iptv.data.model

import kotlinx.serialization.Serializable

@Serializable
data class PlaybackPositionEntry(
    val channelId: String,
    val positionMs: Long,
    val updatedAt: Long,
)

object PlaybackPositions {
    const val MAX_ENTRIES = 100

    fun record(
        existing: List<PlaybackPositionEntry>,
        channelId: String,
        positionMs: Long,
        updatedAt: Long,
    ): List<PlaybackPositionEntry> {
        val entry = PlaybackPositionEntry(
            channelId = channelId,
            positionMs = positionMs,
            updatedAt = updatedAt,
        )
        return (listOf(entry) + existing.filterNot { it.channelId == channelId })
            .take(MAX_ENTRIES)
    }

    fun positionFor(existing: List<PlaybackPositionEntry>, channelId: String): Long =
        existing.firstOrNull { it.channelId == channelId }?.positionMs ?: 0L

    fun clear(
        existing: List<PlaybackPositionEntry>,
        channelId: String,
    ): List<PlaybackPositionEntry> = existing.filterNot { it.channelId == channelId }
}
