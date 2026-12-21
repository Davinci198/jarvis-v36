package com.jarvis.iptv.ui.player

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.jarvis.iptv.R
import com.jarvis.iptv.util.JarvisLog

object ExternalPlayer {
    private const val VLC_PACKAGE = "org.videolan.vlc"
    private const val VLC_START_ACTIVITY = "org.videolan.vlc.StartActivity"
    private const val VLC_PLAYER_ACTIVITY = "org.videolan.vlc.gui.video.VideoPlayerActivity"
    private const val VLC_EXTRA_ITEM_LOCATION = "item_location"
    private const val VLC_EXTRA_TITLE = "title"

    fun openInVlc(context: Context, url: String, title: String = ""): Boolean {
        if (url.isBlank()) {
            JarvisLog.w("PLAYER VLC skipped: blank url")
            return false
        }
        JarvisLog.i("PLAYER VLC try url=${PlayerUrls.maskStreamUrl(url)}")

        // Open VLC's player directly and pass the stream as an extra, not as VIEW data.
        // Motorola's Moto Secure phishing check intercepts ACTION_VIEW URL intents
        // (including VLC's own StartActivity -> VideoPlayerActivity hop) and blocks
        // playback with its warning screen. Starting VideoPlayerActivity with
        // item_location avoids that hook and works on stock VLC 3.x.
        val direct = Intent(Intent.ACTION_MAIN).apply {
            setClassName(VLC_PACKAGE, VLC_PLAYER_ACTIVITY)
            putExtra(VLC_EXTRA_ITEM_LOCATION, Uri.parse(url))
            if (title.isNotBlank()) putExtra(VLC_EXTRA_TITLE, title)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (start(context, direct)) {
            JarvisLog.i("PLAYER VLC launched direct")
            return true
        }

        // Fallback for VLC builds where VideoPlayerActivity is unavailable:
        // share the stream URI with VLC's StartActivity (it turns ACTION_SEND
        // with a video URI into an internal player launch).
        val share = Intent(Intent.ACTION_SEND).apply {
            setClassName(VLC_PACKAGE, VLC_START_ACTIVITY)
            type = "video/*"
            putExtra(Intent.EXTRA_STREAM, Uri.parse(url))
            clipData = ClipData.newRawUri(title.ifBlank { "JARVIS IPTV" }, Uri.parse(url))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (start(context, share)) {
            JarvisLog.i("PLAYER VLC launched via share")
            return true
        }

        // Last VLC attempt: standard VIEW intent (works on devices without the
        // Motorola phishing interceptor).
        val vlcIntent = viewIntent(url).apply { setPackage(VLC_PACKAGE) }
        if (start(context, vlcIntent)) {
            JarvisLog.i("PLAYER VLC launched via view")
            return true
        }
        JarvisLog.w("PLAYER VLC unavailable, falling back to chooser")
        return openChooser(context, url)
    }

    fun openChooser(context: Context, url: String): Boolean {
        if (url.isBlank()) {
            JarvisLog.w("PLAYER chooser skipped: blank url")
            return false
        }
        JarvisLog.i("PLAYER chooser try url=${PlayerUrls.maskStreamUrl(url)}")
        val chooser = Intent.createChooser(viewIntent(url), context.getString(R.string.player_choose_player)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = start(context, chooser)
        if (launched) {
            JarvisLog.i("PLAYER chooser launched")
        } else {
            JarvisLog.w("PLAYER chooser failed: no external player available")
        }
        return launched
    }

    private fun viewIntent(url: String): Intent =
        Intent(Intent.ACTION_VIEW).apply {
            // VLC/MX Player/Kodi only advertise http(s) filters with a media MIME type;
            // without it the package lookup fails and the chooser only offers browsers.
            setDataAndType(Uri.parse(url), "video/*")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
