package com.jarvis.iptv.ui.im

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowLeft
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.ui.channels.ChannelFilters

private fun imDialogKey(
    event: android.view.KeyEvent,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onCenter: () -> Unit,
    onBack: () -> Unit,
): Boolean {
    val key = event.keyCode
    val action = event.action
    return when (key) {
        KeyEvent.KEYCODE_DPAD_UP -> {
            if (action == KeyEvent.ACTION_DOWN) onUp(); true
        }
        KeyEvent.KEYCODE_DPAD_DOWN -> {
            if (action == KeyEvent.ACTION_DOWN) onDown(); true
        }
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
            if (action == KeyEvent.ACTION_UP && event.repeatCount == 0) onCenter(); true
        }
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
            if (action == KeyEvent.ACTION_UP) onBack(); true
        }
        else -> false
    }
}

@Composable
internal fun ImSideMenu(
    currentRoute: ImRoute,
    playlistName: String,
    onSelectRoute: (ImRoute) -> Unit,
    onUpdatePlaylist: () -> Unit,
    onDismiss: () -> Unit,
) {
    val rootFocus = remember { FocusRequester() }
    val entries = listOf(
        Triple(ImRoute.HOME, R.drawable.ic_live_tv, stringResource(R.string.im_menu_home)),
        Triple(ImRoute.LIVE, R.drawable.ic_live_tv, stringResource(R.string.im_menu_live)),
        Triple(ImRoute.GUIDE, R.drawable.ic_clock, stringResource(R.string.im_menu_guide)),
        Triple(ImRoute.MOVIES, R.drawable.ic_movie, stringResource(R.string.im_menu_movies)),
        Triple(ImRoute.SERIES, R.drawable.ic_series, stringResource(R.string.im_menu_series)),
        Triple(ImRoute.FAVORITES, R.drawable.ic_star_menu, stringResource(R.string.im_menu_favorites)),
        Triple(ImRoute.HISTORY, R.drawable.ic_history, stringResource(R.string.im_menu_history)),
        Triple(ImRoute.HIDDEN, R.drawable.ic_star_outline_im, stringResource(R.string.im_menu_hidden_channels)),
        Triple(ImRoute.SEARCH, R.drawable.ic_search_menu, stringResource(R.string.im_menu_search)),
    )
    val actionItems = listOf(
        Triple(-1, R.drawable.ic_download, stringResource(R.string.im_menu_update_playlist)),
        Triple(-2, R.drawable.ic_playlist, stringResource(R.string.im_menu_playlists)),
        Triple(-3, R.drawable.ic_settings_menu, stringResource(R.string.im_menu_settings)),
    )
    val initialFocusIndex = when (currentRoute) {
        ImRoute.PLAYLISTS -> entries.size + 1
        ImRoute.SETTINGS -> entries.size + 2
        else -> entries.indexOfFirst { it.first == currentRoute }.takeIf { it >= 0 } ?: 0
    }
    var focusIndex by rememberSaveable { mutableIntStateOf(initialFocusIndex) }
    val total = entries.size + actionItems.size
    val compact = LocalConfiguration.current.screenHeightDp < 640
    val rowHeight = if (compact) 42.dp else 54.dp
    val rowSpacing = if (compact) 2.dp else 2.5.dp
    val menuScroll = rememberScrollState()
    val density = LocalDensity.current

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }
    LaunchedEffect(focusIndex) {
        val stepPx = with(density) { (rowHeight + rowSpacing * 2).toPx() }
        val target = (focusIndex * stepPx).toInt()
        menuScroll.animateScrollTo(target.coerceIn(0, menuScroll.maxValue))
    }

    fun activate(index: Int) {
        when {
            index < entries.size -> onSelectRoute(entries[index].first)
            else -> when (actionItems[index - entries.size].first) {
                -1 -> onUpdatePlaylist()
                -2 -> onSelectRoute(ImRoute.PLAYLISTS)
                -3 -> onSelectRoute(ImRoute.SETTINGS)
            }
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
                    imDialogKey(
                        event = event.nativeKeyEvent,
                        onUp = { focusIndex = if (focusIndex > 0) focusIndex - 1 else total - 1 },
                        onDown = { focusIndex = if (focusIndex < total - 1) focusIndex + 1 else 0 },
                        onCenter = { activate(focusIndex) },
                        onBack = onDismiss,
                    )
                },
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(ImDimens.SidebarWidth)
                        .background(ImColors.Panel)
                        .windowInsetsPadding(WindowInsets.systemBars)
                        .padding(horizontal = 10.dp, vertical = if (compact) 8.dp else 14.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = if (compact) 2.dp else 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (compact) 36.dp else 44.dp)
                                .clip(CircleShape)
                                .background(ImColors.Accent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_live_tv),
                                contentDescription = null,
                                tint = ImColors.Text,
                                modifier = Modifier.size(if (compact) 20.dp else 24.dp),
                            )
                        }
                        Spacer(Modifier.width(if (compact) 10.dp else 12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.im_app_name),
                                color = ImColors.Text,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = if (compact) 17.sp else 20.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                            if (compact) {
                                Text(
                                    text = playlistName,
                                    color = ImColors.TextDim,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.im_menu_active_playlist),
                                    color = ImColors.TextDim,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 11.sp,
                                )
                                Text(
                                    text = playlistName,
                                    color = ImColors.Text,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(if (compact) 4.dp else 10.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(menuScroll),
                    ) {
                        entries.forEachIndexed { index, entry ->
                            ImMenuRow(
                                iconRes = entry.second,
                                title = entry.third,
                                focused = focusIndex == index,
                                selected = currentRoute == entry.first,
                                onClick = { activate(index) },
                                height = rowHeight,
                                modifier = Modifier.padding(vertical = rowSpacing),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = if (compact) 3.dp else 8.dp)
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(ImColors.Outline),
                        )
                        actionItems.forEachIndexed { offset, entry ->
                            val index = entries.size + offset
                            ImMenuRow(
                                iconRes = entry.second,
                                title = entry.third,
                                focused = focusIndex == index,
                                selected = when (entry.first) {
                                    -2 -> currentRoute == ImRoute.PLAYLISTS
                                    -3 -> currentRoute == ImRoute.SETTINGS
                                    else -> false
                                },
                                onClick = { activate(index) },
                                height = rowHeight,
                                modifier = Modifier.padding(vertical = rowSpacing),
                            )
                        }
                    }
                    if (!compact) {
                        ImDpadHint(
                            text = stringResource(R.string.im_menu_controls_hint),
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                        Text(
                            text = "v57",
                            color = ImColors.TextMuted,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
                        )
                    }
                }
                Spacer(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(1f)
                        .imTap(onDismiss),
                )
            }
        }
    }
}

