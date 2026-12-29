package com.jarvis.iptv.ui.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.jarvis.iptv.data.settings.AppSettings
import com.jarvis.iptv.data.settings.UserAgentPreset
import com.jarvis.iptv.data.settings.UserAgentConfig
import com.jarvis.iptv.util.JarvisLog
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

internal fun buildPlayerMediaItem(
    streamUrl: String,
    subtitleFilePath: String?,
    subtitleLabel: String?,
): MediaItem {
    val builder = MediaItem.Builder().setUri(streamUrl)
    if (!subtitleFilePath.isNullOrBlank() && !subtitleLabel.isNullOrBlank()) {
        val subtitleConfig = MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(File(subtitleFilePath)))
            .setMimeType(MimeTypes.APPLICATION_SUBRIP)
            .setLanguage("ro")
            .setLabel(subtitleLabel)
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        builder.setSubtitleConfigurations(listOf(subtitleConfig))
    }
    return builder.build()
}

internal fun createPlayerHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .followRedirects(true)
    .followSslRedirects(true)
    .addNetworkInterceptor { chain ->
        val response = chain.proceed(chain.request())
        JarvisLog.i(
            "PLAYER HTTP ${response.code} ${PlayerUrls.maskStreamUrl(response.request.url.toString())}"
        )
        response
    }
    .build()

internal fun buildPlayerRequestHeaders(
    streamHeaders: Map<String, String>,
    userAgent: UserAgentPreset,
): Map<String, String> = buildMap {
    putAll(streamHeaders)
    if (keys.none { it.equals("User-Agent", ignoreCase = true) }) {
        put("User-Agent", UserAgentConfig.streamUserAgent(userAgent))
    }
    if (keys.none { it.equals("Accept-Encoding", ignoreCase = true) }) {
        put("Accept-Encoding", "identity")
    }
}

internal fun createStreamExoPlayer(
    context: Context,
    streamUrl: String,
    streamHeaders: Map<String, String>,
    settings: AppSettings,
    httpClient: OkHttpClient,
    subtitleDelayUsProvider: () -> Long = { 0L },
    handleAudioFocus: Boolean = true,
): ExoPlayer {
    val requestHeaders = buildPlayerRequestHeaders(streamHeaders, settings.userAgent)
    val dataSourceFactory = OkHttpDataSource.Factory(httpClient)
        .setDefaultRequestProperties(requestHeaders)
    val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
    val bufferMs = settings.bufferMs.coerceIn(10_000, 120_000)
    val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            minOf(15_000, bufferMs),
            bufferMs,
            1_500,
            3_000,
        )
        .build()
    val renderersFactory = SubtitleOffsetRenderersFactory(context, subtitleDelayUsProvider)
    val builder = ExoPlayer.Builder(context, mediaSourceFactory)
        .setRenderersFactory(renderersFactory)
        .setLoadControl(loadControl)
    if (!handleAudioFocus) {
        builder.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            false,
        )
    }
    return builder.build().apply {
        setMediaItem(buildPlayerMediaItem(streamUrl, null, null))
        setPlayWhenReady(true)
        trackSelectionParameters = trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        prepare()
    }
}

internal fun shutdownPlayerHttpClient(httpClient: OkHttpClient) {
    httpClient.dispatcher.executorService.shutdown()
    httpClient.connectionPool.evictAll()
    httpClient.cache?.close()
}
