package com.jarvis.iptv.ui.im

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.model.SourceMode
import com.jarvis.iptv.data.remote.UrlSafety
import com.jarvis.iptv.ui.JarvisUiState
import com.jarvis.iptv.ui.JarvisViewModel
import com.jarvis.iptv.ui.sources.readM3uUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val IM_MAC_REGEX = Regex("^([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}$")
private const val IM_TOAST_MS = 2600L

private const val TAB_ADD = 0
private const val TAB_SAVED = 1
private const val TAB_CACHE = 2

@Composable
internal fun ImPlaylistsScreen(
    ui: JarvisUiState,
    viewModel: JarvisViewModel,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(TAB_ADD) }
    var fileToast by remember { mutableStateOf<String?>(null) }
    var readingFile by remember { mutableStateOf(false) }
    val fileReadFailedToast = stringResource(R.string.settings_toast_file_read_failed)
    val noFilePickerToast = stringResource(R.string.settings_toast_no_file_picker)

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                readingFile = true
                try {
                    val text = readM3uUri(context, uri)
                    viewModel.loadM3uFile(text)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    fileToast = error.message ?: fileReadFailedToast
                } finally {
                    readingFile = false
                }
            }
        }
    }

    LaunchedEffect(fileToast) {
        if (fileToast != null) {
            delay(IM_TOAST_MS)
            fileToast = null
        }
    }

    val busy = ui.source.loading || readingFile

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ImColors.Bg)
            .imePadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ImNativeIconButton(
                    iconRes = R.drawable.ic_menu_im,
                    onClick = onOpenMenu,
                    size = 42.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.im_playlists_title),
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val sourceText = ui.source.source?.let { sourceLabel(it) }
                        ?: stringResource(R.string.im_tab_add_playlist)
                    Text(
                        text = stringResource(R.string.im_playlists_active_source) + " · " + sourceText,
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (ui.source.loading) {
                    CircularProgressIndicator(
                        color = ImColors.Accent,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ImNativeButton(
                    label = stringResource(R.string.im_tab_add_playlist),
                    onClick = { tab = TAB_ADD },
                    selected = tab == TAB_ADD,
                    height = 40.dp,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.weight(1f),
                )
                ImNativeButton(
                    label = stringResource(R.string.im_tab_saved_lists),
                    onClick = { tab = TAB_SAVED },
                    selected = tab == TAB_SAVED,
                    height = 40.dp,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.weight(1f),
                )
                ImNativeButton(
                    label = stringResource(R.string.im_tab_active_cache),
                    onClick = { tab = TAB_CACHE },
                    selected = tab == TAB_CACHE,
                    height = 40.dp,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))

            when (tab) {
                TAB_ADD -> AddPlaylistTab(
                    ui = ui,
                    busy = busy,
                    readingFile = readingFile,
                    fileToast = fileToast,
                    onSubmit = viewModel::submit,
                    onListNameChange = viewModel::onListNameChange,
                    onModeChange = viewModel::onModeChange,
                    onM3uUrlChange = viewModel::onM3uUrlChange,
                    onM3uMacChange = viewModel::onM3uMacChange,
                    onHostChange = viewModel::onHostChange,
                    onUsernameChange = viewModel::onUsernameChange,
                    onPasswordChange = viewModel::onPasswordChange,
                    onPortalChange = viewModel::onPortalChange,
                    onMacChange = viewModel::onMacChange,
                    onPickFile = {
                        try {
                            filePicker.launch(arrayOf("*/*"))
                        } catch (error: Exception) {
                            fileToast = error.message ?: noFilePickerToast
                        }
                    },
                )

                TAB_SAVED -> SavedListsTab(
                    ui = ui,
                    busy = busy,
                    onSaveCurrent = viewModel::saveCurrentList,
                    onActivate = viewModel::activateSavedList,
                    onDelete = viewModel::deleteSavedList,
                    onGoAdd = { tab = TAB_ADD },
                )

                else -> ActiveCacheTab(
                    ui = ui,
                    busy = busy,
                    onPurge = viewModel::clearSource,
                    onGoAdd = { tab = TAB_ADD },
                )
            }
        }
    }
}

