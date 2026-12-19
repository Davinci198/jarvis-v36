package com.jarvis.iptv.data.remote

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.SourceConfig

object XtreamUrls {
    const val USER_TOKEN = "__JARVIS_XTREAM_USER__"
    const val PASS_TOKEN = "__JARVIS_XTREAM_PASS__"
    private val URL_RE = Regex("^(.+?/(?:live|movie|series)/)([^/]+)/([^/]+)(/.*)$")

    fun redact(source: SourceConfig?, channels: List<Channel>): List<Channel> {
        if (source !is SourceConfig.Xtream) return channels
        return channels.map { channel ->
            val match = URL_RE.matchEntire(channel.url) ?: return@map channel
            val groups = match.groupValues
            channel.copy(url = "${groups[1]}$USER_TOKEN/$PASS_TOKEN${groups[4]}")
        }
    }

    fun restore(source: SourceConfig?, channels: List<Channel>): List<Channel> {
        if (source !is SourceConfig.Xtream) return channels
        val user = encodeUriComponent(source.username)
        val pass = encodeUriComponent(source.password)
        return channels.map { channel ->
            if (!channel.url.contains(USER_TOKEN) && !channel.url.contains(PASS_TOKEN)) {
                return@map channel
            }
            channel.copy(
                url = channel.url
                    .replace(USER_TOKEN, user)
                    .replace(PASS_TOKEN, pass)
            )
        }
    }
}
