package com.jarvis.iptv.ui.im

import android.content.res.Configuration
import com.jarvis.iptv.data.settings.DisplayMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImLayoutTest {
    @Test
    fun autoUsesWidthThresholdAndTelevisionUiMode() {
        assertFalse(ImLayout.isTv(DisplayMode.AUTO, 719f, Configuration.UI_MODE_TYPE_NORMAL))
        assertTrue(ImLayout.isTv(DisplayMode.AUTO, 720f, Configuration.UI_MODE_TYPE_NORMAL))
        assertTrue(ImLayout.isTv(DisplayMode.AUTO, 400f, Configuration.UI_MODE_TYPE_TELEVISION))
        assertFalse(ImLayout.isTv(DisplayMode.AUTO, 400f, Configuration.UI_MODE_TYPE_CAR))
    }

    @Test
    fun explicitModesOverrideWidthAndUiMode() {
        assertFalse(ImLayout.isTv(DisplayMode.PHONE, 960f, Configuration.UI_MODE_TYPE_TELEVISION))
        assertTrue(ImLayout.isTv(DisplayMode.TV, 360f, Configuration.UI_MODE_TYPE_NORMAL))
    }
}
