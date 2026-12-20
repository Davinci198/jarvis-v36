package com.jarvis.iptv.ui.player

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.jarvis.iptv.util.JarvisLog

object ExternalPlayer {
    private const val VLC_PACKAGE = "org.videolan.vlc"
    private const val CHOOSER_TITLE = "Alege player"

    fun openInVlc(context: Context, url: String): Boolean {
        if (url.isBlank()) {
            JarvisLog.w("PLAYER VLC skipped: blank url")
            return false
        }
        JarvisLog.i("PLAYER VLC try url=${PlayerUrls.maskStreamUrl(url)}")
        val vlcIntent = viewIntent(url).apply { setPackage(VLC_PACKAGE) }
        if (start(context, vlcIntent)) {
            JarvisLog.i("PLAYER VLC launched")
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
        val chooser = Intent.createChooser(viewIntent(url), CHOOSER_TITLE).apply {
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
