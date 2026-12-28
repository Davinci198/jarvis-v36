package com.jarvis.iptv.data.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BootAutostartTest {
    @Test
    fun launchesOnlyWhenEnabledAndBootCompleted() {
        assertTrue(BootAutostart.shouldLaunch(BootAutostart.ACTION_BOOT_COMPLETED, enabled = true))
        assertTrue(BootAutostart.shouldLaunch(BootAutostart.ACTION_QUICKBOOT_POWERON, enabled = true))
        assertFalse(BootAutostart.shouldLaunch(BootAutostart.ACTION_BOOT_COMPLETED, enabled = false))
        assertFalse(BootAutostart.shouldLaunch("android.intent.action.ACTION_POWER_CONNECTED", enabled = true))
        assertFalse(BootAutostart.shouldLaunch(null, enabled = true))
    }

    @Test
    fun handlesOnlyBootActions() {
        assertTrue(BootAutostart.handlesAction(BootAutostart.ACTION_BOOT_COMPLETED))
        assertFalse(BootAutostart.handlesAction(BootAutostart.ACTION_QUICKBOOT_POWERON + ".other"))
        assertFalse(BootAutostart.handlesAction(""))
    }

    @Test
    fun settingsDefaultToDisabled() {
        assertFalse(AppSettings().autoStartOnBoot)
    }
}
