package com.jarvis.iptv.ui.im

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.SavedList
import com.jarvis.iptv.data.model.SavedListEdit
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.model.SourceMode
import com.jarvis.iptv.data.remote.UrlSafety
import com.jarvis.iptv.ui.JarvisUiState
import com.jarvis.iptv.ui.JarvisViewModel
import com.jarvis.iptv.ui.components.TvTextFieldGate
import com.jarvis.iptv.ui.sources.readM3uUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val IM_MAC_REGEX = Regex("^([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}$")
private const val IM_TOAST_MS = 2600L

private const val VIEW_MANAGER = 0
private const val VIEW_ADD = 1

private val PlaylistBgTop = Color(0xFF27323E)
private val PlaylistBgMid = Color(0xFF455463)
private val PlaylistBgBottom = Color(0xFF2A3541)
private val PlaylistCyan = Color(0xFF2CC7F2)
private val PlaylistGlass = Color(0x29FFFFFF)
private val PlaylistGlassBorder = Color(0x66FFFFFF)
private val PlaylistFocusBg = Color(0xFFF0F4F7)
private val PlaylistFocusText = Color(0xFF14212B)

@Composable
internal fun ImPlaylistsScreen(
    ui: JarvisUiState,
    viewModel: JarvisViewModel,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var view by rememberSaveable { mutableIntStateOf(VIEW_MANAGER) }
    var modifyListId by rememberSaveable { mutableStateOf<String?>(null) }
    var primaryCachePickerOpen by rememberSaveable { mutableStateOf(false) }
    var secondaryCacheSlotPicker by rememberSaveable { mutableStateOf<Int?>(null) }
    var fileToast by remember { mutableStateOf<String?>(null) }
    var readingFile by remember { mutableStateOf(false) }
    var phoneReceiveOpen by rememberSaveable { mutableStateOf(false) }
    val fileReadFailedToast = stringResource(R.string.settings_toast_file_read_failed)
    val noFilePickerToast = stringResource(R.string.settings_toast_no_file_picker)
    val isWide = rememberIsTvLayout()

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
    LaunchedEffect(modifyListId, ui.source.savedLists) {
        if (modifyListId != null && ui.source.savedLists.none { it.id == modifyListId }) {
            modifyListId = null
        }
    }

    val busy = ui.source.loading || readingFile
    val launchPicker: () -> Unit = {
        try {
            filePicker.launch(arrayOf("*/*"))
        } catch (error: Exception) {
            fileToast = error.message ?: noFilePickerToast
        }
    }

    BackHandler(enabled = view == VIEW_ADD) {
        view = VIEW_MANAGER
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(PlaylistBgTop, PlaylistBgMid, PlaylistBgBottom),
                ),
            )
            .imePadding(),
    ) {
        if (view == VIEW_ADD) {
            AddPlaylistView(
                ui = ui,
                busy = busy,
                readingFile = readingFile,
                fileToast = null,
                isWide = isWide,
                onBack = { view = VIEW_MANAGER },
                onSubmit = viewModel::submit,
                onListNameChange = viewModel::onListNameChange,
                onModeChange = viewModel::onModeChange,
                onM3uUrlChange = viewModel::onM3uUrlChange,
                onM3uMacChange = viewModel::onM3uMacChange,
                onEpgUrlChange = viewModel::onEpgUrlChange,
                onHostChange = viewModel::onHostChange,
                onUsernameChange = viewModel::onUsernameChange,
                onPasswordChange = viewModel::onPasswordChange,
                onPortalChange = viewModel::onPortalChange,
                onMacChange = viewModel::onMacChange,
                onPickFile = launchPicker,
                onReceiveFromPhone = { phoneReceiveOpen = true },
            )
        } else {
            PlaylistManagerView(
                ui = ui,
                busy = busy,
                isWide = isWide,
                onOpenMenu = onOpenMenu,
                onSaveCurrent = viewModel::saveCurrentList,
                onActivate = viewModel::activateSavedList,
                onDeactivate = viewModel::deactivateSavedList,
                onModify = { list -> modifyListId = list.id },
                onDelete = viewModel::deleteSavedList,
                onMove = viewModel::moveSavedList,
                onPurge = viewModel::clearSource,
                onCache = { id ->
                    scope.launch { viewModel.cacheSavedList(id) }
                },
                onPickPrimaryCache = { primaryCachePickerOpen = true },
                onPickSecondaryCache = { slot -> secondaryCacheSlotPicker = slot },
                onResetSecondaryCache = viewModel::resetSecondaryCacheSelection,
                onAdd = {
                    viewModel.startNewList()
                    view = VIEW_ADD
                },
            )
        }
        fileToast?.let { message ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 24.dp)
                    .widthIn(max = 520.dp),
            ) {
                PlaylistMessageCard(text = message)
            }
        }
    }
    if (phoneReceiveOpen) {
        ImPhoneReceiveDialog(
            onDismiss = { phoneReceiveOpen = false },
            onReceived = viewModel::receiveListFromPhone,
        )
    }
    val modifying = ui.source.savedLists.firstOrNull { it.id == modifyListId }
    if (modifying != null) {
        var submitting by remember(modifying.id) { mutableStateOf(false) }
        var error by remember(modifying.id) { mutableStateOf<String?>(null) }
        ImModifyListDialog(
            list = modifying,
            busy = ui.source.loading || submitting || readingFile,
            onDismiss = { modifyListId = null },
            onSave = { edit ->
                scope.launch {
                    submitting = true
                    error = null
                    val result = viewModel.updateSavedList(modifying.id, edit)
                    submitting = false
                    if (result.isSuccess) {
                        modifyListId = null
                    } else {
                        error = result.exceptionOrNull()?.message
                    }
                }
            },
            onRefresh = {
                scope.launch {
                    submitting = true
                    error = null
                    val result = viewModel.refreshSavedList(modifying.id)
                    submitting = false
                    if (result.isSuccess) {
                        modifyListId = null
                    } else {
                        error = result.exceptionOrNull()?.message
                    }
                }
            },
            error = error,
        )
    }
    if (primaryCachePickerOpen) {
        val activeProviders = ui.source.savedLists.filter { it.id in ui.source.activeListIds }
        CacheListPickerDialog(
            title = stringResource(R.string.im_cache_picker_primary_title),
            emptyText = stringResource(R.string.im_cache_picker_empty),
            lists = activeProviders,
            selectedId = ui.activeListId,
            currentListId = ui.activeListId,
            activeListIds = ui.source.activeListIds,
            onDismiss = { primaryCachePickerOpen = false },
            onSelect = { id ->
                primaryCachePickerOpen = false
                viewModel.selectPrimaryCacheList(id)
            },
        )
    }
    secondaryCacheSlotPicker?.let { slot ->
        val activeIds = ui.source.activeListIds
        val currentId = ui.activeListId
        val manual = ui.settings.secondaryCacheSelectionManual
        val selectedId = if (manual) {
            if (slot == 0) ui.settings.secondaryCacheSlot1Id else ui.settings.secondaryCacheSlot2Id
        } else {
            ui.secondaryProviderChannels.getOrNull(slot)?.listId.orEmpty()
        }
        val candidates = ui.source.savedLists
            .filter { it.id != currentId }
            .sortedByDescending { it.id in activeIds }
        CacheListPickerDialog(
            title = stringResource(R.string.im_cache_picker_secondary_title, slot + 1),
            emptyText = stringResource(R.string.im_cache_picker_secondary_empty),
            lists = candidates,
            selectedId = selectedId.takeIf { it.isNotEmpty() },
            currentListId = currentId,
            activeListIds = activeIds,
            autoLabel = stringResource(R.string.im_cache_picker_auto),
            autoSelected = !manual,
            onAuto = {
                secondaryCacheSlotPicker = null
                viewModel.resetSecondaryCacheSelection()
            },
            onDismiss = { secondaryCacheSlotPicker = null },
            onSelect = { id ->
                secondaryCacheSlotPicker = null
                viewModel.setSecondaryCacheSlot(slot, id)
            },
        )
    }
}

