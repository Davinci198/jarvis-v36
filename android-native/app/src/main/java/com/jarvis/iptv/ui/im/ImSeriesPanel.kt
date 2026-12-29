package com.jarvis.iptv.ui.im

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelVisibility
import com.jarvis.iptv.data.model.SeasonEpisodes
import com.jarvis.iptv.data.model.SeriesEpisode
import com.jarvis.iptv.data.model.SeriesResume
import com.jarvis.iptv.data.model.SeriesResumeTarget
import com.jarvis.iptv.data.model.seasonsForEpisodes
import com.jarvis.iptv.util.JarvisLog

private enum class SeriesPanelZone { SEASONS, EPISODES }

/**
 * Quick seasons / episodes drawer opened with D-pad RIGHT on a series poster.
 * TV: two columns (seasons | episodes). Phone: one column with a seasons -> episodes step.
 */
@Composable
internal fun ImSeriesSeasonsPanel(
    series: Channel,
    loadEpisodes: suspend (Channel) -> Result<List<SeriesEpisode>>,
    onPlay: (Channel) -> Unit,
    onDismiss: () -> Unit,
    hiddenChannelIds: Set<String> = emptySet(),
    resumeTarget: SeriesResumeTarget? = null,
    modifier: Modifier = Modifier,
) {
    val rootFocus = remember { FocusRequester() }
    val wide = rememberIsTvLayout()
    val seasonsState = rememberLazyListState()
    val episodesState = rememberLazyListState()
    val seasonsLabel = stringResource(R.string.im_series_seasons)
    val episodesLabel = stringResource(R.string.guide_series_episodes_title)
    val seasonsHintFormat = stringResource(R.string.im_series_panel_hint_seasons)
    val episodesHint = stringResource(R.string.im_series_panel_hint_episodes)
    val loadError = stringResource(R.string.guide_series_error_load)
    val emptyTitle = stringResource(R.string.guide_series_empty_title)
    val emptySubtitle = stringResource(R.string.guide_series_empty_subtitle)
    val retryLabel = stringResource(R.string.im_series_retry)
    val episodeFallback = stringResource(R.string.im_series_episode)

    var zone by remember(series.id) { mutableStateOf(SeriesPanelZone.SEASONS) }
    var seasonIndex by remember(series.id) { mutableIntStateOf(0) }
    var episodeIndex by remember(series.id) { mutableIntStateOf(0) }
    var episodes by remember(series.id) { mutableStateOf<List<SeriesEpisode>?>(null) }
    var error by remember(series.id) { mutableStateOf<String?>(null) }
    var attempt by remember(series.id) { mutableIntStateOf(0) }
    var resumeApplied by remember(series.id) { mutableStateOf(false) }

    LaunchedEffect(series.id, attempt) {
        episodes = null
        error = null
        resumeApplied = false
        val result = loadEpisodes(series)
        result.fold(
            onSuccess = { loaded -> episodes = loaded },
            onFailure = { episodes = emptyList(); error = it.message ?: loadError },
        )
    }

    val visibleEpisodes = remember(episodes, hiddenChannelIds) {
        episodes?.filterNot { ChannelVisibility.isHidden(it.channel, hiddenChannelIds) }
    }
    val seasons = remember(visibleEpisodes) { seasonsForEpisodes(visibleEpisodes.orEmpty()) }
    val safeSeasonIndex = seasonIndex.coerceIn(0, (seasons.size - 1).coerceAtLeast(0))
    val activeSeason = seasons.getOrNull(safeSeasonIndex)
    val activeEpisodes = activeSeason?.episodes.orEmpty()
    val safeEpisodeIndex = episodeIndex.coerceIn(0, (activeEpisodes.size - 1).coerceAtLeast(0))

    LaunchedEffect(seasons, episodes, resumeTarget) {
        if (episodes != null && !resumeApplied) {
            resumeApplied = true
            val selection = SeriesResume.selection(seasons, resumeTarget)
            seasonIndex = selection.seasonIndex
            episodeIndex = selection.episodeIndex
            if (resumeTarget != null && seasons.isNotEmpty()) {
                zone = SeriesPanelZone.EPISODES
            }
        }
    }
    LaunchedEffect(zone, safeSeasonIndex, safeEpisodeIndex, activeEpisodes.size) {
        if (zone == SeriesPanelZone.SEASONS && seasons.isNotEmpty()) {
            seasonsState.scrollToItem((safeSeasonIndex - 2).coerceAtLeast(0))
        }
        if (zone == SeriesPanelZone.EPISODES && activeEpisodes.isNotEmpty()) {
            episodesState.scrollToItem((safeEpisodeIndex - 2).coerceAtLeast(0))
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }

    fun episodeIndexForSeason(index: Int): Int {
        val season = seasons.getOrNull(index) ?: return 0
        val target = resumeTarget ?: return 0
        if (season.seasonNumber != target.seasonNumber) return 0
        return season.episodes.indexOfFirst { it.episodeNumber == target.episodeNumber }
            .takeIf { it >= 0 } ?: 0
    }

    fun selectSeason(index: Int) {
        seasonIndex = index.coerceIn(0, (seasons.size - 1).coerceAtLeast(0))
        episodeIndex = episodeIndexForSeason(seasonIndex)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                val action = native.action
                val key = native.keyCode
                val isCenter = key == KeyEvent.KEYCODE_DPAD_CENTER ||
                    key == KeyEvent.KEYCODE_ENTER ||
                    key == KeyEvent.KEYCODE_NUMPAD_ENTER
                val isBackKey = key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE
                if (isBackKey) {
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                        if (zone == SeriesPanelZone.EPISODES && !wide) {
                            zone = SeriesPanelZone.SEASONS
                        } else {
                            JarvisLog.i("UI series panel close id=${series.id}")
                            onDismiss()
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                if (isCenter) {
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                        when (zone) {
                            SeriesPanelZone.SEASONS -> {
                                when {
                                    activeEpisodes.isNotEmpty() -> {
                                        zone = SeriesPanelZone.EPISODES
                                        episodeIndex = episodeIndexForSeason(safeSeasonIndex)
                                    }
                                    error != null -> attempt += 1
                                }
                            }
                            SeriesPanelZone.EPISODES -> {
                                when {
                                    error != null && activeEpisodes.isEmpty() -> attempt += 1
                                    else -> activeEpisodes.getOrNull(safeEpisodeIndex)?.let { onPlay(it.channel) }
                                }
                            }
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                val isDpad = key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN ||
                    key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT
                if (!isDpad) return@onPreviewKeyEvent false
                if (action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent true
                when (zone) {
                    SeriesPanelZone.SEASONS -> when (key) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (safeSeasonIndex > 0) selectSeason(safeSeasonIndex - 1)
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (safeSeasonIndex < seasons.lastIndex) selectSeason(safeSeasonIndex + 1)
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (activeEpisodes.isNotEmpty()) {
                                zone = SeriesPanelZone.EPISODES
                                episodeIndex = episodeIndexForSeason(safeSeasonIndex)
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (native.repeatCount == 0) {
                                JarvisLog.i("UI series panel close id=${series.id}")
                                onDismiss()
                            }
                        }
                    }
                    SeriesPanelZone.EPISODES -> when (key) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (safeEpisodeIndex > 0) episodeIndex = safeEpisodeIndex - 1
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (safeEpisodeIndex < activeEpisodes.lastIndex) episodeIndex = safeEpisodeIndex + 1
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            zone = SeriesPanelZone.SEASONS
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> Unit
                    }
                }
                true
            },
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 760.dp)
                .fillMaxWidth(if (wide) 0.78f else 1f)
                .background(ImColors.Panel)
                .border(1.dp, ImColors.Accent.copy(alpha = 0.7f))
                .padding(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = seasonsLabel.uppercase(),
                        color = ImColors.Accent,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 14.sp,
                        letterSpacing = 2.sp,
                    )
                    Text(
                        text = series.name,
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (zone == SeriesPanelZone.SEASONS) {
                    String.format(seasonsHintFormat, seasons.size)
                } else {
                    episodesHint
                },
                color = ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(10.dp))

            val seasonsContent: @Composable (Modifier) -> Unit = { colModifier ->
                if (seasons.isEmpty()) {
                    Box(modifier = colModifier, contentAlignment = Alignment.Center) {
                        when {
                            episodes == null && error == null -> ImStatusView(
                                iconRes = null,
                                title = stringResource(R.string.im_series_loading),
                                subtitle = "",
                                loading = true,
                            )
                            error != null -> ImStatusView(
                                iconRes = null,
                                title = stringResource(R.string.guide_series_error_title),
                                subtitle = error ?: "",
                                actionLabel = retryLabel,
                                onAction = { attempt += 1 },
                            )
                            else -> ImStatusView(
                                iconRes = null,
                                title = emptyTitle,
                                subtitle = emptySubtitle,
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = seasonsState,
                        modifier = colModifier,
                        contentPadding = PaddingValues(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        itemsIndexed(seasons, key = { _, s -> s.seasonNumber }) { index, season ->
                            val focused = index == safeSeasonIndex && zone == SeriesPanelZone.SEASONS
                            val active = index == safeSeasonIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        when {
                                            focused -> ImColors.Accent
                                            active -> ImColors.Card
                                            else -> ImColors.Menu
                                        },
                                    )
                                    .then(
                                        if (focused) {
                                            Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(14.dp))
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .imTap {
                                        selectSeason(index)
                                        zone = SeriesPanelZone.EPISODES
                                    }
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.im_series_season_label, season.seasonNumber),
                                    color = ImColors.Text,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 14.sp,
                                    fontWeight = if (focused || active) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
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
                    }
                }
            }

            val episodesContent: @Composable (Modifier) -> Unit = { colModifier ->
                Box(modifier = colModifier) {
                    when {
                        episodes == null && error == null -> ImStatusView(
                            iconRes = null,
                            title = stringResource(R.string.im_series_loading),
                            subtitle = "",
                            loading = true,
                            modifier = Modifier.align(Alignment.Center),
                        )
                        error != null && activeEpisodes.isEmpty() -> ImStatusView(
                            iconRes = null,
                            title = stringResource(R.string.guide_series_error_title),
                            subtitle = error ?: "",
                            actionLabel = retryLabel,
                            onAction = { attempt += 1 },
                            actionFocused = zone == SeriesPanelZone.EPISODES,
                            modifier = Modifier.align(Alignment.Center),
                        )
                        activeEpisodes.isEmpty() -> ImStatusView(
                            iconRes = null,
                            title = emptyTitle,
                            subtitle = emptySubtitle,
                            modifier = Modifier.align(Alignment.Center),
                        )
                        else -> LazyColumn(
                            state = episodesState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            itemsIndexed(
                                activeEpisodes,
                                key = { _, ep -> "${ep.seasonNumber}-${ep.episodeNumber}-${ep.channel.id}" },
                            ) { index, ep ->
                                val focused = index == safeEpisodeIndex && zone == SeriesPanelZone.EPISODES
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(58.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (focused) ImColors.Accent else ImColors.Menu)
                                        .then(
                                            if (focused) {
                                                Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(14.dp))
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .imTap {
                                            JarvisLog.i("UI series panel play id=${ep.channel.id}")
                                            onPlay(ep.channel)
                                        }
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = String.format("%02d", ep.episodeNumber),
                                        color = if (focused) ImColors.Text else ImColors.Accent,
                                        fontFamily = FontFamily.SansSerif,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.width(34.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = ep.title?.takeIf { it.isNotBlank() }
                                                ?: String.format(episodeFallback, ep.episodeNumber),
                                            color = ImColors.Text,
                                            fontFamily = FontFamily.SansSerif,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "S${ep.seasonNumber.toString().padStart(2, '0')}E${ep.episodeNumber.toString().padStart(2, '0')}",
                                            color = if (focused) ImColors.Text else ImColors.TextDim,
                                            fontFamily = FontFamily.SansSerif,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        tint = ImColors.Text,
                                        modifier = Modifier.width(22.dp).height(22.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (wide) {
                Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    Column(
                        modifier = Modifier
                            .weight(0.85f)
                            .fillMaxHeight(),
                    ) {
                        Text(
                            text = seasonsLabel,
                            color = ImColors.Accent,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 12.sp,
                            letterSpacing = 1.5.sp,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                        seasonsContent(Modifier.fillMaxWidth().weight(1f))
                    }
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 10.dp)
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(ImColors.Outline),
                    )
                    Column(
                        modifier = Modifier
                            .weight(1.35f)
                            .fillMaxHeight(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = episodesLabel,
                                color = ImColors.Accent,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 12.sp,
                                letterSpacing = 1.5.sp,
                                modifier = Modifier.weight(1f),
                            )
                            activeSeason?.let { season ->
                                Text(
                                    text = stringResource(R.string.im_series_season_label, season.seasonNumber),
                                    color = ImColors.TextDim,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                        episodesContent(Modifier.fillMaxWidth().weight(1f))
                    }
                }
            } else {
                if (zone == SeriesPanelZone.SEASONS) {
                    seasonsContent(Modifier.fillMaxWidth().weight(1f))
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ImPill(
                            text = "‹ " + seasonsLabel,
                            onClick = { zone = SeriesPanelZone.SEASONS },
                            height = 30.dp,
                            textSize = 11,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        activeSeason?.let { season ->
                            Text(
                                text = stringResource(R.string.im_series_season_label, season.seasonNumber),
                                color = ImColors.TextDim,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    episodesContent(Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
    }
}

/**
 * Persistent TV side pane for the Series grid: shows the focused series' seasons and episodes
 * side by side. Key navigation is handled by the parent browse screen.
 */
@Composable
internal fun ImSeriesSidePane(
    series: Channel?,
    seasons: List<SeasonEpisodes>,
    episodes: List<SeriesEpisode>,
    seasonIndex: Int,
    episodeIndex: Int,
    loading: Boolean,
    error: String?,
    seasonsFocused: Boolean,
    episodesFocused: Boolean,
    onRetry: () -> Unit,
    onSeasonTap: (Int) -> Unit,
    onEpisodeTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val seasonsState = rememberLazyListState()
    val episodesState = rememberLazyListState()
    val seasonsLabel = stringResource(R.string.im_series_seasons)
    val episodesLabel = stringResource(R.string.guide_series_episodes_title)
    val episodeFallback = stringResource(R.string.im_series_episode)
    val hintSeasonsFormat = stringResource(R.string.im_series_pane_hint_seasons)
    val hintEpisodes = stringResource(R.string.im_series_pane_hint_episodes)
    val hintSeasons = String.format(hintSeasonsFormat, seasons.size)

    LaunchedEffect(series?.id, seasonIndex, seasons.size) {
        if (seasons.isNotEmpty()) seasonsState.scrollToItem((seasonIndex - 2).coerceAtLeast(0))
    }
    LaunchedEffect(series?.id, seasonIndex, episodeIndex, episodes.size) {
        if (episodes.isNotEmpty()) episodesState.scrollToItem((episodeIndex - 2).coerceAtLeast(0))
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(ImDimens.CardRadius))
            .background(ImColors.Panel)
            .border(1.dp, ImColors.Outline.copy(alpha = 0.6f), RoundedCornerShape(ImDimens.CardRadius))
            .padding(12.dp),
    ) {
        if (series == null) {
            ImStatusView(
                iconRes = null,
                title = stringResource(R.string.guide_status_no_match_title),
                subtitle = stringResource(R.string.guide_status_no_match_subtitle),
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = series.name,
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val group = series.group?.trim().orEmpty()
            if (group.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = group,
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (episodesFocused) hintEpisodes else hintSeasons,
                color = ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            when {
                loading && seasons.isEmpty() -> ImStatusView(
                    iconRes = null,
                    title = stringResource(R.string.im_series_loading),
                    subtitle = "",
                    loading = true,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
                error != null && seasons.isEmpty() -> ImStatusView(
                    iconRes = null,
                    title = stringResource(R.string.guide_series_error_title),
                    subtitle = error,
                    actionLabel = stringResource(R.string.im_series_retry),
                    onAction = onRetry,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
                seasons.isEmpty() -> ImStatusView(
                    iconRes = null,
                    title = stringResource(R.string.guide_series_empty_title),
                    subtitle = stringResource(R.string.guide_series_empty_subtitle),
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
                else -> Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    Column(modifier = Modifier.weight(0.8f).fillMaxHeight()) {
                        Text(
                            text = seasonsLabel,
                            color = ImColors.Accent,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 11.sp,
                            letterSpacing = 1.5.sp,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                        LazyColumn(
                            state = seasonsState,
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentPadding = PaddingValues(vertical = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            itemsIndexed(seasons, key = { _, s -> s.seasonNumber }) { index, season ->
                                val focused = seasonsFocused && index == seasonIndex
                                val active = index == seasonIndex
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(42.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            when {
                                                focused -> ImColors.Accent
                                                active -> ImColors.Card
                                                else -> ImColors.Menu
                                            },
                                        )
                                        .then(
                                            if (focused) {
                                                Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(12.dp))
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .imTap { onSeasonTap(index) }
                                        .padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.im_series_season_label, season.seasonNumber),
                                        color = ImColors.Text,
                                        fontFamily = FontFamily.SansSerif,
                                        fontSize = 13.sp,
                                        fontWeight = if (focused || active) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = season.episodes.size.toString(),
                                        color = if (focused) ImColors.Text else ImColors.TextDim,
                                        fontFamily = FontFamily.SansSerif,
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1.2f).fillMaxHeight()) {
                        Text(
                            text = episodesLabel,
                            color = ImColors.Accent,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 11.sp,
                            letterSpacing = 1.5.sp,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                        LazyColumn(
                            state = episodesState,
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentPadding = PaddingValues(vertical = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            itemsIndexed(
                                episodes,
                                key = { _, ep -> "${ep.seasonNumber}-${ep.episodeNumber}-${ep.channel.id}" },
                            ) { index, ep ->
                                val focused = episodesFocused && index == episodeIndex
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (focused) ImColors.Accent else ImColors.Menu)
                                        .then(
                                            if (focused) {
                                                Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(12.dp))
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .imTap { onEpisodeTap(index) }
                                        .padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = String.format("%02d", ep.episodeNumber),
                                        color = if (focused) ImColors.Text else ImColors.Accent,
                                        fontFamily = FontFamily.SansSerif,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.width(26.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = ep.title?.takeIf { it.isNotBlank() }
                                                ?: String.format(episodeFallback, ep.episodeNumber),
                                            color = ImColors.Text,
                                            fontFamily = FontFamily.SansSerif,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "S${ep.seasonNumber.toString().padStart(2, '0')}E${ep.episodeNumber.toString().padStart(2, '0')}",
                                            color = if (focused) ImColors.Text else ImColors.TextDim,
                                            fontFamily = FontFamily.SansSerif,
                                            fontSize = 10.sp,
                                            maxLines = 1,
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
}
