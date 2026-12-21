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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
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
import com.jarvis.iptv.ui.JarvisUiState
import com.jarvis.iptv.ui.channels.ChannelFilters

private enum class BrowseZone { TOP, GRID }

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
    onOpenMenu: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onToggleGroupHidden: (ChannelKind, String) -> Unit,
    onSetHiddenGroups: (ChannelKind, List<String>) -> Unit,
    onOpenDetails: (Channel) -> Unit,
    onPlay: (Channel) -> Unit,
    onOpenRoute: (ImRoute) -> Unit,
    onOpenSeriesSeasons: (Channel) -> Unit = {},
    overlayOpen: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val base = remember(ui.source.channels, kind, ui.source.favorites) {
        ChannelFilters.forTab(ui.source.channels, kind, ui.source.favorites)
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
    val filtered = remember(base, selectedGroup, kind) {
        if (kind == null) base else ChannelFilters.filter(base, "", selectedGroup)
    }
    val allGroupNames = remember(base, providerOrder, kind) {
        if (kind == null) emptyList() else ChannelFilters.groupNames(base, providerOrder)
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

    val focusedItem = filtered.getOrNull(gridIndex)

    LaunchedEffect(selectedGroup, kind) {
        if (kind != null && activeGroup !in groups) onGroupSelected(ChannelFilters.ALL)
    }
    LaunchedEffect(filtered.size, selectedGroup, kind) {
        gridIndex = 0
        focusZone = BrowseZone.GRID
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
    val columns = remember(widthDp) { gridColumnsFor(widthDp) }
    val isTv = widthDp >= 720f

    LaunchedEffect(gridIndex, columns, filtered.size) {
        if (filtered.isEmpty()) return@LaunchedEffect
        val visible = gridState.layoutInfo.visibleItemsInfo
        val first = visible.firstOrNull()?.index ?: 0
        val last = visible.lastOrNull()?.index ?: 0
        if (gridIndex < first || gridIndex > last) {
            val row = gridIndex / columns
            gridState.animateScrollToItem(((row - 1).coerceAtLeast(0)) * columns)
        }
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
                if (key == KeyEvent.KEYCODE_MENU && action == KeyEvent.ACTION_DOWN) {
                    onOpenMenu(); return@onPreviewKeyEvent true
                }
                if (base.isEmpty()) {
                    val center = key == KeyEvent.KEYCODE_DPAD_CENTER ||
                        key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER
                    if (center) {
                        if (action == KeyEvent.ACTION_UP && native.repeatCount == 0 && kind != null) {
                            onOpenPlaylists()
                        }
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                val center = key == KeyEvent.KEYCODE_DPAD_CENTER ||
                    key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER
                if (center) {
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                        when (focusZone) {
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
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                if (key != KeyEvent.KEYCODE_DPAD_UP && key != KeyEvent.KEYCODE_DPAD_DOWN &&
                    key != KeyEvent.KEYCODE_DPAD_LEFT && key != KeyEvent.KEYCODE_DPAD_RIGHT
                ) return@onPreviewKeyEvent false
                if (action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent true
                when (focusZone) {
                    BrowseZone.TOP -> when (key) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> topIndex = stepTopIndex(topIndex, -1)
                        KeyEvent.KEYCODE_DPAD_RIGHT -> topIndex = stepTopIndex(topIndex, 1)
                        KeyEvent.KEYCODE_DPAD_DOWN -> focusZone = BrowseZone.GRID
                        KeyEvent.KEYCODE_DPAD_UP -> Unit
                    }
                    BrowseZone.GRID -> when (key) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (gridIndex < columns) {
                                focusZone = BrowseZone.TOP
                                topIndex = if (hasGroupPill) TOP_GROUP else TOP_SEARCH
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
                            } else if (kind == ChannelKind.SERIES && !overlayOpen) {
                                filtered.getOrNull(gridIndex)?.let { onOpenSeriesSeasons(it) }
                            }
                        }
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

            if (isTv && focusedItem != null) {
                BrowseInfoPanel(
                    item = focusedItem,
                    count = filtered.size,
                )
            }

            when {
                base.isEmpty() && ui.source.loading -> ImStatusView(
                    iconRes = null,
                    title = stringResource(R.string.guide_status_syncing_title),
                    subtitle = stringResource(R.string.guide_status_syncing_subtitle),
                    loading = true,
                    modifier = Modifier.weight(1f).wrapCenter(),
                )
                base.isEmpty() && ui.source.error != null -> ImStatusView(
                    iconRes = R.drawable.ic_live_tv,
                    title = stringResource(R.string.guide_status_signal_error_title),
                    subtitle = ui.source.error,
                    modifier = Modifier.weight(1f).wrapCenter(),
                )
                base.isEmpty() -> ImStatusView(
                    iconRes = if (kind == null) R.drawable.ic_star_menu else R.drawable.ic_movie,
                    title = stringResource(if (kind == null) R.string.im_menu_favorites else R.string.guide_status_no_data_title),
                    subtitle = if (kind == null) stringResource(R.string.im_browse_empty_favorites)
                    else stringResource(R.string.guide_status_no_data_source),
                    actionLabel = if (kind != null) stringResource(R.string.im_add_playlist_cta) else null,
                    onAction = if (kind != null) onOpenPlaylists else null,
                    actionFocused = focusZone == BrowseZone.TOP,
                    modifier = Modifier.weight(1f).wrapCenter(),
                )
                filtered.isEmpty() -> ImStatusView(
                    iconRes = if (kind == null) R.drawable.ic_star_menu else R.drawable.ic_movie,
                    title = stringResource(R.string.guide_status_no_match_title),
                    subtitle = stringResource(R.string.guide_status_no_match_subtitle),
                    modifier = Modifier.weight(1f).wrapCenter(),
                )
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = gridState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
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
                    itemsIndexed(filtered, key = { _, c -> c.id }) { index, channel ->
                        val focused = focusZone == BrowseZone.GRID && index == gridIndex
                        BrowsePosterCard(
                            channel = channel,
                            focused = focused,
                            onClick = {
                                rootFocus.requestFocus()
                                when {
                                    kind == null && channel.kind == ChannelKind.LIVE -> onPlay(channel)
                                    else -> onOpenDetails(channel)
                                }
                            },
                        )
                    }
                }
            }
        }

        if (groupsOpen && kind != null) {
            ImGroupsDialog(
                kind = kind,
                channels = ui.source.channels,
                providerGroups = ui.source.providerGroups,
                hiddenGroups = ui.source.hiddenGroups,
                activeGroup = selectedGroup,
                onSelectGroup = { group ->
                    groupsOpen = false
                    if (group != selectedGroup) onGroupSelected(group)
                },
                onToggleHidden = { group -> onToggleGroupHidden(kind, group) },
                onShowAll = { onSetHiddenGroups(kind, emptyList()) },
                onHideAll = {
                    onSetHiddenGroups(
                        kind,
                        allGroupNames.filter { it != ChannelFilters.ALL },
                    )
                },
                onDismiss = { groupsOpen = false },
            )
        }
    }
}

private fun gridColumnsFor(widthDp: Float): Int =
    (widthDp / 165f).toInt().coerceIn(2, 6)

private fun Modifier.wrapCenter(): Modifier = this.fillMaxWidth()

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
    onClick: () -> Unit,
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
            .imTap(onClick)
            .padding(0.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f),
        ) {
            ImLogo(
                logoUrl = channel.logo,
                name = channel.name,
                modifier = Modifier.fillMaxSize().padding(8.dp),
                contentScale = ContentScale.Fit,
                letterSize = 38,
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(64.dp)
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
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(
                    text = channel.name,
                    color = if (focused) ImColors.Text else ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 13.sp,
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
