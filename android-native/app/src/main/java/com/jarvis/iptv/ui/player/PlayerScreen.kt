package com.jarvis.iptv.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.ui.JarvisViewModel
import com.jarvis.iptv.ui.theme.JarvisColors
import com.jarvis.iptv.ui.theme.JarvisFontFamily
import com.jarvis.iptv.util.JarvisLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

private const val STREAM_USER_AGENT = "VLC/3.0.21 LibVLC/3.0.21"

private sealed interface StreamState {
    data object Resolving : StreamState
    data class Ready(val url: String, val headers: Map<String, String>) : StreamState
    data class Error(val message: String) : StreamState
}

@Composable
fun PlayerScreen(viewModel: JarvisViewModel, channel: Channel, onBack: () -> Unit) {
    var attempt by remember(channel) { mutableStateOf(0) }
    var streamState by remember(channel) { mutableStateOf<StreamState>(StreamState.Resolving) }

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
            StreamState.Error(error.message ?: "Stream indisponibil.")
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
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CircularProgressIndicator(color = JarvisColors.accent)
            Text(
                text = "RESOLVING STREAM...",
                color = JarvisColors.accent,
                fontFamily = JarvisFontFamily,
                fontSize = 14.sp,
                letterSpacing = 2.sp,
            )
            HudButton(
                label = "ÎNAPOI",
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
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "STREAM INDISPONIBIL",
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
                    label = "REÎNCEARCĂ",
                    onClick = onRetry,
                    modifier = Modifier.focusRequester(retryFocus),
                    primary = true,
                )
                HudButton(label = "ÎNAPOI", onClick = onBack)
            }
        }
    }
}

