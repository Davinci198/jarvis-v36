package com.jarvis.iptv.ui.im

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.settings.AppAccent
import com.jarvis.iptv.data.settings.DisplayMode
import com.jarvis.iptv.ui.JarvisUiState
import com.jarvis.iptv.ui.JarvisViewModel
import com.jarvis.iptv.ui.UpdateState
import com.jarvis.iptv.ui.channels.ChannelFilters
import com.jarvis.iptv.util.AppLocale
import com.jarvis.iptv.util.findActivity

private const val SECTION_LANGUAGE = 0
private const val SECTION_PLAYER = 1
private const val SECTION_PARENTAL = 2
private const val SECTION_PLAYLISTS = 3
private const val SECTION_UPDATE = 4
private const val SECTION_GROUPS = 5
private const val SECTION_DIAGNOSTICS = 6
private const val SECTION_ABOUT = 7
private const val SECTION_OMDB = 8
private const val SECTION_REMOTE = 9
private const val SECTION_EPG = 10
private const val SECTION_PROFILES = 11

@Composable
internal fun ImSettingsScreen(
    ui: JarvisUiState,
    viewModel: JarvisViewModel,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var section by rememberSaveable { mutableIntStateOf(SECTION_LANGUAGE) }
    val isTv = rememberIsTvLayout()

    val sections = listOf(
        Triple(SECTION_LANGUAGE, R.drawable.ic_globe, stringResource(R.string.im_settings_general)),
        Triple(SECTION_PROFILES, R.drawable.ic_series, stringResource(R.string.im_settings_profiles)),
        Triple(SECTION_PLAYER, R.drawable.ic_play_im, stringResource(R.string.im_settings_player)),
        Triple(SECTION_REMOTE, R.drawable.ic_settings_menu, stringResource(R.string.im_settings_remote)),
        Triple(SECTION_EPG, R.drawable.ic_playlist, stringResource(R.string.im_settings_epg_mapping)),
        Triple(SECTION_OMDB, R.drawable.ic_movie, stringResource(R.string.im_settings_omdb)),
        Triple(SECTION_PARENTAL, R.drawable.ic_settings_menu, stringResource(R.string.im_settings_parental)),
        Triple(SECTION_PLAYLISTS, R.drawable.ic_playlist, stringResource(R.string.im_settings_playlists)),
        Triple(SECTION_UPDATE, R.drawable.ic_download, stringResource(R.string.im_settings_update)),
        Triple(SECTION_GROUPS, R.drawable.ic_series, stringResource(R.string.im_settings_groups)),
        Triple(SECTION_DIAGNOSTICS, R.drawable.ic_refresh_im, stringResource(R.string.im_settings_diagnostics)),
        Triple(SECTION_ABOUT, R.drawable.ic_settings_menu, stringResource(R.string.im_settings_about)),
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ImColors.Bg),
    ) {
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
            Text(
                text = stringResource(R.string.im_settings_title),
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (isTv) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
            ) {
                Column(
                    modifier = Modifier
                        .width(280.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(ImDimens.CardRadius))
                        .background(ImColors.Panel)
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    sections.forEach { (id, icon, label) ->
                        SettingsTabRow(
                            iconRes = icon,
                            title = label,
                            selected = section == id,
                            onClick = { section = id },
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(ImDimens.CardRadius))
                        .background(ImColors.Menu.copy(alpha = 0.45f)),
                ) {
                    SectionContent(
                        section = section,
                        ui = ui,
                        viewModel = viewModel,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        } else {
            val groupsTabLabel = stringResource(R.string.im_settings_groups_tab)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                sections.forEach { (id, _, label) ->
                    ImNativeButton(
                        label = if (id == SECTION_GROUPS) groupsTabLabel else label,
                        onClick = { section = id },
                        selected = section == id,
                        height = 38.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            SectionContent(
                section = section,
                ui = ui,
                viewModel = viewModel,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
        }
        ImDpadHint(
            text = stringResource(R.string.im_settings_controls_hint),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun SectionContent(
    section: Int,
    ui: JarvisUiState,
    viewModel: JarvisViewModel,
    modifier: Modifier = Modifier,
) {
    when (section) {
        SECTION_LANGUAGE -> LanguagePane(ui = ui, viewModel = viewModel, modifier = modifier)
        SECTION_PROFILES -> ImProfilesPane(ui = ui, viewModel = viewModel, modifier = modifier)
        SECTION_PLAYER -> ImPlaybackSettingsPane(ui = ui, viewModel = viewModel, modifier = modifier)
        SECTION_REMOTE -> ImRemoteSettingsPane(ui = ui, viewModel = viewModel, modifier = modifier)
        SECTION_EPG -> ImEpgMappingPane(ui = ui, viewModel = viewModel, modifier = modifier)
        SECTION_OMDB -> ImOmdbPane(ui = ui, viewModel = viewModel, modifier = modifier)
        SECTION_PARENTAL -> ImParentalPane(ui = ui, viewModel = viewModel, modifier = modifier)
        SECTION_PLAYLISTS -> ImPlaylistsBackupPane(ui = ui, viewModel = viewModel, modifier = modifier)
        SECTION_UPDATE -> UpdatePane(
            update = ui.update,
            onCheck = viewModel::checkForUpdate,
            onUpdate = viewModel::downloadAndInstallUpdate,
            modifier = modifier,
        )
        SECTION_GROUPS -> GroupsPane(
            ui = ui,
            onToggleHidden = viewModel::toggleGroupHidden,
            onSetHidden = viewModel::setHiddenGroups,
            modifier = modifier,
        )
        SECTION_DIAGNOSTICS -> ImDiagnosticsPane(ui = ui, viewModel = viewModel, modifier = modifier)
        else -> AboutPane(update = ui.update, modifier = modifier)
    }
}

@Composable
private fun SettingsTabRow(
    iconRes: Int,
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                when {
                    focused -> ImColors.Accent
                    selected -> ImColors.Accent.copy(alpha = 0.28f)
                    else -> ImColors.Card
                }
            )
            .then(
                when {
                    focused -> Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(18.dp))
                    selected -> Modifier.border(1.dp, ImColors.Accent, RoundedCornerShape(18.dp))
                    else -> Modifier
                }
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = ImColors.Text,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 15.sp,
            fontWeight = if (focused || selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = ImColors.Text,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun LanguagePane(
    ui: JarvisUiState,
    viewModel: JarvisViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val current = AppLocale.currentLanguage(context)
    val displayMode = ui.settings.displayMode
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.language_title),
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(R.string.language_hint),
            color = ImColors.TextDim,
            fontFamily = FontFamily.SansSerif,
            fontSize = 13.sp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ImNativeButton(
                label = stringResource(R.string.language_english),
                onClick = {
                    if (current != AppLocale.EN) {
                        AppLocale.setLanguage(context, AppLocale.EN)
                        context.findActivity()?.recreate()
                    }
                },
                selected = current == AppLocale.EN,
                primary = current == AppLocale.EN,
                height = 46.dp,
                modifier = Modifier.weight(1f),
            )
            ImNativeButton(
                label = stringResource(R.string.language_romanian),
                onClick = {
                    if (current != AppLocale.RO) {
                        AppLocale.setLanguage(context, AppLocale.RO)
                        context.findActivity()?.recreate()
                    }
                },
                selected = current == AppLocale.RO,
                primary = current == AppLocale.RO,
                height = 46.dp,
                modifier = Modifier.weight(1f),
            )
        }
        PaneCard {
            SettingLabel(stringResource(R.string.im_settings_display_mode))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val choices = listOf(
                    DisplayMode.AUTO to R.string.im_settings_display_auto,
                    DisplayMode.PHONE to R.string.im_settings_display_phone,
                    DisplayMode.TV to R.string.im_settings_display_tv,
                )
                choices.forEach { (mode, labelRes) ->
                    val selected = displayMode == mode
                    ImNativeButton(
                        label = stringResource(labelRes),
                        onClick = { viewModel.updateSettings { it.copy(displayMode = mode) } },
                        selected = selected,
                        primary = selected,
                        height = 40.dp,
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Text(
                text = stringResource(R.string.im_settings_display_desc),
                color = ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
        PaneCard {
            SettingLabel(stringResource(R.string.im_settings_accent_color))
            val rows = AppAccent.entries.chunked(2)
            for (row in rows) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (accent in row) {
                        val selected = ui.settings.accentColor == accent
                        ImNativeButton(
                            label = stringResource(accentLabelRes(accent)),
                            onClick = { viewModel.updateSettings { it.copy(accentColor = accent) } },
                            selected = selected,
                            primary = selected,
                            height = 40.dp,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            Text(
                text = stringResource(R.string.im_settings_accent_desc),
                color = ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
    }
}

private fun accentLabelRes(accent: AppAccent): Int = when (accent) {
    AppAccent.BLUE -> R.string.im_color_blue
    AppAccent.GREEN -> R.string.im_color_green
    AppAccent.PURPLE -> R.string.im_color_purple
    AppAccent.PINK -> R.string.im_color_pink
    AppAccent.ORANGE -> R.string.im_color_orange
    AppAccent.RED -> R.string.im_color_red
    AppAccent.TEAL -> R.string.im_color_teal
    AppAccent.GOLD -> R.string.im_color_gold
}

@Composable
private fun UpdatePane(
    update: UpdateState,
    onCheck: () -> Unit,
    onUpdate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val versionLabel = buildString {
        append(update.currentVersionName.ifEmpty { "?" })
        if (update.currentVersionCode > 0L) {
            append(" (").append(update.currentVersionCode).append(")")
        }
    }
    val installedText = stringResource(R.string.settings_update_installed_version, versionLabel)
    val info = update.info
    val checkingLabel = stringResource(R.string.settings_update_checking)
    val checkLabel = stringResource(R.string.settings_update_check)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "update_header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.im_settings_update),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = installedText,
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 13.sp,
                )
            }
        }
        item(key = "update_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline.copy(alpha = 0.6f), RoundedCornerShape(ImDimens.CardRadius))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (info != null) {
                    Text(
                        text = stringResource(
                            R.string.settings_update_available,
                            info.versionName,
                            info.versionCode,
                        ),
                        color = ImColors.Accent,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    info.notes?.let { notes ->
                        Text(
                            text = notes.take(400),
                            color = ImColors.TextDim,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (update.needsInstallPermission) {
                        Text(
                            text = stringResource(R.string.settings_update_install_permission_hint),
                            color = ImColors.Danger,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        )
                    }
                    if (update.downloading) {
                        Text(
                            text = stringResource(R.string.settings_update_downloading, update.progress),
                            color = ImColors.Accent,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        ImProgressBar(
                            fraction = update.progress.coerceIn(0, 100) / 100f,
                            height = 8.dp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        ImNativeButton(
                            label = stringResource(R.string.settings_update_now),
                            onClick = onUpdate,
                            enabled = !update.checking && !update.downloading,
                            primary = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                ImNativeButton(
                    label = if (update.checking) checkingLabel else checkLabel,
                    onClick = onCheck,
                    enabled = !update.checking && !update.downloading,
                    iconRes = if (update.checking) null else R.drawable.ic_download,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (update.checking) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            color = ImColors.Accent,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = checkingLabel,
                            color = ImColors.TextDim,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 12.sp,
                        )
                    }
                }
                update.message?.let { message ->
                    Text(
                        text = message,
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
                update.error?.let { message ->
                    Text(
                        text = message,
                        color = ImColors.Danger,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupsPane(
    ui: JarvisUiState,
    onToggleHidden: (ChannelKind, String) -> Unit,
    onSetHidden: (ChannelKind, List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var kindIndex by rememberSaveable { mutableIntStateOf(0) }
    val kinds = ChannelKind.entries
    val kind = kinds.getOrElse(kindIndex) { ChannelKind.LIVE }
    val base = remember(ui.source.channels, kind) {
        ChannelFilters.forTab(ui.source.channels, kind, emptySet())
    }
    val providerOrder = ui.source.providerGroups.forKind(kind)
    val allGroups = remember(base, providerOrder) {
        ChannelFilters.groupNames(base, providerOrder)
    }
    val counts = remember(base) { ChannelFilters.groupCounts(base) }
    val hiddenSet = remember(ui.source.hiddenGroups, kind) {
        ui.source.hiddenGroups.forKind(kind)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }
    val visibleCount = allGroups.count { it !in hiddenSet }
    val uncategorized = stringResource(R.string.guide_uncategorized)

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
        Text(
            text = stringResource(R.string.im_settings_groups),
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.im_settings_groups_hint),
            color = ImColors.TextDim,
            fontFamily = FontFamily.SansSerif,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            kinds.forEachIndexed { index, item ->
                val label = when (item) {
                    ChannelKind.LIVE -> stringResource(R.string.im_settings_groups_live)
                    ChannelKind.VOD -> stringResource(R.string.im_settings_groups_vod)
                    ChannelKind.SERIES -> stringResource(R.string.im_settings_groups_series)
                }
                ImNativeButton(
                    label = label,
                    onClick = { kindIndex = index },
                    selected = kindIndex == index,
                    height = 38.dp,
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(
                    R.string.im_settings_groups_visible_count,
                    visibleCount,
                    allGroups.size,
                ),
                color = ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            ImNativeButton(
                label = stringResource(R.string.im_groups_show_all),
                onClick = { onSetHidden(kind, emptyList()) },
                height = 36.dp,
                contentPadding = PaddingValues(horizontal = 12.dp),
            )
            ImNativeButton(
                label = stringResource(R.string.im_groups_hide_all),
                onClick = { onSetHidden(kind, allGroups) },
                height = 36.dp,
                contentPadding = PaddingValues(horizontal = 12.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        if (allGroups.isEmpty()) {
            Text(
                text = stringResource(R.string.im_settings_groups_empty),
                color = ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 16.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(allGroups, key = { it }) { group ->
                    val hidden = group in hiddenSet
                    val label = if (group == ChannelFilters.UNCATEGORIZED) uncategorized else group
                    GroupVisibilityRow(
                        label = label,
                        count = counts[group] ?: 0,
                        hidden = hidden,
                        onClick = { onToggleHidden(kind, group) },
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupVisibilityRow(
    label: String,
    count: Int,
    hidden: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                when {
                    focused -> ImColors.Accent
                    hidden -> ImColors.Card.copy(alpha = 0.55f)
                    else -> ImColors.Card
                }
            )
            .then(
                if (focused) Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(18.dp))
                else Modifier
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = if (hidden) ImColors.TextDim else ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 15.sp,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = count.toString(),
            color = if (focused) ImColors.Text else ImColors.TextDim,
            fontFamily = FontFamily.SansSerif,
            fontSize = 12.sp,
        )
        Spacer(Modifier.width(10.dp))
        ImChip(
            text = stringResource(
                if (hidden) R.string.im_groups_hidden else R.string.im_groups_visible
            ),
            color = if (hidden) ImColors.TextDim else ImColors.Text,
            background = if (hidden) ImColors.Outline.copy(alpha = 0.5f) else ImColors.Success.copy(alpha = 0.35f),
        )
    }
}

@Composable
private fun AboutPane(
    update: UpdateState,
    modifier: Modifier = Modifier,
) {
    val version = update.currentVersionName.ifEmpty { "?" }
    Column(
        modifier = modifier.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ImColors.Accent),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "J",
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = stringResource(R.string.im_app_name),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.im_about_version, version),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
            }
        }
        Text(
            text = stringResource(R.string.im_about_description),
            color = ImColors.TextDim,
            fontFamily = FontFamily.SansSerif,
            fontSize = 14.sp,
            lineHeight = 21.sp,
        )
    }
}
