package com.jarvis.iptv.ui.player

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jarvis.iptv.ui.im.PhoneRemoteDialog
import androidx.compose.ui.window.DialogProperties
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.subtitles.SubtitleDelay
import com.jarvis.iptv.data.subtitles.SubtitleQuery
import com.jarvis.iptv.data.subtitles.SubtitleSearchResult
import com.jarvis.iptv.data.subtitles.SubtitleTitle
import com.jarvis.iptv.ui.im.ImColors
import com.jarvis.iptv.ui.im.ImDimens
import com.jarvis.iptv.ui.im.ImNativeButton
import com.jarvis.iptv.ui.im.ImTextField
import com.jarvis.iptv.ui.im.imTap
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal enum class SubtitleMenuAction { OFF, EMBEDDED, EXTERNAL, SEARCH, DELAY, ADVANCE, RESET }

internal data class SubtitleMenuRow(
    val action: SubtitleMenuAction,
    val label: String,
    val selected: Boolean = false,
    val embeddedIndex: Int = -1,
)

internal fun buildSubtitleMenuRows(
    offLabel: String,
    embeddedLabels: List<String>,
    externalLabel: String?,
    externalSelected: Boolean,
    selectedEmbeddedIndex: Int,
    searchLabel: String,
    allowSearch: Boolean,
    delayIncreaseLabel: String,
    delayDecreaseLabel: String,
    delayResetLabel: String,
): List<SubtitleMenuRow> = buildList {
    val offSelected = selectedEmbeddedIndex < 0 && !externalSelected
    add(SubtitleMenuRow(SubtitleMenuAction.OFF, offLabel, selected = offSelected))
    embeddedLabels.forEachIndexed { index, label ->
        add(
            SubtitleMenuRow(
                action = SubtitleMenuAction.EMBEDDED,
                label = label,
                selected = index == selectedEmbeddedIndex,
                embeddedIndex = index,
            ),
        )
    }
    if (externalLabel != null) {
        add(SubtitleMenuRow(SubtitleMenuAction.EXTERNAL, externalLabel, selected = externalSelected))
    }
    if (allowSearch) add(SubtitleMenuRow(SubtitleMenuAction.SEARCH, searchLabel))
    add(SubtitleMenuRow(SubtitleMenuAction.DELAY, delayIncreaseLabel))
    add(SubtitleMenuRow(SubtitleMenuAction.ADVANCE, delayDecreaseLabel))
    add(SubtitleMenuRow(SubtitleMenuAction.RESET, delayResetLabel))
}

