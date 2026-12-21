package com.jarvis.iptv.ui.channels

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.SeasonEpisodes
import com.jarvis.iptv.data.model.SeriesEpisode
import com.jarvis.iptv.data.model.resolveSelectedSeason
import com.jarvis.iptv.data.model.seasonsForEpisodes
import com.jarvis.iptv.ui.components.FocusableButton
import com.jarvis.iptv.ui.components.FocusableCard
import com.jarvis.iptv.ui.theme.JarvisColors
import com.jarvis.iptv.ui.theme.JarvisFontFamily
import com.jarvis.iptv.R

private sealed interface EpisodesState {
    data object Loading : EpisodesState
    data object Empty : EpisodesState
    data class Ready(val episodes: List<SeriesEpisode>) : EpisodesState
    data class Error(val message: String) : EpisodesState
}

@Composable
fun SeriesEpisodesScreen(
    series: Channel,
    loadEpisodes: suspend (Channel) -> Result<List<SeriesEpisode>>,
    onPlay: (Channel) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var state by remember(series.id) { mutableStateOf<EpisodesState>(EpisodesState.Loading) }
    var attempt by remember(series.id) { mutableIntStateOf(0) }
    var selectedSeasonRaw by rememberSaveable(series.id) { mutableStateOf(0) }
    val selectedSeason = selectedSeasonRaw.takeIf { it > 0 }
    val backFocus = remember { FocusRequester() }
    val firstItemFocus = remember { FocusRequester() }

    val seasons = remember(state) {
        (state as? EpisodesState.Ready)?.let { seasonsForEpisodes(it.episodes) }.orEmpty()
    }
    val activeSeason = resolveSelectedSeason(seasons, selectedSeason)
    val activeEpisodes = if (activeSeason == null) {
        emptyList()
    } else {
        seasons.firstOrNull { it.seasonNumber == activeSeason }?.episodes.orEmpty()
    }
    val seasonPicker = seasons.size > 1 && activeSeason == null
    val canReturnToSeasons = seasons.size > 1 && activeSeason != null

    fun goBack() {
        if (canReturnToSeasons) {
            selectedSeasonRaw = 0
        } else {
            onBack()
        }
    }

    BackHandler { goBack() }

    val loadEpisodesError = stringResource(R.string.guide_series_error_load)
    LaunchedEffect(series.id, attempt) {
        state = EpisodesState.Loading
        val result = loadEpisodes(series)
        state = result.fold(
            onSuccess = { episodes ->
                if (episodes.isEmpty()) EpisodesState.Empty else EpisodesState.Ready(episodes)
            },
            onFailure = { error ->
                EpisodesState.Error(error.message ?: loadEpisodesError)
            },
        )
    }

    LaunchedEffect(state, activeSeason) {
        when (state) {
            is EpisodesState.Ready -> {
                withFrameNanos { }
                runCatching { firstItemFocus.requestFocus() }
            }

            else -> {
                withFrameNanos { }
                runCatching { backFocus.requestFocus() }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(JarvisColors.bg),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                    text = stringResource(R.string.guide_series_header),
                    modifier = Modifier.weight(1f),
                    color = JarvisColors.accent,
                    fontFamily = JarvisFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val count = (state as? EpisodesState.Ready)?.episodes?.size
                if (count != null) {
                    Text(
                        text = count.toString().padStart(4, '0'),
                        color = JarvisColors.accentDim,
                        fontFamily = JarvisFontFamily,
                        fontSize = 13.sp,
                        letterSpacing = 1.sp,
                    )
                    Spacer(Modifier.width(10.dp))
                }
                FocusableButton(
                    onClick = { goBack() },
                    modifier = Modifier.focusRequester(backFocus),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = if (canReturnToSeasons) {
                            stringResource(R.string.guide_series_back_seasons)
                        } else {
                            stringResource(R.string.guide_series_back_back)
                        },
                        color = JarvisColors.accent,
                        fontFamily = JarvisFontFamily,
                        fontSize = 10.sp,
                        letterSpacing = 1.sp,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = series.name,
                color = JarvisColors.text,
                fontFamily = JarvisFontFamily,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            val subtitle = when {
                state !is EpisodesState.Ready -> stringResource(R.string.guide_series_episodes_title)
                seasonPicker -> stringResource(R.string.guide_series_choose_season, seasons.size)
                activeSeason != null -> stringResource(
                    R.string.guide_series_season_episodes,
                    activeSeason,
                    activeEpisodes.size,
                )
                else -> stringResource(R.string.guide_series_episodes_title)
            }
            Text(
                text = subtitle,
                color = JarvisColors.textDim,
                fontFamily = JarvisFontFamily,
                fontSize = 11.sp,
                letterSpacing = 1.sp,
            )
        }

        when (val current = state) {
            EpisodesState.Loading -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = JarvisColors.accent)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.guide_series_loading),
                        color = JarvisColors.accent,
                        fontFamily = JarvisFontFamily,
                        fontSize = 13.sp,
                        letterSpacing = 2.sp,
                    )
                }
            }

            EpisodesState.Empty -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.guide_series_empty_title),
                        color = JarvisColors.amber,
                        fontFamily = JarvisFontFamily,
                        fontSize = 16.sp,
                        letterSpacing = 2.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.guide_series_empty_subtitle),
                        color = JarvisColors.textDim,
                        fontFamily = JarvisFontFamily,
                        fontSize = 12.sp,
                    )
                }
            }

            is EpisodesState.Error -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.guide_series_error_title),
                        color = JarvisColors.red,
                        fontFamily = JarvisFontFamily,
                        fontSize = 16.sp,
                        letterSpacing = 2.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = current.message,
                        color = JarvisColors.textDim,
                        fontFamily = JarvisFontFamily,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    FocusableButton(
                        onClick = { attempt += 1 },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.guide_series_retry),
                            color = JarvisColors.accent,
                            fontFamily = JarvisFontFamily,
                            fontSize = 11.sp,
                            letterSpacing = 1.sp,
                        )
                    }
                }
            }

            is EpisodesState.Ready -> {
                if (seasonPicker) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 8.dp,
                            bottom = 24.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(
                            seasons,
                            key = { _, season -> "season-${season.seasonNumber}" },
                        ) { index, season ->
                            SeasonCard(
                                season = season,
                                onClick = { selectedSeasonRaw = season.seasonNumber },
                                modifier = if (index == 0) {
                                    Modifier.focusRequester(firstItemFocus)
                                } else {
                                    Modifier
                                },
                            )
                        }
                    }
                } else if (activeSeason != null) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 8.dp,
                            bottom = 24.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item(key = "season-header-$activeSeason") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.guide_series_season_header, activeSeason),
                                    color = JarvisColors.accent,
                                    fontFamily = JarvisFontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.guide_series_episodes_count, activeEpisodes.size),
                                    color = JarvisColors.textDim,
                                    fontFamily = JarvisFontFamily,
                                    fontSize = 10.sp,
                                    letterSpacing = 0.5.sp,
                                )
                            }
                        }
                        itemsIndexed(
                            activeEpisodes,
                            key = { _, episode -> episode.channel.id },
                        ) { index, episode ->
                            EpisodeCard(
                                episode = episode,
                                onClick = { onPlay(episode.channel) },
                                modifier = if (index == 0) {
                                    Modifier.focusRequester(firstItemFocus)
                                } else {
                                    Modifier
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeasonCard(
    season: SeasonEpisodes,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FocusableCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "S${season.seasonNumber.toString().padStart(2, '0')}",
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 12.sp,
                letterSpacing = 1.sp,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.guide_series_season_header, season.seasonNumber),
                    color = JarvisColors.text,
                    fontFamily = JarvisFontFamily,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.guide_series_episodes_count, season.episodes.size),
                    color = JarvisColors.textDim,
                    fontFamily = JarvisFontFamily,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "›",
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 18.sp,
            )
        }
    }
}

@Composable
private fun EpisodeCard(
    episode: SeriesEpisode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FocusableCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "S${episode.seasonNumber.toString().padStart(2, '0')}" +
                    "E${episode.episodeNumber.toString().padStart(2, '0')}",
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 12.sp,
                letterSpacing = 1.sp,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = episode.title?.trim()?.takeIf { it.isNotEmpty() }
                        ?: stringResource(R.string.guide_series_episode_fallback, episode.episodeNumber),
                    color = JarvisColors.text,
                    fontFamily = JarvisFontFamily,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(
                        R.string.guide_series_episode_meta,
                        episode.seasonNumber,
                        episode.episodeNumber,
                    ),
                    color = JarvisColors.textDim,
                    fontFamily = JarvisFontFamily,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
