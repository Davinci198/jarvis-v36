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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jarvis.iptv.R
import com.jarvis.iptv.data.settings.RemoteAction
import com.jarvis.iptv.data.settings.RemoteControl
import com.jarvis.iptv.data.settings.RemoteKey
import com.jarvis.iptv.ui.JarvisUiState
import com.jarvis.iptv.ui.JarvisViewModel

private val REMOTE_ACTION_CHOICES = listOf(
    RemoteAction.OK_CONTEXT,
    RemoteAction.SHOW_HUD,
    RemoteAction.CHANNEL_UP,
    RemoteAction.CHANNEL_DOWN,
    RemoteAction.PREVIOUS_CHANNEL,
    RemoteAction.CHANNEL_LIST,
    RemoteAction.CHANNEL_MENU,
    RemoteAction.RECENT_OR_EPISODES,
    RemoteAction.FAVORITE,
    RemoteAction.PROGRAM_INFO,
    RemoteAction.SEEK_BACK,
    RemoteAction.SEEK_FORWARD,
    RemoteAction.PLAY_PAUSE,
    RemoteAction.SUBTITLES,
    RemoteAction.AUDIO_TRACKS,
    RemoteAction.ASPECT_RATIO,
    RemoteAction.RELOAD_STREAM,
    RemoteAction.PICTURE_IN_PICTURE,
    RemoteAction.BACK_CONTEXT,
    RemoteAction.CLOSE_PLAYER,
    RemoteAction.NONE,
)

