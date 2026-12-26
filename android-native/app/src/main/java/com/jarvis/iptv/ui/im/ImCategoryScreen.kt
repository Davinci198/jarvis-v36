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
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ResolvedCategoryEntry
import com.jarvis.iptv.data.model.ResolvedCustomCategory

private enum class CategoryScreenZone { HEADER, LIST }

@Composable
internal fun ImCategoryScreen(
    category: ResolvedCustomCategory?,
    categoryName: String,
    onOpenMenu: () -> Unit,
    onManage: () -> Unit,
    onEntryClick: (ResolvedCategoryEntry) -> Unit,
    onEntryLongClick: (ResolvedCategoryEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val entries = category?.entries.orEmpty()
    val rootFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val centerHold = remember { ImCenterHold() }
    var zone by rememberSaveable { mutableStateOf(CategoryScreenZone.LIST) }
    var focusIndex by rememberSaveable { mutableIntStateOf(0) }
    val safeIndex = focusIndex.coerceIn(0, entries.lastIndex.coerceAtLeast(0))

    LaunchedEffect(category?.id) {
        focusIndex = 0
        zone = if (entries.isEmpty()) CategoryScreenZone.HEADER else CategoryScreenZone.LIST
        centerHold.reset()
    }
    LaunchedEffect(entries.size) {
        if (entries.isEmpty()) {
            focusIndex = 0
            zone = CategoryScreenZone.HEADER
        } else if (focusIndex > entries.lastIndex) {
            focusIndex = entries.lastIndex
        }
    }
    LaunchedEffect(zone, safeIndex, entries.size) {
        if (entries.isNotEmpty() && safeIndex >= 0) {
            val target = (safeIndex - 2).coerceAtLeast(0)
            runCatching { listState.scrollToItem(target) }
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }

    fun handleKey(event: KeyEvent): Boolean {
        val action = event.action
        val key = event.keyCode
        val center = key == KeyEvent.KEYCODE_DPAD_CENTER ||
            key == KeyEvent.KEYCODE_ENTER ||
            key == KeyEvent.KEYCODE_NUMPAD_ENTER
        if (center) {
            if (zone == CategoryScreenZone.HEADER) {
                if (action == KeyEvent.ACTION_UP && event.repeatCount == 0) onManage()
                return true
            }
            if (action == KeyEvent.ACTION_DOWN) {
                val hold = centerHold.onDown(event.eventTime, event.repeatCount)
                if (hold == ImHoldEvent.LONG_PRESS) {
                    centerHold.reset()
                    entries.getOrNull(safeIndex)?.let(onEntryLongClick)
                }
                return true
            }
            if (action == KeyEvent.ACTION_UP) {
                when (centerHold.onUp(event.eventTime)) {
                    ImHoldEvent.TAP -> entries.getOrNull(safeIndex)?.let(onEntryClick)
                    ImHoldEvent.LONG_PRESS -> entries.getOrNull(safeIndex)?.let(onEntryLongClick)
                    else -> Unit
                }
                return true
            }
            return true
        }
        val isDpad = key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN ||
            key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT
        if (!isDpad) {
            if (action == KeyEvent.ACTION_DOWN) centerHold.reset()
            return false
        }
        if (action == KeyEvent.ACTION_DOWN) {
            centerHold.reset()
            when (key) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (zone == CategoryScreenZone.LIST) {
                        if (safeIndex == 0) {
                            zone = CategoryScreenZone.HEADER
                        } else {
                            focusIndex = safeIndex - 1
                        }
                    }
                }

                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (zone == CategoryScreenZone.HEADER) {
                        if (entries.isNotEmpty()) {
                            zone = CategoryScreenZone.LIST
                            focusIndex = 0
                        }
                    } else if (safeIndex < entries.lastIndex) {
                        focusIndex = safeIndex + 1
                    }
                }
            }
        }
        return true
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ImColors.Bg)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { handleKey(it.nativeKeyEvent) },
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
                        text = categoryName,
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.im_category_count, entries.size),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 11.sp,
                    )
                }
                ImPill(
                    text = stringResource(R.string.im_category_manage_pill),
                    focused = zone == CategoryScreenZone.HEADER,
                    selected = false,
                    onClick = onManage,
                    height = 36.dp,
                    textSize = 12,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (entries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.im_category_empty),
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
                        items = entries,
                        key = { index, entry -> "${entry.key}|$index" },
                    ) { index, entry ->
                        CategoryEntryRow(
                            entry = entry,
                            focused = zone == CategoryScreenZone.LIST && safeIndex == index,
                            onClick = {
                                zone = CategoryScreenZone.LIST
                                focusIndex = index
                                onEntryClick(entry)
                            },
                            onLongClick = {
                                zone = CategoryScreenZone.LIST
                                focusIndex = index
                                onEntryLongClick(entry)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryEntryRow(
    entry: ResolvedCategoryEntry,
    focused: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val channel = entry.channel
    val available = entry.available
    val kindLabel = when (channel?.kind) {
        ChannelKind.LIVE -> stringResource(R.string.im_menu_live)
        ChannelKind.VOD -> stringResource(R.string.im_menu_movies)
        ChannelKind.SERIES -> stringResource(R.string.im_menu_series)
        null -> ""
    }
    val title = channel?.name ?: stringResource(R.string.im_category_channel_unavailable)
    val unavailableReason = when {
        !entry.providerActive -> stringResource(R.string.im_category_provider_inactive)
        channel == null -> stringResource(R.string.im_category_channel_unavailable)
        else -> ""
    }
    val meta = buildList {
        add(entry.providerName)
        if (kindLabel.isNotEmpty()) add(kindLabel)
        val group = channel?.group?.trim().orEmpty()
        if (group.isNotEmpty()) add(group)
    }.joinToString(" · ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(ImDimens.SmallRadius))
            .background(
                when {
                    focused -> ImColors.Accent
                    !available -> ImColors.Card.copy(alpha = 0.55f)
                    else -> ImColors.ChannelRow
                },
            )
            .then(
                if (focused) {
                    Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(ImDimens.SmallRadius))
                } else {
                    Modifier
                },
            )
            .imTapLong(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(42.dp),
            contentAlignment = Alignment.Center,
        ) {
            ImLogo(
                logoUrl = channel?.logo,
                name = title,
                modifier = Modifier.fillMaxSize(),
                letterSize = 17,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (available) ImColors.Text else ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 14.sp,
                fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (unavailableReason.isNotEmpty()) {
                Text(
                    text = if (entry.providerActive) unavailableReason else "${entry.providerName} · $unavailableReason",
                    color = ImColors.TextMuted,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    text = meta,
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
