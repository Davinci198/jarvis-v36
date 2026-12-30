package com.jarvis.iptv.ui.sources

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.model.SourceMode
import com.jarvis.iptv.data.remote.UrlSafety
import com.jarvis.iptv.data.repository.SourceState
import com.jarvis.iptv.ui.DraftState
import com.jarvis.iptv.ui.JarvisUiState
import com.jarvis.iptv.ui.JarvisViewModel
import com.jarvis.iptv.ui.UpdateState
import com.jarvis.iptv.ui.components.TvTextFieldGate
import com.jarvis.iptv.ui.theme.JarvisColors
import com.jarvis.iptv.ui.theme.JarvisFontFamily
import com.jarvis.iptv.util.AppLocale
import com.jarvis.iptv.util.JarvisLog
import com.jarvis.iptv.util.findActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val MAC_REGEX = Regex("^([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}$")
private const val TOAST_MS = 2600L
private val PanelShape = RoundedCornerShape(6.dp)
private val FieldShape = RoundedCornerShape(4.dp)

@Composable
fun SourcesScreen(
    ui: JarvisUiState,
    viewModel: JarvisViewModel,
    onOpenMenu: () -> Unit = {},
    onTextFieldFocusChanged: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fileReadFailedToast = stringResource(R.string.settings_toast_file_read_failed)
    val noFilePickerToast = stringResource(R.string.settings_toast_no_file_picker)
    var fileToast by remember { mutableStateOf<String?>(null) }
    var readingFile by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        JarvisLog.i("UI file picker result hasUri=${uri != null}")
        if (uri != null) {
            scope.launch {
                readingFile = true
                try {
                    val text = readM3uUri(context, uri)
                    JarvisLog.i("UI file read ok chars=${text.length}")
                    viewModel.loadM3uFile(text)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    JarvisLog.e("UI file read failed", error)
                    fileToast = error.message ?: fileReadFailedToast
                } finally {
                    readingFile = false
                }
            }
        }
    }

    val busy = ui.source.loading || readingFile
    val stateToast = ui.draft.toast
    val shownToast = fileToast ?: stateToast

    DisposableEffect(Unit) {
        onDispose { onTextFieldFocusChanged(false) }
    }

    LaunchedEffect(stateToast) {
        if (stateToast != null) {
            delay(TOAST_MS)
            viewModel.consumeToast()
        }
    }
    LaunchedEffect(fileToast) {
        if (fileToast != null) {
            delay(TOAST_MS)
            fileToast = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(JarvisColors.bg)
            .imePadding(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { SourcesHeader(onOpenMenu = onOpenMenu) }
            item { LanguagePanel() }
            item {
                ActiveCachePanel(
                    source = ui.source,
                    busy = busy,
                    onPurge = viewModel::clearSource,
                )
            }
            item {
                UpdatePanel(
                    update = ui.update,
                    onCheck = viewModel::checkForUpdate,
                    onUpdate = viewModel::downloadAndInstallUpdate,
                )
            }
            item {
                ListNameField(
                    value = ui.draft.listName,
                    onValueChange = viewModel::onListNameChange,
                    onFocusChanged = onTextFieldFocusChanged,
                )
            }
            item {
                ModeSelector(
                    mode = ui.draft.mode,
                    onModeChange = viewModel::onModeChange,
                )
            }
            item {
                when (ui.draft.mode) {
                    SourceMode.M3U_URL -> M3uForm(
                        draft = ui.draft,
                        loading = ui.source.loading,
                        busy = busy,
                        readingFile = readingFile,
                        onUrlChange = viewModel::onM3uUrlChange,
                        onMacChange = viewModel::onM3uMacChange,
                        onEpgUrlChange = viewModel::onEpgUrlChange,
                        onSubmit = viewModel::submit,
                        onPickFile = {
                            JarvisLog.i("UI open file picker")
                            try {
                                filePicker.launch(arrayOf("*/*"))
                            } catch (error: Exception) {
                                JarvisLog.e("UI file picker launch failed", error)
                                fileToast = error.message
                                    ?: noFilePickerToast
                            }
                        },
                        onFieldFocusChanged = onTextFieldFocusChanged,
                    )

                    SourceMode.XTREAM -> XtreamForm(
                        draft = ui.draft,
                        loading = ui.source.loading,
                        busy = busy,
                        onHostChange = viewModel::onHostChange,
                        onUsernameChange = viewModel::onUsernameChange,
                        onPasswordChange = viewModel::onPasswordChange,
                        onSubmit = viewModel::submit,
                        onFieldFocusChanged = onTextFieldFocusChanged,
                    )

                    SourceMode.STALKER -> StalkerForm(
                        draft = ui.draft,
                        loading = ui.source.loading,
                        busy = busy,
                        onPortalChange = viewModel::onPortalChange,
                        onMacChange = viewModel::onMacChange,
                        onSubmit = viewModel::submit,
                        onFieldFocusChanged = onTextFieldFocusChanged,
                    )
                }
            }
            ui.source.error?.let { message ->
                item { ErrorBox(message = message) }
            }
            item {
                SavedListsPanel(
                    source = ui.source,
                    listName = ui.draft.listName,
                    busy = busy,
                    onSaveCurrent = viewModel::saveCurrentList,
                    onActivate = viewModel::activateSavedList,
                    onDelete = viewModel::deleteSavedList,
                )
            }
        }

        if (shownToast != null) {
            ToastOverlay(
                message = shownToast,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun UpdatePanel(
    update: UpdateState,
    onCheck: () -> Unit,
    onUpdate: () -> Unit,
) {
    val title = stringResource(R.string.settings_update_title)
    val versionLabel = buildString {
        append(update.currentVersionName.ifEmpty { "?" })
        if (update.currentVersionCode > 0L) {
            append(" (").append(update.currentVersionCode).append(")")
        }
    }
    val installedVersionText = stringResource(
        R.string.settings_update_installed_version,
        versionLabel,
    )
    val info = update.info
    val availableVersionText = if (info != null) {
        stringResource(
            R.string.settings_update_available,
            info.versionName,
            info.versionCode,
        )
    } else {
        null
    }
    val installPermissionHint = stringResource(R.string.settings_update_install_permission_hint)
    val downloadingText = stringResource(R.string.settings_update_downloading, update.progress)
    val updateNowLabel = stringResource(R.string.settings_update_now)
    val checkingLabel = stringResource(R.string.settings_update_checking)
    val checkLabel = stringResource(R.string.settings_update_check)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(JarvisColors.bgPanel)
            .border(1.dp, JarvisColors.border, PanelShape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            color = JarvisColors.accent,
            fontFamily = JarvisFontFamily,
            fontSize = 10.sp,
            letterSpacing = 2.sp,
        )
        Text(
            text = installedVersionText,
            color = JarvisColors.textDim,
            fontFamily = JarvisFontFamily,
            fontSize = 10.sp,
        )
        if (info != null) {
            Text(
                text = availableVersionText ?: "",
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 12.sp,
                letterSpacing = 0.5.sp,
            )
            info.notes?.let { notes ->
                Text(
                    text = notes.take(300),
                    color = JarvisColors.textDim,
                    fontFamily = JarvisFontFamily,
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (update.needsInstallPermission) {
                FormHint(installPermissionHint)
            }
            if (update.downloading) {
                Text(
                    text = downloadingText,
                    color = JarvisColors.accent,
                    fontFamily = JarvisFontFamily,
                    fontSize = 10.sp,
                    letterSpacing = 1.sp,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(FieldShape)
                        .background(JarvisColors.bg),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(update.progress.coerceIn(0, 100) / 100f)
                            .height(6.dp)
                            .background(JarvisColors.accent),
                    )
                }
            } else {
                FocusableHudButton(
                    onClick = onUpdate,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    enabled = !update.checking && !update.downloading,
                    filled = true,
                ) {
                    Text(
                        text = updateNowLabel,
                        color = JarvisColors.bg,
                        fontFamily = JarvisFontFamily,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                    )
                }
            }
        }
        FocusableHudButton(
            onClick = onCheck,
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp),
            enabled = !update.checking && !update.downloading,
        ) {
            if (update.checking) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = JarvisColors.accent,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = checkingLabel,
                    color = JarvisColors.accent,
                    fontFamily = JarvisFontFamily,
                    fontSize = 10.sp,
                    letterSpacing = 1.sp,
                )
            } else {
                Text(
                    text = checkLabel,
                    color = JarvisColors.accent,
                    fontFamily = JarvisFontFamily,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                )
            }
        }
        update.message?.let { message ->
            Text(
                text = message,
                color = JarvisColors.textDim,
                fontFamily = JarvisFontFamily,
                fontSize = 10.sp,
                lineHeight = 15.sp,
            )
        }
        update.error?.let { message ->
            ValidationError(message)
        }
    }
}

@Composable
private fun ListNameField(
    value: String,
    onValueChange: (String) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
) {
    val nameLabel = stringResource(R.string.settings_list_name_label)
    val namePlaceholder = stringResource(R.string.settings_list_name_placeholder)
    val nameHint = stringResource(R.string.settings_list_name_hint)
    Column(modifier = Modifier.fillMaxWidth()) {
        FieldLabel(nameLabel)
        Spacer(modifier = Modifier.height(4.dp))
        HudTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = namePlaceholder,
            onFocusChanged = onFocusChanged,
        )
        Spacer(modifier = Modifier.height(4.dp))
        FormHint(nameHint)
    }
}

