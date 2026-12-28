package com.jarvis.iptv.data.settings

import com.jarvis.iptv.ui.player.PlayerChannelBannerPolicy
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerOverlaySettingsTest {
    @Test
    fun clockVisibilityDecidesWhenClockShowsInPlayer() {
        assertFalse(PlayerClockVisibility.DISABLED.showsInPlayer(controlsVisible = false, menuOpen = false))
        assertFalse(PlayerClockVisibility.DISABLED.showsInPlayer(controlsVisible = false, menuOpen = true))

        assertTrue(PlayerClockVisibility.ON_ACTIVITY.showsInPlayer(controlsVisible = false, menuOpen = false))
        assertFalse(PlayerClockVisibility.ON_ACTIVITY.showsInPlayer(controlsVisible = true, menuOpen = false))
        assertFalse(PlayerClockVisibility.ON_ACTIVITY.showsInPlayer(controlsVisible = false, menuOpen = true))

        assertTrue(PlayerClockVisibility.ALWAYS.showsInPlayer(controlsVisible = true, menuOpen = false))
        assertTrue(PlayerClockVisibility.ALWAYS.showsInPlayer(controlsVisible = false, menuOpen = false))
        assertFalse(PlayerClockVisibility.ALWAYS.showsInPlayer(controlsVisible = false, menuOpen = true))
    }

    @Test
    fun clockPositionDefaultsToTopEndAndFlagsMatchCorners() {
        assertTrue(PlayerClockPosition.DEFAULT.isTop)
        assertTrue(PlayerClockPosition.DEFAULT.isBottom.not())
        assertFalse(PlayerClockPosition.DEFAULT.isStart)

        assertTrue(PlayerClockPosition.TOP_LEFT.isTop)
        assertTrue(PlayerClockPosition.TOP_LEFT.isStart)
        assertTrue(PlayerClockPosition.TOP_RIGHT.isTop)
        assertFalse(PlayerClockPosition.TOP_RIGHT.isStart)
        assertTrue(PlayerClockPosition.BOTTOM_LEFT.isBottom)
        assertTrue(PlayerClockPosition.BOTTOM_LEFT.isStart)
        assertTrue(PlayerClockPosition.BOTTOM_RIGHT.isBottom)
        assertFalse(PlayerClockPosition.BOTTOM_RIGHT.isStart)
    }

    @Test
    fun clockTransparencyLowersPillAlpha() {
        assertEquals(0.8f, PlayerClockTransparency.OFF.backgroundAlpha, 0.001f)
        assertEquals(0.72f, PlayerClockTransparency.LOW.backgroundAlpha, 0.001f)
        assertEquals(0.6f, PlayerClockTransparency.MEDIUM.backgroundAlpha, 0.001f)
        assertEquals(0.4f, PlayerClockTransparency.HIGH.backgroundAlpha, 0.001f)
        assertEquals(1f, PlayerClockTransparency.OFF.textAlpha, 0.001f)
        assertEquals(0.75f, PlayerClockTransparency.HIGH.textAlpha, 0.001f)
        assertEquals(0.2f, PlayerClockTransparency.OFF.borderAlpha, 0.001f)
        assertEquals(0.1f, PlayerClockTransparency.HIGH.borderAlpha, 0.001f)
    }

    @Test
    fun seekStepsAcceptOnlyTenTwentyThirtyAndSixtySeconds() {
        assertEquals(10_000, PlayerSeekSteps.normalize(10_000))
        assertEquals(20_000, PlayerSeekSteps.normalize(20_000))
        assertEquals(30_000, PlayerSeekSteps.normalize(30_000))
        assertEquals(60_000, PlayerSeekSteps.normalize(60_000))
        assertEquals(10_000, PlayerSeekSteps.normalize(0))
        assertEquals(10_000, PlayerSeekSteps.normalize(5_000))
        assertEquals(10_000, PlayerSeekSteps.normalize(45_000))
        assertEquals(10_000, PlayerSeekSteps.normalize(-10_000))
        assertEquals("10s", PlayerSeekSteps.shortLabel(10_000))
        assertEquals("20s", PlayerSeekSteps.shortLabel(20_000))
        assertEquals("1m", PlayerSeekSteps.shortLabel(60_000))
        assertEquals("10s", PlayerSeekSteps.shortLabel(123))
    }

    @Test
    fun channelTransitionCapturesFrameOnlyForKeepPictureSwitch() {
        assertFalse(ChannelTransition.BLACK_SCREEN.capturesFrame(switching = true))
        assertFalse(ChannelTransition.KEEP_PICTURE.capturesFrame(switching = false))
        assertTrue(ChannelTransition.KEEP_PICTURE.capturesFrame(switching = true))
    }

    @Test
    fun onlyKeepPictureNeedsTextureViewOtherwiseSurfaceViewIsUsed() {
        assertFalse(ChannelTransition.BLACK_SCREEN.requiresTextureView())
        assertTrue(ChannelTransition.KEEP_PICTURE.requiresTextureView())
    }

    @Test
    fun loadingIndicatorVisibilityMatchesEachMode() {
        val buffering = PlayerLoadingIndicator.BUFFERING_ONLY.showsOverlay(
            isBuffering = true,
            reconnecting = false,
            isPlayWhenReady = true,
            ended = false,
            resumePromptVisible = false,
            hasError = false,
        )
        assertTrue(buffering)
        assertFalse(
            PlayerLoadingIndicator.BUFFERING_ONLY.showsOverlay(
                isBuffering = false,
                reconnecting = false,
                isPlayWhenReady = false,
                ended = false,
                resumePromptVisible = false,
                hasError = false,
            )
        )
        assertTrue(
            PlayerLoadingIndicator.BUFFERING_ONLY.showsOverlay(
                isBuffering = false,
                reconnecting = true,
                isPlayWhenReady = true,
                ended = false,
                resumePromptVisible = false,
                hasError = false,
            )
        )

        assertFalse(
            PlayerLoadingIndicator.DISABLED.showsOverlay(
                isBuffering = true,
                reconnecting = false,
                isPlayWhenReady = true,
                ended = false,
                resumePromptVisible = false,
                hasError = false,
            )
        )
        assertTrue(
            PlayerLoadingIndicator.DISABLED.showsOverlay(
                isBuffering = false,
                reconnecting = true,
                isPlayWhenReady = true,
                ended = false,
                resumePromptVisible = false,
                hasError = false,
            )
        )
        assertFalse(PlayerLoadingIndicator.DISABLED.showsSpinner)
        assertTrue(PlayerLoadingIndicator.BUFFERING_ONLY.showsSpinner)
        assertTrue(PlayerLoadingIndicator.ALWAYS.showsSpinner)

        assertFalse(
            PlayerLoadingIndicator.BUFFERING_ONLY.showsOverlay(
                isBuffering = true,
                reconnecting = false,
                isPlayWhenReady = false,
                ended = false,
                resumePromptVisible = false,
                hasError = false,
            )
        )
        assertTrue(
            PlayerLoadingIndicator.ALWAYS.showsOverlay(
                isBuffering = true,
                reconnecting = false,
                isPlayWhenReady = false,
                ended = false,
                resumePromptVisible = false,
                hasError = false,
            )
        )
        assertFalse(
            PlayerLoadingIndicator.ALWAYS.showsOverlay(
                isBuffering = false,
                reconnecting = false,
                isPlayWhenReady = false,
                ended = false,
                resumePromptVisible = false,
                hasError = false,
            )
        )
        assertTrue(
            PlayerLoadingIndicator.ALWAYS.showsOverlay(
                isBuffering = true,
                reconnecting = false,
                isPlayWhenReady = true,
                ended = false,
                resumePromptVisible = false,
                hasError = false,
            )
        )
        assertFalse(
            PlayerLoadingIndicator.ALWAYS.showsOverlay(
                isBuffering = true,
                reconnecting = false,
                isPlayWhenReady = true,
                ended = false,
                resumePromptVisible = false,
                hasError = true,
            )
        )
        assertFalse(
            PlayerLoadingIndicator.ALWAYS.showsOverlay(
                isBuffering = true,
                reconnecting = false,
                isPlayWhenReady = true,
                ended = true,
                resumePromptVisible = false,
                hasError = false,
            )
        )
        assertFalse(
            PlayerLoadingIndicator.ALWAYS.showsOverlay(
                isBuffering = true,
                reconnecting = false,
                isPlayWhenReady = true,
                ended = false,
                resumePromptVisible = true,
                hasError = false,
            )
        )
    }

    @Test
    fun programIndicatorControlsBannerAndFullDuration() {
        assertTrue(ProgramIndicator.DEFAULT.showsBanner)
        assertFalse(ProgramIndicator.DEFAULT.isFull)
        assertEquals(4_000L, ProgramIndicator.DEFAULT.bannerDurationMs)

        assertFalse(ProgramIndicator.DISABLED.showsBanner)
        assertFalse(ProgramIndicator.DISABLED.isFull)
        assertEquals(4_000L, ProgramIndicator.DISABLED.bannerDurationMs)

        assertTrue(ProgramIndicator.FULL.showsBanner)
        assertTrue(ProgramIndicator.FULL.isFull)
        assertEquals(6_000L, ProgramIndicator.FULL.bannerDurationMs)
    }

    @Test
    fun channelBannerShowsRunningProgramForDefaultIndicatorAndProgressOnlyForFull() {
        assertTrue(PlayerChannelBannerPolicy.showsProgram(ProgramIndicator.DEFAULT, infoRequested = false))
        assertFalse(PlayerChannelBannerPolicy.showsProgress(ProgramIndicator.DEFAULT, infoRequested = false))

        assertTrue(PlayerChannelBannerPolicy.showsProgram(ProgramIndicator.FULL, infoRequested = false))
        assertTrue(PlayerChannelBannerPolicy.showsProgress(ProgramIndicator.FULL, infoRequested = false))

        assertFalse(PlayerChannelBannerPolicy.showsProgram(ProgramIndicator.DISABLED, infoRequested = false))
        assertFalse(PlayerChannelBannerPolicy.showsProgress(ProgramIndicator.DISABLED, infoRequested = false))
        assertTrue(PlayerChannelBannerPolicy.showsProgram(ProgramIndicator.DISABLED, infoRequested = true))
        assertTrue(PlayerChannelBannerPolicy.showsProgress(ProgramIndicator.DISABLED, infoRequested = true))
    }

    @Test
    fun osdStartMenuOnlyOpensAvailableAndVisibleMenus() {
        assertEquals(
            PlayerOsdStartMenu.CONTROLS,
            PlayerOsdStartMenu.CONTROLS.resolve(
                channelsMenuVisible = true,
                recentMenuVisible = true,
                live = true,
                hasChannelsOrEpisodes = true,
                hasRecent = true,
            ),
        )
        assertEquals(
            PlayerOsdStartMenu.CHANNEL_LIST,
            PlayerOsdStartMenu.CHANNEL_LIST.resolve(
                channelsMenuVisible = true,
                recentMenuVisible = true,
                live = true,
                hasChannelsOrEpisodes = true,
                hasRecent = true,
            ),
        )
        assertEquals(
            PlayerOsdStartMenu.CONTROLS,
            PlayerOsdStartMenu.CHANNEL_LIST.resolve(
                channelsMenuVisible = false,
                recentMenuVisible = true,
                live = true,
                hasChannelsOrEpisodes = true,
                hasRecent = true,
            ),
        )
        assertEquals(
            PlayerOsdStartMenu.CONTROLS,
            PlayerOsdStartMenu.CHANNEL_LIST.resolve(
                channelsMenuVisible = true,
                recentMenuVisible = true,
                live = true,
                hasChannelsOrEpisodes = false,
                hasRecent = true,
            ),
        )
        assertEquals(
            PlayerOsdStartMenu.RECENT_CHANNELS,
            PlayerOsdStartMenu.RECENT_CHANNELS.resolve(
                channelsMenuVisible = true,
                recentMenuVisible = true,
                live = true,
                hasChannelsOrEpisodes = false,
                hasRecent = true,
            ),
        )
        assertEquals(
            PlayerOsdStartMenu.CONTROLS,
            PlayerOsdStartMenu.RECENT_CHANNELS.resolve(
                channelsMenuVisible = true,
                recentMenuVisible = false,
                live = true,
                hasChannelsOrEpisodes = true,
                hasRecent = true,
            ),
        )
        assertEquals(
            PlayerOsdStartMenu.CONTROLS,
            PlayerOsdStartMenu.RECENT_CHANNELS.resolve(
                channelsMenuVisible = true,
                recentMenuVisible = true,
                live = false,
                hasChannelsOrEpisodes = true,
                hasRecent = true,
            ),
        )
        assertEquals(
            PlayerOsdStartMenu.CONTROLS,
            PlayerOsdStartMenu.RECENT_CHANNELS.resolve(
                channelsMenuVisible = true,
                recentMenuVisible = true,
                live = true,
                hasChannelsOrEpisodes = true,
                hasRecent = false,
            ),
        )
    }

    @Test
    fun hudDurationOffersSecondsAndKeepsSixSecondDefault() {
        assertEquals(PlayerHudDuration.SIX_SECONDS, PlayerHudDuration.DEFAULT)
        assertEquals(6_000L, PlayerHudDuration.DEFAULT.durationMs)
        assertEquals(
            listOf(3, 6, 10, 15, 30),
            PlayerHudDuration.entries.map { it.seconds },
        )
        assertEquals(
            listOf(3_000L, 6_000L, 10_000L, 15_000L, 30_000L),
            PlayerHudDuration.entries.map { it.durationMs },
        )
    }

    @Test
    fun appSettingsExposeNewPlayerDefaults() {
        val defaults = AppSettings()
        assertEquals(10_000, defaults.seekBackStepMs)
        assertEquals(10_000, defaults.seekForwardStepMs)
        assertEquals(PlayerClockVisibility.ON_ACTIVITY, defaults.clockVisibility)
        assertEquals(PlayerClockPosition.DEFAULT, defaults.clockPosition)
        assertEquals(PlayerClockTransparency.OFF, defaults.clockTransparency)
        assertEquals(ChannelTransition.BLACK_SCREEN, defaults.channelTransition)
        assertEquals(PlayerLoadingIndicator.BUFFERING_ONLY, defaults.loadingIndicator)
        assertEquals(ProgramIndicator.DEFAULT, defaults.programIndicator)
        assertEquals(PlayerOsdStartMenu.CONTROLS, defaults.osdStartMenu)
        assertEquals(PlayerHudDuration.DEFAULT, defaults.hudDuration)
        assertTrue(defaults.osdShowChannels)
        assertTrue(defaults.osdShowRecent)
        assertTrue(defaults.osdShowGroups)
    }

    @Test
    fun oldSettingsJsonWithoutOverlayFieldsDecodesWithDefaults() {
        val legacy = Json { ignoreUnknownKeys = true }.decodeFromString(
            AppSettings.serializer(),
            """{"bufferMs":30000,"subtitlesEnabled":true,"subtitleScalePercent":115}""",
        )
        assertEquals(30_000, legacy.bufferMs)
        assertEquals(115, legacy.subtitleScalePercent)
        assertEquals(10_000, legacy.seekBackStepMs)
        assertEquals(10_000, legacy.seekForwardStepMs)
        assertEquals(PlayerClockVisibility.ON_ACTIVITY, legacy.clockVisibility)
        assertEquals(PlayerClockPosition.DEFAULT, legacy.clockPosition)
        assertEquals(PlayerClockTransparency.OFF, legacy.clockTransparency)
        assertEquals(ChannelTransition.BLACK_SCREEN, legacy.channelTransition)
        assertEquals(PlayerLoadingIndicator.BUFFERING_ONLY, legacy.loadingIndicator)
        assertEquals(ProgramIndicator.DEFAULT, legacy.programIndicator)
        assertEquals(PlayerOsdStartMenu.CONTROLS, legacy.osdStartMenu)
        assertEquals(PlayerHudDuration.DEFAULT, legacy.hudDuration)
        assertTrue(legacy.osdShowChannels)
        assertTrue(legacy.osdShowRecent)
        assertTrue(legacy.osdShowGroups)
    }
}
