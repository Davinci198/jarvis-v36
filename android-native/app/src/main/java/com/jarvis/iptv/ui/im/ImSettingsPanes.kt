package com.jarvis.iptv.ui.im

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jarvis.iptv.R
import com.jarvis.iptv.data.diagnostics.AndroidCodecDiagnostics
import com.jarvis.iptv.data.diagnostics.AndroidNetworkDiagnostics
import com.jarvis.iptv.data.diagnostics.CodecRow
import com.jarvis.iptv.data.diagnostics.NetworkDiagnostics
import com.jarvis.iptv.data.diagnostics.NetworkProbeReason
import com.jarvis.iptv.data.diagnostics.NetworkProbeResult
import com.jarvis.iptv.data.epg.EpgStatus
import com.jarvis.iptv.data.settings.AppSettings
import com.jarvis.iptv.data.settings.ChannelTransition
import com.jarvis.iptv.data.settings.EpgShift
import com.jarvis.iptv.data.settings.ExitValidationMode
import com.jarvis.iptv.data.settings.ParentalControl
import com.jarvis.iptv.data.settings.PlayerClockPosition
import com.jarvis.iptv.data.settings.PlayerClockTransparency
import com.jarvis.iptv.data.settings.PlayerClockVisibility
import com.jarvis.iptv.data.settings.PlayerHudDuration
import com.jarvis.iptv.data.settings.PlayerLoadingIndicator
import com.jarvis.iptv.data.settings.PlayerOsdStartMenu
import com.jarvis.iptv.data.settings.PlayerSeekSteps
import com.jarvis.iptv.data.settings.ProgramIndicator
import com.jarvis.iptv.data.settings.RecentChannels
import com.jarvis.iptv.data.settings.SubtitleColor
import com.jarvis.iptv.data.settings.SubtitlePosition
import com.jarvis.iptv.data.settings.UserAgentPreset
import com.jarvis.iptv.data.settings.VideoAspect
import com.jarvis.iptv.ui.JarvisUiState
import com.jarvis.iptv.ui.JarvisViewModel
import com.jarvis.iptv.ui.sources.readBytesUri
import com.jarvis.iptv.ui.sources.writeBytesUri
import com.jarvis.iptv.util.JarvisLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun PaneCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ImDimens.CardRadius))
            .background(ImColors.Menu)
            .border(
                if (highlighted) 2.dp else 1.dp,
                if (highlighted) ImColors.Accent else ImColors.Outline.copy(alpha = 0.6f),
                RoundedCornerShape(ImDimens.CardRadius),
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        content()
    }
}

@Composable
private fun DiagnosticsCard(
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    PaneCard(
        modifier = modifier
            .onFocusChanged { state ->
                focused = state.isFocused
                if (state.isFocused) onFocused()
            }
            .focusable(),
        highlighted = focused,
        content = content,
    )
}

@Composable
internal fun PaneHeader(title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                color = ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
        }
    }
}

