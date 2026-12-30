package com.jarvis.iptv.ui.im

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.ui.components.TvTextFieldGate
import com.jarvis.iptv.util.AppLocale
import com.jarvis.iptv.util.AppMessages
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object ImFormat {
    private fun locale(): Locale =
        if (AppMessages.language == AppLocale.RO) Locale("ro", "RO") else Locale.ENGLISH

    fun clockTime(nowMs: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val hour12 = cal.get(Calendar.HOUR).let { if (it == 0) 12 else it }
        val minute = cal.get(Calendar.MINUTE)
        val suffix = if (cal.get(Calendar.AM_PM) == Calendar.AM) "a.m." else "p.m."
        return String.format(Locale.US, "%02d:%02d %s", hour12, minute, suffix)
    }

    fun clockTime24(nowMs: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        return String.format(
            Locale.US,
            "%02d:%02d",
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
        )
    }

    fun guideDate(nowMs: Long): String =
        SimpleDateFormat("EEE, d MMM yyyy", locale()).format(Date(nowMs))

    fun clockDateTime(nowMs: Long): String = "${clockTime(nowMs)} - ${guideDate(nowMs)}"

    fun shortDate(nowMs: Long): String =
        SimpleDateFormat("d MMM yyyy", locale()).format(Date(nowMs))

    fun dateTime(nowMs: Long): String =
        SimpleDateFormat("d MMM yyyy HH:mm", locale()).format(Date(nowMs))

    fun minutesLeft(endMs: Long, nowMs: Long): Int =
        ((endMs - nowMs).coerceAtLeast(0L) / 60_000L).toInt()

    fun kindLabelRes(kind: ChannelKind): Int = when (kind) {
        ChannelKind.LIVE -> R.string.im_detail_kind_live
        ChannelKind.VOD -> R.string.im_detail_kind_vod
        ChannelKind.SERIES -> R.string.im_detail_kind_series
    }

    fun sourceLabel(source: SourceConfig?): String? = when (source) {
        null -> null
        is SourceConfig.M3uUrl -> "M3U URL"
        is SourceConfig.M3uFile -> "M3U FILE"
        is SourceConfig.Xtream -> "XTREAM"
        is SourceConfig.Stalker -> "STALKER"
    }

    fun formatTimeMs(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L) / 1000L)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }
}

@Composable
fun rememberImNow(periodMs: Long = 30_000L): State<Long> =
    produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            delay(periodMs)
            value = System.currentTimeMillis()
        }
    }

