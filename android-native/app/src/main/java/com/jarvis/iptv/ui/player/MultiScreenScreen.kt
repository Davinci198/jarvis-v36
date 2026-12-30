package com.jarvis.iptv.ui.player

import android.os.SystemClock
import android.view.KeyEvent
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import com.jarvis.iptv.ui.im.PhoneRemoteDialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.PlaybackTarget
import com.jarvis.iptv.data.model.ResolvedCustomCategory
import com.jarvis.iptv.data.settings.AppSettings
import com.jarvis.iptv.ui.JarvisViewModel
import com.jarvis.iptv.ui.im.ImColors
import com.jarvis.iptv.ui.im.ImDimens
import com.jarvis.iptv.ui.im.ImNativeButton
import com.jarvis.iptv.util.JarvisLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient

private const val MULTI_MAX_RECONNECT_ATTEMPTS = 3
private const val MULTI_STALL_RECONNECT_MS = 20_000L
private const val MULTI_FREEZE_CHECK_MS = 2_000L
private const val MULTI_FREEZE_RECONNECT_MS = 10_000L
private const val MULTI_RECONNECT_DELAY_MS = 3000L

private fun canReconnect(channel: Channel, autoReconnect: Boolean): Boolean =
    autoReconnect && channel.kind == ChannelKind.LIVE && !channel.isArchivePlayback

private sealed interface MultiStreamState {
    data object Resolving : MultiStreamState
    data class Ready(val url: String, val headers: Map<String, String>) : MultiStreamState
    data class Error(val message: String) : MultiStreamState
}

private class PaneEngine(
    val player: ExoPlayer,
    val httpClient: OkHttpClient,
)

@Composable
private fun rememberPaneEngine(
    stream: MultiStreamState,
    settings: AppSettings,
    context: android.content.Context,
): PaneEngine? {
    val ready = stream as? MultiStreamState.Ready
    val engine = remember(ready?.url, ready?.headers, settings.bufferMs, settings.userAgent) {
        ready?.let { state ->
            runCatching {
                val httpClient = createPlayerHttpClient()
                val player = try {
                    createStreamExoPlayer(
                        context = context,
                        streamUrl = state.url,
                        streamHeaders = state.headers,
                        settings = settings,
                        httpClient = httpClient,
                        handleAudioFocus = false,
                    )
                } catch (error: Exception) {
                    shutdownPlayerHttpClient(httpClient)
                    throw error
                }
                PaneEngine(player, httpClient)
            }.onFailure { error ->
                JarvisLog.e("MULTI player setup failed url=${PlayerUrls.maskStreamUrl(state.url)}", error)
            }.getOrNull()
        }
    }
    DisposableEffect(engine) {
        onDispose {
            engine?.let { pane ->
                runCatching { pane.player.stop() }
                runCatching { pane.player.release() }
                shutdownPlayerHttpClient(pane.httpClient)
            }
        }
    }
    return engine
}

