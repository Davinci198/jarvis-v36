package com.jarvis.iptv.ui.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.util.Rational
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.jarvis.iptv.data.epg.EpgState
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.ui.JarvisViewModel
import com.jarvis.iptv.ui.channels.ChannelHistory
import com.jarvis.iptv.ui.channels.TvGlyph
import com.jarvis.iptv.ui.components.ClockBadge
import com.jarvis.iptv.ui.components.rememberClockMillis
import com.jarvis.iptv.ui.guide.TvGuideState
import com.jarvis.iptv.ui.theme.JarvisColors
import com.jarvis.iptv.ui.theme.JarvisFontFamily
import com.jarvis.iptv.util.JarvisLog
import coil3.compose.SubcomposeAsyncImage
import com.jarvis.iptv.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

private const val STREAM_USER_AGENT = "VLC/3.0.21 LibVLC/3.0.21"

private fun Modifier.playerBackKey(onBack: () -> Unit): Modifier = onPreviewKeyEvent { event ->
    val native = event.nativeKeyEvent
    val isBack = native.keyCode == KeyEvent.KEYCODE_BACK || native.keyCode == KeyEvent.KEYCODE_ESCAPE
    if (!isBack) return@onPreviewKeyEvent false
    // Single back path: consume only the ACTION_UP event that triggers navigation.
    if (native.action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
        onBack()
        true
    } else {
        false
    }
}

private sealed interface StreamState {
    data object Resolving : StreamState
    data class Ready(val url: String, val headers: Map<String, String>) : StreamState
    data class Error(val message: String) : StreamState
}

@Composable
fun PlayerScreen(
    viewModel: JarvisViewModel,
    channel: Channel,
    onBack: () -> Unit,
    zapChannels: List<Channel> = listOf(channel),
) {
    var attempt by remember(channel) { mutableStateOf(0) }
    var streamState by remember(channel) { mutableStateOf<StreamState>(StreamState.Resolving) }
    val streamUnavailableFallback = stringResource(R.string.player_stream_unavailable_fallback)


    BackHandler {
        JarvisLog.i("UI player back id=${channel.id}")
        onBack()
    }

    LaunchedEffect(channel, attempt) {
        streamState = StreamState.Resolving
        JarvisLog.i("PLAYER resolve start id=${channel.id} name=${channel.name.take(80)} attempt=$attempt")
        streamState = try {
            val url = viewModel.resolveStream(channel)
            val headers = viewModel.streamHeaders(channel)
            JarvisLog.i(
                "PLAYER resolve ok id=${channel.id} url=${PlayerUrls.maskStreamUrl(url)} " +
                    "headers=${headers.keys.sorted()}"
            )
            StreamState.Ready(url, headers)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            JarvisLog.e("PLAYER resolve failed id=${channel.id}", error)
            StreamState.Error(error.message ?: streamUnavailableFallback)
        }
    }

    when (val state = streamState) {
        StreamState.Resolving -> ResolvingScreen(onBack = onBack)
        is StreamState.Error -> ResolveErrorScreen(
            message = state.message,
            onRetry = { attempt += 1 },
            onBack = onBack,
        )
        is StreamState.Ready -> PlayerContent(
            viewModel = viewModel,
            channel = channel,
            zapChannels = zapChannels,
            streamUrl = state.url,
            streamHeaders = state.headers,
            onBack = onBack,
        )
    }
}

@Composable
private fun ResolvingScreen(onBack: () -> Unit) {
    val backFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { backFocus.requestFocus() }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(JarvisColors.bg)
            .playerBackKey(onBack)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CircularProgressIndicator(color = JarvisColors.accent)
            Text(
                text = stringResource(R.string.player_resolving_stream),
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 14.sp,
                letterSpacing = 2.sp,
            )
            HudButton(
                label = stringResource(R.string.player_back),
                onClick = onBack,
                modifier = Modifier.focusRequester(backFocus),
            )
        }
    }
}

@Composable
private fun ResolveErrorScreen(
    message: String,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val retryFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { retryFocus.requestFocus() }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(JarvisColors.bg)
            .playerBackKey(onBack)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.player_stream_unavailable),
                color = JarvisColors.red,
                fontFamily = JarvisFontFamily,
                fontSize = 16.sp,
                letterSpacing = 2.sp,
            )
            Text(
                text = message,
                color = JarvisColors.textDim,
                fontFamily = JarvisFontFamily,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HudButton(
                    label = stringResource(R.string.player_retry),
                    onClick = onRetry,
                    modifier = Modifier.focusRequester(retryFocus),
                    primary = true,
                )
                HudButton(label = stringResource(R.string.player_back), onClick = onBack)
            }
        }
    }
}

