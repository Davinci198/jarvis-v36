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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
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
import com.jarvis.iptv.data.model.SeriesEpisode
import com.jarvis.iptv.data.model.SeriesResume
import com.jarvis.iptv.data.model.seasonsForEpisodes
import com.jarvis.iptv.ui.JarvisUiState
import com.jarvis.iptv.ui.channels.ChannelFilters
import kotlinx.coroutines.delay

private enum class BrowseZone { TOP, PROVIDERS, GRID, PANE_SEASONS, PANE_EPISODES }

private const val TOP_MENU = 0
private const val TOP_TAB_LIVE = 1
private const val TOP_TAB_MOVIES = 2
private const val TOP_TAB_SERIES = 3
private const val TOP_GROUP = 4
private const val TOP_SEARCH = 5

@Composable
internal fun ImBrowseScreen(
    kind: ChannelKind?,
    ui: JarvisUiState,
    activeGroup: String,
    onGroupSelected: (String) -> Unit,
    onSelectGroupKind: (ChannelKind, String) -> Unit,
    onOpenCategory: (String) -> Unit,
    onCreateCategory: () -> Unit,
    onOpenMenu: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onToggleGroupHidden: (ChannelKind, String) -> Unit,
    onSetHiddenGroups: (ChannelKind, List<String>) -> Unit,
    onOpenChannelMenu: (Channel) -> Unit,
    onOpenDetails: (Channel) -> Unit,
    onPlay: (Channel) -> Unit,
    onOpenRoute: (ImRoute) -> Unit,
    onSelectProvider: (String) -> Unit,
    onOpenSeriesSeasons: (Channel) -> Unit = {},
    loadEpisodes: (suspend (Channel) -> Result<List<SeriesEpisode>>)? = null,
    overlayOpen: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val base = remember(
        ui.source.channels,
        kind,
        ui.source.favorites,
        ui.source.favoriteChannels,
        ui.source.hiddenChannelIds,
    ) {
        ChannelFilters.forTab(
            ui.source.channels,
            kind,
            ui.source.favorites,
            hidden = ui.source.hiddenChannelIds,
            favoriteChannels = ui.source.favoriteChannels,
        )
    }
    val hiddenSet = remember(ui.source.hiddenGroups, kind) {
        if (kind == null) emptySet()
        else ui.source.hiddenGroups.forKind(kind).map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }
    val providerOrder = if (kind != null) ui.source.providerGroups.forKind(kind) else emptyList()
    val groups = remember(base, providerOrder, hiddenSet, kind) {
        if (kind == null) listOf(ChannelFilters.ALL)
        else ChannelFilters.groups(base, providerOrder, hiddenSet)
    }
    val selectedGroup = remember(activeGroup, groups, kind) {
        if (kind == null || activeGroup !in groups) ChannelFilters.ALL else activeGroup
    }
    val filtered = remember(base, selectedGroup, kind, ui.source.hiddenChannelIds) {
        if (kind == null) base else ChannelFilters.filter(base, "", selectedGroup, hidden = ui.source.hiddenChannelIds)
    }
    val allHidden = remember(
        base,
        ui.source.channels,
        kind,
        ui.source.favorites,
        ui.source.favoriteChannels,
    ) {
        base.isEmpty() && ChannelFilters.forTab(
            ui.source.channels,
            kind,
            ui.source.favorites,
            favoriteChannels = ui.source.favoriteChannels,
        ).isNotEmpty()
    }

    val providers = ui.source.activeProviders
    val showProviders = providers.size >= 2
    var providerIndex by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(providers.map { it.id }, ui.source.currentListId) {
        val idx = providers.indexOfFirst { it.id == ui.source.currentListId }
        providerIndex = if (idx >= 0) idx else 0
    }
    val titleRes = when (kind) {
        null -> R.string.im_menu_favorites
        ChannelKind.VOD -> R.string.im_menu_movies
        ChannelKind.SERIES -> R.string.im_menu_series
        ChannelKind.LIVE -> R.string.im_menu_live
    }
    val hasGroupPill = kind != null
    val topItems = remember(kind) {
        buildList {
            add(TOP_MENU)
            add(TOP_TAB_LIVE)
            add(TOP_TAB_MOVIES)
            add(TOP_TAB_SERIES)
            if (kind != null) add(TOP_GROUP)
            add(TOP_SEARCH)
        }
    }
    fun stepTopIndex(current: Int, delta: Int): Int {
        val pos = topItems.indexOf(current).let { if (it >= 0) it else topItems.indexOf(TOP_SEARCH) }
        return topItems[(pos + delta + topItems.size) % topItems.size]
    }

    var focusZone by rememberSaveable { mutableStateOf(BrowseZone.GRID) }
    var topIndex by rememberSaveable { mutableIntStateOf(TOP_SEARCH) }
    var gridIndex by rememberSaveable { mutableIntStateOf(0) }
    var groupsOpen by rememberSaveable { mutableStateOf(false) }
    val rootFocus = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    val centerHold = remember { ImCenterHold() }

    val focusedItem = filtered.getOrNull(gridIndex)

    LaunchedEffect(selectedGroup, activeGroup, ui.source.hydrated, kind, groups) {
        if (kind != null && ui.source.hydrated && activeGroup !in groups) {
            onGroupSelected(ChannelFilters.ALL)
        }
    }
    LaunchedEffect(selectedGroup, kind) {
        gridIndex = 0
        focusZone = BrowseZone.GRID
    }
    LaunchedEffect(filtered.size) {
        if (filtered.isEmpty()) {
            gridIndex = 0
        } else if (gridIndex > filtered.lastIndex) {
            gridIndex = filtered.lastIndex
        }
    }
    LaunchedEffect(ui.source.currentListId) {
        gridIndex = 0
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
    LaunchedEffect(overlayOpen) {
        if (!overlayOpen) {
            withFrameNanos { }
            runCatching { rootFocus.requestFocus() }
        }
    }
    LaunchedEffect(topItems) {
        if (topIndex !in topItems) topIndex = TOP_SEARCH
    }

    val groupLabelText = when (selectedGroup) {
        ChannelFilters.ALL -> stringResource(R.string.im_group_all)
        ChannelFilters.UNCATEGORIZED -> stringResource(R.string.guide_uncategorized)
        else -> selectedGroup
    }

    val widthDp = LocalConfiguration.current.screenWidthDp.toFloat()
    val isTv = rememberIsTvLayout()
    val showSeriesPane = isTv && kind == ChannelKind.SERIES && loadEpisodes != null
    val columns = remember(widthDp, showSeriesPane) {
        gridColumnsFor(widthDp * if (showSeriesPane) 0.54f else 1f)
    }

    val paneSeries = if (showSeriesPane) focusedItem else null
    val paneResumeTarget = remember(paneSeries?.id, paneSeries?.seriesId, ui.source.history) {
        paneSeries?.let { SeriesResume.lastWatched(ui.source.history, it) }
    }
    val episodeCache = remember { mutableStateMapOf<String, List<SeriesEpisode>>() }
    var paneLoading by remember { mutableStateOf(false) }
    var paneError by remember { mutableStateOf<String?>(null) }
    var paneAttempt by remember { mutableIntStateOf(0) }
    var paneSeasonIndex by remember { mutableIntStateOf(0) }
    var paneEpisodeIndex by remember { mutableIntStateOf(0) }
    val paneLoadErrorFallback = stringResource(R.string.guide_series_error_load)
    LaunchedEffect(paneSeries?.id) {
        paneSeasonIndex = 0
        paneEpisodeIndex = 0
    }
    LaunchedEffect(paneSeries?.id, paneAttempt) {
        val series = paneSeries
        if (series == null) {
            paneLoading = false
            return@LaunchedEffect
        }
        paneError = null
        if (episodeCache.containsKey(series.id)) {
            paneLoading = false
            return@LaunchedEffect
        }
        paneLoading = true
        delay(220)
        val result = loadEpisodes?.invoke(series)
        if (result != null) {
            result.fold(
                onSuccess = { episodeCache[series.id] = it },
                onFailure = { paneError = it.message ?: paneLoadErrorFallback },
            )
        }
        paneLoading = false
    }
    val paneEpisodes = if (showSeriesPane && paneSeries != null) {
        episodeCache[paneSeries.id].orEmpty()
            .filterNot { ChannelVisibility.isHidden(it.channel, ui.source.hiddenChannelIds) }
    } else {
        emptyList()
    }
    val paneSeasons = remember(paneEpisodes) { seasonsForEpisodes(paneEpisodes) }
    val safePaneSeasonIndex = paneSeasonIndex.coerceIn(0, (paneSeasons.size - 1).coerceAtLeast(0))
    val paneSeason = paneSeasons.getOrNull(safePaneSeasonIndex)
    val paneSeasonEpisodes = paneSeason?.episodes.orEmpty()
    val safePaneEpisodeIndex = paneEpisodeIndex.coerceIn(0, (paneSeasonEpisodes.size - 1).coerceAtLeast(0))

    fun paneEpisodeIndexForSeason(index: Int): Int {
        val season = paneSeasons.getOrNull(index) ?: return 0
        val target = paneResumeTarget ?: return 0
        if (season.seasonNumber != target.seasonNumber) return 0
        return season.episodes.indexOfFirst { it.episodeNumber == target.episodeNumber }
            .takeIf { it >= 0 } ?: 0
    }
    LaunchedEffect(paneSeries?.id, paneSeasons, paneResumeTarget) {
        if (paneSeries != null && paneSeasons.isNotEmpty()) {
            val selection = SeriesResume.selection(paneSeasons, paneResumeTarget)
            paneSeasonIndex = selection.seasonIndex
            paneEpisodeIndex = selection.episodeIndex
        }
    }

    LaunchedEffect(gridIndex, columns, filtered.size) {
        if (filtered.isEmpty()) return@LaunchedEffect
        val info = gridState.layoutInfo
        val focusedInfo = info.visibleItemsInfo.firstOrNull { it.index == gridIndex }
        val fullyVisible = focusedInfo != null &&
            focusedInfo.offset.y >= info.viewportStartOffset &&
            focusedInfo.offset.y + focusedInfo.size.height <= info.viewportEndOffset
        val target = browseGridScrollTarget(
            gridIndex = gridIndex,
            columns = columns,
            focusedFullyVisible = fullyVisible,
        )
        if (target != null) gridState.animateScrollToItem(target)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ImColors.Bg)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (overlayOpen) return@onPreviewKeyEvent false
                val native = event.nativeKeyEvent
                val action = native.action
                val key = native.keyCode
                val isCenterKeyDown = key == KeyEvent.KEYCODE_DPAD_CENTER ||
                    key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER
                if (!isCenterKeyDown && action == KeyEvent.ACTION_DOWN) centerHold.reset()
                if (key == KeyEvent.KEYCODE_BACK) {
                    when (focusZone) {
                        BrowseZone.PANE_EPISODES -> {
                            if (action == KeyEvent.ACTION_UP) focusZone = BrowseZone.PANE_SEASONS
                            return@onPreviewKeyEvent true
                        }
                        BrowseZone.PANE_SEASONS -> {
                            if (action == KeyEvent.ACTION_UP) focusZone = BrowseZone.GRID
                            return@onPreviewKeyEvent true
                        }
                        else -> Unit
                    }
                }
                if (key == KeyEvent.KEYCODE_MENU && action == KeyEvent.ACTION_DOWN) {
                    onOpenMenu(); return@onPreviewKeyEvent true
                }
                if (base.isEmpty()) {
                    val center = key == KeyEvent.KEYCODE_DPAD_CENTER ||
                        key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER
                    if (center) {
                        if (action == KeyEvent.ACTION_UP && native.repeatCount == 0 &&
                            !ui.source.loading && ui.source.error == null
                        ) {
                            if (allHidden) onOpenRoute(ImRoute.HIDDEN) else if (kind != null) onOpenPlaylists()
                        }
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                val center = key == KeyEvent.KEYCODE_DPAD_CENTER ||
                    key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER
                if (center) {
                    if (focusZone == BrowseZone.GRID && filtered.isNotEmpty()) {
                        val heldChannel = filtered.getOrNull(gridIndex.coerceIn(0, filtered.lastIndex))
                        if (heldChannel != null) {
                            if (action == KeyEvent.ACTION_DOWN) {
                                val hold = centerHold.onDown(native.eventTime, native.repeatCount)
                                if (hold == ImHoldEvent.LONG_PRESS) {
                                    centerHold.reset()
                                    onOpenChannelMenu(heldChannel)
                                }
                                return@onPreviewKeyEvent true
                            }
                            if (action == KeyEvent.ACTION_UP) {
                                when (centerHold.onUp(native.eventTime)) {
                                    ImHoldEvent.TAP -> when {
                                        kind == null && heldChannel.kind == ChannelKind.LIVE -> onPlay(heldChannel)
                                        else -> onOpenDetails(heldChannel)
                                    }

                                    ImHoldEvent.LONG_PRESS -> onOpenChannelMenu(heldChannel)
                                    else -> Unit
                                }
                                return@onPreviewKeyEvent true
                            }
                            return@onPreviewKeyEvent true
                        }
                    }
                    if (focusZone != BrowseZone.GRID) centerHold.reset()
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                        when (focusZone) {
                            BrowseZone.PROVIDERS -> {
                                if (!ui.source.loading) {
                                    providers.getOrNull(providerIndex)?.let { p ->
                                        if (p.id != ui.source.currentListId) onSelectProvider(p.id)
                                    }
                                }
                            }
                            BrowseZone.TOP -> when (topIndex) {
                                TOP_MENU -> onOpenMenu()
                                TOP_TAB_LIVE -> onOpenRoute(ImRoute.LIVE)
                                TOP_TAB_MOVIES -> onOpenRoute(ImRoute.MOVIES)
                                TOP_TAB_SERIES -> onOpenRoute(ImRoute.SERIES)
                                TOP_GROUP -> groupsOpen = true
                                else -> onOpenSearch()
                            }
                            BrowseZone.GRID -> {
                                val channel = filtered.getOrNull(gridIndex.coerceIn(0, (filtered.size - 1).coerceAtLeast(0)))
                                if (channel != null) {
                                    when {
                                        kind == null && channel.kind == ChannelKind.LIVE -> onPlay(channel)
                                        kind == null && channel.kind == ChannelKind.VOD -> onOpenDetails(channel)
                                        kind == null && channel.kind == ChannelKind.SERIES -> onOpenDetails(channel)
                                        else -> onOpenDetails(channel)
                                    }
                                }
                            }
                            BrowseZone.PANE_SEASONS -> {
                                when {
                                    paneSeasonEpisodes.isNotEmpty() -> {
                                        focusZone = BrowseZone.PANE_EPISODES
                                        paneEpisodeIndex = paneEpisodeIndexForSeason(safePaneSeasonIndex)
                                    }
                                    paneError != null -> paneAttempt += 1
                                }
                            }
                            BrowseZone.PANE_EPISODES -> {
                                when {
                                    paneError != null && paneSeasonEpisodes.isEmpty() -> paneAttempt += 1
                                    else -> paneSeasonEpisodes.getOrNull(safePaneEpisodeIndex)?.let { onPlay(it.channel) }
                                }
                            }
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                if (key != KeyEvent.KEYCODE_DPAD_UP && key != KeyEvent.KEYCODE_DPAD_DOWN &&
                    key != KeyEvent.KEYCODE_DPAD_LEFT && key != KeyEvent.KEYCODE_DPAD_RIGHT
                ) return@onPreviewKeyEvent false
                if (action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent true
                centerHold.reset()
                when (focusZone) {
                    BrowseZone.TOP -> when (key) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> topIndex = stepTopIndex(topIndex, -1)
                        KeyEvent.KEYCODE_DPAD_RIGHT -> topIndex = stepTopIndex(topIndex, 1)
                        KeyEvent.KEYCODE_DPAD_DOWN -> if (showProviders) {
                            focusZone = BrowseZone.PROVIDERS
                            providerIndex = providers.indexOfFirst { it.id == ui.source.currentListId }.coerceAtLeast(0)
                        } else {
                            focusZone = BrowseZone.GRID
                        }
                        KeyEvent.KEYCODE_DPAD_UP -> Unit
                    }
                    BrowseZone.PROVIDERS -> when (key) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (providers.isNotEmpty()) providerIndex = (providerIndex - 1).coerceIn(0, providers.lastIndex)
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (providers.isNotEmpty()) providerIndex = (providerIndex + 1).coerceIn(0, providers.lastIndex)
                        }
                        KeyEvent.KEYCODE_DPAD_UP -> focusZone = BrowseZone.TOP
                        KeyEvent.KEYCODE_DPAD_DOWN -> focusZone = BrowseZone.GRID
                    }
                    BrowseZone.GRID -> when (key) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (gridIndex < columns) {
                                if (showProviders) {
                                    focusZone = BrowseZone.PROVIDERS
                                    providerIndex = providers.indexOfFirst { it.id == ui.source.currentListId }.coerceAtLeast(0)
                                } else {
                                    focusZone = BrowseZone.TOP
                                    topIndex = if (hasGroupPill) TOP_GROUP else TOP_SEARCH
                                }
                            } else {
                                gridIndex = (gridIndex - columns).coerceAtLeast(0)
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            val next = gridIndex + columns
                            if (next <= filtered.lastIndex) gridIndex = next
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (gridIndex % columns != 0) gridIndex -= 1
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            val next = gridIndex + 1
                            if (gridIndex % columns != columns - 1 && next <= filtered.lastIndex) {
                                gridIndex = next
                            } else if (showSeriesPane) {
                                focusZone = BrowseZone.PANE_SEASONS
                            } else if (kind == ChannelKind.SERIES && !overlayOpen) {
                                filtered.getOrNull(gridIndex)?.let { onOpenSeriesSeasons(it) }
                            }
                        }
                    }
                    BrowseZone.PANE_SEASONS -> when (key) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (safePaneSeasonIndex > 0) {
                                paneSeasonIndex = safePaneSeasonIndex - 1
                                paneEpisodeIndex = paneEpisodeIndexForSeason(paneSeasonIndex)
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (safePaneSeasonIndex < paneSeasons.lastIndex) {
                                paneSeasonIndex = safePaneSeasonIndex + 1
                                paneEpisodeIndex = paneEpisodeIndexForSeason(paneSeasonIndex)
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (paneSeasonEpisodes.isNotEmpty()) {
                                focusZone = BrowseZone.PANE_EPISODES
                                paneEpisodeIndex = paneEpisodeIndexForSeason(safePaneSeasonIndex)
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> focusZone = BrowseZone.GRID
                    }
                    BrowseZone.PANE_EPISODES -> when (key) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (safePaneEpisodeIndex > 0) paneEpisodeIndex = safePaneEpisodeIndex - 1
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (safePaneEpisodeIndex < paneSeasonEpisodes.lastIndex) paneEpisodeIndex = safePaneEpisodeIndex + 1
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> focusZone = BrowseZone.PANE_SEASONS
                        KeyEvent.KEYCODE_DPAD_RIGHT -> Unit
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
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ImMenuButton(
                    focused = focusZone == BrowseZone.TOP && topIndex == TOP_MENU,
                    onClick = onOpenMenu,
                    size = 42.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(titleRes),
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.im_browse_count, filtered.size),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                    )
                }
                if (isTv) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ImPill(
                            text = stringResource(R.string.im_menu_live),
                            focused = focusZone == BrowseZone.TOP && topIndex == TOP_TAB_LIVE,
                            selected = kind == ChannelKind.LIVE,
                            onClick = { onOpenRoute(ImRoute.LIVE) },
                            height = 34.dp,
                        )
                        ImPill(
                            text = stringResource(R.string.im_menu_movies),
                            focused = focusZone == BrowseZone.TOP && topIndex == TOP_TAB_MOVIES,
                            selected = kind == ChannelKind.VOD,
                            onClick = { onOpenRoute(ImRoute.MOVIES) },
                            height = 34.dp,
                        )
                        ImPill(
                            text = stringResource(R.string.im_menu_series),
                            focused = focusZone == BrowseZone.TOP && topIndex == TOP_TAB_SERIES,
                            selected = kind == ChannelKind.SERIES,
                            onClick = { onOpenRoute(ImRoute.SERIES) },
                            height = 34.dp,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (hasGroupPill) {
                    ImPill(
                        text = stringResource(R.string.im_group_label, groupLabelText),
                        focused = focusZone == BrowseZone.TOP && topIndex == TOP_GROUP,
                        onClick = { groupsOpen = true },
                        height = 34.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                ImSearchButton(
                    focused = focusZone == BrowseZone.TOP && topIndex == TOP_SEARCH,
                    onClick = onOpenSearch,
                    size = 42.dp,
                )
            }

            if (!isTv) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ImPill(
                        text = stringResource(R.string.im_menu_live),
                        selected = kind == ChannelKind.LIVE,
                        onClick = { onOpenRoute(ImRoute.LIVE) },
                        height = 32.dp,
                        textSize = 11,
                        modifier = Modifier.weight(1f),
                    )
                    ImPill(
                        text = stringResource(R.string.im_menu_movies),
                        selected = kind == ChannelKind.VOD,
                        onClick = { onOpenRoute(ImRoute.MOVIES) },
                        height = 32.dp,
                        textSize = 11,
                        modifier = Modifier.weight(1f),
                    )
                    ImPill(
                        text = stringResource(R.string.im_menu_series),
                        selected = kind == ChannelKind.SERIES,
                        onClick = { onOpenRoute(ImRoute.SERIES) },
                        height = 32.dp,
                        textSize = 11,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (showProviders) ImProviderSelector(
                providers = providers,
                selectedId = ui.source.currentListId,
                focusedId = providers.getOrNull(providerIndex)?.id.takeIf { focusZone == BrowseZone.PROVIDERS },
                loading = ui.source.loading,
                onSelect = onSelectProvider,
                modifier = Modifier.fillMaxWidth(),
            )

            val contentModifier = Modifier.fillMaxWidth().weight(1f)
            if (showSeriesPane) {
                Row(modifier = contentModifier) {
                    BrowseContentArea(
                        ui = ui,
                        kind = kind,
                        compact = kind == null,
                        baseEmpty = base.isEmpty(),
                        allHidden = allHidden,
                        filtered = filtered,
                        columns = columns,
                        isTv = isTv,
                        gridState = gridState,
                        gridFocused = focusZone == BrowseZone.GRID,
                        topFocused = focusZone == BrowseZone.TOP,
                        gridIndex = gridIndex,
                        onOpenPlaylists = onOpenPlaylists,
                        onOpenHidden = { onOpenRoute(ImRoute.HIDDEN) },
                        onGridClick = { channel ->
                            rootFocus.requestFocus()
                            when {
                                kind == null && channel.kind == ChannelKind.LIVE -> onPlay(channel)
                                else -> onOpenDetails(channel)
                            }
                        },
                        onGridLongClick = { channel -> onOpenChannelMenu(channel) },
                        modifier = Modifier.weight(0.54f).fillMaxHeight(),
                    )
                    ImSeriesSidePane(
                        series = focusedItem,
                        seasons = paneSeasons,
                        episodes = paneSeasonEpisodes,
                        seasonIndex = safePaneSeasonIndex,
                        episodeIndex = safePaneEpisodeIndex,
                        loading = paneLoading,
                        error = paneError,
                        seasonsFocused = focusZone == BrowseZone.PANE_SEASONS,
                        episodesFocused = focusZone == BrowseZone.PANE_EPISODES,
                        onRetry = { paneAttempt += 1 },
                        onSeasonTap = { index ->
                            paneSeasonIndex = index
                            paneEpisodeIndex = paneEpisodeIndexForSeason(index)
                            focusZone = BrowseZone.PANE_SEASONS
                        },
                        onEpisodeTap = { index ->
                            paneEpisodeIndex = index
                            paneSeasonEpisodes.getOrNull(index)?.let { onPlay(it.channel) }
                        },
                        modifier = Modifier
                            .weight(0.46f)
                            .fillMaxHeight()
                            .padding(start = 8.dp, end = 12.dp, bottom = 10.dp),
                    )
                }
            } else {
                if (isTv && focusedItem != null) {
                    BrowseInfoPanel(
                        item = focusedItem,
                        count = filtered.size,
                    )
                }
                BrowseContentArea(
                    ui = ui,
                    kind = kind,
                    compact = kind == null,
                    baseEmpty = base.isEmpty(),
                    allHidden = allHidden,
                    filtered = filtered,
                    columns = columns,
                    isTv = isTv,
                    gridState = gridState,
                    gridFocused = focusZone == BrowseZone.GRID,
                    topFocused = focusZone == BrowseZone.TOP,
                    gridIndex = gridIndex,
                    onOpenPlaylists = onOpenPlaylists,
                    onOpenHidden = { onOpenRoute(ImRoute.HIDDEN) },
                    onGridClick = { channel ->
                        rootFocus.requestFocus()
                        when {
                            kind == null && channel.kind == ChannelKind.LIVE -> onPlay(channel)
                            else -> onOpenDetails(channel)
                        }
                    },
                    onGridLongClick = { channel -> onOpenChannelMenu(channel) },
                    modifier = contentModifier,
                )
            }
        }

        if (groupsOpen && kind != null) {
            ImGroupsDialog(
                initialKind = kind,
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

private fun gridColumnsFor(widthDp: Float): Int =
    (widthDp / 165f).toInt().coerceIn(2, 6)

/** First item of the focused row whenever the focused card is not fully visible. */
internal fun browseGridScrollTarget(
    gridIndex: Int,
    columns: Int,
    focusedFullyVisible: Boolean,
): Int? {
    if (columns <= 0 || gridIndex < 0 || focusedFullyVisible) return null
    return (gridIndex / columns) * columns
}

@Composable
private fun BrowseContentArea(
    ui: JarvisUiState,
    kind: ChannelKind?,
    compact: Boolean,
    baseEmpty: Boolean,
    allHidden: Boolean,
    filtered: List<Channel>,
    columns: Int,
    isTv: Boolean,
    gridState: LazyGridState,
    gridFocused: Boolean,
    topFocused: Boolean,
    gridIndex: Int,
    onOpenPlaylists: () -> Unit,
    onOpenHidden: () -> Unit,
    onGridClick: (Channel) -> Unit,
    onGridLongClick: (Channel) -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        allHidden && !ui.source.loading && ui.source.error == null -> ImStatusView(
            iconRes = R.drawable.ic_star_outline_im,
            title = stringResource(R.string.im_hidden_all_title),
            subtitle = stringResource(R.string.im_hidden_all_subtitle),
            actionLabel = stringResource(R.string.im_menu_hidden_channels),
            onAction = onOpenHidden,
            actionFocused = topFocused,
            modifier = modifier.fillMaxSize(),
        )
        baseEmpty && ui.source.loading -> ImStatusView(
            iconRes = null,
            title = stringResource(R.string.guide_status_syncing_title),
            subtitle = stringResource(R.string.guide_status_syncing_subtitle),
            loading = true,
            modifier = modifier.fillMaxSize(),
        )
        baseEmpty && ui.source.error != null -> ImStatusView(
            iconRes = R.drawable.ic_live_tv,
            title = stringResource(R.string.guide_status_signal_error_title),
            subtitle = ui.source.error,
            modifier = modifier.fillMaxSize(),
        )
        baseEmpty -> ImStatusView(
            iconRes = if (kind == null) R.drawable.ic_star_menu else R.drawable.ic_movie,
            title = stringResource(if (kind == null) R.string.im_menu_favorites else R.string.guide_status_no_data_title),
            subtitle = if (kind == null) stringResource(R.string.im_browse_empty_favorites)
            else stringResource(R.string.guide_status_no_data_source),
            actionLabel = if (kind != null) stringResource(R.string.im_add_playlist_cta) else null,
            onAction = if (kind != null) onOpenPlaylists else null,
            actionFocused = topFocused,
            modifier = modifier.fillMaxSize(),
        )
        filtered.isEmpty() -> ImStatusView(
            iconRes = if (kind == null) R.drawable.ic_star_menu else R.drawable.ic_movie,
            title = stringResource(R.string.guide_status_no_match_title),
            subtitle = stringResource(R.string.guide_status_no_match_subtitle),
            modifier = modifier.fillMaxSize(),
        )
        else -> LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            modifier = modifier.fillMaxSize(),
            contentPadding = if (isTv) {
                androidx.compose.foundation.layout.PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = 6.dp,
                    bottom = 22.dp,
                )
            } else {
                androidx.compose.foundation.layout.PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = 6.dp,
                    bottom = 22.dp,
                )
            },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            itemsIndexed(filtered, key = { index, c -> "$index|${c.id}" }) { index, channel ->
                val focused = gridFocused && index == gridIndex
                BrowsePosterCard(
                    channel = channel,
                    focused = focused,
                    compact = compact,
                    onClick = { onGridClick(channel) },
                    onLongClick = { onGridLongClick(channel) },
                )
            }
        }
    }
}

@Composable
private fun BrowseInfoPanel(item: Channel, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(150.dp)
                .height(96.dp)
                .clip(RoundedCornerShape(ImDimens.CardRadius))
                .background(ImColors.Menu),
            contentAlignment = Alignment.Center,
        ) {
            ImLogo(
                logoUrl = item.logo,
                name = item.name,
                modifier = Modifier.fillMaxSize().padding(10.dp),
                contentScale = ContentScale.Fit,
                letterSize = 30,
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ImChip(text = item.group?.takeIf { it.isNotBlank() } ?: stringResource(R.string.guide_uncategorized))
                ImChip(text = stringResource(ImFormat.kindLabelRes(item.kind)))
                ImChip(text = stringResource(R.string.im_browse_count, count))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = when (item.kind) {
                    ChannelKind.VOD -> stringResource(R.string.im_browse_hint_movie)
                    ChannelKind.SERIES -> stringResource(R.string.im_browse_hint_series)
                    ChannelKind.LIVE -> stringResource(R.string.im_browse_hint_live)
                },
                color = ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun BrowsePosterCard(
    channel: Channel,
    focused: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ImDimens.CardRadius))
            .background(if (focused) ImColors.Menu else ImColors.Menu.copy(alpha = 0.75f))
            .border(
                width = if (focused) 3.dp else 1.dp,
                color = if (focused) ImColors.Text else ImColors.Outline.copy(alpha = 0.4f),
                shape = RoundedCornerShape(ImDimens.CardRadius),
            )
            .imTapLong(onClick = onClick, onLongClick = onLongClick)
            .padding(0.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (compact) 16f / 9f else 2f / 3f),
        ) {
            ImLogo(
                logoUrl = channel.logo,
                name = channel.name,
                modifier = Modifier.fillMaxSize().padding(if (compact) 10.dp else 8.dp),
                contentScale = ContentScale.Fit,
                letterSize = if (compact) 26 else 38,
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(if (compact) 50.dp else 64.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.86f))
                        )
                    ),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = if (compact) 6.dp else 8.dp),
            ) {
                Text(
                    text = channel.name,
                    color = if (focused) ImColors.Text else ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = if (compact) 12.sp else 13.sp,
                    fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val group = channel.group?.trim().orEmpty()
                if (focused && group.isNotEmpty()) {
                    Text(
                        text = group,
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
