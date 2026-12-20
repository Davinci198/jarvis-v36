package com.jarvis.iptv.ui.player

import android.view.KeyEvent

/**
 * Tracks a DPAD_CENTER/ENTER press so a focused button only fires when it saw
 * the matching ACTION_DOWN itself.
 *
 * A stray ACTION_UP (the release of a press that started on the previous
 * screen, e.g. selecting a channel and switching to the resolving screen) must
 * not activate the newly focused button.
 */
internal class CenterKeyGate {
    private var armed = false

    /**
     * Feeds a center-key event. Returns true only on ACTION_UP when the same
     * button received the matching ACTION_DOWN.
     */
    fun onKeyEvent(action: Int, repeatCount: Int = 0): Boolean {
        return when (action) {
            KeyEvent.ACTION_DOWN -> {
                if (repeatCount == 0) armed = true
                false
            }

            KeyEvent.ACTION_UP -> {
                val click = armed
                armed = false
                click
            }

            else -> false
        }
    }

    fun reset() {
        armed = false
    }
}
