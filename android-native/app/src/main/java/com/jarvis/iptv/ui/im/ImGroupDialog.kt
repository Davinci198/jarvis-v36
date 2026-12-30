package com.jarvis.iptv.ui.im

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.ui.input.key.onPreviewKeyEvent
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
import com.jarvis.iptv.data.model.ChannelVisibility
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.data.model.ResolvedCustomCategory
import com.jarvis.iptv.data.settings.GroupSelection
import com.jarvis.iptv.ui.channels.ChannelFilters

@Composable
internal fun ImGroupsDialog(
    initialKind: ChannelKind,
    channels: List<Channel>,
    hiddenChannelIds: Set<String>,
    providerGroups: ProviderGroups,
    hiddenGroups: ProviderGroups,
    selection: GroupSelection,
    categories: List<ResolvedCustomCategory>,
    favorites: Set<String>,
    onSelectGroup: (ChannelKind, String) -> Unit,
    onOpenCategory: (String) -> Unit,
    onCreateCategory: () -> Unit,
    onOpenFavorites: () -> Unit,
    onToggleHidden: (ChannelKind, String) -> Unit,
    onSetHiddenGroups: (ChannelKind, List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var tabName by rememberSaveable { mutableStateOf(ImGroupTab.forKind(initialKind).name) }
    val tab = ImGroupTab.entries.firstOrNull { it.name == tabName } ?: ImGroupTab.forKind(initialKind)
    var manage by rememberSaveable { mutableStateOf(false) }
    var zoneName by rememberSaveable { mutableStateOf(ImGroupZone.LIST.name) }
    val zone = ImGroupZone.entries.firstOrNull { it.name == zoneName } ?: ImGroupZone.LIST
    var focusIndex by rememberSaveable { mutableIntStateOf(0) }
    var centerDownSeen by remember { mutableStateOf(false) }
    val rootFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()

    fun allGroupsFor(kind: ChannelKind): List<String> {
        val base = ChannelFilters.forTab(channels, kind, emptySet(), hiddenChannelIds)
        return ChannelFilters.groupNames(base, providerGroups.forKind(kind))
    }

    fun visibleGroupsFor(kind: ChannelKind): List<String> {
        val hidden = hiddenGroups.forKind(kind).map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        return allGroupsFor(kind).filterNot { it in hidden }
    }

    fun activeSelectionFor(targetTab: ImGroupTab): String =
        ImGroupDialogModel.activeSelectionFor(
            selection.groupForKind(targetTab.kind),
            visibleGroupsFor(targetTab.kind),
        )

    fun buildRowsFor(targetTab: ImGroupTab, targetManage: Boolean): List<ImGroupRow> {
        val kind = targetTab.kind
        val base = ChannelFilters.forTab(channels, kind, emptySet(), hiddenChannelIds)
        val all = ChannelFilters.groupNames(base, providerGroups.forKind(kind))
        val countsMap = ChannelFilters.groupCounts(base)
        val hiddenSet = hiddenGroups.forKind(kind).map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val visible = all.filterNot { it in hiddenSet }
        val active = ImGroupDialogModel.activeSelectionFor(selection.groupForKind(kind), visible)
        val favoriteCount = channels.count { channel ->
            channel.id in favorites && !ChannelVisibility.isHidden(channel, hiddenChannelIds)
        }
        return ImGroupDialogModel.buildRows(
            tab = targetTab,
            manage = targetManage,
            allGroups = all,
            visibleGroups = visible,
            hiddenGroups = hiddenSet,
            counts = countsMap,
            allCount = base.size,
            activeSelection = active,
            categories = categories,
            favoriteCount = favoriteCount,
        )
    }

    val rows = buildRowsFor(tab, manage)
    val safeIndex = focusIndex.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
    val allLabel = stringResource(R.string.im_group_all)
    val uncategorizedLabel = stringResource(R.string.guide_uncategorized)

    fun groupLabel(group: String): String = when (group) {
        ChannelFilters.ALL -> allLabel
        ChannelFilters.UNCATEGORIZED -> uncategorizedLabel
        else -> group
    }

    fun applyResult(result: ImGroupNavResult) {
        if (result.dismissed) {
            onDismiss()
            return
        }
        val nextTab = result.state.tab
        if (nextTab.name != tabName) tabName = nextTab.name
        if (result.state.manage != manage) manage = result.state.manage
        zoneName = result.state.zone.name
        focusIndex = result.state.index
        val row = result.activate ?: return
        val kind = nextTab.kind
        when (val action = row.action) {
            is ImGroupRowAction.SelectAll -> {
                onSelectGroup(kind, ChannelFilters.ALL)
                onDismiss()
            }

            is ImGroupRowAction.SelectGroup -> {
                onSelectGroup(kind, action.group)
                onDismiss()
            }

            is ImGroupRowAction.OpenCategory -> {
                onOpenCategory(action.categoryId)
                onDismiss()
            }

            is ImGroupRowAction.CreateCategory -> {
                onCreateCategory()
                onDismiss()
            }

            is ImGroupRowAction.OpenFavorites -> {
                onOpenFavorites()
                onDismiss()
            }

            is ImGroupRowAction.ToggleHidden -> onToggleHidden(kind, action.group)
            is ImGroupRowAction.HideAll -> onSetHiddenGroups(kind, allGroupsFor(kind))
            is ImGroupRowAction.ShowAll -> onSetHiddenGroups(kind, emptyList())
            ImGroupRowAction.Manage, ImGroupRowAction.Done -> Unit
        }
    }

    fun sendKey(key: ImGroupKey, override: ImGroupDialogState? = null) {
        val state = override ?: ImGroupDialogState(
            tab = tab,
            manage = manage,
            zone = zone,
            index = safeIndex,
        )
        val result = ImGroupDialogModel.onKey(
            state = state,
            key = key,
            rowsForTab = { targetTab, targetManage -> buildRowsFor(targetTab, targetManage) },
            activeSelectionForTab = { targetTab -> activeSelectionFor(targetTab) },
        )
        applyResult(result)
    }

    fun activateRow(index: Int) {
        sendKey(
            key = ImGroupKey.CENTER,
            override = ImGroupDialogState(
                tab = tab,
                manage = manage,
                zone = ImGroupZone.LIST,
                index = index.coerceAtLeast(0),
            ),
        )
    }

    fun tapTab(targetTab: ImGroupTab) {
        if (targetTab == tab) {
            sendKey(
                key = ImGroupKey.CENTER,
                override = ImGroupDialogState(
                    tab = tab,
                    manage = manage,
                    zone = ImGroupZone.TABS,
                    index = 0,
                ),
            )
        } else {
            tabName = targetTab.name
            zoneName = ImGroupZone.LIST.name
        }
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }
    LaunchedEffect(tabName, manage) {
        if (zoneName == ImGroupZone.LIST.name) {
            val currentTab = ImGroupTab.entries.firstOrNull { it.name == tabName }
                ?: ImGroupTab.forKind(initialKind)
            focusIndex = if (manage) {
                0
            } else {
                ImGroupDialogModel.initialIndex(
                    buildRowsFor(currentTab, false),
                    false,
                    activeSelectionFor(currentTab),
                )
            }
        }
    }
    LaunchedEffect(safeIndex, rows.size, zoneName) {
        if (zoneName == ImGroupZone.LIST.name && rows.isNotEmpty()) {
            listState.animateScrollToItem((safeIndex - 2).coerceAtLeast(0))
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
                    val code = native.keyCode
                    val action = native.action
                    if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                        if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                            sendKey(ImGroupKey.BACK)
                        }
                        return@onPreviewKeyEvent true
                    }
                    val key = when (code) {
                        KeyEvent.KEYCODE_DPAD_UP -> ImGroupKey.UP
                        KeyEvent.KEYCODE_DPAD_DOWN -> ImGroupKey.DOWN
                        KeyEvent.KEYCODE_DPAD_LEFT -> ImGroupKey.LEFT
                        KeyEvent.KEYCODE_DPAD_RIGHT -> ImGroupKey.RIGHT
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                            ImGroupKey.CENTER

                        else -> null
                    } ?: return@onPreviewKeyEvent false
                    if (key == ImGroupKey.CENTER) {
                        if (action == KeyEvent.ACTION_DOWN) {
                            if (native.repeatCount == 0) centerDownSeen = true
                        } else if (action == KeyEvent.ACTION_UP) {
                            val activateNow = centerDownSeen && native.repeatCount == 0
                            centerDownSeen = false
                            if (activateNow) sendKey(key)
                        }
                    } else if (action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) {
                        sendKey(key)
                    }
                    true
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 500.dp)
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                    .padding(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.im_groups_title),
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (zone == ImGroupZone.HEADER) ImColors.Accent else ImColors.Card)
                            .then(
                                if (zone == ImGroupZone.HEADER) {
                                    Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(50))
                                } else {
                                    Modifier
                                },
                            )
                            .imTap {
                                sendKey(
                                    key = ImGroupKey.CENTER,
                                    override = ImGroupDialogState(
                                        tab = tab,
                                        manage = manage,
                                        zone = ImGroupZone.HEADER,
                                        index = safeIndex,
                                    ),
                                )
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = if (manage) stringResource(R.string.im_groups_done)
                            else stringResource(R.string.im_groups_manage),
                            color = if (zone == ImGroupZone.HEADER) ImColors.Text else ImColors.Accent,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (manage) stringResource(R.string.im_groups_manage_hint)
                    else stringResource(R.string.im_groups_select_hint),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(2.dp))
                ImDpadHint(stringResource(R.string.im_groups_controls_hint))
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ImGroupTab.entries.forEach { entry ->
                        ImPill(
                            text = stringResource(tabLabelRes(entry.kind)),
                            selected = tab == entry,
                            focused = zone == ImGroupZone.TABS && tab == entry,
                            onClick = { tapTab(entry) },
                            height = 38.dp,
                            textSize = 13,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .height(420.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    itemsIndexed(
                        items = rows,
                        key = { index, row -> "${row.action}|$index" },
                    ) { index, row ->
                        val focused = zone == ImGroupZone.LIST && index == safeIndex
                        val onRowClick = { activateRow(index) }
                        val action = row.action
                        val previous = rows.getOrNull(index - 1)?.action
                        val previousIsCategory = previous is ImGroupRowAction.OpenCategory ||
                            previous is ImGroupRowAction.CreateCategory
                        val showCategoriesLabel = !manage &&
                            (action is ImGroupRowAction.OpenCategory || action is ImGroupRowAction.CreateCategory) &&
                            !previousIsCategory
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (showCategoriesLabel) {
                                Text(
                                    text = stringResource(R.string.im_categories_section),
                                    color = ImColors.TextMuted,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp,
                                    modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 2.dp),
                                )
                            }
                            when (action) {
                                is ImGroupRowAction.SelectAll -> ImGroupOptionRow(
                                label = groupLabel(ChannelFilters.ALL),
                                count = row.count,
                                focused = focused,
                                selected = row.selected,
                                hidden = false,
                                onClick = onRowClick,
                            )

                            is ImGroupRowAction.SelectGroup -> ImGroupOptionRow(
                                label = groupLabel(action.group),
                                count = row.count,
                                focused = focused,
                                selected = row.selected,
                                hidden = false,
                                onClick = onRowClick,
                            )

                            is ImGroupRowAction.ToggleHidden -> ImGroupOptionRow(
                                label = groupLabel(action.group),
                                count = row.count,
                                focused = focused,
                                selected = false,
                                hidden = row.hidden,
                                onClick = onRowClick,
                            )

                            is ImGroupRowAction.OpenCategory -> ImGroupActionRow(
                                label = row.categoryName,
                                iconRes = R.drawable.ic_playlist,
                                focused = focused,
                                trailing = row.count.toString(),
                                onClick = onRowClick,
                            )

                            is ImGroupRowAction.CreateCategory -> ImGroupActionRow(
                                label = stringResource(R.string.im_category_new),
                                iconRes = R.drawable.ic_playlist,
                                focused = focused,
                                onClick = onRowClick,
                            )

                            is ImGroupRowAction.OpenFavorites -> ImGroupActionRow(
                                label = stringResource(R.string.im_menu_favorites),
                                iconRes = R.drawable.ic_star_menu,
                                focused = focused,
                                trailing = row.count.toString(),
                                onClick = onRowClick,
                            )

                            is ImGroupRowAction.Manage -> ImGroupActionRow(
                                label = stringResource(R.string.im_groups_manage),
                                iconRes = R.drawable.ic_settings_menu,
                                focused = focused,
                                onClick = onRowClick,
                            )

                            is ImGroupRowAction.Done -> ImGroupActionRow(
                                label = stringResource(R.string.im_groups_done),
                                iconRes = R.drawable.ic_check_menu,
                                focused = focused,
                                onClick = onRowClick,
                            )

                            is ImGroupRowAction.HideAll -> ImGroupActionRow(
                                label = stringResource(R.string.im_groups_hide_all),
                                iconRes = R.drawable.ic_close_menu,
                                focused = focused,
                                onClick = onRowClick,
                            )

                            is ImGroupRowAction.ShowAll -> ImGroupActionRow(
                                label = stringResource(R.string.im_groups_show_all),
                                iconRes = R.drawable.ic_check_menu,
                                focused = focused,
                                onClick = onRowClick,
                            )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun tabLabelRes(kind: ChannelKind): Int = when (kind) {
    ChannelKind.LIVE -> R.string.im_menu_live
    ChannelKind.VOD -> R.string.im_menu_movies
    ChannelKind.SERIES -> R.string.im_menu_series
}

@Composable
private fun ImGroupOptionRow(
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
                },
            )
            .then(
                if (focused) Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(18.dp))
                else Modifier,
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
private fun ImGroupActionRow(
    label: String,
    iconRes: Int,
    focused: Boolean,
    trailing: String? = null,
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
                else Modifier,
            )
            .imTap(onClick)
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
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
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing != null) {
            Text(
                text = trailing,
                color = if (focused) ImColors.Text else ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}
