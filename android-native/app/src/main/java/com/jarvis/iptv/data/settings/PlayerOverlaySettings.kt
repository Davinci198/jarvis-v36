package com.jarvis.iptv.data.settings

import kotlinx.serialization.Serializable

@Serializable
enum class PlayerClockVisibility {
    DISABLED,
    ON_ACTIVITY,
    ALWAYS;

    fun showsInPlayer(controlsVisible: Boolean, menuOpen: Boolean): Boolean = when (this) {
        DISABLED -> false
        ON_ACTIVITY -> !controlsVisible && !menuOpen
        ALWAYS -> !menuOpen
    }
}

@Serializable
enum class PlayerClockPosition {
    DEFAULT,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT;

    val isTop: Boolean
        get() = this == DEFAULT || this == TOP_LEFT || this == TOP_RIGHT

    val isBottom: Boolean
        get() = !isTop

    val isStart: Boolean
        get() = this == TOP_LEFT || this == BOTTOM_LEFT
}

@Serializable
enum class PlayerClockTransparency(val percent: Int) {
    OFF(0),
    LOW(10),
    MEDIUM(25),
    HIGH(50);

    val backgroundAlpha: Float
        get() = BASE_BACKGROUND_ALPHA * (1f - percent / 100f)

    val borderAlpha: Float
        get() = BASE_BORDER_ALPHA * (1f - percent / 100f)

    val textAlpha: Float
        get() = 1f - percent / 200f

    companion object {
        const val BASE_BACKGROUND_ALPHA = 0.8f
        const val BASE_BORDER_ALPHA = 0.2f
    }
}

@Serializable
enum class ChannelTransition {
    BLACK_SCREEN,
    KEEP_PICTURE;

    fun capturesFrame(switching: Boolean): Boolean =
        switching && this == KEEP_PICTURE

    /**
     * KEEP_PICTURE grabs a TextureView bitmap to show while the next channel resolves.
     * All other modes use SurfaceView: on Android TV GPUs the TextureView path can
     * mis-render chroma/HDR colors (blue skin, wrong hues), while SurfaceView is direct.
     */
    fun requiresTextureView(): Boolean = this == KEEP_PICTURE
}

@Serializable
enum class PlayerLoadingIndicator {
    DISABLED,
    BUFFERING_ONLY,
    ALWAYS;

    val showsSpinner: Boolean
        get() = this != DISABLED

    fun showsOverlay(
        isBuffering: Boolean,
        reconnecting: Boolean,
        isPlayWhenReady: Boolean,
        ended: Boolean,
        resumePromptVisible: Boolean,
        hasError: Boolean,
    ): Boolean = when (this) {
        DISABLED -> reconnecting
        BUFFERING_ONLY -> reconnecting || (isBuffering && isPlayWhenReady)
        ALWAYS -> reconnecting || (
            isBuffering &&
                !hasError &&
                !ended &&
                !resumePromptVisible
            )
    }
}

@Serializable
enum class ProgramIndicator {
    DEFAULT,
    DISABLED,
    FULL;

    val showsBanner: Boolean
        get() = this != DISABLED

    val isFull: Boolean
        get() = this == FULL

    val bannerDurationMs: Long
        get() = if (isFull) 6_000L else 4_000L
}

@Serializable
enum class PlayerOsdStartMenu {
    CONTROLS,
    CHANNEL_LIST,
    RECENT_CHANNELS;

    /**
     * Picks the menu opened by a short OK press. Any unavailable or hidden
     * choice falls back to the playback controls, preserving the default flow.
     */
    fun resolve(
        channelsMenuVisible: Boolean,
        recentMenuVisible: Boolean,
        live: Boolean,
        hasChannelsOrEpisodes: Boolean,
        hasRecent: Boolean,
    ): PlayerOsdStartMenu = when (this) {
        CONTROLS -> CONTROLS
        CHANNEL_LIST -> if (channelsMenuVisible && hasChannelsOrEpisodes) CHANNEL_LIST else CONTROLS
        RECENT_CHANNELS -> if (recentMenuVisible && live && hasRecent) RECENT_CHANNELS else CONTROLS
    }
}

@Serializable
enum class PlayerHudDuration(val durationMs: Long) {
    THREE_SECONDS(3_000L),
    SIX_SECONDS(6_000L),
    TEN_SECONDS(10_000L),
    FIFTEEN_SECONDS(15_000L),
    THIRTY_SECONDS(30_000L);

    val seconds: Int
        get() = (durationMs / 1_000L).toInt()

    companion object {
        val DEFAULT = SIX_SECONDS
    }
}

object PlayerSeekSteps {
    val CHOICES_MS = listOf(10_000, 20_000, 30_000, 60_000)
    const val DEFAULT_MS = 10_000

    fun normalize(ms: Int): Int =
        if (ms in CHOICES_MS) ms else DEFAULT_MS

    fun shortLabel(ms: Int): String {
        val safe = normalize(ms)
        return if (safe >= 60_000) "${safe / 60_000}m" else "${safe / 1_000}s"
    }
}
