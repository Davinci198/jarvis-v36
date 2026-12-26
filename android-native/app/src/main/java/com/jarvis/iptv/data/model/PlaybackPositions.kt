package com.jarvis.iptv.data.model

import kotlinx.serialization.Serializable

@Serializable
data class PlaybackPositionEntry(
    val channelId: String,
    val positionMs: Long,
    val updatedAt: Long,
    val listId: String? = null,
)

object PlaybackPositions {
    const val MAX_ENTRIES = 100

    fun record(
        existing: List<PlaybackPositionEntry>,
        channelId: String,
        positionMs: Long,
        updatedAt: Long,
        listId: String? = null,
    ): List<PlaybackPositionEntry> {
        val entry = PlaybackPositionEntry(
            channelId = channelId,
            positionMs = positionMs,
            updatedAt = updatedAt,
            listId = listId,
        )
        return (listOf(entry) + existing.filterNot { it.channelId == channelId && it.listId == listId })
            .take(MAX_ENTRIES)
    }

    fun positionFor(
        existing: List<PlaybackPositionEntry>,
        channelId: String,
        listId: String? = null,
    ): Long =
        existing.firstOrNull { it.channelId == channelId && it.listId == listId }?.positionMs ?: 0L

    fun clear(
        existing: List<PlaybackPositionEntry>,
        channelId: String,
        listId: String? = null,
    ): List<PlaybackPositionEntry> = existing.filterNot { it.channelId == channelId && it.listId == listId }

    fun forList(
        existing: List<PlaybackPositionEntry>,
        listId: String?,
    ): List<PlaybackPositionEntry> = existing.filter { it.listId == listId }
}