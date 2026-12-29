package com.jarvis.iptv.ui.player

import com.jarvis.iptv.data.model.ChannelKind
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerResumeTest {
    @Test
    fun seriesResumesAutomaticallyWhileVodKeepsPrompt() {
        assertEquals(PlayerResumeMode.NONE, PlayerResume.mode(ChannelKind.LIVE))
        assertEquals(PlayerResumeMode.AUTO, PlayerResume.mode(ChannelKind.SERIES))
        assertEquals(PlayerResumeMode.PROMPT, PlayerResume.mode(ChannelKind.VOD))
    }
}
