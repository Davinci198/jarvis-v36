package com.jarvis.iptv.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelVisibility
import com.jarvis.iptv.data.model.PlaybackTarget
import com.jarvis.iptv.ui.channels.ChannelFilters
import com.jarvis.iptv.ui.channels.ChannelListScreen
import com.jarvis.iptv.ui.channels.HistoryScreen
import com.jarvis.iptv.ui.channels.SeriesEpisodesScreen
import com.jarvis.iptv.ui.components.FocusableButton
import com.jarvis.iptv.ui.guide.TvGuideScreen
import com.jarvis.iptv.ui.player.PlayerChannels
import com.jarvis.iptv.ui.player.PlayerScreen
import com.jarvis.iptv.ui.sources.SourcesScreen
import com.jarvis.iptv.ui.theme.JarvisColors
import com.jarvis.iptv.ui.theme.JarvisFontFamily
import com.jarvis.iptv.util.JarvisLog
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val ROUTE_TABS = "tabs"
private const val ROUTE_SERIES = "series"
private const val ROUTE_GUIDE = "guide"
private const val ROUTE_PLAYER = "player"

private class CenterPressTracker {
    var held: Boolean = false
    var longFired: Boolean = false
    var longJob: Job? = null

    fun cancel() {
        longJob?.cancel()
        longJob = null
        held = false
        longFired = false
    }
}

