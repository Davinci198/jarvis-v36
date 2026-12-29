package com.jarvis.iptv.ui.player

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jarvis.iptv.R
import com.jarvis.iptv.data.settings.PlayerExitGuard
import com.jarvis.iptv.ui.im.ImColors
import com.jarvis.iptv.ui.im.ImDimens
import kotlinx.coroutines.delay

/** Double-back hint pill + optional confirm dialog, hosted inside the player root Box. */
@Composable
internal fun BoxScope.PlayerExitOverlays(
    hintVisible: Boolean,
    hintTick: Int,
    confirmOpen: Boolean,
    onHintTimeout: () -> Unit,
    onStay: () -> Unit,
    onExit: () -> Unit,
    onHistory: () -> Unit = {},
    onOpenLive: () -> Unit = {},
    onOpenMovies: () -> Unit = {},
    onOpenSeries: () -> Unit = {},
) {
    LaunchedEffect(hintTick) {
        if (hintTick <= 0) return@LaunchedEffect
        delay(PlayerExitGuard.DOUBLE_BACK_WINDOW_MS)
        onHintTimeout()
    }
    if (hintVisible) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 96.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(ImColors.Dialog)
                .border(1.dp, ImColors.Accent, RoundedCornerShape(14.dp))
                .padding(horizontal = 18.dp, vertical = 10.dp),
        ) {
            Text(
                text = stringResource(R.string.player_exit_double_back_hint),
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
    if (confirmOpen) {
        PlayerExitConfirmDialog(
            onStay = onStay,
            onExit = onExit,
            onHistory = onHistory,
            onOpenLive = onOpenLive,
            onOpenMovies = onOpenMovies,
            onOpenSeries = onOpenSeries,
        )
    }
}

/** Confirmation dialog used when Exit validation is set to Confirm. Default focus stays safely. */
@Composable
internal fun PlayerExitConfirmDialog(
    onStay: () -> Unit,
    onExit: () -> Unit,
    onHistory: () -> Unit = {},
    onOpenLive: () -> Unit = {},
    onOpenMovies: () -> Unit = {},
    onOpenSeries: () -> Unit = {},
) {
    var focusIndex by remember { mutableIntStateOf(0) }
    var centerDownSeen by remember { mutableStateOf(false) }
    val rootFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }
    val labels = mapOf(
        PlayerExitAction.STAY to stringResource(R.string.player_exit_stay),
        PlayerExitAction.HISTORY to stringResource(R.string.player_exit_history),
        PlayerExitAction.LIVE to stringResource(R.string.player_exit_live),
        PlayerExitAction.MOVIES to stringResource(R.string.player_exit_movies),
        PlayerExitAction.SERIES to stringResource(R.string.player_exit_series),
        PlayerExitAction.EXIT to stringResource(R.string.player_exit_leave),
    )

    fun activate(action: PlayerExitAction) {
        when (action) {
            PlayerExitAction.STAY -> onStay()
            PlayerExitAction.HISTORY -> onHistory()
            PlayerExitAction.LIVE -> onOpenLive()
            PlayerExitAction.MOVIES -> onOpenMovies()
            PlayerExitAction.SERIES -> onOpenSeries()
            PlayerExitAction.EXIT -> onExit()
        }
    }

    Dialog(
        onDismissRequest = onStay,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ImColors.Scrim)
                .focusRequester(rootFocus)
                .focusable()
                .onPreviewKeyEvent { event ->
                    val native = event.nativeKeyEvent
                    val action = native.action
                    val key = native.keyCode
                    val center = key == KeyEvent.KEYCODE_DPAD_CENTER ||
                        key == KeyEvent.KEYCODE_ENTER ||
                        key == KeyEvent.KEYCODE_NUMPAD_ENTER
                    val isLeft = key == KeyEvent.KEYCODE_DPAD_LEFT
                    val isRight = key == KeyEvent.KEYCODE_DPAD_RIGHT
                    val isUp = key == KeyEvent.KEYCODE_DPAD_UP
                    val isDown = key == KeyEvent.KEYCODE_DPAD_DOWN
                    when {
                        center -> {
                            if (action == KeyEvent.ACTION_DOWN) {
                                if (native.repeatCount == 0) centerDownSeen = true
                            } else if (action == KeyEvent.ACTION_UP) {
                                val activateNow = centerDownSeen && native.repeatCount == 0
                                centerDownSeen = false
                                if (activateNow) {
                                    PlayerExitActions.ordered.getOrNull(
                                        focusIndex.coerceIn(0, PlayerExitActions.ordered.lastIndex),
                                    )?.let { action -> activate(action) }
                                }
                            }
                            true
                        }

                        (isLeft || isRight) && action == KeyEvent.ACTION_DOWN -> {
                            if (native.repeatCount == 0) {
                                focusIndex = PlayerExitActions.moveHorizontal(
                                    focusIndex,
                                    if (isRight) 1 else -1,
                                )
                            }
                            true
                        }

                        (isUp || isDown) && action == KeyEvent.ACTION_DOWN -> {
                            if (native.repeatCount == 0) {
                                focusIndex = PlayerExitActions.moveVertical(
                                    focusIndex,
                                    if (isDown) 1 else -1,
                                )
                            }
                            true
                        }

                        key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE -> {
                            if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) onStay()
                            true
                        }

                        else -> false
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth(0.9f)
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                    .padding(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.player_exit_confirm_title),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.player_exit_confirm_message),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(10.dp))
                PlayerExitActions.ordered.chunked(PlayerExitActions.COLUMNS).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEach { action ->
                            val index = PlayerExitActions.indexOf(action)
                            val focused = index == focusIndex
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                                    .background(if (focused) ImColors.Accent else ImColors.ButtonIdle)
                                    .then(
                                        if (focused) {
                                            Modifier.border(
                                                1.5.dp,
                                                ImColors.Text,
                                                RoundedCornerShape(ImDimens.CardRadius),
                                            )
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .clickable { activate(action) }
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = labels.getValue(action),
                                    color = if (focused) ImColors.Text else ImColors.Text,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 14.sp,
                                    fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