@Composable
internal fun ImRemoteSettingsPane(
    ui: JarvisUiState,
    viewModel: JarvisViewModel,
    modifier: Modifier = Modifier,
) {
    val settings = ui.settings
    var editingKey by remember { mutableStateOf<RemoteKey?>(null) }
    var showPhoneRemote by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
        item(key = "remote_header") {
            PaneHeader(
                title = stringResource(R.string.im_settings_remote),
                subtitle = stringResource(R.string.im_remote_hint),
            )
        }
        item(key = "remote_phone") {
            PaneCard {
                Text(
                    text = stringResource(R.string.im_phone_remote_title),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.im_phone_remote_hint),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                if (ui.phoneRemote != null) {
                    Text(
                        text = stringResource(R.string.im_phone_remote_active),
                        color = ImColors.Accent,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                ImNativeButton(
                    label = stringResource(
                        if (ui.phoneRemote != null) {
                            R.string.im_phone_remote_show
                        } else {
                            R.string.im_phone_remote_start
                        },
                    ),
                    onClick = {
                        showPhoneRemote = true
                        if (ui.phoneRemote == null && !ui.phoneRemoteStarting) {
                            viewModel.startPhoneRemote()
                        }
                    },
                    enabled = !ui.phoneRemoteStarting,
                    primary = ui.phoneRemote == null,
                    height = 42.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (ui.phoneRemote != null) {
                    ImNativeButton(
                        label = stringResource(R.string.im_phone_remote_stop),
                        onClick = { viewModel.stopPhoneRemote() },
                        height = 40.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        item(key = "remote_reset") {
            PaneCard {
                ImNativeButton(
                    label = stringResource(R.string.im_remote_reset),
                    onClick = {
                        viewModel.updateSettings { it.copy(remoteKeyMap = RemoteControl.reset()) }
                    },
                    enabled = settings.remoteKeyMap.isNotEmpty(),
                    height = 40.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        items(RemoteKey.entries, key = { "remote_key_${it.name}" }) { key ->
            val action = RemoteControl.actionFor(settings.remoteKeyMap, key)
            ImNativeButton(
                label = "${remoteKeyLabel(key)}  ·  ${remoteActionLabel(action)}",
                onClick = { editingKey = key },
                selected = RemoteControl.isCustomized(settings.remoteKeyMap, key),
                height = 44.dp,
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        }
    }

    if (showPhoneRemote) {
        ImPhoneRemoteDialog(
            ui = ui,
            onStart = { viewModel.startPhoneRemote() },
            onStop = { viewModel.stopPhoneRemote() },
            onDismiss = { showPhoneRemote = false },
        )
    }

    editingKey?.let { key ->
        RemoteActionDialog(
            remoteKey = key,
            current = RemoteControl.actionFor(settings.remoteKeyMap, key),
            onSelect = { action ->
                viewModel.updateSettings {
                    it.copy(
                        remoteKeyMap = RemoteControl.withAssignment(
                            it.remoteKeyMap,
                            key,
                            action,
                        ),
                    )
                }
                editingKey = null
            },
            onDismiss = { editingKey = null },
        )
    }
}

@Composable
private fun RemoteActionDialog(
    remoteKey: RemoteKey,
    current: RemoteAction,
    onSelect: (RemoteAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val actions = REMOTE_ACTION_CHOICES
    var focusIndex by remember(remoteKey) {
        mutableIntStateOf(actions.indexOf(current).coerceAtLeast(0))
    }
    val listState = rememberLazyListState()
    val rootFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { rootFocus.requestFocus() }
    }
    LaunchedEffect(focusIndex) {
        listState.scrollToItem(focusIndex.coerceIn(0, actions.lastIndex))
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
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                    .padding(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.im_remote_choose_action, remoteKeyLabel(remoteKey)),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.im_remote_choose_hint),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .height(440.dp)
                        .fillMaxWidth()
                        .focusRequester(rootFocus)
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            val native = event.nativeKeyEvent
                            val action = native.action
                            when (native.keyCode) {
                                KeyEvent.KEYCODE_DPAD_UP -> {
                                    if (action == KeyEvent.ACTION_DOWN) {
                                        focusIndex = (focusIndex - 1).coerceAtLeast(0)
                                    }
                                    true
                                }

                                KeyEvent.KEYCODE_DPAD_DOWN -> {
                                    if (action == KeyEvent.ACTION_DOWN) {
                                        focusIndex = (focusIndex + 1).coerceAtMost(actions.lastIndex)
                                    }
                                    true
                                }

                                KeyEvent.KEYCODE_DPAD_CENTER,
                                KeyEvent.KEYCODE_ENTER,
                                KeyEvent.KEYCODE_NUMPAD_ENTER,
                                -> {
                                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                                        actions.getOrNull(focusIndex)?.let(onSelect)
                                    }
                                    true
                                }

                                KeyEvent.KEYCODE_BACK,
                                KeyEvent.KEYCODE_ESCAPE,
                                -> {
                                    if (action == KeyEvent.ACTION_UP) onDismiss()
                                    true
                                }

                                else -> false
                            }
                        },
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        itemsIndexed(actions, key = { _, action -> "remote_action_${action.name}" }) { index, action ->
                            RemoteActionRow(
                                label = remoteActionLabel(action),
                                focused = focusIndex == index,
                                selected = action == current,
                                onClick = { onSelect(action) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteActionRow(
    label: String,
    focused: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (focused) ImColors.Accent else ImColors.ButtonIdle)
            .then(
                if (focused) Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(18.dp))
                else Modifier,
            )
            .imTap(onClick)
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 15.sp,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Text(
                text = "✓",
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun remoteKeyLabel(key: RemoteKey): String = stringResource(
    when (key) {
        RemoteKey.OK -> R.string.im_remote_key_ok
        RemoteKey.BACK -> R.string.im_remote_key_back
        RemoteKey.UP -> R.string.im_remote_key_up
        RemoteKey.DOWN -> R.string.im_remote_key_down
        RemoteKey.LEFT -> R.string.im_remote_key_left
        RemoteKey.RIGHT -> R.string.im_remote_key_right
        RemoteKey.PLAY_PAUSE -> R.string.im_remote_key_play_pause
        RemoteKey.REWIND -> R.string.im_remote_key_rewind
        RemoteKey.FAST_FORWARD -> R.string.im_remote_key_fast_forward
        RemoteKey.INFO -> R.string.im_remote_key_info
        RemoteKey.MENU -> R.string.im_remote_key_menu
        RemoteKey.GUIDE -> R.string.im_remote_key_guide
        RemoteKey.CHANNEL_UP -> R.string.im_remote_key_channel_up
        RemoteKey.CHANNEL_DOWN -> R.string.im_remote_key_channel_down
        RemoteKey.PREVIOUS -> R.string.im_remote_key_previous
        RemoteKey.NEXT -> R.string.im_remote_key_next
        RemoteKey.RED -> R.string.im_remote_key_red
        RemoteKey.GREEN -> R.string.im_remote_key_green
        RemoteKey.YELLOW -> R.string.im_remote_key_yellow
        RemoteKey.BLUE -> R.string.im_remote_key_blue
        RemoteKey.BOOKMARK -> R.string.im_remote_key_bookmark
    },
)

@Composable
private fun remoteActionLabel(action: RemoteAction): String = stringResource(
    when (action) {
        RemoteAction.NONE -> R.string.im_remote_action_none
        RemoteAction.OK_CONTEXT -> R.string.im_remote_action_ok_context
        RemoteAction.SHOW_HUD -> R.string.im_remote_action_show_hud
        RemoteAction.CHANNEL_UP -> R.string.im_remote_action_channel_up
        RemoteAction.CHANNEL_DOWN -> R.string.im_remote_action_channel_down
        RemoteAction.PREVIOUS_CHANNEL -> R.string.im_remote_action_previous_channel
        RemoteAction.CHANNEL_LIST -> R.string.im_remote_action_channel_list
        RemoteAction.CHANNEL_MENU -> R.string.im_remote_action_channel_menu
        RemoteAction.RECENT_OR_EPISODES -> R.string.im_remote_action_recent_or_episodes
        RemoteAction.FAVORITE -> R.string.im_remote_action_favorite
        RemoteAction.SEEK_BACK -> R.string.im_remote_action_seek_back
        RemoteAction.SEEK_FORWARD -> R.string.im_remote_action_seek_forward
        RemoteAction.PLAY_PAUSE -> R.string.im_remote_action_play_pause
        RemoteAction.SUBTITLES -> R.string.im_remote_action_subtitles
        RemoteAction.AUDIO_TRACKS -> R.string.im_remote_action_audio_tracks
        RemoteAction.ASPECT_RATIO -> R.string.im_remote_action_aspect_ratio
        RemoteAction.RELOAD_STREAM -> R.string.im_remote_action_reload_stream
        RemoteAction.PICTURE_IN_PICTURE -> R.string.im_remote_action_picture_in_picture
        RemoteAction.PROGRAM_INFO -> R.string.im_remote_action_program_info
        RemoteAction.BACK_CONTEXT -> R.string.im_remote_action_back_context
        RemoteAction.CLOSE_PLAYER -> R.string.im_remote_action_close_player
    },
)
