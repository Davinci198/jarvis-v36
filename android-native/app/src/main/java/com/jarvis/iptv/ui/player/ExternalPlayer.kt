package com.jarvis.iptv.ui.player

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

object ExternalPlayer {
    private const val VLC_PACKAGE = "org.videolan.vlc"
    private const val CHOOSER_TITLE = "Alege player"

    fun openInVlc(context: Context, url: String): Boolean {
        if (url.isBlank()) return false
        val vlcIntent = viewIntent(url).apply { setPackage(VLC_PACKAGE) }
        if (start(context, vlcIntent)) return true
        return openChooser(context, url)
    }

    fun openChooser(context: Context, url: String): Boolean {
        if (url.isBlank()) return false
        val chooser = Intent.createChooser(viewIntent(url), CHOOSER_TITLE).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return start(context, chooser)
    }

    private fun viewIntent(url: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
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
