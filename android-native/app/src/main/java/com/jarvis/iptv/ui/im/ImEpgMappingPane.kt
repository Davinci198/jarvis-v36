package com.jarvis.iptv.ui.im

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.ui.JarvisUiState
import com.jarvis.iptv.ui.JarvisViewModel

@Composable
internal fun ImEpgMappingPane(
    ui: JarvisUiState,
    viewModel: JarvisViewModel,
    modifier: Modifier = Modifier,
) {
    val source = ui.source.source
    val sourceId = source?.sourceId
    val liveChannels = remember(ui.source.channels) {
        ui.source.channels.filter { it.kind == ChannelKind.LIVE }
    }
    val manualCount = remember(liveChannels, ui.settings.epgChannelMap, sourceId) {
        liveChannels.count { ui.settings.epgOverrideFor(sourceId, it.id) != null }
    }
    var editing by remember { mutableStateOf<Channel?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "epg_mapping_header") {
            PaneHeader(
                title = stringResource(R.string.im_settings_epg_mapping),
                subtitle = stringResource(R.string.im_epg_mapping_hint),
            )
        }
        item(key = "epg_mapping_info") {
            PaneCard {
                Text(
                    text = stringResource(R.string.im_epg_mapping_info, liveChannels.size, manualCount),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 13.sp,
                )
                ImNativeButton(
                    label = stringResource(R.string.im_epg_refresh),
                    onClick = { viewModel.refreshEpg() },
                    enabled = source != null,
                    height = 42.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (liveChannels.isEmpty()) {
            item(key = "epg_mapping_empty") {
                PaneCard {
                    Text(
                        text = stringResource(R.string.im_epg_mapping_no_playlist),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 13.sp,
                    )
                }
            }
        }
        items(liveChannels, key = { "epg_channel_${it.id}" }) { channel ->
            val manual = ui.settings.epgOverrideFor(sourceId, channel.id)
            val status = when {
                manual != null -> stringResource(R.string.im_epg_mapping_manual, manual)
                !channel.tvgId.isNullOrBlank() -> stringResource(R.string.im_epg_mapping_auto_id, channel.tvgId)
                else -> stringResource(R.string.im_epg_mapping_by_name)
            }
            ImNativeButton(
                label = "${channel.name}  ·  $status",
                onClick = { editing = channel },
                selected = manual != null,
                height = 44.dp,
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    editing?.let { channel ->
        ImEpgMapDialog(
            channel = channel,
            initialValue = ui.settings.epgOverrideFor(sourceId, channel.id).orEmpty(),
            onSave = { value ->
                viewModel.setEpgOverride(channel.id, value)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun ImEpgMapDialog(
    channel: Channel,
    initialValue: String,
    onSave: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    val fieldFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { fieldFocus.requestFocus() }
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
                .imTap(onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                    .imTap { }
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.im_epg_mapping_dialog_title),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = channel.name,
                    color = ImColors.Accent,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                )
                ImTextField(
                    value = value,
                    onValueChange = { if (it.length <= 120) value = it },
                    placeholder = stringResource(R.string.im_epg_mapping_dialog_placeholder),
                    modifier = Modifier.focusRequester(fieldFocus),
                )
                Text(
                    text = stringResource(R.string.im_epg_mapping_dialog_hint),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ImNativeButton(
                        label = stringResource(R.string.im_epg_mapping_save),
                        onClick = { onSave(value.trim().takeIf { it.isNotEmpty() }) },
                        primary = true,
                        height = 42.dp,
                        modifier = Modifier.weight(1f),
                    )
                    ImNativeButton(
                        label = stringResource(R.string.im_epg_mapping_cancel),
                        onClick = onDismiss,
                        height = 42.dp,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}
