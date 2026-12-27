package com.jarvis.iptv.ui.im

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import com.jarvis.iptv.data.settings.DisplayMode

internal val LocalDisplayMode = compositionLocalOf { DisplayMode.AUTO }

internal object ImLayout {
    const val TV_WIDTH_DP = 720f

    fun isTv(displayMode: DisplayMode, widthDp: Float, uiMode: Int): Boolean = when (displayMode) {
        DisplayMode.TV -> true
        DisplayMode.PHONE -> false
        DisplayMode.AUTO -> isTelevision(uiMode) || widthDp >= TV_WIDTH_DP
    }

    fun isTelevision(uiMode: Int): Boolean =
        (uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION
}

@Composable
internal fun rememberIsTvLayout(): Boolean {
    val configuration = LocalConfiguration.current
    return ImLayout.isTv(
        displayMode = LocalDisplayMode.current,
        widthDp = configuration.screenWidthDp.toFloat(),
        uiMode = configuration.uiMode,
    )
}

@Composable
internal fun rememberIsTvLayout(maxWidth: Dp): Boolean {
    val configuration = LocalConfiguration.current
    return ImLayout.isTv(
        displayMode = LocalDisplayMode.current,
        widthDp = maxWidth.value,
        uiMode = configuration.uiMode,
    )
}
