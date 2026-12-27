package com.jarvis.iptv.ui.im

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput

/** Tap or long-press gesture for touch screens, without creating a focus target. */
fun Modifier.imTapLong(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
): Modifier = if (onLongClick == null) {
    imTap(onClick)
} else {
    composed {
        val currentOnClick = rememberUpdatedState(onClick)
        val currentOnLongClick = rememberUpdatedState(onLongClick)
        pointerInput(Unit) {
            detectTapGestures(
                onTap = { currentOnClick.value() },
                onLongPress = { currentOnLongClick.value?.invoke() },
            )
        }
    }
}
