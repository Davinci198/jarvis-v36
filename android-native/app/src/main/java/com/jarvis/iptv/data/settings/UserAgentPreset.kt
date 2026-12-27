package com.jarvis.iptv.data.settings

import kotlinx.serialization.Serializable

@Serializable
enum class UserAgentPreset {
    DEFAULT,
    VLC,
    CHROME_ANDROID,
    IPTV_SMARTERS,
}

object UserAgentConfig {
    const val VLC_UA = "VLC/3.0.21 LibVLC/3.0.21"
    const val CHROME_ANDROID_UA =
        "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
    const val IPTV_SMARTERS_UA = "IPTVSmartersPro"

    @Volatile
    var current: UserAgentPreset = UserAgentPreset.DEFAULT

    fun update(preset: UserAgentPreset) {
        current = preset
    }

    fun requestUserAgent(preset: UserAgentPreset = current): String? = when (preset) {
        UserAgentPreset.DEFAULT -> null
        UserAgentPreset.VLC -> VLC_UA
        UserAgentPreset.CHROME_ANDROID -> CHROME_ANDROID_UA
        UserAgentPreset.IPTV_SMARTERS -> IPTV_SMARTERS_UA
    }

    fun streamUserAgent(preset: UserAgentPreset = current): String =
        requestUserAgent(preset) ?: VLC_UA
}
