package com.jarvis.iptv.ui.player

import com.jarvis.iptv.data.model.ChannelKind

enum class PlayerResumeMode { NONE, AUTO, PROMPT }

object PlayerResume {
    fun mode(kind: ChannelKind): PlayerResumeMode = when (kind) {
        ChannelKind.LIVE -> PlayerResumeMode.NONE
        ChannelKind.SERIES -> PlayerResumeMode.AUTO
        ChannelKind.VOD -> PlayerResumeMode.PROMPT
    }
}
