package com.jarvis.iptv.ui.player

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.ui.im.ImColors
import com.jarvis.iptv.ui.im.ImDimens
import com.jarvis.iptv.ui.im.ImFormat
import com.jarvis.iptv.ui.im.imTap
import java.util.Calendar
import java.util.TimeZone

private const val ARCHIVE_SLOT_MS = 60L * 60L * 1000L
private const val ARCHIVE_SLOTS_PER_DAY = 24

internal fun archiveDayStart(
    nowMs: Long,
    dayOffset: Int,
    timeZone: TimeZone = TimeZone.getDefault(),
): Long = Calendar.getInstance(timeZone).apply {
    timeInMillis = nowMs
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    add(Calendar.DAY_OF_YEAR, -dayOffset.coerceAtLeast(0))
}.timeInMillis

internal fun archiveSlotRange(
    nowMs: Long,
    dayOffset: Int,
    slotIndex: Int,
    timeZone: TimeZone = TimeZone.getDefault(),
): Pair<Long, Long> {
    val start = archiveDayStart(nowMs, dayOffset, timeZone) +
        slotIndex.coerceIn(0, ARCHIVE_SLOTS_PER_DAY - 1) * ARCHIVE_SLOT_MS
    val end = if (dayOffset == 0) {
        minOf(start + ARCHIVE_SLOT_MS, maxOf(nowMs, start + 60_000L))
    } else {
        start + ARCHIVE_SLOT_MS
    }
    return start to end
}

@Composable
internal fun PlayerArchiveDialog(
    channel: Channel,
    onDismiss: () -> Unit,
    onPlay: (Long, Long) -> Unit,
) {
    val now = remember(channel.id) { System.currentTimeMillis() }
    val maxDays = channel.archiveDays.coerceIn(1, 7)
    var dayIndex by remember(channel.id) { mutableIntStateOf(0) }
    var slotIndex by remember(channel.id) { mutableIntStateOf(0) }
    val maxSlot = if (dayIndex == 0) {
        ((now - archiveDayStart(now, 0)) / ARCHIVE_SLOT_MS).toInt().coerceIn(0, ARCHIVE_SLOTS_PER_DAY - 1)
    } else {
        ARCHIVE_SLOTS_PER_DAY - 1
    }
    val safeSlot = slotIndex.coerceIn(0, maxSlot)
    val rootFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }
    LaunchedEffect(dayIndex, maxSlot) {
        if (slotIndex > maxSlot) slotIndex = maxSlot
    }
    LaunchedEffect(safeSlot, dayIndex) {
        listState.scrollToItem((safeSlot - 3).coerceAtLeast(0))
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
                .imTap(onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth(0.9f)
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                    .focusRequester(rootFocus)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        val native = event.nativeKeyEvent
                        if (native.action != KeyEvent.ACTION_DOWN) {
                            if (
                                native.action == KeyEvent.ACTION_UP &&
                                (native.keyCode == KeyEvent.KEYCODE_BACK || native.keyCode == KeyEvent.KEYCODE_ESCAPE)
                            ) {
                                onDismiss()
                            }
                            return@onPreviewKeyEvent native.keyCode == KeyEvent.KEYCODE_BACK ||
                                native.keyCode == KeyEvent.KEYCODE_ESCAPE
                        }
                        when (native.keyCode) {
                            KeyEvent.KEYCODE_DPAD_UP -> {
                                slotIndex = (safeSlot - 1).coerceAtLeast(0)
                                true
                            }

                            KeyEvent.KEYCODE_DPAD_DOWN -> {
                                slotIndex = (safeSlot + 1).coerceAtMost(maxSlot)
                                true
                            }

                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                dayIndex = (dayIndex - 1).coerceAtLeast(0)
                                true
                            }

                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                dayIndex = (dayIndex + 1).coerceAtMost(maxDays - 1)
                                true
                            }

                            KeyEvent.KEYCODE_DPAD_CENTER,
                            KeyEvent.KEYCODE_ENTER,
                            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                if (native.repeatCount == 0) {
                                    val (startMs, endMs) = archiveSlotRange(now, dayIndex, safeSlot)
                                    onPlay(startMs, endMs)
                                }
                                true
                            }

                            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                                onDismiss()
                                true
                            }

                            else -> false
                        }
                    }
                    .padding(18.dp),
            ) {
                Text(
                    text = stringResource(R.string.player_archive_title),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = channel.name,
                    color = ImColors.Accent,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.player_archive_hint),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (offset in 0 until maxDays) {
                        val selected = offset == dayIndex
                        val dayText = when (offset) {
                            0 -> stringResource(R.string.player_archive_day_today)
                            1 -> stringResource(R.string.player_archive_day_yesterday)
                            else -> stringResource(R.string.player_archive_day_ago, offset)
                        }
                        Text(
                            text = dayText,
                            color = if (selected) ImColors.Text else ImColors.TextDim,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) ImColors.Accent else ImColors.Card)
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed((0..maxSlot).toList()) { _, slot ->
                        val (startMs, endMs) = archiveSlotRange(now, dayIndex, slot)
                        val selected = slot == safeSlot
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) ImColors.Accent else ImColors.Card)
                                .then(
                                    if (selected) {
                                        Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(12.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                                .imTap {
                                    slotIndex = slot
                                    onPlay(startMs, endMs)
                                }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${ImFormat.clockTime24(startMs)} – ${ImFormat.clockTime24(endMs)}",
                                color = ImColors.Text,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                            )
                            if (selected) {
                                Text(
                                    text = stringResource(R.string.player_archive_play),
                                    color = ImColors.Text,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