/** Rounded side-menu / topbar button. */
@Composable
fun ImIconButton(
    iconRes: Int,
    contentDescription: String?,
    focused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = ImDimens.IconButtonSize,
    iconSize: Dp = 22.dp,
    background: Color = ImColors.Menu,
    tint: Color = ImColors.Text,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (focused) ImColors.Accent else background)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) ImColors.Text else ImColors.Outline.copy(alpha = 0.6f),
                shape = CircleShape,
            )
            .imTap(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun ImMenuButton(
    focused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = ImDimens.IconButtonSize,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (focused) ImColors.Accent else ImColors.Menu)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) ImColors.Text else ImColors.Outline.copy(alpha = 0.6f),
                shape = CircleShape,
            )
            .imTap(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Menu,
            contentDescription = null,
            tint = ImColors.Text,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
fun ImSearchButton(
    focused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = ImDimens.IconButtonSize,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (focused) ImColors.Accent else ImColors.Menu)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) ImColors.Text else ImColors.Outline.copy(alpha = 0.6f),
                shape = CircleShape,
            )
            .imTap(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            tint = ImColors.Text,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** Small rounded pill, e.g. "Group: EU ROMANIA" / "1920x1080". */
@Composable
fun ImPill(
    text: String,
    modifier: Modifier = Modifier,
    focused: Boolean = false,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    leadingIconRes: Int? = null,
    trailingIconRes: Int? = null,
    height: Dp = 30.dp,
    textSize: Int = 12,
) {
    val bg = when {
        focused -> ImColors.Accent
        selected -> ImColors.Accent.copy(alpha = 0.25f)
        else -> ImColors.Menu
    }
    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .then(
                if (focused) Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(18.dp))
                else Modifier
            )
            .then(if (onClick != null) Modifier.imTap(onClick) else Modifier)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (leadingIconRes != null) {
            Icon(
                painter = painterResource(leadingIconRes),
                contentDescription = null,
                tint = ImColors.Text,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = text,
            color = ImColors.Text,
            fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
            fontSize = textSize.sp,
            fontWeight = if (focused || selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailingIconRes != null) {
            Icon(
                painter = painterResource(trailingIconRes),
                contentDescription = null,
                tint = ImColors.Text,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
fun ImChip(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = ImColors.TextDim,
    background: Color = ImColors.Card.copy(alpha = 0.7f),
) {
    Text(
        text = text,
        color = color,
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
fun ImDivider(modifier: Modifier = Modifier, color: Color = ImColors.Outline.copy(alpha = 0.5f)) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(color),
    )
}

@Composable
fun ImProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    color: Color = ImColors.Accent,
    trackColor: Color = ImColors.Track,
    height: Dp = 5.dp,
) {
    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(trackColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(height)
                .clip(RoundedCornerShape(50))
                .background(color),
        )
    }
}

/** Channel / movie / series logo with graceful letter fallback. */
@Composable
fun ImLogo(
    logoUrl: String?,
    name: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    letterSize: Int = 20,
    background: Color = Color.Transparent,
) {
    val url = logoUrl?.trim().orEmpty()
    val fallback: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(background),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                color = ImColors.TextDim,
                fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
                fontSize = letterSize.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
    if (url.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) { fallback() }
    } else {
        SubcomposeAsyncImage(
            model = url,
            contentDescription = name,
            contentScale = contentScale,
            modifier = modifier,
            loading = { Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { fallback() } },
            error = { Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { fallback() } },
        )
    }
}

@Composable
fun ImFieldLabel(text: String, modifier: Modifier = Modifier, error: Boolean = false) {
    Text(
        text = text,
        color = if (error) ImColors.Danger else ImColors.TextDim,
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.4.sp,
        modifier = modifier.padding(bottom = 4.dp),
    )
}

/** Modern style OutlinedTextField (native Compose focus / IME). */
@Composable
fun ImTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    onFocusChanged: (Boolean) -> Unit = {},
    focusRequester: FocusRequester? = null,
) {
    TvTextFieldGate(
        modifier = modifier,
        focusRequester = focusRequester,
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
                    color = ImColors.TextMuted,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
                    fontSize = 14.sp,
                )
            },
            textStyle = TextStyle(
                color = ImColors.Text,
                fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
                fontSize = 14.sp,
            ),
            keyboardOptions = KeyboardOptions(
                capitalization = capitalization,
                keyboardType = keyboardType,
            ),
            visualTransformation = visualTransformation,
            isError = isError,
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = ImColors.Text,
                unfocusedTextColor = ImColors.Text,
                disabledTextColor = ImColors.TextMuted,
                focusedContainerColor = ImColors.Menu,
                unfocusedContainerColor = ImColors.Menu,
                disabledContainerColor = ImColors.Menu,
                errorContainerColor = ImColors.Menu,
                cursorColor = ImColors.Accent,
                errorCursorColor = ImColors.Danger,
                focusedBorderColor = ImColors.Accent,
                unfocusedBorderColor = if (gate.active) ImColors.Accent else ImColors.Outline,
                disabledBorderColor = ImColors.Outline.copy(alpha = 0.5f),
                errorBorderColor = ImColors.Danger,
            ),
        )
    }
}