@Composable
private fun SavedListsPanel(
    source: SourceState,
    listName: String,
    busy: Boolean,
    onSaveCurrent: () -> Unit,
    onActivate: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val title = stringResource(R.string.settings_saved_lists_title)
    val saveCurrentLabel = stringResource(R.string.settings_save_current)
    val trimmedName = listName.trim()
    val saveNamedLabel = stringResource(
        R.string.settings_save_named,
        trimmedName.take(28),
    )
    val saveLabel = if (trimmedName.isEmpty()) saveCurrentLabel else saveNamedLabel
    val activeListName = stringResource(R.string.settings_active_list_name)
    val emptyNoListsText = stringResource(R.string.settings_saved_lists_empty_none)
    val emptyActiveUnsavedText = stringResource(
        R.string.settings_saved_lists_empty_active_unsaved,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(JarvisColors.bgPanel)
            .border(1.dp, JarvisColors.border, PanelShape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            color = JarvisColors.accent,
            fontFamily = JarvisFontFamily,
            fontSize = 10.sp,
            letterSpacing = 2.sp,
        )
        val activeSource = source.source
        val hasActive = activeSource != null && source.channels.isNotEmpty()
        if (hasActive) {
            FocusableHudButton(
                onClick = onSaveCurrent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp),
                enabled = !busy,
                filled = true,
            ) {
                Text(
                    text = saveLabel,
                    color = JarvisColors.bg,
                    fontFamily = JarvisFontFamily,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val activeInSaved = activeSource != null &&
            source.savedLists.any { it.source.sourceId == activeSource.sourceId }
        if (activeSource != null && !activeInSaved) {
            SavedListCard(
                name = activeListName,
                source = activeSource,
                channelCount = source.channels.size,
                active = true,
                canActivate = false,
                canDelete = false,
                busy = busy,
                onActivate = {},
                onDelete = {},
            )
        }
        if (source.savedLists.isEmpty()) {
            Text(
                text = if (activeSource == null) emptyNoListsText else emptyActiveUnsavedText,
                color = JarvisColors.textDim,
                fontFamily = JarvisFontFamily,
                fontSize = 10.sp,
                lineHeight = 15.sp,
            )
        }
        source.savedLists.forEach { list ->
            val isActive = activeSource != null && list.source.sourceId == activeSource.sourceId
            SavedListCard(
                name = list.name,
                source = list.source,
                channelCount = list.channelCount,
                active = isActive,
                canActivate = !isActive,
                canDelete = true,
                busy = busy,
                onActivate = { onActivate(list.id) },
                onDelete = { onDelete(list.id) },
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
    canActivate: Boolean,
    canDelete: Boolean,
    busy: Boolean,
    onActivate: () -> Unit,
    onDelete: () -> Unit,
) {
    val activeBadge = stringResource(R.string.settings_list_active_badge)
    val targetLabel = listTargetLabel(source)
    val channelCountLabel = stringResource(R.string.settings_channel_count, channelCount)
    val activateLabel = stringResource(R.string.settings_activate)
    val deleteLabel = stringResource(R.string.settings_delete)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FieldShape)
            .background(if (active) JarvisColors.accent.copy(alpha = 0.07f) else JarvisColors.bg)
            .border(
                1.dp,
                if (active) JarvisColors.accentDim else JarvisColors.border,
                FieldShape,
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = name,
                modifier = Modifier.weight(1f),
                color = JarvisColors.text,
                fontFamily = JarvisFontFamily,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (active) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = activeBadge,
                    color = JarvisColors.accent,
                    fontFamily = JarvisFontFamily,
                    fontSize = 9.sp,
                    letterSpacing = 1.sp,
                )
            }
        }
        Text(
            text = targetLabel,
            color = JarvisColors.textDim,
            fontFamily = JarvisFontFamily,
            fontSize = 10.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = channelCountLabel,
            color = JarvisColors.textMuted,
            fontFamily = JarvisFontFamily,
            fontSize = 10.sp,
        )
        if (canActivate || canDelete) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (canActivate) {
                    FocusableHudButton(
                        onClick = onActivate,
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp),
                        enabled = !busy,
                    ) {
                        Text(
                            text = activateLabel,
                            color = JarvisColors.accent,
                            fontFamily = JarvisFontFamily,
                            fontSize = 10.sp,
                            letterSpacing = 1.sp,
                        )
                    }
                }
                if (canDelete) {
                    FocusableHudButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp),
                        enabled = !busy,
                        accent = JarvisColors.red,
                    ) {
                        Text(
                            text = deleteLabel,
                            color = JarvisColors.red,
                            fontFamily = JarvisFontFamily,
                            fontSize = 10.sp,
                            letterSpacing = 1.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SourcesHeader(onOpenMenu: () -> Unit) {
    val title = stringResource(R.string.settings_header_title)
    val subtitle = stringResource(R.string.settings_header_subtitle)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FocusableHudButton(
                onClick = onOpenMenu,
                modifier = Modifier
                    .width(42.dp)
                    .height(36.dp),
                contentPadding = PaddingValues(horizontal = 0.dp),
            ) {
                Text(
                    text = "☰",
                    color = JarvisColors.accent,
                    fontFamily = JarvisFontFamily,
                    fontSize = 15.sp,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(JarvisColors.accent),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 15.sp,
                letterSpacing = 2.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            color = JarvisColors.textDim,
            fontFamily = JarvisFontFamily,
            fontSize = 10.sp,
            letterSpacing = 1.sp,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(JarvisColors.border),
        )
    }
}

@Composable
private fun LanguagePanel() {
    val context = LocalContext.current
    val current = AppLocale.currentLanguage(context)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(JarvisColors.bgPanel)
            .border(1.dp, JarvisColors.border, PanelShape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.language_title),
            color = JarvisColors.accent,
            fontFamily = JarvisFontFamily,
            fontSize = 10.sp,
            letterSpacing = 2.sp,
        )
        Text(
            text = stringResource(R.string.language_hint),
            color = JarvisColors.textDim,
            fontFamily = JarvisFontFamily,
            fontSize = 11.sp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FocusableHudButton(
                onClick = {
                    if (current != AppLocale.EN) {
                        AppLocale.setLanguage(context, AppLocale.EN)
                        context.findActivity()?.recreate()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp),
                selected = current == AppLocale.EN,
            ) {
                Text(
                    text = stringResource(R.string.language_english),
                    color = if (current == AppLocale.EN) JarvisColors.accent else JarvisColors.text,
                    fontFamily = JarvisFontFamily,
                    fontSize = 12.sp,
                    letterSpacing = 1.sp,
                )
            }
            FocusableHudButton(
                onClick = {
                    if (current != AppLocale.RO) {
                        AppLocale.setLanguage(context, AppLocale.RO)
                        context.findActivity()?.recreate()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp),
                selected = current == AppLocale.RO,
            ) {
                Text(
                    text = stringResource(R.string.language_romanian),
                    color = if (current == AppLocale.RO) JarvisColors.accent else JarvisColors.text,
                    fontFamily = JarvisFontFamily,
                    fontSize = 12.sp,
                    letterSpacing = 1.sp,
                )
            }
        }
    }
}

@Composable
private fun ActiveCachePanel(
    source: SourceState,
    busy: Boolean,
    onPurge: () -> Unit,
) {
    val title = stringResource(R.string.settings_active_cache_title)
    val emptyText = stringResource(R.string.settings_active_cache_empty)
    val config = source.source
    val sourceText = if (config != null) sourceLabel(config) else ""
    val totalLabel = stringResource(R.string.settings_stat_total)
    val seriesLabel = stringResource(R.string.settings_stat_series)
    val purgeLabel = stringResource(R.string.settings_purge_cache)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(JarvisColors.bgPanel)
            .border(1.dp, JarvisColors.border, PanelShape)
            .padding(14.dp),
    ) {
        Text(
            text = title,
            color = JarvisColors.accent,
            fontFamily = JarvisFontFamily,
            fontSize = 10.sp,
            letterSpacing = 2.sp,
        )
        if (config == null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = emptyText,
                color = JarvisColors.textDim,
                fontFamily = JarvisFontFamily,
                fontSize = 11.sp,
                letterSpacing = 1.sp,
            )
        } else {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = sourceText,
                color = JarvisColors.text,
                fontFamily = JarvisFontFamily,
                fontSize = 12.sp,
                letterSpacing = 0.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatBox(
                    label = totalLabel,
                    value = source.channels.size,
                    modifier = Modifier.weight(1f),
                )
                StatBox(
                    label = "LIVE",
                    value = source.channels.count { it.kind == ChannelKind.LIVE },
                    modifier = Modifier.weight(1f),
                )
                StatBox(
                    label = "VOD",
                    value = source.channels.count { it.kind == ChannelKind.VOD },
                    modifier = Modifier.weight(1f),
                )
                StatBox(
                    label = seriesLabel,
                    value = source.channels.count { it.kind == ChannelKind.SERIES },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            FocusableHudButton(
                onClick = onPurge,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
                enabled = !busy,
                accent = JarvisColors.red,
            ) {
                Text(
                    text = purgeLabel,
                    color = if (busy) JarvisColors.textMuted else JarvisColors.red,
                    fontFamily = JarvisFontFamily,
                    fontSize = 12.sp,
                    letterSpacing = 1.5.sp,
                )
            }
        }
    }
}

@Composable
private fun StatBox(
    label: String,
    value: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(FieldShape)
            .background(JarvisColors.bg)
            .border(1.dp, JarvisColors.border, FieldShape)
            .padding(8.dp),
    ) {
        Text(
            text = value.toString(),
            color = JarvisColors.accent,
            fontFamily = JarvisFontFamily,
            fontSize = 18.sp,
            letterSpacing = 1.sp,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = JarvisColors.textDim,
            fontFamily = JarvisFontFamily,
            fontSize = 9.sp,
            letterSpacing = 1.5.sp,
        )
    }
}

@Composable
private fun ModeSelector(
    mode: SourceMode,
    onModeChange: (SourceMode) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ModeButton(
            label = "M3U",
            selected = mode == SourceMode.M3U_URL,
            onClick = { onModeChange(SourceMode.M3U_URL) },
            modifier = Modifier.weight(1f),
        )
        ModeButton(
            label = "XTREAM",
            selected = mode == SourceMode.XTREAM,
            onClick = { onModeChange(SourceMode.XTREAM) },
            modifier = Modifier.weight(1f),
        )
        ModeButton(
            label = "STALKER MAC",
            selected = mode == SourceMode.STALKER,
            onClick = { onModeChange(SourceMode.STALKER) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ModeButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FocusableHudButton(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        selected = selected,
        shape = PanelShape,
        contentPadding = PaddingValues(horizontal = 6.dp),
    ) {
        Text(
            text = label,
            color = if (selected) JarvisColors.accent else JarvisColors.textDim,
            fontFamily = JarvisFontFamily,
            fontSize = 11.sp,
            letterSpacing = 0.8.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun M3uForm(
    draft: DraftState,
    loading: Boolean,
    busy: Boolean,
    readingFile: Boolean,
    onUrlChange: (String) -> Unit,
    onMacChange: (String) -> Unit,
    onEpgUrlChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onPickFile: () -> Unit,
    onFieldFocusChanged: (Boolean) -> Unit,
) {
    val macInvalid = draft.m3uMac.isNotBlank() && !MAC_REGEX.matches(draft.m3uMac.trim())
    val epgInvalid = draft.epgUrl.isNotBlank() && !UrlSafety.isHttpUrl(draft.epgUrl.trim())
    val playlistUrlLabel = stringResource(R.string.settings_m3u_playlist_url_label)
    val macOptionalLabel = stringResource(R.string.settings_m3u_mac_optional_label)
    val macInvalidText = stringResource(R.string.settings_mac_invalid)
    val macHint = stringResource(R.string.settings_m3u_mac_hint)
    val epgLabel = stringResource(R.string.settings_m3u_epg_url_label)
    val epgHint = stringResource(R.string.settings_m3u_epg_hint)
    val epgInvalidText = stringResource(R.string.settings_epg_url_invalid)
    val loadUrlLabel = stringResource(R.string.settings_load_url)
    val selectFileLabel = stringResource(R.string.settings_select_local_m3u)
    FormCard {
        FieldLabel(playlistUrlLabel)
        HudTextField(
            value = draft.m3uUrl,
            onValueChange = onUrlChange,
            placeholder = "https://example.com/playlist.m3u",
            keyboardType = KeyboardType.Uri,
            onFocusChanged = onFieldFocusChanged,
        )
        FieldLabel(macOptionalLabel)
        HudTextField(
            value = draft.m3uMac,
            onValueChange = { onMacChange(it.take(17)) },
            placeholder = "00:1A:79:12:34:56",
            capitalization = KeyboardCapitalization.Characters,
            isError = macInvalid,
            onFocusChanged = onFieldFocusChanged,
        )
        if (macInvalid) {
            ValidationError(macInvalidText)
        } else {
            FormHint(macHint)
        }
        FieldLabel(epgLabel)
        HudTextField(
            value = draft.epgUrl,
            onValueChange = onEpgUrlChange,
            placeholder = "https://example.com/epg.xml",
            keyboardType = KeyboardType.Uri,
            isError = epgInvalid,
            onFocusChanged = onFieldFocusChanged,
        )
        if (epgInvalid) {
            ValidationError(epgInvalidText)
        } else {
            FormHint(epgHint)
        }
        LoadButton(
            loading = loading,
            enabled = draft.formReady && !busy && !macInvalid && !epgInvalid,
            label = loadUrlLabel,
            onClick = onSubmit,
        )
        OrDivider()
        FocusableHudButton(
            onClick = onPickFile,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            enabled = draft.formReady && !busy && !epgInvalid,
        ) {
            if (readingFile) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = JarvisColors.accent,
                    strokeWidth = 2.dp,
                )
            } else {
                Text(
                    text = selectFileLabel,
                    color = JarvisColors.accent,
                    fontFamily = JarvisFontFamily,
                    fontSize = 12.sp,
                    letterSpacing = 1.2.sp,
                )
            }
        }
    }
}

@Composable
private fun XtreamForm(
    draft: DraftState,
    loading: Boolean,
    busy: Boolean,
    onHostChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onFieldFocusChanged: (Boolean) -> Unit,
) {
    val hostLabel = stringResource(R.string.settings_xtream_host_label)
    val usernameLabel = stringResource(R.string.settings_username_label)
    val usernamePlaceholder = stringResource(R.string.settings_username_placeholder)
    val passwordLabel = stringResource(R.string.settings_password_label)
    val credentialsHint = stringResource(R.string.settings_xtream_credentials_hint)
    val syncLabel = stringResource(R.string.settings_sync_xtream)
    FormCard {
        FieldLabel(hostLabel)
        HudTextField(
            value = draft.host,
            onValueChange = onHostChange,
            placeholder = "http://server.tld:8080",
            keyboardType = KeyboardType.Uri,
            onFocusChanged = onFieldFocusChanged,
        )
        FieldLabel(usernameLabel)
        HudTextField(
            value = draft.username,
            onValueChange = onUsernameChange,
            placeholder = usernamePlaceholder,
            onFocusChanged = onFieldFocusChanged,
        )
        FieldLabel(passwordLabel)
        HudTextField(
            value = draft.password,
            onValueChange = onPasswordChange,
            placeholder = "••••••••",
            keyboardType = KeyboardType.Password,
            visualTransformation = PasswordVisualTransformation(),
            onFocusChanged = onFieldFocusChanged,
        )
        FormHint(credentialsHint)
        LoadButton(
            loading = loading,
            enabled = draft.formReady && !busy,
            label = syncLabel,
            onClick = onSubmit,
        )
    }
}

@Composable
private fun StalkerForm(
    draft: DraftState,
    loading: Boolean,
    busy: Boolean,
    onPortalChange: (String) -> Unit,
    onMacChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onFieldFocusChanged: (Boolean) -> Unit,
) {
    val macInvalid = draft.mac.isNotBlank() && !MAC_REGEX.matches(draft.mac.trim())
    val portalLabel = stringResource(R.string.settings_stalker_portal_label)
    val macLabel = stringResource(R.string.settings_stalker_mac_label)
    val macInvalidText = stringResource(R.string.settings_mac_invalid)
    val stalkerHint = stringResource(R.string.settings_stalker_hint)
    val syncLabel = stringResource(R.string.settings_sync_stalker)
    FormCard {
        FieldLabel(portalLabel)
        HudTextField(
            value = draft.portal,
            onValueChange = onPortalChange,
            placeholder = "http://portal.exemplu.ro:8080/c/",
            keyboardType = KeyboardType.Uri,
            onFocusChanged = onFieldFocusChanged,
        )
        FieldLabel(macLabel)
        HudTextField(
            value = draft.mac,
            onValueChange = { onMacChange(it.take(17)) },
            placeholder = "00:1A:79:12:34:56",
            capitalization = KeyboardCapitalization.Characters,
            isError = macInvalid,
            onFocusChanged = onFieldFocusChanged,
        )
        if (macInvalid) {
            ValidationError(macInvalidText)
        }
        FormHint(stalkerHint)
        LoadButton(
            loading = loading,
            enabled = draft.formReady && !busy && !macInvalid,
            label = syncLabel,
            onClick = onSubmit,
        )
    }
}

@Composable
private fun FormCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(JarvisColors.bgElevated)
            .border(1.dp, JarvisColors.border, PanelShape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        content()
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(top = 4.dp),
        color = JarvisColors.accent,
        fontFamily = JarvisFontFamily,
        fontSize = 10.sp,
        letterSpacing = 2.sp,
    )
}

@Composable
private fun FormHint(text: String) {
    Text(
        text = text,
        color = JarvisColors.textDim,
        fontFamily = JarvisFontFamily,
        fontSize = 10.sp,
        lineHeight = 16.sp,
    )
}

@Composable
private fun ValidationError(text: String) {
    Text(
        text = text,
        color = JarvisColors.red,
        fontFamily = JarvisFontFamily,
        fontSize = 10.sp,
        letterSpacing = 0.3.sp,
    )
}

@Composable
private fun HudTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    keyboardType: KeyboardType = KeyboardType.Text,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    isError: Boolean = false,
    onFocusChanged: (Boolean) -> Unit = {},
) {
    TvTextFieldGate(
        modifier = modifier,
        onFocusChanged = onFocusChanged,
    ) { gate ->
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = gate.fieldModifier,
            readOnly = gate.gated && !gate.editing,
            singleLine = true,
            placeholder = {
                Text(
                    text = placeholder,
                    color = JarvisColors.textMuted,
                    fontFamily = JarvisFontFamily,
                    fontSize = 13.sp,
                )
            },
            textStyle = TextStyle(
                color = JarvisColors.text,
                fontFamily = JarvisFontFamily,
                fontSize = 13.sp,
                letterSpacing = 0.5.sp,
            ),
            visualTransformation = visualTransformation,
            keyboardOptions = KeyboardOptions(
                capitalization = capitalization,
                keyboardType = keyboardType,
            ),
            isError = isError,
            shape = FieldShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = JarvisColors.text,
                unfocusedTextColor = JarvisColors.text,
                disabledTextColor = JarvisColors.textMuted,
                focusedContainerColor = JarvisColors.bg,
                unfocusedContainerColor = JarvisColors.bg,
                disabledContainerColor = JarvisColors.bg,
                errorContainerColor = JarvisColors.bg,
                cursorColor = JarvisColors.accent,
                errorCursorColor = JarvisColors.red,
                focusedBorderColor = JarvisColors.accent,
                unfocusedBorderColor = if (gate.active) JarvisColors.accent else JarvisColors.border,
                disabledBorderColor = JarvisColors.border,
                errorBorderColor = JarvisColors.red,
                focusedPlaceholderColor = JarvisColors.textMuted,
                unfocusedPlaceholderColor = JarvisColors.textMuted,
                errorPlaceholderColor = JarvisColors.textMuted,
            ),
        )
    }
}

