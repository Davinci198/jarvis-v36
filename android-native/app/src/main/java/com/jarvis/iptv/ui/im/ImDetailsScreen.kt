package com.jarvis.iptv.ui.im

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star as StarOutline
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelVisibility
import com.jarvis.iptv.data.model.SeasonEpisodes
import com.jarvis.iptv.data.model.SeriesEpisode
import com.jarvis.iptv.data.model.SeriesResume
import com.jarvis.iptv.data.model.SeriesResumeTarget
import com.jarvis.iptv.data.model.resolveSelectedSeason
import com.jarvis.iptv.data.model.seasonsForEpisodes
import com.jarvis.iptv.data.omdb.OmdbMetadata
import com.jarvis.iptv.data.omdb.OmdbModels
import kotlinx.coroutines.CancellationException

private sealed interface EpisodesState {
    data object Loading : EpisodesState
    data object Empty : EpisodesState
    data class Ready(val episodes: List<SeriesEpisode>) : EpisodesState
    data class Error(val message: String) : EpisodesState
}

private fun isPlayable(channel: Channel): Boolean =
    channel.url.isNotBlank() || !channel.cmd.isNullOrBlank()

@Composable
internal fun ImChannelDetailScreen(
    channel: Channel,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onPlay: () -> Unit,
    onBack: () -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier,
    loadMetadata: suspend (Channel) -> OmdbMetadata? = { null },
) {
    val rootFocus = remember { FocusRequester() }
    val playable = remember(channel) { isPlayable(channel) }
    val actionCount = if (playable) 3 else 2
    var actionIndex by rememberSaveable { mutableIntStateOf(if (playable) 1 else 1) }
    val isTv = rememberIsTvLayout()
    var metadata by remember(channel.id) { mutableStateOf<OmdbMetadata?>(null) }
    val metaLine = OmdbModels.metaLine(metadata)
    val logoUrl = channel.logo?.takeIf { it.isNotBlank() } ?: metadata?.posterUrl
    val description = metadata?.overview?.takeIf { it.isNotBlank() }

    LaunchedEffect(channel.id) {
        metadata = if (channel.kind == ChannelKind.VOD) {
            try {
                loadMetadata(channel)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }

    fun activate(index: Int) {
        when (index) {
            0 -> onBack()
            1 -> if (playable) onPlay() else onToggleFavorite()
            2 -> onToggleFavorite()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ImColors.Bg)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                val key = native.keyCode
                val action = native.action
                if (key == KeyEvent.KEYCODE_MENU && action == KeyEvent.ACTION_DOWN) {
                    onOpenMenu(); return@onPreviewKeyEvent true
                }
                val center = key == KeyEvent.KEYCODE_DPAD_CENTER ||
                    key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER
                if (center) {
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) activate(actionIndex)
                    return@onPreviewKeyEvent true
                }
                if (key != KeyEvent.KEYCODE_DPAD_LEFT && key != KeyEvent.KEYCODE_DPAD_RIGHT &&
                    key != KeyEvent.KEYCODE_DPAD_UP && key != KeyEvent.KEYCODE_DPAD_DOWN
                ) return@onPreviewKeyEvent false
                if (action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent true
                when (key) {
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP ->
                        actionIndex = (actionIndex - 1 + actionCount) % actionCount
                    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN ->
                        actionIndex = (actionIndex + 1) % actionCount
                }
                true
            }
            .pointerInput(Unit) { detectTapGestures { rootFocus.requestFocus() } },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF1C2026), ImColors.Bg, ImColors.Bg)
                    )
                ),
        )
        Column(modifier = Modifier.fillMaxSize().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DetailBackButton(
                    focused = actionIndex == 0,
                    onClick = {
                        rootFocus.requestFocus()
                        onBack()
                    },
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(ImFormat.kindLabelRes(channel.kind)),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(12.dp))
            if (isTv) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .width(220.dp)
                            .height(330.dp)
                            .clip(RoundedCornerShape(ImDimens.CardRadius))
                            .background(ImColors.Menu)
                            .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius)),
                        contentAlignment = Alignment.Center,
                    ) {
                        ImLogo(
                            logoUrl = logoUrl,
                            name = channel.name,
                            modifier = Modifier.fillMaxSize().padding(18.dp),
                            letterSize = 48,
                        )
                    }
                    Spacer(Modifier.width(28.dp))
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Text(
                            text = channel.name,
                            color = ImColors.Text,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ImChip(
                                text = channel.group?.takeIf { it.isNotBlank() }
                                    ?: stringResource(R.string.guide_uncategorized)
                            )
                            ImChip(text = stringResource(ImFormat.kindLabelRes(channel.kind)))
                        }
                        metaLine?.let { line ->
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = line,
                                color = ImColors.TextDim,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = description ?: stringResource(R.string.im_details_no_description),
                            color = ImColors.TextDim,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            maxLines = 7,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.weight(1f))
                        DetailButtonsRow(
                            playable = playable,
                            favorite = favorite,
                            actionIndex = actionIndex,
                            onBack = onBack,
                            onPlay = onPlay,
                            onToggleFavorite = onToggleFavorite,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .width(150.dp)
                            .height(225.dp)
                            .clip(RoundedCornerShape(ImDimens.CardRadius))
                            .background(ImColors.Menu)
                            .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius)),
                        contentAlignment = Alignment.Center,
                    ) {
                        ImLogo(
                            logoUrl = logoUrl,
                            name = channel.name,
                            modifier = Modifier.fillMaxSize().padding(14.dp),
                            letterSize = 40,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = channel.name,
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ImChip(
                            text = channel.group?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.guide_uncategorized)
                        )
                        ImChip(text = stringResource(ImFormat.kindLabelRes(channel.kind)))
                    }
                    metaLine?.let { line ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = line,
                            color = ImColors.TextDim,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = description ?: stringResource(R.string.im_details_no_description),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 14.sp,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Spacer(Modifier.weight(1f))
                    DetailButtonsRow(
                        playable = playable,
                        favorite = favorite,
                        actionIndex = actionIndex,
                        onBack = onBack,
                        onPlay = onPlay,
                        onToggleFavorite = onToggleFavorite,
                        compact = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailBackButton(focused: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(if (focused) ImColors.Accent else ImColors.Menu)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) ImColors.Text else ImColors.Outline,
                shape = CircleShape,
            )
            .imTap(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.ArrowBack,
            contentDescription = null,
            tint = ImColors.Text,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun DetailButtonsRow(
    playable: Boolean,
    favorite: Boolean,
    actionIndex: Int,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    compact: Boolean = false,
) {
    val favLabel = if (favorite) stringResource(R.string.im_remove_from_favorites)
    else stringResource(R.string.im_add_to_favorites)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (playable) {
            ImActionButton(
                label = stringResource(R.string.im_watch_now),
                iconRes = R.drawable.ic_play_im,
                onClick = onPlay,
                focused = actionIndex == 1,
                primary = true,
                modifier = Modifier.weight(1f),
            )
            ImActionButton(
                label = favLabel,
                iconRes = if (favorite) R.drawable.ic_star_menu else R.drawable.ic_star_outline_im,
                onClick = onToggleFavorite,
                focused = actionIndex == 2,
                modifier = Modifier.weight(if (compact) 1f else 0.9f),
            )
        } else {
            ImActionButton(
                label = stringResource(R.string.player_stream_unavailable),
                onClick = {},
                enabled = false,
                modifier = Modifier.weight(1f),
            )
            ImActionButton(
                label = favLabel,
                iconRes = if (favorite) R.drawable.ic_star_menu else R.drawable.ic_star_outline_im,
                onClick = onToggleFavorite,
                focused = actionIndex == 1,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private enum class SeriesZone { ACTIONS, SEASONS, EPISODES }

@Composable
internal fun ImSeriesDetailScreen(
    series: Channel,
    favorite: Boolean,
    loadEpisodes: suspend (Channel) -> Result<List<SeriesEpisode>>,
    onToggleFavorite: () -> Unit,
    onPlay: (Channel) -> Unit,
    onBack: () -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier,
    hiddenChannelIds: Set<String> = emptySet(),
    loadMetadata: suspend (Channel) -> OmdbMetadata? = { null },
    resumeTarget: SeriesResumeTarget? = null,
) {
    val rootFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val seasonsState = rememberLazyListState()
    val isTv = rememberIsTvLayout()
    val loadError = stringResource(R.string.guide_series_error_load)
    var state by remember(series.id) { mutableStateOf<EpisodesState>(EpisodesState.Loading) }
    var metadata by remember(series.id) { mutableStateOf<OmdbMetadata?>(null) }
    val metaLine = OmdbModels.metaLine(metadata)
    val overview = metadata?.overview?.takeIf { it.isNotBlank() }
    val logoUrl = series.logo?.takeIf { it.isNotBlank() } ?: metadata?.posterUrl
    var attempt by remember(series.id) { mutableIntStateOf(0) }
    var selectedSeasonRaw by rememberSaveable(series.id) { mutableIntStateOf(0) }
    var episodeIndex by rememberSaveable(series.id) { mutableIntStateOf(0) }
    var seasonIndex by rememberSaveable(series.id) { mutableIntStateOf(0) }
    var zone by rememberSaveable(series.id) { mutableStateOf(SeriesZone.ACTIONS) }
    var actionIndex by rememberSaveable(series.id) { mutableIntStateOf(1) }
    var resumeApplied by remember(series.id) { mutableStateOf(false) }

    LaunchedEffect(series.id) {
        metadata = try {
            loadMetadata(series)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    LaunchedEffect(series.id, attempt, hiddenChannelIds) {
        state = EpisodesState.Loading
        val result = loadEpisodes(series)
        state = result.fold(
            onSuccess = { episodes ->
                val visible = episodes.filterNot {
                    ChannelVisibility.isHidden(it.channel, hiddenChannelIds)
                }
                if (visible.isEmpty()) EpisodesState.Empty else EpisodesState.Ready(visible)
            },
            onFailure = { error ->
                EpisodesState.Error(error.message ?: loadError)
            },
        )
    }

    val episodes = (state as? EpisodesState.Ready)?.episodes.orEmpty()
    val seasons = remember(episodes) { seasonsForEpisodes(episodes) }
    val requestedSeason = selectedSeasonRaw.takeIf { it > 0 }
    val fallbackSeason = remember(seasons, requestedSeason) {
        resolveSelectedSeason(seasons, requestedSeason) ?: seasons.firstOrNull()?.seasonNumber
    }
    val activeSeason = requestedSeason?.takeIf { s -> seasons.any { it.seasonNumber == s } } ?: fallbackSeason
    val activeSeasonObj = seasons.firstOrNull { it.seasonNumber == activeSeason }
    val activeEpisodes = activeSeasonObj?.episodes.orEmpty()
    val multiSeason = seasons.size > 1
    val playableDirect = isPlayable(series)
    val watchEpisode = activeEpisodes.getOrNull(
        episodeIndex.coerceIn(0, (activeEpisodes.size - 1).coerceAtLeast(0)),
    ) ?: episodes.minWithOrNull(compareBy({ it.seasonNumber }, { it.episodeNumber }))
    val canWatchFirst = watchEpisode != null || playableDirect
    val actionCount = 3
    val episodesReady = state is EpisodesState.Ready

    LaunchedEffect(state, resumeTarget) {
        when (state) {
            is EpisodesState.Ready -> {
                if (!resumeApplied) {
                    resumeApplied = true
                    val selection = SeriesResume.selection(seasons, resumeTarget)
                    selectedSeasonRaw = seasons.getOrNull(selection.seasonIndex)?.seasonNumber ?: 0
                    seasonIndex = selection.seasonIndex
                    episodeIndex = selection.episodeIndex
                }
                zone = SeriesZone.EPISODES
                withFrameNanos { }
                runCatching { rootFocus.requestFocus() }
            }
            else -> {
                zone = SeriesZone.ACTIONS
                actionIndex = 1
                withFrameNanos { }
                runCatching { rootFocus.requestFocus() }
            }
        }
    }

    fun selectSeriesSeason(seasonNumber: Int) {
        selectedSeasonRaw = seasonNumber
        val season = seasons.firstOrNull { it.seasonNumber == seasonNumber }
        val target = resumeTarget
        episodeIndex = if (
            target != null &&
            season != null &&
            season.seasonNumber == target.seasonNumber
        ) {
            season.episodes.indexOfFirst { it.episodeNumber == target.episodeNumber }
                .takeIf { it >= 0 } ?: 0
        } else {
            0
        }
        seasonIndex = seasons.indexOfFirst { it.seasonNumber == seasonNumber }.coerceAtLeast(0)
        zone = SeriesZone.EPISODES
    }
    LaunchedEffect(episodeIndex, activeEpisodes.size) {
        if (activeEpisodes.isNotEmpty()) {
            val visible = listState.layoutInfo.visibleItemsInfo
            val first = visible.firstOrNull()?.index ?: 0
            val last = visible.lastOrNull()?.index ?: 0
            if (episodeIndex < first || episodeIndex > last) {
                listState.scrollToItem((episodeIndex - 2).coerceAtLeast(0))
            }
        }
    }
    LaunchedEffect(zone, seasonIndex, seasons.size) {
        if (zone == SeriesZone.SEASONS && seasons.isNotEmpty()) {
            val visible = seasonsState.layoutInfo.visibleItemsInfo
            val first = visible.firstOrNull()?.index ?: 0
            val last = visible.lastOrNull()?.index ?: 0
            if (seasonIndex < first || seasonIndex > last) {
                seasonsState.scrollToItem((seasonIndex - 1).coerceAtLeast(0))
            }
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }

    fun playFirst() {
        val ep = watchEpisode
        if (ep != null) onPlay(ep.channel) else if (playableDirect) onPlay(series)
    }

    fun activateAction(index: Int) {
        when (index) {
            0 -> onBack()
            1 -> when {
                state is EpisodesState.Ready -> if (canWatchFirst) playFirst()
                state is EpisodesState.Error || state is EpisodesState.Empty -> attempt += 1
                else -> Unit
            }
            2 -> onToggleFavorite()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ImColors.Bg)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                val key = native.keyCode
                val action = native.action
                if (key == KeyEvent.KEYCODE_MENU && action == KeyEvent.ACTION_DOWN) {
                    onOpenMenu(); return@onPreviewKeyEvent true
                }
                val center = key == KeyEvent.KEYCODE_DPAD_CENTER ||
                    key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER
                if (center) {
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                        when (zone) {
                            SeriesZone.ACTIONS -> activateAction(actionIndex)
                            SeriesZone.SEASONS -> {
                                val season = seasons.getOrNull(seasonIndex)
                                if (season != null) selectSeriesSeason(season.seasonNumber)
                            }
                            SeriesZone.EPISODES -> {
                                activeEpisodes.getOrNull(episodeIndex)?.let { onPlay(it.channel) }
                            }
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                if (key != KeyEvent.KEYCODE_DPAD_LEFT && key != KeyEvent.KEYCODE_DPAD_RIGHT &&
                    key != KeyEvent.KEYCODE_DPAD_UP && key != KeyEvent.KEYCODE_DPAD_DOWN
                ) return@onPreviewKeyEvent false
                if (action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent true
                when (zone) {
                    SeriesZone.ACTIONS -> when (key) {
                        KeyEvent.KEYCODE_DPAD_LEFT ->
                            actionIndex = (actionIndex - 1 + actionCount) % actionCount
                        KeyEvent.KEYCODE_DPAD_RIGHT ->
                            actionIndex = (actionIndex + 1) % actionCount
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (episodesReady) zone = SeriesZone.EPISODES
                        }
                    }
                    SeriesZone.SEASONS -> when (key) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (seasonIndex > 0) seasonIndex -= 1
                            else zone = SeriesZone.ACTIONS
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (seasonIndex < seasons.lastIndex) seasonIndex += 1
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> zone = SeriesZone.EPISODES
                        KeyEvent.KEYCODE_DPAD_LEFT -> zone = SeriesZone.ACTIONS
                    }
                    SeriesZone.EPISODES -> when (key) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (episodeIndex > 0) episodeIndex -= 1
                            else if (multiSeason) zone = SeriesZone.SEASONS else zone = SeriesZone.ACTIONS
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (episodeIndex < activeEpisodes.lastIndex) episodeIndex += 1
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (multiSeason) zone = SeriesZone.SEASONS else zone = SeriesZone.ACTIONS
                        }
                    }
                }
                true
            }
            .pointerInput(Unit) { detectTapGestures { rootFocus.requestFocus() } },
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DetailBackButton(
                    focused = zone == SeriesZone.ACTIONS && actionIndex == 0,
                    onClick = {
                        rootFocus.requestFocus()
                        onBack()
                    },
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.im_menu_series),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            if (isTv) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .width(280.dp)
                            .fillMaxHeight(),
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                modifier = Modifier
                                    .width(100.dp)
                                    .height(150.dp)
                                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                                    .background(ImColors.Menu)
                                    .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius)),
                                contentAlignment = Alignment.Center,
                            ) {
                                ImLogo(
                                    logoUrl = logoUrl,
                                    name = series.name,
                                    modifier = Modifier.fillMaxSize().padding(8.dp),
                                    letterSize = 26,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = series.name,
                                    color = ImColors.Text,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(6.dp))
                                ImChip(
                                    text = series.group?.takeIf { it.isNotBlank() }
                                        ?: stringResource(R.string.guide_uncategorized)
                                )
                                metaLine?.let { line ->
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = line,
                                        color = ImColors.TextDim,
                                        fontFamily = FontFamily.SansSerif,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        if (overview != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = overview,
                                color = ImColors.TextDim,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        SeriesActionsRow(
                            canWatch = canWatchFirst,
                            watchLabel = if (watchEpisode != null) {
                                stringResource(
                                    R.string.im_series_watch_first,
                                    watchEpisode.seasonNumber,
                                    watchEpisode.episodeNumber,
                                )
                            } else {
                                stringResource(R.string.im_watch_now)
                            },
                            favorite = favorite,
                            zone = zone,
                            actionIndex = actionIndex,
                            actionsActive = episodesReady,
                            onWatch = { playFirst() },
                            onFavorite = onToggleFavorite,
                        )
                        if (multiSeason) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.im_series_seasons),
                                    color = ImColors.Text,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = seasons.size.toString(),
                                    color = ImColors.TextDim,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 11.sp,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            LazyColumn(
                                state = seasonsState,
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                itemsIndexed(seasons, key = { _, s -> s.seasonNumber }) { index, season ->
                                    SeasonRow(
                                        season = season,
                                        focused = zone == SeriesZone.SEASONS && index == seasonIndex,
                                        selected = season.seasonNumber == activeSeason,
                                        onClick = {
                                            rootFocus.requestFocus()
                                            selectSeriesSeason(season.seasonNumber)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        when (val current = state) {
                            EpisodesState.Loading -> ImStatusView(
                                iconRes = null,
                                title = stringResource(R.string.im_series_loading),
                                subtitle = series.name,
                                loading = true,
                                modifier = Modifier.weight(1f).wrapCenter(),
                            )
                            EpisodesState.Empty -> ImStatusView(
                                iconRes = R.drawable.ic_series,
                                title = stringResource(R.string.im_details_series_no_stream),
                                subtitle = series.name,
                                actionLabel = stringResource(R.string.im_series_retry),
                                onAction = { attempt += 1 },
                                actionFocused = zone == SeriesZone.ACTIONS && actionIndex == 1,
                                modifier = Modifier.weight(1f).wrapCenter(),
                            )
                            is EpisodesState.Error -> ImStatusView(
                                iconRes = R.drawable.ic_series,
                                title = current.message,
                                subtitle = series.name,
                                actionLabel = stringResource(R.string.im_series_retry),
                                onAction = { attempt += 1 },
                                actionFocused = zone == SeriesZone.ACTIONS && actionIndex == 1,
                                modifier = Modifier.weight(1f).wrapCenter(),
                            )
                            is EpisodesState.Ready -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = stringResource(R.string.guide_series_episodes_title),
                                        color = ImColors.Text,
                                        fontFamily = FontFamily.SansSerif,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.guide_series_season_episodes,
                                            activeSeason ?: 1,
                                            activeEpisodes.size,
                                        ),
                                        color = ImColors.TextDim,
                                        fontFamily = FontFamily.SansSerif,
                                        fontSize = 12.sp,
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxWidth().weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    itemsIndexed(activeEpisodes, key = { _, e -> e.channel.id }) { index, ep ->
                                        EpisodeRow(
                                            seriesName = series.name,
                                            episode = ep,
                                            focused = zone == SeriesZone.EPISODES && index == episodeIndex,
                                            onClick = {
                                                rootFocus.requestFocus()
                                                onPlay(ep.channel)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .width(86.dp)
                                .height(128.dp)
                                .clip(RoundedCornerShape(ImDimens.CardRadius))
                                .background(ImColors.Menu),
                            contentAlignment = Alignment.Center,
                        ) {
                            ImLogo(
                                logoUrl = logoUrl,
                                name = series.name,
                                modifier = Modifier.fillMaxSize().padding(8.dp),
                                letterSize = 28,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = series.name,
                                color = ImColors.Text,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(4.dp))
                            ImChip(
                                text = series.group?.takeIf { it.isNotBlank() }
                                    ?: stringResource(R.string.guide_uncategorized)
                            )
                            metaLine?.let { line ->
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = line,
                                    color = ImColors.TextDim,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            overview?.let { text ->
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = text,
                                    color = ImColors.TextDim,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SeriesActionsRow(
                        canWatch = canWatchFirst,
                        watchLabel = if (watchEpisode != null) {
                            stringResource(
                                R.string.im_series_watch_first,
                                watchEpisode.seasonNumber,
                                watchEpisode.episodeNumber,
                            )
                        } else stringResource(R.string.im_watch_now),
                        favorite = favorite,
                        zone = zone,
                        actionIndex = actionIndex,
                        actionsActive = episodesReady,
                        onWatch = { playFirst() },
                        onFavorite = onToggleFavorite,
                    )
                    Spacer(Modifier.height(10.dp))
                    when (val current = state) {
                        EpisodesState.Loading -> ImStatusView(
                            iconRes = null,
                            title = stringResource(R.string.im_series_loading),
                            subtitle = series.name,
                            loading = true,
                            modifier = Modifier.weight(1f).wrapCenter(),
                        )
                        EpisodesState.Empty -> ImStatusView(
                            iconRes = R.drawable.ic_series,
                            title = stringResource(R.string.im_details_series_no_stream),
                            subtitle = series.name,
                            actionLabel = stringResource(R.string.im_series_retry),
                            onAction = { attempt += 1 },
                            actionFocused = zone == SeriesZone.ACTIONS && actionIndex == 1,
                            modifier = Modifier.weight(1f).wrapCenter(),
                        )
                        is EpisodesState.Error -> ImStatusView(
                            iconRes = R.drawable.ic_series,
                            title = current.message,
                            subtitle = series.name,
                            actionLabel = stringResource(R.string.im_series_retry),
                            onAction = { attempt += 1 },
                            actionFocused = zone == SeriesZone.ACTIONS && actionIndex == 1,
                            modifier = Modifier.weight(1f).wrapCenter(),
                        )
                        is EpisodesState.Ready -> {
                            if (multiSeason) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    seasons.forEachIndexed { index, season ->
                                        ImPill(
                                            text = stringResource(R.string.im_series_season_label, season.seasonNumber),
                                            selected = season.seasonNumber == activeSeason,
                                            focused = zone == SeriesZone.SEASONS && index == seasonIndex,
                                            onClick = {
                                                rootFocus.requestFocus()
                                                selectSeriesSeason(season.seasonNumber)
                                            },
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                itemsIndexed(activeEpisodes, key = { _, e -> e.channel.id }) { index, ep ->
                                    EpisodeRow(
                                        seriesName = series.name,
                                        episode = ep,
                                        focused = zone == SeriesZone.EPISODES && index == episodeIndex,
                                        onClick = {
                                            rootFocus.requestFocus()
                                            onPlay(ep.channel)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeriesActionsRow(
    canWatch: Boolean,
    watchLabel: String,
    favorite: Boolean,
    zone: SeriesZone,
    actionIndex: Int,
    actionsActive: Boolean,
    onWatch: () -> Unit,
    onFavorite: () -> Unit,
) {
    val favLabel = if (favorite) stringResource(R.string.im_remove_from_favorites)
    else stringResource(R.string.im_add_to_favorites)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ImActionButton(
            label = watchLabel,
            iconRes = R.drawable.ic_play_im,
            onClick = onWatch,
            focused = actionsActive && zone == SeriesZone.ACTIONS && actionIndex == 1,
            primary = true,
            enabled = canWatch,
            modifier = Modifier.fillMaxWidth(),
        )
        ImActionButton(
            label = favLabel,
            iconRes = if (favorite) R.drawable.ic_star_menu else R.drawable.ic_star_outline_im,
            onClick = onFavorite,
            focused = zone == SeriesZone.ACTIONS && actionIndex == 2,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SeasonRow(
    season: SeasonEpisodes,
    focused: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                when {
                    focused -> ImColors.Accent
                    selected -> ImColors.Card
                    else -> ImColors.Menu
                }
            )
            .then(
                if (focused) Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(18.dp))
                else Modifier
            )
            .imTap(onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.im_series_season_label, season.seasonNumber),
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 14.sp,
            fontWeight = if (focused || selected) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = season.episodes.size.toString(),
            color = if (focused) ImColors.Text else ImColors.TextDim,
            fontFamily = FontFamily.SansSerif,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun EpisodeRow(
    seriesName: String,
    episode: SeriesEpisode,
    focused: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(55.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (focused) ImColors.Accent else ImColors.Menu)
            .then(
                if (focused) Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(18.dp))
                else Modifier
            )
            .imTap(onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = String.format("%02d", episode.episodeNumber),
            color = if (focused) ImColors.Text else ImColors.Accent,
            fontFamily = FontFamily.SansSerif,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(34.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = episode.title?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.im_series_episode, episode.episodeNumber),
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$seriesName · S${episode.seasonNumber.toString().padStart(2, '0')}E${episode.episodeNumber.toString().padStart(2, '0')}",
                color = if (focused) ImColors.Text else ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = ImColors.Text,
            modifier = Modifier.size(22.dp),
        )
    }
}

private fun Modifier.wrapCenter(): Modifier = this.fillMaxWidth()
