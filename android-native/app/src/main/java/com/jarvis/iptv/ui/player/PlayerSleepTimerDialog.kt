package com.jarvis.iptv.ui.player

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jarvis.iptv.ui.im.PhoneRemoteDialog
import androidx.compose.ui.window.DialogProperties
import com.jarvis.iptv.R
import com.jarvis.iptv.data.settings.SleepTimer
import com.jarvis.iptv.ui.im.ImColors
import com.jarvis.iptv.ui.im.ImDimens

/** Sleep timer presets (off + 15/30/60/120/180 min) with D-pad and touch selection. */
@Composable
internal fun PlayerSleepTimerDialog(
    activeMinutes: Int,
    remainingMs: Long,
    onSelectMinutes: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val choices = SleepTimer.CHOICE_MINUTES
    var focusIndex by remember {
        mutableIntStateOf(choices.indexOf(activeMinutes).coerceAtLeast(0))
    }
    var centerDownSeen by remember { mutableStateOf(false) }
    val rootFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }
    val labels = ArrayList<String>(choices.size)
    for (minutes in choices) {
        labels += if (minutes <= 0) {
            stringResource(R.string.player_sleep_off)
        } else {
            stringResource(R.string.player_sleep_minutes, minutes)
        }
    }

    PhoneRemoteDialog(
        onDismissRequest = onDismiss,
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
                    when {
                        center -> {
                            if (action == KeyEvent.ACTION_DOWN) {
                                if (native.repeatCount == 0) centerDownSeen = true
                            } else if (action == KeyEvent.ACTION_UP) {
                                val activateNow = centerDownSeen && native.repeatCount == 0
                                centerDownSeen = false
                                if (activateNow) {
                                    choices.getOrNull(focusIndex)?.let(onSelectMinutes)
                                }
                            }
                            true
                        }

                        key == KeyEvent.KEYCODE_DPAD_UP && action == KeyEvent.ACTION_DOWN -> {
                            if (focusIndex > 0) focusIndex -= 1
                            true
                        }

                        key == KeyEvent.KEYCODE_DPAD_DOWN && action == KeyEvent.ACTION_DOWN -> {
                            if (focusIndex < choices.lastIndex) focusIndex += 1
                            true
                        }

                        (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE) &&
                            action == KeyEvent.ACTION_UP && native.repeatCount == 0 -> {
                            onDismiss()
                            true
                        }

                        key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE -> true
                        else -> false
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth(0.9f)
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                    .padding(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.player_sleep_title),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (activeMinutes > 0) {
                        stringResource(
                            R.string.player_sleep_active_remaining,
                            SleepTimer.formatRemaining(remainingMs),
                        )
                    } else {
                        stringResource(R.string.player_sleep_hint)
                    },
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(10.dp))
                choices.forEachIndexed { index, minutes ->
                    val focused = index == focusIndex
                    val active = minutes == activeMinutes
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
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
                            .clickable { onSelectMinutes(minutes) }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = labels[index],
                            color = ImColors.Text,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 15.sp,
                            fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (active) {
                            Text(
                                text = "✓",
                                color = ImColors.Text,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}