@Composable
fun MultiScreenScreen(
    viewModel: JarvisViewModel,
    primaryTarget: PlaybackTarget,
    secondaryTarget: PlaybackTarget,
    onBack: () -> Unit,
) {
    val primary = primaryTarget.channel
    val secondary = secondaryTarget.channel
    val context = LocalContext.current
    val localView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.ui.collectAsStateWithLifecycle()
    val settings = uiState.settings
    val activity = remember(context) { context.findActivity() }
    val rootFocus = remember { FocusRequester() }

    var activePane by remember { mutableStateOf(MultiScreenPane.PRIMARY) }
    var layout by remember { mutableStateOf(MultiScreenLayout.SPLIT) }
    var primaryAttempt by remember(primaryTarget.key) { mutableIntStateOf(0) }
    var secondaryAttempt by remember(secondaryTarget.key) { mutableIntStateOf(0) }
    var primaryStream by remember(primaryTarget.key) {
        mutableStateOf<MultiStreamState>(MultiStreamState.Resolving)
    }
    var secondaryStream by remember(secondaryTarget.key) {
        mutableStateOf<MultiStreamState>(MultiStreamState.Resolving)
    }
    var primaryPlaybackError by remember(primaryTarget.key) { mutableStateOf<String?>(null) }
    var secondaryPlaybackError by remember(secondaryTarget.key) { mutableStateOf<String?>(null) }
    var primaryReconnectAttempt by remember(primaryTarget.key) { mutableIntStateOf(0) }
    var secondaryReconnectAttempt by remember(secondaryTarget.key) { mutableIntStateOf(0) }
    var primaryReconnectRequest by remember(primaryTarget.key) { mutableIntStateOf(0) }
    var secondaryReconnectRequest by remember(secondaryTarget.key) { mutableIntStateOf(0) }
    var primaryReconnectMessage by remember(primaryTarget.key) { mutableStateOf<String?>(null) }
    var secondaryReconnectMessage by remember(secondaryTarget.key) { mutableStateOf<String?>(null) }
    var primaryBuffering by remember(primaryTarget.key) { mutableStateOf(false) }
    var secondaryBuffering by remember(secondaryTarget.key) { mutableStateOf(false) }
    val latestSettings by rememberUpdatedState(settings)

    val fallbackMessage = stringResource(R.string.player_stream_unavailable_fallback)

    fun schedulePrimaryReconnect(reason: String, failMessage: String): Boolean {
        if (canReconnect(primary, latestSettings.autoReconnect) &&
            primaryReconnectAttempt < MULTI_MAX_RECONNECT_ATTEMPTS
        ) {
            primaryReconnectAttempt += 1
            primaryReconnectMessage = context.getString(
                R.string.player_reconnecting,
                primaryReconnectAttempt,
                MULTI_MAX_RECONNECT_ATTEMPTS,
            )
            primaryPlaybackError = null
            primaryReconnectRequest += 1
            JarvisLog.i(
                "MULTI reconnect schedule pane=primary attempt=$primaryReconnectAttempt " +
                    "reason=$reason id=${primary.id}"
            )
            return true
        }
        primaryReconnectMessage = null
        primaryPlaybackError = failMessage
        viewModel.reportPlaybackFailure(primary, failMessage)
        if (canReconnect(primary, latestSettings.autoReconnect)) {
            JarvisLog.w("MULTI reconnect exhausted pane=primary reason=$reason id=${primary.id}")
        }
        return false
    }

    fun scheduleSecondaryReconnect(reason: String, failMessage: String): Boolean {
        if (canReconnect(secondary, latestSettings.autoReconnect) &&
            secondaryReconnectAttempt < MULTI_MAX_RECONNECT_ATTEMPTS
        ) {
            secondaryReconnectAttempt += 1
            secondaryReconnectMessage = context.getString(
                R.string.player_reconnecting,
                secondaryReconnectAttempt,
                MULTI_MAX_RECONNECT_ATTEMPTS,
            )
            secondaryPlaybackError = null
            secondaryReconnectRequest += 1
            JarvisLog.i(
                "MULTI reconnect schedule pane=secondary attempt=$secondaryReconnectAttempt " +
                    "reason=$reason id=${secondary.id}"
            )
            return true
        }
        secondaryReconnectMessage = null
        secondaryPlaybackError = failMessage
        viewModel.reportPlaybackFailure(secondary, failMessage)
        if (canReconnect(secondary, latestSettings.autoReconnect)) {
            JarvisLog.w("MULTI reconnect exhausted pane=secondary reason=$reason id=${secondary.id}")
        }
        return false
    }

    LaunchedEffect(primaryTarget.key, primaryAttempt) {
        primaryStream = MultiStreamState.Resolving
        primaryStream = try {
            val url = viewModel.resolveStream(primary, primaryTarget.listId)
            val headers = viewModel.streamHeaders(primary, primaryTarget.listId)
            JarvisLog.i(
                "MULTI resolve ok pane=primary id=${primary.id} list=${primaryTarget.listId ?: "current"} " +
                    "attempt=${primaryAttempt} url=${PlayerUrls.maskStreamUrl(url)} headers=${headers.keys.sorted()}"
            )
            MultiStreamState.Ready(url, headers)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val message = error.message ?: fallbackMessage
            JarvisLog.e(
                "MULTI resolve failed pane=primary id=${primary.id} list=${primaryTarget.listId ?: "current"} " +
                    "attempt=${primaryAttempt}",
                error,
            )
            if (schedulePrimaryReconnect("resolve", message)) {
                MultiStreamState.Resolving
            } else {
                MultiStreamState.Error(message)
            }
        }
    }

    LaunchedEffect(secondaryTarget.key, secondaryAttempt) {
        secondaryStream = MultiStreamState.Resolving
        secondaryStream = try {
            val url = viewModel.resolveStream(secondary, secondaryTarget.listId)
            val headers = viewModel.streamHeaders(secondary, secondaryTarget.listId)
            JarvisLog.i(
                "MULTI resolve ok pane=secondary id=${secondary.id} list=${secondaryTarget.listId ?: "current"} " +
                    "attempt=${secondaryAttempt} url=${PlayerUrls.maskStreamUrl(url)} headers=${headers.keys.sorted()}"
            )
            MultiStreamState.Ready(url, headers)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val message = error.message ?: fallbackMessage
            JarvisLog.e(
                "MULTI resolve failed pane=secondary id=${secondary.id} list=${secondaryTarget.listId ?: "current"} " +
                    "attempt=${secondaryAttempt}",
                error,
            )
            if (scheduleSecondaryReconnect("resolve", message)) {
                MultiStreamState.Resolving
            } else {
                MultiStreamState.Error(message)
            }
        }
    }

    LaunchedEffect(primaryReconnectRequest) {
        if (primaryReconnectRequest > 0) {
            delay(MULTI_RECONNECT_DELAY_MS)
            JarvisLog.i(
                "MULTI reconnect attempt pane=primary attempt=$primaryReconnectAttempt id=${primary.id}"
            )
            primaryAttempt += 1
        }
    }

    LaunchedEffect(secondaryReconnectRequest) {
        if (secondaryReconnectRequest > 0) {
            delay(MULTI_RECONNECT_DELAY_MS)
            JarvisLog.i(
                "MULTI reconnect attempt pane=secondary attempt=$secondaryReconnectAttempt id=${secondary.id}"
            )
            secondaryAttempt += 1
        }
    }

    val primaryEngine = rememberPaneEngine(primaryStream, settings, context)
    val secondaryEngine = rememberPaneEngine(secondaryStream, settings, context)

    LaunchedEffect(primaryEngine) {
        if (primaryEngine != null) primaryPlaybackError = null
        if (primaryEngine == null) primaryBuffering = false
    }
    LaunchedEffect(secondaryEngine) {
        if (secondaryEngine != null) secondaryPlaybackError = null
        if (secondaryEngine == null) secondaryBuffering = false
    }

    DisposableEffect(primaryEngine) {
        val player = primaryEngine?.player
        if (player == null) {
            onDispose { }
        } else {
            primaryBuffering = player.playbackState == Player.STATE_BUFFERING
            val listener = object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    primaryBuffering = playbackState == Player.STATE_BUFFERING
                    if (playbackState == Player.STATE_READY) {
                        primaryPlaybackError = null
                        primaryReconnectAttempt = 0
                        primaryReconnectMessage = null
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    JarvisLog.e(
                        "MULTI playback error pane=primary id=${primary.id} code=${error.errorCodeName}",
                        error,
                    )
                    val errorText = context.getString(
                        R.string.player_playback_error,
                        error.errorCodeName,
                    )
                    schedulePrimaryReconnect("error", errorText)
                }
            }
            player.addListener(listener)
            onDispose { player.removeListener(listener) }
        }
    }

    DisposableEffect(secondaryEngine) {
        val player = secondaryEngine?.player
        if (player == null) {
            onDispose { }
        } else {
            secondaryBuffering = player.playbackState == Player.STATE_BUFFERING
            val listener = object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    secondaryBuffering = playbackState == Player.STATE_BUFFERING
                    if (playbackState == Player.STATE_READY) {
                        secondaryPlaybackError = null
                        secondaryReconnectAttempt = 0
                        secondaryReconnectMessage = null
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    JarvisLog.e(
                        "MULTI playback error pane=secondary id=${secondary.id} code=${error.errorCodeName}",
                        error,
                    )
                    val errorText = context.getString(
                        R.string.player_playback_error,
                        error.errorCodeName,
                    )
                    scheduleSecondaryReconnect("error", errorText)
                }
            }
            player.addListener(listener)
            onDispose { player.removeListener(listener) }
        }
    }

    LaunchedEffect(
        primaryBuffering,
        primaryReconnectRequest,
        primaryEngine,
        primaryTarget.key,
    ) {
        if (!primaryBuffering ||
            !latestSettings.autoReconnect ||
            !canReconnect(primary, autoReconnect = true)
        ) {
            return@LaunchedEffect
        }
        delay(MULTI_STALL_RECONNECT_MS)
        if (
            primaryBuffering &&
            primaryEngine?.player?.playbackState == Player.STATE_BUFFERING &&
            primaryPlaybackError == null
        ) {
            schedulePrimaryReconnect(
                reason = "stall",
                failMessage = context.getString(R.string.player_multi_error),
            )
        }
    }

    LaunchedEffect(
        secondaryBuffering,
        secondaryReconnectRequest,
        secondaryEngine,
        secondaryTarget.key,
    ) {
        if (!secondaryBuffering ||
            !latestSettings.autoReconnect ||
            !canReconnect(secondary, autoReconnect = true)
        ) {
            return@LaunchedEffect
        }
        delay(MULTI_STALL_RECONNECT_MS)
        if (
            secondaryBuffering &&
            secondaryEngine?.player?.playbackState == Player.STATE_BUFFERING &&
            secondaryPlaybackError == null
        ) {
            scheduleSecondaryReconnect(
                reason = "stall",
                failMessage = context.getString(R.string.player_multi_error),
            )
        }
    }

    LaunchedEffect(primaryEngine, primaryTarget.key) {
        val player = primaryEngine?.player ?: return@LaunchedEffect
        if (!canReconnect(primary, autoReconnect = true)) return@LaunchedEffect
        var lastPosition = player.currentPosition
        var lastProgressAt = SystemClock.elapsedRealtime()
        while (true) {
            delay(MULTI_FREEZE_CHECK_MS)
            val now = SystemClock.elapsedRealtime()
            if (!player.playWhenReady || player.playbackState != Player.STATE_READY) {
                lastPosition = player.currentPosition
                lastProgressAt = now
                continue
            }
            if (!latestSettings.autoReconnect) {
                lastPosition = player.currentPosition
                lastProgressAt = now
                continue
            }
            val position = player.currentPosition
            if (position != lastPosition) {
                lastPosition = position
                lastProgressAt = now
                continue
            }
            if (now - lastProgressAt >= MULTI_FREEZE_RECONNECT_MS &&
                primaryReconnectMessage == null &&
                primaryPlaybackError == null
            ) {
                JarvisLog.w("MULTI freeze detected pane=primary id=${primary.id} pos=$position")
                schedulePrimaryReconnect(
                    reason = "freeze",
                    failMessage = context.getString(R.string.player_multi_error),
                )
                lastProgressAt = now
            }
        }
    }

    LaunchedEffect(secondaryEngine, secondaryTarget.key) {
        val player = secondaryEngine?.player ?: return@LaunchedEffect
        if (!canReconnect(secondary, autoReconnect = true)) return@LaunchedEffect
        var lastPosition = player.currentPosition
        var lastProgressAt = SystemClock.elapsedRealtime()
        while (true) {
            delay(MULTI_FREEZE_CHECK_MS)
            val now = SystemClock.elapsedRealtime()
            if (!player.playWhenReady || player.playbackState != Player.STATE_READY) {
                lastPosition = player.currentPosition
                lastProgressAt = now
                continue
            }
            if (!latestSettings.autoReconnect) {
                lastPosition = player.currentPosition
                lastProgressAt = now
                continue
            }
            val position = player.currentPosition
            if (position != lastPosition) {
                lastPosition = position
                lastProgressAt = now
                continue
            }
            if (now - lastProgressAt >= MULTI_FREEZE_RECONNECT_MS &&
                secondaryReconnectMessage == null &&
                secondaryPlaybackError == null
            ) {
                JarvisLog.w("MULTI freeze detected pane=secondary id=${secondary.id} pos=$position")
                scheduleSecondaryReconnect(
                    reason = "freeze",
                    failMessage = context.getString(R.string.player_multi_error),
                )
                lastProgressAt = now
            }
        }
    }

    LaunchedEffect(activePane, primaryEngine?.player, secondaryEngine?.player) {
        val volumes = MultiScreenModels.volumesFor(activePane)
        primaryEngine?.player?.volume = volumes.primary
        secondaryEngine?.player?.volume = volumes.secondary
        JarvisLog.i("MULTI audio active=$activePane")
    }

    DisposableEffect(lifecycleOwner, primaryEngine?.player, secondaryEngine?.player) {
        var pausedByLifecycle = false
        val observer = LifecycleEventObserver { _, event ->
            val players = listOfNotNull(primaryEngine?.player, secondaryEngine?.player)
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (players.any { it.playWhenReady }) {
                        pausedByLifecycle = true
                        players.forEach { it.pause() }
                    }
                }
                Lifecycle.Event.ON_START -> if (pausedByLifecycle) {
                    pausedByLifecycle = false
                    players.forEach { it.play() }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(activity, localView) {
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, localView) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }

    val retryPrimary = {
        primaryPlaybackError = null
        primaryReconnectMessage = null
        primaryReconnectAttempt = 0
        primaryAttempt += 1
    }
    val retrySecondary = {
        secondaryPlaybackError = null
        secondaryReconnectMessage = null
        secondaryReconnectAttempt = 0
        secondaryAttempt += 1
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                val key = native.keyCode
                val action = native.action
                val isCenter = key == KeyEvent.KEYCODE_DPAD_CENTER ||
                    key == KeyEvent.KEYCODE_ENTER ||
                    key == KeyEvent.KEYCODE_NUMPAD_ENTER
                when {
                    key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE -> {
                        if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) onBack()
                        true
                    }
                    key == KeyEvent.KEYCODE_DPAD_UP && action == KeyEvent.ACTION_DOWN -> {
                        if (native.repeatCount == 0) {
                            viewModel.stepMultiScreenChannel(activePane, -1)
                        }
                        true
                    }
                    key == KeyEvent.KEYCODE_DPAD_DOWN && action == KeyEvent.ACTION_DOWN -> {
                        if (native.repeatCount == 0) {
                            viewModel.stepMultiScreenChannel(activePane, 1)
                        }
                        true
                    }
                    key == KeyEvent.KEYCODE_MENU -> {
                        if (action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) {
                            layout = MultiScreenModels.nextLayout(layout)
                        }
                        true
                    }
                    isCenter || key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) {
                            val activeFailed = if (activePane == MultiScreenPane.PRIMARY) {
                                primaryStream is MultiStreamState.Error || primaryPlaybackError != null
                            } else {
                                secondaryStream is MultiStreamState.Error || secondaryPlaybackError != null
                            }
                            if (isCenter && activeFailed) {
                                if (activePane == MultiScreenPane.PRIMARY) {
                                    retryPrimary()
                                } else {
                                    retrySecondary()
                                }
                            } else {
                                activePane = MultiScreenModels.togglePane(activePane)
                            }
                        }
                        true
                    }
                    key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || key == KeyEvent.KEYCODE_SPACE -> {
                        if (action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) {
                            val player = if (activePane == MultiScreenPane.PRIMARY) {
                                primaryEngine?.player
                            } else {
                                secondaryEngine?.player
                            }
                            if (player != null) {
                                if (player.playWhenReady) player.pause() else player.play()
                            }
                        }
                        true
                    }
                    key == KeyEvent.KEYCODE_MEDIA_PLAY -> {
                        if (action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) {
                            if (activePane == MultiScreenPane.PRIMARY) {
                                primaryEngine?.player?.play()
                            } else {
                                secondaryEngine?.player?.play()
                            }
                        }
                        true
                    }
                    key == KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        if (action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) {
                            if (activePane == MultiScreenPane.PRIMARY) {
                                primaryEngine?.player?.pause()
                            } else {
                                secondaryEngine?.player?.pause()
                            }
                        }
                        true
                    }
                    else -> false
                }
            },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val axis = MultiScreenModels.splitAxis(
                    widthPx = constraints.maxWidth.toFloat(),
                    heightPx = constraints.maxHeight.toFloat(),
                )
                when (layout) {
                    MultiScreenLayout.SPLIT -> {
                        if (axis == MultiScreenSplitAxis.ROW) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                MultiPaneView(
                                    pane = MultiScreenPane.PRIMARY,
                                    channel = primary,
                                    streamState = primaryStream,
                                    playbackError = primaryPlaybackError,
                                    player = primaryEngine?.player,
                                    active = activePane == MultiScreenPane.PRIMARY,
                                    onSelect = { activePane = MultiScreenPane.PRIMARY },
                                    onRetry = { retryPrimary() },
                                    reconnectMessage = primaryReconnectMessage,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                )
                                MultiPaneView(
                                    pane = MultiScreenPane.SECONDARY,
                                    channel = secondary,
                                    streamState = secondaryStream,
                                    playbackError = secondaryPlaybackError,
                                    player = secondaryEngine?.player,
                                    active = activePane == MultiScreenPane.SECONDARY,
                                    onSelect = { activePane = MultiScreenPane.SECONDARY },
                                    onRetry = { retrySecondary() },
                                    reconnectMessage = secondaryReconnectMessage,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                )
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxSize()) {
                                MultiPaneView(
                                    pane = MultiScreenPane.PRIMARY,
                                    channel = primary,
                                    streamState = primaryStream,
                                    playbackError = primaryPlaybackError,
                                    player = primaryEngine?.player,
                                    active = activePane == MultiScreenPane.PRIMARY,
                                    onSelect = { activePane = MultiScreenPane.PRIMARY },
                                    onRetry = { retryPrimary() },
                                    reconnectMessage = primaryReconnectMessage,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                )
                                MultiPaneView(
                                    pane = MultiScreenPane.SECONDARY,
                                    channel = secondary,
                                    streamState = secondaryStream,
                                    playbackError = secondaryPlaybackError,
                                    player = secondaryEngine?.player,
                                    active = activePane == MultiScreenPane.SECONDARY,
                                    onSelect = { activePane = MultiScreenPane.SECONDARY },
                                    onRetry = { retrySecondary() },
                                    reconnectMessage = secondaryReconnectMessage,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                )
                            }
                        }
                    }

                    MultiScreenLayout.OVERLAY -> {
                        Box(modifier = Modifier.fillMaxSize()) {
                            MultiPaneView(
                                pane = MultiScreenPane.PRIMARY,
                                channel = primary,
                                streamState = primaryStream,
                                playbackError = primaryPlaybackError,
                                player = primaryEngine?.player,
                                active = activePane == MultiScreenPane.PRIMARY,
                                onSelect = { activePane = MultiScreenPane.PRIMARY },
                                onRetry = { retryPrimary() },
                                reconnectMessage = primaryReconnectMessage,
                                modifier = Modifier.fillMaxSize(),
                            )
                            MultiPaneView(
                                pane = MultiScreenPane.SECONDARY,
                                channel = secondary,
                                streamState = secondaryStream,
                                playbackError = secondaryPlaybackError,
                                player = secondaryEngine?.player,
                                active = activePane == MultiScreenPane.SECONDARY,
                                onSelect = { activePane = MultiScreenPane.SECONDARY },
                                onRetry = { retrySecondary() },
                                reconnectMessage = secondaryReconnectMessage,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 12.dp, end = 12.dp)
                                    .fillMaxWidth(MultiScreenModels.OVERLAY_WIDTH_FRACTION)
                                    .aspectRatio(MultiScreenModels.OVERLAY_ASPECT_RATIO)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                        }
                    }
                }
            }

            MultiScreenHud(
                primary = primary,
                secondary = secondary,
                activePane = activePane,
                layout = layout,
                onSelectPane = { activePane = it },
                onToggleLayout = { layout = MultiScreenModels.nextLayout(layout) },
                onExit = onBack,
            )
        }
    }
}

