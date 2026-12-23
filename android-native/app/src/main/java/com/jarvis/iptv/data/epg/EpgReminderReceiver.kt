package com.jarvis.iptv.data.epg

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.jarvis.iptv.MainActivity
import com.jarvis.iptv.R
import com.jarvis.iptv.data.settings.EpgReminder
import com.jarvis.iptv.util.JarvisLog

object EpgReminderScheduler {
    const val LEAD_MS = 5L * 60L * 1000L
    const val CHANNEL_ID = "jarvis_epg_reminders"
    const val ACTION_REMINDER = "com.jarvis.iptv.action.EPG_REMINDER"
    const val EXTRA_TITLE = "title"
    const val EXTRA_CHANNEL = "channel"
    const val EXTRA_CHANNEL_ID = "channel_id"
    const val EXTRA_ID = "id"
    private const val PREFS = "jarvis_epg_reminders"
    private const val KEY_IDS = "ids"

    fun sync(context: Context, reminders: List<EpgReminder>) {
        val app = context.applicationContext
        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val previous = prefs.getStringSet(KEY_IDS, emptySet()).orEmpty()
        val now = System.currentTimeMillis()
        val active = reminders.filter { it.startMs > now }
        val nextIds = active.map { it.id }.toSet()
        if (alarmManager != null) {
            for (id in previous - nextIds) {
                val intent = Intent(app, EpgReminderReceiver::class.java).apply {
                    action = ACTION_REMINDER
                }
                val pending = PendingIntent.getBroadcast(
                    app,
                    id.hashCode(),
                    intent,
                    pendingFlags(),
                )
                alarmManager.cancel(pending)
                pending.cancel()
            }
            for (reminder in active) {
                val intent = Intent(app, EpgReminderReceiver::class.java).apply {
                    action = ACTION_REMINDER
                    putExtra(EXTRA_TITLE, reminder.programTitle)
                    putExtra(EXTRA_CHANNEL, reminder.channelName)
                    putExtra(EXTRA_CHANNEL_ID, reminder.channelId)
                    putExtra(EXTRA_ID, reminder.id)
                }
                val pending = PendingIntent.getBroadcast(
                    app,
                    reminder.id.hashCode(),
                    intent,
                    pendingFlags(),
                )
                val triggerAt = (reminder.startMs - LEAD_MS).coerceAtLeast(now + 1000L)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        !alarmManager.canScheduleExactAlarms()
                    ) {
                        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
                    } else {
                        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
                    }
                } catch (_: SecurityException) {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
                }
            }
        }
        prefs.edit().putStringSet(KEY_IDS, nextIds).apply()
        createChannel(app)
        JarvisLog.i("EPG reminders synced active=${active.size} removed=${(previous - nextIds).size}")
    }

    private fun pendingFlags(): Int =
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.reminder_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        channel.description = context.getString(R.string.reminder_channel_desc)
        manager.createNotificationChannel(channel)
    }
}

class EpgReminderReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != EpgReminderScheduler.ACTION_REMINDER) return
        val title = intent.getStringExtra(EpgReminderScheduler.EXTRA_TITLE).orEmpty()
        val channel = intent.getStringExtra(EpgReminderScheduler.EXTRA_CHANNEL).orEmpty()
        val reminderId = intent.getStringExtra(EpgReminderScheduler.EXTRA_ID).orEmpty()
        JarvisLog.i("EPG reminder fired id=$reminderId")
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            context,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, EpgReminderScheduler.CHANNEL_ID)
        } else {
            Notification.Builder(context)
        }
        val notification = builder
            .setSmallIcon(R.drawable.ic_live_tv)
            .setContentTitle(context.getString(R.string.reminder_notification_title, title))
            .setContentText(context.getString(R.string.reminder_notification_text, channel))
            .setContentIntent(contentPending)
            .setAutoCancel(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            JarvisLog.w("EPG reminder notification permission missing")
            return
        }
        try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.notify(reminderId.hashCode(), notification)
        } catch (error: SecurityException) {
            JarvisLog.w("EPG reminder notification blocked (${error.javaClass.simpleName})")
        }
    }
}