@Composable
private fun PlayerContent(
    viewModel: JarvisViewModel,
    channel: Channel,
    streamUrl: String,
    streamHeaders: Map<String, String>,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val localView = LocalView.current
    val uiState by viewModel.ui.collectAsState()
    val isFavorite = channel.id in uiState.source.favorites

    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var engineStatus by remember { mutableStateOf("INIT") }
    var externalNotice by remember { mutableStateOf<String?>(null) }
    var isFullscreen by remember { mutableStateOf(true) }
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableStateOf(0) }
    val playFocus = remember { FocusRequester() }
    val rootFocus = remember { FocusRequester() }
    val activity = remember(context) { context.findActivity() }

    val exoPlayer = remember(streamUrl, streamHeaders) {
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
        val httpClient = OkHttpClient.Builder()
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
        val dataSourceFactory = OkHttpDataSource.Factory(httpClient)
            .setDefaultRequestProperties(requestHeaders)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        ExoPlayer.Builder(context, mediaSourceFactory).build().apply {
            setMediaItem(MediaItem.fromUri(streamUrl))
            playWhenReady = true
            prepare()
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                JarvisLog.i("PLAYER playing=$playing")
                isPlaying = playing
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
                if (playbackState == Player.STATE_READY) playbackError = null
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
                    "Serverul a răspuns HTTP $httpCode (${error.errorCodeName})."
                } else {
                    "Stream playback failed (${error.errorCodeName})."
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
        onDispose {
            JarvisLog.i("PLAYER release id=${channel.id}")
            exoPlayer.removeListener(listener)
            exoPlayer.release()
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

    LaunchedEffect(isFullscreen, controlsVisible) {
        if (!isFullscreen || controlsVisible) {
            runCatching { playFocus.requestFocus() }
        } else {
            runCatching { rootFocus.requestFocus() }
        }
    }

    LaunchedEffect(isFullscreen, controlsVisible, playbackError, interactionTick) {
        if (isFullscreen && controlsVisible && playbackError == null) {
            delay(6000)
            controlsVisible = false
        }
    }

    LaunchedEffect(playbackError) {
        if (playbackError != null) controlsVisible = true
    }

    fun togglePlayPause() {
        JarvisLog.i("PLAYER toggle playPause (playWhenReady=${exoPlayer.playWhenReady})")
        if (exoPlayer.playWhenReady) exoPlayer.pause() else exoPlayer.play()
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
            externalNotice = "Nu am găsit un player extern instalat."
            if (wasPlaying) exoPlayer.play()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isFullscreen) Color.Black else JarvisColors.bg)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                val keyCode = native.keyCode
                if (native.action == KeyEvent.ACTION_DOWN && isFullscreen && controlsVisible) {
                    interactionTick += 1
                }
                val isCenterKey = keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                    keyCode == KeyEvent.KEYCODE_ENTER ||
                    keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                if (isFullscreen && !controlsVisible && isCenterKey) {
                    if (native.action == KeyEvent.ACTION_UP) {
                        interactionTick += 1
                        controlsVisible = true
                    }
                    return@onPreviewKeyEvent true
                }
                val isMediaKey = keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                    keyCode == KeyEvent.KEYCODE_MEDIA_PLAY ||
                    keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE
                if (!isMediaKey) return@onPreviewKeyEvent false
                if (native.action == KeyEvent.ACTION_DOWN) {
                    when (keyCode) {
                        KeyEvent.KEYCODE_MEDIA_PLAY -> exoPlayer.play()
                        KeyEvent.KEYCODE_MEDIA_PAUSE -> exoPlayer.pause()
                        else -> if (native.repeatCount == 0) togglePlayPause()
                    }
                }
                true
            },
    ) {
        if (isFullscreen) {
            PlayerVideoSurface(exoPlayer = exoPlayer, modifier = Modifier.fillMaxSize())
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = {
                            interactionTick += 1
                            controlsVisible = !controlsVisible
                        })
                    },
            )
            PlayerStatusOverlay(
                playbackError = playbackError,
                isBuffering = isBuffering,
                modifier = Modifier.fillMaxSize(),
            )
            if (controlsVisible) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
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
                            text = "${(channel.group?.takeIf { it.isNotBlank() } ?: "UNCATEGORIZED").uppercase()} · ${channel.kind.name.uppercase()}",
                            color = JarvisColors.textDim,
                            fontFamily = JarvisFontFamily,
                            fontSize = 10.sp,
                            letterSpacing = 1.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    HudButton(
                        label = if (isFavorite) "★ FAV" else "☆ FAV",
                        onClick = { viewModel.toggleFavorite(channel.id) },
                        accentColor = if (isFavorite) JarvisColors.amber else JarvisColors.accent,
                        compact = true,
                    )
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HudButton(
                            label = "PLAY / PAUSE",
                            onClick = { togglePlayPause() },
                            modifier = Modifier.focusRequester(playFocus),
                            primary = true,
                        )
                        HudButton(
                            label = "RELOAD",
                            onClick = { reloadStream() },
                        )
                        HudButton(
                            label = "NORMAL",
                            onClick = {
                                isFullscreen = false
                                controlsVisible = true
                            },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HudButton(
                            label = "VLC",
                            onClick = { launchExternal(useVlc = true) },
                        )
                        HudButton(
                            label = "ALTE PLAYERE",
                            onClick = { launchExternal(useVlc = false) },
                        )
                    }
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
                            text = "${(channel.group?.takeIf { it.isNotBlank() } ?: "UNCATEGORIZED").uppercase()} · ${channel.kind.name.uppercase()}",
                            color = JarvisColors.textDim,
                            fontFamily = JarvisFontFamily,
                            fontSize = 10.sp,
                            letterSpacing = 1.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    HudButton(
                        label = if (isFavorite) "★ FAV" else "☆ FAV",
                        onClick = { viewModel.toggleFavorite(channel.id) },
                        accentColor = if (isFavorite) JarvisColors.amber else JarvisColors.accent,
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
                    HudRow(label = "ENGINE", value = engineStatus)
                    HudRow(label = "KIND", value = channel.kind.name.uppercase())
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HudButton(
                            label = "PLAY / PAUSE",
                            onClick = { togglePlayPause() },
                            modifier = Modifier.focusRequester(playFocus),
                            primary = true,
                        )
                        HudButton(
                            label = "RELOAD",
                            onClick = { reloadStream() },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HudButton(
                            label = "VLC",
                            onClick = { launchExternal(useVlc = true) },
                        )
                        HudButton(
                            label = "ALTE PLAYERE",
                            onClick = { launchExternal(useVlc = false) },
                        )
                        HudButton(
                            label = "FULLSCREEN",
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
                    text = "STREAM FAILED",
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
                    text = "Încearcă „VLC” — unele stream-uri merg doar în player extern.",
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
                    text = "BUFFERING STREAM...",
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
private fun HudButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    accentColor: Color = JarvisColors.accent,
    compact: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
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
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                val isCenterKey = native.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                    native.keyCode == KeyEvent.KEYCODE_ENTER ||
                    native.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                if (!isCenterKey) return@onPreviewKeyEvent false
                when (native.action) {
                    KeyEvent.ACTION_UP -> {
                        onClick()
                        true
                    }
                    KeyEvent.ACTION_DOWN -> true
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
