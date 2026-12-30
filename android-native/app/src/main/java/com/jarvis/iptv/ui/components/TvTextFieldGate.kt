package com.jarvis.iptv.ui.components

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.jarvis.iptv.ui.im.rememberIsTvLayout

internal enum class TvTextInputKeyResult {
    PASS,
    CONSUME,
    START_EDIT,
    EXIT_EDIT,
    EXIT_EDIT_UP,
    EXIT_EDIT_DOWN,
}

/**
 * Decides how a remote key behaves while a text field is merely focused
 * versus while it is actively being edited. D-pad navigation must never
 * start editing by itself: only the center/OK button (or Enter) does.
 */
internal object TvTextInputKeyPolicy {
    fun resolve(keyCode: Int, action: Int, editing: Boolean): TvTextInputKeyResult {
        val down = action == KeyEvent.ACTION_DOWN
        val up = action == KeyEvent.ACTION_UP
        if (!down && !up) return TvTextInputKeyResult.PASS
        if (!editing) {
            return when (keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER,
                -> if (down) TvTextInputKeyResult.START_EDIT else TvTextInputKeyResult.CONSUME
                else -> TvTextInputKeyResult.PASS
            }
        }
        return when (keyCode) {
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE ->
                if (down) TvTextInputKeyResult.EXIT_EDIT else TvTextInputKeyResult.CONSUME
            KeyEvent.KEYCODE_DPAD_UP ->
                if (down) TvTextInputKeyResult.EXIT_EDIT_UP else TvTextInputKeyResult.CONSUME
            KeyEvent.KEYCODE_DPAD_DOWN ->
                if (down) TvTextInputKeyResult.EXIT_EDIT_DOWN else TvTextInputKeyResult.CONSUME
            else -> TvTextInputKeyResult.PASS
        }
    }
}

internal data class TvTextFieldScope(
    val gated: Boolean,
    val editing: Boolean,
    val active: Boolean,
    val fieldModifier: Modifier,
)

/**
 * Focus gate for text fields on TV layouts. The field itself is only focusable
 * while editing; otherwise the wrapping Box is the focus target, so D-pad
 * navigation moves across it like a normal item without opening the keyboard.
 * Pressing center/OK enters edit mode and requests focus to the text field;
 * Back/Escape/IME dismissal leaves edit mode and restores the wrapper focus.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TvTextFieldGate(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isTv: Boolean = rememberIsTvLayout(),
    focusRequester: FocusRequester? = null,
    onFocusChanged: (Boolean) -> Unit = {},
    content: @Composable (TvTextFieldScope) -> Unit,
) {
    val gated = isTv
    val ownFocusRequester = remember { FocusRequester() }
    val fieldFocusRequester = remember { FocusRequester() }
    val gateFocusRequester = focusRequester ?: ownFocusRequester
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.isImeVisible

    var editing by remember { mutableStateOf(false) }
    var wrapperFocused by remember { mutableStateOf(false) }
    var fieldFocused by remember { mutableStateOf(false) }
    var sawIme by remember { mutableStateOf(false) }
    var wasEditing by remember { mutableStateOf(false) }
    var restoreFocusPending by remember { mutableStateOf(false) }
    var pendingMove by remember { mutableStateOf<FocusDirection?>(null) }
    var swallowKeyUpCode by remember { mutableStateOf<Int?>(null) }

    val active = if (gated) wrapperFocused || fieldFocused else fieldFocused
    val currentOnFocusChanged by rememberUpdatedState(onFocusChanged)
    var lastNotified by remember { mutableStateOf(false) }
    LaunchedEffect(active, gated) {
        if (active != lastNotified) {
            lastNotified = active
            currentOnFocusChanged(active)
        }
    }

    LaunchedEffect(imeVisible, gated) {
        if (!gated) return@LaunchedEffect
        if (imeVisible) {
            sawIme = true
        } else if (sawIme) {
            sawIme = false
            if (editing) {
                restoreFocusPending = true
                pendingMove = null
                editing = false
            }
        }
    }

    LaunchedEffect(editing, gated) {
        if (!gated) return@LaunchedEffect
        if (editing) {
            wasEditing = true
            withFrameNanos { }
            runCatching { fieldFocusRequester.requestFocus() }
            keyboard?.show()
        } else if (wasEditing) {
            wasEditing = false
            keyboard?.hide()
            val move = pendingMove
            pendingMove = null
            if (restoreFocusPending) {
                restoreFocusPending = false
                withFrameNanos { }
                runCatching { gateFocusRequester.requestFocus() }
                if (move != null) focusManager.moveFocus(move)
            }
        }
    }

    fun stopEditing(move: FocusDirection? = null) {
        if (!editing) return
        pendingMove = move
        restoreFocusPending = true
        editing = false
    }

    if (gated) {
        BackHandler(enabled = editing) {
            stopEditing()
            keyboard?.hide()
        }
    }

    val fieldModifier = if (gated) {
        Modifier
            .fillMaxWidth()
            .focusRequester(fieldFocusRequester)
            .focusProperties { canFocus = editing }
            .onFocusChanged { state ->
                fieldFocused = state.isFocused
                if (!state.isFocused && editing && !wrapperFocused) {
                    // Focus moved to another item: leave edit mode without stealing focus back.
                    restoreFocusPending = false
                    pendingMove = null
                    editing = false
                }
            }
    } else {
        Modifier
            .fillMaxWidth()
            .focusRequester(gateFocusRequester)
            .onFocusChanged { state -> fieldFocused = state.isFocused }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (gated) {
                    Modifier
                        .focusRequester(gateFocusRequester)
                        .onFocusChanged { state -> wrapperFocused = state.isFocused }
                        .onPreviewKeyEvent { event ->
                            if (!enabled) return@onPreviewKeyEvent false
                            val native = event.nativeKeyEvent
                            val action = native.action
                            val keyCode = native.keyCode
                            if (action == KeyEvent.ACTION_UP && keyCode == swallowKeyUpCode) {
                                swallowKeyUpCode = null
                                return@onPreviewKeyEvent true
                            }
                            if (action == KeyEvent.ACTION_DOWN) swallowKeyUpCode = null
                            if (!wrapperFocused && !editing) return@onPreviewKeyEvent false
                            when (TvTextInputKeyPolicy.resolve(keyCode, action, editing)) {
                                TvTextInputKeyResult.PASS -> false
                                TvTextInputKeyResult.CONSUME -> true
                                TvTextInputKeyResult.START_EDIT -> {
                                    if (enabled) {
                                        swallowKeyUpCode = keyCode
                                        editing = true
                                    }
                                    true
                                }
                                TvTextInputKeyResult.EXIT_EDIT -> {
                                    swallowKeyUpCode = keyCode
                                    stopEditing()
                                    true
                                }
                                TvTextInputKeyResult.EXIT_EDIT_UP -> {
                                    swallowKeyUpCode = keyCode
                                    stopEditing(FocusDirection.Up)
                                    true
                                }
                                TvTextInputKeyResult.EXIT_EDIT_DOWN -> {
                                    swallowKeyUpCode = keyCode
                                    stopEditing(FocusDirection.Down)
                                    true
                                }
                            }
                        }
                        .focusable(enabled = enabled)
                } else {
                    Modifier
                },
            ),
    ) {
        content(
            TvTextFieldScope(
                gated = gated,
                editing = if (gated) editing else true,
                active = active,
                fieldModifier = fieldModifier,
            ),
        )
    }
}