/** Native-focus round icon button (D-pad reachable) used on form/settings screens. */
@Composable
fun ImNativeIconButton(
    iconRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (focused) ImColors.Accent else ImColors.Menu)
            .then(
                if (focused) Modifier.border(2.dp, ImColors.Text, CircleShape)
                else Modifier.border(1.dp, ImColors.Outline, CircleShape)
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = ImColors.Text,
            modifier = Modifier.size(size * 0.5f),
        )
    }
}

/** Native-focus capsule button (used in forms / native-focus screens). */
@Composable
fun ImNativeButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    selected: Boolean = false,
    enabled: Boolean = true,
    height: Dp = ImDimens.ButtonHeight,
    iconRes: Int? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp),
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val bg = when {
        !enabled -> ImColors.Card.copy(alpha = 0.5f)
        focused -> ImColors.Accent
        primary -> ImColors.AccentDim
        selected -> ImColors.Accent.copy(alpha = 0.35f)
        else -> ImColors.ButtonIdle
    }
    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(25.dp))
            .background(bg)
            .then(
                when {
                    focused -> Modifier.border(2.dp, ImColors.Text, RoundedCornerShape(25.dp))
                    selected -> Modifier.border(1.5.dp, ImColors.Accent, RoundedCornerShape(25.dp))
                    else -> Modifier
                }
            )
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
        if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = ImColors.Text,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            color = if (enabled) ImColors.Text else ImColors.TextMuted,
            fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Manual-focus capsule button. */
@Composable
fun ImActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focused: Boolean = false,
    primary: Boolean = false,
    enabled: Boolean = true,
    selected: Boolean = false,
    height: Dp = ImDimens.ButtonHeight,
    iconRes: Int? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp),
) {
    val bg = when {
        !enabled -> ImColors.Card.copy(alpha = 0.5f)
        focused -> ImColors.Accent
        selected -> ImColors.Accent.copy(alpha = 0.35f)
        primary -> ImColors.AccentDim
        else -> ImColors.ButtonIdle
    }
    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(25.dp))
            .background(bg)
            .then(
                if (focused) Modifier.border(2.dp, ImColors.Text, RoundedCornerShape(25.dp))
                else Modifier
            )
            .imTap { if (enabled) onClick() }
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = ImColors.Text,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            color = if (enabled) ImColors.Text else ImColors.TextMuted,
            fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Manual-focus list row with check mark (im_menu item). */
@Composable
fun ImMenuRow(
    iconRes: Int,
    title: String,
    focused: Boolean,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 54.dp,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(18.dp))
            .background(if (focused) ImColors.Accent else ImColors.Card)
            .then(
                if (focused) Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(18.dp))
                else Modifier
            )
            .imTap(onClick)
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = ImColors.Text,
            modifier = Modifier.size(25.dp),
        )
        Spacer(Modifier.width(15.dp))
        Text(
            text = title,
            color = ImColors.Text,
            fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
            fontSize = 16.sp,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = ImColors.Text,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
fun ImStatusView(
    iconRes: Int?,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionFocused: Boolean = false,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (loading) {
                CircularProgressIndicator(color = ImColors.Accent, strokeWidth = 3.dp)
                Spacer(Modifier.height(16.dp))
            } else if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = ImColors.TextDim,
                    modifier = Modifier.size(56.dp),
                )
                Spacer(Modifier.height(16.dp))
            }
            Text(
                text = title,
                color = ImColors.Text,
                fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = subtitle,
                color = ImColors.TextDim,
                fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(20.dp))
                ImActionButton(
                    label = actionLabel,
                    onClick = onAction,
                    focused = actionFocused,
                    primary = true,
                )
            }
        }
    }
}

@Composable
fun ImToast(message: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(ImColors.Dialog)
            .border(1.dp, ImColors.Outline, RoundedCornerShape(18.dp))
            .padding(horizontal = 22.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            color = ImColors.Text,
            fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun ImSectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = ImColors.Text,
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier,
    )
}

/** Subtle contextual remote-control hint shown in dialogs and secondary screens. */
@Composable
fun ImDpadHint(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        color = ImColors.TextDim,
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth(),
    )
}