@Composable
private fun MultiPaneView(
    pane: MultiScreenPane,
    channel: Channel,
    streamState: MultiStreamState,
    playbackError: String?,
    reconnectMessage: String? = null,
    player: ExoPlayer?,
    active: Boolean,
    onSelect: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderColor = if (active) ImColors.Accent else ImColors.Outline.copy(alpha = 0.7f)
    val borderWidth = if (active) 2.dp else 1.dp
    val currentOnSelect by rememberUpdatedState(onSelect)
    Box(
        modifier = modifier
            .background(Color.Black)
            .border(borderWidth, borderColor),
    ) {
        when (streamState) {
            MultiStreamState.Resolving -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(
                        color = ImColors.Accent,
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = stringResource(R.string.player_multi_loading),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 11.sp,
                    )
                }
            }

            is MultiStreamState.Error -> PaneError(
                message = streamState.message,
                onRetry = onRetry,
                modifier = Modifier.align(Alignment.Center),
            )

            is MultiStreamState.Ready -> when {
                playbackError != null -> PaneError(
                    message = playbackError,
                    onRetry = onRetry,
                    modifier = Modifier.align(Alignment.Center),
                )

                player != null -> {
                    AndroidView(
                        factory = { viewContext ->
                            PlayerView(viewContext).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                                this.player = player
                            }
                        },
                        update = { view ->
                            view.useController = false
                            view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            view.player = player
                        },
                        onRelease = { view ->
                            view.player = null
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                else -> PaneError(
                    message = stringResource(R.string.player_multi_error),
                    onRetry = onRetry,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }

        if (streamState is MultiStreamState.Ready && playbackError == null && player != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(Unit) {
                        detectTapGestures { currentOnSelect() }
                    },
            )
        }

        if (!reconnectMessage.isNullOrBlank()) {
            Text(
                text = reconnectMessage,
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xCC000000))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (active) ImColors.Accent else Color(0xCC000000))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = if (pane == MultiScreenPane.PRIMARY) "A" else "B",
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = channel.name,
                color = if (active) ImColors.Text else ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 180.dp),
            )
            if (active) {
                Text(
                    text = stringResource(R.string.player_multi_audio_badge),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 9.sp,
                    letterSpacing = 1.sp,
                )
            }
        }
    }
}

