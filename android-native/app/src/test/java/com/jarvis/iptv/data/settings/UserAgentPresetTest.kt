package com.jarvis.iptv.data.settings

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserAgentPresetTest {
    @Test
    fun presetsResolveExpectedHeaders() {
        assertNull(UserAgentConfig.requestUserAgent(UserAgentPreset.DEFAULT))
        assertEquals(UserAgentConfig.VLC_UA, UserAgentConfig.requestUserAgent(UserAgentPreset.VLC))
        assertEquals(
            UserAgentConfig.CHROME_ANDROID_UA,
            UserAgentConfig.requestUserAgent(UserAgentPreset.CHROME_ANDROID),
        )
        assertEquals("IPTVSmartersPro", UserAgentConfig.requestUserAgent(UserAgentPreset.IPTV_SMARTERS))
        assertEquals(UserAgentConfig.VLC_UA, UserAgentConfig.streamUserAgent(UserAgentPreset.DEFAULT))
        assertTrue(UserAgentConfig.CHROME_ANDROID_UA.contains("Chrome/"))
    }

    @Test
    fun settingsRoundTripNewPreferences() {
        val settings = AppSettings(
            userAgent = UserAgentPreset.CHROME_ANDROID,
            displayMode = DisplayMode.TV,
        )
        val json = Json { encodeDefaults = true }
        val raw = json.encodeToString(AppSettings.serializer(), settings)
        val decoded = json.decodeFromString(AppSettings.serializer(), raw)
        assertEquals(UserAgentPreset.CHROME_ANDROID, decoded.userAgent)
        assertEquals(DisplayMode.TV, decoded.displayMode)

        val legacy = json.decodeFromString(
            AppSettings.serializer(),
            """{"bufferMs":30000}""",
        )
        assertEquals(UserAgentPreset.DEFAULT, legacy.userAgent)
        assertEquals(DisplayMode.AUTO, legacy.displayMode)
    }
}