@Composable
internal fun SettingLabel(text: String) {
    Text(
        text = text,
        color = ImColors.Text,
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
private fun ToggleButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ImNativeButton(
        label = stringResource(if (enabled) R.string.im_player_on else R.string.im_player_off),
        onClick = onClick,
        primary = enabled,
        selected = enabled,
        height = 40.dp,
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = modifier,
    )
}

@Composable
internal fun ImPlaybackSettingsPane(
    ui: JarvisUiState,
    viewModel: JarvisViewModel,
    modifier: Modifier = Modifier,
) {
    val settings = ui.settings
    val reminders = settings.remindersFor(ui.source.currentListId)
    var confirmClearSubtitles by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { viewModel.refreshSavedSubtitlesCount() }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "player_header") {
            PaneHeader(
                title = stringResource(R.string.im_settings_player),
                subtitle = stringResource(R.string.im_player_reminders),
            )
        }
        item(key = "player_buffer") {
            PaneCard {
                SettingLabel(stringResource(R.string.im_player_buffer))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AppSettings.BUFFER_CHOICES_MS.forEach { value ->
                        ImNativeButton(
                            label = "${value / 1000} s",
                            onClick = { viewModel.updateSettings { it.copy(bufferMs = value) } },
                            selected = settings.bufferMs == value,
                            primary = settings.bufferMs == value,
                            height = 40.dp,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        item(key = "player_seek_steps") {
            PaneCard {
                SettingLabel(stringResource(R.string.im_player_seek_back))
                SeekStepOptions(
                    selectedMs = settings.seekBackStepMs,
                    onSelect = { step -> viewModel.updateSettings { it.copy(seekBackStepMs = step) } },
                )
                SettingLabel(stringResource(R.string.im_player_seek_forward))
                SeekStepOptions(
                    selectedMs = settings.seekForwardStepMs,
                    onSelect = { step -> viewModel.updateSettings { it.copy(seekForwardStepMs = step) } },
                )
            }
        }
        item(key = "player_clock") {
            PaneCard {
                SettingLabel(stringResource(R.string.im_player_clock))
                ClockCaption(stringResource(R.string.im_player_clock_visibility))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlayerClockVisibility.entries.forEach { option ->
                        val selected = settings.clockVisibility == option
                        ImNativeButton(
                            label = clockVisibilityLabel(option),
                            onClick = { viewModel.updateSettings { it.copy(clockVisibility = option) } },
                            selected = selected,
                            primary = selected,
                            height = 40.dp,
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                ClockCaption(stringResource(R.string.im_player_clock_position))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        PlayerClockPosition.DEFAULT,
                        PlayerClockPosition.TOP_LEFT,
                        PlayerClockPosition.TOP_RIGHT,
                    ).forEach { option ->
                        ClockPositionButton(
                            option = option,
                            selected = settings.clockPosition == option,
                            onSelect = { viewModel.updateSettings { it.copy(clockPosition = option) } },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        PlayerClockPosition.BOTTOM_LEFT,
                        PlayerClockPosition.BOTTOM_RIGHT,
                    ).forEach { option ->
                        ClockPositionButton(
                            option = option,
                            selected = settings.clockPosition == option,
                            onSelect = { viewModel.updateSettings { it.copy(clockPosition = option) } },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                ClockCaption(stringResource(R.string.im_player_clock_transparency))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlayerClockTransparency.entries.forEach { option ->
                        val selected = settings.clockTransparency == option
                        ImNativeButton(
                            label = clockTransparencyLabel(option),
                            onClick = { viewModel.updateSettings { it.copy(clockTransparency = option) } },
                            selected = selected,
                            primary = selected,
                            height = 40.dp,
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        item(key = "player_osd") {
            PaneCard {
                SettingLabel(stringResource(R.string.im_player_osd))
                ClockCaption(stringResource(R.string.im_player_osd_start))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlayerOsdStartMenu.entries.forEach { option ->
                        val selected = settings.osdStartMenu == option
                        ImNativeButton(
                            label = osdStartMenuLabel(option),
                            onClick = { viewModel.updateSettings { it.copy(osdStartMenu = option) } },
                            selected = selected,
                            primary = selected,
                            height = 40.dp,
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                ClockCaption(stringResource(R.string.im_player_hud_duration))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlayerHudDuration.entries.forEach { option ->
                        val selected = settings.hudDuration == option
                        ImNativeButton(
                            label = stringResource(R.string.im_player_hud_seconds, option.seconds),
                            onClick = { viewModel.updateSettings { it.copy(hudDuration = option) } },
                            selected = selected,
                            primary = selected,
                            height = 40.dp,
                            contentPadding = PaddingValues(horizontal = 2.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                ClockCaption(stringResource(R.string.im_player_osd_visible_menus))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OsdVisibilityButton(
                        label = stringResource(R.string.im_player_osd_channels),
                        visible = settings.osdShowChannels,
                        onToggle = { viewModel.updateSettings { it.copy(osdShowChannels = !it.osdShowChannels) } },
                        modifier = Modifier.weight(1f),
                    )
                    OsdVisibilityButton(
                        label = stringResource(R.string.im_player_osd_recent),
                        visible = settings.osdShowRecent,
                        onToggle = { viewModel.updateSettings { it.copy(osdShowRecent = !it.osdShowRecent) } },
                        modifier = Modifier.weight(1f),
                    )
                    OsdVisibilityButton(
                        label = stringResource(R.string.im_player_osd_groups),
                        visible = settings.osdShowGroups,
                        onToggle = { viewModel.updateSettings { it.copy(osdShowGroups = !it.osdShowGroups) } },
                        modifier = Modifier.weight(1f),
                    )
                }
                ClockCaption(stringResource(R.string.im_player_channel_transition))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChannelTransition.entries.forEach { option ->
                        val selected = settings.channelTransition == option
                        ImNativeButton(
                            label = stringResource(
                                when (option) {
                                    ChannelTransition.BLACK_SCREEN -> R.string.im_player_transition_black
                                    ChannelTransition.KEEP_PICTURE -> R.string.im_player_transition_keep
                                }
                            ),
                            onClick = { viewModel.updateSettings { it.copy(channelTransition = option) } },
                            selected = selected,
                            primary = selected,
                            height = 40.dp,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                ClockCaption(stringResource(R.string.im_player_loading_symbol))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlayerLoadingIndicator.entries.forEach { option ->
                        val selected = settings.loadingIndicator == option
                        ImNativeButton(
                            label = loadingIndicatorLabel(option),
                            onClick = { viewModel.updateSettings { it.copy(loadingIndicator = option) } },
                            selected = selected,
                            primary = selected,
                            height = 40.dp,
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                ClockCaption(stringResource(R.string.im_player_program_indicator))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProgramIndicator.entries.forEach { option ->
                        val selected = settings.programIndicator == option
                        ImNativeButton(
                            label = programIndicatorLabel(option),
                            onClick = { viewModel.updateSettings { it.copy(programIndicator = option) } },
                            selected = selected,
                            primary = selected,
                            height = 40.dp,
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        item(key = "player_recent_channels") {
            PaneCard {
                SettingLabel(stringResource(R.string.im_player_recent_channels))
                Text(
                    text = stringResource(R.string.im_player_recent_channels_desc),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RecentChannels.LIMIT_CHOICES.forEach { value ->
                        val selected = RecentChannels.normalize(settings.recentChannelsLimit) == value
                        ImNativeButton(
                            label = value.toString(),
                            onClick = { viewModel.updateSettings { it.copy(recentChannelsLimit = value) } },
                            selected = selected,
                            primary = selected,
                            height = 40.dp,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        item(key = "player_aspect") {
            PaneCard {
                SettingLabel(stringResource(R.string.im_player_aspect_default))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VideoAspect.entries.forEach { aspect ->
                        ImNativeButton(
                            label = aspect.label,
                            onClick = { viewModel.updateSettings { it.copy(aspectMode = aspect.key) } },
                            selected = settings.videoAspect == aspect,
                            primary = settings.videoAspect == aspect,
                            height = 40.dp,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        item(key = "player_user_agent") {
            PaneCard {
                SettingLabel(stringResource(R.string.im_settings_user_agent))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val choices = listOf(
                        UserAgentPreset.DEFAULT to R.string.im_settings_user_agent_default,
                        UserAgentPreset.VLC to R.string.im_settings_user_agent_vlc,
                        UserAgentPreset.CHROME_ANDROID to R.string.im_settings_user_agent_chrome,
                        UserAgentPreset.IPTV_SMARTERS to R.string.im_settings_user_agent_smarters,
                    )
                    choices.forEach { (preset, labelRes) ->
                        val selected = settings.userAgent == preset
                        ImNativeButton(
                            label = stringResource(labelRes),
                            onClick = { viewModel.updateSettings { it.copy(userAgent = preset) } },
                            selected = selected,
                            primary = selected,
                            height = 40.dp,
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.im_settings_user_agent_desc),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
            }
        }
        item(key = "player_subtitle_size") {
            PaneCard {
                SettingLabel(stringResource(R.string.im_player_subtitle_size))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val choices = listOf(
                        0 to R.string.im_player_subtitle_size_auto,
                        85 to R.string.im_player_subtitle_size_small,
                        100 to R.string.im_player_subtitle_size_normal,
                        115 to R.string.im_player_subtitle_size_large,
                        130 to R.string.im_player_subtitle_size_xlarge,
                    )
                    choices.forEach { (percent, labelRes) ->
                        val selected = settings.subtitleScalePercent == percent
                        ImNativeButton(
                            label = stringResource(labelRes),
                            onClick = { viewModel.updateSettings { it.copy(subtitleScalePercent = percent) } },
                            selected = selected,
                            primary = selected,
                            height = 40.dp,
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        item(key = "player_subtitle_style") {
            PaneCard {
                SettingLabel(stringResource(R.string.im_player_subtitle_color))
                val colorChoices = listOf(
                    SubtitleColor.WHITE to R.string.im_player_subtitle_color_white,
                    SubtitleColor.YELLOW to R.string.im_player_subtitle_color_yellow,
                    SubtitleColor.CYAN to R.string.im_player_subtitle_color_cyan,
                    SubtitleColor.GREEN to R.string.im_player_subtitle_color_green,
                    SubtitleColor.ORANGE to R.string.im_player_subtitle_color_orange,
                )
                colorChoices.chunked(3).forEach { rowChoices ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowChoices.forEach { (color, labelRes) ->
                            val selected = settings.subtitleColor == color
                            ImNativeButton(
                                label = stringResource(labelRes),
                                onClick = {
                                    viewModel.updateSettings {
                                        it.copy(subtitleTextColor = color.key)
                                    }
                                },
                                selected = selected,
                                primary = selected,
                                height = 40.dp,
                                contentPadding = PaddingValues(horizontal = 6.dp),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(3 - rowChoices.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SettingLabel(text = stringResource(R.string.im_player_subtitle_outline))
                    Spacer(Modifier.weight(1f))
                    ToggleButton(
                        enabled = settings.subtitleOutline,
                        onClick = {
                            viewModel.updateSettings {
                                it.copy(subtitleOutline = !it.subtitleOutline)
                            }
                        },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SettingLabel(text = stringResource(R.string.im_player_subtitle_background))
                    Spacer(Modifier.weight(1f))
                    ToggleButton(
                        enabled = settings.subtitleBackground,
                        onClick = {
                            viewModel.updateSettings {
                                it.copy(subtitleBackground = !it.subtitleBackground)
                            }
                        },
                    )
                }
                SettingLabel(stringResource(R.string.im_player_subtitle_position))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val positionChoices = listOf(
                        SubtitlePosition.LOW to R.string.im_player_subtitle_position_low,
                        SubtitlePosition.NORMAL to R.string.im_player_subtitle_position_normal,
                        SubtitlePosition.HIGH to R.string.im_player_subtitle_position_high,
                    )
                    positionChoices.forEach { (position, labelRes) ->
                        val selected = settings.subtitlePosition == position
                        ImNativeButton(
                            label = stringResource(labelRes),
                            onClick = {
                                viewModel.updateSettings {
                                    it.copy(subtitleVerticalPosition = position.key)
                                }
                            },
                            selected = selected,
                            primary = selected,
                            height = 40.dp,
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        item(key = "player_toggles") {
            PaneCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SettingLabel(
                        text = stringResource(R.string.im_player_autoplay_next),
                    )
                    Spacer(Modifier.weight(1f))
                    ToggleButton(
                        enabled = settings.autoplayNext,
                        onClick = { viewModel.updateSettings { it.copy(autoplayNext = !it.autoplayNext) } },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SettingLabel(text = stringResource(R.string.im_player_autoreconnect))
                    Spacer(Modifier.weight(1f))
                    ToggleButton(
                        enabled = settings.autoReconnect,
                        onClick = { viewModel.updateSettings { it.copy(autoReconnect = !it.autoReconnect) } },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SettingLabel(text = stringResource(R.string.im_player_back_hides))
                    Spacer(Modifier.weight(1f))
                    ToggleButton(
                        enabled = settings.backHidesControlsFirst,
                        onClick = {
                            viewModel.updateSettings {
                                it.copy(backHidesControlsFirst = !it.backHidesControlsFirst)
                            }
                        },
                    )
                }
            }
        }
        item(key = "player_exit_validation") {
            PaneCard {
                SettingLabel(stringResource(R.string.im_player_exit_validation))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val firstRow = listOf(
                        ExitValidationMode.DISABLED to R.string.im_player_exit_disabled,
                        ExitValidationMode.CONFIRM to R.string.im_player_exit_confirm,
                    )
                    firstRow.forEach { (mode, labelRes) ->
                        val selected = settings.exitValidation == mode
                        ImNativeButton(
                            label = stringResource(labelRes),
                            onClick = { viewModel.updateSettings { it.copy(exitValidation = mode) } },
                            selected = selected,
                            primary = selected,
                            height = 40.dp,
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                val doubleBackSelected = settings.exitValidation == ExitValidationMode.DOUBLE_BACK
                ImNativeButton(
                    label = stringResource(R.string.im_player_exit_double_back),
                    onClick = {
                        viewModel.updateSettings {
                            it.copy(exitValidation = ExitValidationMode.DOUBLE_BACK)
                        }
                    },
                    selected = doubleBackSelected,
                    primary = doubleBackSelected,
                    height = 40.dp,
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.im_player_exit_validation_desc),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
            }
        }
        item(key = "player_autostart") {
            PaneCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SettingLabel(text = stringResource(R.string.im_player_autostart))
                    Spacer(Modifier.weight(1f))
                    ToggleButton(
                        enabled = settings.autoStartOnBoot,
                        onClick = {
                            viewModel.updateSettings {
                                it.copy(autoStartOnBoot = !it.autoStartOnBoot)
                            }
                        },
                    )
                }
                Text(
                    text = stringResource(R.string.im_player_autostart_desc),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
            }
        }
        item(key = "player_saved_subtitles") {
            PaneCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SettingLabel(
                            stringResource(
                                R.string.im_player_saved_subtitles,
                                ui.savedSubtitlesCount,
                            )
                        )
                        Text(
                            text = stringResource(R.string.im_player_saved_subtitles_desc),
                            color = ImColors.TextDim,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 12.sp,
                        )
                    }
                    ImNativeButton(
                        label = stringResource(R.string.im_delete),
                        onClick = { confirmClearSubtitles = true },
                        enabled = ui.savedSubtitlesCount > 0,
                        height = 40.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp),
                    )
                }
            }
        }
        item(key = "player_subtitles") {
            PaneCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SettingLabel(text = stringResource(R.string.im_player_subtitles_title))
                    Spacer(Modifier.weight(1f))
                    ToggleButton(
                        enabled = settings.subtitlesEnabled,
                        onClick = {
                            viewModel.updateSettings {
                                it.copy(subtitlesEnabled = !it.subtitlesEnabled)
                            }
                        },
                    )
                }
                Text(
                    text = stringResource(R.string.im_player_subtitles_desc),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SettingLabel(text = stringResource(R.string.im_player_prefer_dolby))
                    Spacer(Modifier.weight(1f))
                    ToggleButton(
                        enabled = settings.preferDolbyAudio,
                        onClick = {
                            viewModel.updateSettings {
                                it.copy(preferDolbyAudio = !it.preferDolbyAudio)
                            }
                        },
                    )
                }
                Text(
                    text = stringResource(R.string.im_player_prefer_dolby_desc),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
            }
        }
        item(key = "player_reminders") {
            PaneCard {
                SettingLabel(stringResource(R.string.im_player_reminders))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SettingLabel(text = stringResource(R.string.im_player_reminder_auto_switch))
                    Spacer(Modifier.weight(1f))
                    ToggleButton(
                        enabled = settings.autoSwitchOnReminder,
                        onClick = {
                            viewModel.updateSettings {
                                it.copy(autoSwitchOnReminder = !it.autoSwitchOnReminder)
                            }
                        },
                    )
                }
                Text(
                    text = stringResource(R.string.im_player_reminder_auto_switch_desc),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
                if (reminders.isEmpty()) {
                    Text(
                        text = stringResource(R.string.im_player_no_reminders),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                    )
                } else {
                    reminders.forEach { reminder ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = reminder.programTitle,
                                    color = ImColors.Text,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${ImFormat.dateTime(reminder.startMs)} · ${reminder.channelName}",
                                    color = ImColors.TextDim,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            ImNativeButton(
                                label = stringResource(R.string.im_player_remove),
                                onClick = {
                                    viewModel.updateSettings { current ->
                                        current.copy(
                                            reminders = current.reminders.filterNot { it.id == reminder.id },
                                        )
                                    }
                                },
                                height = 36.dp,
                                contentPadding = PaddingValues(horizontal = 12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
    if (confirmClearSubtitles) {
        PhoneRemoteDialog(
            onDismissRequest = { confirmClearSubtitles = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ImColors.Scrim)
                    .imTap { confirmClearSubtitles = false },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth(0.88f)
                        .clip(RoundedCornerShape(ImDimens.CardRadius))
                        .background(ImColors.Menu)
                        .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.im_player_saved_subtitles_confirm,
                            ui.savedSubtitlesCount,
                        ),
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ImNativeButton(
                            label = stringResource(R.string.im_delete),
                            onClick = {
                                confirmClearSubtitles = false
                                viewModel.clearSavedSubtitles()
                            },
                            primary = true,
                            modifier = Modifier.weight(1f),
                        )
                        ImNativeButton(
                            label = stringResource(R.string.im_playlists_cancel),
                            onClick = { confirmClearSubtitles = false },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ClockCaption(text: String) {
    Text(
        text = text,
        color = ImColors.TextDim,
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
    )
}

@Composable
private fun SeekStepOptions(
    selectedMs: Int,
    onSelect: (Int) -> Unit,
) {
    val normalized = PlayerSeekSteps.normalize(selectedMs)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PlayerSeekSteps.CHOICES_MS.forEach { step ->
            val selected = normalized == step
            ImNativeButton(
                label = if (step >= 60_000) {
                    stringResource(R.string.im_player_seek_minute)
                } else {
                    "${step / 1_000} s"
                },
                onClick = { onSelect(step) },
                selected = selected,
                primary = selected,
                height = 40.dp,
                contentPadding = PaddingValues(horizontal = 4.dp),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ClockPositionButton(
    option: PlayerClockPosition,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ImNativeButton(
        label = stringResource(
            when (option) {
                PlayerClockPosition.DEFAULT -> R.string.im_player_clock_position_default
                PlayerClockPosition.TOP_LEFT -> R.string.im_player_clock_position_top_left
                PlayerClockPosition.TOP_RIGHT -> R.string.im_player_clock_position_top_right
                PlayerClockPosition.BOTTOM_LEFT -> R.string.im_player_clock_position_bottom_left
                PlayerClockPosition.BOTTOM_RIGHT -> R.string.im_player_clock_position_bottom_right
            }
        ),
        onClick = onSelect,
        selected = selected,
        primary = selected,
        height = 40.dp,
        contentPadding = PaddingValues(horizontal = 4.dp),
        modifier = modifier,
    )
}

@Composable
private fun clockVisibilityLabel(option: PlayerClockVisibility): String = stringResource(
    when (option) {
        PlayerClockVisibility.DISABLED -> R.string.im_player_clock_disabled
        PlayerClockVisibility.ON_ACTIVITY -> R.string.im_player_clock_on_activity
        PlayerClockVisibility.ALWAYS -> R.string.im_player_clock_always
    }
)

@Composable
private fun clockTransparencyLabel(option: PlayerClockTransparency): String = stringResource(
    when (option) {
        PlayerClockTransparency.OFF -> R.string.im_player_clock_transparency_off
        PlayerClockTransparency.LOW -> R.string.im_player_clock_transparency_low
        PlayerClockTransparency.MEDIUM -> R.string.im_player_clock_transparency_medium
        PlayerClockTransparency.HIGH -> R.string.im_player_clock_transparency_high
    }
)

@Composable
private fun loadingIndicatorLabel(option: PlayerLoadingIndicator): String = stringResource(
    when (option) {
        PlayerLoadingIndicator.DISABLED -> R.string.im_player_loading_disabled
        PlayerLoadingIndicator.BUFFERING_ONLY -> R.string.im_player_loading_buffering
        PlayerLoadingIndicator.ALWAYS -> R.string.im_player_loading_always
    }
)

@Composable
private fun programIndicatorLabel(option: ProgramIndicator): String = stringResource(
    when (option) {
        ProgramIndicator.DEFAULT -> R.string.im_player_program_default
        ProgramIndicator.DISABLED -> R.string.im_player_program_disabled
        ProgramIndicator.FULL -> R.string.im_player_program_full
    }
)

@Composable
private fun osdStartMenuLabel(option: PlayerOsdStartMenu): String = stringResource(
    when (option) {
        PlayerOsdStartMenu.CONTROLS -> R.string.im_player_osd_start_controls
        PlayerOsdStartMenu.CHANNEL_LIST -> R.string.im_player_osd_start_channels
        PlayerOsdStartMenu.RECENT_CHANNELS -> R.string.im_player_osd_start_recent
    }
)

@Composable
private fun OsdVisibilityButton(
    label: String,
    visible: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ImNativeButton(
        label = label,
        onClick = onToggle,
        selected = visible,
        primary = visible,
        height = 40.dp,
        contentPadding = PaddingValues(horizontal = 4.dp),
        modifier = modifier,
    )
}

private enum class PinStep {
    ENABLE, VERIFY_CHANGE, NEW_CHANGE, VERIFY_DISABLE,
}

@Composable
internal fun ImParentalPane(
    ui: JarvisUiState,
    viewModel: JarvisViewModel,
    modifier: Modifier = Modifier,
) {
    val settings = ui.settings
    var step by remember { mutableStateOf<PinStep?>(null) }
    val blockedGroups = remember(ui.source.providerGroups) {
        (ui.source.providerGroups.live + ui.source.providerGroups.vod + ui.source.providerGroups.series)
            .distinct()
            .count { ParentalControl.isAdultGroup(it) }
    }
    val hasPin = !settings.parentalPinHash.isNullOrBlank()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PaneHeader(
            title = stringResource(R.string.im_settings_parental),
            subtitle = stringResource(R.string.im_parental_hint),
        )
        PaneCard {
            Text(
                text = stringResource(
                    if (settings.parentalLockEnabled && hasPin) {
                        R.string.im_parental_enabled
                    } else {
                        R.string.im_parental_disabled
                    },
                ),
                color = if (settings.parentalLockEnabled && hasPin) ImColors.Accent else ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.im_parental_blocked, blockedGroups),
                color = ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 12.sp,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!hasPin) {
                    ImNativeButton(
                        label = stringResource(R.string.im_parental_set_pin),
                        onClick = { step = PinStep.ENABLE },
                        primary = true,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    ImNativeButton(
                        label = stringResource(R.string.im_parental_change_pin),
                        onClick = { step = PinStep.VERIFY_CHANGE },
                        primary = true,
                        modifier = Modifier.weight(1f),
                    )
                    ImNativeButton(
                        label = stringResource(R.string.im_parental_disable),
                        onClick = { step = PinStep.VERIFY_DISABLE },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    when (step) {
        PinStep.ENABLE -> ImPinDialog(
            title = stringResource(R.string.im_parental_pin_title),
            hint = stringResource(R.string.im_parental_pin_new),
            onPin = { pin ->
                val hash = ParentalControl.hashPin(pin)
                viewModel.updateSettings {
                    it.copy(parentalPinHash = hash, parentalLockEnabled = true)
                }
                step = null
                true
            },
            onDismiss = { step = null },
        )

        PinStep.VERIFY_CHANGE -> ImPinDialog(
            title = stringResource(R.string.im_parental_pin_title),
            hint = stringResource(R.string.im_parental_pin_title),
            onPin = { pin ->
                if (ParentalControl.verifyPin(pin, settings.parentalPinHash)) {
                    step = PinStep.NEW_CHANGE
                    true
                } else {
                    false
                }
            },
            onDismiss = { step = null },
        )

        PinStep.NEW_CHANGE -> ImPinDialog(
            title = stringResource(R.string.im_parental_pin_title),
            hint = stringResource(R.string.im_parental_pin_new),
            onPin = { pin ->
                viewModel.updateSettings {
                    it.copy(parentalPinHash = ParentalControl.hashPin(pin), parentalLockEnabled = true)
                }
                step = null
                true
            },
            onDismiss = { step = null },
        )

        PinStep.VERIFY_DISABLE -> ImPinDialog(
            title = stringResource(R.string.im_parental_pin_title),
            hint = stringResource(R.string.im_parental_pin_title),
            onPin = { pin ->
                if (ParentalControl.verifyPin(pin, settings.parentalPinHash)) {
                    viewModel.updateSettings {
                        it.copy(parentalPinHash = null, parentalLockEnabled = false)
                    }
                    step = null
                    true
                } else {
                    false
                }
            },
            onDismiss = { step = null },
        )

        null -> Unit
    }
}

@Composable
private fun PinKeypad(
    title: String,
    hint: String,
    onPin: (String) -> Boolean,
    onDismiss: () -> Unit,
) {
    var digits by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { firstFocus.requestFocus() }
    }

    fun push(value: String) {
        if (digits.length >= ParentalControl.PIN_LENGTH) return
        wrong = false
        val next = digits + value
        digits = next
        if (next.length == ParentalControl.PIN_LENGTH) {
            val accepted = onPin(next)
            if (!accepted) {
                wrong = true
                digits = ""
            }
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
                .imTap(onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth(0.86f)
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = title,
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = hint,
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 13.sp,
                )
                Text(
                    text = "●".repeat(digits.length) + "○".repeat(ParentalControl.PIN_LENGTH - digits.length),
                    color = ImColors.Accent,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 26.sp,
                    letterSpacing = 8.sp,
                )
                if (wrong) {
                    Text(
                        text = stringResource(R.string.im_parental_pin_wrong),
                        color = ImColors.Danger,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
                rows.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEachIndexed { index, key ->
                            val modifier = if (key == "1") {
                                Modifier
                                    .weight(1f)
                                    .focusRequester(firstFocus)
                            } else {
                                Modifier.weight(1f)
                            }
                            ImNativeButton(
                                label = key,
                                onClick = { push(key) },
                                height = 50.dp,
                                contentPadding = PaddingValues(horizontal = 0.dp),
                                modifier = modifier,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ImNativeButton(
                        label = stringResource(R.string.im_pin_clear),
                        onClick = {
                            digits = ""
                            wrong = false
                        },
                        height = 50.dp,
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        modifier = Modifier.weight(1f),
                    )
                    ImNativeButton(
                        label = "0",
                        onClick = { push("0") },
                        height = 50.dp,
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        modifier = Modifier.weight(1f),
                    )
                    ImNativeButton(
                        label = stringResource(R.string.im_playlists_cancel),
                        onClick = onDismiss,
                        height = 50.dp,
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
internal fun ImPinDialog(
    title: String,
    hint: String,
    onPin: (String) -> Boolean,
    onDismiss: () -> Unit,
) {
    PinKeypad(title = title, hint = hint, onPin = onPin, onDismiss = onDismiss)
}

@Composable
internal fun ImPlaylistsBackupPane(
    ui: JarvisUiState,
    viewModel: JarvisViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = ui.settings
    var passphrase by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var statusError by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<ByteArray?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                viewModel.createBackup(passphrase)
                    .onSuccess { bytes ->
                        runCatching { writeBytesUri(context, uri, bytes) }
                            .onSuccess {
                                status = context.getString(R.string.im_playlists_backup_exported)
                                statusError = false
                                JarvisLog.i("UI backup exported bytes=${bytes.size}")
                            }
                            .onFailure { error ->
                                status = context.getString(
                                    R.string.im_playlists_backup_error,
                                    error.message ?: "IO",
                                )
                                statusError = true
                            }
                    }
                    .onFailure { error ->
                        status = context.getString(
                            R.string.im_playlists_backup_error,
                            error.message ?: "?",
                        )
                        statusError = true
                    }
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { readBytesUri(context, uri) }
                    .onSuccess { bytes -> pendingRestore = bytes }
                    .onFailure { error ->
                        status = context.getString(
                            R.string.im_playlists_backup_error,
                            error.message ?: "IO",
                        )
                        statusError = true
                    }
            }
        }
    }

    val playlistSource = ui.source.source
    val lastPlaylistRefreshMs = settings.lastPlaylistRefreshFor(ui.source.currentListId)
    val lastRefreshLabel = if (lastPlaylistRefreshMs > 0L) {
        ImFormat.dateTime(lastPlaylistRefreshMs)
    } else {
        stringResource(R.string.im_playlists_never)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "refresh_header") {
            PaneHeader(
                title = stringResource(R.string.im_playlists_refresh_title),
                subtitle = stringResource(R.string.im_playlists_last_refresh, lastRefreshLabel),
            )
        }
        item(key = "refresh_actions") {
            PaneCard {
                ImNativeButton(
                    label = stringResource(R.string.im_playlists_refresh_playlist),
                    onClick = { viewModel.refreshPlaylist() },
                    enabled = playlistSource != null && !ui.refreshingPlaylist,
                    iconRes = R.drawable.ic_refresh_im,
                    modifier = Modifier.fillMaxWidth(),
                )
                ImNativeButton(
                    label = stringResource(R.string.im_playlists_refresh_epg),
                    onClick = { viewModel.refreshEpg() },
                    enabled = !ui.refreshingEpg,
                    iconRes = R.drawable.ic_refresh_im,
                    modifier = Modifier.fillMaxWidth(),
                )
                SettingLabel(stringResource(R.string.im_playlists_epg_shift))
                Text(
                    text = stringResource(
                        R.string.im_playlists_epg_shift_desc,
                        EpgShift.label(settings.epgShiftMinutes),
                    ),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ImNativeButton(
                        label = stringResource(R.string.im_playlists_epg_shift_minus_hour),
                        onClick = {
                            viewModel.updateSettings {
                                it.copy(epgShiftMinutes = EpgShift.adjust(it.epgShiftMinutes, -60))
                            }
                        },
                        height = 38.dp,
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        modifier = Modifier.weight(1f),
                    )
                    ImNativeButton(
                        label = stringResource(R.string.im_playlists_epg_shift_minus_half),
                        onClick = {
                            viewModel.updateSettings {
                                it.copy(epgShiftMinutes = EpgShift.adjust(it.epgShiftMinutes, -30))
                            }
                        },
                        height = 38.dp,
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        modifier = Modifier.weight(1f),
                    )
                    val shiftIsZero = EpgShift.normalize(settings.epgShiftMinutes) == 0
                    ImNativeButton(
                        label = stringResource(R.string.im_playlists_epg_shift_reset),
                        onClick = { viewModel.updateSettings { it.copy(epgShiftMinutes = 0) } },
                        selected = shiftIsZero,
                        primary = shiftIsZero,
                        height = 38.dp,
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        modifier = Modifier.weight(1f),
                    )
                    ImNativeButton(
                        label = stringResource(R.string.im_playlists_epg_shift_plus_half),
                        onClick = {
                            viewModel.updateSettings {
                                it.copy(epgShiftMinutes = EpgShift.adjust(it.epgShiftMinutes, 30))
                            }
                        },
                        height = 38.dp,
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        modifier = Modifier.weight(1f),
                    )
                    ImNativeButton(
                        label = stringResource(R.string.im_playlists_epg_shift_plus_hour),
                        onClick = {
                            viewModel.updateSettings {
                                it.copy(epgShiftMinutes = EpgShift.adjust(it.epgShiftMinutes, 60))
                            }
                        },
                        height = 38.dp,
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
                SettingLabel(stringResource(R.string.im_playlists_auto_refresh))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AppSettings.AUTO_REFRESH_CHOICES_HOURS.forEach { hours ->
                        val label = if (hours == 0) {
                            stringResource(R.string.im_playlists_auto_off)
                        } else {
                            stringResource(R.string.im_playlists_hours, hours)
                        }
                        ImNativeButton(
                            label = label,
                            onClick = { viewModel.updateSettings { it.copy(autoRefreshHours = hours) } },
                            selected = settings.autoRefreshHours == hours,
                            primary = settings.autoRefreshHours == hours,
                            height = 38.dp,
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        item(key = "backup_header") {
            PaneHeader(
                title = stringResource(R.string.im_playlists_backup_title),
                subtitle = stringResource(R.string.im_playlists_backup_hint),
            )
        }
        item(key = "backup_actions") {
            PaneCard {
                ImTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it.take(64) },
                    placeholder = stringResource(R.string.im_playlists_passphrase),
                    keyboardType = KeyboardType.Password,
                    visualTransformation = PasswordVisualTransformation(),
                )
                ImNativeButton(
                    label = stringResource(R.string.im_playlists_backup_export),
                    onClick = {
                        if (passphrase.length < 4) {
                            status = context.getString(R.string.im_playlists_passphrase_short)
                            statusError = true
                        } else if (!ui.backupBusy) {
                            exportLauncher.launch("jarvis-backup.jrvb")
                        }
                    },
                    enabled = !ui.backupBusy,
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ImNativeButton(
                    label = stringResource(R.string.im_playlists_backup_import),
                    onClick = {
                        if (passphrase.length < 4) {
                            status = context.getString(R.string.im_playlists_passphrase_short)
                            statusError = true
                        } else if (!ui.backupBusy) {
                            importLauncher.launch(arrayOf("application/octet-stream", "*/*"))
                        }
                    },
                    enabled = !ui.backupBusy,
                    modifier = Modifier.fillMaxWidth(),
                )
                status?.let { message ->
                    Text(
                        text = message,
                        color = if (statusError) ImColors.Danger else ImColors.Success,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            }
        }
    }

    val restoreBytes = pendingRestore
    if (restoreBytes != null) {
        PhoneRemoteDialog(
            onDismissRequest = { pendingRestore = null },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ImColors.Scrim)
                    .imTap { pendingRestore = null },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth(0.88f)
                        .clip(RoundedCornerShape(ImDimens.CardRadius))
                        .background(ImColors.Menu)
                        .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.im_playlists_backup_confirm),
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ImNativeButton(
                            label = stringResource(R.string.im_playlists_backup_restore_action),
                            onClick = {
                                val bytes = restoreBytes
                                pendingRestore = null
                                scope.launch {
                                    viewModel.restoreBackup(bytes, passphrase)
                                        .onSuccess {
                                            status = context.getString(R.string.im_playlists_backup_restored)
                                            statusError = false
                                        }
                                        .onFailure { error ->
                                            status = context.getString(
                                                R.string.im_playlists_backup_error,
                                                error.message ?: "?",
                                            )
                                            statusError = true
                                        }
                                }
                            },
                            primary = true,
                            modifier = Modifier.weight(1f),
                        )
                        ImNativeButton(
                            label = stringResource(R.string.im_playlists_cancel),
                            onClick = { pendingRestore = null },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ImDiagnosticsPane(
    ui: JarvisUiState,
    viewModel: JarvisViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var logTick by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    var probing by remember { mutableStateOf(false) }
    var probeResult by remember { mutableStateOf<NetworkProbeResult?>(null) }
    val logLines = remember(logTick) { JarvisLog.dump().lineSequence().count { it.isNotBlank() } }
    val codecReport = remember { AndroidCodecDiagnostics.query(context) }
    var networkSummary by remember(context) {
        mutableStateOf(AndroidNetworkDiagnostics.connectionSummary(context))
    }
    LaunchedEffect(codecReport) {
        JarvisLog.i(codecReport.logLine())
    }
    val settings = ui.settings
    val epg = ui.epg
    val lastPlaybackFailure = ui.lastPlaybackError
    val lastPlaybackFailureLabel = if (lastPlaybackFailure == null) {
        stringResource(R.string.im_diag_playback_none)
    } else {
        "${lastPlaybackFailure.channelName} · ${ImFormat.dateTime(lastPlaybackFailure.timestampMs)}"
    }
    val versionLabel = buildString {
        append(ui.update.currentVersionName.ifEmpty { "?" })
        if (ui.update.currentVersionCode > 0L) append(" (").append(ui.update.currentVersionCode).append(")")
    }
    val sourceLabel = ui.source.source?.let { ImFormat.sourceLabel(it) } ?: "-"
    val epgStatusLabel = when (epg.status) {
        EpgStatus.IDLE -> "IDLE"
        EpgStatus.LOADING -> "LOADING"
        EpgStatus.READY -> "READY"
        EpgStatus.UNAVAILABLE -> "UNAVAILABLE"
        EpgStatus.ERROR -> "ERROR"
    }
    val lastPlaylistMs = settings.lastPlaylistRefreshFor(ui.source.currentListId)
    val lastPlaylist = if (lastPlaylistMs > 0L) {
        ImFormat.dateTime(lastPlaylistMs)
    } else {
        stringResource(R.string.im_playlists_never)
    }
    val lastEpgMs = settings.lastEpgRefreshFor(ui.source.source?.sourceId)
    val lastEpg = if (lastEpgMs > 0L) {
        ImFormat.dateTime(lastEpgMs)
    } else {
        stringResource(R.string.im_playlists_never)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val content = buildString {
                    appendLine("JARVIS IPTV diagnostics")
                    appendLine("version=$versionLabel")
                    appendLine("source=$sourceLabel")
                    appendLine("channels=${ui.source.channels.size}")
                    appendLine("favorites=${ui.source.favorites.size}")
                    appendLine("savedLists=${ui.source.savedLists.size}")
                    appendLine("epgStatus=$epgStatusLabel")
                    appendLine("epgChannels=${epg.channelPrograms.size}")
                    appendLine("lastPlaylistRefreshMs=$lastPlaylistMs")
                    appendLine("lastEpgRefreshMs=$lastEpgMs")
                    appendLine("reminders=${settings.remindersFor(ui.source.currentListId).size}")
                    appendLine("bufferMs=${settings.bufferMs}")
                    appendLine("aspect=${settings.aspectMode}")
                    appendLine("parental=${settings.parentalLockEnabled}")
                    appendLine("networkTransport=$networkSummary")
                    val playbackFailure = ui.lastPlaybackError
                    appendLine(
                        if (playbackFailure == null) {
                            "lastPlaybackError=none"
                        } else {
                            "lastPlaybackError=channel=${playbackFailure.channelName.replace('\n', ' ')} " +
                                "at=${playbackFailure.timestampMs} reason=${playbackFailure.reason.replace('\n', ' ')}"
                        },
                    )
                    probeResult?.let { appendLine(NetworkDiagnostics.exportLine(it)) }
                    appendLine(codecReport.logLine())
                    appendLine("---- log ----")
                    appendLine(JarvisLog.dump())
                }
                runCatching { writeBytesUri(context, uri, content.toByteArray(Charsets.UTF_8)) }
                    .onSuccess { status = context.getString(R.string.im_diag_log_exported) }
                    .onFailure { status = it.message }
            }
        }
    }

    val rows = listOf(
        stringResource(R.string.im_diag_version) to versionLabel,
        stringResource(R.string.im_diag_source) to sourceLabel,
        stringResource(R.string.im_diag_channels) to ui.source.channels.size.toString(),
        stringResource(R.string.im_diag_favorites) to ui.source.favorites.size.toString(),
        stringResource(R.string.im_diag_lists) to ui.source.savedLists.size.toString(),
        stringResource(R.string.im_diag_epg_status) to epgStatusLabel,
        stringResource(R.string.im_diag_epg_channels) to epg.channelPrograms.size.toString(),
        stringResource(R.string.im_diag_last_playlist) to lastPlaylist,
        stringResource(R.string.im_diag_last_epg) to lastEpg,
        stringResource(R.string.im_diag_reminders) to settings.remindersFor(ui.source.currentListId).size.toString(),
        stringResource(R.string.im_diag_network) to networkSummary,
        stringResource(R.string.im_diag_last_playback_error) to lastPlaybackFailureLabel,
        stringResource(R.string.im_diag_log_lines) to logLines.toString(),
    )
    val listState = rememberLazyListState()
    val rowChunks = rows.chunked(5)
    val playbackIndex = 1 + rowChunks.size
    val networkIndex = playbackIndex + 1
    val avStartIndex = networkIndex + 1
    val scrollTo: (Int) -> Unit = { index ->
        scope.launch { listState.animateScrollToItem(index) }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "diag_header") {
            PaneHeader(title = stringResource(R.string.im_diag_title))
        }
        rowChunks.forEachIndexed { chunkIndex, chunk ->
            val index = chunkIndex + 1
            item(key = "diag_rows_$chunkIndex") {
                DiagnosticsCard(onFocused = { scrollTo(index) }) {
                    chunk.forEach { (label, value) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                color = ImColors.TextDim,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = value,
                                color = ImColors.Text,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        item(key = "diag_playback") {
            DiagnosticsCard(onFocused = { scrollTo(playbackIndex) }) {
                SettingLabel(stringResource(R.string.im_diag_last_playback_error))
                if (lastPlaybackFailure == null) {
                    Text(
                        text = stringResource(R.string.im_diag_playback_none),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                    )
                } else {
                    Text(
                        text = "${lastPlaybackFailure.channelName} · ${ImFormat.dateTime(lastPlaybackFailure.timestampMs)}",
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = lastPlaybackFailure.reason,
                        color = ImColors.Danger,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            }
        }
        item(key = "diag_network") {
            PaneCard {
                SettingLabel(stringResource(R.string.im_diag_network_title))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.im_diag_network_connection),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = networkSummary,
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                ImNativeButton(
                    label = stringResource(
                        if (probing) R.string.im_diag_network_testing else R.string.im_diag_network_test,
                    ),
                    onClick = {
                        if (!probing) {
                            probing = true
                            probeResult = null
                            val target = NetworkDiagnostics.targetForSource(ui.source.source)
                            scope.launch {
                                val result = runCatching {
                                    withContext(Dispatchers.IO) {
                                        NetworkDiagnostics.probe(target.host, target.port)
                                    }
                                }.getOrElse { error ->
                                    NetworkProbeResult(
                                        target = target.label,
                                        host = target.host,
                                        port = target.port,
                                        reachable = false,
                                        reason = NetworkProbeReason.UNKNOWN,
                                        detail = error.javaClass.simpleName,
                                    )
                                }
                                probeResult = result
                                networkSummary = AndroidNetworkDiagnostics.connectionSummary(context)
                                probing = false
                                JarvisLog.i("DIAG ${NetworkDiagnostics.exportLine(result)}")
                            }
                        }
                    },
                    enabled = !probing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { if (it.isFocused) scrollTo(networkIndex) },
                )
                probeResult?.let { result ->
                    Text(
                        text = if (result.reason == NetworkProbeReason.OK) {
                            stringResource(
                                R.string.im_diag_net_result_ok,
                                result.target,
                                result.dnsMs ?: 0L,
                                result.connectMs ?: 0L,
                            )
                        } else {
                            result.target
                        },
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                    )
                    Text(
                        text = probeReasonLabel(result.reason),
                        color = if (result.reachable) ImColors.Success else ImColors.Danger,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
        item(key = "diag_av_audio") {
            DiagnosticsCard(onFocused = { scrollTo(avStartIndex) }) {
                SettingLabel(stringResource(R.string.im_diag_av_title))
                CodecReportSection(stringResource(R.string.im_diag_audio_codecs), codecReport.audio)
            }
        }
        item(key = "diag_av_video") {
            DiagnosticsCard(onFocused = { scrollTo(avStartIndex + 1) }) {
                CodecReportSection(stringResource(R.string.im_diag_video_codecs), codecReport.video)
            }
        }
        item(key = "diag_av_hdr") {
            DiagnosticsCard(onFocused = { scrollTo(avStartIndex + 2) }) {
                CodecReportSection(stringResource(R.string.im_diag_hdr_display), codecReport.hdr)
            }
        }
        item(key = "diag_actions") {
            PaneCard {
                ImNativeButton(
                    label = stringResource(R.string.im_diag_export_log),
                    onClick = { exportLauncher.launch("jarvis-log.txt") },
                    modifier = Modifier.fillMaxWidth(),
                )
                ImNativeButton(
                    label = stringResource(R.string.im_diag_clear_log),
                    onClick = {
                        JarvisLog.clearBuffer()
                        logTick += 1
                        status = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                status?.let { message ->
                    Text(
                        text = message,
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun CodecReportSection(
    title: String,
    rows: List<CodecRow>,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = title,
            color = ImColors.TextDim,
            fontFamily = FontFamily.SansSerif,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = if (row.supported) "✓" else "—",
                    color = if (row.supported) ImColors.Success else ImColors.TextMuted,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = row.label,
                    color = if (row.supported) ImColors.Text else ImColors.TextMuted,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun probeReasonLabel(reason: NetworkProbeReason): String = stringResource(
    when (reason) {
        NetworkProbeReason.OK -> R.string.im_diag_net_ok
        NetworkProbeReason.DNS_FAILURE -> R.string.im_diag_net_dns
        NetworkProbeReason.TIMEOUT -> R.string.im_diag_net_timeout
        NetworkProbeReason.UNREACHABLE -> R.string.im_diag_net_unreachable
        NetworkProbeReason.CONNECT_REFUSED -> R.string.im_diag_net_refused
        NetworkProbeReason.CONNECT_FAILED -> R.string.im_diag_net_failed
        NetworkProbeReason.UNKNOWN -> R.string.im_diag_net_unknown
    },
)
