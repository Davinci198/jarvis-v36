package com.jarvis.iptv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.ui.channels.ChannelFilters
import com.jarvis.iptv.ui.channels.ChannelListScreen
import com.jarvis.iptv.ui.components.FocusableButton
import com.jarvis.iptv.ui.player.PlayerScreen
import com.jarvis.iptv.ui.sources.SourcesScreen
import com.jarvis.iptv.ui.theme.JarvisColors
import com.jarvis.iptv.ui.theme.JarvisFontFamily
import com.jarvis.iptv.util.JarvisLog
import kotlinx.coroutines.launch

private const val ROUTE_TABS = "tabs"
private const val ROUTE_PLAYER = "player"

internal enum class JarvisTab(
    val label: String,
    val title: String,
    val kind: ChannelKind?,
) {
    LIVE("LIVE", "LIVE FEED", ChannelKind.LIVE),
    VOD("VOD", "VOD LIBRARY", ChannelKind.VOD),
    SERIES("SERIES", "SERIES", ChannelKind.SERIES),
    FAVS("FAVS", "PINNED FAVS", null),
    SRC("SRC", "SOURCES", null),
}

@Composable
fun JarvisApp(viewModel: JarvisViewModel) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    var selectedTabName by rememberSaveable { mutableStateOf(JarvisTab.LIVE.name) }
    val selectedTab = JarvisTab.entries.firstOrNull { it.name == selectedTabName } ?: JarvisTab.LIVE
    var activeGroup by rememberSaveable { mutableStateOf(ChannelFilters.ALL) }
    var textInputFocused by remember { mutableStateOf(false) }
    val stateHolder = rememberSaveableStateHolder()

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val rootFocusRequester = remember { FocusRequester() }
    val panelFocusRequester = remember { FocusRequester() }
    var panelTabIndex by rememberSaveable { mutableStateOf(0) }
    var panelLevel by rememberSaveable { mutableStateOf(PANEL_LEVEL_TABS) }
    var panelIndex by rememberSaveable { mutableStateOf(0) }

    val tabsRoute = currentRoute == null || currentRoute == ROUTE_TABS
    val panelOpen = tabsRoute && drawerState.targetValue == DrawerValue.Open
    val panelTabKind = JarvisTab.entries.getOrNull(panelTabIndex)?.kind
    val panelHiddenGroups = remember(ui.source.hiddenGroups, panelTabKind) {
        if (panelTabKind == null) {
            emptySet()
        } else {
            ui.source.hiddenGroups.forKind(panelTabKind)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
        }
    }
    val panelGroups = remember(
        ui.source.channels,
        ui.source.favorites,
        ui.source.providerGroups,
        panelTabKind,
        panelHiddenGroups,
    ) {
        if (panelTabKind == null) {
            emptyList()
        } else {
            val base = ChannelFilters.forTab(ui.source.channels, panelTabKind, ui.source.favorites)
            ChannelFilters.groups(
                base,
                ui.source.providerGroups.forKind(panelTabKind),
                panelHiddenGroups,
            )
        }
    }
    val panelAllGroups = remember(
        ui.source.channels,
        ui.source.favorites,
        ui.source.providerGroups,
        panelTabKind,
    ) {
        if (panelTabKind == null) {
            emptyList()
        } else {
            val base = ChannelFilters.forTab(ui.source.channels, panelTabKind, ui.source.favorites)
            ChannelFilters.groupNames(base, ui.source.providerGroups.forKind(panelTabKind))
        }
    }

    fun openPanel() {
        if (!tabsRoute) return
        panelTabIndex = selectedTab.ordinal
        panelLevel = PANEL_LEVEL_TABS
        panelIndex = 0
        JarvisLog.i("UI panel open tab=${selectedTab.name}")
        scope.launch { drawerState.open() }
    }

    fun closePanel() {
        scope.launch { drawerState.close() }
    }

    fun selectPanelTab(index: Int) {
        val clamped = index.coerceIn(0, JarvisTab.entries.lastIndex)
        val tab = JarvisTab.entries[clamped]
        panelTabIndex = clamped
        panelLevel = PANEL_LEVEL_TABS
        panelIndex = 0
        if (tab.kind != null) {
            selectedTabName = tab.name
            activeGroup = ChannelFilters.ALL
            JarvisLog.i("UI panel tab=${tab.name} group=${ChannelFilters.ALL}")
        } else {
            JarvisLog.i("UI panel tab=${tab.name}")
        }
    }

    fun activatePanelTab(index: Int) {
        val tab = JarvisTab.entries.getOrNull(index) ?: return
        if (tab.kind != null) {
            selectPanelTab(index)
        } else {
            panelTabIndex = index
            panelLevel = PANEL_LEVEL_TABS
            panelIndex = 0
            selectedTabName = tab.name
            activeGroup = ChannelFilters.ALL
            JarvisLog.i("UI panel tab=${tab.name}")
            closePanel()
        }
    }

    fun selectPanelGroup(group: String) {
        val tab = JarvisTab.entries.getOrNull(panelTabIndex) ?: return
        if (tab.kind == null) return
        selectedTabName = tab.name
        activeGroup = group
        JarvisLog.i("UI panel group tab=${tab.name} group=${JarvisLog.scrub(group)}")
        closePanel()
    }

    fun onPanelTabClick(index: Int) {
        val tab = JarvisTab.entries.getOrNull(index) ?: return
        if (tab.kind == null) {
            activatePanelTab(index)
        } else {
            selectPanelTab(index)
        }
    }

    fun enterPanelGroups() {
        if (panelTabKind == null) return
        panelLevel = PANEL_LEVEL_GROUPS
        val idx = panelGroups.indexOf(activeGroup)
        panelIndex = if (idx >= 0) idx else 0
        JarvisLog.i("UI panel focus level=$panelLevel index=$panelIndex")
    }

    fun enterPanelManage() {
        panelLevel = PANEL_LEVEL_MANAGE
        panelIndex = if (panelAllGroups.isEmpty()) 0 else 3
        JarvisLog.i(
            "UI panel manage open hidden=${panelHiddenGroups.size} groups=${panelAllGroups.size}"
        )
    }

    fun exitPanelManage() {
        panelLevel = PANEL_LEVEL_GROUPS
        panelIndex = -1
        JarvisLog.i("UI panel manage exit")
    }

    fun togglePanelGroupHidden(group: String) {
        val kind = panelTabKind ?: return
        val wasHidden = group.trim() in panelHiddenGroups
        viewModel.toggleGroupHidden(kind, group)
        if (!wasHidden && activeGroup == group) {
            activeGroup = ChannelFilters.ALL
        }
        JarvisLog.i(
            "UI panel group visibility tab=${JarvisTab.entries[panelTabIndex].name} " +
                "hidden=${!wasHidden} group=${JarvisLog.scrub(group)}"
        )
    }

    fun hideAllPanelGroups() {
        val kind = panelTabKind ?: return
        viewModel.setHiddenGroups(kind, panelAllGroups)
        activeGroup = ChannelFilters.ALL
        JarvisLog.i("UI panel hide all groups count=${panelAllGroups.size}")
    }

    fun showAllPanelGroups() {
        val kind = panelTabKind ?: return
        viewModel.setHiddenGroups(kind, emptyList())
        JarvisLog.i("UI panel show all groups")
    }

    fun handleKey(event: KeyEvent): Boolean {
        if (panelOpen) {
            if (event.type != KeyEventType.KeyDown) return true
            when (event.key) {
                Key.DirectionLeft -> {
                    val next = if (panelTabIndex > 0) panelTabIndex - 1 else JarvisTab.entries.lastIndex
                    selectPanelTab(next)
                    return true
                }

                Key.DirectionRight -> {
                    val next = if (panelTabIndex < JarvisTab.entries.lastIndex) panelTabIndex + 1 else 0
                    selectPanelTab(next)
                    return true
                }

                Key.DirectionDown -> {
                    if (panelTabKind != null) {
                        when (panelLevel) {
                            PANEL_LEVEL_TABS -> enterPanelGroups()
                            PANEL_LEVEL_GROUPS -> {
                                if (panelIndex < panelGroups.lastIndex) {
                                    panelIndex += 1
                                }
                                JarvisLog.i("UI panel focus level=$panelLevel index=$panelIndex")
                            }
                            PANEL_LEVEL_MANAGE -> {
                                val last = 2 + panelAllGroups.size
                                if (panelIndex < last) panelIndex += 1
                                JarvisLog.i("UI panel focus level=$panelLevel index=$panelIndex")
                            }
                        }
                    }
                    return true
                }

                Key.DirectionUp -> {
                    if (panelTabKind != null) {
                        when (panelLevel) {
                            PANEL_LEVEL_GROUPS -> {
                                if (panelIndex > -1) {
                                    panelIndex -= 1
                                } else {
                                    panelLevel = PANEL_LEVEL_TABS
                                }
                                JarvisLog.i("UI panel focus level=$panelLevel index=$panelIndex")
                            }
                            PANEL_LEVEL_MANAGE -> {
                                if (panelIndex > 0) panelIndex -= 1
                                JarvisLog.i("UI panel focus level=$panelLevel index=$panelIndex")
                            }
                        }
                    }
                    return true
                }

                Key.DirectionCenter, Key.Enter -> {
                    when (panelLevel) {
                        PANEL_LEVEL_GROUPS -> {
                            if (panelIndex == -1) {
                                enterPanelManage()
                            } else {
                                val group = panelGroups.getOrNull(panelIndex)
                                if (group != null) selectPanelGroup(group)
                            }
                        }
                        PANEL_LEVEL_MANAGE -> {
                            when (panelIndex) {
                                0 -> exitPanelManage()
                                1 -> hideAllPanelGroups()
                                2 -> showAllPanelGroups()
                                else -> {
                                    val group = panelAllGroups.getOrNull(panelIndex - 3)
                                    if (group != null) togglePanelGroupHidden(group)
                                }
                            }
                        }
                        else -> {
                            val tab = JarvisTab.entries.getOrNull(panelTabIndex)
                            if (tab != null) {
                                if (tab.kind == null) {
                                    activatePanelTab(panelTabIndex)
                                } else if (panelGroups.isNotEmpty()) {
                                    enterPanelGroups()
                                }
                            }
                        }
                    }
                    return true
                }

                Key.Back, Key.Escape -> {
                    if (panelLevel == PANEL_LEVEL_MANAGE) {
                        exitPanelManage()
                    } else {
                        closePanel()
                    }
                    return true
                }

                else -> return true
            }
        }
        if (!tabsRoute) return false
        if (event.type == KeyEventType.KeyDown) {
            when (event.key) {
                Key.DirectionLeft -> if (!textInputFocused) {
                    openPanel()
                    return true
                }

                Key.Menu -> {
                    openPanel()
                    return true
                }
            }
        }
        return false
    }

    LaunchedEffect(selectedTabName) {
        JarvisLog.i("UI tab selected=$selectedTabName")
    }
    LaunchedEffect(currentRoute) {
        JarvisLog.i("UI route=$currentRoute")
    }
    LaunchedEffect(selectedTabName, currentRoute) {
        textInputFocused = false
    }
    LaunchedEffect(ui.source.source?.sourceId) {
        activeGroup = ChannelFilters.ALL
    }
    LaunchedEffect(ui.source.hiddenGroups) {
        val kind = selectedTab.kind
        if (kind != null) {
            val hidden = ui.source.hiddenGroups.forKind(kind)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
            if (activeGroup != ChannelFilters.ALL && activeGroup in hidden) {
                activeGroup = ChannelFilters.ALL
            }
        }
    }
    LaunchedEffect(panelOpen) {
        if (panelOpen) {
            panelTabIndex = selectedTab.ordinal
            panelLevel = PANEL_LEVEL_TABS
            panelIndex = 0
            val tabKind = selectedTab.kind
            if (tabKind != null) {
                val base = ChannelFilters.forTab(ui.source.channels, tabKind, ui.source.favorites)
                val hidden = ui.source.hiddenGroups.forKind(tabKind)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .toSet()
                val groups = ChannelFilters.groups(
                    base,
                    ui.source.providerGroups.forKind(tabKind),
                    hidden,
                )
                if (activeGroup !in groups) activeGroup = ChannelFilters.ALL
            }
            JarvisLog.i("UI panel open tab=${selectedTab.name}")
            withFrameNanos { }
            runCatching { panelFocusRequester.requestFocus() }
        } else {
            runCatching { rootFocusRequester.requestFocus() }
        }
    }

    BackHandler(enabled = panelOpen) {
        closePanel()
    }

    JarvisSurface {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(rootFocusRequester)
                .focusable()
                .onPreviewKeyEvent { event -> handleKey(event) },
        ) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = tabsRoute,
                drawerContent = {
                    Surface(
                        color = JarvisColors.bgPanel,
                        modifier = Modifier
                            .fillMaxHeight()
                            .widthIn(max = 360.dp)
                            .fillMaxWidth(),
                    ) {
                        CategoryPanel(
                            panelTabIndex = panelTabIndex,
                            panelLevel = panelLevel,
                            panelIndex = panelIndex,
                            selectedTab = selectedTab,
                            activeGroup = activeGroup,
                            channels = ui.source.channels,
                            favorites = ui.source.favorites,
                            providerGroups = ui.source.providerGroups,
                            hiddenGroups = ui.source.hiddenGroups,
                            onTabClick = { index -> onPanelTabClick(index) },
                            onGroupClick = { group -> selectPanelGroup(group) },
                            onManageClick = { enterPanelManage() },
                            onExitManage = { exitPanelManage() },
                            onToggleGroupHidden = { group -> togglePanelGroupHidden(group) },
                            onHideAllGroups = { hideAllPanelGroups() },
                            onShowAllGroups = { showAllPanelGroups() },
                            modifier = Modifier
                                .fillMaxSize()
                                .focusRequester(panelFocusRequester)
                                .focusable(enabled = panelOpen)
                                .windowInsetsPadding(WindowInsets.systemBars),
                        )
                    }
                },
            ) {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = JarvisColors.bg,
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_TABS,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        composable(ROUTE_TABS) {
                            when (selectedTab) {
                                JarvisTab.SRC -> stateHolder.SaveableStateProvider(selectedTab.name) {
                                    SourcesScreen(
                                        ui = ui,
                                        viewModel = viewModel,
                                        onOpenMenu = { openPanel() },
                                        onTextFieldFocusChanged = { textInputFocused = it },
                                    )
                                }

                                else -> stateHolder.SaveableStateProvider(selectedTab.name) {
                                    ChannelListScreen(
                                        kind = selectedTab.kind,
                                        title = selectedTab.title,
                                        channels = ui.source.channels,
                                        favorites = ui.source.favorites,
                                        providerGroups = ui.source.providerGroups,
                                        activeGroup = activeGroup,
                                        source = ui.source.source,
                                        loading = ui.source.loading,
                                        error = ui.source.error,
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onPlay = { channel ->
                                            viewModel.playChannel(channel)
                                            navController.navigate(ROUTE_PLAYER)
                                        },
                                        onOpenMenu = { openPanel() },
                                        onSearchFocusChanged = { textInputFocused = it },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                        composable(ROUTE_PLAYER) {
                            val channel = ui.activeChannel
                            if (channel != null) {
                                PlayerScreen(
                                    viewModel = viewModel,
                                    channel = channel,
                                    onBack = { navController.popBackStack() },
                                )
                            } else {
                                PlayerPlaceholder(
                                    channel = null,
                                    onBack = { navController.popBackStack() },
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
private fun JarvisSurface(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = JarvisColors.bg,
        content = content,
    )
}

@Composable
private fun PlayerPlaceholder(
    channel: Channel?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(JarvisColors.bg)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "JARVIS // PLAYER",
            color = JarvisColors.accent,
            fontFamily = JarvisFontFamily,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            textAlign = TextAlign.Center,
        )
        if (channel != null) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = channel.name,
                color = JarvisColors.text,
                fontFamily = JarvisFontFamily,
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            val group = channel.group?.trim()?.takeIf { it.isNotBlank() } ?: "UNCATEGORIZED"
            Text(
                text = "$group · ${channel.kind.name}",
                color = JarvisColors.textDim,
                fontFamily = JarvisFontFamily,
                fontSize = 12.sp,
                letterSpacing = 1.sp,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "NO CHANNEL SELECTED",
            color = JarvisColors.textMuted,
            fontFamily = JarvisFontFamily,
            fontSize = 11.sp,
            letterSpacing = 1.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        FocusableButton(onClick = onBack) {
            Text(
                text = "← RETURN",
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 13.sp,
                letterSpacing = 1.sp,
            )
        }
    }
}
