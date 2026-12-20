package com.jarvis.iptv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.jarvis.iptv.ui.channels.ChannelListScreen
import com.jarvis.iptv.ui.channels.TvGlyph
import com.jarvis.iptv.ui.components.FocusableButton
import com.jarvis.iptv.ui.player.PlayerScreen
import com.jarvis.iptv.ui.sources.SourcesScreen
import com.jarvis.iptv.ui.theme.JarvisColors
import com.jarvis.iptv.ui.theme.JarvisFontFamily
import com.jarvis.iptv.util.JarvisLog

private const val ROUTE_TABS = "tabs"
private const val ROUTE_PLAYER = "player"

private enum class JarvisTab(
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
    val stateHolder = rememberSaveableStateHolder()

    LaunchedEffect(selectedTabName) {
        JarvisLog.i("UI tab selected=$selectedTabName")
    }
    LaunchedEffect(currentRoute) {
        JarvisLog.i("UI route=$currentRoute")
    }

    JarvisSurface {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = JarvisColors.bg,
            bottomBar = {
                if (currentRoute == null || currentRoute == ROUTE_TABS) {
                    JarvisBottomBar(
                        selected = selectedTab,
                        onSelect = { tab -> selectedTabName = tab.name },
                    )
                }
            },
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
                            SourcesScreen(ui = ui, viewModel = viewModel)
                        }
                        else -> stateHolder.SaveableStateProvider(selectedTab.name) {
                            ChannelListScreen(
                                kind = selectedTab.kind,
                                title = selectedTab.title,
                                channels = ui.source.channels,
                                favorites = ui.source.favorites,
                                source = ui.source.source,
                                loading = ui.source.loading,
                                error = ui.source.error,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onPlay = { channel ->
                                    viewModel.playChannel(channel)
                                    navController.navigate(ROUTE_PLAYER)
                                },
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

@Composable
private fun JarvisSurface(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = JarvisColors.bg,
        content = content,
    )
}

@Composable
private fun JarvisBottomBar(
    selected: JarvisTab,
    onSelect: (JarvisTab) -> Unit,
) {
    Surface(
        color = JarvisColors.bgPanel,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(JarvisColors.border),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                JarvisTab.entries.forEach { tab ->
                    val isSelected = tab == selected
                    val tint = if (isSelected) JarvisColors.accent else JarvisColors.textDim
                    FocusableButton(
                        onClick = { onSelect(tab) },
                        selected = isSelected,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            TabIcon(
                                tab = tab,
                                tint = tint,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = tab.label,
                                color = tint,
                                fontFamily = JarvisFontFamily,
                                fontSize = 10.sp,
                                letterSpacing = 1.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabIcon(
    tab: JarvisTab,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    when (tab) {
        JarvisTab.LIVE -> Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = tint,
            modifier = modifier,
        )

        JarvisTab.VOD -> Icon(
            imageVector = Icons.AutoMirrored.Filled.List,
            contentDescription = null,
            tint = tint,
            modifier = modifier,
        )

        JarvisTab.SERIES -> TvGlyph(modifier = modifier, color = tint)

        JarvisTab.FAVS -> Icon(
            imageVector = Icons.Filled.Star,
            contentDescription = null,
            tint = tint,
            modifier = modifier,
        )

        JarvisTab.SRC -> Icon(
            imageVector = Icons.Filled.Settings,
            contentDescription = null,
            tint = tint,
            modifier = modifier,
        )
    }
}

@Composable
private fun SourcesPlaceholder(modifier: Modifier = Modifier) {
    PlaceholderPanel(
        title = "JARVIS // SOURCES",
        subtitle = "SOURCE MANAGER // MODULE PENDING",
        modifier = modifier,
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
            val group = channel.group?.takeIf { it.isNotBlank() } ?: "UNCATEGORIZED"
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

@Composable
private fun PlaceholderPanel(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(JarvisColors.bg)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(JarvisColors.accent),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = title,
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = subtitle,
                color = JarvisColors.textDim,
                fontFamily = JarvisFontFamily,
                fontSize = 12.sp,
                letterSpacing = 1.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}
