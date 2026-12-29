package com.jarvis.iptv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jarvis.iptv.data.epg.EpgReminderScheduler
import com.jarvis.iptv.data.profiles.ProfileManager
import com.jarvis.iptv.data.settings.BootAutostart
import com.jarvis.iptv.data.settings.SharedPrefsAppSettingsStore
import com.jarvis.iptv.data.storage.SharedPrefsKeyValueStore
import com.jarvis.iptv.util.JarvisLog

/** Reschedules EPG reminders after reboot and starts MainActivity when "Start on boot" is on. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (!BootAutostart.handlesAction(action)) return
        val settings = runCatching {
            val profiles = ProfileManager(SharedPrefsKeyValueStore(context))
            SharedPrefsAppSettingsStore(context) { profiles.storageScope() }.load()
        }.getOrNull()
        if (settings != null) {
            runCatching {
                EpgReminderScheduler.sync(
                    context = context,
                    reminders = settings.reminders,
                    autoSwitchOnReminder = settings.autoSwitchOnReminder,
                )
            }.onFailure { JarvisLog.w("BOOT reminder resync failed (${it.javaClass.simpleName})") }
        }
        val enabled = settings?.autoStartOnBoot ?: false
        if (!BootAutostart.shouldLaunch(action, enabled)) {
            JarvisLog.i("BOOT autostart skipped action=$action enabled=$enabled")
            return
        }
        val launch = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val started = runCatching { context.startActivity(launch) }.isSuccess
        JarvisLog.i("BOOT autostart action=$action started=$started")
    }
}
