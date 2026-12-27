package com.jarvis.iptv.ui.im

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelVisibility
import com.jarvis.iptv.data.model.WatchHistoryEntry
import com.jarvis.iptv.ui.JarvisUiState
import com.jarvis.iptv.ui.channels.formatHistoryTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class HistoryZone { TOP, LIST }

@Composable
internal fun ImHistoryScreen(
    ui: JarvisUiState,
    onOpenMenu: () -> Unit,
    onPlay: (Channel) -> Unit,
    onResolveEpisode: suspend (WatchHistoryEntry) -> Channel?,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val entries = remember(ui.source.history, ui.source.hiddenChannelIds) {
        ChannelVisibility.filterHistory(ui.source.history, ui.source.hiddenChannelIds)
    }
    val channelsById = remember(ui.source.channels) { ui.source.channels.associateBy { it.id } }
    val now = remember(entries) { System.currentTimeMillis() }
    val rootFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf<String?>(null) }
    var resolvingId by remember { mutableStateOf<String?>(null) }
    var zone by rememberSaveable { mutableStateOf(HistoryZone.LIST) }
    var topIndex by rememberSaveable { mutableIntStateOf(0) }
    var listIndex by rememberSaveable { mutableIntStateOf(0) }
    val topCount = if (entries.isNotEmpty()) 2 else 1

    LaunchedEffect(notice) {
        if (notice != null) {
            delay(3000)
            notice = null
        }
    }
    LaunchedEffect(entries.size) {
        if (entries.isEmpty()) {
            listIndex = 0
            topIndex = 0
            zone = HistoryZone.TOP
        } else if (listIndex > entries.lastIndex) {
            listIndex = entries.lastIndex
        }
    }
    LaunchedEffect(listIndex, entries.size) {
        if (entries.isNotEmpty()) {
            val visible = listState.layoutInfo.visibleItemsInfo
            val first = visible.firstOrNull()?.index ?: 0
            val last = visible.lastOrNull()?.index ?: 0
            if (listIndex < first || listIndex > last) {
                listState.scrollToItem((listIndex - 2).coerceAtLeast(0))
            }
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }

    val unavailableTemplate = stringResource(R.string.im_history_unavailable)
    val missingTemplate = stringResource(R.string.im_history_missing)

    fun resolvableEntry(entry: WatchHistoryEntry): Boolean {
        val channel = channelsById[entry.channelId]
        return channel == null &&
            entry.kind == ChannelKind.SERIES &&
            entry.seriesId != null &&
            entry.seasonNumber != null &&
            entry.episodeNumber != null
    }

    fun activateEntry(entry: WatchHistoryEntry) {
        val channel = channelsById[entry.channelId]
        val resolvable = resolvableEntry(entry)
        when {
            channel != null -> {
                notice = null
                onPlay(channel)
            }
            resolvable -> {
                if (resolvingId == null) {
                    notice = null
                    resolvingId = entry.channelId
                    scope.launch {
                        val resolved = runCatching { onResolveEpisode(entry) }.getOrNull()
                        resolvingId = null
                        if (resolved != null) {
                            onPlay(resolved)
                        } else {
                            notice = unavailableTemplate.replace("%1\$s", "“${entry.name.take(60)}”")
                        }
                    }
                }
            }
            else -> notice = missingTemplate.replace("%1\$s", "“${entry.name.take(60)}”")
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ImColors.Bg)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                val key = native.keyCode
                val action = native.action
                if (key == KeyEvent.KEYCODE_MENU && action == KeyEvent.ACTION_DOWN) {
                    onOpenMenu(); return@onPreviewKeyEvent true
                }
                val center = key == KeyEvent.KEYCODE_DPAD_CENTER ||
                    key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER
                if (center) {
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                        when (zone) {
                            HistoryZone.TOP -> if (topIndex == 0) onOpenMenu() else if (entries.isNotEmpty()) onClear()
                            HistoryZone.LIST -> entries.getOrNull(listIndex)?.let { activateEntry(it) }
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                if (key != KeyEvent.KEYCODE_DPAD_UP && key != KeyEvent.KEYCODE_DPAD_DOWN &&
                    key != KeyEvent.KEYCODE_DPAD_LEFT && key != KeyEvent.KEYCODE_DPAD_RIGHT
                ) return@onPreviewKeyEvent false
                if (action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent true
                when (zone) {
                    HistoryZone.TOP -> when (key) {
                        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT ->
                            topIndex = (topIndex + 1) % topCount
                        KeyEvent.KEYCODE_DPAD_DOWN ->
                            if (entries.isNotEmpty()) zone = HistoryZone.LIST
                    }
                    HistoryZone.LIST -> when (key) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (listIndex > 0) listIndex -= 1 else zone = HistoryZone.TOP
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (listIndex < entries.lastIndex) listIndex += 1
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> if (listIndex == 0) zone = HistoryZone.TOP
                    }
                }
                true
            }
            .pointerInput(Unit) { detectTapGestures { rootFocus.requestFocus() } },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ImMenuButton(
                    focused = zone == HistoryZone.TOP && topIndex == 0,
                    onClick = onOpenMenu,
                    size = 42.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.im_history_title),
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.guide_history_recent),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                    )
                }
                if (entries.isNotEmpty()) {
                    ImPill(
                        text = stringResource(R.string.im_clear_history),
                        focused = zone == HistoryZone.TOP && topIndex == 1,
                        onClick = onClear,
                        height = 34.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = entries.size.toString().padStart(4, '0'),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            notice?.let { message ->
                Text(
                    text = message,
                    color = ImColors.Pink,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ImColors.Pink.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            if (entries.isEmpty()) {
                ImStatusView(
                    iconRes = R.drawable.ic_history,
                    title = stringResource(R.string.guide_history_empty_title),
                    subtitle = stringResource(R.string.im_history_empty_subtitle),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 14.dp,
                        end = 14.dp,
                        top = 6.dp,
                        bottom = 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(entries, key = { _, e -> e.channelId }) { index, entry ->
                        val focused = zone == HistoryZone.LIST && index == listIndex
                        val channel = channelsById[entry.channelId]
                        val resolvable = resolvableEntry(entry)
                        val available = channel != null || resolvable
                        val resolving = resolvingId == entry.channelId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(66.dp)
                                .clip(RoundedCornerShape(ImDimens.CardRadius))
                                .background(if (focused) ImColors.Accent else ImColors.Menu)
                                .then(
                                    if (focused) Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(ImDimens.CardRadius))
                                    else Modifier
                                )
                                .imTap {
                                    rootFocus.requestFocus()
                                    activateEntry(entry)
                                }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = (index + 1).toString(),
                                color = if (focused) ImColors.Text else ImColors.TextDim,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(28.dp),
                            )
                            ImLogo(
                                logoUrl = entry.logo ?: channel?.logo,
                                name = entry.name,
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                letterSize = 17,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.name,
                                    color = if (available) ImColors.Text else ImColors.TextDim,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${stringResource(ImFormat.kindLabelRes(entry.kind)).uppercase()} · " +
                                        "${entry.group?.takeIf { it.isNotBlank() } ?: stringResource(R.string.guide_uncategorized)} · " +
                                        formatHistoryTime(entry.watchedAt, now),
                                    color = if (focused) ImColors.Text else ImColors.TextDim,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (resolving) {
                                Text(
                                    text = stringResource(R.string.guide_history_loading),
                                    color = if (focused) ImColors.Text else ImColors.TextDim,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 11.sp,
                                )
                            } else {
                                Icon(
                                    imageVector = if (available) Icons.Filled.PlayArrow else Icons.Filled.Refresh,
                                    contentDescription = null,
                                    tint = if (available) ImColors.Text else ImColors.TextDim,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