@Composable
@Suppress("unused")
private fun ImGroupsDialogLegacy(
    kind: ChannelKind,
    channels: List<Channel>,
    providerGroups: ProviderGroups,
    hiddenGroups: ProviderGroups,
    activeGroup: String,
    onSelectGroup: (String) -> Unit,
    onToggleHidden: (String) -> Unit,
    onShowAll: () -> Unit,
    onHideAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val base = remember(channels, kind) { ChannelFilters.forTab(channels, kind, emptySet()) }
    val providerOrder = providerGroups.forKind(kind)
    val allGroups = remember(base, providerOrder) { ChannelFilters.groupNames(base, providerOrder) }
    val counts = remember(base) { ChannelFilters.groupCounts(base) }
    val hiddenSet = remember(hiddenGroups, kind) {
        hiddenGroups.forKind(kind).map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }
    val visibleGroups = remember(allGroups, hiddenSet) { allGroups.filterNot { it in hiddenSet } }

    var manage by rememberSaveable { mutableStateOf(false) }
    val initialFocus = remember(visibleGroups, activeGroup) {
        if (activeGroup == ChannelFilters.ALL || activeGroup !in visibleGroups) {
            0
        } else {
            visibleGroups.indexOf(activeGroup) + 1
        }
    }
    var focusIndex by rememberSaveable { mutableIntStateOf(initialFocus) }
    val listState = rememberLazyListState()
    val rootFocus = remember { FocusRequester() }

    // In select mode: [All] + visibleGroups + [Manage]
    // In manage mode: allGroups + [Done, Hide all, Show all]
    val total = if (manage) allGroups.size + 3 else visibleGroups.size + 2

    LaunchedEffect(manage) {
        focusIndex = if (manage) 0 else initialFocus
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }
    LaunchedEffect(focusIndex, total) {
        if (total <= 0) return@LaunchedEffect
        val visible = listState.layoutInfo.visibleItemsInfo
        val first = visible.firstOrNull()?.index ?: 0
        val last = visible.lastOrNull()?.index ?: 0
        if (focusIndex < first || focusIndex > last) {
            listState.animateScrollToItem((focusIndex - 2).coerceAtLeast(0))
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }

    val allLabel = stringResource(R.string.im_group_all)
    val uncategorizedLabel = stringResource(R.string.guide_uncategorized)

    fun groupLabel(group: String): String =
        if (group == ChannelFilters.ALL) allLabel
        else if (group == ChannelFilters.UNCATEGORIZED) uncategorizedLabel
        else group

    fun activate(index: Int) {
        if (manage) {
            when {
                index < allGroups.size -> onToggleHidden(allGroups[index])
                index == allGroups.size -> manage = false
                index == allGroups.size + 1 -> onHideAll()
                else -> onShowAll()
            }
        } else {
            when {
                index == 0 -> {
                    onSelectGroup(ChannelFilters.ALL)
                    onDismiss()
                }
                index <= visibleGroups.size -> {
                    onSelectGroup(visibleGroups[index - 1])
                    onDismiss()
                }
                else -> manage = true
            }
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
                .imTap(onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth(0.9f)
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                    .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.im_groups_title),
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (manage) stringResource(R.string.im_groups_done)
                        else stringResource(R.string.im_groups_manage),
                        color = ImColors.Accent,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(ImColors.Card)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (manage) stringResource(R.string.im_groups_manage_hint)
                    else stringResource(R.string.im_groups_select_hint),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .height(420.dp)
                        .fillMaxWidth()
                        .focusRequester(rootFocus)
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            imDialogKey(
                                event = event.nativeKeyEvent,
                                onUp = { if (focusIndex > 0) focusIndex -= 1 },
                                onDown = { if (focusIndex < total - 1) focusIndex += 1 },
                                onCenter = { activate(focusIndex) },
                                onBack = {
                                    if (manage) manage = false else onDismiss()
                                },
                            )
                        },
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (manage) {
                            itemsIndexed(allGroups, key = { _, g -> "g_$g" }) { index, group ->
                                val hidden = group in hiddenSet
                                GroupRow(
                                    label = groupLabel(group),
                                    count = counts[group] ?: 0,
                                    focused = focusIndex == index,
                                    selected = false,
                                    hidden = hidden,
                                    onClick = { activate(index) },
                                )
                            }
                            item(key = "done") {
                                DialogActionRow(
                                    label = stringResource(R.string.im_groups_done),
                                    icon = R.drawable.ic_check_menu,
                                    focused = focusIndex == allGroups.size,
                                    onClick = { activate(allGroups.size) },
                                )
                            }
                            item(key = "hide_all") {
                                DialogActionRow(
                                    label = stringResource(R.string.im_groups_hide_all),
                                    icon = R.drawable.ic_close_menu,
                                    focused = focusIndex == allGroups.size + 1,
                                    onClick = { activate(allGroups.size + 1) },
                                )
                            }
                            item(key = "show_all") {
                                DialogActionRow(
                                    label = stringResource(R.string.im_groups_show_all),
                                    icon = R.drawable.ic_check_menu,
                                    focused = focusIndex == allGroups.size + 2,
                                    onClick = { activate(allGroups.size + 2) },
                                )
                            }
                        } else {
                            item(key = "all") {
                                GroupRow(
                                    label = groupLabel(ChannelFilters.ALL),
                                    count = base.size,
                                    focused = focusIndex == 0,
                                    selected = activeGroup == ChannelFilters.ALL || activeGroup !in visibleGroups,
                                    hidden = false,
                                    onClick = { activate(0) },
                                )
                            }
                            itemsIndexed(visibleGroups, key = { _, g -> "v_$g" }) { index, group ->
                                GroupRow(
                                    label = groupLabel(group),
                                    count = counts[group] ?: 0,
                                    focused = focusIndex == index + 1,
                                    selected = activeGroup == group,
                                    hidden = false,
                                    onClick = { activate(index + 1) },
                                )
                            }
                            item(key = "manage") {
                                DialogActionRow(
                                    label = stringResource(R.string.im_groups_manage),
                                    icon = R.drawable.ic_settings_menu,
                                    focused = focusIndex == visibleGroups.size + 1,
                                    onClick = { activate(visibleGroups.size + 1) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupRow(
    label: String,
    count: Int,
    focused: Boolean,
    selected: Boolean,
    hidden: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                when {
                    focused -> ImColors.Accent
                    hidden -> ImColors.Card.copy(alpha = 0.55f)
                    else -> ImColors.Card
                }
            )
            .then(
                if (focused) Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(18.dp))
                else Modifier
            )
            .imTap(onClick)
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = if (hidden) ImColors.TextDim else ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 15.sp,
            fontWeight = if (focused || selected) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (hidden) {
            Text(
                text = stringResource(R.string.im_groups_hidden),
                color = ImColors.TextMuted,
                fontFamily = FontFamily.SansSerif,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp),
            )
        } else {
            Text(
                text = count.toString(),
                color = if (focused) ImColors.Text else ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        if (selected && !hidden) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = ImColors.Text,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(18.dp),
            )
        }
    }
}

@Composable
private fun DialogActionRow(
    label: String,
    icon: Int,
    focused: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (focused) ImColors.Accent else ImColors.ButtonIdle)
            .then(
                if (focused) Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(18.dp))
                else Modifier
            )
            .imTap(onClick)
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = ImColors.Text,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 15.sp,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
        )
    }
}