@Composable
private fun LoadButton(
    loading: Boolean,
    enabled: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    FocusableHudButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        enabled = enabled && !loading,
        filled = true,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = JarvisColors.bg,
                strokeWidth = 2.dp,
            )
        } else {
            Text(
                text = label,
                color = JarvisColors.bg,
                fontFamily = JarvisFontFamily,
                fontSize = 12.sp,
                letterSpacing = 1.5.sp,
            )
        }
    }
}

@Composable
private fun OrDivider() {
    val orLabel = stringResource(R.string.settings_or)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(JarvisColors.border),
        )
        Text(
            text = orLabel,
            color = JarvisColors.textMuted,
            fontFamily = JarvisFontFamily,
            fontSize = 10.sp,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(JarvisColors.border),
        )
    }
}

@Composable
private fun FocusableHudButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    filled: Boolean = false,
    accent: Color = JarvisColors.accent,
    shape: Shape = FieldShape,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val background = when {
        filled && enabled -> accent
        filled -> accent.copy(alpha = 0.5f)
        selected -> accent.copy(alpha = 0.1f)
        focused && enabled -> accent.copy(alpha = 0.1f)
        else -> Color.Transparent
    }
    val borderColor = when {
        !enabled -> JarvisColors.border
        focused || selected || filled -> accent
        else -> JarvisColors.border
    }
    val borderWidth = if (focused || selected) 2.dp else 1.dp

    Box(
        modifier = modifier
            .graphicsLayer {
                val scale = if (focused && enabled) 1.03f else 1f
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(background, shape)
            .border(borderWidth, borderColor, shape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
private fun ErrorBox(message: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FieldShape)
            .background(JarvisColors.red.copy(alpha = 0.08f))
            .border(1.dp, JarvisColors.red, FieldShape)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "!",
            color = JarvisColors.red,
            fontFamily = JarvisFontFamily,
            fontSize = 14.sp,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = message,
            modifier = Modifier.weight(1f),
            color = JarvisColors.red,
            fontFamily = JarvisFontFamily,
            fontSize = 11.sp,
            letterSpacing = 0.3.sp,
        )
    }
}

@Composable
private fun ToastOverlay(
    message: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
            .clip(PanelShape)
            .background(JarvisColors.bgElevated)
            .border(1.dp, JarvisColors.accent, PanelShape)
            .padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            color = JarvisColors.accent,
            fontFamily = JarvisFontFamily,
            fontSize = 11.sp,
            letterSpacing = 1.sp,
            textAlign = TextAlign.Center,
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