@Composable
private fun PlayerContent(
    viewModel: JarvisViewModel,
    channel: Channel,
    zapChannels: List<Channel>,
    streamUrl: String,
    streamHeaders: Map<String, String>,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val localView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.ui.collectAsStateWithLifecycle()
    val isFavorite = channel.id in uiState.source.favorites
    val uncategorizedLabel = stringResource(R.string.player_uncategorized)

    var isPlaying by remember { mutableStateOf(false) }
    var isPlayWhenReady by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isBuffering by remember { mutableStateOf(true) }
    val isSeriesEpisode = channel.kind == ChannelKind.SERIES && channel.episodeNumber != null
    val isResumable = channel.kind != ChannelKind.LIVE
    val savedPositionMs = remember(channel.id) {
        if (isResumable) viewModel.playbackPosition(channel.id) else 0L
    }
    var resumeChecked by remember(channel.id) { mutableStateOf(false) }
    var resumeNotice by remember(channel.id) { mutableStateOf<String?>(null) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var engineStatus by remember { mutableStateOf("INIT") }
    var externalNotice by remember { mutableStateOf<String?>(null) }
    var isFullscreen by remember { mutableStateOf(true) }
    var controlsVisible by remember { mutableStateOf(false) }
    var seekHudVisible by remember { mutableStateOf(false) }
    var seekHudTick by remember { mutableIntStateOf(0) }
    var channelListOpen by remember { mutableStateOf(false) }
    var historyListOpen by remember { mutableStateOf(false) }
    var pickerIndex by remember { mutableStateOf(0) }
    var historyIndex by remember { mutableIntStateOf(0) }
    var showChannelBanner by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableStateOf(0) }
    val pickerListState = rememberLazyListState()
    val historyListState = rememberLazyListState()
    val historyChannels = remember(uiState.source.history, uiState.source.channels) {
        ChannelHistory.recentLive(uiState.source.history, uiState.source.channels)
    }
    val pickerPreview = zapChannels.getOrNull(
        pickerIndex.coerceIn(0, (zapChannels.size - 1).coerceAtLeast(0)),
    )
    val playFocus = remember { FocusRequester() }
    val rootFocus = remember { FocusRequester() }
    val activity = remember(context) { context.findActivity() }
    var isInPip by remember { mutableStateOf(activity?.isInPictureInPictureMode == true) }

    val httpClient = remember(streamUrl, streamHeaders) {
        OkHttpClient.Builder()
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
    }
    val exoPlayer = remember(streamUrl, streamHeaders, httpClient) {
        JarvisLog.i(
            "PLAYER setup id=${channel.id} url=${PlayerUrls.maskStreamUrl(streamUrl)} " +
                "headers=${streamHeaders.keys.sorted()}"
        )
        val requestHeaders = buildMap {
            putAll(streamHeaders)
            if (keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                put("User-Agent", STREAM_USER_AGENT)
            }
            if (keys.none { it.equals("Accept-Encoding", ignoreCase = true) }) {
                put("Accept-Encoding", "identity")
            }
        }
        val dataSourceFactory = OkHttpDataSource.Factory(httpClient)
            .setDefaultRequestProperties(requestHeaders)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        ExoPlayer.Builder(context, mediaSourceFactory).build().apply {
            setMediaItem(MediaItem.fromUri(streamUrl))
            if (isResumable && savedPositionMs > 0L) {
                seekTo(savedPositionMs)
                JarvisLog.i("PLAYER resume seek id=${channel.id} savedMs=$savedPositionMs")
            }
            setPlayWhenReady(true)
            prepare()
        }
    }

    DisposableEffect(exoPlayer, httpClient) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                JarvisLog.i("PLAYER playing=$playing")
                isPlaying = playing
            }

            override fun onPlayWhenReadyChanged(playWhenReadyValue: Boolean, reason: Int) {
                isPlayWhenReady = playWhenReadyValue
                if (!playWhenReadyValue && !isInPip) {
                    controlsVisible = true
                    interactionTick += 1
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                engineStatus = when (playbackState) {
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_ENDED -> "ENDED"
                    else -> "UNKNOWN"
                }
                JarvisLog.i("PLAYER state=$engineStatus")
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    playbackError = null
                    val duration = exoPlayer.duration.takeIf { it > 0L } ?: 0L
                    durationMs = duration
                    JarvisLog.i("PLAYER ready durationMs=$durationMs")
                    if (isResumable && !resumeChecked) {
                        resumeChecked = true
                        if (savedPositionMs > 0L) {
                            val target = PlayerSeek.resumePosition(savedPositionMs, duration)
                            if (target != savedPositionMs) {
                                exoPlayer.seekTo(target)
                                positionMs = target
                                JarvisLog.i(
                                    "PLAYER resume reset id=${channel.id} savedMs=$savedPositionMs " +
                                        "targetMs=$target durationMs=$duration"
                                )
                            } else {
                                positionMs = target
                                resumeNotice = context.getString(R.string.player_resumed_from, PlayerSeek.formatTime(target))
                                JarvisLog.i(
                                    "PLAYER resume id=${channel.id} savedMs=$savedPositionMs " +
                                        "targetMs=$target durationMs=$duration"
                                )
                            }
                        }
                    }
                }
                if (playbackState == Player.STATE_ENDED && isResumable) {
                    viewModel.clearPlaybackPosition(channel.id)
                    JarvisLog.i("PLAYER ended clear position id=${channel.id}")
                }
                isPlaying = exoPlayer.isPlaying
            }

            override fun onPlayerError(error: PlaybackException) {
                engineStatus = "ERROR"
                val cause = error.cause
                val httpDetail = (cause as? HttpDataSource.InvalidResponseCodeException)?.let {
                    "http=${it.responseCode} headers=${it.headerFields.keys.sorted()}"
                }
                JarvisLog.e(
                    "PLAYER playback error code=${error.errorCodeName} " +
                        "cause=${cause?.message}${if (httpDetail != null) " $httpDetail" else ""}",
                    error,
                )
                val httpCode = (cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
                playbackError = if (httpCode != null) {
                    context.getString(R.string.player_playback_error_http, httpCode, error.errorCodeName)
                } else {
                    context.getString(R.string.player_playback_error, error.errorCodeName)
                }
            }
        }
        exoPlayer.addListener(listener)
        engineStatus = when (exoPlayer.playbackState) {
            Player.STATE_BUFFERING -> "BUFFERING"
            Player.STATE_READY -> "READY"
            Player.STATE_ENDED -> "ENDED"
            else -> "INIT"
        }
        isBuffering = exoPlayer.playbackState == Player.STATE_BUFFERING ||
            exoPlayer.playbackState == Player.STATE_IDLE
        isPlaying = exoPlayer.isPlaying
        isPlayWhenReady = exoPlayer.playWhenReady
        durationMs = exoPlayer.duration.takeIf { it > 0L } ?: 0L
        onDispose {
            if (isResumable) {
                val duration = exoPlayer.duration.takeIf { it > 0L } ?: durationMs
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                if (duration > 0L && pos >= duration - PlayerSeek.END_MARGIN_MS) {
                    viewModel.clearPlaybackPosition(channel.id)
                    JarvisLog.i("PLAYER position clear reason=dispose id=${channel.id} positionMs=$pos")
                } else {
                    PlayerSeek.saveablePosition(pos, duration)?.let { saveable ->
                        viewModel.savePlaybackPosition(channel.id, saveable)
                        JarvisLog.i(
                            "PLAYER position save reason=dispose id=${channel.id} positionMs=$saveable"
                        )
                    }
                }
            }
            JarvisLog.i("PLAYER release id=${channel.id}")
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            // Local lifecycle cleanup only; dispose after player release.
            httpClient.dispatcher.executorService.shutdown()
            httpClient.connectionPool.evictAll()
            httpClient.cache?.close()
        }
    }

    DisposableEffect(isFullscreen, activity, localView) {
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, localView) }
        if (isFullscreen) {
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(activity, lifecycleOwner) {
        val act = activity
        val observer = if (act != null) {
            isInPip = act.isInPictureInPictureMode
            LifecycleEventObserver { _, event ->
                if (
                    event == Lifecycle.Event.ON_START ||
                    event == Lifecycle.Event.ON_RESUME ||
                    event == Lifecycle.Event.ON_PAUSE ||
                    event == Lifecycle.Event.ON_STOP
                ) {
                    isInPip = act.isInPictureInPictureMode
                }
            }
        } else {
            null
        }
        if (observer != null) lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            if (observer != null) lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(isInPip) {
        if (isInPip) {
            channelListOpen = false
            historyListOpen = false
            controlsVisible = false
            seekHudVisible = false
        }
    }

    LaunchedEffect(controlsVisible) {
        if (controlsVisible) seekHudVisible = false
    }

    LaunchedEffect(seekHudVisible, seekHudTick) {
        if (seekHudVisible) {
            delay(3000)
            seekHudVisible = false
        }
    }

    LaunchedEffect(isPlaying, activity) {
        val act = activity ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !act.isInPictureInPictureMode) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .setAutoEnterEnabled(isPlaying)
                .build()
            runCatching { act.setPictureInPictureParams(params) }
        }
    }

    LaunchedEffect(isFullscreen, controlsVisible) {
        if (!isFullscreen || controlsVisible) {
            runCatching { playFocus.requestFocus() }
        } else {
            runCatching { rootFocus.requestFocus() }
        }
    }

    LaunchedEffect(isFullscreen, controlsVisible, playbackError, interactionTick, isPlayWhenReady) {
        if (isFullscreen && controlsVisible && playbackError == null && isPlayWhenReady) {
            delay(6000)
            controlsVisible = false
        }
    }

    LaunchedEffect(exoPlayer, controlsVisible, seekHudVisible) {
        if (!controlsVisible && !seekHudVisible) return@LaunchedEffect
        while (true) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val duration = exoPlayer.duration
            if (duration > 0L) durationMs = duration
            delay(500)
        }
    }

    LaunchedEffect(playbackError) {
        if (playbackError != null) controlsVisible = true
    }

    LaunchedEffect(Unit) {
        delay(4000)
        showChannelBanner = false
    }

    LaunchedEffect(channelListOpen, pickerIndex) {
        if (channelListOpen && zapChannels.isNotEmpty()) {
            val target = (pickerIndex.coerceIn(0, zapChannels.lastIndex) - 2).coerceAtLeast(0)
            pickerListState.scrollToItem(target)
        }
    }
    LaunchedEffect(channelListOpen, pickerPreview?.id) {
        if (channelListOpen) pickerPreview?.let { viewModel.ensureEpg(it) }
    }
    LaunchedEffect(historyListOpen, historyIndex, historyChannels.size) {
        if (historyListOpen && historyChannels.isNotEmpty()) {
            val target = (historyIndex.coerceIn(0, historyChannels.lastIndex) - 2).coerceAtLeast(0)
            historyListState.scrollToItem(target)
        }
    }
    LaunchedEffect(channel.id) {
        if (channel.kind == ChannelKind.LIVE) viewModel.ensureEpg(channel)
    }

    BackHandler(enabled = channelListOpen || historyListOpen) {
        if (channelListOpen) {
            JarvisLog.i("PLAYER channel list close")
            channelListOpen = false
        } else {
            JarvisLog.i("PLAYER history close")
            historyListOpen = false
        }
    }

    fun saveCurrentPosition(reason: String) {
        if (!isResumable) return
        val duration = exoPlayer.duration.takeIf { it > 0L } ?: durationMs
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        if (duration > 0L && pos >= duration - PlayerSeek.END_MARGIN_MS) {
            viewModel.clearPlaybackPosition(channel.id)
            JarvisLog.i("PLAYER position clear reason=$reason id=${channel.id} positionMs=$pos")
            return
        }
        val saveable = PlayerSeek.saveablePosition(pos, duration) ?: return
        viewModel.savePlaybackPosition(channel.id, saveable)
        JarvisLog.i(
            "PLAYER position save reason=$reason id=${channel.id} " +
                "positionMs=$saveable durationMs=$duration"
        )
    }

    fun togglePlayPause() {
        JarvisLog.i("PLAYER toggle playPause (playWhenReady=${exoPlayer.playWhenReady})")
        if (exoPlayer.playWhenReady) {
            exoPlayer.pause()
            saveCurrentPosition("pause")
        } else {
            exoPlayer.play()
        }
    }

    fun seekBy(deltaMs: Long) {
        val current = exoPlayer.currentPosition.coerceAtLeast(0L)
        val base = if ((controlsVisible || seekHudVisible) && positionMs > 0L) positionMs else current
        val duration = exoPlayer.duration.takeIf { it > 0L } ?: 0L
        val target = PlayerSeek.seekTarget(base, deltaMs, duration)
        exoPlayer.seekTo(target)
        positionMs = target
        if (controlsVisible) {
            interactionTick += 1
        } else {
            seekHudVisible = true
            seekHudTick += 1
        }
        JarvisLog.i(
            "PLAYER seek deltaMs=$deltaMs fromMs=$base toMs=$target durationMs=$duration"
        )
        saveCurrentPosition("seek")
    }

    fun seekToFraction(fraction: Float) {
        val duration = exoPlayer.duration.takeIf { it > 0L } ?: 0L
        if (duration <= 0L) return
        val current = exoPlayer.currentPosition.coerceAtLeast(0L)
        val target = PlayerSeek.positionAt(fraction, duration)
        exoPlayer.seekTo(target)
        positionMs = target
        controlsVisible = true
        interactionTick += 1
        JarvisLog.i(
            "PLAYER seek bar fromMs=$current toMs=$target durationMs=$duration " +
                "permille=${(fraction.coerceIn(0f, 1f) * 1000).toInt()}"
        )
        saveCurrentPosition("bar")
    }

    LaunchedEffect(exoPlayer, isPlaying, isResumable) {
        if (!isResumable) return@LaunchedEffect
        while (true) {
            delay(5000)
            if (exoPlayer.isPlaying) saveCurrentPosition("tick")
        }
    }

    LaunchedEffect(resumeNotice) {
        if (resumeNotice != null) {
            delay(4000)
            resumeNotice = null
        }
    }

    fun openChannelList() {
        if (zapChannels.isEmpty()) return
        val currentIndex = zapChannels.indexOfFirst { it.id == channel.id }
        pickerIndex = if (currentIndex >= 0) currentIndex else 0
        controlsVisible = false
        historyListOpen = false
        channelListOpen = true
        interactionTick += 1
        JarvisLog.i("PLAYER channel list open channels=${zapChannels.size} index=$pickerIndex")
    }

    fun openHistoryList() {
        if (channel.kind != ChannelKind.LIVE) return
        val currentIndex = historyChannels.indexOfFirst { it.id == channel.id }
        historyIndex = if (currentIndex >= 0) currentIndex else 0
        channelListOpen = false
        controlsVisible = false
        seekHudVisible = false
        historyListOpen = true
        interactionTick += 1
        JarvisLog.i("PLAYER history open channels=${historyChannels.size} index=$historyIndex")
    }

    fun closeHistoryList() {
        if (!historyListOpen) return
        historyListOpen = false
        JarvisLog.i("PLAYER history close")
    }

    fun selectChannel(target: Channel) {
        JarvisLog.i("PLAYER channel select id=${target.id} name=${target.name.take(80)}")
        channelListOpen = false
        historyListOpen = false
        controlsVisible = false
        if (target.id != channel.id) {
            viewModel.playChannel(target)
        }
    }

    fun zapBy(delta: Int) {
        if (zapChannels.size <= 1) return
        val currentIndex = zapChannels.indexOfFirst { it.id == channel.id }
        val base = if (currentIndex >= 0) currentIndex else 0
        val next = PlayerChannels.stepIndex(base, delta, zapChannels.size)
        val target = zapChannels.getOrNull(next) ?: return
        if (target.id != channel.id) {
            JarvisLog.i("PLAYER zap delta=$delta from=${channel.id} to=${target.id}")
            selectChannel(target)
        }
    }

    fun reloadStream() {
        JarvisLog.i("PLAYER reload id=${channel.id}")
        playbackError = null
        exoPlayer.seekTo(0)
        exoPlayer.prepare()
        exoPlayer.play()
    }

    fun launchExternal(useVlc: Boolean) {
        JarvisLog.i("PLAYER launchExternal useVlc=$useVlc id=${channel.id}")
        externalNotice = null
        val wasPlaying = exoPlayer.playWhenReady
        if (wasPlaying) {
            JarvisLog.i("PLAYER pause internal before external id=${channel.id}")
            exoPlayer.pause()
        }
        val launched = if (useVlc) {
            ExternalPlayer.openInVlc(context, streamUrl, channel.name)
        } else {
            ExternalPlayer.openChooser(context, streamUrl)
        }
        if (!launched) {
            externalNotice = context.getString(R.string.player_no_external_player)
            if (wasPlaying) exoPlayer.play()
        }
    }

    fun enterPip() {
        val act = activity
        if (act == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            externalNotice = context.getString(R.string.player_pip_requires_android8)
            controlsVisible = true
            return
        }
        if (act.isInPictureInPictureMode) return
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(isPlaying)
        }
        val entered = runCatching {
            act.enterPictureInPictureMode(builder.build())
        }.getOrDefault(false)
        JarvisLog.i("PLAYER enter PiP id=${channel.id} entered=$entered")
        if (entered) {
            isInPip = true
            channelListOpen = false
            historyListOpen = false
            controlsVisible = false
        } else {
            externalNotice = context.getString(R.string.player_pip_unavailable)
            controlsVisible = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isFullscreen || isInPip) Color.Black else JarvisColors.bg)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                val keyCode = native.keyCode
                val action = native.action
                val isCenterKey = keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                    keyCode == KeyEvent.KEYCODE_ENTER ||
                    keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                val isLeft = keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                val isRight = keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                val isUp = keyCode == KeyEvent.KEYCODE_DPAD_UP
                val isDown = keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                val isBackKey = keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE

                if (!isInPip && isFullscreen && channelListOpen) {
                    if (action == KeyEvent.ACTION_DOWN) {
                        when {
                            isUp -> {
                                if (zapChannels.isNotEmpty()) {
                                    pickerIndex = PlayerChannels.stepIndex(
                                        pickerIndex,
                                        -1,
                                        zapChannels.size,
                                    )
                                    interactionTick += 1
                                }
                            }

                            isDown -> {
                                if (zapChannels.isNotEmpty()) {
                                    pickerIndex = PlayerChannels.stepIndex(
                                        pickerIndex,
                                        1,
                                        zapChannels.size,
                                    )
                                    interactionTick += 1
                                }
                            }

                            isCenterKey -> {
                                if (native.repeatCount == 0) {
                                    zapChannels.getOrNull(pickerIndex)?.let { selectChannel(it) }
                                }
                            }

                            isLeft || isRight -> {
                                JarvisLog.i("PLAYER channel list close")
                                channelListOpen = false
                            }
                        }
                    } else if (action == KeyEvent.ACTION_UP && isBackKey) {
                        JarvisLog.i("PLAYER channel list close")
                        channelListOpen = false
                    }
                    return@onPreviewKeyEvent true
                }

                if (!isInPip && isFullscreen && historyListOpen) {
                    if (action == KeyEvent.ACTION_DOWN) {
                        when {
                            isUp -> {
                                if (historyChannels.isNotEmpty()) {
                                    historyIndex = PlayerChannels.stepIndex(
                                        historyIndex,
                                        -1,
                                        historyChannels.size,
                                    )
                                }
                            }

                            isDown -> {
                                if (historyChannels.isNotEmpty()) {
                                    historyIndex = PlayerChannels.stepIndex(
                                        historyIndex,
                                        1,
                                        historyChannels.size,
                                    )
                                }
                            }

                            isCenterKey -> {
                                if (native.repeatCount == 0) {
                                    historyChannels.getOrNull(historyIndex)?.let { selectChannel(it) }
                                }
                            }

                            isLeft || isRight -> closeHistoryList()
                        }
                    } else if (action == KeyEvent.ACTION_UP && isBackKey) {
                        closeHistoryList()
                    }
                    return@onPreviewKeyEvent true
                }

                if (!isInPip && isFullscreen && !controlsVisible && seekHudVisible && isBackKey) {
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                        seekHudVisible = false
                    }
                    return@onPreviewKeyEvent true
                }

                if (isBackKey) {
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                        JarvisLog.i("UI player back id=${channel.id}")
                        onBack()
                    }
                    return@onPreviewKeyEvent true
                }

                if (!isInPip && action == KeyEvent.ACTION_DOWN && isFullscreen && controlsVisible) {
                    interactionTick += 1
                }
                if (!isInPip && isFullscreen && !controlsVisible && isCenterKey) {
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                        interactionTick += 1
                        if (seekHudVisible) {
                            controlsVisible = true
                        } else {
                            seekHudVisible = true
                            seekHudTick += 1
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                if (!isInPip && isFullscreen && !controlsVisible && seekHudVisible &&
                    action == KeyEvent.ACTION_DOWN
                ) {
                    when {
                        isLeft -> {
                            if (native.repeatCount == 0) seekBy(-PlayerSeek.STEP_MS)
                            return@onPreviewKeyEvent true
                        }

                        isRight -> {
                            if (native.repeatCount == 0) seekBy(PlayerSeek.STEP_MS)
                            return@onPreviewKeyEvent true
                        }
                    }
                }
                if (!isInPip && isFullscreen && !controlsVisible && action == KeyEvent.ACTION_DOWN) {
                    when {
                        isLeft -> {
                            openChannelList()
                            return@onPreviewKeyEvent true
                        }

                        isUp -> {
                            if (native.repeatCount == 0) zapBy(-1)
                            return@onPreviewKeyEvent true
                        }

                        isDown -> {
                            if (native.repeatCount == 0) zapBy(1)
                            return@onPreviewKeyEvent true
                        }

                        isRight -> {
                            openHistoryList()
                            return@onPreviewKeyEvent true
                        }
                    }
                }
                val isRewindKey = keyCode == KeyEvent.KEYCODE_MEDIA_REWIND ||
                    keyCode == KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD
                val isForwardKey = keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD ||
                    keyCode == KeyEvent.KEYCODE_MEDIA_STEP_FORWARD
                if (!isInPip && action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) {
                    when {
                        isRewindKey -> {
                            seekBy(-PlayerSeek.STEP_MS)
                            return@onPreviewKeyEvent true
                        }

                        isForwardKey -> {
                            seekBy(PlayerSeek.STEP_MS)
                            return@onPreviewKeyEvent true
                        }
                    }
                }
                val isMediaKey = keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                    keyCode == KeyEvent.KEYCODE_MEDIA_PLAY ||
                    keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE
                if (!isMediaKey) return@onPreviewKeyEvent false
                if (action == KeyEvent.ACTION_DOWN) {
                    when (keyCode) {
                        KeyEvent.KEYCODE_MEDIA_PLAY -> exoPlayer.play()
                        KeyEvent.KEYCODE_MEDIA_PAUSE -> exoPlayer.pause()
                        else -> if (native.repeatCount == 0) togglePlayPause()
                    }
                }
                true
            },
    ) {
        if (isFullscreen || isInPip) {
            PlayerVideoSurface(exoPlayer = exoPlayer, modifier = Modifier.fillMaxSize())
            if (!isInPip) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = {
                            if (channelListOpen || historyListOpen) {
                                channelListOpen = false
                                historyListOpen = false
                            } else {
                                interactionTick += 1
                                controlsVisible = !controlsVisible
                            }
                        })
                    },
            )
            PlayerStatusOverlay(
                playbackError = playbackError,
                isBuffering = isBuffering,
                modifier = Modifier.fillMaxSize(),
            )
            resumeNotice?.takeIf { !seekHudVisible }?.let { notice ->
                Text(
                    text = notice,
                    color = JarvisColors.bg,
                    fontFamily = JarvisFontFamily,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 16.dp)
                        .background(JarvisColors.accent, RoundedCornerShape(4.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            if (seekHudVisible && !controlsVisible && !channelListOpen && !historyListOpen) {
                PlayerSeekHud(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(start = 48.dp, end = 110.dp)
                        .padding(top = 20.dp),
                )
            }
            if (!controlsVisible && !channelListOpen && !historyListOpen) {
                ClockBadge(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp),
                    color = JarvisColors.text,
                )
            }
            if (showChannelBanner && !controlsVisible && !channelListOpen && !historyListOpen && !seekHudVisible) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp)
                        .background(JarvisColors.bg.copy(alpha = 0.72f), RoundedCornerShape(6.dp))
                        .border(
                            1.dp,
                            JarvisColors.accent.copy(alpha = 0.6f),
                            RoundedCornerShape(6.dp),
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = channel.name,
                        color = JarvisColors.accent,
                        fontFamily = JarvisFontFamily,
                        fontSize = 14.sp,
                        letterSpacing = 1.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${(channel.group?.takeIf { it.isNotBlank() } ?: uncategorizedLabel).uppercase()} · ${channel.kind.name.uppercase()}",
                        color = JarvisColors.textDim,
                        fontFamily = JarvisFontFamily,
                        fontSize = 10.sp,
                        letterSpacing = 1.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = when {
                            isSeriesEpisode -> stringResource(R.string.player_hint_episodes)
                            channel.kind == ChannelKind.LIVE ->
                                stringResource(R.string.player_hint_live)

                            else -> stringResource(R.string.player_hint_default)
                        },
                        color = JarvisColors.textDim,
                        fontFamily = JarvisFontFamily,
                        fontSize = 9.sp,
                        letterSpacing = 0.8.sp,
                    )
                }
            }
            if (controlsVisible) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth(),
                ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(JarvisColors.bg.copy(alpha = 0.78f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HudButton(
                        label = "←",
                        onClick = onBack,
                        compact = true,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = channel.name,
                            color = JarvisColors.accent,
                            fontFamily = JarvisFontFamily,
                            fontSize = 15.sp,
                            letterSpacing = 1.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${(channel.group?.takeIf { it.isNotBlank() } ?: uncategorizedLabel).uppercase()} · ${channel.kind.name.uppercase()}",
                            color = JarvisColors.textDim,
                            fontFamily = JarvisFontFamily,
                            fontSize = 10.sp,
                            letterSpacing = 1.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    ClockBadge(compact = true, color = JarvisColors.text)
                    Spacer(modifier = Modifier.width(8.dp))
                    HudButton(
                        label = if (isFavorite) "★ FAV" else "☆ FAV",
                        onClick = { viewModel.toggleFavorite(channel.id) },
                        accentColor = if (isFavorite) JarvisColors.amber else JarvisColors.accent,
                        compact = true,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    HudButton(
                        label = "PIP",
                        onClick = { enterPip() },
                        compact = true,
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(JarvisColors.bg.copy(alpha = 0.78f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    externalNotice?.let { notice ->
                        Text(
                            text = notice,
                            color = JarvisColors.amber,
                            fontFamily = JarvisFontFamily,
                            fontSize = 10.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, JarvisColors.amber, RoundedCornerShape(4.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                    PlayerSeekRow(
                        positionMs = positionMs,
                        durationMs = durationMs,
                        onSeekBy = { delta -> seekBy(delta) },
                        onSeekToFraction = { fraction -> seekToFraction(fraction) },
                        onTogglePlayPause = { togglePlayPause() },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HoldSeekButton(
                            label = "-10s",
                            onStep = { seekBy(-PlayerSeek.STEP_MS) },
                            compact = true,
                        )
                        HudButton(
                            label = if (isPlayWhenReady) stringResource(R.string.player_pause) else stringResource(R.string.player_play),
                            onClick = { togglePlayPause() },
                            modifier = Modifier.focusRequester(playFocus),
                            primary = true,
                        )
                        HoldSeekButton(
                            label = "+10s",
                            onStep = { seekBy(PlayerSeek.STEP_MS) },
                            compact = true,
                        )
                        HudButton(
                            label = stringResource(R.string.player_reload),
                            onClick = { reloadStream() },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HudButton(
                            label = stringResource(R.string.player_normal),
                            onClick = {
                                isFullscreen = false
                                controlsVisible = true
                            },
                        )
                        HudButton(
                            label = "VLC",
                            onClick = { launchExternal(useVlc = true) },
                        )
                        HudButton(
                            label = stringResource(R.string.player_other_players),
                            onClick = { launchExternal(useVlc = false) },
                        )
                        HudButton(
                            label = if (isSeriesEpisode) stringResource(R.string.player_episodes) else stringResource(R.string.player_channels),
                            onClick = { openChannelList() },
                            compact = true,
                        )
                    }
                }
                }
            }
            if (channelListOpen) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(Color.Black.copy(alpha = 0.55f)),
                )
                ChannelPickerPanel(
                    channels = zapChannels,
                    selectedIndex = pickerIndex,
                    currentChannelId = channel.id,
                    listState = pickerListState,
                    seasonNumber = channel.seasonNumber.takeIf { isSeriesEpisode },
                    epg = uiState.epg,
                    onSelect = { selectChannel(it) },
                    modifier = Modifier.align(Alignment.CenterStart),
                )
            }
            if (historyListOpen) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(Color.Black.copy(alpha = 0.55f)),
                )
                HistoryPanel(
                    channels = historyChannels,
                    selectedIndex = historyIndex,
                    currentChannelId = channel.id,
                    listState = historyListState,
                    onSelect = { selectChannel(it) },
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
            }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(JarvisColors.bgPanel)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HudButton(
                        label = "←",
                        onClick = onBack,
                        compact = true,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = channel.name,
                            color = JarvisColors.accent,
                            fontFamily = JarvisFontFamily,
                            fontSize = 15.sp,
                            letterSpacing = 1.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${(channel.group?.takeIf { it.isNotBlank() } ?: uncategorizedLabel).uppercase()} · ${channel.kind.name.uppercase()}",
                            color = JarvisColors.textDim,
                            fontFamily = JarvisFontFamily,
                            fontSize = 10.sp,
                            letterSpacing = 1.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    ClockBadge(compact = true, color = JarvisColors.text)
                    Spacer(modifier = Modifier.width(8.dp))
                    HudButton(
                        label = if (isFavorite) "★ FAV" else "☆ FAV",
                        onClick = { viewModel.toggleFavorite(channel.id) },
                        accentColor = if (isFavorite) JarvisColors.amber else JarvisColors.accent,
                        compact = true,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    HudButton(
                        label = "PIP",
                        onClick = { enterPip() },
                        compact = true,
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color.Black),
                ) {
                    PlayerVideoSurface(exoPlayer = exoPlayer, modifier = Modifier.fillMaxSize())
                    PlayerStatusOverlay(
                        playbackError = playbackError,
                        isBuffering = isBuffering,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HudRow(
                        label = stringResource(R.string.player_engine),
                        value = when (engineStatus) {
                            "BUFFERING" -> stringResource(R.string.player_engine_buffering)
                            "READY" -> stringResource(R.string.player_engine_ready)
                            "ENDED" -> stringResource(R.string.player_engine_ended)
                            "ERROR" -> stringResource(R.string.player_engine_error)
                            "IDLE" -> stringResource(R.string.player_engine_idle)
                            "INIT" -> stringResource(R.string.player_engine_init)
                            else -> stringResource(R.string.player_engine_unknown)
                        },
                    )
                    HudRow(label = stringResource(R.string.player_kind_label), value = channel.kind.name.uppercase())
                    HudRow(label = "URL", value = PlayerUrls.maskStreamUrl(streamUrl))
                }

                externalNotice?.let { notice ->
                    Text(
                        text = notice,
                        color = JarvisColors.amber,
                        fontFamily = JarvisFontFamily,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .border(1.dp, JarvisColors.amber, RoundedCornerShape(4.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlayerSeekRow(
                        positionMs = positionMs,
                        durationMs = durationMs,
                        onSeekBy = { delta -> seekBy(delta) },
                        onSeekToFraction = { fraction -> seekToFraction(fraction) },
                        onTogglePlayPause = { togglePlayPause() },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HoldSeekButton(
                            label = "-10s",
                            onStep = { seekBy(-PlayerSeek.STEP_MS) },
                            compact = true,
                        )
                        HudButton(
                            label = if (isPlayWhenReady) stringResource(R.string.player_pause) else stringResource(R.string.player_play),
                            onClick = { togglePlayPause() },
                            modifier = Modifier.focusRequester(playFocus),
                            primary = true,
                        )
                        HoldSeekButton(
                            label = "+10s",
                            onStep = { seekBy(PlayerSeek.STEP_MS) },
                            compact = true,
                        )
                        HudButton(
                            label = stringResource(R.string.player_reload),
                            onClick = { reloadStream() },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HudButton(
                            label = "VLC",
                            onClick = { launchExternal(useVlc = true) },
                        )
                        HudButton(
                            label = stringResource(R.string.player_other_players),
                            onClick = { launchExternal(useVlc = false) },
                        )
                        HudButton(
                            label = stringResource(R.string.player_fullscreen),
                            onClick = {
                                isFullscreen = true
                                controlsVisible = true
                                interactionTick += 1
                            },
                            compact = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerSeekHud(
    positionMs: Long,
    durationMs: Long,
    modifier: Modifier = Modifier,
) {
    val fraction = PlayerSeek.progress(positionMs, durationMs)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(JarvisColors.bg.copy(alpha = 0.72f), RoundedCornerShape(6.dp))
            .border(
                1.dp,
                JarvisColors.accent.copy(alpha = 0.55f),
                RoundedCornerShape(6.dp),
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = PlayerSeek.formatTime(positionMs),
            color = JarvisColors.accent,
            fontFamily = JarvisFontFamily,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(4.dp)
                .background(JarvisColors.border),
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(4.dp)
                        .background(JarvisColors.accent),
                )
            }
        }
        Text(
            text = if (durationMs > 0L) PlayerSeek.formatTime(durationMs) else "--:--",
            color = JarvisColors.textDim,
            fontFamily = JarvisFontFamily,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp,
        )
    }
}

@Composable
private fun PlayerSeekRow(
    positionMs: Long,
    durationMs: Long,
    onSeekBy: (Long) -> Unit,
    onSeekToFraction: (Float) -> Unit,
    onTogglePlayPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val centerGate = remember { CenterKeyGate() }
    val fraction = PlayerSeek.progress(positionMs, durationMs)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) centerGate.reset()
            }
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                when (native.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (native.action == KeyEvent.ACTION_DOWN) onSeekBy(-PlayerSeek.STEP_MS)
                        true
                    }

                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (native.action == KeyEvent.ACTION_DOWN) onSeekBy(PlayerSeek.STEP_MS)
                        true
                    }

                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        when (native.action) {
                            KeyEvent.ACTION_DOWN -> {
                                centerGate.onKeyEvent(KeyEvent.ACTION_DOWN, native.repeatCount)
                                true
                            }

                            KeyEvent.ACTION_UP -> {
                                if (centerGate.onKeyEvent(KeyEvent.ACTION_UP)) onTogglePlayPause()
                                true
                            }

                            else -> false
                        }
                    }

                    else -> false
                }
            }
            .focusable()
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    if (durationMs > 0L && size.width > 0) {
                        onSeekToFraction(offset.x / size.width.toFloat())
                    }
                }
            }
            .pointerInput(durationMs) {
                var lastFraction: Float? = null
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        if (durationMs > 0L && size.width > 0) {
                            lastFraction = offset.x / size.width.toFloat()
                        }
                    },
                    onHorizontalDrag = { change, _ ->
                        if (durationMs > 0L && size.width > 0) {
                            lastFraction = change.position.x / size.width.toFloat()
                        }
                        change.consume()
                    },
                    onDragEnd = {
                        lastFraction?.let(onSeekToFraction)
                        lastFraction = null
                    },
                    onDragCancel = { lastFraction = null },
                )
            }
            .border(
                width = if (focused) 1.dp else 0.dp,
                color = if (focused) JarvisColors.accent else Color.Transparent,
                shape = RoundedCornerShape(6.dp),
            )
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = PlayerSeek.formatTime(positionMs),
            color = if (focused) JarvisColors.accent else JarvisColors.accentDim,
            fontFamily = JarvisFontFamily,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(if (focused) 8.dp else 4.dp)
                .background(JarvisColors.border),
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(if (focused) 8.dp else 4.dp)
                        .background(JarvisColors.accent),
                )
            }
        }
        Text(
            text = if (durationMs > 0L) PlayerSeek.formatTime(durationMs) else "--:--",
            color = if (focused) JarvisColors.accent else JarvisColors.textDim,
            fontFamily = JarvisFontFamily,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp,
        )
    }
}

