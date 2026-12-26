package com.jarvis.iptv.ui.im

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.jarvis.iptv.data.epg.EpgReminderScheduler
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.settings.ParentalControl
import com.jarvis.iptv.ui.JarvisViewModel
import com.jarvis.iptv.ui.channels.ChannelFilters
import com.jarvis.iptv.ui.player.PlayerChannels
import com.jarvis.iptv.ui.player.PlayerScreen
import kotlinx.coroutines.delay

private const val TOAST_MS = 2600L

@Composable
fun ImApp(viewModel: JarvisViewModel) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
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
    var settingsUnlocked by rememberSaveable { mutableStateOf(false) }
    var settingsPinOpen by rememberSaveable { mutableStateOf(false) }
    val appContext = LocalContext.current

    val showingPlayer = playerOpen && ui.activeChannel != null
    val routeKind = when (route) {
        ImRoute.LIVE -> ChannelKind.LIVE
        ImRoute.MOVIES -> ChannelKind.VOD
        ImRoute.SERIES -> ChannelKind.SERIES
        else -> null
    }
    val isFavoritesRoute = route == ImRoute.FAVORITES
    val playerZapChannels = remember(
        ui.source.channels,
        ui.source.favorites,
        ui.activeChannel,
        ui.activeSeriesEpisodes,
        routeKind,
        isFavoritesRoute,
        activeGroup,
    ) {
        val active = ui.activeChannel ?: return@remember emptyList<Channel>()
        PlayerChannels.forPlayer(
            allChannels = ui.source.channels,
            favorites = ui.source.favorites,
            activeChannel = active,
            activeTabKind = routeKind,
            isFavoritesTab = isFavoritesRoute,
            activeGroup = activeGroup,
            seriesEpisodes = ui.activeSeriesEpisodes,
        )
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
    LaunchedEffect(ui.settings.reminders) {
        EpgReminderScheduler.sync(appContext, ui.settings.reminders)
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

    fun switchRoute(target: ImRoute) {
        quickSeries = null
        if (target != route) {
            routeName = target.name
        }
    }

    fun openMenu() {
        menuOpen = true
    }

    BackHandler(
        enabled = menuOpen || showingPlayer || detailChannel != null ||
            seriesDetail != null || quickSeries != null || route != ImRoute.LIVE ||
            settingsPinOpen,
    ) {
        when {
            menuOpen -> menuOpen = false
            showingPlayer -> playerOpen = false
            settingsPinOpen -> settingsPinOpen = false
            quickSeries != null -> quickSeries = null
            detailChannel != null -> detailChannel = null
            seriesDetail != null -> seriesDetail = null
            route != ImRoute.LIVE -> {
                routeName = ImRoute.LIVE.name
            }
        }
    }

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
                if (channel != null) {
                    PlayerScreen(
                        viewModel = viewModel,
                        channel = channel,
                        onBack = { playerOpen = false },
                        zapChannels = playerZapChannels,
                    )
                }
            }

            seriesDetail != null -> {
                val series = seriesDetail
                if (series != null) {
                    ImSeriesDetailScreen(
                        series = series,
                        favorite = series.id in ui.source.favorites,
                        loadEpisodes = viewModel::loadEpisodes,
                        onToggleFavorite = { viewModel.toggleFavorite(series.id) },
                        onPlay = { channel -> play(channel) },
                        onBack = { seriesDetail = null },
                        onOpenMenu = { openMenu() },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            detailChannel != null -> {
                val channel = detailChannel
                if (channel != null) {
                    ImChannelDetailScreen(
                        channel = channel,
                        favorite = channel.id in ui.source.favorites,
                        onToggleFavorite = { viewModel.toggleFavorite(channel.id) },
                        onPlay = { play(channel) },
                        onBack = { detailChannel = null },
                        onOpenMenu = { openMenu() },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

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
                onOpenMenu = { openMenu() },
                onOpenSearch = { routeName = ImRoute.SEARCH.name },
                onOpenPlaylists = { routeName = ImRoute.PLAYLISTS.name },
                onToggleGroupHidden = viewModel::toggleGroupHidden,
                onSetHiddenGroups = viewModel::setHiddenGroups,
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
                onOpenMenu = { openMenu() },
                onOpenSearch = { routeName = ImRoute.SEARCH.name },
                onOpenPlaylists = { routeName = ImRoute.PLAYLISTS.name },
                onToggleGroupHidden = viewModel::toggleGroupHidden,
                onSetHiddenGroups = viewModel::setHiddenGroups,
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
                onOpenMenu = { openMenu() },
                onOpenSearch = { routeName = ImRoute.SEARCH.name },
                onOpenPlaylists = { routeName = ImRoute.PLAYLISTS.name },
                onToggleGroupHidden = viewModel::toggleGroupHidden,
                onSetHiddenGroups = viewModel::setHiddenGroups,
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

            route == ImRoute.SEARCH -> ImSearchScreen(
                ui = ui,
                onOpenMenu = { openMenu() },
                onOpenDetails = { channel -> openDetails(channel) },
                onPlay = { channel -> play(channel) },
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
        }
        }

        val quick = quickSeries
        if (quick != null && route == ImRoute.SERIES && !showingPlayer && seriesDetail == null && detailChannel == null) {
            ImSeriesSeasonsPanel(
                series = quick,
                loadEpisodes = viewModel::loadEpisodes,
                onPlay = { channel -> play(channel) },
                onDismiss = { quickSeries = null },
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
                    val settingsLocked = selected == ImRoute.SETTINGS &&
                        ui.settings.parentalLockEnabled &&
                        !ui.settings.parentalPinHash.isNullOrBlank() &&
                        !settingsUnlocked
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

        if (settingsPinOpen) {
            ImPinDialog(
                title = stringResource(R.string.im_parental_locked_title),
                hint = stringResource(R.string.im_parental_locked_hint),
                onPin = { pin ->
                    if (ParentalControl.verifyPin(pin, ui.settings.parentalPinHash)) {
                        settingsUnlocked = true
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
