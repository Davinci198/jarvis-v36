package com.jarvis.iptv.data.settings

import android.view.KeyEvent
import kotlinx.serialization.Serializable

@Serializable
enum class RemoteAction {
    NONE,
    OK_CONTEXT,
    SHOW_HUD,
    CHANNEL_UP,
    CHANNEL_DOWN,
    PREVIOUS_CHANNEL,
    CHANNEL_LIST,
    CHANNEL_MENU,
    RECENT_OR_EPISODES,
    FAVORITE,
    SEEK_BACK,
    SEEK_FORWARD,
    PLAY_PAUSE,
    SUBTITLES,
    AUDIO_TRACKS,
    ASPECT_RATIO,
    RELOAD_STREAM,
    PICTURE_IN_PICTURE,
    PROGRAM_INFO,
    BACK_CONTEXT,
    CLOSE_PLAYER,
}

@Serializable
enum class RemoteKey(val defaultAction: RemoteAction) {
    OK(RemoteAction.OK_CONTEXT),
    BACK(RemoteAction.BACK_CONTEXT),
    UP(RemoteAction.CHANNEL_UP),
    DOWN(RemoteAction.CHANNEL_DOWN),
    LEFT(RemoteAction.CHANNEL_LIST),
    RIGHT(RemoteAction.RECENT_OR_EPISODES),
    PLAY_PAUSE(RemoteAction.PLAY_PAUSE),
    REWIND(RemoteAction.SEEK_BACK),
    FAST_FORWARD(RemoteAction.SEEK_FORWARD),
    INFO(RemoteAction.NONE),
    MENU(RemoteAction.NONE),
    GUIDE(RemoteAction.NONE),
    CHANNEL_UP(RemoteAction.NONE),
    CHANNEL_DOWN(RemoteAction.NONE),
    PREVIOUS(RemoteAction.NONE),
    NEXT(RemoteAction.NONE),
    RED(RemoteAction.NONE),
    GREEN(RemoteAction.NONE),
    YELLOW(RemoteAction.NONE),
    BLUE(RemoteAction.NONE),
    BOOKMARK(RemoteAction.NONE);

    val isNavigation: Boolean
        get() = this == OK || this == BACK || this == UP || this == DOWN || this == LEFT || this == RIGHT

    companion object {
        fun fromKeyCode(keyCode: Int): RemoteKey? = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            -> OK

            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_ESCAPE,
            -> BACK

            KeyEvent.KEYCODE_DPAD_UP -> UP
            KeyEvent.KEYCODE_DPAD_DOWN -> DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> RIGHT
            KeyEvent.KEYCODE_INFO -> INFO
            KeyEvent.KEYCODE_MENU -> MENU
            KeyEvent.KEYCODE_GUIDE -> GUIDE
            KeyEvent.KEYCODE_CHANNEL_UP -> CHANNEL_UP
            KeyEvent.KEYCODE_CHANNEL_DOWN -> CHANNEL_DOWN

            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            -> PLAY_PAUSE

            KeyEvent.KEYCODE_MEDIA_REWIND,
            KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD,
            -> REWIND

            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            KeyEvent.KEYCODE_MEDIA_STEP_FORWARD,
            -> FAST_FORWARD

            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> PREVIOUS
            KeyEvent.KEYCODE_MEDIA_NEXT -> NEXT
            KeyEvent.KEYCODE_PROG_RED -> RED
            KeyEvent.KEYCODE_PROG_GREEN -> GREEN
            KeyEvent.KEYCODE_PROG_YELLOW -> YELLOW
            KeyEvent.KEYCODE_PROG_BLUE -> BLUE
            KeyEvent.KEYCODE_BOOKMARK -> BOOKMARK
            else -> null
        }
    }
}

object RemoteControl {
    fun actionFor(
        overrides: Map<String, RemoteAction>,
        key: RemoteKey,
    ): RemoteAction = overrides[key.name] ?: key.defaultAction

    fun isCustomized(
        overrides: Map<String, RemoteAction>,
        key: RemoteKey,
    ): Boolean {
        val override = overrides[key.name] ?: return false
        return override != key.defaultAction
    }

    fun withAssignment(
        overrides: Map<String, RemoteAction>,
        key: RemoteKey,
        action: RemoteAction,
    ): Map<String, RemoteAction> {
        val next = overrides.toMutableMap()
        if (action == key.defaultAction) {
            next.remove(key.name)
        } else {
            next[key.name] = action
        }
        return next
    }

    fun reset(): Map<String, RemoteAction> = emptyMap()
}
