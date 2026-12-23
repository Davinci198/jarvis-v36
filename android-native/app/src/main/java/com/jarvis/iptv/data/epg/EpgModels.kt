package com.jarvis.iptv.data.epg

import com.jarvis.iptv.data.model.Channel
import kotlinx.serialization.Serializable

@Serializable
data class EpgProgram(
    val startMs: Long,
    val endMs: Long,
    val title: String,
    val description: String? = null,
)

enum class EpgStatus { IDLE, LOADING, READY, UNAVAILABLE, ERROR }

data class EpgState(
    val sourceId: String? = null,
    val status: EpgStatus = EpgStatus.IDLE,
    val channelPrograms: Map<String, List<EpgProgram>> = emptyMap(),
    val loadingChannelIds: Set<String> = emptySet(),
    val updatedAtMs: Long = 0L,
) {
    fun programsFor(channel: Channel?): List<EpgProgram> =
        if (channel == null) emptyList() else channelPrograms[channel.id].orEmpty()

    fun isLoadingFor(channel: Channel?): Boolean {
        if (channel == null) return status == EpgStatus.LOADING
        if (channel.id in loadingChannelIds) return true
        return status == EpgStatus.LOADING && channelPrograms[channel.id].isNullOrEmpty()
    }
}
