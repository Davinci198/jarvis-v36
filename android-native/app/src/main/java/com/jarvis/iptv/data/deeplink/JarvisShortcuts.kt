package com.jarvis.iptv.data.deeplink

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.jarvis.iptv.MainActivity
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.util.JarvisLog

/** Adds a launcher shortcut that opens a channel through the `jarvis://watch` deep link. */
object JarvisShortcuts {
    fun addChannelShortcut(context: Context, channel: Channel, listId: String?): Boolean {
        val app = context.applicationContext
        return runCatching {
            val deepLink = JarvisDeepLink.build(channel.id, listId)
            val intent = Intent(app, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = Uri.parse(deepLink)
            }
            val label = channel.name.trim().take(40).ifEmpty { app.getString(R.string.app_name) }
            val shortcut = ShortcutInfoCompat.Builder(app, shortcutId(channel.id, listId))
                .setShortLabel(label)
                .setLongLabel(channel.name.trim().take(80).ifEmpty { label })
                .setIcon(IconCompat.createWithResource(app, R.drawable.ic_live_tv))
                .setIntent(intent)
                .build()
            val requested = ShortcutManagerCompat.requestPinShortcut(app, shortcut, null)
            JarvisLog.i("SHORTCUT channel=${channel.id} requested=$requested")
            requested
        }.getOrElse { error ->
            JarvisLog.w("SHORTCUT failed (${error.javaClass.simpleName})")
            false
        }
    }

    fun shortcutId(channelId: String, listId: String?): String =
        "channel-${Integer.toHexString(channelId.hashCode())}-${Integer.toHexString((listId ?: "any").hashCode())}"
}
