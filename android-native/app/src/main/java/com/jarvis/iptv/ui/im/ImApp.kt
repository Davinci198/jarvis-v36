package com.jarvis.iptv.ui.im

import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.iptv.R
import com.jarvis.iptv.data.deeplink.JarvisShortcuts
import com.jarvis.iptv.data.epg.EpgReminderScheduler
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelRef
import com.jarvis.iptv.data.model.PlaybackTarget
import com.jarvis.iptv.data.model.ResolvedCategoryEntry
import com.jarvis.iptv.data.model.SeriesResume
import com.jarvis.iptv.data.profiles.ProfileManager
import com.jarvis.iptv.data.settings.ParentalControl
import com.jarvis.iptv.ui.JarvisViewModel
import com.jarvis.iptv.ui.channels.ChannelFilters
import com.jarvis.iptv.ui.player.MultiScreenScreen
import com.jarvis.iptv.ui.player.PlayerChannels
import com.jarvis.iptv.ui.player.PlayerExitRoute
import com.jarvis.iptv.ui.player.PlayerScreen
import com.jarvis.iptv.util.AppMessages
import com.jarvis.iptv.util.JarvisLog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TOAST_MS = 2600L

private enum class CategoryNameMode { CREATE, RENAME }

private data class CategoryNameRequest(
    val mode: CategoryNameMode,
    val initialName: String = "",
    val categoryId: String? = null,
    val initialRef: ChannelRef? = null,
    val resumeMenu: ChannelMenuTarget? = null,
)

