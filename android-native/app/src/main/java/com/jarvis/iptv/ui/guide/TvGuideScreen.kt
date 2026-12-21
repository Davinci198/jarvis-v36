package com.jarvis.iptv.ui.guide

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.jarvis.iptv.data.epg.EpgProgram
import com.jarvis.iptv.data.epg.EpgState
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.data.model.WatchHistoryEntry
import com.jarvis.iptv.ui.channels.ChannelFilters
import com.jarvis.iptv.ui.channels.ChannelHistory
import com.jarvis.iptv.ui.channels.TvGlyph
import com.jarvis.iptv.ui.components.ClockBadge
import com.jarvis.iptv.ui.components.rememberClockMillis
import com.jarvis.iptv.ui.theme.JarvisColors
import com.jarvis.iptv.ui.theme.JarvisFontFamily
import com.jarvis.iptv.R
import com.jarvis.iptv.util.JarvisLog

private const val SLOT_COUNT = 5

@Composable
internal fun TvGuideScreen(
    channels: List<Channel>,
    favorites: Set<String>,
    providerGroups: ProviderGroups,
    hiddenGroups: ProviderGroups,
    activeGroup: String,
    activeChannelId: String?,
    initialFocusId: String?,
    history: List<WatchHistoryEntry> = emptyList(),
    epg: EpgState = EpgState(),
    onRequestEpg: (Channel?) -> Unit = {},
    onGroupSelected: (String) -> Unit,
    onFocusChanged: (String) -> Unit,
    onPlay: (Channel) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rootFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val drawerListState = rememberLazyListState()
    val historyListState = rememberLazyListState()
    val historyChannels = remember(history, channels) {
        ChannelHistory.recentLive(history, channels)
    }

    val liveChannels = remember(channels, favorites) {
        ChannelFilters.forTab(channels, ChannelKind.LIVE, favorites)
    }
    val hiddenLive = remember(hiddenGroups) {
        hiddenGroups.live
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }
    val groups = remember(liveChannels, providerGroups, hiddenLive) {
        ChannelFilters.groups(liveChannels, providerGroups.live, hiddenLive)
    }
    val counts = remember(liveChannels) { ChannelFilters.groupCounts(liveChannels) }
    val selectedGroup = TvGuideState.resolveGroup(activeGroup, groups)
    val filtered = remember(liveChannels, selectedGroup) {
        ChannelFilters.filter(liveChannels, "", selectedGroup)
    }

    var focusId by rememberSaveable {
        mutableStateOf(initialFocusId?.takeIf { it.isNotBlank() } ?: activeChannelId.orEmpty())
    }
    var drawerOpen by rememberSaveable { mutableStateOf(false) }
    var drawerIndex by rememberSaveable { mutableIntStateOf(0) }
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    var historyIndex by rememberSaveable { mutableIntStateOf(0) }

    val focusIndex = TvGuideState.resolveFocusIndex(
        channels = filtered,
        rememberedId = focusId.takeIf { it.isNotBlank() },
        currentId = activeChannelId,
    )
    val focusedChannel = filtered.getOrNull(focusIndex)
    val focusedPrograms = epg.programsFor(focusedChannel)

    LaunchedEffect(Unit) {
        onRequestEpg(null)
    }
    LaunchedEffect(focusedChannel?.id) {
        focusedChannel?.let { onRequestEpg(it) }
    }
    LaunchedEffect(filtered, focusIndex) {
        if (focusIndex >= 0) {
            val id = filtered[focusIndex].id
            if (focusId != id) {
                focusId = id
                onFocusChanged(id)
            }
        }
    }
    LaunchedEffect(focusIndex, filtered.size) {
        if (filtered.isNotEmpty() && focusIndex >= 0) {
            listState.scrollToItem((focusIndex - 2).coerceAtLeast(0))
        }
    }
    LaunchedEffect(drawerOpen, drawerIndex, groups.size) {
        if (drawerOpen && groups.isNotEmpty()) {
            drawerListState.scrollToItem((drawerIndex - 2).coerceAtLeast(0))
        }
    }
    LaunchedEffect(historyOpen, historyIndex, historyChannels.size) {
        if (historyOpen && historyChannels.isNotEmpty()) {
            historyListState.scrollToItem((historyIndex - 2).coerceAtLeast(0))
        }
    }
    LaunchedEffect(drawerOpen, historyOpen) {
        if (!drawerOpen && !historyOpen) {
            withFrameNanos { }
            runCatching { rootFocus.requestFocus() }
        }
    }
    LaunchedEffect(Unit) {
        JarvisLog.i(
            "GUIDE open channels=${liveChannels.size} groups=${groups.size} " +
                "group=${JarvisLog.scrub(selectedGroup)}"
        )
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }
    LaunchedEffect(selectedGroup) {
        JarvisLog.i(
            "GUIDE group=${JarvisLog.scrub(selectedGroup)} channels=${filtered.size} " +
                "focus=$focusIndex"
        )
    }
    LaunchedEffect(focusId, drawerOpen, historyOpen) {
        if (!drawerOpen && !historyOpen && focusId.isNotBlank()) {
            JarvisLog.i("GUIDE focus id=$focusId index=$focusIndex")
        }
    }

    fun selectGroup() {
        val group = groups.getOrNull(drawerIndex) ?: return
        JarvisLog.i("GUIDE group select group=${JarvisLog.scrub(group)}")
        onGroupSelected(group)
        drawerOpen = false
    }

    fun playFocused() {
        val target = filtered.getOrNull(focusIndex) ?: return
        JarvisLog.i("GUIDE play id=${target.id} name=${target.name.take(80)}")
        onPlay(target)
    }

    fun moveFocus(delta: Int) {
        if (filtered.isEmpty() || focusIndex < 0) return
        val next = (focusIndex + delta).coerceIn(0, filtered.lastIndex)
        val id = filtered[next].id
        focusId = id
        onFocusChanged(id)
    }

    fun openGroupDrawer() {
        if (groups.isEmpty()) return
        val idx = groups.indexOf(selectedGroup)
        drawerIndex = if (idx >= 0) idx else 0
        historyOpen = false
        drawerOpen = true
        JarvisLog.i("GUIDE drawer open groups=${groups.size} index=$drawerIndex")
    }

    fun closeGroupDrawer() {
        if (!drawerOpen) return
        drawerOpen = false
        JarvisLog.i("GUIDE drawer close")
    }

    fun openHistory() {
        if (historyOpen) return
        if (drawerOpen) drawerOpen = false
        val idx = historyChannels.indexOfFirst { it.id == activeChannelId }
        historyIndex = if (idx >= 0) idx else 0
        historyOpen = true
        JarvisLog.i("GUIDE history open channels=${historyChannels.size} index=$historyIndex")
    }

    fun closeHistory() {
        if (!historyOpen) return
        historyOpen = false
        JarvisLog.i("GUIDE history close")
    }

    fun playHistory() {
        val target = historyChannels.getOrNull(historyIndex) ?: return
        JarvisLog.i("GUIDE history play id=${target.id} name=${target.name.take(80)}")
        historyOpen = false
        onPlay(target)
    }

    BackHandler {
        when {
            drawerOpen -> closeGroupDrawer()
            historyOpen -> closeHistory()
            else -> {
                JarvisLog.i("GUIDE back")
                onBack()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(JarvisColors.bg)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                val keyCode = native.keyCode
                val action = native.action
                val isCenter = keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                    keyCode == KeyEvent.KEYCODE_ENTER ||
                    keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                val isBack = keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE

                if (isCenter) {
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                        when {
                            drawerOpen -> selectGroup()
                            historyOpen -> playHistory()
                            else -> playFocused()
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                if (isBack) {
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                        when {
                            drawerOpen -> closeGroupDrawer()
                            historyOpen -> closeHistory()
                            else -> {
                                JarvisLog.i("GUIDE back")
                                onBack()
                            }
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                if (action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                if (drawerOpen) {
                    when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (drawerIndex > 0) drawerIndex -= 1
                            return@onPreviewKeyEvent true
                        }

                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (drawerIndex < groups.lastIndex) drawerIndex += 1
                            return@onPreviewKeyEvent true
                        }

                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            closeGroupDrawer()
                            return@onPreviewKeyEvent true
                        }

                        KeyEvent.KEYCODE_DPAD_LEFT -> return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                if (historyOpen) {
                    when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (historyIndex > 0) historyIndex -= 1
                            return@onPreviewKeyEvent true
                        }

                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (historyIndex < historyChannels.lastIndex) historyIndex += 1
                            return@onPreviewKeyEvent true
                        }

                        KeyEvent.KEYCODE_DPAD_LEFT,
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            closeHistory()
                            return@onPreviewKeyEvent true
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        moveFocus(-1)
                        return@onPreviewKeyEvent true
                    }

                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        moveFocus(1)
                        return@onPreviewKeyEvent true
                    }

                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        openGroupDrawer()
                        return@onPreviewKeyEvent true
                    }

                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        openHistory()
                        return@onPreviewKeyEvent true
                    }

                    else -> return@onPreviewKeyEvent false
                }
            },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            GuideHeader(
                totalChannels = liveChannels.size,
                filteredCount = filtered.size,
                selectedGroup = selectedGroup,
                focusedChannel = focusedChannel,
                focusedPrograms = focusedPrograms,
                focusedLoading = epg.isLoadingFor(focusedChannel),
            )
            TimelineBar()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(JarvisColors.border),
            )
            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        TvGlyph(modifier = Modifier.size(42.dp), color = JarvisColors.accentDim)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.guide_tv_list_empty_title),
                            color = JarvisColors.accentDim,
                            fontFamily = JarvisFontFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.guide_tv_list_empty_subtitle),
                            color = JarvisColors.textDim,
                            fontFamily = JarvisFontFamily,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    itemsIndexed(filtered, key = { _, item -> item.id }) { index, item ->
                        GuideChannelRow(
                            index = index,
                            channel = item,
                            programs = epg.programsFor(item),
                            loading = epg.isLoadingFor(item),
                            focused = index == focusIndex,
                            current = item.id == activeChannelId,
                            onTap = {
                                focusId = item.id
                                onFocusChanged(item.id)
                                JarvisLog.i("GUIDE play id=${item.id} name=${item.name.take(80)}")
                                onPlay(item)
                            },
                        )
                    }
                }
            }
            Text(
                text = stringResource(R.string.guide_tv_controls_hint),
                color = JarvisColors.textMuted,
                fontFamily = JarvisFontFamily,
                fontSize = 9.sp,
                letterSpacing = 0.8.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(JarvisColors.bgPanel)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }

        if (drawerOpen) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Color.Black.copy(alpha = 0.45f)),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .widthIn(max = 380.dp)
                    .fillMaxWidth(0.48f)
                    .background(JarvisColors.bgPanel)
                    .border(1.dp, JarvisColors.accent.copy(alpha = 0.7f))
                    .padding(vertical = 12.dp),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp)) {
                    Text(
                        text = stringResource(R.string.guide_tv_groups_title),
                        color = JarvisColors.accent,
                        fontFamily = JarvisFontFamily,
                        fontSize = 16.sp,
                        letterSpacing = 2.sp,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.guide_tv_groups_hint, groups.size),
                        color = JarvisColors.textDim,
                        fontFamily = JarvisFontFamily,
                        fontSize = 10.sp,
                        letterSpacing = 0.5.sp,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(JarvisColors.border),
                )
                LazyColumn(
                    state = drawerListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 6.dp),
                ) {
                    itemsIndexed(groups, key = { _, group -> group }) { index, group ->
                        val focused = index == drawerIndex
                        val active = group == selectedGroup
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    when {
                                        focused -> JarvisColors.accent.copy(alpha = 0.20f)
                                        active -> JarvisColors.accent.copy(alpha = 0.10f)
                                        else -> Color.Transparent
                                    },
                                )
                                .border(
                                    1.dp,
                                    if (focused) JarvisColors.accent else Color.Transparent,
                                    RoundedCornerShape(6.dp),
                                )
                                .pointerInput(group) {
                                    detectTapGestures(
                                        onTap = {
                                            drawerIndex = index
                                            selectGroup()
                                        },
                                    )
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = groupLabel(group),
                                color = if (focused || active) JarvisColors.accent else JarvisColors.text,
                                fontFamily = JarvisFontFamily,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = groupCountLabel(group, liveChannels.size, counts),
                                color = if (focused) JarvisColors.accent else JarvisColors.textDim,
                                fontFamily = JarvisFontFamily,
                                fontSize = 10.sp,
                            )
                        }
                    }
                }
            }
        }

        if (historyOpen) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Color.Black.copy(alpha = 0.45f)),
            )
            GuideHistoryDrawer(
                channels = historyChannels,
                selectedIndex = historyIndex,
                activeChannelId = activeChannelId,
                listState = historyListState,
                onSelect = { channel ->
                    historyOpen = false
                    JarvisLog.i("GUIDE history play id=${channel.id} name=${channel.name.take(80)}")
                    onPlay(channel)
                },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
private fun GuideHeader(
    totalChannels: Int,
    filteredCount: Int,
    selectedGroup: String,
    focusedChannel: Channel?,
    focusedPrograms: List<EpgProgram>,
    focusedLoading: Boolean,
) {
    val now = rememberClockMillis()
    val epgText = if (focusedChannel != null) {
        TvGuideState.epgCellText(
            channel = focusedChannel,
            programs = focusedPrograms,
            nowMs = now,
            loading = focusedLoading,
        )
    } else {
        TvGuideState.EPG_EMPTY
    }
    val secondaryText = if (focusedChannel != null) {
        TvGuideState.epgSecondaryText(focusedPrograms, now)
    } else {
        null
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(JarvisColors.bgPanel)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.guide_tv_header_title),
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$filteredCount / $totalChannels",
                color = JarvisColors.accentDim,
                fontFamily = JarvisFontFamily,
                fontSize = 11.sp,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(end = 10.dp),
            )
            ClockBadge(compact = true, color = JarvisColors.accent)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "${groupLabel(selectedGroup)} · ${stringResource(R.string.guide_tv_live)}",
            color = JarvisColors.textDim,
            fontFamily = JarvisFontFamily,
            fontSize = 10.sp,
            letterSpacing = 1.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = focusedChannel?.name ?: stringResource(R.string.guide_tv_no_channels),
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 14.sp,
                letterSpacing = 0.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            focusedChannel?.let { channel ->
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = channelGroupLabel(channel),
                    color = JarvisColors.textDim,
                    fontFamily = JarvisFontFamily,
                    fontSize = 10.sp,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = epgText,
            color = if (secondaryText != null) JarvisColors.text else JarvisColors.textDim,
            fontFamily = JarvisFontFamily,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (secondaryText != null) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = secondaryText,
                color = JarvisColors.textDim,
                fontFamily = JarvisFontFamily,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TimelineBar() {
    val now = rememberClockMillis()
    val date = remember(now / 60_000L) { TvGuideState.formatGuideDate(now) }
    val slots = remember(now / 60_000L) { TvGuideState.timelineLabels(now) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(JarvisColors.bg.copy(alpha = 0.92f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(0.42f)
                .padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = date,
                color = JarvisColors.accentDim,
                fontFamily = JarvisFontFamily,
                fontSize = 10.sp,
                letterSpacing = 0.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(modifier = Modifier.weight(0.58f)) {
            slots.forEachIndexed { index, label ->
                Text(
                    text = label,
                    color = if (index == 0) JarvisColors.accent else JarvisColors.textDim,
                    fontFamily = JarvisFontFamily,
                    fontSize = 10.sp,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun GuideChannelRow(
    index: Int,
    channel: Channel,
    programs: List<EpgProgram>,
    loading: Boolean,
    focused: Boolean,
    current: Boolean,
    onTap: () -> Unit,
) {
    val now = rememberClockMillis()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(
                when {
                    focused -> JarvisColors.accent.copy(alpha = 0.18f)
                    current -> JarvisColors.accent.copy(alpha = 0.08f)
                    else -> JarvisColors.bgPanel.copy(alpha = 0.55f)
                },
            )
            .border(
                if (focused) 2.dp else 1.dp,
                when {
                    focused -> JarvisColors.accent
                    current -> JarvisColors.accentDim.copy(alpha = 0.6f)
                    else -> JarvisColors.border.copy(alpha = 0.65f)
                },
                RoundedCornerShape(6.dp),
            )
            .pointerInput(channel.id) {
                detectTapGestures(onTap = { onTap() })
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(0.42f)
                .fillMaxHeight()
                .padding(start = 8.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = (index + 1).toString().padStart(3, '0'),
                color = if (focused) JarvisColors.accent else JarvisColors.accentDim,
                fontFamily = JarvisFontFamily,
                fontSize = 10.sp,
                modifier = Modifier.width(34.dp),
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(JarvisColors.bg),
                contentAlignment = Alignment.Center,
            ) {
                if (!channel.logo.isNullOrBlank()) {
                    SubcomposeAsyncImage(
                        model = channel.logo,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(3.dp),
                        loading = { TvGlyph(Modifier.size(18.dp)) },
                        error = { TvGlyph(Modifier.size(18.dp)) },
                    )
                } else {
                    TvGlyph(Modifier.size(20.dp))
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = channel.name,
                        color = if (focused) JarvisColors.accent else JarvisColors.text,
                        fontFamily = JarvisFontFamily,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (current) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.guide_tv_now),
                            color = JarvisColors.amber,
                            fontFamily = JarvisFontFamily,
                            fontSize = 8.sp,
                            letterSpacing = 0.5.sp,
                            maxLines = 1,
                        )
                    }
                }
                Text(
                    text = channelGroupLabel(channel).uppercase(),
                    color = JarvisColors.textDim,
                    fontFamily = JarvisFontFamily,
                    fontSize = 9.sp,
                    letterSpacing = 0.8.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier = Modifier
                .weight(0.58f)
                .fillMaxHeight()
                .padding(vertical = 5.dp, horizontal = 4.dp),
        ) {
            Row(modifier = Modifier.matchParentSize()) {
                repeat(SLOT_COUNT) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .border(
                                0.5.dp,
                                JarvisColors.border.copy(alpha = 0.45f),
                            ),
                    )
                }
            }
            Text(
                text = TvGuideState.epgCellText(channel, programs, now, loading),
                color = if (focused) JarvisColors.text else JarvisColors.textDim,
                fontFamily = JarvisFontFamily,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(horizontal = 10.dp),
            )
        }
    }
}

@Composable
private fun GuideHistoryDrawer(
    channels: List<Channel>,
    selectedIndex: Int,
    activeChannelId: String?,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onSelect: (Channel) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .widthIn(max = 420.dp)
            .fillMaxWidth(0.46f)
            .background(JarvisColors.bgPanel)
            .border(1.dp, JarvisColors.accent.copy(alpha = 0.7f))
            .padding(vertical = 12.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp)) {
            Text(
                text = stringResource(R.string.guide_tv_history_title),
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (channels.isEmpty()) {
                    stringResource(R.string.guide_tv_history_empty_hint)
                } else {
                    stringResource(R.string.guide_tv_history_hint, channels.size)
                },
                color = JarvisColors.textDim,
                fontFamily = JarvisFontFamily,
                fontSize = 10.sp,
                letterSpacing = 0.5.sp,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(JarvisColors.border),
        )
        if (channels.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.guide_tv_history_empty),
                    color = JarvisColors.textDim,
                    fontFamily = JarvisFontFamily,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 6.dp),
            ) {
                itemsIndexed(channels, key = { _, item -> item.id }) { index, item ->
                    val focused = index == selectedIndex
                    val current = item.id == activeChannelId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                when {
                                    focused -> JarvisColors.accent.copy(alpha = 0.20f)
                                    current -> JarvisColors.accent.copy(alpha = 0.08f)
                                    else -> Color.Transparent
                                },
                            )
                            .border(
                                if (focused) 2.dp else 1.dp,
                                when {
                                    focused -> JarvisColors.accent
                                    current -> JarvisColors.accentDim.copy(alpha = 0.6f)
                                    else -> Color.Transparent
                                },
                                RoundedCornerShape(6.dp),
                            )
                            .pointerInput(item.id) {
                                detectTapGestures(onTap = { onSelect(item) })
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = (index + 1).toString().padStart(2, '0'),
                            color = if (focused) JarvisColors.accent else JarvisColors.accentDim,
                            fontFamily = JarvisFontFamily,
                            fontSize = 10.sp,
                            modifier = Modifier.width(28.dp),
                        )
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(JarvisColors.bg),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!item.logo.isNullOrBlank()) {
                                SubcomposeAsyncImage(
                                    model = item.logo,
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(3.dp),
                                    loading = { TvGlyph(Modifier.size(16.dp)) },
                                    error = { TvGlyph(Modifier.size(16.dp)) },
                                )
                            } else {
                                TvGlyph(Modifier.size(18.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                color = if (focused) JarvisColors.accent else JarvisColors.text,
                                fontFamily = JarvisFontFamily,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = channelGroupLabel(item).uppercase(),
                                color = JarvisColors.textDim,
                                fontFamily = JarvisFontFamily,
                                fontSize = 9.sp,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (current) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.guide_tv_now),
                                color = JarvisColors.amber,
                                fontFamily = JarvisFontFamily,
                                fontSize = 8.sp,
                                letterSpacing = 0.5.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun channelGroupLabel(channel: Channel): String =
    channel.group?.trim()?.takeIf { it.isNotBlank() } ?: stringResource(R.string.guide_uncategorized)

@Composable
private fun groupLabel(group: String): String = when (group) {
    ChannelFilters.ALL -> stringResource(R.string.guide_tv_all_groups)
    else -> group
}

private fun groupCountLabel(
    group: String,
    totalChannels: Int,
    counts: Map<String, Int>,
): String = if (group == ChannelFilters.ALL) {
    "$totalChannels"
} else {
    (counts[group] ?: 0).toString()
}