internal enum class JarvisTab(
    @StringRes val labelRes: Int,
    @StringRes val titleRes: Int,
    val kind: ChannelKind?,
) {
    LIVE(R.string.shell_tab_label_live, R.string.shell_tab_title_live, ChannelKind.LIVE),
    VOD(R.string.shell_tab_label_vod, R.string.shell_tab_title_vod, ChannelKind.VOD),
    SERIES(R.string.shell_tab_label_series, R.string.shell_tab_title_series, ChannelKind.SERIES),
    HISTORY(R.string.shell_tab_label_history, R.string.shell_tab_title_history, null),
    FAVS(R.string.shell_tab_label_favs, R.string.shell_tab_title_favs, null),
    SRC(R.string.shell_tab_label_src, R.string.shell_tab_title_src, null),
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
    var guideFocusId by rememberSaveable { mutableStateOf("") }
    var textInputFocused by remember { mutableStateOf(false) }
    val stateHolder = rememberSaveableStateHolder()

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val rootFocusRequester = remember { FocusRequester() }
    val panelFocusRequester = remember { FocusRequester() }
    var panelTabIndex by rememberSaveable { mutableStateOf(0) }
    var panelLevel by rememberSaveable { mutableStateOf(PANEL_LEVEL_TABS) }
    var panelIndex by rememberSaveable { mutableStateOf(0) }
    var panelMenuGroup by rememberSaveable { mutableStateOf("") }
    var manageSelection by remember { mutableStateOf(emptySet<String>()) }
    val centerTracker = remember { CenterPressTracker() }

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
        ui.source.hiddenChannelIds,
    ) {
        if (panelTabKind == null) {
            emptyList()
        } else {
            val base = ChannelFilters.forTab(
                ui.source.channels,
                panelTabKind,
                ui.source.favorites,
                hidden = ui.source.hiddenChannelIds,
            )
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
        ui.source.hiddenChannelIds,
    ) {
        if (panelTabKind == null) {
            emptyList()
        } else {
            val base = ChannelFilters.forTab(
                ui.source.channels,
                panelTabKind,
                ui.source.favorites,
                hidden = ui.source.hiddenChannelIds,
            )
            ChannelFilters.groupNames(base, ui.source.providerGroups.forKind(panelTabKind))
        }
    }
    val playerZapChannels = remember(
        ui.source.channels,
        ui.source.favorites,
        ui.activeChannel,
        ui.activeSeriesEpisodes,
        selectedTab,
        activeGroup,
        ui.source.hiddenChannelIds,
    ) {
        val active = ui.activeChannel ?: return@remember emptyList<Channel>()
        PlayerChannels.forPlayer(
            allChannels = ui.source.channels,
            favorites = ui.source.favorites,
            activeChannel = active,
            activeTabKind = selectedTab.kind,
            isFavoritesTab = selectedTab == JarvisTab.FAVS,
            activeGroup = activeGroup,
            seriesEpisodes = ui.activeSeriesEpisodes,
            hiddenChannelIds = ui.source.hiddenChannelIds,
        )
    }

    fun openPanel() {
        if (!tabsRoute) return
        panelTabIndex = selectedTab.ordinal
        panelLevel = PANEL_LEVEL_TABS
        panelIndex = 0
        panelMenuGroup = ""
        manageSelection = emptySet()
        JarvisLog.i("UI panel open tab=${selectedTab.name}")
        scope.launch { drawerState.open() }
    }

    fun closePanel() {
        centerTracker.cancel()
        manageSelection = emptySet()
        scope.launch { drawerState.close() }
    }

    fun selectPanelTab(index: Int) {
        val clamped = index.coerceIn(0, JarvisTab.entries.lastIndex)
        val tab = JarvisTab.entries[clamped]
        panelTabIndex = clamped
        panelLevel = PANEL_LEVEL_TABS
        panelIndex = 0
        panelMenuGroup = ""
        manageSelection = emptySet()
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
            panelMenuGroup = ""
            manageSelection = emptySet()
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
        panelMenuGroup = ""
        manageSelection = emptySet()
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
        panelMenuGroup = ""
        manageSelection = emptySet()
        JarvisLog.i("UI panel focus level=$panelLevel index=$panelIndex")
    }

    fun openPanelGroupMenu(group: String) {
        val idx = panelGroups.indexOf(group)
        if (idx < 0) return
        panelMenuGroup = group
        panelLevel = PANEL_LEVEL_MENU
        panelIndex = 0
        manageSelection = emptySet()
        JarvisLog.i("UI panel menu open group=${JarvisLog.scrub(group)}")
    }

    fun cancelPanelMenu() {
        val group = panelMenuGroup
        panelLevel = PANEL_LEVEL_GROUPS
        val idx = panelGroups.indexOf(group)
        panelIndex = if (idx >= 0) idx else -1
        panelMenuGroup = ""
        JarvisLog.i("UI panel menu close index=$panelIndex")
    }

    fun enterPanelManage(group: String? = null) {
        if (panelTabKind == null) return
        panelLevel = PANEL_LEVEL_MANAGE
        panelMenuGroup = ""
        val selected = group?.trim().orEmpty()
        manageSelection = if (selected.isNotEmpty() && selected != ChannelFilters.ALL) {
            setOf(selected)
        } else {
            emptySet()
        }
        val groupIdx = if (selected.isNotEmpty()) panelAllGroups.indexOf(selected) else -1
        panelIndex = when {
            groupIdx >= 0 -> PANEL_MANAGE_ACTION_COUNT + groupIdx
            panelAllGroups.isNotEmpty() -> PANEL_MANAGE_ACTION_COUNT
            else -> 0
        }
        JarvisLog.i(
            "UI panel manage open hidden=${panelHiddenGroups.size} groups=${panelAllGroups.size} " +
                "selected=${manageSelection.size} index=$panelIndex"
        )
    }

    fun exitPanelManage() {
        panelLevel = PANEL_LEVEL_GROUPS
        panelIndex = -1
        manageSelection = emptySet()
        JarvisLog.i("UI panel manage exit")
    }

    fun toggleManageSelection(group: String) {
        val name = group.trim()
        if (name.isEmpty()) return
        manageSelection = if (name in manageSelection) {
            manageSelection - name
        } else {
            manageSelection + name
        }
        JarvisLog.i("UI panel manage selection count=${manageSelection.size}")
    }

    fun hideSelectedPanelGroups() {
        val kind = panelTabKind ?: return
        if (manageSelection.isEmpty()) return
        val count = manageSelection.size
        val names = (panelHiddenGroups + manageSelection).toList()
        viewModel.setHiddenGroups(kind, names)
        if (activeGroup.trim() in manageSelection) {
            activeGroup = ChannelFilters.ALL
        }
        manageSelection = emptySet()
        panelLevel = PANEL_LEVEL_GROUPS
        panelIndex = -1
        JarvisLog.i("UI panel hide selected count=$count")
    }

    fun showSelectedPanelGroups() {
        val kind = panelTabKind ?: return
        if (manageSelection.isEmpty()) return
        val count = manageSelection.size
        val names = (panelHiddenGroups - manageSelection).toList()
        viewModel.setHiddenGroups(kind, names)
        manageSelection = emptySet()
        panelLevel = PANEL_LEVEL_GROUPS
        panelIndex = -1
        JarvisLog.i("UI panel show selected count=$count")
    }

    fun togglePanelGroupHidden(group: String) {
        val kind = panelTabKind ?: return
        val name = group.trim()
        if (name.isEmpty() || name == ChannelFilters.ALL) return
        val wasHidden = name in panelHiddenGroups
        viewModel.toggleGroupHidden(kind, group)
        if (!wasHidden && activeGroup.trim() == name) {
            activeGroup = ChannelFilters.ALL
        }
        panelLevel = PANEL_LEVEL_GROUPS
        panelIndex = -1
        panelMenuGroup = ""
        manageSelection = emptySet()
        JarvisLog.i(
            "UI panel group visibility tab=${JarvisTab.entries[panelTabIndex].name} " +
                "hidden=${!wasHidden} group=${JarvisLog.scrub(group)}"
        )
    }

    fun hideAllPanelGroups() {
        val kind = panelTabKind ?: return
        viewModel.setHiddenGroups(kind, panelAllGroups)
        activeGroup = ChannelFilters.ALL
        manageSelection = emptySet()
        panelLevel = PANEL_LEVEL_GROUPS
        panelIndex = -1
        panelMenuGroup = ""
        JarvisLog.i("UI panel hide all groups count=${panelAllGroups.size}")
    }

    fun showAllPanelGroups() {
        val kind = panelTabKind ?: return
        viewModel.setHiddenGroups(kind, emptyList())
        manageSelection = emptySet()
        panelLevel = PANEL_LEVEL_GROUPS
        panelIndex = -1
        panelMenuGroup = ""
        JarvisLog.i("UI panel show all groups")
    }

    fun handlePanelMenuAction(action: PanelMenuAction) {
        val group = panelMenuGroup
        when (action) {
            PanelMenuAction.OPEN -> selectPanelGroup(group)
            PanelMenuAction.TOGGLE_HIDDEN -> togglePanelGroupHidden(group)
            PanelMenuAction.MULTI_SELECT -> enterPanelManage(group)
            PanelMenuAction.HIDE_ALL -> hideAllPanelGroups()
            PanelMenuAction.SHOW_ALL -> showAllPanelGroups()
            PanelMenuAction.CANCEL -> cancelPanelMenu()
        }
    }

    fun onPanelCenterPress() {
        when (panelLevel) {
            PANEL_LEVEL_TABS -> {
                val tab = JarvisTab.entries.getOrNull(panelTabIndex) ?: return
                if (tab.kind == null) {
                    activatePanelTab(panelTabIndex)
                } else if (panelGroups.isNotEmpty()) {
                    enterPanelGroups()
                }
            }
            PANEL_LEVEL_GROUPS -> {
                if (panelIndex == -1) {
                    enterPanelManage()
                } else {
                    val group = panelGroups.getOrNull(panelIndex)
                    if (group != null) openPanelGroupMenu(group)
                }
            }
            PANEL_LEVEL_MENU -> {
                val actions = panelMenuActions(panelMenuGroup)
                val action = actions.getOrNull(panelIndex)
                if (action != null) handlePanelMenuAction(action)
            }
            PANEL_LEVEL_MANAGE -> {
                when (panelIndex) {
                    0 -> exitPanelManage()
                    1 -> hideSelectedPanelGroups()
                    2 -> showSelectedPanelGroups()
                    3 -> hideAllPanelGroups()
                    4 -> showAllPanelGroups()
                    else -> {
                        val group = panelAllGroups.getOrNull(panelIndex - PANEL_MANAGE_ACTION_COUNT)
                        if (group != null) toggleManageSelection(group)
                    }
                }
            }
        }
    }

    fun onPanelCenterLongPress() {
        when (panelLevel) {
            PANEL_LEVEL_GROUPS -> {
                val group = panelGroups.getOrNull(panelIndex)
                if (group != null && group != ChannelFilters.ALL) {
                    enterPanelManage(group)
                }
            }
            PANEL_LEVEL_MANAGE -> {
                val group = panelAllGroups.getOrNull(panelIndex - PANEL_MANAGE_ACTION_COUNT)
                if (group != null) toggleManageSelection(group)
            }
        }
    }

    fun handleKey(event: KeyEvent): Boolean {
        if (panelOpen) {
            val centerKey = event.key == Key.DirectionCenter || event.key == Key.Enter
            if (centerKey) {
                when (event.type) {
                    KeyEventType.KeyDown -> {
                        if (!centerTracker.held) {
                            centerTracker.held = true
                            centerTracker.longFired = false
                            centerTracker.longJob?.cancel()
                            centerTracker.longJob = scope.launch {
                                delay(500)
                                if (centerTracker.held && !centerTracker.longFired) {
                                    centerTracker.longFired = true
                                    onPanelCenterLongPress()
                                }
                            }
                        }
                        return true
                    }

                    KeyEventType.KeyUp -> {
                        val fired = centerTracker.longFired
                        centerTracker.longJob?.cancel()
                        centerTracker.longJob = null
                        centerTracker.held = false
                        centerTracker.longFired = false
                        if (!fired) onPanelCenterPress()
                        return true
                    }

                    else -> return true
                }
            }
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
                    if (panelTabKind == null) {
                        activatePanelTab(panelTabIndex)
                    } else {
                        when (panelLevel) {
                            PANEL_LEVEL_TABS -> enterPanelGroups()
                            PANEL_LEVEL_GROUPS -> {
                                if (panelIndex < panelGroups.lastIndex) {
                                    panelIndex += 1
                                }
                                JarvisLog.i("UI panel focus level=$panelLevel index=$panelIndex")
                            }
                            PANEL_LEVEL_MENU -> {
                                val last = panelMenuActions(panelMenuGroup).lastIndex
                                if (panelIndex < last) panelIndex += 1
                                JarvisLog.i("UI panel focus level=$panelLevel index=$panelIndex")
                            }
                            PANEL_LEVEL_MANAGE -> {
                                val last = PANEL_MANAGE_ACTION_COUNT + panelAllGroups.size - 1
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
                            PANEL_LEVEL_MENU -> {
                                if (panelIndex > 0) panelIndex -= 1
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

                Key.Back, Key.Escape -> {
                    when (panelLevel) {
                        PANEL_LEVEL_MENU -> cancelPanelMenu()
                        PANEL_LEVEL_MANAGE -> exitPanelManage()
                        else -> closePanel()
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
            panelMenuGroup = ""
            manageSelection = emptySet()
            val tabKind = selectedTab.kind
            if (tabKind != null) {
                val base = ChannelFilters.forTab(
                    ui.source.channels,
                    tabKind,
                    ui.source.favorites,
                    hidden = ui.source.hiddenChannelIds,
                )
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
            centerTracker.cancel()
            runCatching { rootFocusRequester.requestFocus() }
        }
    }

    BackHandler(enabled = panelOpen) {
        when (panelLevel) {
            PANEL_LEVEL_MENU -> cancelPanelMenu()
            PANEL_LEVEL_MANAGE -> exitPanelManage()
            else -> closePanel()
        }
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
                            channels = ChannelVisibility.filterVisible(
                                ui.source.channels,
                                ui.source.hiddenChannelIds,
                            ),
                            favorites = ui.source.favorites,
                            historyCount = ui.source.history.size,
                            providerGroups = ui.source.providerGroups,
                            hiddenGroups = ui.source.hiddenGroups,
                            menuGroup = panelMenuGroup,
                            manageSelection = manageSelection,
                            onTabClick = { index -> onPanelTabClick(index) },
                            onGroupMenuClick = { group -> openPanelGroupMenu(group) },
                            onGroupLongClick = { group -> enterPanelManage(group) },
                            onManageClick = { enterPanelManage() },
                            onExitManage = { exitPanelManage() },
                            onToggleManageSelection = { group -> toggleManageSelection(group) },
                            onHideSelected = { hideSelectedPanelGroups() },
                            onShowSelected = { showSelectedPanelGroups() },
                            onHideAllGroups = { hideAllPanelGroups() },
                            onShowAllGroups = { showAllPanelGroups() },
                            onMenuAction = { action -> handlePanelMenuAction(action) },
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

                                JarvisTab.HISTORY -> stateHolder.SaveableStateProvider(selectedTab.name) {
                                    HistoryScreen(
                                        entries = ChannelVisibility.filterHistory(
                                            ui.source.history,
                                            ui.source.hiddenChannelIds,
                                        ),
                                        channels = ChannelVisibility.filterVisible(
                                            ui.source.channels,
                                            ui.source.hiddenChannelIds,
                                        ),
                                        onPlay = { channel ->
                                            viewModel.playChannel(channel)
                                            navController.navigate(ROUTE_PLAYER)
                                        },
                                        onResolveEpisode = { entry ->
                                            viewModel.resolveHistoryEpisode(entry)
                                        },
                                        onClear = { viewModel.clearHistory() },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }

                                else -> stateHolder.SaveableStateProvider(selectedTab.name) {
                                    ChannelListScreen(
                                        kind = selectedTab.kind,
                                        title = stringResource(selectedTab.titleRes),
                                        channels = ChannelVisibility.filterVisible(
                                            ui.source.channels,
                                            ui.source.hiddenChannelIds,
                                        ),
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
                                        onOpenSeries = { series ->
                                            viewModel.openSeries(series)
                                            navController.navigate(ROUTE_SERIES)
                                        },
                                        onOpenMenu = { openPanel() },
                                        onOpenGuide = if (selectedTab == JarvisTab.LIVE) {
                                            { navController.navigate(ROUTE_GUIDE) }
                                        } else {
                                            null
                                        },
                                        onSearchFocusChanged = { textInputFocused = it },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                        composable(ROUTE_SERIES) {
                            val series = ui.activeSeries
                            if (series != null) {
                                SeriesEpisodesScreen(
                                    series = series,
                                    loadEpisodes = viewModel::loadEpisodes,
                                    onPlay = { episode ->
                                        viewModel.playChannel(episode)
                                        navController.navigate(ROUTE_PLAYER)
                                    },
                                    onBack = { navController.popBackStack() },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                PlayerPlaceholder(
                                    channel = null,
                                    onBack = { navController.popBackStack() },
                                )
                            }
                        }
                        composable(ROUTE_GUIDE) {
                            TvGuideScreen(
                                channels = ChannelVisibility.filterVisible(
                                    ui.source.channels,
                                    ui.source.hiddenChannelIds,
                                ),
                                favorites = ui.source.favorites,
                                providerGroups = ui.source.providerGroups,
                                hiddenGroups = ui.source.hiddenGroups,
                                activeGroup = activeGroup,
                                activeChannelId = ui.activeChannel?.id,
                                initialFocusId = guideFocusId,
                                history = ChannelVisibility.filterHistory(
                                    ui.source.history,
                                    ui.source.hiddenChannelIds,
                                ),
                                epg = ui.epg,
                                onRequestEpg = viewModel::ensureEpg,
                                onGroupSelected = { group ->
                                    activeGroup = group
                                    JarvisLog.i("UI guide group=${JarvisLog.scrub(group)}")
                                },
                                onFocusChanged = { id -> guideFocusId = id },
                                onPlay = { channel ->
                                    viewModel.playChannel(channel)
                                    navController.navigate(ROUTE_PLAYER)
                                },
                                onBack = { navController.popBackStack() },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        composable(ROUTE_PLAYER) {
                            val channel = ui.activeChannel
                            if (channel != null) {
                                PlayerScreen(
                                    viewModel = viewModel,
                                    channel = channel,
                                    onBack = { navController.popBackStack() },
                                    zapTargets = playerZapChannels.map {
                                        PlaybackTarget(ui.source.currentListId, it)
                                    },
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
            text = stringResource(R.string.shell_player_title),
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
            val uncategorized = stringResource(R.string.shell_player_uncategorized)
            val group = channel.group?.trim()?.takeIf { it.isNotBlank() } ?: uncategorized
            Text(
                text = stringResource(R.string.shell_player_meta, group, channel.kind.name),
                color = JarvisColors.textDim,
                fontFamily = JarvisFontFamily,
                fontSize = 12.sp,
                letterSpacing = 1.sp,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.shell_player_none),
            color = JarvisColors.textMuted,
            fontFamily = JarvisFontFamily,
            fontSize = 11.sp,
            letterSpacing = 1.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        FocusableButton(onClick = onBack) {
            Text(
                text = stringResource(R.string.shell_player_back),
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 13.sp,
                letterSpacing = 1.sp,
            )
        }
    }
}