@Composable
private fun AddPlaylistTab(
    ui: JarvisUiState,
    busy: Boolean,
    readingFile: Boolean,
    fileToast: String?,
    onSubmit: () -> Unit,
    onListNameChange: (String) -> Unit,
    onModeChange: (SourceMode) -> Unit,
    onM3uUrlChange: (String) -> Unit,
    onM3uMacChange: (String) -> Unit,
    onHostChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onPortalChange: (String) -> Unit,
    onMacChange: (String) -> Unit,
    onPickFile: () -> Unit,
) {
    val draft = ui.draft
    val loadingLabel = stringResource(R.string.im_tab_loading)
    val loadUrlLabel = if (ui.source.loading) loadingLabel else stringResource(R.string.settings_load_url)
    val syncXtreamLabel = if (ui.source.loading) loadingLabel else stringResource(R.string.settings_sync_xtream)
    val syncStalkerLabel = if (ui.source.loading) loadingLabel else stringResource(R.string.settings_sync_stalker)
    val m3uMacInvalid = draft.m3uMac.isNotBlank() && !IM_MAC_REGEX.matches(draft.m3uMac.trim())
    val stalkerMacInvalid = draft.mac.isNotBlank() && !IM_MAC_REGEX.matches(draft.mac.trim())
    val macInvalidText = stringResource(R.string.settings_mac_invalid)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "list_name") {
            Column(modifier = Modifier.fillMaxWidth()) {
                ImFieldLabel(stringResource(R.string.settings_list_name_label))
                ImTextField(
                    value = draft.listName,
                    onValueChange = onListNameChange,
                    placeholder = stringResource(R.string.settings_list_name_placeholder),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.settings_list_name_hint),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
            }
        }

        item(key = "mode") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ModeTab(
                    label = "M3U",
                    selected = draft.mode == SourceMode.M3U_URL,
                    onClick = { onModeChange(SourceMode.M3U_URL) },
                    modifier = Modifier.weight(1f),
                )
                ModeTab(
                    label = "XTREAM",
                    selected = draft.mode == SourceMode.XTREAM,
                    onClick = { onModeChange(SourceMode.XTREAM) },
                    modifier = Modifier.weight(1f),
                )
                ModeTab(
                    label = "STALKER MAC",
                    selected = draft.mode == SourceMode.STALKER,
                    onClick = { onModeChange(SourceMode.STALKER) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item(key = "form_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline.copy(alpha = 0.6f), RoundedCornerShape(ImDimens.CardRadius))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (draft.mode) {
                    SourceMode.M3U_URL -> {
                        ImFieldLabel(stringResource(R.string.settings_m3u_playlist_url_label))
                        ImTextField(
                            value = draft.m3uUrl,
                            onValueChange = onM3uUrlChange,
                            placeholder = "https://example.com/playlist.m3u",
                            keyboardType = KeyboardType.Uri,
                        )
                        ImFieldLabel(stringResource(R.string.settings_m3u_mac_optional_label))
                        ImTextField(
                            value = draft.m3uMac,
                            onValueChange = { onM3uMacChange(it.take(17)) },
                            placeholder = "00:1A:79:12:34:56",
                            capitalization = KeyboardCapitalization.Characters,
                            isError = m3uMacInvalid,
                        )
                        if (m3uMacInvalid) {
                            HintText(macInvalidText, error = true)
                        } else {
                            HintText(stringResource(R.string.settings_m3u_mac_hint))
                        }
                        ImNativeButton(
                            label = loadUrlLabel,
                            onClick = onSubmit,
                            enabled = draft.formReady && !busy && !m3uMacInvalid,
                            primary = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OrRow()
                        ImNativeButton(
                            label = if (readingFile) stringResource(R.string.im_loading)
                            else stringResource(R.string.settings_select_local_m3u),
                            onClick = onPickFile,
                            enabled = draft.formReady && !busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    SourceMode.XTREAM -> {
                        ImFieldLabel(stringResource(R.string.settings_xtream_host_label))
                        ImTextField(
                            value = draft.host,
                            onValueChange = onHostChange,
                            placeholder = "http://server.tld:8080",
                            keyboardType = KeyboardType.Uri,
                        )
                        ImFieldLabel(stringResource(R.string.settings_username_label))
                        ImTextField(
                            value = draft.username,
                            onValueChange = onUsernameChange,
                            placeholder = stringResource(R.string.settings_username_placeholder),
                        )
                        ImFieldLabel(stringResource(R.string.settings_password_label))
                        ImTextField(
                            value = draft.password,
                            onValueChange = onPasswordChange,
                            placeholder = "••••••••",
                            keyboardType = KeyboardType.Password,
                            visualTransformation = PasswordVisualTransformation(),
                        )
                        HintText(stringResource(R.string.settings_xtream_credentials_hint))
                        ImNativeButton(
                            label = syncXtreamLabel,
                            onClick = onSubmit,
                            enabled = draft.formReady && !busy,
                            primary = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    SourceMode.STALKER -> {
                        ImFieldLabel(stringResource(R.string.settings_stalker_portal_label))
                        ImTextField(
                            value = draft.portal,
                            onValueChange = onPortalChange,
                            placeholder = "http://portal.example:8080/c/",
                            keyboardType = KeyboardType.Uri,
                        )
                        ImFieldLabel(stringResource(R.string.settings_stalker_mac_label))
                        ImTextField(
                            value = draft.mac,
                            onValueChange = { onMacChange(it.take(17)) },
                            placeholder = "00:1A:79:12:34:56",
                            capitalization = KeyboardCapitalization.Characters,
                            isError = stalkerMacInvalid,
                        )
                        if (stalkerMacInvalid) {
                            HintText(macInvalidText, error = true)
                        }
                        HintText(stringResource(R.string.settings_stalker_hint))
                        ImNativeButton(
                            label = syncStalkerLabel,
                            onClick = onSubmit,
                            enabled = draft.formReady && !busy && !stalkerMacInvalid,
                            primary = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        fileToast?.let { message ->
            item(key = "file_toast") {
                Text(
                    text = message,
                    color = ImColors.Danger,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ImColors.Danger.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        ui.source.error?.let { message ->
            item(key = "source_error") {
                Text(
                    text = message,
                    color = ImColors.Danger,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ImColors.Danger.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun ModeTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ImNativeButton(
        label = label,
        onClick = onClick,
        selected = selected,
        height = 40.dp,
        contentPadding = PaddingValues(horizontal = 8.dp),
        modifier = modifier,
    )
}

@Composable
private fun OrRow() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(ImColors.Outline.copy(alpha = 0.5f)),
        )
        Text(
            text = stringResource(R.string.settings_or),
            color = ImColors.TextMuted,
            fontFamily = FontFamily.SansSerif,
            fontSize = 11.sp,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(ImColors.Outline.copy(alpha = 0.5f)),
        )
    }
}

@Composable
private fun HintText(text: String, error: Boolean = false) {
    Text(
        text = text,
        color = if (error) ImColors.Danger else ImColors.TextDim,
        fontFamily = FontFamily.SansSerif,
        fontSize = 11.sp,
        lineHeight = 15.sp,
    )
}

@Composable
private fun SavedListsTab(
    ui: JarvisUiState,
    busy: Boolean,
    onSaveCurrent: () -> Unit,
    onActivate: (String) -> Unit,
    onDelete: (String) -> Unit,
    onGoAdd: () -> Unit,
) {
    val source = ui.source
    val activeSource = source.source
    val trimmedName = ui.draft.listName.trim()
    val saveLabel = if (trimmedName.isEmpty()) {
        stringResource(R.string.im_save_current)
    } else {
        stringResource(R.string.settings_save_named, trimmedName.take(28))
    }
    val activeInSaved = activeSource != null &&
        source.savedLists.any { it.source.sourceId == activeSource.sourceId }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (activeSource != null && source.channels.isNotEmpty()) {
            item(key = "save_current") {
                ImNativeButton(
                    label = saveLabel,
                    onClick = onSaveCurrent,
                    enabled = !busy,
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (activeSource != null && !activeInSaved) {
            item(key = "active_unsaved") {
                SavedListCard(
                    name = stringResource(R.string.im_saved_unsaved),
                    source = activeSource,
                    channelCount = source.channels.size,
                    active = true,
                    onActivate = null,
                    onDelete = null,
                    busy = busy,
                )
            }
        }
        if (source.savedLists.isEmpty()) {
            item(key = "empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(ImDimens.CardRadius))
                        .background(ImColors.Menu)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.im_saved_empty_none),
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = if (activeSource == null) {
                            stringResource(R.string.settings_saved_lists_empty_none)
                        } else {
                            stringResource(R.string.im_saved_empty_unsaved)
                        },
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                    ImNativeButton(
                        label = stringResource(R.string.im_tab_add_playlist),
                        onClick = onGoAdd,
                        height = 40.dp,
                    )
                }
            }
        }
        items(source.savedLists, key = { it.id }) { list ->
            val isActive = activeSource != null && list.source.sourceId == activeSource.sourceId
            SavedListCard(
                name = list.name,
                source = list.source,
                channelCount = list.channelCount,
                active = isActive,
                onActivate = if (isActive) null else ({ onActivate(list.id) }),
                onDelete = ({ onDelete(list.id) }),
                busy = busy,
            )
        }
    }
}

@Composable
private fun SavedListCard(
    name: String,
    source: SourceConfig,
    channelCount: Int,
    active: Boolean,
    onActivate: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    busy: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ImDimens.CardRadius))
            .background(if (active) ImColors.Accent.copy(alpha = 0.14f) else ImColors.Menu)
            .border(
                width = if (active) 1.5.dp else 1.dp,
                color = if (active) ImColors.Accent else ImColors.Outline.copy(alpha = 0.6f),
                shape = RoundedCornerShape(ImDimens.CardRadius),
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = name,
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (active) {
                Spacer(Modifier.width(8.dp))
                ImChip(
                    text = stringResource(R.string.im_list_active),
                    color = ImColors.Text,
                    background = ImColors.Accent,
                )
            }
        }
        Text(
            text = listTargetLabel(source),
            color = ImColors.TextDim,
            fontFamily = FontFamily.SansSerif,
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(R.string.settings_channel_count, channelCount),
            color = ImColors.TextMuted,
            fontFamily = FontFamily.SansSerif,
            fontSize = 11.sp,
        )
        if (onActivate != null || onDelete != null) {
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onActivate != null) {
                    ImNativeButton(
                        label = stringResource(R.string.im_activate),
                        onClick = onActivate,
                        enabled = !busy,
                        height = 38.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (onDelete != null) {
                    ImNativeButton(
                        label = stringResource(R.string.im_delete),
                        onClick = onDelete,
                        enabled = !busy,
                        height = 38.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveCacheTab(
    ui: JarvisUiState,
    busy: Boolean,
    onPurge: () -> Unit,
    onGoAdd: () -> Unit,
) {
    val source = ui.source
    val config = source.source
    if (config == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.im_cache_empty),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.settings_active_cache_empty),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
                ImNativeButton(
                    label = stringResource(R.string.im_tab_add_playlist),
                    onClick = onGoAdd,
                    primary = true,
                    height = 42.dp,
                )
            }
        }
        return
    }

    val liveCount = remember(source.channels) { source.channels.count { it.kind == ChannelKind.LIVE } }
    val vodCount = remember(source.channels) { source.channels.count { it.kind == ChannelKind.VOD } }
    val seriesCount = remember(source.channels) { source.channels.count { it.kind == ChannelKind.SERIES } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "cache_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline.copy(alpha = 0.6f), RoundedCornerShape(ImDimens.CardRadius))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.im_playlists_active_source),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = sourceLabel(config),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listTargetLabel(config),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CacheStat(
                        label = stringResource(R.string.im_cache_total),
                        value = source.channels.size,
                        modifier = Modifier.weight(1f),
                    )
                    CacheStat(
                        label = stringResource(R.string.im_cache_live),
                        value = liveCount,
                        modifier = Modifier.weight(1f),
                    )
                    CacheStat(
                        label = stringResource(R.string.im_cache_vod),
                        value = vodCount,
                        modifier = Modifier.weight(1f),
                    )
                    CacheStat(
                        label = stringResource(R.string.im_cache_series),
                        value = seriesCount,
                        modifier = Modifier.weight(1f),
                    )
                }
                ImNativeButton(
                    label = stringResource(R.string.im_purge_cache),
                    onClick = onPurge,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        ui.source.error?.let { message ->
            item(key = "cache_error") {
                Text(
                    text = message,
                    color = ImColors.Danger,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun CacheStat(
    label: String,
    value: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(ImColors.Card)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value.toString(),
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = label,
            color = ImColors.TextDim,
            fontFamily = FontFamily.SansSerif,
            fontSize = 10.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun listTargetLabel(source: SourceConfig): String = when (source) {
    is SourceConfig.M3uUrl -> stringResource(
        R.string.settings_source_m3u_url,
        UrlSafety.maskUrl(source.url),
    )
    is SourceConfig.M3uFile -> stringResource(R.string.settings_source_m3u_file)
    is SourceConfig.Xtream -> stringResource(
        R.string.settings_source_xtream_masked,
        UrlSafety.maskUrl(source.host),
    )
    is SourceConfig.Stalker -> stringResource(
        R.string.settings_source_stalker_masked,
        UrlSafety.maskMac(source.mac),
        UrlSafety.maskUrl(source.portal),
    )
}

@Composable
private fun sourceLabel(source: SourceConfig): String = when (source) {
    is SourceConfig.M3uUrl -> if (source.mac.isNullOrBlank()) "M3U" else "M3U + MAC"
    is SourceConfig.M3uFile -> stringResource(R.string.settings_source_m3u_file)
    is SourceConfig.Xtream -> stringResource(
        R.string.settings_source_xtream_full,
        source.username,
        compactHost(source.host),
    )
    is SourceConfig.Stalker -> stringResource(
        R.string.settings_source_stalker_full,
        source.mac,
        compactHost(source.portal),
    )
}

private fun compactHost(raw: String): String = raw
    .trim()
    .removePrefix("https://")
    .removePrefix("http://")
    .trimEnd('/')
