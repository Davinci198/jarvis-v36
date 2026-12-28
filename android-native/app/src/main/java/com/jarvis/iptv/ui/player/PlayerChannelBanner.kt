package com.jarvis.iptv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.R
import com.jarvis.iptv.data.epg.EpgProgram
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.settings.ProgramIndicator
import com.jarvis.iptv.ui.im.ImColors
import com.jarvis.iptv.ui.im.ImFormat
import com.jarvis.iptv.ui.im.ImProgressBar

internal object PlayerChannelBannerPolicy {
    fun showsProgram(indicator: ProgramIndicator, infoRequested: Boolean): Boolean =
        indicator.showsBanner || infoRequested

    fun showsProgress(indicator: ProgramIndicator, infoRequested: Boolean): Boolean =
        (indicator.isFull && indicator.showsBanner) || infoRequested
}

@Composable
internal fun PlayerChannelBanner(
    channel: Channel,
    program: EpgProgram?,
    indicator: ProgramIndicator,
    infoRequested: Boolean,
    uncategorizedLabel: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(ImColors.Dialog)
            .border(1.dp, ImColors.Outline, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            text = channel.name,
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${(channel.group?.takeIf { it.isNotBlank() } ?: uncategorizedLabel).uppercase()} · ${channel.kind.name.uppercase()}",
            color = ImColors.TextDim,
            fontFamily = FontFamily.SansSerif,
            fontSize = 11.sp,
            letterSpacing = 1.2.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (
            PlayerChannelBannerPolicy.showsProgram(indicator, infoRequested) &&
            channel.kind == ChannelKind.LIVE &&
            program != null
        ) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = program.title,
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (
                PlayerChannelBannerPolicy.showsProgress(indicator, infoRequested) &&
                program.endMs > program.startMs
            ) {
                val currentMs = System.currentTimeMillis()
                val progress = ((currentMs - program.startMs).toFloat() /
                    (program.endMs - program.startMs).toFloat()).coerceIn(0f, 1f)
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${ImFormat.clockTime24(program.startMs)} – ${ImFormat.clockTime24(program.endMs)}",
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 10.sp,
                        letterSpacing = 0.8.sp,
                    )
                    ImProgressBar(
                        fraction = progress,
                        modifier = Modifier.width(84.dp),
                        height = 4.dp,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = when {
                channel.kind == ChannelKind.SERIES && channel.episodeNumber != null ->
                    stringResource(R.string.player_hint_episodes)
                channel.kind == ChannelKind.LIVE ->
                    stringResource(R.string.player_hint_live)
                else -> stringResource(R.string.player_hint_default)
            },
            color = ImColors.TextMuted,
            fontFamily = FontFamily.SansSerif,
            fontSize = 10.sp,
            letterSpacing = 0.6.sp,
        )
    }
}