@Composable
private fun PaneError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.player_multi_error),
            color = ImColors.Danger,
            fontFamily = FontFamily.SansSerif,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = message,
            color = ImColors.TextDim,
            fontFamily = FontFamily.SansSerif,
            fontSize = 10.sp,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        ImNativeButton(
            label = stringResource(R.string.player_retry),
            onClick = onRetry,
            height = 36.dp,
            contentPadding = PaddingValues(horizontal = 14.dp),
        )
    }
}

@Composable
private fun MultiScreenHud(
    primary: Channel,
    secondary: Channel,
    activePane: MultiScreenPane,
    layout: MultiScreenLayout,
    onSelectPane: (MultiScreenPane) -> Unit,
    onToggleLayout: () -> Unit,
    onExit: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xF00F0F0F))
            .border(1.dp, ImColors.Outline.copy(alpha = 0.5f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.player_multi_title),
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            ImNativeButton(
                label = if (layout == MultiScreenLayout.SPLIT) {
                    stringResource(R.string.player_multi_layout_split)
                } else {
                    stringResource(R.string.player_multi_layout_overlay)
                },
                onClick = onToggleLayout,
                height = 36.dp,
                contentPadding = PaddingValues(horizontal = 10.dp),
            )
            ImNativeButton(
                label = stringResource(R.string.player_multi_exit),
                onClick = onExit,
                height = 36.dp,
                contentPadding = PaddingValues(horizontal = 10.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val primarySelected = activePane == MultiScreenPane.PRIMARY
            ImNativeButton(
                label = stringResource(
                    R.string.player_multi_audio_chip,
                    "A",
                    primary.name,
                ),
                onClick = { onSelectPane(MultiScreenPane.PRIMARY) },
                selected = primarySelected,
                primary = primarySelected,
                height = 36.dp,
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.weight(1f),
            )
            val secondarySelected = activePane == MultiScreenPane.SECONDARY
            ImNativeButton(
                label = stringResource(
                    R.string.player_multi_audio_chip,
                    "B",
                    secondary.name,
                ),
                onClick = { onSelectPane(MultiScreenPane.SECONDARY) },
                selected = secondarySelected,
                primary = secondarySelected,
                height = 36.dp,
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = stringResource(R.string.player_multi_hint),
            color = ImColors.TextDim,
            fontFamily = FontFamily.SansSerif,
            fontSize = 10.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun MultiScreenPickerDialog(
    candidates: List<MultiScreenCandidate>,
    categories: List<ResolvedCustomCategory> = emptyList(),
    onSelect: (MultiScreenCandidate) -> Unit,
    onDismiss: () -> Unit,
) {
    val groups = remember(candidates, categories) {
        MultiScreenModels.pickerGroups(candidates, categories)
    }
    var groupIndex by remember(groups) { mutableIntStateOf(0) }
    val safeGroupIndex = groupIndex.coerceIn(0, (groups.size - 1).coerceAtLeast(0))
    val activeGroup = groups.getOrNull(safeGroupIndex)
    val visibleCandidates = activeGroup?.candidates.orEmpty()
    var focusIndex by remember(activeGroup?.id, visibleCandidates.size) { mutableIntStateOf(0) }
    var centerDownSeen by remember { mutableStateOf(false) }
    val rootFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val providerScroll = rememberScrollState()
    val providerLabel = stringResource(R.string.player_multi_picker_groups)
    val favoritesLabel = stringResource(R.string.im_menu_favorites)

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }
    LaunchedEffect(activeGroup?.id, visibleCandidates.size) {
        focusIndex = 0
        runCatching { listState.scrollToItem(0) }
    }
    LaunchedEffect(activeGroup?.id, focusIndex, visibleCandidates.size) {
        if (visibleCandidates.isNotEmpty()) {
            val safeFocus = focusIndex.coerceIn(0, visibleCandidates.lastIndex)
            val target = (safeFocus - 1).coerceAtLeast(0)
            runCatching { listState.scrollToItem(target) }
        }
    }
    LaunchedEffect(groupIndex, groups.size) {
        if (groups.size > 1) {
            val target = (providerScroll.maxValue * safeGroupIndex) / (groups.size - 1)
            runCatching { providerScroll.animateScrollTo(target) }
        }
    }

    PhoneRemoteDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ImColors.Scrim)
                .focusRequester(rootFocus)
                .focusable()
                .onPreviewKeyEvent { event ->
                    val native = event.nativeKeyEvent
                    val key = native.keyCode
                    val action = native.action
                    val center = key == KeyEvent.KEYCODE_DPAD_CENTER ||
                        key == KeyEvent.KEYCODE_ENTER ||
                        key == KeyEvent.KEYCODE_NUMPAD_ENTER
                    when {
                        center -> {
                            if (action == KeyEvent.ACTION_DOWN) {
                                if (native.repeatCount == 0) centerDownSeen = true
                            } else if (action == KeyEvent.ACTION_UP) {
                                val activate = centerDownSeen && native.repeatCount == 0
                                centerDownSeen = false
                                if (activate) {
                                    visibleCandidates.getOrNull(focusIndex)?.let(onSelect)
                                }
                            }
                            true
                        }
                        key == KeyEvent.KEYCODE_DPAD_UP && action == KeyEvent.ACTION_DOWN -> {
                            if (focusIndex > 0) focusIndex -= 1
                            true
                        }
                        key == KeyEvent.KEYCODE_DPAD_DOWN && action == KeyEvent.ACTION_DOWN -> {
                            if (focusIndex < visibleCandidates.lastIndex) focusIndex += 1
                            true
                        }
                        key == KeyEvent.KEYCODE_DPAD_LEFT && action == KeyEvent.ACTION_DOWN -> {
                            if (groups.size > 1) {
                                groupIndex = (safeGroupIndex - 1 + groups.size) % groups.size
                            }
                            true
                        }
                        key == KeyEvent.KEYCODE_DPAD_RIGHT && action == KeyEvent.ACTION_DOWN -> {
                            if (groups.size > 1) {
                                groupIndex = (safeGroupIndex + 1) % groups.size
                            }
                            true
                        }
                        (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE) &&
                            action == KeyEvent.ACTION_UP && native.repeatCount == 0 -> {
                            onDismiss()
                            true
                        }
                        key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE -> true
                        else -> false
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                    .padding(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.player_multi_picker_title),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.player_multi_picker_hint),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(10.dp))
                if (candidates.isEmpty()) {
                    Text(
                        text = stringResource(R.string.player_multi_picker_empty),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                } else {
                    Text(
                        text = providerLabel,
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(providerScroll),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        groups.forEachIndexed { index, group ->
                            val selected = index == safeGroupIndex
                            val label = when (group.kind) {
                                MultiScreenPickerGroupKind.CATEGORY ->
                                    group.categoryName?.trim()?.takeIf { it.isNotEmpty() } ?: "★"
                                MultiScreenPickerGroupKind.FAVORITES -> favoritesLabel
                                MultiScreenPickerGroupKind.PROVIDER ->
                                    group.providerName?.trim()?.takeIf { it.isNotEmpty() }
                                        ?: stringResource(R.string.player_multi_picker_provider_fallback, index + 1)
                            }
                            Text(
                                text = label,
                                color = if (selected) ImColors.Text else ImColors.TextDim,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (selected) ImColors.Accent.copy(alpha = 0.55f) else ImColors.Card,
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) ImColors.Accent else ImColors.Outline.copy(alpha = 0.5f),
                                        RoundedCornerShape(50),
                                    )
                                    .clickable {
                                        groupIndex = index
                                        focusIndex = 0
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (visibleCandidates.isEmpty()) {
                        Text(
                            text = stringResource(R.string.player_multi_picker_empty_group),
                            color = ImColors.TextDim,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 18.dp),
                        )
                    } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        itemsIndexed(visibleCandidates, key = { _, candidate -> candidate.key }) { index, candidate ->
                            val selected = index == focusIndex
                            val channel = candidate.channel
                            val subtitle = listOfNotNull(
                                channel.group?.trim()?.takeIf { it.isNotEmpty() },
                                candidate.providerName?.trim()?.takeIf { it.isNotEmpty() },
                            ).joinToString(" · ")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selected) ImColors.Accent.copy(alpha = 0.35f) else ImColors.Card,
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) ImColors.Accent else ImColors.Outline.copy(alpha = 0.5f),
                                        RoundedCornerShape(10.dp),
                                    )
                                    .clickable { onSelect(candidate) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (candidate.favorite) {
                                    Text(
                                        text = "★",
                                        color = ImColors.Amber,
                                        fontSize = 14.sp,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = channel.name,
                                        color = ImColors.Text,
                                        fontFamily = FontFamily.SansSerif,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (subtitle.isNotEmpty()) {
                                        Text(
                                            text = subtitle,
                                            color = ImColors.TextDim,
                                            fontFamily = FontFamily.SansSerif,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    ImNativeButton(
                        label = stringResource(R.string.player_cancel),
                        onClick = onDismiss,
                        height = 36.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp),
                    )
                }
            }
        }
    }
}
