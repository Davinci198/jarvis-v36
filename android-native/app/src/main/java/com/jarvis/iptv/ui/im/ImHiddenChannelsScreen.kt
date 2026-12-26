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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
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
import com.jarvis.iptv.ui.JarvisUiState

@Composable
internal fun ImHiddenChannelsScreen(
    ui: JarvisUiState,
    onOpenMenu: () -> Unit,
    onRestoreAll: () -> Unit,
    onRestore: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hiddenChannels = remember(ui.source.channels, ui.source.hiddenChannelIds) {
        ChannelVisibility.filterHidden(ui.source.channels, ui.source.hiddenChannelIds)
    }
    val hiddenSetEmpty = ui.source.hiddenChannelIds.isEmpty()
    val rootFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    var focusIndex by rememberSaveable { mutableIntStateOf(0) }
    val maxIndex = hiddenChannels.size
    val safeIndex = focusIndex.coerceIn(0, maxIndex)

    LaunchedEffect(hiddenChannels.size) {
        if (focusIndex > hiddenChannels.size) focusIndex = hiddenChannels.size
    }
    LaunchedEffect(safeIndex, hiddenChannels.size) {
        if (safeIndex > 0 && hiddenChannels.isNotEmpty()) {
            val target = ((safeIndex - 1) - 2).coerceAtLeast(0)
            runCatching { listState.scrollToItem(target) }
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }

    fun restoreAll() {
        if (!hiddenSetEmpty) onRestoreAll()
    }

    fun restoreAt(index: Int) {
        if (index == 0) {
            restoreAll()
        } else {
            hiddenChannels.getOrNull(index - 1)?.let { onRestore(it.id) }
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
                val action = native.action
                val key = native.keyCode
                val center = key == KeyEvent.KEYCODE_DPAD_CENTER ||
                    key == KeyEvent.KEYCODE_ENTER ||
                    key == KeyEvent.KEYCODE_NUMPAD_ENTER
                when {
                    center -> {
                        if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                            restoreAt(safeIndex)
                        }
                        true
                    }

                    key == KeyEvent.KEYCODE_DPAD_UP && action == KeyEvent.ACTION_DOWN -> {
                        if (safeIndex > 0) focusIndex = safeIndex - 1
                        true
                    }

                    key == KeyEvent.KEYCODE_DPAD_DOWN && action == KeyEvent.ACTION_DOWN -> {
                        if (safeIndex < maxIndex) focusIndex = safeIndex + 1
                        true
                    }

                    else -> false
                }
            },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ImMenuButton(focused = false, onClick = onOpenMenu)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.im_hidden_title),
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.im_hidden_count, ui.source.hiddenChannelIds.size),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 11.sp,
                    )
                }
                ImPill(
                    text = stringResource(R.string.im_hidden_restore_all),
                    focused = safeIndex == 0,
                    selected = false,
                    onClick = { restoreAll() },
                    height = 36.dp,
                    textSize = 12,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Text(
                text = stringResource(R.string.im_hidden_hint),
                color = ImColors.TextMuted,
                fontFamily = FontFamily.SansSerif,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(8.dp))
            if (hiddenChannels.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.im_hidden_empty),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(
                        items = hiddenChannels,
                        key = { index, channel -> "$index|${channel.id}" },
                    ) { index, channel ->
                        HiddenChannelRow(
                            channel = channel,
                            focused = safeIndex == index + 1,
                            onClick = {
                                focusIndex = index + 1
                                onRestore(channel.id)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HiddenChannelRow(
    channel: Channel,
    focused: Boolean,
    onClick: () -> Unit,
) {
    val kindLabel = when (channel.kind) {
        ChannelKind.LIVE -> stringResource(R.string.im_menu_live)
        ChannelKind.VOD -> stringResource(R.string.im_menu_movies)
        ChannelKind.SERIES -> stringResource(R.string.im_menu_series)
    }
    val group = channel.group?.trim().orEmpty()
    val subtitle = if (group.isEmpty()) kindLabel else "$kindLabel · $group"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(RoundedCornerShape(ImDimens.SmallRadius))
            .background(if (focused) ImColors.Accent else ImColors.ChannelRow)
            .then(
                if (focused) {
                    Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(ImDimens.SmallRadius))
                } else {
                    Modifier
                },
            )
            .imTap(onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(38.dp),
            contentAlignment = Alignment.Center,
        ) {
            ImLogo(
                logoUrl = channel.logo,
                name = channel.name,
                modifier = Modifier.fillMaxSize(),
                letterSize = 16,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.name,
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 14.sp,
                fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.im_hidden_restore),
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
