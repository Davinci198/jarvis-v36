package com.jarvis.iptv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.jarvis.iptv.R

object JarvisColors {
    val bg = Color(0xFF020608)
    val bgElevated = Color(0xFF06121A)
    val bgPanel = Color(0xFF08151D)
    val border = Color(0xFF0E2A38)
    val borderActive = Color(0xFF16FFB2)
    val text = Color(0xFFC9F7E7)
    val textDim = Color(0xFF5A8B7F)
    val textMuted = Color(0xFF3B5C53)
    val accent = Color(0xFF16FFB2)
    val accentDim = Color(0xFF0AB87C)
    val cyan = Color(0xFF19D6FF)
    val amber = Color(0xFFF5C742)
    val red = Color(0xFFFF4D6D)
}

val JarvisFontFamily = FontFamily(Font(R.font.space_mono))

private val JarvisColorScheme = darkColorScheme(
    primary = JarvisColors.accent,
    onPrimary = JarvisColors.bg,
    secondary = JarvisColors.cyan,
    background = JarvisColors.bg,
    surface = JarvisColors.bgPanel,
    surfaceVariant = JarvisColors.bgElevated,
    onBackground = JarvisColors.text,
    onSurface = JarvisColors.text,
    onSurfaceVariant = JarvisColors.textDim,
    outline = JarvisColors.border,
    error = JarvisColors.red
)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = JarvisColorScheme,
        content = content
    )
}
