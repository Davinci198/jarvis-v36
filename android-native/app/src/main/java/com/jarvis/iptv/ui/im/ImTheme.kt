package com.jarvis.iptv.ui.im

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.data.settings.AppAccent

/** Palette extracted from the reference UI resources (colors.xml / drawables). */
object ImColors {
    val Bg = Color(0xFF0F0F0F)
    val Panel = Color(0xFF13161B)
    val Content = Color(0xFF1C2028)
    val Menu = Color(0xFF1C2026)
    val Card = Color(0xFF292E34)
    val CardAlt = Color(0xFF23272E)
    val ChannelRow = Color(0xFF202020)
    var Accent by mutableStateOf(Color(0xFF3974F4))
        private set
    var AccentDim by mutableStateOf(Color(0xFF2A4E9E))
        private set
    var currentAccent: AppAccent = AppAccent.BLUE
        private set
    val AccentSoft = Color(0xFF26689EFF)
    val Amber = Color(0xFFF5C742)
    val Pink = Color(0xFFF55663)
    val Text = Color(0xFFFFFFFF)
    val TextDim = Color(0xFF888888)
    val TextMuted = Color(0xFF616161)
    val Outline = Color(0xFF3A414A)
    val Glass = Color(0x0DAAAAAA)
    val GlassStrong = Color(0x1AFFFFFF)
    val Dialog = Color(0xE61C2026)
    val ButtonIdle = Color(0xFF6D3C444B)
    val Track = Color(0xFF3A3F47)
    val Danger = Color(0xFFFF5C5C)
    val Success = Color(0xFF00DB69)
    val Scrim = Color(0xB3000000)
    val PlayerGradient = Color(0xFF000000)

    /** Applies one of the selectable accent palettes; no-op when already active. */
    fun applyAccent(accent: AppAccent) {
        if (currentAccent == accent) return
        currentAccent = accent
        Accent = Color(accent.accentArgb)
        AccentDim = Color(accent.dimArgb)
    }
}

object ImDimens {
    val SidebarWidth = 300.dp
    val PreviewWidth = 300.dp
    val PreviewHeight = 169.dp
    val ChannelColumnWidth = 230.dp
    val ChannelRowHeight = 55.dp
    val GuideSlotWidth = 150.dp
    val CardRadius = 18.dp
    val SmallRadius = 10.dp
    val ButtonHeight = 45.dp
    val IconButtonSize = 45.dp
    val SmallIconButtonSize = 35.dp
    val Gap = 10.dp
    val SmallGap = 5.dp
    val LargeGap = 25.dp
}

val ImCardShape = RoundedCornerShape(ImDimens.CardRadius)
val ImSmallShape = RoundedCornerShape(ImDimens.SmallRadius)
val ImPillShape = RoundedCornerShape(50)

private fun imColorScheme(accent: Color) = darkColorScheme(
    primary = accent,
    onPrimary = ImColors.Text,
    background = ImColors.Bg,
    onBackground = ImColors.Text,
    surface = ImColors.Menu,
    onSurface = ImColors.Text,
    surfaceVariant = ImColors.Card,
    onSurfaceVariant = ImColors.TextDim,
)

@Composable
fun ImTheme(accent: AppAccent = ImColors.currentAccent, content: @Composable () -> Unit) {
    ImColors.applyAccent(accent)
    MaterialTheme(
        colorScheme = imColorScheme(ImColors.Accent),
        typography = MaterialTheme.typography,
        content = content,
    )
}

/** Modern style title: sans-serif, medium weight, white. */
@Composable
fun imTitle(size: Int = 16, color: Color = ImColors.Text, bold: Boolean = true): TextStyle =
    TextStyle(
        color = color,
        fontFamily = FontFamily.SansSerif,
        fontSize = size.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        lineHeight = (size + 4).sp,
    )

@Composable
fun imBody(size: Int = 14, color: Color = ImColors.Text, bold: Boolean = false): TextStyle =
    TextStyle(
        color = color,
        fontFamily = FontFamily.SansSerif,
        fontSize = size.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        lineHeight = (size + 4).sp,
    )

/** Touch-only click that does not create a Compose focus target (keeps manual D-pad focus). */
fun Modifier.imTap(onClick: () -> Unit): Modifier = composed {
    val currentOnClick = rememberUpdatedState(onClick)
    pointerInput(Unit) {
        detectTapGestures(onTap = { currentOnClick.value() })
    }
}

/**
 * Native-focus click helper for forms/native-focus screens. Reports focus via callback or returns
 * the focused state from [rememberImFocusState].
 */
@Composable
fun rememberImFocusState(): Pair<MutableInteractionSource, Boolean> {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    return source to focused
}

fun Modifier.imFocusBorder(focused: Boolean, radius: Int = 18): Modifier = this
    .clip(RoundedCornerShape(radius.dp))
    .then(
        if (focused) Modifier.border(2.dp, ImColors.Text, RoundedCornerShape(radius.dp))
        else Modifier
    )

@Composable
fun imCardColor(focused: Boolean = false): Color = if (focused) ImColors.Accent else ImColors.Menu

fun Modifier.imBackground(color: Color, radius: Int = 18): Modifier = this
    .clip(RoundedCornerShape(radius.dp))
    .background(color)
