package com.jarvis.iptv.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class ChannelKind { LIVE, VOD, SERIES }

@Serializable
data class Channel(
    val id: String,
    val name: String,
    val url: String = "",
    val logo: String? = null,
    val group: String? = null,
    val tvgId: String? = null,
    val kind: ChannelKind,
    val year: Int? = null,
    val streamId: String? = null,
    val seriesId: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val cmd: String? = null,
    val stalker: Boolean = false,
    val archiveDays: Int = 0,
    val archiveStartMs: Long? = null,
    val archiveEndMs: Long? = null,
    val episodes: List<SeriesEpisode> = emptyList(),
) {
    val hasArchive: Boolean get() = archiveDays > 0 && stalker && !cmd.isNullOrBlank()
    val isArchivePlayback: Boolean get() = archiveStartMs != null && archiveEndMs != null
}

@Serializable
sealed interface SourceConfig {
    val sourceId: String

    @Serializable
    @SerialName("m3u_url")
    data class M3uUrl(
        val url: String,
        val mac: String? = null,
        override val sourceId: String,
        val epgUrl: String? = null,
        val epgUrls: List<String> = emptyList(),
    ) : SourceConfig

    @Serializable
    @SerialName("m3u_file")
    data class M3uFile(
        val url: String = "local-file",
        override val sourceId: String,
        val epgUrls: List<String> = emptyList(),
    ) : SourceConfig

    @Serializable
    @SerialName("xtream")
    data class Xtream(
        val host: String,
        val username: String,
        val password: String,
        override val sourceId: String,
    ) : SourceConfig

    @Serializable
    @SerialName("stalker")
    data class Stalker(
        val portal: String,
        val mac: String,
        override val sourceId: String,
    ) : SourceConfig
}

enum class SourceMode { M3U_URL, XTREAM, STALKER }

@Serializable
data class SavedList(
    val id: String,
    val name: String,
    val source: SourceConfig,
    val channelCount: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val expiresAt: Long? = null,
)

@Serializable
data class FormDraft(
    val mode: SourceMode = SourceMode.M3U_URL,
    val m3uUrl: String = "",
    val m3uMac: String = "",
    val epgUrl: String = "",
    val host: String = "",
    val username: String = "",
    val password: String = "",
    val portal: String = "",
    val mac: String = "",
    val listName: String = "",
)

data class SavedListEdit(
    val name: String,
    val portal: String? = null,
    val mac: String? = null,
    val url: String? = null,
    val epgUrl: String? = null,
    val host: String? = null,
    val username: String? = null,
    val password: String? = null,
)

@Serializable
data class WatchHistoryEntry(
    val channelId: String,
    val watchedAt: Long,
    val name: String,
    val kind: ChannelKind,
    val group: String? = null,
    val logo: String? = null,
    val seriesId: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val listId: String? = null,
    val year: Int? = null,
)
