package com.jarvis.iptv.ui

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.SourceMode
import com.jarvis.iptv.data.repository.SourceState

data class DraftState(
    val mode: SourceMode = SourceMode.M3U_URL,
    val m3uUrl: String = "",
    val m3uMac: String = "",
    val host: String = "",
    val username: String = "",
    val password: String = "",
    val portal: String = "",
    val mac: String = "",
    val listName: String = "",
    val formReady: Boolean = false,
    val toast: String? = null,
)

data class JarvisUiState(
    val source: SourceState = SourceState(),
    val draft: DraftState = DraftState(),
    val activeChannel: Channel? = null,
)
