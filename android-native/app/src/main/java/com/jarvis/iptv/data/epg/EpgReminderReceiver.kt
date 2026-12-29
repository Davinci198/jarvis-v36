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
    const val LEAD_MS = EpgReminderPlanner.LEAD_MS
    const val CHANNEL_ID = "jarvis_epg_reminders"
    const val ACTION_REMINDER = "com.jarvis.iptv.action.EPG_REMINDER"
    const val ACTION_OPEN_REMINDER = "com.jarvis.iptv.action.OPEN_REMINDER"
    const val EXTRA_TITLE = "title"
    const val EXTRA_CHANNEL = "channel"
    const val EXTRA_CHANNEL_ID = "channel_id"
    const val EXTRA_ID = "id"
    const val EXTRA_LIST_ID = "list_id"
    const val EXTRA_AUTO_START = "auto_start"
    private const val PREFS = "jarvis_epg_reminders"
    private const val KEY_IDS = "ids"
    private const val KEY_AUTO_IDS = "auto_ids"

    fun sync(
        context: Context,
        reminders: List<EpgReminder>,
        autoSwitchOnReminder: Boolean = false,
    ) {
        val app = context.applicationContext
        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val previous = prefs.getStringSet(KEY_IDS, emptySet()).orEmpty()
        val previousAuto = prefs.getStringSet(KEY_AUTO_IDS, emptySet()).orEmpty()
        val now = System.currentTimeMillis()
        val active = EpgReminderPlanner.activeReminders(reminders, now)
        val nextIds = active.map { it.id }.toSet()
        val nextAutoIds = if (autoSwitchOnReminder) nextIds else emptySet()
        if (alarmManager != null) {
            for (id in previous - nextIds) {
                cancelAlarm(app, alarmManager, EpgReminderPlanner.warningRequestCode(id))
            }
            for (id in previousAuto - nextAutoIds) {
                cancelAlarm(app, alarmManager, EpgReminderPlanner.autoStartRequestCode(id))
            }
            for (reminder in active) {
                val warningPending = reminderPendingIntent(
                    app = app,
                    reminder = reminder,
                    requestCode = EpgReminderPlanner.warningRequestCode(reminder.id),
                    autoStart = false,
                )
                scheduleAlarm(
                    alarmManager = alarmManager,
                    triggerAtMs = EpgReminderPlanner.warningTriggerAt(reminder, now),
                    pending = warningPending,
                )
                if (autoSwitchOnReminder) {
                    val autoPending = reminderPendingIntent(
                        app = app,
                        reminder = reminder,
                        requestCode = EpgReminderPlanner.autoStartRequestCode(reminder.id),
                        autoStart = true,
                    )
                    scheduleAlarm(
                        alarmManager = alarmManager,
                        triggerAtMs = EpgReminderPlanner.autoStartTriggerAt(reminder, now),
                        pending = autoPending,
                    )
                }
            }
        }
        prefs.edit()
            .putStringSet(KEY_IDS, nextIds)
            .putStringSet(KEY_AUTO_IDS, nextAutoIds)
            .apply()
        createChannel(app)
        JarvisLog.i(
            "EPG reminders synced active=${active.size} removed=${(previous - nextIds).size} " +
                "autoSwitch=$autoSwitchOnReminder auto=${nextAutoIds.size}"
        )
    }

    private fun reminderPendingIntent(
        app: Context,
        reminder: EpgReminder,
        requestCode: Int,
        autoStart: Boolean,
    ): PendingIntent {
        val intent = Intent(app, EpgReminderReceiver::class.java).apply {
            action = ACTION_REMINDER
            putExtra(EXTRA_TITLE, reminder.programTitle)
            putExtra(EXTRA_CHANNEL, reminder.channelName)
            putExtra(EXTRA_CHANNEL_ID, reminder.channelId)
            putExtra(EXTRA_ID, reminder.id)
            putExtra(EXTRA_LIST_ID, reminder.listId)
            putExtra(EXTRA_AUTO_START, autoStart)
        }
        return PendingIntent.getBroadcast(app, requestCode, intent, pendingFlags())
    }

    private fun cancelAlarm(app: Context, alarmManager: AlarmManager, requestCode: Int) {
        val intent = Intent(app, EpgReminderReceiver::class.java).apply {
            action = ACTION_REMINDER
        }
        val pending = PendingIntent.getBroadcast(app, requestCode, intent, pendingFlags())
        alarmManager.cancel(pending)
        pending.cancel()
    }

    private fun scheduleAlarm(alarmManager: AlarmManager, triggerAtMs: Long, pending: PendingIntent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !alarmManager.canScheduleExactAlarms()
            ) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pending)
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pending)
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pending)
        }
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
        val channelId = intent.getStringExtra(EpgReminderScheduler.EXTRA_CHANNEL_ID).orEmpty()
        val listId = intent.getStringExtra(EpgReminderScheduler.EXTRA_LIST_ID)
        val reminderId = intent.getStringExtra(EpgReminderScheduler.EXTRA_ID).orEmpty()
        val autoStart = intent.getBooleanExtra(EpgReminderScheduler.EXTRA_AUTO_START, false)
        if (autoStart) {
            JarvisLog.i("EPG reminder auto-start fired id=$reminderId")
            if (channelId.isNotBlank()) {
                val openIntent = Intent(context, MainActivity::class.java).apply {
                    action = EpgReminderScheduler.ACTION_OPEN_REMINDER
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(EpgReminderScheduler.EXTRA_CHANNEL_ID, channelId)
                    putExtra(EpgReminderScheduler.EXTRA_LIST_ID, listId)
                    putExtra(EpgReminderScheduler.EXTRA_ID, reminderId)
                }
                runCatching { context.startActivity(openIntent) }
                    .onFailure { JarvisLog.w("EPG auto-start launch failed (${it.javaClass.simpleName})") }
            }
            return
        }
        JarvisLog.i("EPG reminder fired id=$reminderId")
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = EpgReminderScheduler.ACTION_OPEN_REMINDER
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EpgReminderScheduler.EXTRA_CHANNEL_ID, channelId)
            putExtra(EpgReminderScheduler.EXTRA_LIST_ID, listId)
            putExtra(EpgReminderScheduler.EXTRA_ID, reminderId)
        }
        val contentPending = PendingIntent.getActivity(
            context,
            reminderId.hashCode() xor 0x3C6EF372,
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
