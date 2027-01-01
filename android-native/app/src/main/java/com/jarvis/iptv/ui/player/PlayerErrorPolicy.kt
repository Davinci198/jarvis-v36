package com.jarvis.iptv.ui.player

import android.view.KeyEvent

internal enum class PlayerErrorAction { VLC, CHOOSER }

/**
 * Remote/focus policy for the fullscreen stream-error overlay.
 *
 * The error actions are real focusable buttons. While an error is visible they own
 * D-pad/OK so the player's global remote shortcuts cannot steal focus or consume the
 * click, and the normal playback controls stay hidden so they cannot trap focus.
 */
internal object PlayerErrorPolicy {
    fun errorActionsHandle(
        keyCode: Int,
        playbackError: String?,
        isFullscreen: Boolean,
        isInPip: Boolean,
    ): Boolean {
        if (playbackError == null || !isFullscreen || isInPip) return false
        return keyCode != KeyEvent.KEYCODE_BACK && keyCode != KeyEvent.KEYCODE_ESCAPE
    }

    fun showControls(controlsVisible: Boolean, playbackError: String?): Boolean =
        controlsVisible && playbackError == null

    fun initialErrorAction(hasVlc: Boolean, hasChooser: Boolean): PlayerErrorAction? = when {
        hasVlc -> PlayerErrorAction.VLC
        hasChooser -> PlayerErrorAction.CHOOSER
        else -> null
    }
}