@Composable
private fun ChannelPickerPanel(
    channels: List<Channel>,
    selectedIndex: Int,
    currentChannelId: String?,
    listState: LazyListState,
    seasonNumber: Int? = null,
    epg: EpgState = EpgState(),
    onSelect: (Channel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val previewChannel = channels.getOrNull(
        selectedIndex.coerceIn(0, (channels.size - 1).coerceAtLeast(0)),
    )
    val previewPrograms = epg.programsFor(previewChannel)
    val previewLoading = epg.isLoadingFor(previewChannel)
    val now = rememberClockMillis()
    val uncategorizedLabel = stringResource(R.string.player_uncategorized)
    val nowLabel = stringResource(R.string.player_now)
    val seasonEpisodeFormat = stringResource(R.string.player_season_episode)
    val nowPlayingFullLabel = stringResource(R.string.player_now_playing_full)
    val noEpgInfoLabel = stringResource(R.string.player_no_epg_info)
    Row(
        modifier = modifier
            .fillMaxHeight()
            .widthIn(max = 860.dp)
            .fillMaxWidth(0.94f)
            .background(JarvisColors.bgPanel)
            .border(1.dp, JarvisColors.accent.copy(alpha = 0.7f)),
    ) {
        Column(
            modifier = Modifier
                .weight(1.45f)
                .fillMaxHeight()
                .padding(vertical = 12.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp)) {
                Text(
                    text = if (seasonNumber != null) stringResource(R.string.player_season_number, seasonNumber ?: 0) else stringResource(R.string.player_channels),
                    color = JarvisColors.accent,
                    fontFamily = JarvisFontFamily,
                    fontSize = 16.sp,
                    letterSpacing = 2.sp,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (seasonNumber != null) {
                        stringResource(R.string.player_picker_episodes_hint, channels.size)
                    } else {
                        stringResource(R.string.player_picker_channels_hint, channels.size)
                    },
                    color = JarvisColors.textDim,
                    fontFamily = JarvisFontFamily,
                    fontSize = 10.sp,
                    letterSpacing = 0.5.sp,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(JarvisColors.border),
            )
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 6.dp),
            ) {
                itemsIndexed(channels, key = { _, item -> item.id }) { index, item ->
                    val selected = index == selectedIndex
                    val current = item.id == currentChannelId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (selected) {
                                    JarvisColors.accent.copy(alpha = 0.20f)
                                } else {
                                    Color.Transparent
                                },
                            )
                            .border(
                                1.dp,
                                if (selected) JarvisColors.accent else Color.Transparent,
                                RoundedCornerShape(6.dp),
                            )
                            .clickable { onSelect(item) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = (index + 1).toString().padStart(3, '0'),
                            color = if (selected) JarvisColors.accent else JarvisColors.accentDim,
                            fontFamily = JarvisFontFamily,
                            fontSize = 10.sp,
                            modifier = Modifier.width(38.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                color = if (selected) JarvisColors.accent else JarvisColors.text,
                                fontFamily = JarvisFontFamily,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (item.episodeNumber != null) {
                                    String.format(seasonEpisodeFormat, item.seasonNumber ?: seasonNumber ?: 1, item.episodeNumber ?: 0)
                                } else {
                                    item.group?.trim()?.takeIf { it.isNotBlank() } ?: uncategorizedLabel
                                },
                                color = JarvisColors.textDim,
                                fontFamily = JarvisFontFamily,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (current) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = nowLabel,
                                color = JarvisColors.amber,
                                fontFamily = JarvisFontFamily,
                                fontSize = 9.sp,
                                letterSpacing = 1.sp,
                            )
                        }
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(JarvisColors.border),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (seasonNumber != null) stringResource(R.string.player_episode_label) else stringResource(R.string.player_program_label),
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 13.sp,
                letterSpacing = 1.5.sp,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(JarvisColors.bgElevated)
                    .border(1.dp, JarvisColors.border, RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = TvGuideState.formatClock(now),
                        color = JarvisColors.accent,
                        fontFamily = JarvisFontFamily,
                        fontSize = 14.sp,
                        letterSpacing = 1.sp,
                    )
                    Text(
                        text = TvGuideState.formatGuideDate(now),
                        color = JarvisColors.textDim,
                        fontFamily = JarvisFontFamily,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "LIVE",
                    color = JarvisColors.amber,
                    fontFamily = JarvisFontFamily,
                    fontSize = 9.sp,
                    letterSpacing = 1.sp,
                )
            }
            previewChannel?.let { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(JarvisColors.bg),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!item.logo.isNullOrBlank()) {
                            SubcomposeAsyncImage(
                                model = item.logo,
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(4.dp),
                                loading = { TvGlyph(Modifier.size(20.dp)) },
                                error = { TvGlyph(Modifier.size(20.dp)) },
                            )
                        } else {
                            TvGlyph(Modifier.size(22.dp))
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            color = JarvisColors.text,
                            fontFamily = JarvisFontFamily,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (item.episodeNumber != null) {
                                String.format(seasonEpisodeFormat, item.seasonNumber ?: seasonNumber ?: 1, item.episodeNumber ?: 0)
                            } else {
                                item.group?.trim()?.takeIf { it.isNotBlank() } ?: uncategorizedLabel
                            },
                            color = JarvisColors.textDim,
                            fontFamily = JarvisFontFamily,
                            fontSize = 9.sp,
                            letterSpacing = 0.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(JarvisColors.border),
                )
                Text(
                    text = "EPG",
                    color = JarvisColors.accentDim,
                    fontFamily = JarvisFontFamily,
                    fontSize = 11.sp,
                    letterSpacing = 1.5.sp,
                )
                Text(
                    text = TvGuideState.epgCellText(item, previewPrograms, now, previewLoading),
                    color = JarvisColors.text,
                    fontFamily = JarvisFontFamily,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val currentDescription = TvGuideState.currentProgram(previewPrograms, now)
                    ?.description
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                if (currentDescription != null) {
                    Text(
                        text = currentDescription,
                        color = JarvisColors.textDim,
                        fontFamily = JarvisFontFamily,
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TvGuideState.epgNextText(previewPrograms, now)?.let { nextText ->
                    Text(
                        text = nextText,
                        color = JarvisColors.accentDim,
                        fontFamily = JarvisFontFamily,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.id == currentChannelId) {
                    Text(
                        text = nowPlayingFullLabel,
                        color = JarvisColors.amber,
                        fontFamily = JarvisFontFamily,
                        fontSize = 9.sp,
                        letterSpacing = 0.5.sp,
                    )
                } else if (previewPrograms.isEmpty() && !previewLoading) {
                    Text(
                        text = noEpgInfoLabel,
                        color = JarvisColors.textMuted,
                        fontFamily = JarvisFontFamily,
                        fontSize = 9.sp,
                        lineHeight = 13.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerVideoSurface(exoPlayer: ExoPlayer, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { viewContext ->
            PlayerView(viewContext).apply {
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                useController = false
                player = exoPlayer
            }
        },
        update = { view ->
            view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            view.useController = false
            view.player = exoPlayer
        },
        modifier = modifier,
    )
}

@Composable
private fun PlayerStatusOverlay(
    playbackError: String?,
    isBuffering: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        if (playbackError != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.player_stream_failed),
                    color = JarvisColors.red,
                    fontFamily = JarvisFontFamily,
                    fontSize = 14.sp,
                    letterSpacing = 2.sp,
                )
                Text(
                    text = playbackError,
                    color = JarvisColors.textDim,
                    fontFamily = JarvisFontFamily,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.player_stream_failed_hint),
                    color = JarvisColors.textDim,
                    fontFamily = JarvisFontFamily,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                )
            }
        } else if (isBuffering) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp)
                    .background(JarvisColors.bg.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                    .border(1.dp, JarvisColors.accent, RoundedCornerShape(4.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(
                    color = JarvisColors.accent,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = stringResource(R.string.player_buffering_stream),
                    color = JarvisColors.accent,
                    fontFamily = JarvisFontFamily,
                    fontSize = 10.sp,
                    letterSpacing = 1.5.sp,
                )
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

@Composable
private fun HudRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = JarvisColors.accentDim,
            fontFamily = JarvisFontFamily,
            fontSize = 10.sp,
            letterSpacing = 1.5.sp,
            modifier = Modifier.width(70.dp),
        )
        Text(
            text = value,
            color = JarvisColors.text,
            fontFamily = JarvisFontFamily,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun HoldSeekButton(
    label: String,
    onStep: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var holdJob by remember { mutableStateOf<Job?>(null) }
    val currentOnStep by rememberUpdatedState(onStep)

    fun stopHold() {
        holdJob?.cancel()
        holdJob = null
        pressed = false
    }

    fun startHold() {
        stopHold()
        pressed = true
        currentOnStep()
        holdJob = scope.launch {
            delay(PlayerSeek.HOLD_START_DELAY_MS)
            while (isActive) {
                currentOnStep()
                delay(PlayerSeek.HOLD_REPEAT_MS)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { holdJob?.cancel() }
    }

    val containerColor = when {
        pressed -> JarvisColors.borderActive
        focused -> JarvisColors.bgElevated
        else -> JarvisColors.bgPanel
    }
    val contentColor = if (focused || pressed) JarvisColors.borderActive else JarvisColors.accent
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(containerColor)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) JarvisColors.borderActive else JarvisColors.border,
                shape = RoundedCornerShape(6.dp),
            )
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) stopHold()
            }
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                val isCenterKey = native.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                    native.keyCode == KeyEvent.KEYCODE_ENTER ||
                    native.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                if (!isCenterKey) return@onPreviewKeyEvent false
                when (native.action) {
                    KeyEvent.ACTION_DOWN -> {
                        if (native.repeatCount == 0) startHold()
                        true
                    }

                    KeyEvent.ACTION_UP -> {
                        stopHold()
                        true
                    }

                    else -> false
                }
            }
            .focusable()
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        startHold()
                        tryAwaitRelease()
                        stopHold()
                    },
                )
            }
            .padding(
                if (compact) {
                    PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                } else {
                    PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = contentColor,
            fontFamily = JarvisFontFamily,
            fontSize = 11.sp,
            letterSpacing = 1.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun HudButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    accentColor: Color = JarvisColors.accent,
    compact: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val centerKeyGate = remember { CenterKeyGate() }
    val containerColor = when {
        primary && focused -> JarvisColors.borderActive
        primary -> JarvisColors.accent
        focused -> JarvisColors.bgElevated
        else -> JarvisColors.bgPanel
    }
    val contentColor = when {
        primary -> JarvisColors.bg
        focused -> JarvisColors.borderActive
        else -> accentColor
    }
    Button(
        onClick = onClick,
        modifier = modifier
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) centerKeyGate.reset()
            }
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                val isCenterKey = native.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                    native.keyCode == KeyEvent.KEYCODE_ENTER ||
                    native.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                if (!isCenterKey) return@onPreviewKeyEvent false
                when (native.action) {
                    KeyEvent.ACTION_DOWN -> {
                        centerKeyGate.onKeyEvent(KeyEvent.ACTION_DOWN, native.repeatCount)
                        true
                    }
                    KeyEvent.ACTION_UP -> {
                        if (centerKeyGate.onKeyEvent(KeyEvent.ACTION_UP)) onClick()
                        true
                    }
                    else -> false
                }
            }
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) JarvisColors.borderActive else JarvisColors.border,
                shape = RoundedCornerShape(6.dp),
            ),
        shape = RoundedCornerShape(6.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        contentPadding = if (compact) {
            PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        } else {
            PaddingValues(horizontal = 16.dp, vertical = 10.dp)
        },
    ) {
        Text(
            text = label,
            fontFamily = JarvisFontFamily,
            fontSize = 11.sp,
            letterSpacing = 1.sp,
            maxLines = 1,
        )
    }
}
