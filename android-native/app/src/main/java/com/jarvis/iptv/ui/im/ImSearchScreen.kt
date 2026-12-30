package com.jarvis.iptv.ui.im

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.ui.JarvisUiState
import kotlinx.coroutines.delay

private enum class SearchZone { TOP, LIST }

private const val FILTER_ALL = 0
private const val FILTER_LIVE = 1
private const val FILTER_VOD = 2
private const val FILTER_SERIES = 3

private fun filterKind(filter: Int): ChannelKind? = when (filter) {
    FILTER_LIVE -> ChannelKind.LIVE
    FILTER_VOD -> ChannelKind.VOD
    FILTER_SERIES -> ChannelKind.SERIES
    else -> null
}

@Composable
internal fun ImSearchScreen(
    ui: JarvisUiState,
    onOpenMenu: () -> Unit,
    onOpenDetails: (Channel, String?) -> Unit,
    onPlay: (Channel, String?) -> Unit,
    onRequestEpg: () -> Unit = {},
    onSearchRemote: (String, ChannelKind?) -> Unit = { _, _ -> },
    onClearRemoteSearch: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableIntStateOf(FILTER_ALL) }
    var zone by rememberSaveable { mutableStateOf(SearchZone.TOP) }
    var topIndex by rememberSaveable { mutableIntStateOf(1) }
    var listIndex by rememberSaveable { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf(false) }
    val rootFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current

    val fallbackProviderName = ui.source.savedLists
        .firstOrNull { it.id == ui.source.currentListId }
        ?.name
    val candidates = remember(
        ui.activeProviderChannels,
        ui.source.channels,
        ui.source.hiddenChannelIds,
        fallbackProviderName,
    ) {
        ImSearchModel.candidates(
            providers = ui.activeProviderChannels,
            fallbackChannels = ui.source.channels,
            fallbackHiddenIds = ui.source.hiddenChannelIds,
            fallbackProviderName = fallbackProviderName,
        )
    }
    val trimmed = query.trim()
    val localResults = remember(candidates, trimmed, filter) {
        ImSearchModel.search(
            candidates = candidates,
            kind = filterKind(filter),
            query = trimmed,
        )
    }
    val remoteResults = remember(ui.remoteSearch, trimmed, filter) {
        val remote = ui.remoteSearch
        if (trimmed.isEmpty() || remote.query != trimmed || remote.kind != filterKind(filter)) {
            emptyList()
        } else {
            remote.results.map { ImSearchResult(it.listId, it.providerName, it.channel) }
        }
    }
    val results = remember(localResults, remoteResults, filter) {
        ImSearchModel.merge(localResults, remoteResults, filterKind(filter))
    }
    val remoteSearching = ui.remoteSearch.loading &&
        ui.remoteSearch.query == trimmed &&
        ui.remoteSearch.kind == filterKind(filter)
    val remoteError = ui.remoteSearch.error
        ?.takeIf { ui.remoteSearch.query == trimmed && ui.remoteSearch.kind == filterKind(filter) }
    val programResults = remember(candidates, ui.epg, trimmed, filter) {
        ImSearchModel.searchPrograms(
            candidates = candidates,
            epg = ui.epg,
            kind = filterKind(filter),
            query = trimmed,
            nowMs = System.currentTimeMillis(),
        )
    }
    val totalRows = results.size + programResults.size
    val showProvider = ui.source.activeProviders.size > 1

    val filterLabels = listOf(
        stringResource(R.string.im_search_kind_all),
        stringResource(R.string.im_search_kind_live),
        stringResource(R.string.im_search_kind_vod),
        stringResource(R.string.im_search_kind_series),
    )

    fun exitEditingToResults() {
        focusManager.clearFocus()
        editing = false
        runCatching { rootFocus.requestFocus() }
        if (totalRows > 0) {
            zone = SearchZone.LIST
            listIndex = 0
        } else {
            zone = SearchZone.TOP
        }
    }

    LaunchedEffect(query, filter, totalRows) {
        if (listIndex > totalRows - 1) listIndex = (totalRows - 1).coerceAtLeast(0)
        if (zone == SearchZone.LIST && totalRows == 0) zone = SearchZone.TOP
    }
    LaunchedEffect(listIndex, totalRows) {
        if (totalRows > 0) {
            val visible = listState.layoutInfo.visibleItemsInfo
            val first = visible.firstOrNull()?.index ?: 0
            val last = visible.lastOrNull()?.index ?: 0
            if (listIndex < first || listIndex > last) {
                listState.scrollToItem((listIndex - 2).coerceAtLeast(0))
            }
        }
    }
    LaunchedEffect(editing) {
        if (editing) {
            withFrameNanos { }
            runCatching { searchFocus.requestFocus() }
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }
    LaunchedEffect(Unit) { onRequestEpg() }
    LaunchedEffect(trimmed, filter, ui.source.activeListIds) {
        val kind = filterKind(filter)
        if (trimmed.length < 2 || kind == ChannelKind.LIVE) {
            onClearRemoteSearch()
        } else {
            delay(400)
            onSearchRemote(trimmed, kind)
        }
    }

    fun activateResult(result: ImSearchResult) {
        val channel = result.channel
        if (channel.kind == ChannelKind.LIVE) onPlay(channel, result.listId) else onOpenDetails(channel, result.listId)
    }

    fun activateListIndex(index: Int) {
        if (index < results.size) {
            results.getOrNull(index)?.let { activateResult(it) }
        } else {
            programResults.getOrNull(index - results.size)?.let { program ->
                onPlay(program.channel, program.listId)
            }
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
                if (editing) {
                    when (key) {
                        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                            if (action == KeyEvent.ACTION_UP) exitEditingToResults()
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (action == KeyEvent.ACTION_DOWN) exitEditingToResults()
                            return@onPreviewKeyEvent true
                        }
                        else -> return@onPreviewKeyEvent false
                    }
                }
                if (key == KeyEvent.KEYCODE_MENU && action == KeyEvent.ACTION_DOWN) {
                    onOpenMenu(); return@onPreviewKeyEvent true
                }
                val center = key == KeyEvent.KEYCODE_DPAD_CENTER ||
                    key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER
                if (center) {
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                        when (zone) {
                            SearchZone.TOP -> when (topIndex) {
                                0 -> onOpenMenu()
                                1 -> {
                                    editing = true
                                    runCatching { searchFocus.requestFocus() }
                                }
                                else -> {
                                    filter = topIndex - 2
                                    if (results.isNotEmpty()) {
                                        zone = SearchZone.LIST
                                        listIndex = 0
                                    }
                                }
                            }
                            SearchZone.LIST -> activateListIndex(listIndex)
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                if (key != KeyEvent.KEYCODE_DPAD_UP && key != KeyEvent.KEYCODE_DPAD_DOWN &&
                    key != KeyEvent.KEYCODE_DPAD_LEFT && key != KeyEvent.KEYCODE_DPAD_RIGHT
                ) return@onPreviewKeyEvent false
                if (action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent true
                when (zone) {
                    SearchZone.TOP -> when (key) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> topIndex = (topIndex - 1 + 6) % 6
                        KeyEvent.KEYCODE_DPAD_RIGHT -> topIndex = (topIndex + 1) % 6
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (totalRows > 0) {
                                zone = SearchZone.LIST
                                listIndex = 0
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (topIndex >= 2) topIndex = 1
                        }
                    }
                    SearchZone.LIST -> when (key) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (listIndex > 0) listIndex -= 1
                            else {
                                zone = SearchZone.TOP
                                topIndex = 2 + filter
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (listIndex < totalRows - 1) listIndex += 1
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (listIndex == 0) {
                                zone = SearchZone.TOP
                                topIndex = 2 + filter
                            }
                        }
                    }
                }
                true
            }
            .pointerInput(Unit) { detectTapGestures { rootFocus.requestFocus() } },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ImMenuButton(
                    focused = zone == SearchZone.TOP && topIndex == 0,
                    onClick = onOpenMenu,
                    size = 42.dp,
                )
                Spacer(Modifier.width(12.dp))
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(23.dp))
                        .background(ImColors.Menu)
                        .border(
                            width = if ((zone == SearchZone.TOP && topIndex == 1) || editing) 2.dp else 1.dp,
                            color = if ((zone == SearchZone.TOP && topIndex == 1) || editing) ImColors.Accent else ImColors.Outline,
                            shape = RoundedCornerShape(23.dp),
                        )
                        .imTap {
                            rootFocus.requestFocus()
                            zone = SearchZone.TOP
                            topIndex = 1
                            editing = true
                        }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = ImColors.TextDim,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = stringResource(R.string.im_search_placeholder),
                                color = ImColors.TextMuted,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFocus)
                                .onFocusChanged { state ->
                                    editing = state.isFocused
                                },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = ImColors.Text,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 15.sp,
                            ),
                            cursorBrush = SolidColor(ImColors.Accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            decorationBox = { inner -> if (query.isNotEmpty() || editing) inner() },
                        )
                    }
                    if (query.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(50))
                                .imTap { query = "" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = null,
                                tint = ImColors.TextDim,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                filterLabels.forEachIndexed { index, label ->
                    ImPill(
                        text = label,
                        focused = zone == SearchZone.TOP && topIndex == index + 2,
                        selected = filter == index,
                        onClick = {
                            rootFocus.requestFocus()
                            zone = SearchZone.TOP
                            topIndex = index + 2
                            filter = index
                        },
                        height = 32.dp,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            when {
                trimmed.isEmpty() -> ImStatusView(
                    iconRes = null,
                    title = stringResource(R.string.im_search_title),
                    subtitle = stringResource(R.string.im_search_placeholder),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                results.isEmpty() && programResults.isEmpty() && remoteSearching -> ImStatusView(
                    iconRes = null,
                    title = stringResource(R.string.im_search_loading),
                    subtitle = stringResource(R.string.im_search_loading_hint),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                results.isEmpty() && programResults.isEmpty() -> ImStatusView(
                    iconRes = R.drawable.ic_search_menu,
                    title = stringResource(R.string.im_search_empty_title),
                    subtitle = remoteError ?: stringResource(R.string.im_search_empty_hint),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                else -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.im_search_title),
                            color = ImColors.TextDim,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 12.sp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = totalRows.toString(),
                            color = ImColors.Text,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        if (programResults.isNotEmpty()) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "· ${stringResource(R.string.im_search_programs_section)} ${programResults.size}",
                                color = ImColors.TextDim,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = 4.dp,
                            bottom = 24.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(results, key = { _, item -> item.key }) { index, item ->
                            val channel = item.channel
                            val focused = zone == SearchZone.LIST && index == listIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(60.dp)
                                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                                    .background(if (focused) ImColors.Accent else ImColors.Menu)
                                    .then(
                                        if (focused) Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(ImDimens.CardRadius))
                                        else Modifier
                                    )
                                    .imTap {
                                        rootFocus.requestFocus()
                                        activateResult(item)
                                    }
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ImLogo(
                                    logoUrl = channel.logo,
                                    name = channel.name,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(8.dp)),
                                    letterSize = 16,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = channel.name,
                                        color = ImColors.Text,
                                        fontFamily = FontFamily.SansSerif,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val subtitle = buildList {
                                        add(stringResource(ImFormat.kindLabelRes(channel.kind)))
                                        if (showProvider) {
                                            item.providerName?.takeIf { it.isNotBlank() }?.let(::add)
                                        }
                                        add(
                                            channel.group?.takeIf { it.isNotBlank() }
                                                ?: stringResource(R.string.guide_uncategorized),
                                        )
                                    }.joinToString(" · ")
                                    Text(
                                        text = subtitle,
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
                        if (programResults.isNotEmpty()) {
                            if (results.isNotEmpty()) {
                                item(key = "programs_section_header") {
                                    Text(
                                        text = stringResource(R.string.im_search_programs_section),
                                        color = ImColors.TextDim,
                                        fontFamily = FontFamily.SansSerif,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                                    )
                                }
                            }
                            itemsIndexed(
                                programResults,
                                key = { _, item -> "program_${item.key}" },
                            ) { programIndex, item ->
                                val program = item.program
                                val rowIndex = results.size + programIndex
                                val focused = zone == SearchZone.LIST && rowIndex == listIndex
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(66.dp)
                                        .clip(RoundedCornerShape(ImDimens.CardRadius))
                                        .background(if (focused) ImColors.Accent else ImColors.Menu)
                                        .then(
                                            if (focused) {
                                                Modifier.border(
                                                    1.5.dp,
                                                    ImColors.Text,
                                                    RoundedCornerShape(ImDimens.CardRadius),
                                                )
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .imTap {
                                            rootFocus.requestFocus()
                                            activateListIndex(rowIndex)
                                        }
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = program.title,
                                            color = ImColors.Text,
                                            fontFamily = FontFamily.SansSerif,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val timeRange = "${ImFormat.clockTime24(program.startMs)} – " +
                                            ImFormat.clockTime24(program.endMs)
                                        val subtitle = buildList {
                                            add(item.channel.name)
                                            add(GuidePrograms.dayLabel(program.startMs))
                                            add(timeRange)
                                            if (showProvider) {
                                                item.providerName?.takeIf { it.isNotBlank() }?.let(::add)
                                            }
                                        }.joinToString(" · ")
                                        Text(
                                            text = subtitle,
                                            color = if (focused) ImColors.Text else ImColors.TextDim,
                                            fontFamily = FontFamily.SansSerif,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        tint = ImColors.Text,
                                        modifier = Modifier.size(22.dp),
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
