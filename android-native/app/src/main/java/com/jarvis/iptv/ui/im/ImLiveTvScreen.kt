package com.jarvis.iptv.ui.im

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star as StarOutline
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.R
import com.jarvis.iptv.data.epg.EpgProgram
import com.jarvis.iptv.data.epg.EpgState
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.ui.JarvisUiState
import com.jarvis.iptv.ui.channels.ChannelFilters
import com.jarvis.iptv.ui.guide.TvGuideState

private const val SLOT_MS = 30L * 60L * 1000L
private const val WINDOW_SLOTS = 5
private const val EPG_RETRY_WINDOW_MS = 5L * 60L * 1000L
private const val TOP_MENU = 0
private const val TOP_GROUP = 1
private const val TOP_LIVE = 2
private const val TOP_MOVIES = 3
private const val TOP_SERIES = 4
private const val TOP_SEARCH = 5
private const val TOP_FAV = 6
private const val TOP_REMINDER = 7
private const val TOP_ACTION_COUNT = 8

private enum class GuideZone { TOP, PROVIDERS, ROWS }

@Composable
internal fun ImLiveTvScreen(
    ui: JarvisUiState,
    activeGroup: String,
    onGroupSelected: (String) -> Unit,
    onOpenMenu: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenRoute: (ImRoute) -> Unit,
    onSelectProvider: (String) -> Unit,
    onRequestEpg: (Channel?) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onToggleGroupHidden: (ChannelKind, String) -> Unit,
    onSetHiddenGroups: (ChannelKind, List<String>) -> Unit,
    onSelectGroupKind: (ChannelKind, String) -> Unit,
    onOpenCategory: (String) -> Unit,
    onCreateCategory: () -> Unit,
    onOpenChannelMenu: (Channel) -> Unit,
    onToggleReminder: (Channel, EpgProgram) -> Unit,
    onPlay: (Channel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val liveChannels = remember(ui.source.channels, ui.source.favorites, ui.source.hiddenChannelIds) {
        ChannelFilters.forTab(
            ui.source.channels,
            ChannelKind.LIVE,
            ui.source.favorites,
            hidden = ui.source.hiddenChannelIds,
        )
    }
    val anyLiveInSource = remember(ui.source.channels) {
        ui.source.channels.any { it.kind == ChannelKind.LIVE }
    }
    val allLiveHidden = anyLiveInSource && liveChannels.isEmpty()
    val hiddenSet = remember(ui.source.hiddenGroups) {
        ui.source.hiddenGroups.live.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }
    val groups = remember(liveChannels, ui.source.providerGroups, hiddenSet) {
        ChannelFilters.groups(liveChannels, ui.source.providerGroups.live, hiddenSet)
    }
    val selectedGroup = remember(activeGroup, groups) {
        if (activeGroup in groups) activeGroup else ChannelFilters.ALL
    }
    val filtered = remember(liveChannels, selectedGroup) {
        ChannelFilters.filter(liveChannels, "", selectedGroup, hidden = ui.source.hiddenChannelIds)
    }
    val centerHold = remember { ImCenterHold() }

    val providers = ui.source.activeProviders
    val showProviders = providers.size >= 2
    var providerIndex by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(providers.map { it.id }, ui.source.currentListId) {
        val idx = providers.indexOfFirst { it.id == ui.source.currentListId }
        providerIndex = if (idx >= 0) idx else 0
    }
    var focusZone by rememberSaveable { mutableStateOf(GuideZone.ROWS) }
    var topIndex by rememberSaveable { mutableIntStateOf(TOP_GROUP) }
    var focusedIndex by rememberSaveable { mutableIntStateOf(0) }
    var focusedProgIndex by rememberSaveable { mutableIntStateOf(-1) }
    var groupsOpen by rememberSaveable { mutableStateOf(false) }
    val rootFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val now by rememberImNow(30_000L)
    val windowStart = (now / SLOT_MS) * SLOT_MS
    val windowEnd = windowStart + WINDOW_SLOTS * SLOT_MS
    val density = LocalDensity.current

    LaunchedEffect(Unit) { onRequestEpg(null) }
    LaunchedEffect(focusedIndex, filtered.size, selectedGroup) {
        if (filtered.isEmpty()) {
            focusedIndex = 0
            focusedProgIndex = -1
        } else if (focusedIndex > filtered.lastIndex) {
            focusedIndex = filtered.lastIndex
            focusedProgIndex = -1
        }
    }
    LaunchedEffect(selectedGroup, activeGroup, ui.source.hydrated) {
        focusedIndex = 0
        focusedProgIndex = -1
        focusZone = GuideZone.ROWS
        if (selectedGroup != activeGroup && ui.source.hydrated) onGroupSelected(selectedGroup)
    }
    val focusedChannel = filtered.getOrNull(focusedIndex)
    LaunchedEffect(focusedIndex, filtered.size) {
        if (filtered.isNotEmpty() && focusedIndex >= 0) {
            val visible = listState.layoutInfo.visibleItemsInfo
            val first = visible.firstOrNull()?.index ?: 0
            val last = visible.lastOrNull()?.index ?: 0
            if (focusedIndex < first || focusedIndex > last) {
                listState.scrollToItem((focusedIndex - 2).coerceAtLeast(0))
            }
        }
    }
    LaunchedEffect(groupsOpen) {
        if (!groupsOpen) {
            withFrameNanos { }
            runCatching { rootFocus.requestFocus() }
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }

    fun programsFor(channel: Channel): List<EpgProgram> =
        ui.epg.programsFor(channel)
            .filter { it.endMs > windowStart && it.startMs < windowEnd }
            .sortedBy { it.startMs }

    val focusedPrograms = if (focusedChannel != null) programsFor(focusedChannel) else emptyList()
    val selectedCellProgram = if (focusedProgIndex >= 0) focusedPrograms.getOrNull(focusedProgIndex) else null
    val displayProgram = selectedCellProgram
        ?: focusedPrograms.firstOrNull { now >= it.startMs && now < it.endMs }
        ?: focusedPrograms.firstOrNull { it.startMs > now }
        ?: focusedPrograms.firstOrNull()
    val focusedCurrentProgram = focusedPrograms.firstOrNull { now >= it.startMs && now < it.endMs }
    LaunchedEffect(
        focusedChannel?.id,
        focusedCurrentProgram?.endMs,
        now / EPG_RETRY_WINDOW_MS,
    ) {
        focusedChannel?.let { onRequestEpg(it) }
    }

    val playlistName = ui.draft.listName.trim().ifEmpty {
        ui.source.savedLists.firstOrNull { it.id == ui.source.currentListId }?.name
            ?: ui.source.source?.let { ImFormat.sourceLabel(it) }
            ?: stringResource(R.string.im_menu_no_playlist)
    }
    val isTvLayout = rememberIsTvLayout()
    val topOrder = buildList {
        add(TOP_MENU)
        add(TOP_GROUP)
        if (isTvLayout) {
            add(TOP_LIVE)
            add(TOP_MOVIES)
            add(TOP_SERIES)
        }
        add(TOP_SEARCH)
        add(TOP_FAV)
        if (isTvLayout && focusedChannel != null && displayProgram != null && displayProgram.startMs > now) {
            add(TOP_REMINDER)
        }
    }
    LaunchedEffect(topOrder) {
        if (topIndex !in topOrder) topIndex = TOP_MENU
    }
    val groupLabelText = when (selectedGroup) {
        ChannelFilters.ALL -> stringResource(R.string.im_group_all)
        ChannelFilters.UNCATEGORIZED -> stringResource(R.string.guide_uncategorized)
        else -> selectedGroup
    }

    fun moveToRow(index: Int) {
        focusedIndex = index.coerceIn(0, (filtered.size - 1).coerceAtLeast(0))
        focusedProgIndex = -1
    }

    fun handleKey(event: KeyEvent): Boolean {
        val action = event.action
        val key = event.keyCode
        val centerKey = key == KeyEvent.KEYCODE_DPAD_CENTER ||
            key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER
        if (!centerKey && action == KeyEvent.ACTION_DOWN) centerHold.reset()
        if (key == KeyEvent.KEYCODE_MENU && action == KeyEvent.ACTION_DOWN) {
            onOpenMenu()
            return true
        }
        if (liveChannels.isEmpty()) {
            val isCenter = key == KeyEvent.KEYCODE_DPAD_CENTER ||
                key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER
            if (isCenter) {
                if (action == KeyEvent.ACTION_UP && event.repeatCount == 0 &&
                    !ui.source.loading && ui.source.error == null
                ) {
                    if (allLiveHidden) onOpenRoute(ImRoute.HIDDEN) else onOpenPlaylists()
                }
                return true
            }
            return false
        }
        val center = key == KeyEvent.KEYCODE_DPAD_CENTER ||
            key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER
        if (center) {
            if (focusZone == GuideZone.ROWS && focusedChannel != null) {
                if (action == KeyEvent.ACTION_DOWN) {
                    val hold = centerHold.onDown(event.eventTime, event.repeatCount)
                    if (hold == ImHoldEvent.LONG_PRESS) {
                        centerHold.reset()
                        focusedChannel?.let { onOpenChannelMenu(it) }
                    }
                    return true
                }
                if (action == KeyEvent.ACTION_UP) {
                    when (centerHold.onUp(event.eventTime)) {
                        ImHoldEvent.TAP -> focusedChannel?.let { onPlay(it) }
                        ImHoldEvent.LONG_PRESS -> focusedChannel?.let { onOpenChannelMenu(it) }
                        else -> Unit
                    }
                    return true
                }
                return true
            }
            if (action == KeyEvent.ACTION_UP && event.repeatCount == 0) {
                when (focusZone) {
                    GuideZone.TOP -> when (topIndex) {
                        TOP_MENU -> onOpenMenu()
                        TOP_LIVE -> onOpenRoute(ImRoute.LIVE)
                        TOP_MOVIES -> onOpenRoute(ImRoute.MOVIES)
                        TOP_SERIES -> onOpenRoute(ImRoute.SERIES)
                        TOP_GROUP -> groupsOpen = true
                        TOP_SEARCH -> onOpenSearch()
                        TOP_FAV -> focusedChannel?.let { onToggleFavorite(it.id) }
                        TOP_REMINDER -> {
                            if (focusedChannel != null && displayProgram != null && displayProgram.startMs > now) {
                                onToggleReminder(focusedChannel, displayProgram)
                            }
                        }
                    }
                    GuideZone.PROVIDERS -> {
                        if (!ui.source.loading) {
                            providers.getOrNull(providerIndex)?.let { p ->
                                if (p.id != ui.source.currentListId) onSelectProvider(p.id)
                            }
                        }
                    }
                    GuideZone.ROWS -> Unit
                }
            }
            return true
        }
        if (key != KeyEvent.KEYCODE_DPAD_UP && key != KeyEvent.KEYCODE_DPAD_DOWN &&
            key != KeyEvent.KEYCODE_DPAD_LEFT && key != KeyEvent.KEYCODE_DPAD_RIGHT
        ) return false
        if (action != KeyEvent.ACTION_DOWN) return true
        when (focusZone) {
            GuideZone.TOP -> when (key) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    val position = topOrder.indexOf(topIndex).coerceAtLeast(0)
                    topIndex = topOrder[(position - 1 + topOrder.size) % topOrder.size]
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val position = topOrder.indexOf(topIndex).coerceAtLeast(0)
                    topIndex = topOrder[(position + 1) % topOrder.size]
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> if (showProviders) {
                    focusZone = GuideZone.PROVIDERS
                    providerIndex = providers.indexOfFirst { it.id == ui.source.currentListId }.coerceAtLeast(0)
                } else {
                    focusZone = GuideZone.ROWS
                }
            }
            GuideZone.PROVIDERS -> when (key) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (providers.isNotEmpty()) providerIndex = (providerIndex - 1).coerceIn(0, providers.lastIndex)
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (providers.isNotEmpty()) providerIndex = (providerIndex + 1).coerceIn(0, providers.lastIndex)
                }
                KeyEvent.KEYCODE_DPAD_UP -> focusZone = GuideZone.TOP
                KeyEvent.KEYCODE_DPAD_DOWN -> focusZone = GuideZone.ROWS
            }
            GuideZone.ROWS -> when (key) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (focusedIndex > 0) moveToRow(focusedIndex - 1)
                    else {
                        if (showProviders) {
                            focusZone = GuideZone.PROVIDERS
                            providerIndex = providers.indexOfFirst { it.id == ui.source.currentListId }.coerceAtLeast(0)
                        } else {
                            focusZone = GuideZone.TOP
                            topIndex = TOP_GROUP
                        }
                    }
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (focusedIndex < filtered.lastIndex) moveToRow(focusedIndex + 1)
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (focusedProgIndex >= 0) {
                        focusedProgIndex -= 1
                    } else {
                        groupsOpen = true
                    }
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (focusedProgIndex == -1 && focusedPrograms.isNotEmpty()) {
                        focusedProgIndex = 0
                    } else if (focusedProgIndex < focusedPrograms.lastIndex) {
                        focusedProgIndex += 1
                    }
                }
            }
        }
        return true
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(ImColors.Bg)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { handleKey(it.nativeKeyEvent) }
            .pointerInput(Unit) { detectTapGestures { rootFocus.requestFocus() } },
    ) {
        val isTv = rememberIsTvLayout(maxWidth)
        if (liveChannels.isEmpty()) {
            val loading = ui.source.loading
            val error = ui.source.error
            ImStatusView(
                iconRes = when {
                    error != null -> R.drawable.ic_live_tv
                    allLiveHidden -> R.drawable.ic_star_outline_im
                    else -> R.drawable.ic_playlist
                },
                title = when {
                    loading -> stringResource(R.string.guide_status_syncing_title)
                    error != null -> stringResource(R.string.guide_status_signal_error_title)
                    allLiveHidden -> stringResource(R.string.im_hidden_all_title)
                    else -> stringResource(R.string.guide_status_no_data_title)
                },
                subtitle = when {
                    loading -> stringResource(R.string.guide_status_syncing_subtitle)
                    error != null -> error
                    allLiveHidden -> stringResource(R.string.im_hidden_all_subtitle)
                    else -> stringResource(R.string.guide_status_no_data_source)
                },
                loading = loading,
                actionLabel = when {
                    loading -> null
                    allLiveHidden -> stringResource(R.string.im_menu_hidden_channels)
                    else -> stringResource(R.string.im_add_playlist_cta)
                },
                onAction = when {
                    loading -> null
                    allLiveHidden -> ({ onOpenRoute(ImRoute.HIDDEN) })
                    else -> onOpenPlaylists
                },
                actionFocused = true,
                modifier = Modifier.align(Alignment.Center),
            )
        } else if (isTv) {
            Column(modifier = Modifier.fillMaxSize()) {
                GuideInfoPane(
                    channel = focusedChannel,
                    program = displayProgram,
                    programs = focusedPrograms,
                    epg = ui.epg,
                    now = now,
                    groupLabel = stringResource(R.string.im_group_label, groupLabelText),
                    favorite = focusedChannel?.id in ui.source.favorites,
                    canRemind = displayProgram != null &&
                        displayProgram.startMs > now &&
                        focusedChannel != null,
                    hasReminder = focusedChannel != null && displayProgram != null &&
                        ui.settings.hasReminder(ui.source.currentListId, focusedChannel.id, displayProgram.startMs),
                    focusZone = focusZone,
                    topIndex = topIndex,
                    onOpenMenu = onOpenMenu,
                    onOpenRoute = onOpenRoute,
                    onOpenGroups = { groupsOpen = true },
                    onOpenSearch = onOpenSearch,
                    onToggleFavorite = { focusedChannel?.let { onToggleFavorite(it.id) } },
                    onToggleReminder = {
                        if (focusedChannel != null && displayProgram != null) {
                            onToggleReminder(focusedChannel, displayProgram)
                        }
                    },
                )
                if (showProviders) ImProviderSelector(
                    providers = providers,
                    selectedId = ui.source.currentListId,
                    focusedId = providers.getOrNull(providerIndex)?.id.takeIf { focusZone == GuideZone.PROVIDERS },
                    loading = ui.source.loading,
                    onSelect = onSelectProvider,
                    modifier = Modifier.fillMaxWidth(),
                )
                GuideTimelineHeader(
                    now = now,
                    windowStart = windowStart,
                    isTv = true,
                )
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 10.dp,
                        end = 10.dp,
                        top = 4.dp,
                        bottom = 20.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(filtered, key = { index, c -> "$index|${c.id}" }) { index, channel ->
                        val programs = programsFor(channel)
                        GuideTvRow(
                            index = index,
                            channel = channel,
                            programs = programs,
                            epg = ui.epg,
                            now = now,
                            windowStart = windowStart,
                            windowEnd = windowEnd,
                            rowFocused = index == focusedIndex,
                            focusedProgIndex = if (index == focusedIndex) focusedProgIndex else -1,
                            active = ui.activeChannel?.id == channel.id,
                            favorite = channel.id in ui.source.favorites,
                            density = density,
                            onClick = { onPlay(channel) },
                            onLongClick = { onOpenChannelMenu(channel) },
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
            ) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ImMenuButton(
                        focused = focusZone == GuideZone.TOP && topIndex == TOP_MENU,
                        onClick = onOpenMenu,
                        size = 40.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.im_menu_live),
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (focusZone == GuideZone.TOP && topIndex == TOP_SEARCH) ImColors.Accent else ImColors.Menu)
                            .imTap(onOpenSearch),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = ImColors.Text,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    val favorite = focusedChannel?.id in ui.source.favorites
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (focusZone == GuideZone.TOP && topIndex == TOP_FAV) ImColors.Accent else ImColors.Menu)
                            .imTap { focusedChannel?.let { onToggleFavorite(it.id) } },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (favorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = null,
                            tint = if (favorite) ImColors.Pink else ImColors.Text,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ImPill(
                        text = stringResource(R.string.im_menu_live),
                        selected = true,
                        onClick = { onOpenRoute(ImRoute.LIVE) },
                        height = 30.dp,
                        textSize = 11,
                        modifier = Modifier.weight(1f),
                    )
                    ImPill(
                        text = stringResource(R.string.im_menu_movies),
                        onClick = { onOpenRoute(ImRoute.MOVIES) },
                        height = 30.dp,
                        textSize = 11,
                        modifier = Modifier.weight(1f),
                    )
                    ImPill(
                        text = stringResource(R.string.im_menu_series),
                        onClick = { onOpenRoute(ImRoute.SERIES) },
                        height = 30.dp,
                        textSize = 11,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(6.dp))
                if (showProviders) ImProviderSelector(
                    providers = providers,
                    selectedId = ui.source.currentListId,
                    focusedId = providers.getOrNull(providerIndex)?.id.takeIf { focusZone == GuideZone.PROVIDERS },
                    loading = ui.source.loading,
                    onSelect = onSelectProvider,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (showProviders) Spacer(Modifier.height(6.dp))
                ImPill(
                    text = stringResource(R.string.im_group_label, groupLabelText),
                    focused = focusZone == GuideZone.TOP && topIndex == TOP_GROUP,
                    onClick = { groupsOpen = true },
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(filtered, key = { index, c -> "$index|${c.id}" }) { index, channel ->
                        val programs = programsFor(channel)
                        val current = programs.firstOrNull { now >= it.startMs && now < it.endMs }
                            ?: programs.firstOrNull { it.startMs > now }
                        val loadingLabel = stringResource(R.string.im_live_loading)
                        val liveKindLabel = stringResource(R.string.im_detail_kind_live)
                        val sub = when {
                            current == null && ui.epg.isLoadingFor(channel) -> loadingLabel
                            current == null -> TvGuideState.EPG_EMPTY
                            now >= current.startMs && now < current.endMs -> current.title
                            else -> "$liveKindLabel · ${current.title}"
                        }
                        val focused = index == focusedIndex && focusZone == GuideZone.ROWS
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(66.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (focused) ImColors.Accent else ImColors.Menu)
                                .then(
                                    if (focused) Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(18.dp))
                                    else Modifier
                                )
                                .imTapLong(
                                    onClick = { onPlay(channel) },
                                    onLongClick = { onOpenChannelMenu(channel) },
                                )
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ImLogo(
                                logoUrl = channel.logo,
                                name = channel.name,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                                letterSize = 18,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = channel.name,
                                    color = ImColors.Text,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = sub,
                                    color = if (focused) ImColors.Text else ImColors.TextDim,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = ImColors.Text,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }
        }

        if (groupsOpen) {
            ImGroupsDialog(
                initialKind = ChannelKind.LIVE,
                channels = ui.source.channels,
                hiddenChannelIds = ui.source.hiddenChannelIds,
                providerGroups = ui.source.providerGroups,
                hiddenGroups = ui.source.hiddenGroups,
                selection = ui.settings.groupSelectionFor(ui.source.currentListId),
                categories = ui.resolvedCategories,
                favorites = ui.source.favorites,
                onSelectGroup = onSelectGroupKind,
                onOpenCategory = onOpenCategory,
                onCreateCategory = onCreateCategory,
                onOpenFavorites = { onOpenRoute(ImRoute.FAVORITES) },
                onToggleHidden = onToggleGroupHidden,
                onSetHiddenGroups = onSetHiddenGroups,
                onDismiss = { groupsOpen = false },
            )
        }
    }
}

@Composable
private fun GuideInfoPane(
    channel: Channel?,
    program: EpgProgram?,
    programs: List<EpgProgram>,
    epg: EpgState,
    now: Long,
    groupLabel: String,
    favorite: Boolean,
    canRemind: Boolean,
    hasReminder: Boolean,
    focusZone: GuideZone,
    topIndex: Int,
    onOpenMenu: () -> Unit,
    onOpenRoute: (ImRoute) -> Unit,
    onOpenGroups: () -> Unit,
    onOpenSearch: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleReminder: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(174.dp)
            .padding(5.dp),
    ) {
        Box(
            modifier = Modifier
                .width(ImDimens.PreviewWidth)
                .height(ImDimens.PreviewHeight)
                .clip(RoundedCornerShape(ImDimens.CardRadius))
                .background(ImColors.Menu),
            contentAlignment = Alignment.Center,
        ) {
            if (channel != null) {
                ImLogo(
                    logoUrl = channel.logo,
                    name = channel.name,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(36.dp),
                    contentScale = ContentScale.Fit,
                    letterSize = 42,
                )
            }
            Box(modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
                ImMenuButton(
                    focused = focusZone == GuideZone.TOP && topIndex == TOP_MENU,
                    onClick = onOpenMenu,
                    size = 40.dp,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(top = 2.dp, end = 4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = channel?.name ?: stringResource(R.string.guide_status_no_data_title),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                ImPill(
                    text = ImFormat.clockTime24(now),
                    height = 28.dp,
                    textSize = 11,
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = program?.title ?: TvGuideState.EPG_EMPTY,
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (program != null) {
                    Text(
                        text = TvGuideState.formatRange(program),
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.width(10.dp))
                    val left = ImFormat.minutesLeft(program.endMs, now)
                    if (now in program.startMs until program.endMs) {
                        Text(
                            text = stringResource(R.string.im_live_minutes_left, left),
                            color = ImColors.TextDim,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 11.sp,
                        )
                    }
                } else if (channel != null && epg.isLoadingFor(channel)) {
                    Text(
                        text = stringResource(R.string.im_live_loading),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                    )
                }
            }
            if (program != null) {
                Spacer(Modifier.height(4.dp))
                val fraction = if (program.endMs > program.startMs) {
                    ((now - program.startMs).toFloat() / (program.endMs - program.startMs).toFloat())
                        .coerceIn(0f, 1f)
                } else 0f
                ImProgressBar(
                    fraction = fraction,
                    modifier = Modifier.width(140.dp),
                    height = 6.dp,
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ImPill(
                    text = groupLabel,
                    focused = focusZone == GuideZone.TOP && topIndex == TOP_GROUP,
                    onClick = onOpenGroups,
                    height = 30.dp,
                )
                ImPill(
                    text = stringResource(R.string.im_menu_live),
                    focused = focusZone == GuideZone.TOP && topIndex == TOP_LIVE,
                    selected = true,
                    onClick = { onOpenRoute(ImRoute.LIVE) },
                    height = 30.dp,
                )
                ImPill(
                    text = stringResource(R.string.im_menu_movies),
                    focused = focusZone == GuideZone.TOP && topIndex == TOP_MOVIES,
                    onClick = { onOpenRoute(ImRoute.MOVIES) },
                    height = 30.dp,
                )
                ImPill(
                    text = stringResource(R.string.im_menu_series),
                    focused = focusZone == GuideZone.TOP && topIndex == TOP_SERIES,
                    onClick = { onOpenRoute(ImRoute.SERIES) },
                    height = 30.dp,
                )
                if (canRemind) {
                    ImPill(
                        text = stringResource(
                            if (hasReminder) R.string.im_live_reminder_set else R.string.im_live_reminder
                        ),
                        focused = focusZone == GuideZone.TOP && topIndex == TOP_REMINDER,
                        selected = hasReminder,
                        onClick = onToggleReminder,
                        height = 30.dp,
                    )
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(35.dp)
                        .clip(CircleShape)
                        .background(if (focusZone == GuideZone.TOP && topIndex == TOP_SEARCH) ImColors.Accent else ImColors.Menu)
                        .imTap(onOpenSearch),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = ImColors.Text,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(35.dp)
                        .clip(CircleShape)
                        .background(if (focusZone == GuideZone.TOP && topIndex == TOP_FAV) ImColors.Accent else ImColors.Menu)
                        .imTap(onToggleFavorite),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (favorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = null,
                        tint = if (favorite) ImColors.Pink else ImColors.Text,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            val desc = program?.description?.trim()?.takeIf { it.isNotEmpty() }
                ?: TvGuideState.epgSecondaryText(programs, now)
            if (!desc.isNullOrBlank()) {
                Text(
                    text = desc,
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun GuideTimelineHeader(
    now: Long,
    windowStart: Long,
    isTv: Boolean,
) {
    val date = ImFormat.guideDate(now)
    val nowOffset = with(LocalDensity.current) {
        (((now - windowStart).toFloat() / SLOT_MS) * ImDimens.GuideSlotWidth.toPx()).toDp()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.width(ImDimens.ChannelColumnWidth),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "‹",
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(end = 6.dp),
            )
            Text(
                text = date,
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clipToBounds(),
        ) {
            for (slot in 0 until WINDOW_SLOTS) {
                val label = if (slot == 0) {
                    TvGuideState.NOW_LABEL
                } else {
                    ImFormat.clockTime(windowStart + slot * SLOT_MS)
                        .removeSuffix(" a.m.").removeSuffix(" p.m.")
                }
                Text(
                    text = label,
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 14.sp,
                    fontWeight = if (slot == 0) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    modifier = Modifier
                        .offset(x = ImDimens.GuideSlotWidth * slot)
                        .width(ImDimens.GuideSlotWidth)
                        .padding(start = 8.dp),
                )
            }
            Box(
                modifier = Modifier
                    .offset(x = nowOffset)
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(ImColors.Accent),
            )
        }
    }
}

@Composable
private fun GuideTvRow(
    index: Int,
    channel: Channel,
    programs: List<EpgProgram>,
    epg: EpgState,
    now: Long,
    windowStart: Long,
    windowEnd: Long,
    rowFocused: Boolean,
    focusedProgIndex: Int,
    active: Boolean,
    favorite: Boolean,
    density: androidx.compose.ui.unit.Density,
    onClick: () -> Unit,
    onLongClick: () -> Unit = onClick,
) {
    val nowOffset = with(density) {
        (((now - windowStart).toFloat() / SLOT_MS) * ImDimens.GuideSlotWidth.toPx()).toDp()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(ImDimens.ChannelRowHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .width(ImDimens.ChannelColumnWidth)
                .height(ImDimens.ChannelRowHeight)
                .clip(RoundedCornerShape(ImDimens.CardRadius))
                .background(if (rowFocused) ImColors.Accent else ImColors.ChannelRow)
                .imTapLong(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = (index + 1).toString(),
                color = if (rowFocused) ImColors.Text else ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(28.dp),
            )
            ImLogo(
                logoUrl = channel.logo,
                name = channel.name,
                modifier = Modifier
                    .size(43.dp)
                    .clip(RoundedCornerShape(8.dp)),
                letterSize = 16,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = channel.name,
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (favorite) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = ImColors.Pink,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(14.dp),
                )
            }
            if (active) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = ImColors.Text,
                    modifier = Modifier
                        .padding(start = 2.dp)
                        .size(18.dp),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .height(ImDimens.ChannelRowHeight)
                .clipToBounds(),
        ) {
            if (programs.isEmpty()) {
                val loading = epg.isLoadingFor(channel)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(ImDimens.CardRadius))
                        .background(ImColors.Glass)
                        .imTapLong(onClick = onClick, onLongClick = onLongClick)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = if (loading) stringResource(R.string.im_live_loading)
                        else TvGuideState.epgCellText(channel),
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                programs.forEachIndexed { progIndex, program ->
                    val start = program.startMs.coerceAtLeast(windowStart)
                    val end = program.endMs.coerceAtMost(windowEnd)
                    val left = with(density) {
                        (((start - windowStart).toFloat() / SLOT_MS) * ImDimens.GuideSlotWidth.toPx()).toDp()
                    }
                    val right = with(density) {
                        (((end - windowStart).toFloat() / SLOT_MS) * ImDimens.GuideSlotWidth.toPx()).toDp()
                    }
                    val cellWidth = (right - left - 4.dp).coerceAtLeast(24.dp)
                    val isCurrent = now >= program.startMs && now < program.endMs
                    val cellFocused = rowFocused && focusedProgIndex == progIndex
                    Box(
                        modifier = Modifier
                            .offset(x = left)
                            .width(cellWidth)
                            .height(ImDimens.ChannelRowHeight)
                            .clip(RoundedCornerShape(ImDimens.CardRadius))
                            .background(if (cellFocused) ImColors.Accent.copy(alpha = 0.35f) else ImColors.Glass)
                            .then(
                                when {
                                    cellFocused -> Modifier.border(1.5.dp, ImColors.Accent, RoundedCornerShape(ImDimens.CardRadius))
                                    isCurrent -> Modifier.border(1.dp, ImColors.Accent.copy(alpha = 0.45f), RoundedCornerShape(ImDimens.CardRadius))
                                    else -> Modifier
                                }
                            )
                            .imTapLong(onClick = onClick, onLongClick = onLongClick)
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = program.title,
                            color = ImColors.Text,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .offset(x = nowOffset)
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(ImColors.Accent),
                )
            }
        }
    }
}
