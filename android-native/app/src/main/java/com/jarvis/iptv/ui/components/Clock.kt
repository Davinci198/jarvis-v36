package com.jarvis.iptv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.ui.guide.TvGuideState
import com.jarvis.iptv.ui.theme.JarvisColors
import com.jarvis.iptv.ui.theme.JarvisFontFamily
import kotlinx.coroutines.delay

@Composable
internal fun rememberClockMillis(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

@Composable
internal fun ClockBadge(
    modifier: Modifier = Modifier,
    color: Color = JarvisColors.accent,
    backgroundColor: Color = JarvisColors.bg.copy(alpha = 0.72f),
    compact: Boolean = false,
) {
    val now = rememberClockMillis()
    Text(
        text = TvGuideState.formatClock(now),
        color = color,
        fontFamily = JarvisFontFamily,
        fontSize = if (compact) 11.sp else 13.sp,
        letterSpacing = 1.sp,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(backgroundColor)
            .padding(
                horizontal = if (compact) 8.dp else 10.dp,
                vertical = if (compact) 4.dp else 6.dp,
            ),
    )
}
