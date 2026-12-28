package com.jarvis.iptv.data.settings

/** Pure policy for the BOOT_COMPLETED receiver so it can be unit tested on the JVM. */
object BootAutostart {
    const val ACTION_BOOT_COMPLETED = "android.intent.action.BOOT_COMPLETED"
    const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"

    fun handlesAction(action: String?): Boolean =
        action == ACTION_BOOT_COMPLETED || action == ACTION_QUICKBOOT_POWERON

    fun shouldLaunch(action: String?, enabled: Boolean): Boolean =
        enabled && handlesAction(action)
}
