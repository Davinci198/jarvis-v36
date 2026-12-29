package com.jarvis.iptv.ui.im

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.R
import com.jarvis.iptv.data.epg.EpgProgram
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.ui.JarvisUiState
import com.jarvis.iptv.ui.channels.ChannelFilters

private const val GUIDE_SLOT_MS = 30L * 60L * 1000L
private const val GUIDE_SLOTS = 8
private const val GUIDE_BLOCK_MS = GUIDE_SLOT_MS * GUIDE_SLOTS
private const val GUIDE_BLOCKS_PER_DAY = 6
private const val GUIDE_DAY_COUNT = 3
private const val GUIDE_TOTAL_BLOCKS = GUIDE_BLOCKS_PER_DAY * GUIDE_DAY_COUNT
private const val GUIDE_DAY_MS = 24L * 60L * 60L * 1000L
private val GUIDE_CHANNEL_WIDTH = 200.dp

private fun guideBlockForNow(nowMs: Long): Int {
    val dayStart = GuidePrograms.dayStartMs(nowMs)
    return (((nowMs - dayStart) / GUIDE_BLOCK_MS).toInt())
        .coerceIn(0, GUIDE_BLOCKS_PER_DAY - 1)
}

@Composable
internal fun ImGuideScreen(
    ui: JarvisUiState,
    onOpenMenu: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onRequestEpg: (Channel?) -> Unit,
    onPlay: (Channel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val live = remember(ui.source.channels, ui.source.favorites, ui.source.hiddenChannelIds) {
        ChannelFilters.forTab(
            ui.source.channels,
            ChannelKind.LIVE,
            ui.source.favorites,
            hidden = ui.source.hiddenChannelIds,
        )
    }
    val channels = live
    var focusedIndex by rememberSaveable { mutableIntStateOf(0) }
    var slotIndex by rememberSaveable { mutableIntStateOf(0) }
    val initialNow = remember { System.currentTimeMillis() }
    var blockIndex by rememberSaveable {
        mutableIntStateOf(guideBlockForNow(initialNow))
    }
    val rootFocus = remember { FocusRequester() }
    val centerHold = remember { ImCenterHold() }
    val listState = rememberLazyListState()
    val now by rememberImNow(30_000L)
    val safeBlockIndex = blockIndex.coerceIn(0, GUIDE_TOTAL_BLOCKS - 1)
    val dayStartBase = GuidePrograms.dayStartMs(now)
    val windowStart = dayStartBase + safeBlockIndex * GUIDE_BLOCK_MS
    val dayOffset = safeBlockIndex / GUIDE_BLOCKS_PER_DAY
    val focusedChannel = channels.getOrNull(focusedIndex.coerceIn(0, (channels.size - 1).coerceAtLeast(0)))
    val slotStart = windowStart + slotIndex * GUIDE_SLOT_MS
    val focusedPrograms = ui.epg.programsFor(focusedChannel)
    val selectedProgram = GuidePrograms.programForSlot(focusedPrograms, slotStart, GUIDE_SLOT_MS)
    val catchupProgram = focusedChannel?.let {
        GuidePrograms.catchupProgram(it, focusedPrograms, slotStart, GUIDE_SLOT_MS, now)
    }

    LaunchedEffect(focusedChannel?.id, slotIndex, safeBlockIndex) {
        centerHold.reset()
    }

    LaunchedEffect(Unit) { onRequestEpg(null) }
    LaunchedEffect(focusedChannel?.id) {
        focusedChannel?.let { onRequestEpg(it) }
    }
    LaunchedEffect(channels.size) {
        if (channels.isEmpty()) {
            focusedIndex = 0
        } else if (focusedIndex > channels.lastIndex) {
            focusedIndex = channels.lastIndex
        }
    }
    LaunchedEffect(focusedIndex, channels.size) {
        if (channels.isNotEmpty() && focusedIndex >= 0) {
            val visible = listState.layoutInfo.visibleItemsInfo
            val first = visible.firstOrNull()?.index ?: 0
            val last = visible.lastOrNull()?.index ?: 0
            if (focusedIndex < first || focusedIndex > last) {
                listState.scrollToItem((focusedIndex - 2).coerceAtLeast(0))
            }
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }

    fun playCatchup(channel: Channel, program: EpgProgram) {
        centerHold.reset()
        onPlay(GuidePrograms.archiveChannel(channel, program))
    }

    fun handleKey(event: KeyEvent): Boolean {
        val action = event.action
        val key = event.keyCode
        val center = key == KeyEvent.KEYCODE_DPAD_CENTER ||
            key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER
        if (key == KeyEvent.KEYCODE_MENU && action == KeyEvent.ACTION_DOWN) {
            onOpenMenu()
            return true
        }
        if (channels.isEmpty()) {
            if (center && action == KeyEvent.ACTION_UP && event.repeatCount == 0 &&
                !ui.source.loading && ui.source.error == null
            ) {
                onOpenPlaylists()
                return true
            }
            return false
        }
        if (action == KeyEvent.ACTION_DOWN &&
            (key == KeyEvent.KEYCODE_PAGE_UP || key == KeyEvent.KEYCODE_PAGE_DOWN)
        ) {
            blockIndex = if (key == KeyEvent.KEYCODE_PAGE_UP) {
                (safeBlockIndex - 1).coerceAtLeast(0)
            } else {
                (safeBlockIndex + 1).coerceAtMost(GUIDE_TOTAL_BLOCKS - 1)
            }
            slotIndex = 0
            return true
        }
        if (center) {
            val channel = focusedChannel
            val archiveProgram = catchupProgram
            if (channel != null && archiveProgram != null) {
                if (action == KeyEvent.ACTION_DOWN) {
                    if (centerHold.onDown(event.eventTime, event.repeatCount) == ImHoldEvent.LONG_PRESS) {
                        playCatchup(channel, archiveProgram)
                    }
                    return true
                }
                if (action == KeyEvent.ACTION_UP) {
                    when (centerHold.onUp(event.eventTime)) {
                        ImHoldEvent.TAP -> onPlay(channel)
                        ImHoldEvent.NONE -> if (event.repeatCount == 0) onPlay(channel)
                        else -> Unit
                    }
                    return true
                }
                return true
            }
            if (action == KeyEvent.ACTION_UP && event.repeatCount == 0) {
                channel?.let { onPlay(it) }
            }
            return true
        }
        if (key != KeyEvent.KEYCODE_DPAD_UP && key != KeyEvent.KEYCODE_DPAD_DOWN &&
            key != KeyEvent.KEYCODE_DPAD_LEFT && key != KeyEvent.KEYCODE_DPAD_RIGHT
        ) return false
        if (action != KeyEvent.ACTION_DOWN) return true
        when (key) {
            KeyEvent.KEYCODE_DPAD_UP -> focusedIndex = (focusedIndex - 1).coerceAtLeast(0)
            KeyEvent.KEYCODE_DPAD_DOWN -> focusedIndex = (focusedIndex + 1).coerceAtMost(channels.lastIndex)
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (slotIndex > 0) {
                    slotIndex -= 1
                } else if (safeBlockIndex > 0) {
                    blockIndex = safeBlockIndex - 1
                    slotIndex = GUIDE_SLOTS - 1
                }
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (slotIndex < GUIDE_SLOTS - 1) {
                    slotIndex += 1
                } else if (safeBlockIndex < GUIDE_TOTAL_BLOCKS - 1) {
                    blockIndex = safeBlockIndex + 1
                    slotIndex = 0
                }
            }
        }
        return true
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ImColors.Bg)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { handleKey(it.nativeKeyEvent) }
            .pointerInput(Unit) { detectTapGestures { rootFocus.requestFocus() } },
    ) {
        if (channels.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ImMenuButton(focused = false, onClick = onOpenMenu, size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.im_guide_title),
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                ImStatusView(
                    iconRes = R.drawable.ic_playlist,
                    title = stringResource(R.string.guide_status_no_data_title),
                    subtitle = stringResource(R.string.guide_status_no_data_source),
                    actionLabel = stringResource(R.string.im_add_playlist_cta),
                    onAction = onOpenPlaylists,
                    actionFocused = true,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 80.dp),
                )
            }
            return@Box
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ImMenuButton(focused = false, onClick = onOpenMenu, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.im_guide_title),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.im_guide_hint),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (day in 0 until GUIDE_DAY_COUNT) {
                    val dayStart = dayStartBase + day * GUIDE_DAY_MS
                    val selected = day == dayOffset
                    Box(
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) ImColors.Accent.copy(alpha = 0.28f) else ImColors.Menu,
                            )
                            .then(
                                if (selected) {
                                    Modifier.border(1.dp, ImColors.Accent, RoundedCornerShape(10.dp))
                                } else {
                                    Modifier
                                },
                            )
                            .imTap {
                                rootFocus.requestFocus()
                                blockIndex = if (day == 0) {
                                    guideBlockForNow(now)
                                } else {
                                    day * GUIDE_BLOCKS_PER_DAY
                                }
                                slotIndex = 0
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = GuidePrograms.dayLabel(dayStart),
                            color = if (selected) ImColors.Accent else ImColors.TextDim,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = "${ImFormat.clockTime24(windowStart)} – " +
                        ImFormat.clockTime24(windowStart + GUIDE_BLOCK_MS),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
            selectedProgram?.let { program ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ImColors.Menu)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${ImFormat.clockTime24(program.startMs)} – ${ImFormat.clockTime24(program.endMs)}",
                            color = ImColors.Accent,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = program.title,
                            color = ImColors.Text,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (catchupProgram != null) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.im_guide_catchup_hint),
                                color = ImColors.TextDim,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    val description = program.description?.trim().orEmpty()
                    if (description.isNotEmpty()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = description,
                            color = ImColors.TextDim,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.width(GUIDE_CHANNEL_WIDTH))
                for (slot in 0 until GUIDE_SLOTS) {
                    val slotStart = windowStart + slot * GUIDE_SLOT_MS
                    val selected = slot == slotIndex
                    Text(
                        text = ImFormat.clockTime24(slotStart),
                        color = if (selected) ImColors.Accent else ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(channels, key = { _, c -> c.id }) { index, channel ->
                    val programs = ui.epg.programsFor(channel)
                    val rowFocused = index == focusedIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (rowFocused) ImColors.Accent.copy(alpha = 0.22f) else ImColors.Menu)
                            .then(
                                if (rowFocused) {
                                    Modifier.border(1.dp, ImColors.Accent, RoundedCornerShape(14.dp))
                                } else {
                                    Modifier
                                },
                            )
                            .imTap {
                                focusedIndex = index
                                onPlay(channel)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = channel.name,
                            color = ImColors.Text,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 13.sp,
                            fontWeight = if (rowFocused) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .width(GUIDE_CHANNEL_WIDTH)
                                .padding(horizontal = 12.dp),
                        )
                        for (slot in 0 until GUIDE_SLOTS) {
                            val slotStart = windowStart + slot * GUIDE_SLOT_MS
                            val slotEnd = slotStart + GUIDE_SLOT_MS
                            val program = programs.firstOrNull {
                                it.startMs < slotEnd && it.endMs > slotStart
                            }
                            val cellSelected = rowFocused && slot == slotIndex
                            val current = program != null && slotStart >= program.startMs && slotStart < program.endMs
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .padding(horizontal = 2.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        when {
                                            cellSelected -> ImColors.Accent
                                            program != null -> ImColors.Card
                                            else -> ImColors.Menu.copy(alpha = 0.4f)
                                        },
                                    )
                                    .imTap {
                                        focusedIndex = index
                                        slotIndex = slot
                                    }
                                    .padding(horizontal = 6.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(
                                    text = program?.title ?: "—",
                                    color = when {
                                        cellSelected -> ImColors.Text
                                        current -> ImColors.Text
                                        else -> ImColors.TextDim
                                    },
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 11.sp,
                                    fontWeight = if (cellSelected || current) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
