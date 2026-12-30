package com.jarvis.iptv.ui.components

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class TvTextInputPolicyTest {
    private val down = KeyEvent.ACTION_DOWN
    private val up = KeyEvent.ACTION_UP

    @Test
    fun dpadFocusDoesNotStartEditingUntilCenterIsPressed() {
        assertEquals(
            TvTextInputKeyResult.PASS,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_DPAD_UP, down, editing = false),
        )
        assertEquals(
            TvTextInputKeyResult.PASS,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_DPAD_DOWN, down, editing = false),
        )
        assertEquals(
            TvTextInputKeyResult.PASS,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_DPAD_LEFT, down, editing = false),
        )
        assertEquals(
            TvTextInputKeyResult.PASS,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_DPAD_RIGHT, down, editing = false),
        )
        assertEquals(
            TvTextInputKeyResult.START_EDIT,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_DPAD_CENTER, down, editing = false),
        )
        assertEquals(
            TvTextInputKeyResult.CONSUME,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_DPAD_CENTER, up, editing = false),
        )
    }

    @Test
    fun enterKeysStartEditingWhenNotEditing() {
        assertEquals(
            TvTextInputKeyResult.START_EDIT,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_ENTER, down, editing = false),
        )
        assertEquals(
            TvTextInputKeyResult.START_EDIT,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_NUMPAD_ENTER, down, editing = false),
        )
    }

    @Test
    fun backAndEscapeExitEditingButStillNavigateWhenNotEditing() {
        assertEquals(
            TvTextInputKeyResult.EXIT_EDIT,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_BACK, down, editing = true),
        )
        assertEquals(
            TvTextInputKeyResult.EXIT_EDIT,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_ESCAPE, down, editing = true),
        )
        assertEquals(
            TvTextInputKeyResult.PASS,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_BACK, down, editing = false),
        )
        assertEquals(
            TvTextInputKeyResult.PASS,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_ESCAPE, down, editing = false),
        )
    }

    @Test
    fun upAndDownLeaveEditingButLeftRightMoveCursor() {
        assertEquals(
            TvTextInputKeyResult.EXIT_EDIT_UP,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_DPAD_UP, down, editing = true),
        )
        assertEquals(
            TvTextInputKeyResult.EXIT_EDIT_DOWN,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_DPAD_DOWN, down, editing = true),
        )
        assertEquals(
            TvTextInputKeyResult.PASS,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_DPAD_LEFT, down, editing = true),
        )
        assertEquals(
            TvTextInputKeyResult.PASS,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_DPAD_RIGHT, down, editing = true),
        )
    }

    @Test
    fun centerAndTextKeysPassThroughWhileEditing() {
        assertEquals(
            TvTextInputKeyResult.PASS,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_DPAD_CENTER, down, editing = true),
        )
        assertEquals(
            TvTextInputKeyResult.PASS,
            TvTextInputKeyPolicy.resolve(KeyEvent.KEYCODE_A, down, editing = true),
        )
    }
}
