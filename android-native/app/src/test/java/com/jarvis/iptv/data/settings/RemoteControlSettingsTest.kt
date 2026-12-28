package com.jarvis.iptv.data.settings

import android.view.KeyEvent
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteControlSettingsTest {
    @Test
    fun defaultsPreserveCurrentPlayerKeyBehavior() {
        val defaults = AppSettings().remoteKeyMap
        assertTrue(defaults.isEmpty())

        assertEquals(RemoteAction.OK_CONTEXT, RemoteControl.actionFor(defaults, RemoteKey.OK))
        assertEquals(RemoteAction.BACK_CONTEXT, RemoteControl.actionFor(defaults, RemoteKey.BACK))
        assertEquals(RemoteAction.CHANNEL_UP, RemoteControl.actionFor(defaults, RemoteKey.UP))
        assertEquals(RemoteAction.CHANNEL_DOWN, RemoteControl.actionFor(defaults, RemoteKey.DOWN))
        assertEquals(RemoteAction.CHANNEL_LIST, RemoteControl.actionFor(defaults, RemoteKey.LEFT))
        assertEquals(RemoteAction.RECENT_OR_EPISODES, RemoteControl.actionFor(defaults, RemoteKey.RIGHT))
        assertEquals(RemoteAction.PLAY_PAUSE, RemoteControl.actionFor(defaults, RemoteKey.PLAY_PAUSE))
        assertEquals(RemoteAction.SEEK_BACK, RemoteControl.actionFor(defaults, RemoteKey.REWIND))
        assertEquals(RemoteAction.SEEK_FORWARD, RemoteControl.actionFor(defaults, RemoteKey.FAST_FORWARD))

        listOf(
            RemoteKey.INFO,
            RemoteKey.MENU,
            RemoteKey.GUIDE,
            RemoteKey.CHANNEL_UP,
            RemoteKey.CHANNEL_DOWN,
            RemoteKey.PREVIOUS,
            RemoteKey.NEXT,
            RemoteKey.RED,
            RemoteKey.GREEN,
            RemoteKey.YELLOW,
            RemoteKey.BLUE,
            RemoteKey.BOOKMARK,
        ).forEach { key ->
            assertEquals(RemoteAction.NONE, RemoteControl.actionFor(defaults, key))
        }
    }

    @Test
    fun navigationKeysAreFlaggedForContextSafeRemapping() {
        assertTrue(RemoteKey.OK.isNavigation)
        assertTrue(RemoteKey.BACK.isNavigation)
        assertTrue(RemoteKey.UP.isNavigation)
        assertTrue(RemoteKey.DOWN.isNavigation)
        assertTrue(RemoteKey.LEFT.isNavigation)
        assertTrue(RemoteKey.RIGHT.isNavigation)
        assertFalse(RemoteKey.INFO.isNavigation)
        assertFalse(RemoteKey.MENU.isNavigation)
        assertFalse(RemoteKey.PLAY_PAUSE.isNavigation)
        assertFalse(RemoteKey.REWIND.isNavigation)
        assertFalse(RemoteKey.FAST_FORWARD.isNavigation)
        assertFalse(RemoteKey.RED.isNavigation)
        assertFalse(RemoteKey.CHANNEL_UP.isNavigation)
    }

    @Test
    fun keyCodesResolveToLogicalRemoteKeys() {
        assertEquals(RemoteKey.OK, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals(RemoteKey.OK, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_ENTER))
        assertEquals(RemoteKey.OK, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_NUMPAD_ENTER))
        assertEquals(RemoteKey.BACK, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_BACK))
        assertEquals(RemoteKey.BACK, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_ESCAPE))
        assertEquals(RemoteKey.UP, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_DPAD_UP))
        assertEquals(RemoteKey.DOWN, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_DPAD_DOWN))
        assertEquals(RemoteKey.LEFT, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_DPAD_LEFT))
        assertEquals(RemoteKey.RIGHT, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals(RemoteKey.INFO, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_INFO))
        assertEquals(RemoteKey.MENU, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_MENU))
        assertEquals(RemoteKey.GUIDE, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_GUIDE))
        assertEquals(RemoteKey.CHANNEL_UP, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_CHANNEL_UP))
        assertEquals(RemoteKey.CHANNEL_DOWN, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_CHANNEL_DOWN))
        assertEquals(RemoteKey.PLAY_PAUSE, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertEquals(RemoteKey.PLAY_PAUSE, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_MEDIA_PLAY))
        assertEquals(RemoteKey.PLAY_PAUSE, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_MEDIA_PAUSE))
        assertEquals(RemoteKey.REWIND, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_MEDIA_REWIND))
        assertEquals(RemoteKey.REWIND, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD))
        assertEquals(RemoteKey.FAST_FORWARD, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD))
        assertEquals(RemoteKey.FAST_FORWARD, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_MEDIA_STEP_FORWARD))
        assertEquals(RemoteKey.PREVIOUS, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_MEDIA_PREVIOUS))
        assertEquals(RemoteKey.NEXT, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertEquals(RemoteKey.RED, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_PROG_RED))
        assertEquals(RemoteKey.GREEN, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_PROG_GREEN))
        assertEquals(RemoteKey.YELLOW, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_PROG_YELLOW))
        assertEquals(RemoteKey.BLUE, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_PROG_BLUE))
        assertEquals(RemoteKey.BOOKMARK, RemoteKey.fromKeyCode(KeyEvent.KEYCODE_BOOKMARK))
        assertNull(RemoteKey.fromKeyCode(KeyEvent.KEYCODE_VOLUME_UP))
        assertNull(RemoteKey.fromKeyCode(KeyEvent.KEYCODE_A))
    }

    @Test
    fun assignmentTargetsOneKeyAndCanRestoreItsDefault() {
        val mapped = RemoteControl.withAssignment(
            emptyMap(),
            RemoteKey.RED,
            RemoteAction.FAVORITE,
        )
        assertEquals(RemoteAction.FAVORITE, RemoteControl.actionFor(mapped, RemoteKey.RED))
        assertEquals(RemoteAction.OK_CONTEXT, RemoteControl.actionFor(mapped, RemoteKey.OK))
        assertTrue(RemoteControl.isCustomized(mapped, RemoteKey.RED))
        assertFalse(RemoteControl.isCustomized(mapped, RemoteKey.OK))

        val rebound = RemoteControl.withAssignment(mapped, RemoteKey.RED, RemoteAction.PLAY_PAUSE)
        assertEquals(RemoteAction.PLAY_PAUSE, RemoteControl.actionFor(rebound, RemoteKey.RED))

        val cleared = RemoteControl.withAssignment(rebound, RemoteKey.RED, RemoteAction.NONE)
        assertEquals(RemoteAction.NONE, RemoteControl.actionFor(cleared, RemoteKey.RED))
        assertFalse(RemoteControl.isCustomized(cleared, RemoteKey.RED))
        assertTrue(cleared.isEmpty())

        val okDisabled = RemoteControl.withAssignment(emptyMap(), RemoteKey.OK, RemoteAction.NONE)
        assertTrue(RemoteControl.isCustomized(okDisabled, RemoteKey.OK))
        assertEquals(RemoteAction.NONE, RemoteControl.actionFor(okDisabled, RemoteKey.OK))
        assertTrue(RemoteControl.withAssignment(okDisabled, RemoteKey.OK, RemoteAction.OK_CONTEXT).isEmpty())
    }

    @Test
    fun multipleKeysCanShareTheSameAction() {
        val mapped = RemoteControl.withAssignment(
            RemoteControl.withAssignment(emptyMap(), RemoteKey.GREEN, RemoteAction.CHANNEL_UP),
            RemoteKey.BLUE,
            RemoteAction.CHANNEL_UP,
        )
        assertEquals(RemoteAction.CHANNEL_UP, RemoteControl.actionFor(mapped, RemoteKey.GREEN))
        assertEquals(RemoteAction.CHANNEL_UP, RemoteControl.actionFor(mapped, RemoteKey.BLUE))
        assertEquals(RemoteAction.CHANNEL_UP, RemoteControl.actionFor(mapped, RemoteKey.UP))
    }

    @Test
    fun resetClearsAllOverrides() {
        val mapped = RemoteControl.withAssignment(emptyMap(), RemoteKey.RED, RemoteAction.FAVORITE)
        val reset = RemoteControl.reset()
        assertTrue(reset.isEmpty())
        assertEquals(RemoteAction.NONE, RemoteControl.actionFor(reset, RemoteKey.RED))
        assertEquals(RemoteAction.FAVORITE, RemoteControl.actionFor(mapped, RemoteKey.RED))
    }

    @Test
    fun settingsRoundTripRemoteOverrides() {
        val settings = AppSettings(
            remoteKeyMap = mapOf(
                RemoteKey.RED.name to RemoteAction.FAVORITE,
                RemoteKey.OK.name to RemoteAction.PLAY_PAUSE,
            ),
        )
        val json = Json { encodeDefaults = true }
        val raw = json.encodeToString(AppSettings.serializer(), settings)
        val decoded = json.decodeFromString(AppSettings.serializer(), raw)
        assertEquals(RemoteAction.FAVORITE, decoded.remoteKeyMap[RemoteKey.RED.name])
        assertEquals(RemoteAction.PLAY_PAUSE, decoded.remoteKeyMap[RemoteKey.OK.name])
        assertEquals(RemoteAction.CHANNEL_UP, RemoteControl.actionFor(decoded.remoteKeyMap, RemoteKey.UP))
    }

    @Test
    fun legacySettingsJsonWithoutRemoteMapDecodesWithDefaults() {
        val legacy = Json { ignoreUnknownKeys = true }.decodeFromString(
            AppSettings.serializer(),
            """{"bufferMs":30000,"seekBackStepMs":20000}""",
        )
        assertTrue(legacy.remoteKeyMap.isEmpty())
        assertEquals(RemoteAction.OK_CONTEXT, RemoteControl.actionFor(legacy.remoteKeyMap, RemoteKey.OK))
    }
}