@Composable
fun ImApp(viewModel: JarvisViewModel) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    if (ui.profileLocked) {
        val lockedProfile = ui.profiles.firstOrNull { it.id == ui.activeProfileId }
        val lockedName = if (lockedProfile == null ||
            (lockedProfile.id == ProfileManager.DEFAULT_PROFILE_ID &&
                lockedProfile.name == ProfileManager.DEFAULT_PROFILE_NAME)
        ) {
            stringResource(R.string.im_profiles_default_name)
        } else {
            lockedProfile.name
        }
        ImProfileLockScreen(profileName = lockedName, onUnlock = viewModel::unlockActiveProfile)
        return
    }
    val scope = rememberCoroutineScope()
    var routeName by rememberSaveable { mutableStateOf(ImRoute.LIVE.name) }
    val route = ImRoute.entries.firstOrNull { it.name == routeName } ?: ImRoute.LIVE
    val currentSelection = ui.settings.groupSelectionFor(ui.source.currentListId)
    val activeGroup = when (route) {
        ImRoute.LIVE -> currentSelection.live
        ImRoute.MOVIES -> currentSelection.movies
        ImRoute.SERIES -> currentSelection.series
        else -> ""
    }.ifBlank { ChannelFilters.ALL }
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var detailChannel by remember { mutableStateOf<Channel?>(null) }
    var seriesDetail by remember { mutableStateOf<Channel?>(null) }
    var quickSeries by remember { mutableStateOf<Channel?>(null) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var consumedPlayRequest by rememberSaveable { mutableStateOf(0L) }
    var settingsUnlockedHash by remember { mutableStateOf<String?>(null) }
    var settingsPinOpen by rememberSaveable { mutableStateOf(false) }
    var selectedCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryReturnRouteName by rememberSaveable { mutableStateOf(ImRoute.LIVE.name) }
    var categoryManageOpen by rememberSaveable { mutableStateOf(false) }
    var categoryNameRequest by remember { mutableStateOf<CategoryNameRequest?>(null) }
    var categoryNameError by remember { mutableStateOf<String?>(null) }
    var channelMenuTarget by remember { mutableStateOf<ChannelMenuTarget?>(null) }
    var channelMenuStage by remember { mutableStateOf(ImChannelMenuStage.MENU) }
    val appContext = LocalContext.current

    LaunchedEffect(route) {
        if (route != ImRoute.SETTINGS) settingsUnlockedHash = null
    }

    val showingPlayer = playerOpen && ui.activeChannel != null
    val routeKind = when (route) {
        ImRoute.LIVE -> ChannelKind.LIVE
        ImRoute.MOVIES -> ChannelKind.VOD
        ImRoute.SERIES -> ChannelKind.SERIES
        else -> null
    }
    val isFavoritesRoute = route == ImRoute.FAVORITES
    val playerScopeCategoryId = if (route == ImRoute.CATEGORY) selectedCategoryId else null
    val playerZapTargets = remember(
        ui.source.channels,
        ui.source.favorites,
        ui.source.hiddenChannelIds,
        ui.activeChannel,
        ui.activeSeriesEpisodes,
        routeKind,
        isFavoritesRoute,
        activeGroup,
        ui.activeListId,
        route,
        selectedCategoryId,
        ui.resolvedCategories,
    ) {
        val active = ui.activeChannel ?: return@remember emptyList<PlaybackTarget>()
        if (route == ImRoute.CATEGORY) {
            ui.resolvedCategories.firstOrNull { it.id == selectedCategoryId }
                ?.entries
                ?.mapNotNull { entry ->
                    val entryChannel = entry.channel
                    if (entry.providerActive && entryChannel != null) {
                        PlaybackTarget(entry.listId, entryChannel)
                    } else {
                        null
                    }
                }
                .orEmpty()
        } else {
            PlayerChannels.forPlayer(
                allChannels = ui.source.channels,
                favorites = ui.source.favorites,
                activeChannel = active,
                activeTabKind = routeKind,
                isFavoritesTab = isFavoritesRoute,
                activeGroup = activeGroup,
                seriesEpisodes = ui.activeSeriesEpisodes,
                hiddenChannelIds = ui.source.hiddenChannelIds,
            ).map { PlaybackTarget(ui.activeListId, it) }
        }
    }
    val playlistName = ui.draft.listName.trim().ifEmpty {
        ui.source.savedLists.firstOrNull { it.id == ui.source.currentListId }?.name
            ?: ui.source.source?.let { ImFormat.sourceLabel(it) }
            ?: stringResource(R.string.im_menu_no_playlist)
    }
    val toastMessage = ui.draft.toast

    LaunchedEffect(playerOpen, ui.activeChannel) {
        if (playerOpen && ui.activeChannel == null) playerOpen = false
    }
    LaunchedEffect(ui.playRequestNonce) {
        if (ui.playRequestNonce > consumedPlayRequest) {
            consumedPlayRequest = ui.playRequestNonce
            if (ui.activeChannel != null) playerOpen = true
        }
    }
    LaunchedEffect(route, selectedCategoryId, ui.source.customCategories, ui.source.hydrated) {
        if (route == ImRoute.CATEGORY && ui.source.hydrated) {
            val categoryId = selectedCategoryId
            if (categoryId == null || ui.source.customCategories.none { it.id == categoryId }) {
                selectedCategoryId = null
                val backRoute = ImRoute.entries.firstOrNull { it.name == categoryReturnRouteName }
                    ?.takeIf { it != ImRoute.CATEGORY }
                    ?: ImRoute.LIVE
                routeName = backRoute.name
            }
        }
    }
    LaunchedEffect(ui.settings.reminders, ui.settings.autoSwitchOnReminder) {
        EpgReminderScheduler.sync(
            context = appContext,
            reminders = ui.settings.reminders,
            autoSwitchOnReminder = ui.settings.autoSwitchOnReminder,
        )
    }
    LaunchedEffect(categoryNameRequest) {
        categoryNameError = null
    }
    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(TOAST_MS)
            viewModel.consumeToast()
        }
    }

    fun openDetails(channel: Channel) {
        if (channel.kind == ChannelKind.SERIES) seriesDetail = channel else detailChannel = channel
    }

    fun play(channel: Channel) {
        quickSeries = null
        viewModel.playChannel(channel)
        playerOpen = true
    }

    fun playFromProvider(channel: Channel, listId: String?) {
        if (listId == null || listId == ui.source.currentListId) {
            play(channel)
            return
        }
        quickSeries = null
        viewModel.playTarget(PlaybackTarget(listId, channel)) {
            playerOpen = true
        }
    }

    fun openDetailsFromProvider(channel: Channel, listId: String?) {
        if (listId == null || listId == ui.source.currentListId) {
            openDetails(channel)
            return
        }
        viewModel.withProvider(listId) {
            openDetails(channel)
        }
    }

    fun selectGroup(group: String) {
        val normalized = if (group == ChannelFilters.ALL) "" else group
        val currentListId = ui.source.currentListId
        val currentSelection = ui.settings.groupSelectionFor(currentListId)
        val updated = when (route) {
            ImRoute.LIVE -> currentSelection.copy(live = normalized)
            ImRoute.MOVIES -> currentSelection.copy(movies = normalized)
            ImRoute.SERIES -> currentSelection.copy(series = normalized)
            else -> currentSelection
        }
        viewModel.updateSettings { it.withGroupSelection(currentListId, updated) }
    }

    fun updateGroupSelectionForKind(kind: ChannelKind, group: String) {
        val normalized = if (group == ChannelFilters.ALL) "" else group
        val currentListId = ui.source.currentListId
        val currentSelection = ui.settings.groupSelectionFor(currentListId)
        val updated = when (kind) {
            ChannelKind.LIVE -> currentSelection.copy(live = normalized)
            ChannelKind.VOD -> currentSelection.copy(movies = normalized)
            ChannelKind.SERIES -> currentSelection.copy(series = normalized)
        }
        viewModel.updateSettings { it.withGroupSelection(currentListId, updated) }
        val targetRoute = when (kind) {
            ChannelKind.LIVE -> ImRoute.LIVE
            ChannelKind.VOD -> ImRoute.MOVIES
            ChannelKind.SERIES -> ImRoute.SERIES
        }
        if (route != targetRoute) {
            detailChannel = null
            seriesDetail = null
            quickSeries = null
            routeName = targetRoute.name
        }
    }

    fun switchRoute(target: ImRoute) {
        quickSeries = null
        if (target != ImRoute.CATEGORY) selectedCategoryId = null
        if (target != route) {
            routeName = target.name
        }
    }

    fun exitPlayerTo(target: ImRoute) {
        viewModel.stopMultiScreen()
        playerOpen = false
        detailChannel = null
        seriesDetail = null
        quickSeries = null
        if (target != ImRoute.CATEGORY) selectedCategoryId = null
        routeName = target.name
        JarvisLog.i("UI player exit to route=${target.name}")
    }

    fun openCategory(categoryId: String) {
        if (route != ImRoute.CATEGORY) {
            categoryReturnRouteName = route.name
        }
        selectedCategoryId = categoryId
        detailChannel = null
        seriesDetail = null
        quickSeries = null
        routeName = ImRoute.CATEGORY.name
    }

    fun openChannelMenu(
        channel: Channel,
        listId: String,
        categoryId: String? = null,
        openCategories: Boolean = false,
        refListId: String? = null,
    ) {
        channelMenuStage = if (openCategories) ImChannelMenuStage.CATEGORIES else ImChannelMenuStage.MENU
        channelMenuTarget = ChannelMenuTarget(
            channel = channel,
            listId = listId,
            categoryId = categoryId,
            refListId = refListId,
        )
    }

    fun openEntry(entry: ResolvedCategoryEntry) {
        val channel = entry.channel
        if (channel == null || !entry.providerActive) {
            viewModel.playCategoryEntry(entry)
            return
        }
        if (channel.kind == ChannelKind.LIVE) {
            viewModel.playCategoryEntry(entry) {
                playerOpen = true
            }
        } else {
            viewModel.withProvider(entry.listId) {
                openDetails(channel)
            }
        }
    }

    fun openMenu() {
        menuOpen = true
    }

    BackHandler(enabled = true) {
        val categoryReturnRoute = ImRoute.entries.firstOrNull { it.name == categoryReturnRouteName }
        when (
            val action = ImBackNavigation.decide(
                menuOpen = menuOpen,
                showingPlayer = showingPlayer,
                multiScreenActive = ui.multiScreenTarget != null,
                settingsPinOpen = settingsPinOpen,
                quickSeriesOpen = quickSeries != null,
                detailOpen = detailChannel != null,
                seriesDetailOpen = seriesDetail != null,
                route = route,
                categoryReturnRoute = categoryReturnRoute,
            )
        ) {
            ImBackAction.CloseMenu -> menuOpen = false
            ImBackAction.ClosePlayer -> playerOpen = false
            ImBackAction.StopMultiScreen -> viewModel.stopMultiScreen()
            ImBackAction.CloseSettingsPin -> settingsPinOpen = false
            ImBackAction.CloseQuickSeries -> quickSeries = null
            ImBackAction.CloseDetail -> detailChannel = null
            ImBackAction.CloseSeriesDetail -> seriesDetail = null
            is ImBackAction.Navigate -> {
                selectedCategoryId = null
                routeName = action.route.name
            }

            ImBackAction.OpenMenu -> menuOpen = true
        }
    }

    CompositionLocalProvider(LocalDisplayMode provides ui.settings.displayMode) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ImColors.Bg)
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (
                    native.keyCode == KeyEvent.KEYCODE_MENU &&
                    native.action == KeyEvent.ACTION_DOWN &&
                    !menuOpen &&
                    !showingPlayer
                ) {
                    menuOpen = true
                    true
                } else {
                    false
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (showingPlayer) Modifier
                    else Modifier.windowInsetsPadding(WindowInsets.systemBars)
                ),
        ) {
            when {
                showingPlayer -> {
                    val channel = ui.activeChannel
                    val multiTarget = ui.multiScreenTarget
                    if (channel != null) {
                        if (multiTarget != null) {
                            MultiScreenScreen(
                                viewModel = viewModel,
                                primaryTarget = PlaybackTarget(ui.activeListId, channel),
                                secondaryTarget = multiTarget,
                                onBack = { viewModel.stopMultiScreen() },
                            )
                        } else {
                            PlayerScreen(
                                viewModel = viewModel,
                                channel = channel,
                                onBack = {
                                    viewModel.stopMultiScreen()
                                    playerOpen = false
                                },
                                zapTargets = playerZapTargets,
                                scopeCategoryId = playerScopeCategoryId,
                                onOpenChannelMenu = { targetChannel, listId, openCategories ->
                                    openChannelMenu(
                                        channel = targetChannel,
                                        listId = listId,
                                        openCategories = openCategories,
                                    )
                                },
                                onExitToRoute = { target ->
                                    exitPlayerTo(
                                        when (target) {
                                            PlayerExitRoute.LIVE -> ImRoute.LIVE
                                            PlayerExitRoute.MOVIES -> ImRoute.MOVIES
                                            PlayerExitRoute.SERIES -> ImRoute.SERIES
                                        },
                                    )
                                },
                            )
                        }
                    }
                }

                seriesDetail != null -> {
                    val series = seriesDetail
                    if (series != null) {
                        ImSeriesDetailScreen(
                            series = series,
                            favorite = series.id in ui.source.favorites,
                            loadEpisodes = viewModel::loadEpisodes,
                            onToggleFavorite = { viewModel.toggleFavoriteChannel(series) },
                            onPlay = { channel -> play(channel) },
                            onBack = { seriesDetail = null },
                            onOpenMenu = { openMenu() },
                            modifier = Modifier.fillMaxSize(),
                            hiddenChannelIds = ui.source.hiddenChannelIds,
                            loadMetadata = viewModel::loadOmdbMetadata,
                            resumeTarget = SeriesResume.lastWatched(ui.source.history, series),
                        )
                    }
                }

                detailChannel != null -> {
                    val channel = detailChannel
                    if (channel != null) {
                        ImChannelDetailScreen(
                            channel = channel,
                            favorite = channel.id in ui.source.favorites,
                            onToggleFavorite = { viewModel.toggleFavoriteChannel(channel) },
                            onPlay = { play(channel) },
                            onBack = { detailChannel = null },
                            onOpenMenu = { openMenu() },
                            modifier = Modifier.fillMaxSize(),
                            loadMetadata = viewModel::loadOmdbMetadata,
                        )
                    }
                }

                route == ImRoute.HOME -> ImHomeScreen(
                    ui = ui,
                    onOpenMenu = { openMenu() },
                    onPlay = { channel -> play(channel) },
                    onResolveEpisode = { entry -> viewModel.resolveHistoryEpisode(entry) },
                    modifier = Modifier.fillMaxSize(),
                )

                route == ImRoute.LIVE -> ImLiveTvScreen(
                    ui = ui,
                    activeGroup = activeGroup,
                    onGroupSelected = { group -> selectGroup(group) },
                    onOpenMenu = { openMenu() },
                    onOpenSearch = { routeName = ImRoute.SEARCH.name },
                    onOpenPlaylists = { routeName = ImRoute.PLAYLISTS.name },
                    onOpenRoute = { target -> switchRoute(target) },
                    onSelectProvider = viewModel::selectProvider,
                    onRequestEpg = { channel -> viewModel.ensureEpg(channel) },
                    onToggleFavorite = viewModel::toggleFavorite,
                    onToggleGroupHidden = viewModel::toggleGroupHidden,
                    onSetHiddenGroups = viewModel::setHiddenGroups,
                    onSelectGroupKind = { kind, group -> updateGroupSelectionForKind(kind, group) },
                    onOpenCategory = { categoryId -> openCategory(categoryId) },
                    onCreateCategory = { categoryNameRequest = CategoryNameRequest(mode = CategoryNameMode.CREATE) },
                    onOpenChannelMenu = { channel ->
                        openChannelMenu(channel, ui.source.currentListId.orEmpty())
                    },
                    onToggleReminder = { channel, program -> viewModel.toggleReminder(channel, program) },
                    onPlay = { channel -> play(channel) },
                    modifier = Modifier.fillMaxSize(),
                )

                route == ImRoute.GUIDE -> ImGuideScreen(
                    ui = ui,
                    onOpenMenu = { openMenu() },
                    onOpenPlaylists = { routeName = ImRoute.PLAYLISTS.name },
                    onRequestEpg = { channel -> viewModel.ensureEpg(channel) },
                    onPlay = { channel -> play(channel) },
                    modifier = Modifier.fillMaxSize(),
                )

                route == ImRoute.MOVIES -> ImBrowseScreen(
                    kind = ChannelKind.VOD,
                    ui = ui,
                    activeGroup = activeGroup,
                    onGroupSelected = { group -> selectGroup(group) },
                    onSelectGroupKind = { kind, group -> updateGroupSelectionForKind(kind, group) },
                    onOpenCategory = { categoryId -> openCategory(categoryId) },
                    onCreateCategory = { categoryNameRequest = CategoryNameRequest(mode = CategoryNameMode.CREATE) },
                    onOpenMenu = { openMenu() },
                    onOpenSearch = { routeName = ImRoute.SEARCH.name },
                    onOpenPlaylists = { routeName = ImRoute.PLAYLISTS.name },
                    onToggleGroupHidden = viewModel::toggleGroupHidden,
                    onSetHiddenGroups = viewModel::setHiddenGroups,
                    onOpenChannelMenu = { channel ->
                        openChannelMenu(channel, ui.source.currentListId.orEmpty())
                    },
                    onOpenDetails = { channel -> openDetails(channel) },
                    onPlay = { channel -> play(channel) },
                    onOpenRoute = { target -> switchRoute(target) },
                    onSelectProvider = viewModel::selectProvider,
                    modifier = Modifier.fillMaxSize(),
                )

                route == ImRoute.SERIES -> ImBrowseScreen(
                    kind = ChannelKind.SERIES,
                    ui = ui,
                    activeGroup = activeGroup,
                    onGroupSelected = { group -> selectGroup(group) },
                    onSelectGroupKind = { kind, group -> updateGroupSelectionForKind(kind, group) },
                    onOpenCategory = { categoryId -> openCategory(categoryId) },
                    onCreateCategory = { categoryNameRequest = CategoryNameRequest(mode = CategoryNameMode.CREATE) },
                    onOpenMenu = { openMenu() },
                    onOpenSearch = { routeName = ImRoute.SEARCH.name },
                    onOpenPlaylists = { routeName = ImRoute.PLAYLISTS.name },
                    onToggleGroupHidden = viewModel::toggleGroupHidden,
                    onSetHiddenGroups = viewModel::setHiddenGroups,
                    onOpenChannelMenu = { channel ->
                        openChannelMenu(channel, ui.source.currentListId.orEmpty())
                    },
                    onOpenDetails = { channel -> openDetails(channel) },
                    onPlay = { channel -> play(channel) },
                    onOpenRoute = { target -> switchRoute(target) },
                    onSelectProvider = viewModel::selectProvider,
                    onOpenSeriesSeasons = { channel -> quickSeries = channel },
                    loadEpisodes = viewModel::loadEpisodes,
                    overlayOpen = quickSeries != null,
                    modifier = Modifier.fillMaxSize(),
                )

                route == ImRoute.FAVORITES -> ImBrowseScreen(
                    kind = null,
                    ui = ui,
                    activeGroup = activeGroup,
                    onGroupSelected = { group -> selectGroup(group) },
                    onSelectGroupKind = { kind, group -> updateGroupSelectionForKind(kind, group) },
                    onOpenCategory = { categoryId -> openCategory(categoryId) },
                    onCreateCategory = { categoryNameRequest = CategoryNameRequest(mode = CategoryNameMode.CREATE) },
                    onOpenMenu = { openMenu() },
                    onOpenSearch = { routeName = ImRoute.SEARCH.name },
                    onOpenPlaylists = { routeName = ImRoute.PLAYLISTS.name },
                    onToggleGroupHidden = viewModel::toggleGroupHidden,
                    onSetHiddenGroups = viewModel::setHiddenGroups,
                    onOpenChannelMenu = { channel ->
                        openChannelMenu(channel, ui.source.currentListId.orEmpty())
                    },
                    onOpenDetails = { channel -> openDetails(channel) },
                    onPlay = { channel -> play(channel) },
                    onOpenRoute = { target -> switchRoute(target) },
                    onSelectProvider = viewModel::selectProvider,
                    modifier = Modifier.fillMaxSize(),
                )

                route == ImRoute.HISTORY -> ImHistoryScreen(
                    ui = ui,
                    onOpenMenu = { openMenu() },
                    onPlay = { channel -> play(channel) },
                    onResolveEpisode = { entry -> viewModel.resolveHistoryEpisode(entry) },
                    onClear = { viewModel.clearHistory() },
                    modifier = Modifier.fillMaxSize(),
                )

                route == ImRoute.HIDDEN -> ImHiddenChannelsScreen(
                    ui = ui,
                    onOpenMenu = { openMenu() },
                    onRestoreAll = viewModel::clearHiddenChannels,
                    onRestore = viewModel::toggleHiddenChannel,
                    modifier = Modifier.fillMaxSize(),
                )

                route == ImRoute.SEARCH -> ImSearchScreen(
                    ui = ui,
                    onOpenMenu = { openMenu() },
                    onOpenDetails = { channel, listId -> openDetailsFromProvider(channel, listId) },
                    onPlay = { channel, listId -> playFromProvider(channel, listId) },
                    onRequestEpg = { viewModel.ensureEpg(null) },
                    onSearchRemote = viewModel::searchRemote,
                    onClearRemoteSearch = viewModel::clearRemoteSearch,
                    modifier = Modifier.fillMaxSize(),
                )

                route == ImRoute.PLAYLISTS -> ImPlaylistsScreen(
                    ui = ui,
                    viewModel = viewModel,
                    onOpenMenu = { openMenu() },
                    modifier = Modifier.fillMaxSize(),
                )

                route == ImRoute.SETTINGS -> ImSettingsScreen(
                    ui = ui,
                    viewModel = viewModel,
                    onOpenMenu = { openMenu() },
                    modifier = Modifier.fillMaxSize(),
                )

                route == ImRoute.CATEGORY -> {
                    val categoryId = selectedCategoryId
                    val resolvedCategory = ui.resolvedCategories.firstOrNull { it.id == categoryId }
                    val rawCategory = ui.source.customCategories.firstOrNull { it.id == categoryId }
                    ImCategoryScreen(
                        category = resolvedCategory,
                        categoryName = rawCategory?.name ?: resolvedCategory?.name.orEmpty(),
                        onOpenMenu = { openMenu() },
                        onManage = { categoryManageOpen = true },
                        onEntryClick = { entry -> openEntry(entry) },
                        onEntryLongClick = { entry ->
                            val entryChannel = entry.channel
                            if (entryChannel != null) {
                                openChannelMenu(
                                    channel = entryChannel,
                                    listId = entry.listId,
                                    categoryId = categoryId,
                                    refListId = entry.refListId,
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        val quick = quickSeries
        if (quick != null && route == ImRoute.SERIES && !showingPlayer && seriesDetail == null && detailChannel == null) {
            ImSeriesSeasonsPanel(
                series = quick,
                loadEpisodes = viewModel::loadEpisodes,
                onPlay = { channel -> play(channel) },
                onDismiss = { quickSeries = null },
                hiddenChannelIds = ui.source.hiddenChannelIds,
                resumeTarget = SeriesResume.lastWatched(ui.source.history, quick),
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars),
            )
        }

        if (menuOpen) {
            ImSideMenu(
                currentRoute = route,
                playlistName = playlistName,
                onSelectRoute = { selected ->
                    menuOpen = false
                    detailChannel = null
                    seriesDetail = null
                    quickSeries = null
                    if (selected != ImRoute.CATEGORY) selectedCategoryId = null
                    val settingsLocked = selected == ImRoute.SETTINGS &&
                        ui.settings.parentalLockEnabled &&
                        !ui.settings.parentalPinHash.isNullOrBlank() &&
                        settingsUnlockedHash != ui.settings.parentalPinHash
                    if (settingsLocked) {
                        settingsPinOpen = true
                    } else if (selected != route) {
                        routeName = selected.name
                    }
                },
                onUpdatePlaylist = {
                    menuOpen = false
                    detailChannel = null
                    seriesDetail = null
                    quickSeries = null
                    selectedCategoryId = null
                    if (ui.source.source == null || !ui.draft.formReady) {
                        routeName = ImRoute.PLAYLISTS.name
                    } else {
                        routeName = ImRoute.LIVE.name
                        viewModel.refreshPlaylist()
                    }
                },
                onDismiss = { menuOpen = false },
            )
        }

        toastMessage?.let { message ->
            ImToast(
                message = message,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            )
        }

        if (categoryManageOpen) {
            ImCategoryManageDialog(
                categories = ui.source.customCategories,
                counts = ui.resolvedCategories.associate { it.id to it.entries.size },
                onRename = { category ->
                    categoryManageOpen = false
                    categoryNameRequest = CategoryNameRequest(
                        mode = CategoryNameMode.RENAME,
                        initialName = category.name,
                        categoryId = category.id,
                    )
                },
                onDelete = { categoryId ->
                    categoryManageOpen = false
                    scope.launch { viewModel.deleteCategory(categoryId) }
                },
                onCreate = {
                    categoryManageOpen = false
                    categoryNameRequest = CategoryNameRequest(mode = CategoryNameMode.CREATE)
                },
                onDismiss = { categoryManageOpen = false },
            )
        }

        val nameRequest = categoryNameRequest
        if (nameRequest != null) {
            ImCategoryNameDialog(
                title = stringResource(
                    if (nameRequest.mode == CategoryNameMode.RENAME) {
                        R.string.im_category_rename_title
                    } else {
                        R.string.im_category_new_title
                    },
                ),
                initialName = nameRequest.initialName,
                confirmLabel = stringResource(R.string.im_category_save),
                errorMessage = categoryNameError,
                onConfirm = { name ->
                    scope.launch {
                        val result: Result<Unit> = if (nameRequest.mode == CategoryNameMode.RENAME) {
                            val categoryId = nameRequest.categoryId
                            if (categoryId != null) {
                                viewModel.renameCategory(categoryId, name)
                            } else {
                                Result.failure<Unit>(IllegalStateException("Missing category id"))
                            }
                        } else {
                            viewModel.createCategory(name, nameRequest.initialRef)
                        }
                        if (result.isSuccess) {
                            categoryNameError = null
                            categoryNameRequest = null
                            val resume = nameRequest.resumeMenu
                            if (resume != null) {
                                channelMenuStage = ImChannelMenuStage.CATEGORIES
                                channelMenuTarget = resume
                            }
                        } else {
                            categoryNameError = result.exceptionOrNull()?.message
                                ?: AppMessages.t(
                                    "The category could not be saved.",
                                    "Categoria nu a putut fi salvată.",
                                )
                        }
                    }
                },
                onDismiss = {
                    categoryNameRequest = null
                    val resume = nameRequest.resumeMenu
                    if (resume != null) {
                        channelMenuStage = ImChannelMenuStage.CATEGORIES
                        channelMenuTarget = resume
                    }
                },
            )
        }

        val menuTarget = channelMenuTarget
        if (menuTarget != null) {
            ImChannelMenuDialog(
                target = menuTarget,
                ui = ui,
                stage = channelMenuStage,
                onStageChange = { channelMenuStage = it },
                onToggleFavorite = {
                    if (menuTarget.listId == ui.source.currentListId) {
                        viewModel.toggleFavoriteChannel(menuTarget.channel)
                    }
                    channelMenuTarget = null
                },
                onAddShortcut = {
                    val added = JarvisShortcuts.addChannelShortcut(
                        appContext,
                        menuTarget.channel,
                        menuTarget.listId,
                    )
                    Toast.makeText(
                        appContext,
                        appContext.getString(
                            if (added) R.string.im_shortcut_added else R.string.im_shortcut_unsupported,
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                    channelMenuTarget = null
                },
                onHide = {
                    if (menuTarget.listId == ui.source.currentListId) {
                        viewModel.toggleHiddenChannel(menuTarget.channel.id)
                    }
                    channelMenuTarget = null
                },
                onToggleCategory = { categoryId ->
                    val refListId = menuTarget.refListId
                    val hasStoredRef = refListId != null && refListId != menuTarget.listId &&
                        ui.source.customCategories.firstOrNull { it.id == categoryId }?.entries?.any {
                            it.listId == refListId && it.channelId == menuTarget.channel.id
                        } == true
                    val toggleListId = if (hasStoredRef && refListId != null) {
                        refListId
                    } else {
                        menuTarget.listId
                    }
                    viewModel.toggleChannelInCategory(
                        categoryId,
                        toggleListId,
                        menuTarget.channel.id,
                    )
                },
                onCreateCategory = {
                    channelMenuTarget = null
                    categoryNameRequest = CategoryNameRequest(
                        mode = CategoryNameMode.CREATE,
                        initialRef = ChannelRef(menuTarget.listId, menuTarget.channel.id),
                        resumeMenu = menuTarget,
                    )
                },
                onRemoveFromCategory = {
                    val categoryId = menuTarget.categoryId
                    if (categoryId != null) {
                        viewModel.removeChannelFromCategory(
                            categoryId,
                            menuTarget.refListId ?: menuTarget.listId,
                            menuTarget.channel.id,
                        )
                    }
                    channelMenuTarget = null
                },
                onDismiss = { channelMenuTarget = null },
            )
        }

        if (settingsPinOpen) {
            ImPinDialog(
                title = stringResource(R.string.im_parental_locked_title),
                hint = stringResource(R.string.im_parental_locked_hint),
                onPin = { pin ->
                    if (ParentalControl.verifyPin(pin, ui.settings.parentalPinHash)) {
                        settingsUnlockedHash = ui.settings.parentalPinHash
                        settingsPinOpen = false
                        routeName = ImRoute.SETTINGS.name
                        true
                    } else {
                        false
                    }
                },
                onDismiss = { settingsPinOpen = false },
            )
        }
    }
    }
}
