package com.jarvis.iptv.ui.player

internal object PlayerOverlay {
    const val DEFAULT_SUBTITLE_FRACTION = 0.08f
    const val MAX_SUBTITLE_FRACTION = 0.6f

    fun subtitleFraction(panelHeightPx: Int, rootHeightPx: Int, gapPx: Int): Float {
        if (panelHeightPx <= 0 || rootHeightPx <= 0) return DEFAULT_SUBTITLE_FRACTION
        val fraction = (panelHeightPx + gapPx).toFloat() / rootHeightPx.toFloat()
        return fraction.coerceIn(DEFAULT_SUBTITLE_FRACTION, MAX_SUBTITLE_FRACTION)
    }
}
