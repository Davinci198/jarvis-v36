package com.jarvis.iptv.ui.player

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerErrorPolicyTest {
    @Test
    fun errorActionsOwnDpadAndCenterKeysButNotBack() {
        val error = "ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED"
        assertTrue(
            PlayerErrorPolicy.errorActionsHandle(
                keyCode = KeyEvent.KEYCODE_DPAD_CENTER,
                playbackError = error,
                isFullscreen = true,
                isInPip = false,
            ),
        )
        assertTrue(
            PlayerErrorPolicy.errorActionsHandle(
                keyCode = KeyEvent.KEYCODE_DPAD_DOWN,
                playbackError = error,
                isFullscreen = true,
                isInPip = false,
            ),
        )
        assertFalse(
            PlayerErrorPolicy.errorActionsHandle(
                keyCode = KeyEvent.KEYCODE_BACK,
                playbackError = error,
                isFullscreen = true,
                isInPip = false,
            ),
        )
        assertFalse(
            PlayerErrorPolicy.errorActionsHandle(
                keyCode = KeyEvent.KEYCODE_DPAD_CENTER,
                playbackError = null,
                isFullscreen = true,
                isInPip = false,
            ),
        )
    }

    @Test
    fun controlsOverlayIsHiddenWhileErrorActionsAreShown() {
        assertFalse(PlayerErrorPolicy.showControls(controlsVisible = true, playbackError = "failed"))
        assertTrue(PlayerErrorPolicy.showControls(controlsVisible = true, playbackError = null))
        assertFalse(PlayerErrorPolicy.showControls(controlsVisible = false, playbackError = null))
    }

    @Test
    fun initialErrorActionPrefersVlcThenChooser() {
        assertEquals(PlayerErrorAction.VLC, PlayerErrorPolicy.initialErrorAction(hasVlc = true, hasChooser = true))
        assertEquals(PlayerErrorAction.CHOOSER, PlayerErrorPolicy.initialErrorAction(hasVlc = false, hasChooser = true))
        assertNull(PlayerErrorPolicy.initialErrorAction(hasVlc = false, hasChooser = false))
    }
}
