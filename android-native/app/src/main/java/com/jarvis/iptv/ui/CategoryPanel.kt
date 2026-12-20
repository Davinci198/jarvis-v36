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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.ui.channels.ChannelFilters
import com.jarvis.iptv.ui.theme.JarvisColors
import com.jarvis.iptv.ui.theme.JarvisFontFamily

internal const val PANEL_LEVEL_TABS = 0
internal const val PANEL_LEVEL_GROUPS = 1
internal const val PANEL_LEVEL_MANAGE = 2

@Composable
internal fun CategoryPanel(
    panelTabIndex: Int,
    panelLevel: Int,
    panelIndex: Int,
    selectedTab: JarvisTab,
    activeGroup: String,
    channels: List<Channel>,
    favorites: Set<String>,
    providerGroups: ProviderGroups,
    hiddenGroups: ProviderGroups,
    onTabClick: (Int) -> Unit,
    onGroupClick: (String) -> Unit,
    onManageClick: () -> Unit,
    onExitManage: () -> Unit,
    onToggleGroupHidden: (String) -> Unit,
    onHideAllGroups: () -> Unit,
    onShowAllGroups: () -> Unit,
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
    val listState = rememberLazyListState()

    LaunchedEffect(panelTabIndex) {
        listState.scrollToItem(0)
    }
    LaunchedEffect(panelLevel, panelIndex, groups.size, allGroups.size) {
        when (panelLevel) {
            PANEL_LEVEL_GROUPS -> {
                val target = if (panelIndex < 0) 0 else panelIndex + 1
                listState.animateScrollToItem(target.coerceAtLeast(0))
            }
            PANEL_LEVEL_MANAGE -> {
                listState.animateScrollToItem(panelIndex.coerceAtLeast(0))
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(JarvisColors.accent),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "JARVIS // NAVIGARE",
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp,
            )
        }
        Spacer(Modifier.height(10.dp))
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
            kind != null -> LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (panelLevel == PANEL_LEVEL_MANAGE) {
                    item(key = "manage-done") {
                        PanelRow(
                            label = "✓ GATA",
                            count = null,
                            selected = panelIndex == 0,
                            active = false,
                            accentLabel = true,
                            onClick = onExitManage,
                        )
                    }
                    item(key = "manage-hide-all") {
                        PanelRow(
                            label = "⊘ ASCUNDE TOATE",
                            count = null,
                            selected = panelIndex == 1,
                            active = false,
                            onClick = onHideAllGroups,
                        )
                    }
                    item(key = "manage-show-all") {
                        PanelRow(
                            label = "✓ ARATĂ TOATE",
                            count = null,
                            selected = panelIndex == 2,
                            active = false,
                            onClick = onShowAllGroups,
                        )
                    }
                    itemsIndexed(allGroups) { index, group ->
                        val hiddenGroup = group in hidden
                        PanelRow(
                            label = groupLabel(group),
                            count = counts[group] ?: 0,
                            selected = panelIndex == index + 3,
                            active = false,
                            badge = if (hiddenGroup) "ASCUNS" else "VIZIBIL",
                            dimmed = hiddenGroup,
                            onClick = { onToggleGroupHidden(group) },
                        )
                    }
                } else {
                    item(key = "manage-entry") {
                        PanelRow(
                            label = if (hidden.isNotEmpty()) {
                                "⚙ GESTIONEAZĂ GRUPURI · ${hidden.size} ascunse"
                            } else {
                                "⚙ ASCUNDE / ARATĂ GRUPURI"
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
                            onClick = { onGroupClick(group) },
                        )
                    }
                }
            }

            panelTab == JarvisTab.FAVS -> PanelInfo(
                title = "CANALE FAVORITE",
                detail = "${base.size} canale fixate",
                hint = "Apasă OK pentru a deschide FAVS.",
                modifier = Modifier.weight(1f),
            )

            else -> PanelInfo(
                title = "SURSE & LISTE SALVATE",
                detail = "M3U / Xtream / Stalker",
                hint = "Apasă OK pentru a deschide SRC.",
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
            text = if (panelLevel == PANEL_LEVEL_MANAGE) {
                "OK ASCUNDE/ARATĂ · ↑↓ NAVIGHEZĂ · BACK GATA"
            } else {
                "←→ SECȚIUNI · ↑↓ GRUPE · OK ALEGE · BACK ÎNCHIDE"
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
private fun PanelTabChip(
    label: String,
    selected: Boolean,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val shape = RoundedCornerShape(6.dp)
    val background = when {
        selected -> JarvisColors.accent.copy(alpha = 0.18f)
        active -> JarvisColors.accent.copy(alpha = 0.07f)
        else -> JarvisColors.bgPanel
    }
    val borderColor = when {
        selected -> JarvisColors.accent
        active -> JarvisColors.accentDim
        else -> JarvisColors.border
    }
    val textColor = when {
        selected -> JarvisColors.accent
        active -> JarvisColors.accentDim
        else -> JarvisColors.textDim
    }
    Box(
        modifier = modifier
            .height(42.dp)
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
            fontSize = 9.sp,
            letterSpacing = 0.5.sp,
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
    badge: String? = null,
    accentLabel: Boolean = false,
    dimmed: Boolean = false,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val shape = RoundedCornerShape(8.dp)
    val background = when {
        selected -> JarvisColors.accent.copy(alpha = 0.16f)
        active -> JarvisColors.bgElevated
        else -> JarvisColors.bgPanel
    }
    val borderColor = when {
        selected -> JarvisColors.accent
        active -> JarvisColors.accentDim
        else -> JarvisColors.border
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .border(if (selected) 2.dp else 1.dp, borderColor, shape)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { currentOnClick() })
            }
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (active) {
            Text(
                text = "●",
                color = if (selected) JarvisColors.accent else JarvisColors.accentDim,
                fontFamily = JarvisFontFamily,
                fontSize = 9.sp,
            )
            Spacer(Modifier.width(6.dp))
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
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            color = JarvisColors.accent,
            fontFamily = JarvisFontFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = detail,
            color = JarvisColors.textDim,
            fontFamily = JarvisFontFamily,
            fontSize = 11.sp,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = hint,
            color = JarvisColors.textMuted,
            fontFamily = JarvisFontFamily,
            fontSize = 10.sp,
            lineHeight = 15.sp,
        )
    }
}

private fun groupLabel(group: String): String = when (group) {
    ChannelFilters.ALL -> "TOATE"
    ChannelFilters.UNCATEGORIZED -> "UNCATEGORIZED"
    else -> group
}

private fun tabLabel(tab: JarvisTab): String = when (tab) {
    JarvisTab.LIVE -> "LIVE"
    JarvisTab.VOD -> "VOD"
    JarvisTab.SERIES -> "SERIES"
    JarvisTab.FAVS -> "★FAVS"
    JarvisTab.SRC -> "⚙SRC"
}
