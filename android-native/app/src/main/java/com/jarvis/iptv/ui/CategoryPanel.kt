package com.jarvis.iptv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.ui.channels.ChannelFilters
import com.jarvis.iptv.ui.theme.JarvisColors
import com.jarvis.iptv.ui.theme.JarvisFontFamily

internal const val PANEL_LEVEL_TABS = 0
internal const val PANEL_LEVEL_GROUPS = 1
internal const val PANEL_LEVEL_MENU = 2
internal const val PANEL_LEVEL_MANAGE = 3

internal const val PANEL_MANAGE_ACTION_COUNT = 5

internal enum class PanelMenuAction {
    OPEN,
    TOGGLE_HIDDEN,
    MULTI_SELECT,
    HIDE_ALL,
    SHOW_ALL,
    CANCEL,
}

internal fun panelMenuActions(group: String): List<PanelMenuAction> = buildList {
    add(PanelMenuAction.OPEN)
    if (group != ChannelFilters.ALL) add(PanelMenuAction.TOGGLE_HIDDEN)
    add(PanelMenuAction.MULTI_SELECT)
    add(PanelMenuAction.HIDE_ALL)
    add(PanelMenuAction.SHOW_ALL)
    add(PanelMenuAction.CANCEL)
}

@Composable
internal fun CategoryPanel(
    panelTabIndex: Int,
    panelLevel: Int,
    panelIndex: Int,
    selectedTab: JarvisTab,
    activeGroup: String,
    channels: List<Channel>,
    favorites: Set<String>,
    historyCount: Int,
    providerGroups: ProviderGroups,
    hiddenGroups: ProviderGroups,
    menuGroup: String,
    manageSelection: Set<String>,
    onTabClick: (Int) -> Unit,
    onGroupMenuClick: (String) -> Unit,
    onGroupLongClick: (String) -> Unit,
    onManageClick: () -> Unit,
    onExitManage: () -> Unit,
    onToggleManageSelection: (String) -> Unit,
    onHideSelected: () -> Unit,
    onShowSelected: () -> Unit,
    onHideAllGroups: () -> Unit,
    onShowAllGroups: () -> Unit,
    onMenuAction: (PanelMenuAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val panelTab = JarvisTab.entries.getOrNull(panelTabIndex) ?: JarvisTab.LIVE
    val kind = panelTab.kind
    val base = remember(channels, kind, favorites) {
        ChannelFilters.forTab(channels, kind, favorites)
    }
    val hidden = remember(hiddenGroups, kind) {
        if (kind == null) {
            emptySet()
        } else {
            hiddenGroups.forKind(kind)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
        }
    }
    val allGroups = remember(base, kind, providerGroups) {
        if (kind == null) {
            emptyList()
        } else {
            ChannelFilters.groupNames(base, providerGroups.forKind(kind))
        }
    }
    val groups = remember(base, kind, providerGroups, hidden) {
        if (kind == null) {
            emptyList()
        } else {
            ChannelFilters.groups(base, providerGroups.forKind(kind), hidden)
        }
    }
    val counts = remember(base) { ChannelFilters.groupCounts(base) }
    val menuActions = remember(menuGroup) { panelMenuActions(menuGroup) }
    val listState = rememberLazyListState()

    LaunchedEffect(panelTabIndex) {
        listState.scrollToItem(0)
    }
    LaunchedEffect(panelLevel, panelIndex, panelTabIndex, groups.size, allGroups.size, menuGroup) {
        when (panelLevel) {
            PANEL_LEVEL_GROUPS -> {
                val last = groups.size
                val target = if (panelIndex < 0) 0 else (panelIndex + 1).coerceIn(0, last)
                listState.animateScrollToItem(target)
            }
            PANEL_LEVEL_MENU -> {
                val last = menuActions.size
                val target = (panelIndex + 1).coerceIn(0, last)
                listState.animateScrollToItem(target)
            }
            PANEL_LEVEL_MANAGE -> {
                val last = (PANEL_MANAGE_ACTION_COUNT + allGroups.size - 1).coerceAtLeast(0)
                listState.animateScrollToItem(panelIndex.coerceIn(0, last))
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 12.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(JarvisColors.bgElevated)
                .border(
                    1.dp,
                    JarvisColors.accent.copy(alpha = 0.45f),
                    RoundedCornerShape(10.dp),
                )
                .padding(horizontal = 12.dp, vertical = 11.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(JarvisColors.accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = panelSectionIcon(panelTab),
                        color = JarvisColors.accent,
                        fontFamily = JarvisFontFamily,
                        fontSize = 17.sp,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(28.dp)
                        .background(JarvisColors.accent),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (panelLevel) {
                            PANEL_LEVEL_MENU -> stringResource(R.string.shell_panel_header_menu)
                            PANEL_LEVEL_MANAGE -> stringResource(R.string.shell_panel_header_manage)
                            else -> panelSectionTitle(panelTab)
                        },
                        color = JarvisColors.accent,
                        fontFamily = JarvisFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = when (panelLevel) {
                            PANEL_LEVEL_MENU -> stringResource(R.string.shell_section_subtitle_menu)
                            PANEL_LEVEL_MANAGE -> stringResource(R.string.shell_section_subtitle_manage)
                            else -> panelSectionSubtitle(panelTab)
                        },
                        color = JarvisColors.textDim,
                        fontFamily = JarvisFontFamily,
                        fontSize = 9.sp,
                        letterSpacing = 0.6.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.shell_sections_label),
            color = JarvisColors.textMuted,
            fontFamily = JarvisFontFamily,
            fontSize = 8.sp,
            letterSpacing = 1.5.sp,
            modifier = Modifier.padding(start = 16.dp, end = 12.dp, bottom = 6.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            JarvisTab.entries.forEachIndexed { index, tab ->
                PanelTabChip(
                    label = tabLabel(tab),
                    selected = index == panelTabIndex,
                    active = tab == selectedTab,
                    onClick = { onTabClick(index) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(JarvisColors.border),
        )
        when {
            kind != null -> when (panelLevel) {
                PANEL_LEVEL_MENU -> LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item(key = "menu-header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.shell_menu_header_group),
                                color = JarvisColors.textMuted,
                                fontFamily = JarvisFontFamily,
                                fontSize = 8.sp,
                                letterSpacing = 1.sp,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = groupLabel(menuGroup),
                                color = JarvisColors.accent,
                                fontFamily = JarvisFontFamily,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    itemsIndexed(menuActions) { index, action ->
                        PanelRow(
                            label = menuActionLabel(action, menuGroup, hidden),
                            count = null,
                            selected = panelIndex == index,
                            active = false,
                            accentLabel = action == PanelMenuAction.OPEN,
                            onClick = { onMenuAction(action) },
                        )
                    }
                }

                PANEL_LEVEL_MANAGE -> LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item(key = "manage-done") {
                        PanelRow(
                            label = stringResource(R.string.shell_manage_done),
                            count = null,
                            selected = panelIndex == 0,
                            active = false,
                            accentLabel = true,
                            onClick = onExitManage,
                        )
                    }
                    item(key = "manage-hide-selected") {
                        PanelRow(
                            label = stringResource(
                                R.string.shell_manage_hide_selected,
                                manageSelection.size,
                            ),
                            count = null,
                            selected = panelIndex == 1,
                            active = false,
                            dimmed = manageSelection.isEmpty(),
                            onClick = onHideSelected,
                        )
                    }
                    item(key = "manage-show-selected") {
                        PanelRow(
                            label = stringResource(
                                R.string.shell_manage_show_selected,
                                manageSelection.size,
                            ),
                            count = null,
                            selected = panelIndex == 2,
                            active = false,
                            dimmed = manageSelection.isEmpty(),
                            onClick = onShowSelected,
                        )
                    }
                    item(key = "manage-hide-all") {
                        PanelRow(
                            label = stringResource(R.string.shell_manage_hide_all),
                            count = null,
                            selected = panelIndex == 3,
                            active = false,
                            onClick = onHideAllGroups,
                        )
                    }
                    item(key = "manage-show-all") {
                        PanelRow(
                            label = stringResource(R.string.shell_manage_show_all),
                            count = null,
                            selected = panelIndex == 4,
                            active = false,
                            onClick = onShowAllGroups,
                        )
                    }
                    itemsIndexed(allGroups) { index, group ->
                        val hiddenGroup = group in hidden
                        PanelRow(
                            label = groupLabel(group),
                            count = counts[group] ?: 0,
                            selected = panelIndex == PANEL_MANAGE_ACTION_COUNT + index,
                            active = false,
                            checked = group in manageSelection,
                            badge = if (hiddenGroup) {
                                stringResource(R.string.shell_badge_hidden)
                            } else {
                                stringResource(R.string.shell_badge_visible)
                            },
                            dimmed = hiddenGroup,
                            onClick = { onToggleManageSelection(group) },
                        )
                    }
                }

                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item(key = "manage-entry") {
                        PanelRow(
                            label = if (hidden.isNotEmpty()) {
                                stringResource(R.string.shell_manage_entry_hidden, hidden.size)
                            } else {
                                stringResource(R.string.shell_manage_entry)
                            },
                            count = null,
                            selected = panelLevel == PANEL_LEVEL_GROUPS && panelIndex == -1,
                            active = false,
                            onClick = onManageClick,
                        )
                    }
                    itemsIndexed(groups) { index, group ->
                        PanelRow(
                            label = groupLabel(group),
                            count = if (group == ChannelFilters.ALL) base.size else counts[group] ?: 0,
                            selected = panelLevel == PANEL_LEVEL_GROUPS && panelIndex == index,
                            active = group == activeGroup,
                            onClick = { onGroupMenuClick(group) },
                            onLongClick = if (group != ChannelFilters.ALL) {
                                { onGroupLongClick(group) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }

            panelTab == JarvisTab.HISTORY -> PanelInfo(
                title = stringResource(R.string.shell_history_title),
                detail = stringResource(R.string.shell_history_detail, historyCount),
                hint = stringResource(R.string.shell_history_hint),
                modifier = Modifier.weight(1f),
            )

            panelTab == JarvisTab.FAVS -> PanelInfo(
                title = stringResource(R.string.shell_favs_title),
                detail = stringResource(R.string.shell_favs_detail, base.size),
                hint = stringResource(R.string.shell_favs_hint),
                modifier = Modifier.weight(1f),
            )

            else -> PanelInfo(
                title = stringResource(R.string.shell_src_title),
                detail = stringResource(R.string.shell_src_detail),
                hint = stringResource(R.string.shell_src_hint),
                modifier = Modifier.weight(1f),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(JarvisColors.border),
        )
        Text(
            text = when {
                panelLevel == PANEL_LEVEL_MENU -> stringResource(R.string.shell_hint_menu)
                panelLevel == PANEL_LEVEL_MANAGE -> stringResource(R.string.shell_hint_manage)
                kind == null -> stringResource(R.string.shell_hint_sections)
                else -> stringResource(R.string.shell_hint_groups)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            color = JarvisColors.textMuted,
            fontFamily = JarvisFontFamily,
            fontSize = 8.sp,
            letterSpacing = 0.3.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun menuActionLabel(
    action: PanelMenuAction,
    group: String,
    hidden: Set<String>,
): String = when (action) {
    PanelMenuAction.OPEN -> stringResource(R.string.shell_action_open)
    PanelMenuAction.TOGGLE_HIDDEN -> if (group.trim() in hidden) {
        stringResource(R.string.shell_action_show)
    } else {
        stringResource(R.string.shell_action_hide)
    }
    PanelMenuAction.MULTI_SELECT -> stringResource(R.string.shell_action_multi)
    PanelMenuAction.HIDE_ALL -> stringResource(R.string.shell_action_hide_all)
    PanelMenuAction.SHOW_ALL -> stringResource(R.string.shell_action_show_all)
    PanelMenuAction.CANCEL -> stringResource(R.string.shell_action_cancel)
}

@Composable
private fun PanelTabChip(
    label: String,
    selected: Boolean,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val shape = RoundedCornerShape(10.dp)
    val background = when {
        selected -> JarvisColors.accent.copy(alpha = 0.18f)
        active -> JarvisColors.bgElevated
        else -> JarvisColors.bgElevated.copy(alpha = 0.65f)
    }
    val borderColor = when {
        selected -> JarvisColors.accent
        active -> JarvisColors.accentDim
        else -> JarvisColors.border.copy(alpha = 0.7f)
    }
    val textColor = when {
        selected -> JarvisColors.accent
        active -> JarvisColors.accentDim
        else -> JarvisColors.textDim
    }
    Box(
        modifier = modifier
            .height(46.dp)
            .clip(shape)
            .background(background)
            .border(if (selected) 2.dp else 1.dp, borderColor, shape)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { currentOnClick() })
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = textColor,
            fontFamily = JarvisFontFamily,
            fontSize = 8.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            letterSpacing = 0.4.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PanelRow(
    label: String,
    count: Int?,
    selected: Boolean,
    active: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    badge: String? = null,
    checked: Boolean? = null,
    accentLabel: Boolean = false,
    dimmed: Boolean = false,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val hasLongClick = onLongClick != null
    val shape = RoundedCornerShape(10.dp)
    val background = when {
        selected -> JarvisColors.accent.copy(alpha = 0.16f)
        active -> JarvisColors.bgElevated
        else -> JarvisColors.bgPanel
    }
    val borderColor = when {
        selected -> JarvisColors.accent
        active -> JarvisColors.accentDim
        else -> JarvisColors.border.copy(alpha = 0.75f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .border(if (selected) 2.dp else 1.dp, borderColor, shape)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { currentOnClick() },
                    onLongPress = if (hasLongClick) {
                        { currentOnLongClick?.invoke() }
                    } else {
                        null
                    },
                )
            }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checked != null) {
            Text(
                text = if (checked) "[✓]" else "[ ]",
                color = if (checked) JarvisColors.accent else JarvisColors.textMuted,
                fontFamily = JarvisFontFamily,
                fontSize = 11.sp,
                maxLines = 1,
            )
            Spacer(Modifier.width(8.dp))
        }
        if (active) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (selected) JarvisColors.accent else JarvisColors.accentDim),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            color = when {
                selected -> JarvisColors.accent
                accentLabel -> JarvisColors.accent
                active -> JarvisColors.text
                dimmed -> JarvisColors.textMuted
                else -> JarvisColors.textDim
            },
            fontFamily = JarvisFontFamily,
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (badge != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = badge,
                color = if (dimmed) JarvisColors.amber else JarvisColors.accentDim,
                fontFamily = JarvisFontFamily,
                fontSize = 8.sp,
                letterSpacing = 0.5.sp,
                maxLines = 1,
            )
        }
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = count.toString(),
                color = JarvisColors.accentDim,
                fontFamily = JarvisFontFamily,
                fontSize = 11.sp,
            )
        } else if (badge == null && checked == null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = "›",
                color = if (selected) JarvisColors.accent else JarvisColors.textMuted,
                fontFamily = JarvisFontFamily,
                fontSize = 16.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PanelInfo(
    title: String,
    detail: String,
    hint: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(12.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(JarvisColors.bgElevated)
            .border(
                1.dp,
                JarvisColors.border.copy(alpha = 0.75f),
                RoundedCornerShape(10.dp),
            )
            .padding(18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = title,
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = detail,
                color = JarvisColors.textDim,
                fontFamily = JarvisFontFamily,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = hint,
                color = JarvisColors.textMuted,
                fontFamily = JarvisFontFamily,
                fontSize = 10.sp,
                lineHeight = 15.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun groupLabel(group: String): String = when (group) {
    ChannelFilters.ALL -> stringResource(R.string.shell_group_all)
    ChannelFilters.UNCATEGORIZED -> stringResource(R.string.shell_group_uncategorized)
    else -> group
}

@Composable
private fun tabLabel(tab: JarvisTab): String = when (tab) {
    JarvisTab.LIVE -> stringResource(R.string.shell_tab_chip_live)
    JarvisTab.VOD -> stringResource(R.string.shell_tab_chip_vod)
    JarvisTab.SERIES -> stringResource(R.string.shell_tab_chip_series)
    JarvisTab.HISTORY -> stringResource(R.string.shell_tab_chip_history)
    JarvisTab.FAVS -> stringResource(R.string.shell_tab_chip_favs)
    JarvisTab.SRC -> stringResource(R.string.shell_tab_chip_src)
}


@Composable
private fun panelSectionTitle(tab: JarvisTab): String = when (tab) {
    JarvisTab.LIVE -> stringResource(R.string.shell_section_title_live)
    JarvisTab.VOD -> stringResource(R.string.shell_section_title_vod)
    JarvisTab.SERIES -> stringResource(R.string.shell_section_title_series)
    JarvisTab.HISTORY -> stringResource(R.string.shell_section_title_history)
    JarvisTab.FAVS -> stringResource(R.string.shell_section_title_favs)
    JarvisTab.SRC -> stringResource(R.string.shell_section_title_src)
}

@Composable
private fun panelSectionSubtitle(tab: JarvisTab): String = when (tab) {
    JarvisTab.LIVE -> stringResource(R.string.shell_section_subtitle_live)
    JarvisTab.VOD -> stringResource(R.string.shell_section_subtitle_vod)
    JarvisTab.SERIES -> stringResource(R.string.shell_section_subtitle_series)
    JarvisTab.HISTORY -> stringResource(R.string.shell_section_subtitle_history)
    JarvisTab.FAVS -> stringResource(R.string.shell_section_subtitle_favs)
    JarvisTab.SRC -> stringResource(R.string.shell_section_subtitle_src)
}

private fun panelSectionIcon(tab: JarvisTab): String = when (tab) {
    JarvisTab.LIVE -> "▶"
    JarvisTab.VOD -> "▣"
    JarvisTab.SERIES -> "☰"
    JarvisTab.HISTORY -> "◷"
    JarvisTab.FAVS -> "★"
    JarvisTab.SRC -> "⚙"
}
