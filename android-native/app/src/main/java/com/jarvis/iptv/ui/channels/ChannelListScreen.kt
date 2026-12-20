package com.jarvis.iptv.ui.channels

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star as StarOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.ui.components.FocusableButton
import com.jarvis.iptv.ui.components.FocusableCard
import com.jarvis.iptv.ui.theme.JarvisColors
import com.jarvis.iptv.ui.theme.JarvisFontFamily
import kotlinx.coroutines.delay

@Composable
fun TvGlyph(
    modifier: Modifier = Modifier.size(26.dp),
    color: Color = JarvisColors.accentDim,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = (w * 0.08f).coerceAtLeast(1.5.dp.toPx())
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.08f, h * 0.16f),
            size = Size(w * 0.84f, h * 0.58f),
            cornerRadius = CornerRadius(w * 0.08f),
            style = Stroke(width = stroke),
        )
        drawLine(
            color = color,
            start = Offset(w * 0.34f, h * 0.02f),
            end = Offset(w * 0.48f, h * 0.16f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(w * 0.66f, h * 0.02f),
            end = Offset(w * 0.52f, h * 0.16f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(w * 0.5f, h * 0.74f),
            end = Offset(w * 0.5f, h * 0.88f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(w * 0.3f, h * 0.92f),
            end = Offset(w * 0.7f, h * 0.92f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
fun ChannelListScreen(
    kind: ChannelKind?,
    title: String,
    channels: List<Channel>,
    favorites: Set<String>,
    providerGroups: ProviderGroups,
    activeGroup: String,
    source: SourceConfig?,
    loading: Boolean,
    error: String?,
    onToggleFavorite: (String) -> Unit,
    onPlay: (Channel) -> Unit,
    onOpenSeries: (Channel) -> Unit,
    onOpenMenu: () -> Unit,
    onSearchFocusChanged: (Boolean) -> Unit,
    onOpenGuide: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var search by rememberSaveable { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { onSearchFocusChanged(false) }
    }

    val base = remember(channels, kind, favorites) {
        ChannelFilters.forTab(channels, kind, favorites)
    }
    val providerOrder = if (kind != null) providerGroups.forKind(kind) else emptyList()
    val groups = remember(base, providerOrder) { ChannelFilters.groups(base, providerOrder) }
    val selectedGroup = if (activeGroup in groups) activeGroup else ChannelFilters.ALL
    val filtered = remember(base, search, selectedGroup) {
        ChannelFilters.filter(base, search, selectedGroup)
    }

    LaunchedEffect(notice) {
        if (notice != null) {
            delay(3000)
            notice = null
        }
    }

    val handlePlay: (Channel) -> Unit = { channel ->
        when {
            channel.kind == ChannelKind.SERIES &&
                channel.url.isBlank() &&
                channel.cmd.isNullOrBlank() -> {
                notice = null
                onOpenSeries(channel)
            }

            channel.url.isBlank() && channel.cmd.isNullOrBlank() -> {
                notice = "„${channel.name}” nu are un stream valid."
            }

            else -> {
                notice = null
                onPlay(channel)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(JarvisColors.bg),
    ) {
        ChannelHeader(
            title = title,
            count = filtered.size,
            source = source,
            loading = loading,
            activeGroup = selectedGroup,
            onOpenMenu = onOpenMenu,
            onOpenGuide = onOpenGuide,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            SearchField(
                value = search,
                onValueChange = { search = it },
                onFocusChanged = onSearchFocusChanged,
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
            )
        }
        if (notice != null) {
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
                    text = notice.orEmpty(),
                    color = JarvisColors.amber,
                    fontFamily = JarvisFontFamily,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                )
            }
        }
        when {
            base.isEmpty() && loading -> StatusState(
                title = "SYNCING STREAM CACHE",
                subtitle = "Se încarcă lista de canale...",
                showSpinner = true,
            )

            base.isEmpty() && error != null -> StatusState(
                title = "SIGNAL ERROR",
                subtitle = error,
                accentColor = JarvisColors.red,
            )

            base.isEmpty() -> StatusState(
                title = "NO DATA STREAM",
                subtitle = if (kind == null) {
                    "Apasă steaua pe un canal ca să-l fixezi aici."
                } else {
                    "Mergi în tab-ul SRC și încarcă o sursă M3U, Xtream sau Stalker (MAC)."
                },
            )

            filtered.isEmpty() -> StatusState(
                title = "NO MATCH",
                subtitle = "Schimbă căutarea sau categoria.",
            )

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = 8.dp,
                    bottom = 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(filtered, key = { _, channel -> channel.id }) { index, channel ->
                    ChannelCard(
                        index = index,
                        channel = channel,
                        favorite = channel.id in favorites,
                        onToggleFavorite = { onToggleFavorite(channel.id) },
                        onPlay = { handlePlay(channel) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelHeader(
    title: String,
    count: Int,
    source: SourceConfig?,
    loading: Boolean,
    activeGroup: String,
    onOpenMenu: () -> Unit,
    onOpenGuide: (() -> Unit)? = null,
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
            FocusableButton(
                onClick = onOpenMenu,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 10.dp,
                    vertical = 6.dp,
                ),
            ) {
                Text(
                    text = "☰",
                    color = JarvisColors.accent,
                    fontFamily = JarvisFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(JarvisColors.accent),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "JARVIS // $title",
                modifier = Modifier.weight(1f),
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    color = JarvisColors.accent,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = count.toString().padStart(4, '0'),
                color = JarvisColors.accentDim,
                fontFamily = JarvisFontFamily,
                fontSize = 13.sp,
                letterSpacing = 1.sp,
            )
            if (onOpenGuide != null) {
                Spacer(Modifier.width(10.dp))
                FocusableButton(
                    onClick = onOpenGuide,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 12.dp,
                        vertical = 6.dp,
                    ),
                ) {
                    Text(
                        text = "GHID",
                        color = JarvisColors.accent,
                        fontFamily = JarvisFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        val subtitle = buildString {
            append(sourceSubtitle(source))
            if (activeGroup != ChannelFilters.ALL) {
                append(" · ")
                append(if (activeGroup == ChannelFilters.UNCATEGORIZED) "UNCATEGORIZED" else activeGroup)
            }
        }
        Text(
            text = subtitle,
            color = JarvisColors.textDim,
            fontFamily = JarvisFontFamily,
            fontSize = 11.sp,
            letterSpacing = 1.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(JarvisColors.border),
        )
    }
}

private fun sourceSubtitle(source: SourceConfig?): String = when (source) {
    is SourceConfig.M3uUrl -> "M3U_URL · ACTIVE CACHE"
    is SourceConfig.M3uFile -> "M3U_FILE · ACTIVE CACHE"
    is SourceConfig.Xtream -> "XTREAM · ACTIVE CACHE"
    is SourceConfig.Stalker -> "STALKER · ACTIVE CACHE"
    null -> "NO SOURCE — LOAD M3U / XTREAM / STALKER IN SRC"
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .onFocusChanged { onFocusChanged(it.isFocused) },
        singleLine = true,
        textStyle = TextStyle(
            color = JarvisColors.text,
            fontFamily = JarvisFontFamily,
            fontSize = 14.sp,
        ),
        cursorBrush = SolidColor(JarvisColors.accent),
        interactionSource = interactionSource,
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(JarvisColors.bgPanel)
                    .border(
                        if (focused) 2.dp else 1.dp,
                        if (focused) JarvisColors.accent else JarvisColors.border,
                        shape,
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = JarvisColors.accentDim,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(
                            text = "REAL-TIME FILTER...",
                            color = JarvisColors.textMuted,
                            fontFamily = JarvisFontFamily,
                            fontSize = 13.sp,
                        )
                    }
                    innerTextField()
                }
                if (value.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    FocusableButton(
                        onClick = { onValueChange("") },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Clear search",
                            tint = JarvisColors.textDim,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun ChannelCard(
    index: Int,
    channel: Channel,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onPlay: () -> Unit,
) {
    FocusableCard(
        onClick = onPlay,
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
                if (!channel.logo.isNullOrBlank()) {
                    SubcomposeAsyncImage(
                        model = channel.logo,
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
                    text = channel.name,
                    color = JarvisColors.text,
                    fontFamily = JarvisFontFamily,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                val group = channel.group?.trim()?.takeIf { it.isNotBlank() } ?: "UNCATEGORIZED"
                Text(
                    text = group,
                    color = JarvisColors.textDim,
                    fontFamily = JarvisFontFamily,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            FocusableButton(
                onClick = onToggleFavorite,
                selected = favorite,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
            ) {
                Icon(
                    imageVector = if (favorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = if (favorite) "Remove favorite" else "Add favorite",
                    tint = if (favorite) JarvisColors.amber else JarvisColors.textDim,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun StatusState(
    title: String,
    subtitle: String,
    accentColor: Color = JarvisColors.accentDim,
    showSpinner: Boolean = false,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (showSpinner) {
                CircularProgressIndicator(
                    modifier = Modifier.size(32.dp),
                    color = JarvisColors.accent,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.height(16.dp))
            } else {
                TvGlyph(
                    modifier = Modifier.size(48.dp),
                    color = accentColor,
                )
                Spacer(Modifier.height(16.dp))
            }
            Text(
                text = title,
                color = accentColor,
                fontFamily = JarvisFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = subtitle,
                color = JarvisColors.textDim,
                fontFamily = JarvisFontFamily,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
        }
    }
}
