package com.jarvis.iptv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.ui.channels.TvGlyph
import com.jarvis.iptv.ui.theme.JarvisColors
import com.jarvis.iptv.ui.theme.JarvisFontFamily

@Composable
internal fun HistoryPanel(
    items: List<PlayerHistoryItem>,
    selectedIndex: Int,
    currentChannelId: String?,
    listState: LazyListState,
    onSelect: (PlayerHistoryItem) -> Unit,
    onRemoveSelected: () -> Unit,
    onClearAll: () -> Unit,
    resolvingId: String? = null,
    notice: String? = null,
    footerIndex: Int = -1,
    topActionIndex: Int = -1,
    modifier: Modifier = Modifier,
) {
    val uncategorizedLabel = stringResource(R.string.player_uncategorized)
    val nowPlayingLabel = stringResource(R.string.player_now_playing)
    val historyEmptyHint = stringResource(R.string.player_history_empty_hint)
    val historyHintFormat = stringResource(R.string.player_history_hint)
    val resolvingLabel = stringResource(R.string.player_history_resolving)
    val kindLive = stringResource(R.string.player_history_kind_live)
    val kindMovie = stringResource(R.string.player_history_kind_movie)
    val kindSeries = stringResource(R.string.player_history_kind_series)
    Column(
        modifier = modifier
            .fillMaxHeight()
            .widthIn(max = 440.dp)
            .fillMaxWidth(0.86f)
            .background(JarvisColors.bgPanel)
            .border(1.dp, JarvisColors.accent.copy(alpha = 0.7f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Text(
                text = stringResource(R.string.player_history_title),
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 16.sp,
                letterSpacing = 2.sp,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (items.isEmpty()) {
                    historyEmptyHint
                } else {
                    String.format(historyHintFormat, items.size)
                },
                color = JarvisColors.textDim,
                fontFamily = JarvisFontFamily,
                fontSize = 10.sp,
                letterSpacing = 0.5.sp,
            )
            if (notice != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = notice,
                    color = JarvisColors.amber,
                    fontFamily = JarvisFontFamily,
                    fontSize = 10.sp,
                    letterSpacing = 0.3.sp,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(JarvisColors.border),
        )
        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.player_history_empty),
                    color = JarvisColors.textDim,
                    fontFamily = JarvisFontFamily,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                )
            }
        } else {
            HistoryActionRow(
                selectedIndex = topActionIndex,
                onRemoveSelected = onRemoveSelected,
                onClearAll = onClearAll,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(JarvisColors.border),
            )
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 6.dp),
            ) {
                itemsIndexed(items, key = { index, item -> "$index|${item.entry.channelId}" }) { index, item ->
                    val selected = index == selectedIndex
                    val current = item.entry.channelId == currentChannelId
                    val entry = item.entry
                    val logo = item.channel?.logo?.takeIf { it.isNotBlank() } ?: entry.logo
                    val kindLabel = when (entry.kind) {
                        ChannelKind.LIVE -> kindLive
                        ChannelKind.VOD -> kindMovie
                        ChannelKind.SERIES -> kindSeries
                    }
                    val groupText = (item.channel?.group ?: entry.group)
                        ?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?.uppercase() ?: uncategorizedLabel
                    val isResolving = resolvingId == entry.channelId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                when {
                                    selected -> JarvisColors.accent.copy(alpha = 0.20f)
                                    current -> JarvisColors.accent.copy(alpha = 0.08f)
                                    else -> Color.Transparent
                                },
                            )
                            .border(
                                if (selected) 2.dp else 1.dp,
                                when {
                                    selected -> JarvisColors.accent
                                    current -> JarvisColors.accentDim.copy(alpha = 0.6f)
                                    else -> Color.Transparent
                                },
                                RoundedCornerShape(6.dp),
                            )
                            .clickable { onSelect(item) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = (index + 1).toString().padStart(3, '0'),
                            color = if (selected) JarvisColors.accent else JarvisColors.accentDim,
                            fontFamily = JarvisFontFamily,
                            fontSize = 10.sp,
                            modifier = Modifier.width(34.dp),
                        )
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(JarvisColors.bg),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!logo.isNullOrBlank()) {
                                SubcomposeAsyncImage(
                                    model = logo,
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(3.dp),
                                    loading = { TvGlyph(Modifier.size(16.dp)) },
                                    error = { TvGlyph(Modifier.size(16.dp)) },
                                )
                            } else {
                                TvGlyph(Modifier.size(18.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.name.ifBlank { item.channel?.name.orEmpty() },
                                color = if (selected) JarvisColors.accent else JarvisColors.text,
                                fontFamily = JarvisFontFamily,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "$kindLabel · $groupText",
                                color = JarvisColors.textDim,
                                fontFamily = JarvisFontFamily,
                                fontSize = 9.sp,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            when {
                                isResolving -> Text(
                                    text = resolvingLabel,
                                    color = JarvisColors.amber,
                                    fontFamily = JarvisFontFamily,
                                    fontSize = 9.sp,
                                    maxLines = 1,
                                )
                                item.positionMs > 0L -> {
                                    val fraction = item.progressFraction
                                    if (fraction != null) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 4.dp)
                                                .height(3.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(JarvisColors.border),
                                        ) {
                                            if (fraction > 0f) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(fraction)
                                                        .height(3.dp)
                                                        .background(JarvisColors.accent),
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = if (item.durationMs > 0L) {
                                            stringResource(
                                                R.string.player_history_progress,
                                                PlayerSeek.formatTime(item.positionMs),
                                                PlayerSeek.formatTime(item.durationMs),
                                            )
                                        } else {
                                            PlayerSeek.formatTime(item.positionMs)
                                        },
                                        color = JarvisColors.accentDim,
                                        fontFamily = JarvisFontFamily,
                                        fontSize = 9.sp,
                                        maxLines = 1,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                            }
                        }
                        if (current) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = nowPlayingLabel,
                                color = JarvisColors.amber,
                                fontFamily = JarvisFontFamily,
                                fontSize = 8.sp,
                                letterSpacing = 0.5.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(JarvisColors.border),
            )
            HistoryActionRow(
                selectedIndex = footerIndex,
                onRemoveSelected = onRemoveSelected,
                onClearAll = onClearAll,
            )
        }
    }
}

@Composable
private fun HistoryActionRow(
    selectedIndex: Int,
    onRemoveSelected: () -> Unit,
    onClearAll: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        HistoryFooterButton(
            label = stringResource(R.string.player_history_remove),
            selected = selectedIndex == 0,
            onClick = onRemoveSelected,
            modifier = Modifier.weight(1f),
        )
        HistoryFooterButton(
            label = stringResource(R.string.player_history_clear_all),
            selected = selectedIndex == 1,
            onClick = onClearAll,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun HistoryFooterButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) JarvisColors.accent.copy(alpha = 0.25f) else Color.Transparent)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) JarvisColors.accent else JarvisColors.border,
                shape = RoundedCornerShape(6.dp),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) JarvisColors.accent else JarvisColors.text,
            fontFamily = JarvisFontFamily,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