@Composable
private fun CacheListPickerDialog(
    title: String,
    emptyText: String,
    lists: List<SavedList>,
    selectedId: String?,
    currentListId: String?,
    activeListIds: Set<String>,
    autoLabel: String? = null,
    autoSelected: Boolean = false,
    onAuto: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    ImTheme {
        PhoneRemoteDialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ImColors.Scrim),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(min = 300.dp, max = 440.dp)
                        .fillMaxWidth(0.9f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(ImColors.Card)
                        .border(1.dp, ImColors.Outline, RoundedCornerShape(20.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = title,
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (autoLabel != null && onAuto != null) {
                        CachePickerRow(
                            title = autoLabel,
                            subtitle = null,
                            selected = autoSelected,
                            active = false,
                            current = false,
                            onClick = onAuto,
                        )
                    }
                    if (lists.isEmpty() && autoLabel == null) {
                        Text(
                            text = emptyText,
                            color = ImColors.TextDim,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 13.sp,
                        )
                    } else if (lists.isNotEmpty()) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(lists, key = { it.id }) { list ->
                                CachePickerRow(
                                    title = list.name,
                                    subtitle = listOfNotNull(
                                        if (list.channelCount > 0) {
                                            stringResource(R.string.settings_channel_count, list.channelCount)
                                        } else {
                                            null
                                        },
                                        sourceKindLabel(list.source),
                                    ).joinToString(" · "),
                                    selected = list.id == selectedId,
                                    active = list.id in activeListIds,
                                    current = list.id == currentListId,
                                    onClick = { onSelect(list.id) },
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        PlaylistPillButton(
                            label = stringResource(R.string.im_playlists_cancel),
                            onClick = onDismiss,
                            height = 40.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CachePickerRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    active: Boolean,
    current: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val highlight = focused || selected
    val shape = RoundedCornerShape(14.dp)
    val fg = if (highlight) PlaylistFocusText else ImColors.Text
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (highlight) PlaylistFocusBg else ImColors.Card)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = when {
                    focused -> PlaylistCyan
                    selected -> PlaylistCyan
                    else -> ImColors.Outline.copy(alpha = 0.6f)
                },
                shape = shape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = fg,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (active) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.im_list_active),
                        color = if (highlight) Color.White else PlaylistFocusText,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (highlight) PlaylistFocusText else PlaylistCyan)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                if (current) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.im_cache_picker_current),
                        color = fg.copy(alpha = 0.8f),
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = fg.copy(alpha = 0.75f),
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PlaylistManagerView(
    ui: JarvisUiState,
    busy: Boolean,
    isWide: Boolean,
    onOpenMenu: () -> Unit,
    onSaveCurrent: () -> Unit,
    onActivate: (String) -> Unit,
    onDeactivate: (String) -> Unit,
    onModify: (SavedList) -> Unit,
    onDelete: (String) -> Unit,
    onMove: (String, Int) -> Unit,
    onPurge: () -> Unit,
    onCache: (String) -> Unit,
    onPickPrimaryCache: () -> Unit,
    onPickSecondaryCache: (Int) -> Unit,
    onResetSecondaryCache: () -> Unit,
    onAdd: () -> Unit,
) {
    val source = ui.source
    val activeSource = source.source
    val saved = source.savedLists
    val activeInSaved = source.currentListId != null &&
        saved.any { it.id == source.currentListId }
    val unsavedActive = activeSource != null && !activeInSaved
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }

    if (isWide) {
        Column(modifier = Modifier.fillMaxSize()) {
            PlaylistManagerHeader(
                title = stringResource(R.string.im_playlists_title),
                busy = source.loading,
                isWide = true,
                onOpenMenu = onOpenMenu,
            )
            ImDpadHint(
                text = stringResource(R.string.im_playlist_manager_controls_hint),
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 2.dp),
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 28.dp, end = 28.dp, bottom = 20.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.40f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlaylistBigIcon(iconRes = R.drawable.ic_playlist)
                        Spacer(Modifier.width(14.dp))
                        Text(
                            text = stringResource(R.string.im_playlist_manager_desc),
                            color = Color(0xE6FFFFFF),
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    PlaylistCachePanel(
                        ui = ui,
                        busy = busy,
                        onPurge = onPurge,
                        onPickPrimary = onPickPrimaryCache,
                        onPickSecondary = onPickSecondaryCache,
                        onResetSecondary = onResetSecondaryCache,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                }
                PlaylistPaneDivider(modifier = Modifier.padding(horizontal = 20.dp))
                ManagerListPane(
                    ui = ui,
                    busy = busy,
                    saved = saved,
                    activeSource = activeSource,
                    unsavedActive = unsavedActive,
                    expandedId = expandedId,
                    onToggleExpand = { id -> expandedId = if (expandedId == id) null else id },
                    onSaveCurrent = onSaveCurrent,
                    onActivate = onActivate,
                    onDeactivate = onDeactivate,
                    onModify = onModify,
                    onDelete = onDelete,
                    onCache = onCache,
                    onMove = onMove,
                    onAdd = onAdd,
                    showCacheCard = false,
                    onPurge = onPurge,
                    onPickPrimaryCache = onPickPrimaryCache,
                    onPickSecondaryCache = onPickSecondaryCache,
                    onResetSecondaryCache = onResetSecondaryCache,
                    modifier = Modifier
                        .weight(0.60f)
                        .fillMaxHeight(),
                )
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            PlaylistManagerHeader(
                title = stringResource(R.string.im_playlists_title),
                busy = source.loading,
                isWide = false,
                onOpenMenu = onOpenMenu,
            )
            ImDpadHint(
                text = stringResource(R.string.im_playlist_manager_controls_hint),
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 2.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(PlaylistGlass)
                        .border(1.dp, PlaylistGlassBorder, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_playlist),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.im_playlist_manager_desc),
                    color = Color(0xD9FFFFFF),
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
            }
            Spacer(Modifier.height(8.dp))
            ManagerListPane(
                ui = ui,
                busy = busy,
                saved = saved,
                activeSource = activeSource,
                unsavedActive = unsavedActive,
                expandedId = expandedId,
                onToggleExpand = { id -> expandedId = if (expandedId == id) null else id },
                onSaveCurrent = onSaveCurrent,
                onActivate = onActivate,
                onDeactivate = onDeactivate,
                onModify = onModify,
                onDelete = onDelete,
                onCache = onCache,
                onMove = onMove,
                onAdd = onAdd,
                showCacheCard = true,
                onPurge = onPurge,
                onPickPrimaryCache = onPickPrimaryCache,
                onPickSecondaryCache = onPickSecondaryCache,
                onResetSecondaryCache = onResetSecondaryCache,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
private fun PlaylistManagerHeader(
    title: String,
    busy: Boolean,
    isWide: Boolean,
    onOpenMenu: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylistIconButton(onClick = onOpenMenu) { tint ->
            Icon(
                painter = painterResource(R.drawable.ic_menu_im),
                contentDescription = stringResource(R.string.im_menu),
                tint = tint,
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(16.dp))
        Text(
            text = title,
            color = Color.White,
            fontFamily = FontFamily.SansSerif,
            fontSize = if (isWide) 30.sp else 23.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (busy) {
            CircularProgressIndicator(
                color = PlaylistCyan,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun ManagerListPane(
    ui: JarvisUiState,
    busy: Boolean,
    saved: List<SavedList>,
    activeSource: SourceConfig?,
    unsavedActive: Boolean,
    expandedId: String?,
    onToggleExpand: (String) -> Unit,
    onSaveCurrent: () -> Unit,
    onActivate: (String) -> Unit,
    onDeactivate: (String) -> Unit,
    onModify: (SavedList) -> Unit,
    onDelete: (String) -> Unit,
    onCache: (String) -> Unit,
    onMove: (String, Int) -> Unit,
    onAdd: () -> Unit,
    showCacheCard: Boolean,
    onPurge: () -> Unit,
    onPickPrimaryCache: () -> Unit,
    onPickSecondaryCache: (Int) -> Unit,
    onResetSecondaryCache: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = ui.source
    val trimmedName = ui.draft.listName.trim()
    val saveLabel = if (trimmedName.isEmpty()) {
        stringResource(R.string.im_save_current)
    } else {
        stringResource(R.string.settings_save_named, trimmedName.take(28))
    }
    val canSave = activeSource != null && source.channels.isNotEmpty() && !busy
    val reorderable = saved.size >= 2
    var reorderMode by rememberSaveable { mutableStateOf(false) }
    val reordering = reorderMode && reorderable
    val totalRows = saved.size + if (unsavedActive) 1 else 0

    Column(modifier = modifier) {
        if (reorderable) {
            PlaylistPillButton(
                label = if (reordering) {
                    stringResource(R.string.im_reorder_done)
                } else {
                    stringResource(R.string.im_reorder_lists)
                },
                onClick = { reorderMode = !reorderMode },
                selected = reordering,
                modifier = Modifier.fillMaxWidth(),
                height = 50.dp,
                leadingIcon = { tint ->
                    Icon(
                        painter = painterResource(R.drawable.ic_reorder_im),
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(20.dp),
                    )
                },
            )
            Spacer(Modifier.height(8.dp))
        }
        if (!reordering && unsavedActive) {
            PlaylistPillButton(
                label = saveLabel,
                onClick = onSaveCurrent,
                enabled = canSave,
                modifier = Modifier.fillMaxWidth(),
                height = 50.dp,
            )
            Spacer(Modifier.height(8.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.im_all_lists, totalRows),
                color = Color.White,
                fontFamily = FontFamily.SansSerif,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.1.sp,
            )
            if (source.loading) {
                Spacer(Modifier.width(10.dp))
                CircularProgressIndicator(
                    color = PlaylistCyan,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        if (reordering) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.im_reorder_hint),
                color = Color(0xCCFFFFFF),
                fontFamily = FontFamily.SansSerif,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
            Spacer(Modifier.height(2.dp))
            ImDpadHint(stringResource(R.string.im_reorder_controls_hint))
            Spacer(Modifier.height(8.dp))
        } else {
            Spacer(Modifier.height(14.dp))
        }
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            if (!reordering && showCacheCard) {
                item(key = "cache") {
                    PlaylistCachePanel(
                        ui = ui,
                        busy = busy,
                        onPurge = onPurge,
                        onPickPrimary = onPickPrimaryCache,
                        onPickSecondary = onPickSecondaryCache,
                        onResetSecondary = onResetSecondaryCache,
                    )
                }
            }
            source.error?.let { message ->
                item(key = "source_error") {
                    PlaylistMessageCard(text = message)
                }
            }
            if (unsavedActive && activeSource != null) {
                item(key = "active_unsaved") {
                    PlaylistRow(
                        name = stringResource(R.string.im_saved_unsaved),
                        subtitle = unsavedSubtitle(activeSource, source.channels.size),
                        active = true,
                        expanded = false,
                        onClick = null,
                        onToggleActive = null,
                        onModify = null,
                        onCache = null,
                        onDelete = null,
                        busy = busy,
                    )
                }
            }
            if (saved.isEmpty() && !unsavedActive) {
                item(key = "empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0x1FFFFFFF))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.im_saved_empty_none),
                            color = Color.White,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        if (activeSource != null) {
                            Text(
                                text = stringResource(R.string.im_saved_empty_unsaved),
                                color = Color(0xCCFFFFFF),
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            )
                        }
                    }
                }
            }
            if (reordering) {
                itemsIndexed(saved, key = { _, list -> list.id }) { index, list ->
                    val isActive = list.id in source.activeListIds
                    PlaylistReorderRow(
                        name = list.name,
                        subtitle = savedSubtitle(list),
                        active = isActive,
                        canMoveUp = index > 0,
                        canMoveDown = index < saved.lastIndex,
                        busy = busy,
                        onMoveUp = { onMove(list.id, -1) },
                        onMoveDown = { onMove(list.id, 1) },
                    )
                }
            } else {
                items(saved, key = { it.id }) { list ->
                    val isActive = list.id in source.activeListIds
                    PlaylistRow(
                        name = list.name,
                        subtitle = savedSubtitle(list),
                        active = isActive,
                        expanded = expandedId == list.id,
                        onClick = { onToggleExpand(list.id) },
                        onToggleActive = if (isActive) ({ onDeactivate(list.id) }) else ({ onActivate(list.id) }),
                        onModify = { onModify(list) },
                        onCache = { onCache(list.id) },
                        onDelete = { onDelete(list.id) },
                        busy = busy,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        PlaylistPillButton(
            label = stringResource(R.string.im_add_list_cta),
            onClick = onAdd,
            primary = true,
            modifier = Modifier.fillMaxWidth(),
            height = 54.dp,
        )
    }
}

@Composable
private fun ImModifyListDialog(
    list: SavedList,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (SavedListEdit) -> Unit,
    onRefresh: () -> Unit,
    error: String? = null,
) {
    val stalkerSource = list.source as? SourceConfig.Stalker
    val m3uSource = list.source as? SourceConfig.M3uUrl
    val xtreamSource = list.source as? SourceConfig.Xtream
    var name by remember(list.id) { mutableStateOf(list.name) }
    var portal by remember(list.id) { mutableStateOf(stalkerSource?.portal.orEmpty()) }
    var mac by remember(list.id) { mutableStateOf(stalkerSource?.mac.orEmpty()) }
    var url by remember(list.id) { mutableStateOf(m3uSource?.url.orEmpty()) }
    var m3uMac by remember(list.id) { mutableStateOf(m3uSource?.mac.orEmpty()) }
    var epgUrl by remember(list.id) { mutableStateOf(m3uSource?.epgUrl.orEmpty()) }
    var host by remember(list.id) { mutableStateOf(xtreamSource?.host.orEmpty()) }
    var username by remember(list.id) { mutableStateOf(xtreamSource?.username.orEmpty()) }
    var password by remember(list.id) { mutableStateOf(xtreamSource?.password.orEmpty()) }

    val nameInvalid = name.isBlank()
    val portalInvalid = stalkerSource != null && portal.isBlank()
    val macInvalid = stalkerSource != null && !IM_MAC_REGEX.matches(mac.trim())
    val m3uUrlInvalid = m3uSource != null && !UrlSafety.isHttpUrl(url.trim())
    val m3uMacInvalid = m3uSource != null && m3uMac.isNotBlank() && !IM_MAC_REGEX.matches(m3uMac.trim())
    val epgInvalid = m3uSource != null && epgUrl.isNotBlank() && !UrlSafety.isHttpUrl(epgUrl.trim())
    val hostInvalid = xtreamSource != null && !UrlSafety.isHttpUrl(host.trim())
    val usernameInvalid = xtreamSource != null && username.isBlank()
    val passwordInvalid = xtreamSource != null && password.isBlank()
    val canSave = !busy && !nameInvalid && !portalInvalid && !macInvalid && !m3uUrlInvalid &&
        !m3uMacInvalid && !epgInvalid && !hostInvalid && !usernameInvalid && !passwordInvalid
    val macInvalidText = stringResource(R.string.settings_mac_invalid)

    ImTheme {
        PhoneRemoteDialog(
            onDismissRequest = { if (!busy) onDismiss() },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ImColors.Scrim),
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .widthIn(min = 280.dp, max = 420.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(ImColors.Card)
                        .border(1.dp, ImColors.Outline, RoundedCornerShape(20.dp))
                        .padding(20.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.im_modify_list_title),
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    PlaylistField(
                        label = stringResource(R.string.im_provider_name_label),
                        value = name,
                        onValueChange = { if (it.length <= 60) name = it },
                        enabled = !busy,
                        isError = nameInvalid,
                        capitalization = KeyboardCapitalization.Words,
                    )
                    when (list.source) {
                        is SourceConfig.Stalker -> {
                            PlaylistField(
                                label = stringResource(R.string.im_modify_field_server),
                                value = portal,
                                onValueChange = { portal = it },
                                enabled = !busy,
                                placeholder = "http://portal.example:8080/c/",
                                isError = portalInvalid,
                                keyboardType = KeyboardType.Uri,
                            )
                            PlaylistField(
                                label = stringResource(R.string.im_playlist_field_mac),
                                value = mac,
                                onValueChange = { if (it.length <= 17) mac = it },
                                enabled = !busy,
                                placeholder = "00:1A:79:12:34:56",
                                isError = macInvalid,
                                capitalization = KeyboardCapitalization.Characters,
                            )
                            if (macInvalid) {
                                PlaylistHint(macInvalidText, error = true)
                            }
                            val expiresAt = list.expiresAt
                            val expiryText = when (expiresAt) {
                                null -> stringResource(R.string.im_expiry_unknown)
                                else -> {
                                    val state = playlistExpiryState(expiresAt, System.currentTimeMillis())
                                    if (state.expired) {
                                        stringResource(
                                            R.string.im_expiry_expired,
                                            ImFormat.shortDate(expiresAt),
                                        )
                                    } else {
                                        stringResource(
                                            R.string.im_expiry_date,
                                            ImFormat.shortDate(expiresAt),
                                            state.daysLeft,
                                        )
                                    }
                                }
                            }
                            PlaylistField(
                                label = stringResource(R.string.im_expiry_label),
                                value = expiryText,
                                onValueChange = {},
                                enabled = false,
                            )
                        }
                        is SourceConfig.M3uUrl -> {
                            PlaylistField(
                                label = stringResource(R.string.im_playlist_field_url),
                                value = url,
                                onValueChange = { url = it },
                                enabled = !busy,
                                placeholder = "https://example.com/playlist.m3u",
                                isError = m3uUrlInvalid,
                                keyboardType = KeyboardType.Uri,
                            )
                            PlaylistField(
                                label = stringResource(R.string.im_playlist_field_mac_optional),
                                value = m3uMac,
                                onValueChange = { if (it.length <= 17) m3uMac = it },
                                enabled = !busy,
                                placeholder = "00:1A:79:12:34:56",
                                isError = m3uMacInvalid,
                                capitalization = KeyboardCapitalization.Characters,
                            )
                            if (m3uMacInvalid) {
                                PlaylistHint(macInvalidText, error = true)
                            }
                            PlaylistField(
                                label = stringResource(R.string.im_playlist_field_epg_optional),
                                value = epgUrl,
                                onValueChange = { epgUrl = it },
                                enabled = !busy,
                                placeholder = "https://example.com/epg.xml",
                                isError = epgInvalid,
                                keyboardType = KeyboardType.Uri,
                            )
                            if (epgInvalid) {
                                PlaylistHint(stringResource(R.string.settings_epg_url_invalid), error = true)
                            }
                        }
                        is SourceConfig.Xtream -> {
                            PlaylistField(
                                label = stringResource(R.string.im_modify_field_server),
                                value = host,
                                onValueChange = { host = it },
                                enabled = !busy,
                                placeholder = "http://server.tld:8080",
                                isError = hostInvalid,
                                keyboardType = KeyboardType.Uri,
                            )
                            PlaylistField(
                                label = stringResource(R.string.im_playlist_field_user),
                                value = username,
                                onValueChange = { username = it },
                                enabled = !busy,
                                placeholder = stringResource(R.string.settings_username_placeholder),
                                isError = usernameInvalid,
                            )
                            PlaylistField(
                                label = stringResource(R.string.im_playlist_field_pass),
                                value = password,
                                onValueChange = { password = it },
                                enabled = !busy,
                                placeholder = "••••••••",
                                isError = passwordInvalid,
                                keyboardType = KeyboardType.Password,
                                visualTransformation = PasswordVisualTransformation(),
                            )
                        }
                        is SourceConfig.M3uFile -> Unit
                    }
                    if (busy) {
                        CircularProgressIndicator(
                            color = PlaylistCyan,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    if (error != null) {
                        Text(
                            text = error,
                            color = Color(0xFFFF6B6B),
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 13.sp,
                        )
                    }
                    ImDpadHint(stringResource(R.string.im_playlist_modify_controls_hint))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PlaylistPillButton(
                            label = stringResource(R.string.im_save_changes),
                            onClick = {
                                val edit = when (list.source) {
                                    is SourceConfig.Stalker -> SavedListEdit(
                                        name = name.trim(),
                                        portal = portal.trim(),
                                        mac = mac.trim(),
                                    )
                                    is SourceConfig.M3uUrl -> SavedListEdit(
                                        name = name.trim(),
                                        url = url.trim(),
                                        mac = m3uMac.trim(),
                                        epgUrl = epgUrl.trim(),
                                    )
                                    is SourceConfig.Xtream -> SavedListEdit(
                                        name = name.trim(),
                                        host = host.trim(),
                                        username = username.trim(),
                                        password = password,
                                    )
                                    is SourceConfig.M3uFile -> SavedListEdit(name = name.trim())
                                }
                                onSave(edit)
                            },
                            enabled = canSave,
                            height = 40.dp,
                            modifier = Modifier.weight(1f),
                        )
                        PlaylistPillButton(
                            label = stringResource(R.string.im_refresh_list),
                            onClick = onRefresh,
                            enabled = !busy,
                            height = 40.dp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    PlaylistPillButton(
                        label = stringResource(R.string.im_back),
                        onClick = onDismiss,
                        enabled = !busy,
                        height = 40.dp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistRow(
    name: String,
    subtitle: String,
    active: Boolean,
    expanded: Boolean,
    onClick: (() -> Unit)?,
    onToggleActive: (() -> Unit)?,
    onModify: (() -> Unit)?,
    onCache: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    busy: Boolean,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val highlight = focused || expanded
    val shape = RoundedCornerShape(30.dp)
    val fg = if (highlight) PlaylistFocusText else Color.White

    Column(modifier = Modifier.fillMaxWidth()) {
        var rowModifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(shape)
            .background(if (highlight) PlaylistFocusBg else PlaylistGlass)
            .border(
                width = if (focused) 2.dp else if (expanded) 1.5.dp else 1.dp,
                color = if (focused) PlaylistCyan else if (highlight) Color.White else PlaylistGlassBorder,
                shape = shape,
            )
        if (onClick != null) {
            rowModifier = rowModifier.clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
        }
        Row(
            modifier = rowModifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (highlight) Color(0x1F14212B) else Color(0x26FFFFFF))
                    .border(
                        1.dp,
                        if (highlight) Color(0x5514212B) else PlaylistGlassBorder,
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_playlist),
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(17.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = name,
                        color = fg,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (active) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.im_list_active),
                            color = if (highlight) Color.White else PlaylistFocusText,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (highlight) PlaylistFocusText else PlaylistCyan)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = fg.copy(alpha = 0.75f),
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onClick != null) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        if (expanded && (onToggleActive != null || onModify != null || onCache != null || onDelete != null)) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (onToggleActive != null) {
                    PlaylistPillButton(
                        label = if (active) stringResource(R.string.im_deactivate) else stringResource(R.string.im_activate),
                        onClick = onToggleActive,
                        enabled = !busy,
                        height = 40.dp,
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (onModify != null) {
                    PlaylistPillButton(
                        label = stringResource(R.string.im_modify),
                        onClick = onModify,
                        enabled = !busy,
                        height = 40.dp,
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (onCache != null) {
                    PlaylistPillButton(
                        label = stringResource(R.string.im_cache_action),
                        onClick = onCache,
                        enabled = !busy,
                        height = 40.dp,
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (onDelete != null) {
                    PlaylistPillButton(
                        label = stringResource(R.string.im_delete),
                        onClick = onDelete,
                        enabled = !busy,
                        height = 40.dp,
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistReorderRow(
    name: String,
    subtitle: String,
    active: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    busy: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    val shape = RoundedCornerShape(30.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(shape)
            .background(PlaylistGlass)
            .border(1.dp, PlaylistGlassBorder, shape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color(0x26FFFFFF))
                .border(1.dp, PlaylistGlassBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_playlist),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(17.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = name,
                    color = Color.White,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (active) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.im_list_active),
                        color = PlaylistFocusText,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(PlaylistCyan)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = Color(0xFFFFFFFF).copy(alpha = 0.75f),
                fontFamily = FontFamily.SansSerif,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PlaylistMoveButton(
                icon = Icons.Filled.KeyboardArrowUp,
                description = stringResource(R.string.im_move_up),
                enabled = canMoveUp && !busy,
                onClick = onMoveUp,
            )
            PlaylistMoveButton(
                icon = Icons.Filled.KeyboardArrowDown,
                description = stringResource(R.string.im_move_down),
                enabled = canMoveDown && !busy,
                onClick = onMoveDown,
            )
        }
    }
}

@Composable
private fun PlaylistMoveButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(
                when {
                    !enabled -> Color(0x14FFFFFF)
                    focused -> PlaylistFocusBg
                    else -> PlaylistGlass
                },
            )
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = when {
                    focused -> PlaylistCyan
                    enabled -> PlaylistGlassBorder
                    else -> Color(0x33FFFFFF)
                },
                shape = CircleShape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = when {
                !enabled -> Color(0x4DFFFFFF)
                focused -> PlaylistFocusText
                else -> Color.White
            },
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun PlaylistCachePanel(
    ui: JarvisUiState,
    busy: Boolean,
    onPurge: () -> Unit,
    onPickPrimary: () -> Unit,
    onPickSecondary: (Int) -> Unit,
    onResetSecondary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings = ui.settings
    val manual = settings.secondaryCacheSelectionManual
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PlaylistCacheCard(
            ui = ui,
            busy = busy,
            onPurge = onPurge,
            onPickPrimary = onPickPrimary,
            modifier = Modifier.fillMaxWidth(),
        )
        for (slot in 0 until 2) {
            val selectedId = if (manual) {
                if (slot == 0) settings.secondaryCacheSlot1Id else settings.secondaryCacheSlot2Id
            } else {
                ui.secondaryProviderChannels.getOrNull(slot)?.listId.orEmpty()
            }
            val selectedList = ui.source.savedLists.firstOrNull { it.id == selectedId }
            val snapshot = ui.secondaryProviderChannels.firstOrNull { it.listId == selectedId }
            val title = when {
                selectedList != null -> selectedList.name
                selectedId.isNotEmpty() -> selectedId
                manual -> stringResource(R.string.im_cache_none)
                else -> stringResource(R.string.im_cache_auto)
            }
            val subtitle = when {
                snapshot != null -> stringResource(
                    R.string.im_cache_provider_stats,
                    snapshot.channels.size,
                    snapshot.channels.count { it.kind == ChannelKind.LIVE },
                )
                selectedId.isNotEmpty() -> stringResource(R.string.im_cache_missing)
                else -> null
            }
            PlaylistSecondaryCacheCard(
                slot = slot + 1,
                title = title,
                subtitle = subtitle,
                busy = busy,
                onPick = { onPickSecondary(slot) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (manual) {
            PlaylistPillButton(
                label = stringResource(R.string.im_cache_reset_auto),
                onClick = onResetSecondary,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                height = 36.dp,
                contentPadding = PaddingValues(horizontal = 10.dp),
            )
        }
    }
}

@Composable
private fun PlaylistSecondaryCacheCard(
    slot: Int,
    title: String,
    subtitle: String?,
    busy: Boolean,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(Color(0x24FFFFFF))
            .border(1.dp, Color(0x59FFFFFF), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.im_cache_secondary, slot),
            color = Color(0xB3FFFFFF),
            fontFamily = FontFamily.SansSerif,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.sp,
        )
        Text(
            text = title,
            color = Color.White,
            fontFamily = FontFamily.SansSerif,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = Color(0xCCFFFFFF),
                fontFamily = FontFamily.SansSerif,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        PlaylistPillButton(
            label = stringResource(R.string.im_cache_select),
            onClick = onPick,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            height = 38.dp,
            contentPadding = PaddingValues(horizontal = 8.dp),
        )
    }
}

@Composable
private fun PlaylistCacheCard(
    ui: JarvisUiState,
    busy: Boolean,
    onPurge: () -> Unit,
    onPickPrimary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = ui.source
    val config = source.source
    val liveCount = remember(source.channels) {
        source.channels.count { it.kind == ChannelKind.LIVE }
    }
    val vodCount = remember(source.channels) {
        source.channels.count { it.kind == ChannelKind.VOD }
    }
    val seriesCount = remember(source.channels) {
        source.channels.count { it.kind == ChannelKind.SERIES }
    }
    val primaryName = source.savedLists.firstOrNull { it.id == ui.activeListId }?.name
    val shape = RoundedCornerShape(20.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0x24FFFFFF))
            .border(1.dp, Color(0x59FFFFFF), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.im_cache_primary),
            color = Color(0xB3FFFFFF),
            fontFamily = FontFamily.SansSerif,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.sp,
        )
        if (config == null) {
            Text(
                text = stringResource(R.string.im_cache_empty),
                color = Color.White,
                fontFamily = FontFamily.SansSerif,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
        } else {
            Text(
                text = primaryName?.takeIf { it.isNotBlank() } ?: sourceLabel(config),
                color = Color.White,
                fontFamily = FontFamily.SansSerif,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listTargetLabel(config),
                color = Color(0xB3FFFFFF),
                fontFamily = FontFamily.SansSerif,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PlaylistStat(
                    label = stringResource(R.string.im_cache_total),
                    value = source.channels.size,
                    modifier = Modifier.weight(1f),
                )
                PlaylistStat(
                    label = stringResource(R.string.im_cache_live),
                    value = liveCount,
                    modifier = Modifier.weight(1f),
                )
                PlaylistStat(
                    label = stringResource(R.string.im_cache_vod),
                    value = vodCount,
                    modifier = Modifier.weight(1f),
                )
                PlaylistStat(
                    label = stringResource(R.string.im_cache_series),
                    value = seriesCount,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PlaylistPillButton(
                    label = stringResource(R.string.im_cache_select),
                    onClick = onPickPrimary,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    height = 38.dp,
                    contentPadding = PaddingValues(horizontal = 6.dp),
                )
                PlaylistPillButton(
                    label = stringResource(R.string.im_purge_cache),
                    onClick = onPurge,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    height = 38.dp,
                    contentPadding = PaddingValues(horizontal = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun PlaylistStat(
    label: String,
    value: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x1FFFFFFF))
            .padding(vertical = 7.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value.toString(),
            color = Color.White,
            fontFamily = FontFamily.SansSerif,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = label,
            color = Color(0xB3FFFFFF),
            fontFamily = FontFamily.SansSerif,
            fontSize = 9.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AddPlaylistView(
    ui: JarvisUiState,
    busy: Boolean,
    readingFile: Boolean,
    fileToast: String?,
    isWide: Boolean,
    onBack: () -> Unit,
    onSubmit: () -> Unit,
    onListNameChange: (String) -> Unit,
    onModeChange: (SourceMode) -> Unit,
    onM3uUrlChange: (String) -> Unit,
    onM3uMacChange: (String) -> Unit,
    onEpgUrlChange: (String) -> Unit,
    onHostChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onPortalChange: (String) -> Unit,
    onMacChange: (String) -> Unit,
    onPickFile: () -> Unit,
    onReceiveFromPhone: () -> Unit,
) {
    val draft = ui.draft
    val title = stringResource(R.string.im_add_playlist_title)
    val m3uMacInvalid = draft.m3uMac.isNotBlank() && !IM_MAC_REGEX.matches(draft.m3uMac.trim())
    val stalkerMacInvalid = draft.mac.isNotBlank() && !IM_MAC_REGEX.matches(draft.mac.trim())

    Column(modifier = Modifier.fillMaxSize()) {
        PlaylistAddHeader(title = title, isWide = isWide, onBack = onBack)
        ImDpadHint(
            text = stringResource(R.string.im_playlist_add_controls_hint),
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 2.dp),
        )
        Spacer(Modifier.height(4.dp))
        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 28.dp, end = 28.dp, bottom = 20.dp),
            ) {
                PlaylistLocalImportPane(
                    readingFile = readingFile,
                    enabled = draft.formReady && !busy,
                    onPickFile = onPickFile,
                    modifier = Modifier
                        .weight(0.40f)
                        .fillMaxHeight(),
                )
                PlaylistPaneDivider(modifier = Modifier.padding(horizontal = 20.dp))
                AddFormPane(
                    ui = ui,
                    busy = busy,
                    readingFile = readingFile,
                    fileToast = fileToast,
                    m3uMacInvalid = m3uMacInvalid,
                    stalkerMacInvalid = stalkerMacInvalid,
                    showLocalImport = false,
                    onSubmit = onSubmit,
                    onListNameChange = onListNameChange,
                    onModeChange = onModeChange,
                    onM3uUrlChange = onM3uUrlChange,
                    onM3uMacChange = onM3uMacChange,
                    onEpgUrlChange = onEpgUrlChange,
                    onHostChange = onHostChange,
                    onUsernameChange = onUsernameChange,
                    onPasswordChange = onPasswordChange,
                    onPortalChange = onPortalChange,
                    onMacChange = onMacChange,
                    onPickFile = onPickFile,
                    onReceiveFromPhone = onReceiveFromPhone,
                    modifier = Modifier
                        .weight(0.60f)
                        .fillMaxHeight(),
                )
            }
        } else {
            AddFormPane(
                ui = ui,
                busy = busy,
                readingFile = readingFile,
                fileToast = fileToast,
                m3uMacInvalid = m3uMacInvalid,
                stalkerMacInvalid = stalkerMacInvalid,
                showLocalImport = true,
                onSubmit = onSubmit,
                onListNameChange = onListNameChange,
                onModeChange = onModeChange,
                onM3uUrlChange = onM3uUrlChange,
                onM3uMacChange = onM3uMacChange,
                onEpgUrlChange = onEpgUrlChange,
                onHostChange = onHostChange,
                onUsernameChange = onUsernameChange,
                onPasswordChange = onPasswordChange,
                onPortalChange = onPortalChange,
                onMacChange = onMacChange,
                onPickFile = onPickFile,
                onReceiveFromPhone = onReceiveFromPhone,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
            )
        }
    }
}

@Composable
private fun PlaylistAddHeader(
    title: String,
    isWide: Boolean,
    onBack: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 14.dp),
    ) {
        PlaylistIconButton(
            onClick = onBack,
            modifier = Modifier.align(Alignment.CenterStart),
        ) { tint ->
            Icon(
                imageVector = Icons.Filled.ArrowBack,
                contentDescription = stringResource(R.string.im_back),
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = title,
            color = Color.White,
            fontFamily = FontFamily.SansSerif,
            fontSize = if (isWide) 32.sp else 22.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 54.dp),
        )
    }
}

@Composable
private fun PlaylistLocalImportPane(
    readingFile: Boolean,
    enabled: Boolean,
    onPickFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(178.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0xFFF2F5F7))
                    .border(3.dp, Color(0xFFCBD5DE), RoundedCornerShape(26.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_playlist),
                    contentDescription = null,
                    tint = Color(0xFF18242E),
                    modifier = Modifier.size(78.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.im_playlist_local_desc),
                color = Color(0xE6FFFFFF),
                fontFamily = FontFamily.SansSerif,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 330.dp),
            )
            Spacer(Modifier.height(18.dp))
            PlaylistPillButton(
                label = if (readingFile) {
                    stringResource(R.string.im_loading)
                } else {
                    stringResource(R.string.im_playlist_local_button)
                },
                onClick = onPickFile,
                enabled = enabled && !readingFile,
                modifier = Modifier
                    .widthIn(max = 330.dp)
                    .fillMaxWidth(),
                height = 46.dp,
            )
        }
        Text(
            text = stringResource(R.string.im_playlist_local_footer),
            color = Color(0xB3FFFFFF),
            fontFamily = FontFamily.SansSerif,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
        )
    }
}

@Composable
private fun AddFormPane(
    ui: JarvisUiState,
    busy: Boolean,
    readingFile: Boolean,
    fileToast: String?,
    m3uMacInvalid: Boolean,
    stalkerMacInvalid: Boolean,
    showLocalImport: Boolean,
    onSubmit: () -> Unit,
    onListNameChange: (String) -> Unit,
    onModeChange: (SourceMode) -> Unit,
    onM3uUrlChange: (String) -> Unit,
    onM3uMacChange: (String) -> Unit,
    onEpgUrlChange: (String) -> Unit,
    onHostChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onPortalChange: (String) -> Unit,
    onMacChange: (String) -> Unit,
    onPickFile: () -> Unit,
    onReceiveFromPhone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val draft = ui.draft
    val loadingLabel = stringResource(R.string.im_tab_loading)
    val submitLabel = if (ui.source.loading) {
        loadingLabel
    } else {
        stringResource(R.string.im_add_playlist_title)
    }
    val macInvalidText = stringResource(R.string.settings_mac_invalid)
    val epgUrlInvalid = draft.epgUrl.isNotBlank() && !UrlSafety.isHttpUrl(draft.epgUrl.trim())
    val submitEnabled = draft.formReady && !busy && when (draft.mode) {
        SourceMode.M3U_URL -> !m3uMacInvalid && !epgUrlInvalid
        SourceMode.XTREAM -> true
        SourceMode.STALKER -> !stalkerMacInvalid
    }

    Column(modifier = modifier) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 2.dp, bottom = 10.dp),
        ) {
            item(key = "type") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.im_playlist_type_label),
                        color = Color(0xD9FFFFFF),
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PlaylistPillButton(
                            label = stringResource(R.string.im_playlist_mode_m3u),
                            onClick = { onModeChange(SourceMode.M3U_URL) },
                            selected = draft.mode == SourceMode.M3U_URL,
                            height = 46.dp,
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            modifier = Modifier.weight(1f),
                        )
                        PlaylistPillButton(
                            label = stringResource(R.string.im_playlist_mode_xtream),
                            onClick = { onModeChange(SourceMode.XTREAM) },
                            selected = draft.mode == SourceMode.XTREAM,
                            height = 46.dp,
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            modifier = Modifier.weight(1f),
                        )
                        PlaylistPillButton(
                            label = stringResource(R.string.im_playlist_mode_stalker),
                            onClick = { onModeChange(SourceMode.STALKER) },
                            selected = draft.mode == SourceMode.STALKER,
                            height = 46.dp,
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            item(key = "name") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    PlaylistField(
                        label = stringResource(R.string.im_playlist_field_name),
                        value = draft.listName,
                        onValueChange = onListNameChange,
                    )
                    Spacer(Modifier.height(4.dp))
                    PlaylistHint(stringResource(R.string.im_playlist_name_hint))
                }
            }
            when (draft.mode) {
                SourceMode.M3U_URL -> {
                    item(key = "m3u_url") {
                        PlaylistField(
                            label = stringResource(R.string.im_playlist_field_url),
                            value = draft.m3uUrl,
                            onValueChange = onM3uUrlChange,
                            placeholder = "https://example.com/playlist.m3u",
                            keyboardType = KeyboardType.Uri,
                        )
                    }
                    item(key = "m3u_mac") {
                        PlaylistField(
                            label = stringResource(R.string.im_playlist_field_mac_optional),
                            value = draft.m3uMac,
                            onValueChange = { onM3uMacChange(it.take(17)) },
                            placeholder = "00:1A:79:12:34:56",
                            capitalization = KeyboardCapitalization.Characters,
                            isError = m3uMacInvalid,
                        )
                    }
                    item(key = "m3u_hint") {
                        if (m3uMacInvalid) {
                            PlaylistHint(macInvalidText, error = true)
                        } else {
                            PlaylistHint(stringResource(R.string.im_playlist_mac_hint))
                        }
                    }
                    item(key = "m3u_epg") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            PlaylistField(
                                label = stringResource(R.string.im_playlist_field_epg_optional),
                                value = draft.epgUrl,
                                onValueChange = onEpgUrlChange,
                                placeholder = "https://example.com/epg.xml",
                                keyboardType = KeyboardType.Uri,
                                isError = epgUrlInvalid,
                            )
                            Spacer(Modifier.height(4.dp))
                            if (epgUrlInvalid) {
                                PlaylistHint(stringResource(R.string.settings_epg_url_invalid), error = true)
                            } else {
                                PlaylistHint(stringResource(R.string.im_playlist_epg_hint))
                            }
                        }
                    }
                    if (showLocalImport) {
                        item(key = "or") {
                            OrRow()
                        }
                        item(key = "local_file") {
                            PlaylistPillButton(
                                label = if (readingFile) {
                                    stringResource(R.string.im_loading)
                                } else {
                                    stringResource(R.string.im_playlist_local_button)
                                },
                                onClick = onPickFile,
                                enabled = draft.formReady && !busy,
                                modifier = Modifier.fillMaxWidth(),
                                height = 46.dp,
                            )
                        }
                    }
                }
                SourceMode.XTREAM -> {
                    item(key = "xtream_host") {
                        PlaylistField(
                            label = stringResource(R.string.im_playlist_field_url),
                            value = draft.host,
                            onValueChange = onHostChange,
                            placeholder = "http://server.tld:8080",
                            keyboardType = KeyboardType.Uri,
                        )
                    }
                    item(key = "xtream_user") {
                        PlaylistField(
                            label = stringResource(R.string.im_playlist_field_user),
                            value = draft.username,
                            onValueChange = onUsernameChange,
                            placeholder = stringResource(R.string.settings_username_placeholder),
                        )
                    }
                    item(key = "xtream_pass") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            PlaylistField(
                                label = stringResource(R.string.im_playlist_field_pass),
                                value = draft.password,
                                onValueChange = onPasswordChange,
                                placeholder = "••••••••",
                                keyboardType = KeyboardType.Password,
                                visualTransformation = PasswordVisualTransformation(),
                            )
                            Spacer(Modifier.height(4.dp))
                            PlaylistHint(stringResource(R.string.settings_xtream_credentials_hint))
                        }
                    }
                }
                SourceMode.STALKER -> {
                    item(key = "stalker_portal") {
                        PlaylistField(
                            label = stringResource(R.string.im_playlist_field_url),
                            value = draft.portal,
                            onValueChange = onPortalChange,
                            placeholder = "http://portal.example:8080/c/",
                            keyboardType = KeyboardType.Uri,
                        )
                    }
                    item(key = "stalker_mac") {
                        PlaylistField(
                            label = stringResource(R.string.im_playlist_field_mac),
                            value = draft.mac,
                            onValueChange = { onMacChange(it.take(17)) },
                            placeholder = "00:1A:79:12:34:56",
                            capitalization = KeyboardCapitalization.Characters,
                            isError = stalkerMacInvalid,
                        )
                    }
                    item(key = "stalker_hint") {
                        if (stalkerMacInvalid) {
                            PlaylistHint(macInvalidText, error = true)
                        } else {
                            PlaylistHint(stringResource(R.string.im_playlist_stalker_hint))
                        }
                    }
                }
            }
        }
        fileToast?.let { message ->
            Spacer(Modifier.height(8.dp))
            PlaylistMessageCard(text = message)
        }
        ui.source.error?.let { message ->
            Spacer(Modifier.height(8.dp))
            PlaylistMessageCard(text = message)
        }
        Spacer(Modifier.height(8.dp))
        PlaylistPillButton(
            label = stringResource(R.string.im_phone_receive_button),
            onClick = onReceiveFromPhone,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            height = 46.dp,
        )
        Spacer(Modifier.height(8.dp))
        PlaylistPillButton(
            label = submitLabel,
            onClick = onSubmit,
            enabled = submitEnabled,
            primary = true,
            modifier = Modifier.fillMaxWidth(),
            height = 54.dp,
        )
    }
}

@Composable
private fun PlaylistField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    TvTextFieldGate(
        modifier = modifier,
        enabled = enabled,
    ) { gate ->
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = gate.fieldModifier,
            enabled = enabled,
            readOnly = gate.gated && !gate.editing,
            singleLine = true,
            label = {
                Text(
                    text = label,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            placeholder = if (placeholder != null) {
                {
                    Text(
                        text = placeholder,
                        color = Color(0x73FFFFFF),
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 15.sp,
                    )
                }
            } else {
                null
            },
            textStyle = TextStyle(
                color = Color.White,
                fontFamily = FontFamily.SansSerif,
                fontSize = 16.sp,
            ),
            keyboardOptions = KeyboardOptions(
                capitalization = capitalization,
                keyboardType = keyboardType,
            ),
            visualTransformation = visualTransformation,
            isError = isError,
            shape = RoundedCornerShape(26.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                disabledTextColor = Color(0x80FFFFFF),
                focusedContainerColor = Color(0x24FFFFFF),
                unfocusedContainerColor = if (gate.active) Color(0x24FFFFFF) else Color(0x14FFFFFF),
                disabledContainerColor = Color(0x0FFFFFFF),
                errorContainerColor = Color(0x14FFFFFF),
                cursorColor = PlaylistCyan,
                errorCursorColor = Color(0xFFFF7A7A),
                focusedBorderColor = PlaylistCyan,
                unfocusedBorderColor = if (gate.active) PlaylistCyan else Color(0x99FFFFFF),
                disabledBorderColor = Color(0x4DFFFFFF),
                errorBorderColor = Color(0xFFFF7A7A),
                focusedLabelColor = PlaylistCyan,
                unfocusedLabelColor = if (gate.active) PlaylistCyan else Color(0xE6FFFFFF),
                errorLabelColor = Color(0xFFFF9A9A),
            ),
        )
    }
}

@Composable
private fun PlaylistHint(
    text: String,
    error: Boolean = false,
) {
    Text(
        text = text,
        color = if (error) Color(0xFFFFA0A0) else Color(0xB3FFFFFF),
        fontFamily = FontFamily.SansSerif,
        fontSize = 11.sp,
        lineHeight = 15.sp,
    )
}

@Composable
private fun OrRow() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(Color(0x59FFFFFF)),
        )
        Text(
            text = stringResource(R.string.settings_or),
            color = Color(0xCCFFFFFF),
            fontFamily = FontFamily.SansSerif,
            fontSize = 11.sp,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(Color(0x59FFFFFF)),
        )
    }
}

@Composable
private fun PlaylistMessageCard(text: String) {
    val shape = RoundedCornerShape(16.dp)
    Text(
        text = text,
        color = Color(0xFFFFE3E3),
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0x33FF5C5C))
            .border(1.dp, Color(0x99FF7A7A), shape)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    )
}

@Composable
private fun PlaylistBigIcon(iconRes: Int) {
    Box(
        modifier = Modifier
            .size(86.dp)
            .clip(CircleShape)
            .background(PlaylistGlass)
            .border(1.dp, PlaylistGlassBorder, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(38.dp),
        )
    }
}

@Composable
private fun PlaylistPaneDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(1.dp)
            .background(Color(0x59FFFFFF)),
    )
}

@Composable
private fun PlaylistIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Color) -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val tint = if (focused) PlaylistFocusText else Color.White
    Box(
        modifier = modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(if (focused) PlaylistFocusBg else PlaylistGlass)
            .border(
                if (focused) 2.dp else 1.dp,
                if (focused) PlaylistCyan else PlaylistGlassBorder,
                CircleShape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content(tint)
    }
}

@Composable
private fun PlaylistPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    selected: Boolean = false,
    enabled: Boolean = true,
    height: Dp = 50.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
    leadingIcon: (@Composable (Color) -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val lightBg = enabled && (if (primary) focused else (focused || selected))
    val bg = when {
        !enabled -> if (primary) PlaylistCyan.copy(alpha = 0.35f) else Color(0x1AFFFFFF)
        lightBg -> PlaylistFocusBg
        primary -> PlaylistCyan
        else -> PlaylistGlass
    }
    val fg = when {
        !enabled -> Color(0xCCFFFFFF)
        lightBg -> PlaylistFocusText
        else -> Color.White
    }
    val shape = RoundedCornerShape(50)
    var container = Modifier
        .height(height)
        .clip(shape)
        .background(bg)
    container = when {
        focused -> container.border(2.dp, PlaylistCyan, shape)
        primary && enabled -> container
        selected -> container.border(1.5.dp, PlaylistGlassBorder, shape)
        else -> container.border(1.dp, PlaylistGlassBorder, shape)
    }
    Row(
        modifier = modifier
            .then(container)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        leadingIcon?.let { icon ->
            icon(fg)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            color = fg,
            fontFamily = FontFamily.SansSerif,
            fontSize = 15.sp,
            fontWeight = if (primary || selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun savedSubtitle(list: SavedList): String {
    val kind = sourceKindLabel(list.source)
    val updated = if (list.updatedAt > 0L) {
        stringResource(R.string.im_playlist_updated, ImFormat.dateTime(list.updatedAt))
    } else {
        null
    }
    val expiresAt = list.expiresAt
    val expiry = if (list.source is SourceConfig.Stalker && expiresAt != null) {
        val state = playlistExpiryState(expiresAt, System.currentTimeMillis())
        if (state.expired) {
            stringResource(R.string.im_playlist_expired_short)
        } else {
            stringResource(R.string.im_playlist_expires_short, ImFormat.shortDate(expiresAt))
        }
    } else {
        null
    }
    return listOfNotNull(kind, updated, expiry).joinToString(" · ")
}

@Composable
private fun unsavedSubtitle(source: SourceConfig, channelCount: Int): String =
    sourceKindLabel(source) + " · " + stringResource(R.string.settings_channel_count, channelCount)

@Composable
private fun sourceKindLabel(source: SourceConfig): String = when (source) {
    is SourceConfig.M3uUrl -> stringResource(R.string.im_playlist_kind_m3u)
    is SourceConfig.M3uFile -> stringResource(R.string.im_playlist_kind_m3u_file)
    is SourceConfig.Xtream -> stringResource(R.string.im_playlist_kind_xtream)
    is SourceConfig.Stalker -> stringResource(R.string.im_playlist_kind_stalker)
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
    is SourceConfig.M3uUrl -> stringResource(
        if (source.mac.isNullOrBlank()) R.string.settings_source_m3u else R.string.settings_source_m3u_mac,
    )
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