/** Subtitle selection menu (D-pad + touch) with embedded/external tracks, search and delay. */
@Composable
internal fun PlayerSubtitleMenuDialog(
    channelKind: ChannelKind,
    embeddedLabels: List<String>,
    selectedEmbeddedIndex: Int,
    externalAttached: Boolean,
    externalSelected: Boolean,
    delayMs: Long,
    onSelectOff: () -> Unit,
    onSelectEmbedded: (Int) -> Unit,
    onSelectExternal: () -> Unit,
    onOpenSearch: () -> Unit,
    onDelayChange: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val rootFocus = remember { FocusRequester() }
    var focusIndex by remember { mutableIntStateOf(0) }
    var centerDownSeen by remember { mutableStateOf(false) }
    val externalLabel = if (externalAttached) stringResource(R.string.im_subtitle_external_label) else null
    val allowSearch = channelKind != ChannelKind.LIVE
    val rows = buildSubtitleMenuRows(
        offLabel = stringResource(R.string.im_subtitle_off),
        embeddedLabels = embeddedLabels,
        externalLabel = externalLabel,
        externalSelected = externalSelected,
        selectedEmbeddedIndex = selectedEmbeddedIndex,
        searchLabel = stringResource(R.string.im_subtitle_search),
        allowSearch = allowSearch,
        delayIncreaseLabel = stringResource(R.string.im_subtitle_delay_increase),
        delayDecreaseLabel = stringResource(R.string.im_subtitle_delay_decrease),
        delayResetLabel = stringResource(R.string.im_subtitle_delay_reset),
    )
    val safeIndex = focusIndex.coerceIn(0, rows.lastIndex.coerceAtLeast(0))
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }
    LaunchedEffect(rows.size) {
        if (focusIndex > rows.lastIndex) focusIndex = rows.lastIndex.coerceAtLeast(0)
    }
    LaunchedEffect(safeIndex, rows.size) {
        val visible = listState.layoutInfo.visibleItemsInfo
        if (rows.isNotEmpty() && visible.isNotEmpty()) {
            val first = visible.first().index
            val last = visible.last().index
            when {
                safeIndex < first -> listState.animateScrollToItem(safeIndex)
                safeIndex > last -> listState.animateScrollToItem((safeIndex - 2).coerceAtLeast(0))
            }
        }
    }

    fun activate(index: Int) {
        val row = rows.getOrNull(index) ?: return
        when (row.action) {
            SubtitleMenuAction.OFF -> onSelectOff()
            SubtitleMenuAction.EMBEDDED -> onSelectEmbedded(row.embeddedIndex)
            SubtitleMenuAction.EXTERNAL -> onSelectExternal()
            SubtitleMenuAction.SEARCH -> onOpenSearch()
            SubtitleMenuAction.DELAY -> onDelayChange(SubtitleDelay.adjust(delayMs, SubtitleDelay.STEP_MS))
            SubtitleMenuAction.ADVANCE -> onDelayChange(SubtitleDelay.adjust(delayMs, -SubtitleDelay.STEP_MS))
            SubtitleMenuAction.RESET -> onDelayChange(0L)
        }
    }

    PhoneRemoteDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ImColors.Scrim)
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
                            if (action == KeyEvent.ACTION_DOWN) {
                                if (native.repeatCount == 0) centerDownSeen = true
                            } else if (action == KeyEvent.ACTION_UP) {
                                val activateNow = centerDownSeen && native.repeatCount == 0
                                centerDownSeen = false
                                if (activateNow) activate(safeIndex)
                            }
                            true
                        }

                        key == KeyEvent.KEYCODE_DPAD_UP && action == KeyEvent.ACTION_DOWN -> {
                            if (safeIndex > 0) focusIndex = safeIndex - 1
                            true
                        }

                        key == KeyEvent.KEYCODE_DPAD_DOWN && action == KeyEvent.ACTION_DOWN -> {
                            if (safeIndex < rows.lastIndex) focusIndex = safeIndex + 1
                            true
                        }

                        (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE) &&
                            action == KeyEvent.ACTION_UP && native.repeatCount == 0 -> {
                            onDismiss()
                            true
                        }

                        key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE -> true
                        else -> false
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                    .padding(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.im_subtitle_dialog_title),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.im_subtitle_delay_value, SubtitleDelay.format(delayMs)),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
                if (!allowSearch) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.im_subtitle_search_live_hint),
                        color = ImColors.TextMuted,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 11.sp,
                    )
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    itemsIndexed(
                        rows,
                        key = { index, row -> "${row.action.name}|${row.embeddedIndex}|$index" },
                    ) { index, row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .clip(RoundedCornerShape(ImDimens.CardRadius))
                                .background(if (index == safeIndex) ImColors.Accent else ImColors.ButtonIdle)
                                .then(
                                    if (index == safeIndex) {
                                        Modifier.border(
                                            1.5.dp,
                                            ImColors.Text,
                                            RoundedCornerShape(ImDimens.CardRadius),
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .imTap { focusIndex = index; activate(index) }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = row.label,
                                color = ImColors.Text,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 14.sp,
                                fontWeight = if (index == safeIndex) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (row.selected) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "✓",
                                    color = ImColors.Text,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Manual OpenSubtitles search dialog with editable title/year/season/episode fields. */
@Composable
internal fun PlayerSubtitleSearchDialog(
    listId: String?,
    initialTitle: String,
    initialYear: String,
    initialImdbId: String = "",
    showSeriesFields: Boolean,
    initialSeason: String,
    initialEpisode: String,
    onSearch: suspend (SubtitleQuery) -> Result<List<SubtitleSearchResult>>,
    onDownload: suspend (SubtitleSearchResult, SubtitleQuery) -> Result<File>,
    onApplied: (File) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(initialTitle) }
    var year by remember { mutableStateOf(initialYear) }
    var imdbId by remember { mutableStateOf(initialImdbId) }
    var season by remember { mutableStateOf(initialSeason) }
    var episode by remember { mutableStateOf(initialEpisode) }
    var loading by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<SubtitleSearchResult>>(emptyList()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val titleFocus = remember { FocusRequester() }
    val searchFailedLabel = stringResource(R.string.im_subtitle_search_failed)
    val applyFailedLabel = stringResource(R.string.im_subtitle_apply_failed)

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { titleFocus.requestFocus() }
    }

    fun buildQuery(): SubtitleQuery = SubtitleQuery(
        title = title.trim(),
        year = year.trim().toIntOrNull(),
        season = if (showSeriesFields) season.trim().toIntOrNull() else null,
        episode = if (showSeriesFields) episode.trim().toIntOrNull() else null,
        language = "ro",
        listId = listId,
        imdbId = SubtitleTitle.normalizeImdbId(imdbId),
    )

    fun runSearch() {
        if (loading || downloading) return
        val query = buildQuery()
        if (query.title.isBlank() && query.imdbId == null) {
            searched = true
            results = emptyList()
            errorMessage = searchFailedLabel
            return
        }
        loading = true
        searched = true
        errorMessage = null
        results = emptyList()
        scope.launch {
            val outcome = try {
                onSearch(query)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            } finally {
                loading = false
            }
            outcome.fold(
                onSuccess = { list -> results = list },
                onFailure = { error -> errorMessage = error.message?.takeIf { it.isNotBlank() } ?: searchFailedLabel },
            )
        }
    }

    fun pick(result: SubtitleSearchResult) {
        if (downloading || loading) return
        downloading = true
        errorMessage = null
        val query = buildQuery()
        scope.launch {
            val outcome = try {
                onDownload(result, query)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            } finally {
                downloading = false
            }
            outcome.fold(
                onSuccess = { file -> onApplied(file) },
                onFailure = { error -> errorMessage = error.message?.takeIf { it.isNotBlank() } ?: applyFailedLabel },
            )
        }
    }

    PhoneRemoteDialog(
        onDismissRequest = { if (!downloading) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ImColors.Scrim),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                    .padding(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.im_subtitle_search_title),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 430.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "subtitle_search_title_field") {
                        ImTextField(
                            value = title,
                            onValueChange = { title = it },
                            placeholder = stringResource(R.string.im_subtitle_field_title),
                            modifier = Modifier.focusRequester(titleFocus),
                        )
                    }
                    item(key = "subtitle_search_imdb_field") {
                        ImTextField(
                            value = imdbId,
                            onValueChange = { imdbId = it.trim().take(24) },
                            placeholder = stringResource(R.string.im_subtitle_field_imdb),
                        )
                    }
                    item(key = "subtitle_search_year_field") {
                        if (showSeriesFields) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ImTextField(
                                    value = year,
                                    onValueChange = { year = it.filter { ch -> ch.isDigit() }.take(4) },
                                    placeholder = stringResource(R.string.im_subtitle_field_year),
                                    keyboardType = KeyboardType.Number,
                                    modifier = Modifier.weight(1f),
                                )
                                ImTextField(
                                    value = season,
                                    onValueChange = { season = it.filter { ch -> ch.isDigit() }.take(3) },
                                    placeholder = stringResource(R.string.im_subtitle_field_season),
                                    keyboardType = KeyboardType.Number,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else {
                            ImTextField(
                                value = year,
                                onValueChange = { year = it.filter { ch -> ch.isDigit() }.take(4) },
                                placeholder = stringResource(R.string.im_subtitle_field_year),
                                keyboardType = KeyboardType.Number,
                            )
                        }
                    }
                    if (showSeriesFields) {
                        item(key = "subtitle_search_episode_field") {
                            ImTextField(
                                value = episode,
                                onValueChange = { episode = it.filter { ch -> ch.isDigit() }.take(4) },
                                placeholder = stringResource(R.string.im_subtitle_field_episode),
                                keyboardType = KeyboardType.Number,
                            )
                        }
                    }
                    item(key = "subtitle_search_actions") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ImNativeButton(
                                label = stringResource(R.string.im_subtitle_search_action),
                                onClick = { runSearch() },
                                primary = true,
                                enabled = !loading && !downloading,
                                modifier = Modifier.weight(1f),
                            )
                            ImNativeButton(
                                label = stringResource(R.string.im_subtitle_back),
                                onClick = onDismiss,
                                enabled = !downloading,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    if (loading) {
                        item(key = "subtitle_search_loading") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = ImColors.Accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.width(22.dp).height(22.dp),
                                )
                                Text(
                                    text = stringResource(R.string.im_subtitle_search_loading),
                                    color = ImColors.TextDim,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    }
                    if (downloading) {
                        item(key = "subtitle_search_downloading") {
                            Text(
                                text = stringResource(R.string.im_subtitle_downloading),
                                color = ImColors.TextDim,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 13.sp,
                            )
                        }
                    }
                    errorMessage?.let { message ->
                        item(key = "subtitle_search_error") {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = message,
                                    color = ImColors.Danger,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 13.sp,
                                )
                                ImNativeButton(
                                    label = stringResource(R.string.im_subtitle_search_retry),
                                    onClick = { runSearch() },
                                    enabled = !loading && !downloading,
                                )
                            }
                        }
                    }
                    if (searched && !loading && errorMessage == null && results.isEmpty()) {
                        item(key = "subtitle_search_empty") {
                            Text(
                                text = stringResource(R.string.im_subtitle_search_empty),
                                color = ImColors.TextDim,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 13.sp,
                            )
                        }
                    }
                    itemsIndexed(
                        results,
                        key = { index, result -> "subtitle_result|$index|${result.id}" },
                    ) { _, result ->
                        val metaParts = mutableListOf<String>()
                        result.year?.let { metaParts += it.toString() }
                        val seasonNumber = result.season
                        val episodeNumber = result.episode
                        if (seasonNumber != null && episodeNumber != null) {
                            metaParts += "S%02dE%02d".format(seasonNumber, episodeNumber)
                        }
                        val meta = metaParts.joinToString(" · ").ifEmpty {
                            result.format.ifBlank { "SRT" }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(ImColors.CardAlt)
                                .clickable(enabled = !loading && !downloading) { pick(result) }
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = result.releaseName.ifBlank { result.fileName }.ifBlank { result.id },
                                color = ImColors.Text,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(
                                    R.string.im_subtitle_result_meta,
                                    meta,
                                    result.downloads,
                                ),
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
        }
    }
}
