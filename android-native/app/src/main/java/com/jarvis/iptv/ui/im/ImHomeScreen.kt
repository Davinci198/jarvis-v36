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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.WatchHistoryEntry
import com.jarvis.iptv.ui.JarvisUiState
import com.jarvis.iptv.ui.channels.formatHistoryTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class HomeRowType { CONTINUE, RECENT, CHANNELS }

private data class HomeRowData(
    val key: String,
    val title: String,
    val type: HomeRowType,
    val continueItems: List<HomeContinueItem> = emptyList(),
    val historyItems: List<WatchHistoryEntry> = emptyList(),
    val channels: List<Channel> = emptyList(),
) {
    val itemCount: Int
        get() = when (type) {
            HomeRowType.CONTINUE -> continueItems.size
            HomeRowType.RECENT -> historyItems.size
            HomeRowType.CHANNELS -> channels.size
        }
}

@Composable
internal fun ImHomeScreen(
    ui: JarvisUiState,
    onOpenMenu: () -> Unit,
    onPlay: (Channel) -> Unit,
    onResolveEpisode: suspend (WatchHistoryEntry) -> Channel?,
    modifier: Modifier = Modifier,
) {
    val continueItems = remember(
        ui.source.history,
        ui.source.playbackPositions,
        ui.source.hiddenChannelIds,
    ) {
        HomeFeed.continueWatching(
            history = ui.source.history,
            positions = ui.source.playbackPositions,
            hiddenChannelIds = ui.source.hiddenChannelIds,
        )
    }
    val recentItems = remember(ui.source.history, ui.source.hiddenChannelIds) {
        HomeFeed.recent(ui.source.history, ui.source.hiddenChannelIds)
    }
    val favoriteItems = remember(
        ui.source.channels,
        ui.source.favorites,
        ui.source.favoriteChannels,
        ui.source.hiddenChannelIds,
    ) {
        HomeFeed.favoriteChannels(
            channels = ui.source.channels,
            favorites = ui.source.favorites,
            hiddenChannelIds = ui.source.hiddenChannelIds,
            favoriteChannels = ui.source.favoriteChannels,
        )
    }
    val liveItems = remember(ui.source.channels, ui.source.hiddenChannelIds) {
        HomeFeed.liveChannels(ui.source.channels, ui.source.hiddenChannelIds)
    }
    val sections = buildList {
        if (continueItems.isNotEmpty()) {
            add(
                HomeRowData(
                    key = "continue",
                    title = stringResource(R.string.im_home_continue),
                    type = HomeRowType.CONTINUE,
                    continueItems = continueItems,
                )
            )
        }
        if (recentItems.isNotEmpty()) {
            add(
                HomeRowData(
                    key = "recent",
                    title = stringResource(R.string.im_home_recent),
                    type = HomeRowType.RECENT,
                    historyItems = recentItems,
                )
            )
        }
        if (favoriteItems.isNotEmpty()) {
            add(
                HomeRowData(
                    key = "favorites",
                    title = stringResource(R.string.im_home_favorites),
                    type = HomeRowType.CHANNELS,
                    channels = favoriteItems,
                )
            )
        }
        if (liveItems.isNotEmpty()) {
            add(
                HomeRowData(
                    key = "live",
                    title = stringResource(R.string.im_home_live),
                    type = HomeRowType.CHANNELS,
                    channels = liveItems,
                )
            )
        }
    }

    val channelsById = remember(ui.source.channels) { ui.source.channels.associateBy { it.id } }
    val now = remember(ui.source.history) { System.currentTimeMillis() }
    val rootFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf<String?>(null) }
    var resolvingId by remember { mutableStateOf<String?>(null) }
    var sectionIndex by rememberSaveable { mutableIntStateOf(0) }
    val selectedBySection = remember { mutableStateMapOf<String, Int>() }
    val safeSectionIndex = sectionIndex.coerceIn(0, (sections.size - 1).coerceAtLeast(0))
    val currentSection = sections.getOrNull(safeSectionIndex)
    val currentItemIndex = currentSection?.let { row ->
        (selectedBySection[row.key] ?: 0).coerceIn(0, (row.itemCount - 1).coerceAtLeast(0))
    } ?: 0

    val unavailableTemplate = stringResource(R.string.im_history_unavailable)
    val missingTemplate = stringResource(R.string.im_history_missing)

    LaunchedEffect(sections.size) {
        if (sectionIndex > sections.lastIndex) sectionIndex = sections.lastIndex.coerceAtLeast(0)
        val keys = sections.mapTo(HashSet()) { it.key }
        selectedBySection.keys.retainAll(keys)
    }
    LaunchedEffect(safeSectionIndex) {
        if (sections.isNotEmpty()) listState.animateScrollToItem(safeSectionIndex)
    }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(3000)
            notice = null
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }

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

    fun activateCurrent() {
        val row = sections.getOrNull(safeSectionIndex) ?: return
        val index = currentItemIndex
        when (row.type) {
            HomeRowType.CONTINUE -> row.continueItems.getOrNull(index)?.let { activateEntry(it.entry) }
            HomeRowType.RECENT -> row.historyItems.getOrNull(index)?.let { activateEntry(it) }
            HomeRowType.CHANNELS -> row.channels.getOrNull(index)?.let {
                notice = null
                onPlay(it)
            }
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
                    onOpenMenu()
                    return@onPreviewKeyEvent true
                }
                val center = key == KeyEvent.KEYCODE_DPAD_CENTER ||
                    key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER
                if (center) {
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) activateCurrent()
                    return@onPreviewKeyEvent true
                }
                if (key != KeyEvent.KEYCODE_DPAD_UP && key != KeyEvent.KEYCODE_DPAD_DOWN &&
                    key != KeyEvent.KEYCODE_DPAD_LEFT && key != KeyEvent.KEYCODE_DPAD_RIGHT
                ) return@onPreviewKeyEvent false
                if (action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent true
                val row = sections.getOrNull(safeSectionIndex)
                if (row == null) return@onPreviewKeyEvent true
                when (key) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (row.itemCount > 0) {
                            selectedBySection[row.key] =
                                (currentItemIndex - 1 + row.itemCount) % row.itemCount
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (row.itemCount > 0) {
                            selectedBySection[row.key] = (currentItemIndex + 1) % row.itemCount
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        if (safeSectionIndex > 0) sectionIndex = safeSectionIndex - 1
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (safeSectionIndex < sections.lastIndex) sectionIndex = safeSectionIndex + 1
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
                    focused = false,
                    onClick = onOpenMenu,
                    size = 42.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.im_home_title),
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.im_home_subtitle),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                    )
                }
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
            if (sections.isEmpty()) {
                ImStatusView(
                    iconRes = R.drawable.ic_live_tv,
                    title = stringResource(R.string.im_home_empty_title),
                    subtitle = stringResource(R.string.im_home_empty_subtitle),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(sections, key = { _, row -> row.key }) { rowIndex, row ->
                        HomeRow(
                            row = row,
                            sectionFocused = rowIndex == safeSectionIndex,
                            focusedItem = if (rowIndex == safeSectionIndex) {
                                currentItemIndex
                            } else {
                                (selectedBySection[row.key] ?: 0).coerceIn(0, (row.itemCount - 1).coerceAtLeast(0))
                            },
                            now = now,
                            resolvingId = resolvingId,
                            onFocusItem = { index -> selectedBySection[row.key] = index },
                            onActivateEntry = { entry, index ->
                                rootFocus.requestFocus()
                                selectedBySection[row.key] = index
                                activateEntry(entry)
                            },
                            onActivateChannel = { channel, index ->
                                rootFocus.requestFocus()
                                selectedBySection[row.key] = index
                                notice = null
                                onPlay(channel)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeRow(
    row: HomeRowData,
    sectionFocused: Boolean,
    focusedItem: Int,
    now: Long,
    resolvingId: String?,
    onFocusItem: (Int) -> Unit,
    onActivateEntry: (WatchHistoryEntry, Int) -> Unit,
    onActivateChannel: (Channel, Int) -> Unit,
) {
    val rowState = rememberLazyListState()
    val itemCount = row.itemCount
    LaunchedEffect(focusedItem, itemCount) {
        if (itemCount <= 0) return@LaunchedEffect
        val visible = rowState.layoutInfo.visibleItemsInfo
        val first = visible.firstOrNull()?.index ?: 0
        val last = visible.lastOrNull()?.index ?: 0
        if (visible.isEmpty() || focusedItem < first || focusedItem > last) {
            rowState.animateScrollToItem((focusedItem - 1).coerceAtLeast(0))
        }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        ImSectionHeader(
            text = row.title,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
        LazyRow(
            state = rowState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (row.type) {
                HomeRowType.CONTINUE -> itemsIndexed(
                    row.continueItems,
                    key = { _, item -> "continue-${item.entry.channelId}" },
                ) { index, item ->
                    val channel = remember(item.entry.channelId) { item.entry }
                    HomeCard(
                        title = channel.name,
                        subtitle = "${stringResource(ImFormat.kindLabelRes(channel.kind))} · " +
                            stringResource(R.string.im_home_at, ImFormat.formatTimeMs(item.positionMs)),
                        logoUrl = channel.logo,
                        badge = ImFormat.formatTimeMs(item.positionMs),
                        focused = sectionFocused && index == focusedItem,
                        onClick = {
                            onFocusItem(index)
                            onActivateEntry(channel, index)
                        },
                    )
                }
                HomeRowType.RECENT -> itemsIndexed(
                    row.historyItems,
                    key = { _, entry -> "recent-${entry.channelId}" },
                ) { index, entry ->
                    val resolving = resolvingId == entry.channelId
                    HomeCard(
                        title = entry.name,
                        subtitle = if (resolving) {
                            stringResource(R.string.guide_history_loading)
                        } else {
                            "${stringResource(ImFormat.kindLabelRes(entry.kind))} · " +
                                formatHistoryTime(entry.watchedAt, now)
                        },
                        logoUrl = entry.logo,
                        badge = null,
                        focused = sectionFocused && index == focusedItem,
                        onClick = {
                            onFocusItem(index)
                            onActivateEntry(entry, index)
                        },
                    )
                }
                HomeRowType.CHANNELS -> itemsIndexed(
                    row.channels,
                    key = { _, channel -> "channel-${channel.id}" },
                ) { index, channel ->
                    HomeCard(
                        title = channel.name,
                        subtitle = channel.group?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.guide_uncategorized),
                        logoUrl = channel.logo,
                        badge = null,
                        focused = sectionFocused && index == focusedItem,
                        onClick = {
                            onFocusItem(index)
                            onActivateChannel(channel, index)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeCard(
    title: String,
    subtitle: String,
    logoUrl: String?,
    badge: String?,
    focused: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(ImDimens.CardRadius)
    Column(
        modifier = Modifier
            .width(172.dp)
            .clip(shape)
            .background(if (focused) ImColors.Accent else ImColors.Card)
            .then(if (focused) Modifier.border(1.5.dp, ImColors.Text, shape) else Modifier)
            .imTap(onClick)
            .padding(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(ImColors.Panel),
            contentAlignment = Alignment.Center,
        ) {
            ImLogo(
                logoUrl = logoUrl,
                name = title,
                modifier = Modifier.fillMaxSize().padding(6.dp),
                contentScale = ContentScale.Fit,
                letterSize = 24,
            )
            if (!badge.isNullOrBlank()) {
                Text(
                    text = badge,
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xCC000000))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.heightIn(min = 36.dp),
        )
        Text(
            text = subtitle,
            color = ImColors.TextDim,
            fontFamily = FontFamily.SansSerif,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
