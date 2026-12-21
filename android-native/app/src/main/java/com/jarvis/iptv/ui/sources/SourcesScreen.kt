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
                    fileToast = error.message ?: "Fișierul M3U nu a putut fi citit."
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
                        onSubmit = viewModel::submit,
                        onPickFile = {
                            JarvisLog.i("UI open file picker")
                            try {
                                filePicker.launch(arrayOf("*/*"))
                            } catch (error: Exception) {
                                JarvisLog.e("UI file picker launch failed", error)
                                fileToast = error.message
                                    ?: "Nu există un selector de fișiere pe acest dispozitiv."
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
            text = "ACTUALIZARE APLICAȚIE",
            color = JarvisColors.accent,
            fontFamily = JarvisFontFamily,
            fontSize = 10.sp,
            letterSpacing = 2.sp,
        )
        val versionLabel = buildString {
            append(update.currentVersionName.ifEmpty { "?" })
            if (update.currentVersionCode > 0L) {
                append(" (").append(update.currentVersionCode).append(")")
            }
        }
        Text(
            text = "Versiune instalată: $versionLabel",
            color = JarvisColors.textDim,
            fontFamily = JarvisFontFamily,
            fontSize = 10.sp,
        )
        val info = update.info
        if (info != null) {
            Text(
                text = "Actualizare disponibilă: v${info.versionName} (${info.versionCode})",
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
                FormHint(
                    "Instalarea cere permisiunea „Instalarea aplicațiilor necunoscute” pentru JARVIS."
                )
            }
            if (update.downloading) {
                Text(
                    text = "SE DESCARCĂ... ${update.progress}%",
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
                        text = "ACTUALIZEAZĂ ACUM",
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
                    text = "SE VERIFICĂ...",
                    color = JarvisColors.accent,
                    fontFamily = JarvisFontFamily,
                    fontSize = 10.sp,
                    letterSpacing = 1.sp,
                )
            } else {
                Text(
                    text = "VERIFICĂ ACTUALIZĂRI",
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
    Column(modifier = Modifier.fillMaxWidth()) {
        FieldLabel("NUME LISTĂ (OPȚIONAL)")
        Spacer(modifier = Modifier.height(4.dp))
        HudTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = "ex: Netflix / Digi / Test",
            onFocusChanged = onFocusChanged,
        )
        Spacer(modifier = Modifier.height(4.dp))
        FormHint(
            "La încărcare, lista se salvează automat cu acest nume. Dacă e gol primește " +
                "un nume automat (Listă 1, Listă 2...). Același nume actualizează lista existentă.",
        )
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
            text = "LISTE SALVATE",
            color = JarvisColors.accent,
            fontFamily = JarvisFontFamily,
            fontSize = 10.sp,
            letterSpacing = 2.sp,
        )
        val activeSource = source.source
        val hasActive = activeSource != null && source.channels.isNotEmpty()
        if (hasActive) {
            val trimmedName = listName.trim()
            FocusableHudButton(
                onClick = onSaveCurrent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp),
                enabled = !busy,
                filled = true,
            ) {
                Text(
                    text = if (trimmedName.isEmpty()) {
                        "SALVEAZĂ CURENTA"
                    } else {
                        "SALVEAZĂ „${trimmedName.take(28)}”"
                    },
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
                name = "Listă activă",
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
                text = if (activeSource == null) {
                    "Nicio listă salvată. Încarcă o sursă M3U, Xtream sau Stalker — " +
                        "se salvează automat cu numele din câmpul NUME LISTĂ."
                } else {
                    "Lista activă nu este încă salvată cu nume. Apasă SALVEAZĂ CURENTA " +
                        "ca s-o păstrezi în LISTE SALVATE."
                },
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
                    text = "● ACTIVĂ",
                    color = JarvisColors.accent,
                    fontFamily = JarvisFontFamily,
                    fontSize = 9.sp,
                    letterSpacing = 1.sp,
                )
            }
        }
        Text(
            text = listTargetLabel(source),
            color = JarvisColors.textDim,
            fontFamily = JarvisFontFamily,
            fontSize = 10.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "$channelCount canale",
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
                            text = "ACTIVEAZĂ",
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
                            text = "ȘTERGE",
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
                text = "JARVIS // SETĂRI",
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
            text = "SURSE & LISTE SALVATE · M3U / XTREAM / STALKER MAC",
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(JarvisColors.bgPanel)
            .border(1.dp, JarvisColors.border, PanelShape)
            .padding(14.dp),
    ) {
        Text(
            text = "ACTIVE CACHE",
            color = JarvisColors.accent,
            fontFamily = JarvisFontFamily,
            fontSize = 10.sp,
            letterSpacing = 2.sp,
        )
        val config = source.source
        if (config == null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "NO ACTIVE SOURCE — INJECT BELOW",
                color = JarvisColors.textDim,
                fontFamily = JarvisFontFamily,
                fontSize = 11.sp,
                letterSpacing = 1.sp,
            )
        } else {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = sourceLabel(config),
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
                    label = "TOTAL",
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
                    label = "SERIES",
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
                    text = "PURGE CACHE",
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
    onSubmit: () -> Unit,
    onPickFile: () -> Unit,
    onFieldFocusChanged: (Boolean) -> Unit,
) {
    val macInvalid = draft.m3uMac.isNotBlank() && !MAC_REGEX.matches(draft.m3uMac.trim())
    FormCard {
        FieldLabel("M3U PLAYLIST URL")
        HudTextField(
            value = draft.m3uUrl,
            onValueChange = onUrlChange,
            placeholder = "https://example.com/playlist.m3u",
            keyboardType = KeyboardType.Uri,
            onFocusChanged = onFieldFocusChanged,
        )
        FieldLabel("MAC ADDRESS (OPȚIONAL PENTRU M3U CU MAC)")
        HudTextField(
            value = draft.m3uMac,
            onValueChange = { onMacChange(it.take(17)) },
            placeholder = "00:1A:79:12:34:56",
            capitalization = KeyboardCapitalization.Characters,
            isError = macInvalid,
            onFocusChanged = onFieldFocusChanged,
        )
        if (macInvalid) {
            ValidationError("MAC invalid (format AA:BB:CC:DD:EE:FF)")
        } else {
            FormHint(
                "M3U din URL se încarcă direct în aplicație. Completează MAC-ul doar dacă " +
                    "linkul e „M3U cu MAC” (portal/MAG); altfel lasă gol.",
            )
        }
        LoadButton(
            loading = loading,
            enabled = draft.formReady && !busy && !macInvalid,
            label = "LOAD URL",
            onClick = onSubmit,
        )
        OrDivider()
        FocusableHudButton(
            onClick = onPickFile,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            enabled = draft.formReady && !busy,
        ) {
            if (readingFile) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = JarvisColors.accent,
                    strokeWidth = 2.dp,
                )
            } else {
                Text(
                    text = "SELECT LOCAL .M3U FILE",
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
    FormCard {
        FieldLabel("XTREAM HOST")
        HudTextField(
            value = draft.host,
            onValueChange = onHostChange,
            placeholder = "http://server.tld:8080",
            keyboardType = KeyboardType.Uri,
            onFocusChanged = onFieldFocusChanged,
        )
        FieldLabel("USERNAME")
        HudTextField(
            value = draft.username,
            onValueChange = onUsernameChange,
            placeholder = "user",
            onFocusChanged = onFieldFocusChanged,
        )
        FieldLabel("PASSWORD")
        HudTextField(
            value = draft.password,
            onValueChange = onPasswordChange,
            placeholder = "••••••••",
            keyboardType = KeyboardType.Password,
            visualTransformation = PasswordVisualTransformation(),
            onFocusChanged = onFieldFocusChanged,
        )
        FormHint("Datele de acces rămân doar pe acest dispozitiv, criptate.")
        LoadButton(
            loading = loading,
            enabled = draft.formReady && !busy,
            label = "SYNC XTREAM",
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
    FormCard {
        FieldLabel("STALKER PORTAL URL")
        HudTextField(
            value = draft.portal,
            onValueChange = onPortalChange,
            placeholder = "http://portal.exemplu.ro:8080/c/",
            keyboardType = KeyboardType.Uri,
            onFocusChanged = onFieldFocusChanged,
        )
        FieldLabel("MAC ADDRESS")
        HudTextField(
            value = draft.mac,
            onValueChange = { onMacChange(it.take(17)) },
            placeholder = "00:1A:79:12:34:56",
            capitalization = KeyboardCapitalization.Characters,
            isError = macInvalid,
            onFocusChanged = onFieldFocusChanged,
        )
        if (macInvalid) {
            ValidationError("MAC invalid (format AA:BB:CC:DD:EE:FF)")
        }
        FormHint(
            "Portalul MAG/Stalker se autentifică cu adresa MAC (portal.php / server/load.php). " +
                "Adresa MAC se trimite doar către portalul ales de tine.",
        )
        LoadButton(
            loading = loading,
            enabled = draft.formReady && !busy && !macInvalid,
            label = "SYNC STALKER",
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
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { onFocusChanged(it.isFocused) },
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
            unfocusedBorderColor = JarvisColors.border,
            disabledBorderColor = JarvisColors.border,
            errorBorderColor = JarvisColors.red,
            focusedPlaceholderColor = JarvisColors.textMuted,
            unfocusedPlaceholderColor = JarvisColors.textMuted,
            errorPlaceholderColor = JarvisColors.textMuted,
        ),
    )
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
            text = "OR",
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

private fun listTargetLabel(source: SourceConfig): String = when (source) {
    is SourceConfig.M3uUrl -> "M3U · ${UrlSafety.maskUrl(source.url)}"
    is SourceConfig.M3uFile -> "M3U · FIȘIER LOCAL"
    is SourceConfig.Xtream -> "XTREAM · ${UrlSafety.maskUrl(source.host)}"
    is SourceConfig.Stalker -> "STALKER · ${UrlSafety.maskMac(source.mac)} · ${UrlSafety.maskUrl(source.portal)}"
}

private fun sourceLabel(source: SourceConfig): String = when (source) {
    is SourceConfig.M3uUrl -> if (source.mac.isNullOrBlank()) "M3U" else "M3U + MAC"
    is SourceConfig.M3uFile -> "M3U · LOCAL FILE"
    is SourceConfig.Xtream -> "XTREAM · ${source.username}@${compactHost(source.host)}"
    is SourceConfig.Stalker -> "STALKER · ${source.mac} @ ${compactHost(source.portal)}"
}

private fun compactHost(raw: String): String = raw
    .trim()
    .removePrefix("https://")
    .removePrefix("http://")
    .trimEnd('/')
