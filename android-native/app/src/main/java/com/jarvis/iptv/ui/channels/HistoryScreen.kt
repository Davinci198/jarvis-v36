package com.jarvis.iptv.ui.channels

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.WatchHistoryEntry
import com.jarvis.iptv.ui.components.FocusableButton
import com.jarvis.iptv.ui.components.FocusableCard
import com.jarvis.iptv.ui.theme.JarvisColors
import com.jarvis.iptv.ui.theme.JarvisFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun formatHistoryTime(watchedAt: Long, now: Long): String {
    val diffMinutes = ((now - watchedAt).coerceAtLeast(0L)) / 60_000L
    return when {
        diffMinutes < 1 -> "ACUM"
        diffMinutes < 60 -> "ACUM $diffMinutes MIN"
        diffMinutes < 24 * 60 -> "ACUM ${diffMinutes / 60} H"
        diffMinutes < 48 * 60 -> "IERI"
        else -> "ACUM ${diffMinutes / (24 * 60)} ZILE"
    }
}

@Composable
fun HistoryScreen(
    entries: List<WatchHistoryEntry>,
    channels: List<Channel>,
    onPlay: (Channel) -> Unit,
    onResolveEpisode: suspend (WatchHistoryEntry) -> Channel?,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var notice by remember { mutableStateOf<String?>(null) }
    var resolvingId by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val now = remember(entries) { System.currentTimeMillis() }
    val channelsById = remember(channels) { channels.associateBy { it.id } }
    val canResolveEpisode: (WatchHistoryEntry) -> Boolean = { entry ->
        entry.kind == ChannelKind.SERIES &&
            entry.seriesId != null &&
            entry.seasonNumber != null &&
            entry.episodeNumber != null
    }

    LaunchedEffect(notice) {
        if (notice != null) {
            delay(3000)
            notice = null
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
                    text = "JARVIS // ISTORIC",
                    modifier = Modifier.weight(1f),
                    color = JarvisColors.accent,
                    fontFamily = JarvisFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entries.isNotEmpty()) {
                    FocusableButton(
                        onClick = onClear,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "ȘTERGE",
                            color = JarvisColors.amber,
                            fontFamily = JarvisFontFamily,
                            fontSize = 10.sp,
                            letterSpacing = 1.sp,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = entries.size.toString().padStart(4, '0'),
                    color = JarvisColors.accentDim,
                    fontFamily = JarvisFontFamily,
                    fontSize = 13.sp,
                    letterSpacing = 1.sp,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "CANALE VIZUALIZATE RECENT",
                color = JarvisColors.textDim,
                fontFamily = JarvisFontFamily,
                fontSize = 11.sp,
                letterSpacing = 1.sp,
            )
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(JarvisColors.border),
            )
        }
        notice?.let { message ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(JarvisColors.amber.copy(alpha = 0.12f))
                    .border(
                        1.dp,
                        JarvisColors.amber.copy(alpha = 0.5f),
                        RoundedCornerShape(8.dp),
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = message,
                    color = JarvisColors.amber,
                    fontFamily = JarvisFontFamily,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                )
            }
        }
        if (entries.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TvGlyph(
                        modifier = Modifier.size(48.dp),
                        color = JarvisColors.accentDim,
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "ISTORIC GOL",
                        color = JarvisColors.accentDim,
                        fontFamily = JarvisFontFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Canalele pe care le pornești apar aici, cele mai recente primele.",
                        color = JarvisColors.textDim,
                        fontFamily = JarvisFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(entries, key = { _, entry -> entry.channelId }) { index, entry ->
                    val channel = channelsById[entry.channelId]
                    val resolvable = channel == null && canResolveEpisode(entry)
                    HistoryCard(
                        index = index,
                        entry = entry,
                        available = channel != null || resolvable,
                        resolving = resolvingId == entry.channelId,
                        relativeTime = formatHistoryTime(entry.watchedAt, now),
                        onClick = {
                            when {
                                channel != null -> {
                                    notice = null
                                    onPlay(channel)
                                }

                                resolvable -> {
                                    if (resolvingId == null) {
                                        notice = null
                                        resolvingId = entry.channelId
                                        scope.launch {
                                            val resolved = runCatching {
                                                onResolveEpisode(entry)
                                            }.getOrNull()
                                            resolvingId = null
                                            if (resolved != null) {
                                                onPlay(resolved)
                                            } else {
                                                notice = "„${entry.name.take(60)}” nu mai este disponibil în lista curentă."
                                            }
                                        }
                                    }
                                }

                                else -> notice = "„${entry.name.take(60)}” nu mai există în lista curentă."
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryCard(
    index: Int,
    entry: WatchHistoryEntry,
    available: Boolean,
    resolving: Boolean,
    relativeTime: String,
    onClick: () -> Unit,
) {
    FocusableCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(JarvisColors.bg),
                contentAlignment = Alignment.Center,
            ) {
                if (!entry.logo.isNullOrBlank()) {
                    SubcomposeAsyncImage(
                        model = entry.logo,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp),
                        loading = { TvGlyph(Modifier.size(22.dp)) },
                        error = { TvGlyph(Modifier.size(22.dp)) },
                    )
                } else {
                    TvGlyph(Modifier.size(26.dp))
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .clip(RoundedCornerShape(topEnd = 4.dp))
                        .background(JarvisColors.bgPanel.copy(alpha = 0.88f))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = (index + 1).toString().padStart(3, '0'),
                        color = JarvisColors.accent,
                        fontFamily = JarvisFontFamily,
                        fontSize = 9.sp,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    color = if (available) JarvisColors.text else JarvisColors.textMuted,
                    fontFamily = JarvisFontFamily,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                val group = entry.group?.trim()?.takeIf { it.isNotBlank() } ?: "UNCATEGORIZED"
                val kindLabel = when (entry.kind) {
                    ChannelKind.LIVE -> "LIVE"
                    ChannelKind.VOD -> "VOD"
                    ChannelKind.SERIES -> "SERIES"
                }
                Text(
                    text = "$group · $kindLabel",
                    color = JarvisColors.textDim,
                    fontFamily = JarvisFontFamily,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = relativeTime,
                    color = JarvisColors.accentDim,
                    fontFamily = JarvisFontFamily,
                    fontSize = 10.sp,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                )
                if (resolving) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "SE ÎNCARCĂ",
                        color = JarvisColors.accentDim,
                        fontFamily = JarvisFontFamily,
                        fontSize = 9.sp,
                        letterSpacing = 0.5.sp,
                        maxLines = 1,
                    )
                } else if (!available) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "INDISPONIBIL",
                        color = JarvisColors.amber,
                        fontFamily = JarvisFontFamily,
                        fontSize = 9.sp,
                        letterSpacing = 0.5.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
