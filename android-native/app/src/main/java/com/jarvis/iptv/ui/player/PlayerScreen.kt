package com.jarvis.iptv.ui.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Typeface
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.util.Rational
import android.util.TypedValue
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.TextureView
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.jarvis.iptv.data.epg.EpgProgram
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.omdb.OmdbMetadata
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelVisibility
import com.jarvis.iptv.data.model.PlaybackTarget
import com.jarvis.iptv.data.model.SeasonEpisodes
import com.jarvis.iptv.data.model.SeriesEpisode
import com.jarvis.iptv.data.model.SeriesResume
import com.jarvis.iptv.data.model.seasonsForEpisodes
import com.jarvis.iptv.data.settings.AppSettings
import com.jarvis.iptv.data.settings.ChannelTransition
import com.jarvis.iptv.data.settings.PlayerClockPosition
import com.jarvis.iptv.data.settings.PlayerClockTransparency
import com.jarvis.iptv.data.settings.PlayerClockVisibility
import com.jarvis.iptv.data.settings.PlayerExitGuard
import com.jarvis.iptv.data.settings.PlayerLoadingIndicator
import com.jarvis.iptv.data.settings.PlayerOsdStartMenu
import com.jarvis.iptv.data.settings.PlayerSeekSteps
import com.jarvis.iptv.data.settings.ProgramIndicator
import com.jarvis.iptv.data.settings.RecentChannels
import com.jarvis.iptv.data.settings.RemoteAction
import com.jarvis.iptv.data.settings.RemoteControl
import com.jarvis.iptv.data.settings.RemoteKey
import com.jarvis.iptv.data.settings.SleepTimer
import com.jarvis.iptv.data.settings.SubtitleColor
import com.jarvis.iptv.data.settings.SubtitlePosition
import com.jarvis.iptv.data.settings.SubtitleStyleSettings
import com.jarvis.iptv.data.settings.UserAgentConfig
import com.jarvis.iptv.data.settings.VideoAspect
import com.jarvis.iptv.ui.JarvisViewModel
import com.jarvis.iptv.ui.channels.ChannelFilters
import com.jarvis.iptv.ui.channels.TvGlyph
import com.jarvis.iptv.ui.components.rememberClockMillis
import com.jarvis.iptv.ui.guide.TvGuideState
import com.jarvis.iptv.ui.im.ImCenterHold
import com.jarvis.iptv.ui.im.ImColors
import com.jarvis.iptv.ui.im.ImDimens
import com.jarvis.iptv.ui.im.ImFormat
import com.jarvis.iptv.ui.im.ImHoldEvent
import com.jarvis.iptv.ui.im.ImLogo
import com.jarvis.iptv.ui.im.ImPill
import com.jarvis.iptv.ui.im.ImProgressBar
import com.jarvis.iptv.ui.im.ImSeriesSidePane
import com.jarvis.iptv.ui.im.imTapLong
import com.jarvis.iptv.ui.im.rememberImNow
import com.jarvis.iptv.ui.im.rememberIsTvLayout
import com.jarvis.iptv.data.subtitles.AutoSubtitleAction
import com.jarvis.iptv.data.subtitles.OpenSubtitlesClient
import com.jarvis.iptv.data.subtitles.SubtitleCache
import com.jarvis.iptv.data.subtitles.SubtitleCue
import com.jarvis.iptv.data.subtitles.SubtitleCues
import com.jarvis.iptv.data.subtitles.SubtitleDelay
import com.jarvis.iptv.data.subtitles.SubtitlePolicy
import com.jarvis.iptv.data.subtitles.SubtitleRepository
import com.jarvis.iptv.data.subtitles.SubtitleTitle
import com.jarvis.iptv.data.subtitles.SubtitleTrackInfo
import com.jarvis.iptv.util.JarvisLog
import coil3.compose.SubcomposeAsyncImage
import com.jarvis.iptv.R
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

private const val MAX_RECONNECT_ATTEMPTS = 3
private const val STALL_RECONNECT_MS = 20_000L
private const val NEXT_EPISODE_COUNTDOWN_S = 10
private const val ZAP_DIGIT_TIMEOUT_MS = 1_500L
private val PLAYBACK_SPEEDS = listOf(1f, 1.25f, 1.5f, 2f)

private data class TrackChoice(
    val group: TrackGroup,
    val trackIndex: Int,
    val label: String,
    val info: TrackFormatInfo,
    val external: Boolean = false,
)

private fun trackFormatInfo(format: Format): TrackFormatInfo = TrackFormatInfo(
    language = format.language,
    label = format.label,
    mimeType = format.sampleMimeType ?: format.containerMimeType,
    codecs = format.codecs,
    channelCount = format.channelCount,
)

private fun collectTrackChoices(
    tracks: Tracks,
    type: Int,
    externalLabel: String? = null,
): List<TrackChoice> {
    val result = mutableListOf<TrackChoice>()
    for (group in tracks.groups) {
        if (group.type != type) continue
        for (index in 0 until group.length) {
            if (!group.isTrackSupported(index)) continue
            val format = group.getTrackFormat(index)
            val info = trackFormatInfo(format)
            val explicitLabel = format.label?.trim().orEmpty()
            val external = type == C.TRACK_TYPE_TEXT &&
                !externalLabel.isNullOrBlank() &&
                explicitLabel == externalLabel
            val label = when {
                external -> explicitLabel
                type == C.TRACK_TYPE_AUDIO -> PlayerTrackLabels.audioLabel(info, result.size + 1)
                else -> PlayerTrackLabels.subtitleLabel(info, result.size + 1)
            }
            result += TrackChoice(
                group = group.mediaTrackGroup,
                trackIndex = index,
                label = label,
                info = info,
                external = external,
            )
        }
    }
    return result
}

private fun formatSpeed(speed: Float): String =
    if (speed == speed.toInt().toFloat()) "${speed.toInt()}.0x" else "${speed}x"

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
    zapTargets: List<PlaybackTarget> = listOf(PlaybackTarget(null, channel)),
    scopeCategoryId: String? = null,
    onOpenChannelMenu: (Channel, String, Boolean) -> Unit = { _, _, _ -> },
    onExitToRoute: (PlayerExitRoute) -> Unit = { onBack() },
) {
    var attempt by remember(channel) { mutableStateOf(0) }
    var streamState by remember(channel) { mutableStateOf<StreamState>(StreamState.Resolving) }
    var previousTarget by remember { mutableStateOf<PlaybackTarget?>(null) }
    var transitionFrame by remember { mutableStateOf<Bitmap?>(null) }
    var sleepTimerMinutes by remember { mutableIntStateOf(0) }
    var sleepTimerEndAtMs by remember { mutableLongStateOf(0L) }
    val streamUnavailableFallback = stringResource(R.string.player_stream_unavailable_fallback)

    LaunchedEffect(sleepTimerEndAtMs) {
        val endAt = sleepTimerEndAtMs
        if (endAt <= 0L) return@LaunchedEffect
        val remaining = endAt - System.currentTimeMillis()
        if (remaining > 0L) delay(remaining)
        if (sleepTimerEndAtMs == endAt) {
            sleepTimerMinutes = 0
            sleepTimerEndAtMs = 0L
            JarvisLog.i("PLAYER sleep timer expired")
            onBack()
        }
    }

    BackHandler(enabled = streamState !is StreamState.Ready) {
        JarvisLog.i("UI player back id=${channel.id}")
        onBack()
    }

    LaunchedEffect(streamState) {
        if (streamState is StreamState.Error) transitionFrame = null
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
            val message = error.message ?: streamUnavailableFallback
            viewModel.reportPlaybackFailure(channel, message)
            StreamState.Error(message)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        when (val state = streamState) {
            StreamState.Resolving -> if (transitionFrame == null) {
                ResolvingScreen(onBack = onBack)
            }

            is StreamState.Error -> ResolveErrorScreen(
                message = state.message,
                onRetry = { attempt += 1 },
                onBack = onBack,
            )

            is StreamState.Ready -> PlayerContent(
                viewModel = viewModel,
                channel = channel,
                zapTargets = zapTargets.ifEmpty { listOf(PlaybackTarget(null, channel)) },
                scopeCategoryId = scopeCategoryId,
                streamUrl = state.url,
                streamHeaders = state.headers,
                onBack = onBack,
                onOpenChannelMenu = onOpenChannelMenu,
                onExitToRoute = onExitToRoute,
                sleepTimerMinutes = sleepTimerMinutes,
                sleepTimerEndAtMs = sleepTimerEndAtMs,
                onSleepTimerChange = { minutes ->
                    sleepTimerMinutes = minutes
                    sleepTimerEndAtMs = SleepTimer.deadlineFrom(System.currentTimeMillis(), minutes)
                    JarvisLog.i("PLAYER sleep timer minutes=$minutes")
                },
                previousTarget = previousTarget,
                onPreviousTargetChange = { previousTarget = it },
                transitionFrame = transitionFrame,
                onTransitionFrame = { frame -> if (frame != null) transitionFrame = frame },
                onVideoStarted = { transitionFrame = null },
            )
        }
        val frame = transitionFrame
        if (frame != null && streamState is StreamState.Resolving) {
            Image(
                bitmap = frame.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
            )
            ResolvingScreen(onBack = onBack, transparent = true)
        }
    }
}

@Composable
private fun ResolvingScreen(onBack: () -> Unit, transparent: Boolean = false) {
    val backFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { backFocus.requestFocus() }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (transparent) Color.Transparent else ImColors.Bg)
            .playerBackKey(onBack)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CircularProgressIndicator(color = ImColors.Accent)
            Text(
                text = stringResource(R.string.player_resolving_stream),
                color = ImColors.Accent,
                fontFamily = FontFamily.SansSerif,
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
            .background(ImColors.Bg)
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
                color = ImColors.Danger,
                fontFamily = FontFamily.SansSerif,
                fontSize = 16.sp,
                letterSpacing = 2.sp,
            )
            Text(
                text = message,
                color = ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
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
    zapTargets: List<PlaybackTarget>,
    scopeCategoryId: String?,
    streamUrl: String,
    streamHeaders: Map<String, String>,
    onBack: () -> Unit,
    onOpenChannelMenu: (Channel, String, Boolean) -> Unit,
    onExitToRoute: (PlayerExitRoute) -> Unit,
    sleepTimerMinutes: Int,
    sleepTimerEndAtMs: Long,
    onSleepTimerChange: (Int) -> Unit,
    previousTarget: PlaybackTarget?,
    onPreviousTargetChange: (PlaybackTarget?) -> Unit,
    transitionFrame: Bitmap? = null,
    onTransitionFrame: (Bitmap?) -> Unit = {},
    onVideoStarted: () -> Unit = {},
) {
    val context = LocalContext.current
    val localView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.ui.collectAsStateWithLifecycle()
    val settings = uiState.settings
    val frameGrabber = remember { PlayerFrameGrabber() }
    val latestOnVideoStarted by rememberUpdatedState(onVideoStarted)
    val seekBackStepMs = PlayerSeekSteps.normalize(settings.seekBackStepMs).toLong()
    val seekForwardStepMs = PlayerSeekSteps.normalize(settings.seekForwardStepMs).toLong()
    val programIndicator = settings.programIndicator
    val clockAlwaysInHud = settings.clockVisibility == PlayerClockVisibility.ALWAYS
    val clockTopReserve = clockAlwaysInHud && settings.clockPosition.isTop
    val clockBottomReserve = clockAlwaysInHud && settings.clockPosition.isBottom
    val clockTopLeftReserve =
        settings.clockVisibility != PlayerClockVisibility.DISABLED &&
            settings.clockPosition == PlayerClockPosition.TOP_LEFT
    val hiddenChannelIds = uiState.source.hiddenChannelIds
    val activeProviderListId = uiState.activeListId
    val currentTarget = PlaybackTarget(activeProviderListId, channel)
    val seriesParent = remember(channel.id, channel.kind, channel.seriesId, channel.stalker) {
        if (channel.kind == ChannelKind.SERIES) {
            val parentId = if (channel.episodeNumber != null) {
                channel.seriesId?.takeIf { it.isNotBlank() }?.let { id ->
                    if (channel.stalker) "stalker-series-$id" else "series-$id"
                } ?: channel.id
            } else {
                channel.id
            }
            channel.copy(
                id = parentId,
                name = channel.name.substringBefore(" · ").trim().ifEmpty { channel.name },
                kind = ChannelKind.SERIES,
                seasonNumber = null,
                episodeNumber = null,
            )
        } else {
            null
        }
    }
    val favoriteChannel = seriesParent ?: channel
    val isFavorite = favoriteChannel.id in uiState.source.favorites
    var subtitleMetadata by remember(channel.id, seriesParent?.id) { mutableStateOf<OmdbMetadata?>(null) }
    LaunchedEffect(channel.id, seriesParent?.id) {
        val metadataTarget = seriesParent ?: channel
        subtitleMetadata = if (metadataTarget.kind == ChannelKind.LIVE) {
            null
        } else {
            try {
                viewModel.loadOmdbMetadata(metadataTarget)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
    }
    val uncategorizedLabel = stringResource(R.string.player_uncategorized)
    val appContext = context.applicationContext
    val subtitleRepository = remember(appContext) {
        val versionName = runCatching {
            appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
        }.getOrNull()
        SubtitleRepository(
            cache = SubtitleCache(File(appContext.filesDir, "subtitles")),
            client = OpenSubtitlesClient(userAgent = OpenSubtitlesClient.userAgentFor(versionName)),
        )
    }
    val externalSubtitleLabel = stringResource(R.string.im_subtitle_external_label)
    val autoSubtitleAppliedNotice = stringResource(R.string.im_subtitle_auto_applied)
    val subtitleAppliedNotice = stringResource(R.string.im_subtitle_applied)
    val subtitleApplyFailedNotice = stringResource(R.string.im_subtitle_apply_failed)
    val subtitleNoneFoundNotice = stringResource(R.string.im_subtitle_none_found)

    var isPlaying by remember { mutableStateOf(false) }
    var isPlayWhenReady by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var videoWidth by remember { mutableIntStateOf(0) }
    var videoHeight by remember { mutableIntStateOf(0) }
    var isBuffering by remember { mutableStateOf(true) }
    val isSeriesEpisode = channel.kind == ChannelKind.SERIES && channel.episodeNumber != null
    val isResumable = channel.kind != ChannelKind.LIVE
    val now by rememberImNow(30_000L)
    val isWidePlayer = rememberIsTvLayout()
    val epgPrograms = remember(channel.id, uiState.epg) {
        if (channel.kind == ChannelKind.LIVE) {
            uiState.epg.programsFor(channel).sortedBy { it.startMs }
        } else {
            emptyList()
        }
    }
    val epgCurrent = epgPrograms.firstOrNull { now >= it.startMs && now < it.endMs }
    val epgNext = epgPrograms.firstOrNull { it.startMs > now }
    val programTitle = when {
        channel.isArchivePlayback -> channel.name
        channel.kind == ChannelKind.LIVE -> epgCurrent?.title ?: TvGuideState.EPG_EMPTY
        isSeriesEpisode && channel.episodeNumber != null -> stringResource(
            R.string.player_season_episode,
            channel.seasonNumber ?: 1,
            channel.episodeNumber,
        ) + " · " + channel.name
        else -> channel.name
    }
    val savedPositionMs = remember(channel.id) {
        if (isResumable) viewModel.playbackPosition(channel.id) else 0L
    }
    var resumeChecked by remember(channel.id) { mutableStateOf(false) }
    var resumeNotice by remember(channel.id) { mutableStateOf<String?>(null) }
    var resumePromptMs by remember(channel.id) { mutableLongStateOf(0L) }
    var resumePromptChoice by remember(channel.id) { mutableIntStateOf(0) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var engineStatus by remember { mutableStateOf("INIT") }
    var externalNotice by remember { mutableStateOf<String?>(null) }
    var isFullscreen by remember { mutableStateOf(true) }
    var controlsVisible by remember { mutableStateOf(false) }
    var seekHudVisible by remember { mutableStateOf(false) }
    var seekHudTick by remember { mutableIntStateOf(0) }
    var gestureNotice by remember { mutableStateOf<String?>(null) }
    var gestureNoticeTick by remember { mutableIntStateOf(0) }
    var channelListOpen by remember { mutableStateOf(false) }
    var historyListOpen by remember { mutableStateOf(false) }
    var seriesPanelOpen by remember { mutableStateOf(false) }
    var seriesPanelZoneEpisodes by remember { mutableStateOf(false) }
    var seriesPanelSeasonIndex by remember { mutableIntStateOf(0) }
    var seriesPanelEpisodeIndex by remember { mutableIntStateOf(0) }
    val seriesParentId = seriesParent?.seriesId
    val visibleSeriesEpisodes = remember(uiState.activeSeriesEpisodes, hiddenChannelIds, seriesParentId) {
        uiState.activeSeriesEpisodes.filter { episode ->
            episode.channel.seriesId == seriesParentId &&
                !ChannelVisibility.isHidden(episode.channel, hiddenChannelIds)
        }
    }
    val seriesSeasons = remember(visibleSeriesEpisodes) {
        seasonsForEpisodes(visibleSeriesEpisodes)
    }
    val safeSeriesSeasonIndex = seriesPanelSeasonIndex.coerceIn(0, (seriesSeasons.size - 1).coerceAtLeast(0))
    val activeSeriesSeason = seriesSeasons.getOrNull(safeSeriesSeasonIndex)
    val activeSeasonEpisodes = activeSeriesSeason?.episodes.orEmpty()
    val safeSeriesEpisodeIndex = seriesPanelEpisodeIndex.coerceIn(0, (activeSeasonEpisodes.size - 1).coerceAtLeast(0))
    val seriesEpisodeLabel = channel.name
    val seekHudTitle = if (isSeriesEpisode) seriesEpisodeLabel else programTitle
    var pickerIndex by remember { mutableStateOf(0) }
    var pickerGroup by remember { mutableStateOf<String?>(null) }
    var pickerGroupsOpen by remember { mutableStateOf(false) }
    var pickerGroupIndex by remember { mutableIntStateOf(0) }
    var pickerEpgFocused by remember { mutableStateOf(false) }
    var pickerProgramIndex by remember { mutableIntStateOf(0) }
    val pickerCenterHold = remember { ImCenterHold() }
    var historyIndex by remember { mutableIntStateOf(0) }
    var historyFooterIndex by remember { mutableIntStateOf(-1) }
    var historyTopIndex by remember { mutableIntStateOf(-1) }
    var resolvingHistoryId by remember { mutableStateOf<String?>(null) }
    var historyNotice by remember { mutableStateOf<String?>(null) }
    val playerScope = rememberCoroutineScope()
    var sleepTimerDialogOpen by remember { mutableStateOf(false) }
    var showChannelBanner by remember(channel.id) { mutableStateOf(true) }
    var bannerProgramTitle by remember(channel.id) { mutableStateOf<String?>(null) }
    var showInfoBanner by remember { mutableStateOf(false) }
    var bannerRequest by remember { mutableIntStateOf(0) }
    var interactionTick by remember { mutableStateOf(0) }
    val pickerListState = rememberLazyListState()
    val historyListState = rememberLazyListState()
    val recentChannelsLimit = RecentChannels.normalize(settings.recentChannelsLimit)
    val historyItems = remember(
        uiState.source.history,
        uiState.source.channels,
        uiState.source.playbackPositions,
        hiddenChannelIds,
        recentChannelsLimit,
    ) {
        PlayerHistory.build(
            history = uiState.source.history,
            channels = uiState.source.channels,
            positions = uiState.source.playbackPositions,
            hidden = hiddenChannelIds,
            limit = recentChannelsLimit,
        )
    }
    val seriesResumeTarget = remember(seriesParent?.id, uiState.source.history) {
        seriesParent?.let { SeriesResume.lastWatched(uiState.source.history, it) }
    }
    fun seriesEpisodeIndexForSeason(index: Int): Int {
        val season = seriesSeasons.getOrNull(index) ?: return 0
        val target = seriesResumeTarget ?: return 0
        if (season.seasonNumber != target.seasonNumber) return 0
        return season.episodes.indexOfFirst { it.episodeNumber == target.episodeNumber }
            .takeIf { it >= 0 } ?: 0
    }
    val pickerLiveChannels = remember(uiState.source.channels, hiddenChannelIds) {
        ChannelFilters.forTab(
            uiState.source.channels,
            ChannelKind.LIVE,
            emptySet(),
            hidden = hiddenChannelIds,
        )
    }
    val pickerProviderGroups = remember(pickerLiveChannels, uiState.source.providerGroups, uiState.source.hiddenGroups) {
        val hidden = uiState.source.hiddenGroups.live
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        ChannelFilters.groups(pickerLiveChannels, uiState.source.providerGroups.live, hidden)
    }
    val categoryTargets = remember(scopeCategoryId, uiState.resolvedCategories) {
        if (scopeCategoryId == null) {
            emptyList<PlaybackTarget>()
        } else {
            uiState.resolvedCategories.firstOrNull { it.id == scopeCategoryId }
                ?.entries
                ?.mapNotNull { entry ->
                    val entryChannel = entry.channel
                    if (entry.providerActive && entryChannel != null) {
                        PlaybackTarget(entry.listId, entryChannel)
                    } else {
                        null
                    }
                }
                .orEmpty()
        }
    }
    val currentLiveTargets = remember(pickerLiveChannels, activeProviderListId) {
        pickerLiveChannels.map { PlaybackTarget(activeProviderListId, it) }
    }
    val pickerGroupIds = remember(pickerProviderGroups, uiState.resolvedCategories) {
        PlayerPickerGroups.groupIds(
            categories = uiState.resolvedCategories,
            providerGroups = pickerProviderGroups,
        )
    }
    val pickerGroupCounts = remember(
        pickerGroupIds,
        currentLiveTargets,
        uiState.source.favorites,
        uiState.resolvedCategories,
    ) {
        pickerGroupIds.associateWith { group ->
            PlayerPickerGroups.groupCount(
                group = group,
                currentLiveTargets = currentLiveTargets,
                favorites = uiState.source.favorites,
                categories = uiState.resolvedCategories,
            )
        }
    }
    val pickerCategoryLabels = remember(uiState.resolvedCategories) {
        uiState.resolvedCategories.associate {
            PlayerPickerGroups.categoryGroupId(it.id) to it.name
        }
    }
    val activePickerGroup = PlayerPickerGroups.activeGroup(pickerGroup, scopeCategoryId)
    val canBrowsePickerGroups = PlayerPickerGroups.canBrowseGroups(channel.kind, pickerGroupIds)
    val pickerTargets = remember(
        scopeCategoryId,
        categoryTargets,
        zapTargets,
        pickerGroup,
        channel.kind,
        currentLiveTargets,
        uiState.source.favorites,
        uiState.resolvedCategories,
    ) {
        val group = pickerGroup
        when {
            group != null && channel.kind == ChannelKind.LIVE ->
                PlayerPickerGroups.targetsForGroup(
                    group = group,
                    currentLiveTargets = currentLiveTargets,
                    favorites = uiState.source.favorites,
                    categories = uiState.resolvedCategories,
                )

            scopeCategoryId != null -> categoryTargets.ifEmpty { zapTargets }
            else -> zapTargets
        }
    }
    val pickerPreview = pickerTargets.getOrNull(
        pickerIndex.coerceIn(0, (pickerTargets.size - 1).coerceAtLeast(0)),
    )?.channel
    val pickerPrograms = remember(pickerPreview?.id, uiState.epg.channelPrograms, now) {
        PlayerChannels.selectablePrograms(uiState.epg.programsFor(pickerPreview), now)
    }
    val playFocus = remember { FocusRequester() }
    val rootFocus = remember { FocusRequester() }
    val activity = remember(context) { context.findActivity() }
    DisposableEffect(activity) {
        val window = activity?.window
        val originalBrightness = window?.attributes?.screenBrightness
        onDispose {
            if (window != null && originalBrightness != null) {
                runCatching {
                    val params = window.attributes
                    params.screenBrightness = originalBrightness
                    window.attributes = params
                }
            }
        }
    }
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    var isInPip by remember { mutableStateOf(activity?.isInPictureInPictureMode == true) }
    var aspectMode by remember(channel.id) { mutableStateOf(settings.videoAspect) }
    var playbackSpeed by remember(channel.id) { mutableFloatStateOf(1f) }
    var audioTracks by remember { mutableStateOf<List<TrackChoice>>(emptyList()) }
    var textTracks by remember { mutableStateOf<List<TrackChoice>>(emptyList()) }
    var audioSelection by remember { mutableIntStateOf(-1) }
    var textSelection by remember { mutableIntStateOf(-1) }
    var reconnectAttempt by remember(channel.id) { mutableIntStateOf(0) }
    var reconnectMessage by remember { mutableStateOf<String?>(null) }
    var reconnectRequest by remember { mutableIntStateOf(0) }
    var nextCountdown by remember(channel.id) { mutableIntStateOf(0) }
    var centerLongConsumed by remember { mutableStateOf(false) }
    var centerPressActive by remember { mutableStateOf(false) }
    var zapDigits by remember { mutableStateOf("") }
    var archiveOpen by remember { mutableStateOf(false) }
    val subtitleDelayUs = remember(channel.id) { AtomicLong(0L) }
    var subtitleDelayMs by remember(channel.id) { mutableLongStateOf(0L) }
    var attachedSubtitleLabel by remember(channel.id) { mutableStateOf<String?>(null) }
    var manualTextChoice by remember(channel.id) { mutableStateOf(false) }
    var manualAudioChoice by remember(channel.id) { mutableStateOf(false) }
    var autoSubtitleSearchStarted by remember(channel.id) { mutableStateOf(false) }
    var autoSubtitleSearchTrigger by remember(channel.id) { mutableIntStateOf(0) }
    var tracksVersion by remember(channel.id) { mutableIntStateOf(0) }
    var externalSubtitleCues by remember(channel.id) { mutableStateOf<List<SubtitleCue>>(emptyList()) }
    var externalSubtitleActive by remember(channel.id) { mutableStateOf(false) }
    var videoBadge by remember(channel.id) { mutableStateOf<String?>(null) }
    var subtitleDialogOpen by remember { mutableStateOf(false) }
    var subtitleSearchDialogOpen by remember { mutableStateOf(false) }
    var multiScreenPickerOpen by remember { mutableStateOf(false) }
    var exitConfirmOpen by remember { mutableStateOf(false) }
    var lastExitBackAtMs by remember { mutableLongStateOf(0L) }
    var exitHintVisible by remember { mutableStateOf(false) }
    var exitHintTick by remember { mutableIntStateOf(0) }
    val nextFocus = remember { FocusRequester() }
    val nextEpisodeTarget = remember(
        channel.id,
        channel.kind,
        channel.episodeNumber,
        visibleSeriesEpisodes,
        zapTargets,
        activeProviderListId,
    ) {
        if (channel.kind != ChannelKind.SERIES || channel.episodeNumber == null) {
            null
        } else {
            val episodes = visibleSeriesEpisodes
                .map { it.channel }
                .sortedWith(compareBy({ it.seasonNumber ?: 0 }, { it.episodeNumber ?: 0 }))
            if (episodes.isNotEmpty()) {
                val index = episodes.indexOfFirst { it.id == channel.id }
                if (index >= 0) {
                    episodes.getOrNull(index + 1)?.let { PlaybackTarget(activeProviderListId, it) }
                } else {
                    null
                }
            } else {
                val index = PlayerChannels.targetIndex(zapTargets, activeProviderListId, channel.id)
                if (index >= 0) {
                    zapTargets.getOrNull(index + 1)?.takeIf { it.channel.kind == ChannelKind.SERIES }
                } else {
                    null
                }
            }
        }
    }
    val latestNextEpisode by rememberUpdatedState(nextEpisodeTarget)
    val latestSettings by rememberUpdatedState(settings)

    val httpClient = remember(streamUrl, streamHeaders) {
        createPlayerHttpClient()
    }
    val exoPlayer = remember(streamUrl, streamHeaders, httpClient, settings.bufferMs, settings.userAgent) {
        JarvisLog.i(
            "PLAYER setup id=${channel.id} url=${PlayerUrls.maskStreamUrl(streamUrl)} " +
                "headers=${streamHeaders.keys.sorted()} bufferMs=${settings.bufferMs}"
        )
        createStreamExoPlayer(
            context = context,
            streamUrl = streamUrl,
            streamHeaders = streamHeaders,
            settings = settings,
            httpClient = httpClient,
            subtitleDelayUsProvider = { subtitleDelayUs.get() },
        )
    }

    DisposableEffect(exoPlayer, httpClient) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                JarvisLog.i("PLAYER playing=$playing")
                isPlaying = playing
            }

            override fun onPlayWhenReadyChanged(playWhenReadyValue: Boolean, reason: Int) {
                isPlayWhenReady = playWhenReadyValue
                if (!playWhenReadyValue && !isInPip && resumePromptMs <= 0L) {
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
                    reconnectAttempt = 0
                    reconnectMessage = null
                    val duration = exoPlayer.duration.takeIf { it > 0L } ?: 0L
                    durationMs = duration
                    JarvisLog.i("PLAYER ready durationMs=$durationMs")
                    if (isResumable && !resumeChecked) {
                        resumeChecked = true
                        if (savedPositionMs > 0L) {
                            val target = PlayerSeek.resumePosition(savedPositionMs, duration)
                            if (target > 0L) {
                                when (PlayerResume.mode(channel.kind)) {
                                    PlayerResumeMode.AUTO -> {
                                        exoPlayer.seekTo(target)
                                        positionMs = target
                                        resumeNotice = context.getString(
                                            R.string.player_resumed_from,
                                            PlayerSeek.formatTime(target),
                                        )
                                        exoPlayer.play()
                                        JarvisLog.i(
                                            "PLAYER resume auto id=${channel.id} savedMs=$savedPositionMs " +
                                                "targetMs=$target durationMs=$duration"
                                        )
                                    }
                                    PlayerResumeMode.PROMPT -> {
                                        resumePromptMs = target
                                        resumePromptChoice = 0
                                        controlsVisible = false
                                        exoPlayer.pause()
                                        JarvisLog.i(
                                            "PLAYER resume prompt id=${channel.id} savedMs=$savedPositionMs " +
                                                "targetMs=$target durationMs=$duration"
                                        )
                                    }
                                    PlayerResumeMode.NONE -> Unit
                                }
                            } else {
                                if (exoPlayer.currentPosition != 0L) exoPlayer.seekTo(0L)
                                positionMs = 0L
                                JarvisLog.i(
                                    "PLAYER resume reset id=${channel.id} savedMs=$savedPositionMs " +
                                        "targetMs=0 durationMs=$duration"
                                )
                            }
                        }
                    }
                }
                if (playbackState == Player.STATE_ENDED && isResumable) {
                    isPlayWhenReady = false
                    viewModel.clearPlaybackPosition(channel.id)
                    JarvisLog.i("PLAYER ended clear position id=${channel.id}")
                    val hasNextEpisode = channel.kind == ChannelKind.SERIES &&
                        channel.episodeNumber != null &&
                        latestSettings.autoplayNext &&
                        latestNextEpisode != null
                    if (hasNextEpisode) {
                        nextCountdown = NEXT_EPISODE_COUNTDOWN_S
                        controlsVisible = true
                        interactionTick += 1
                        JarvisLog.i(
                            "PLAYER next episode countdown id=${channel.id} next=${latestNextEpisode?.channel?.id}"
                        )
                    } else {
                        controlsVisible = true
                        interactionTick += 1
                    }
                }
                isPlaying = exoPlayer.isPlaying
            }

            override fun onTracksChanged(tracks: Tracks) {
                val audios = collectTrackChoices(tracks, C.TRACK_TYPE_AUDIO)
                val texts = collectTrackChoices(tracks, C.TRACK_TYPE_TEXT)
                audioTracks = audios
                textTracks = texts
                if (audioSelection >= audios.size) audioSelection = -1
                if (textSelection >= texts.size) textSelection = -1
                val selectedVideo = tracks.groups
                    .firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.length > 0 }
                    ?.let { group ->
                        val index = (0 until group.length).firstOrNull { group.isTrackSelected(it) }
                            ?: (0 until group.length).firstOrNull { group.isTrackSupported(it) }
                        index?.let { group.getTrackFormat(it) }
                    }
                videoBadge = if (selectedVideo != null) {
                    PlayerVideoLabels.badge(
                        VideoFormatInfo(
                            mimeType = selectedVideo.sampleMimeType,
                            codecs = selectedVideo.codecs,
                            colorTransfer = selectedVideo.colorInfo?.colorTransfer,
                        ),
                    )
                } else {
                    null
                }
                tracksVersion += 1
                JarvisLog.i(
                    "PLAYER tracks audio=${audios.size} text=${texts.size} " +
                        "audioLabel=${audios.getOrNull(audioSelection)?.label ?: "auto"} " +
                        "videoBadge=${videoBadge ?: "none"}"
                )
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                videoWidth = videoSize.width
                videoHeight = videoSize.height
            }

            override fun onRenderedFirstFrame() {
                latestOnVideoStarted()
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
                val errorText = if (httpCode != null) {
                    context.getString(R.string.player_playback_error_http, httpCode, error.errorCodeName)
                } else {
                    context.getString(R.string.player_playback_error, error.errorCodeName)
                }
                if (
                    channel.kind == ChannelKind.LIVE &&
                    !channel.isArchivePlayback &&
                    latestSettings.autoReconnect &&
                    reconnectAttempt < MAX_RECONNECT_ATTEMPTS
                ) {
                    reconnectAttempt += 1
                    reconnectMessage = context.getString(
                        R.string.player_reconnecting,
                        reconnectAttempt,
                        MAX_RECONNECT_ATTEMPTS,
                    )
                    playbackError = null
                    reconnectRequest += 1
                    JarvisLog.i(
                        "PLAYER reconnect schedule attempt=$reconnectAttempt reason=error id=${channel.id}"
                    )
                } else {
                    playbackError = errorText
                    viewModel.reportPlaybackFailure(channel, errorText)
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
        videoWidth = exoPlayer.videoSize.width
        videoHeight = exoPlayer.videoSize.height
        onDispose {
            if (isResumable) {
                val duration = exoPlayer.duration.takeIf { it > 0L } ?: durationMs
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                if (duration > 0L && pos >= duration - PlayerSeek.END_MARGIN_MS) {
                    viewModel.clearPlaybackPosition(channel.id)
                    JarvisLog.i("PLAYER position clear reason=dispose id=${channel.id} positionMs=$pos")
                } else {
                    PlayerSeek.saveablePosition(pos, duration)?.let { saveable ->
                        viewModel.savePlaybackPosition(channel.id, saveable, duration)
                        JarvisLog.i(
                            "PLAYER position save reason=dispose id=${channel.id} positionMs=$saveable " +
                                "durationMs=$duration"
                        )
                    }
                }
            }
            JarvisLog.i("PLAYER release id=${channel.id}")
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            // Local lifecycle cleanup only; dispose after player release.
            shutdownPlayerHttpClient(httpClient)
        }
    }

    LaunchedEffect(isBuffering, playbackError, isPlayWhenReady) {
        if (playbackError != null) {
            latestOnVideoStarted()
        } else if (!isBuffering && isPlayWhenReady) {
            delay(250)
            latestOnVideoStarted()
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
            seriesPanelOpen = false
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

    LaunchedEffect(isFullscreen, controlsVisible, playbackError) {
        if (playbackError != null) return@LaunchedEffect
        if (!isFullscreen || controlsVisible) {
            runCatching { playFocus.requestFocus() }
        } else {
            runCatching { rootFocus.requestFocus() }
        }
    }

    LaunchedEffect(
        isFullscreen,
        controlsVisible,
        playbackError,
        interactionTick,
        isPlayWhenReady,
        nextCountdown,
        resumePromptMs,
        settings.hudDuration,
    ) {
        if (isFullscreen && controlsVisible && playbackError == null && isPlayWhenReady && nextCountdown <= 0 && resumePromptMs <= 0L) {
            delay(settings.hudDuration.durationMs)
            controlsVisible = false
        }
    }

    LaunchedEffect(exoPlayer, playbackSpeed) {
        exoPlayer.setPlaybackSpeed(playbackSpeed)
    }

    LaunchedEffect(reconnectRequest) {
        if (reconnectRequest > 0) {
            delay(3000)
            if (playbackError == null) {
                JarvisLog.i("PLAYER reconnect attempt=$reconnectAttempt id=${channel.id}")
                runCatching {
                    exoPlayer.prepare()
                    exoPlayer.play()
                }
            }
        }
    }

    LaunchedEffect(isBuffering, reconnectRequest, channel.id) {
        if (
            !isBuffering ||
            channel.kind != ChannelKind.LIVE ||
            channel.isArchivePlayback ||
            !settings.autoReconnect
        ) {
            return@LaunchedEffect
        }
        delay(STALL_RECONNECT_MS)
        if (
            exoPlayer.playbackState == Player.STATE_BUFFERING &&
            reconnectAttempt < MAX_RECONNECT_ATTEMPTS &&
            playbackError == null
        ) {
            reconnectAttempt += 1
            reconnectMessage = context.getString(
                R.string.player_reconnecting,
                reconnectAttempt,
                MAX_RECONNECT_ATTEMPTS,
            )
            reconnectRequest += 1
            JarvisLog.i(
                "PLAYER reconnect schedule attempt=$reconnectAttempt reason=stall id=${channel.id}"
            )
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

    LaunchedEffect(channel.id, epgCurrent?.title) {
        if (channel.kind == ChannelKind.LIVE && bannerProgramTitle == null) {
            epgCurrent?.title?.let { bannerProgramTitle = it }
        }
    }

    LaunchedEffect(channel.id, bannerProgramTitle, programIndicator) {
        if (!programIndicator.showsBanner) {
            showChannelBanner = false
            return@LaunchedEffect
        }
        showChannelBanner = true
        delay(programIndicator.bannerDurationMs)
        showChannelBanner = false
    }

    LaunchedEffect(bannerRequest) {
        if (bannerRequest > 0) {
            delay(6_000L)
            showInfoBanner = false
        }
    }

    LaunchedEffect(channelListOpen, pickerIndex, pickerGroup, pickerTargets.size) {
        if (channelListOpen && pickerTargets.isNotEmpty()) {
            val target = (pickerIndex.coerceIn(0, pickerTargets.lastIndex) - 2).coerceAtLeast(0)
            pickerListState.scrollToItem(target)
        }
    }
    LaunchedEffect(pickerPreview?.id) {
        pickerProgramIndex = 0
    }
    LaunchedEffect(pickerPrograms.size) {
        if (pickerPrograms.isEmpty()) {
            pickerProgramIndex = 0
        } else {
            pickerProgramIndex = pickerProgramIndex.coerceIn(0, pickerPrograms.lastIndex)
        }
    }
    LaunchedEffect(channelListOpen, pickerPreview?.id) {
        if (channelListOpen) pickerPreview?.let { viewModel.ensureEpg(it) }
    }
    LaunchedEffect(historyListOpen, historyIndex, historyItems.size) {
        if (historyListOpen && historyItems.isNotEmpty()) {
            val target = (historyIndex.coerceIn(0, historyItems.lastIndex) - 2).coerceAtLeast(0)
            historyListState.scrollToItem(target)
        }
    }
    LaunchedEffect(historyListOpen, historyItems.size) {
        if (historyItems.isEmpty()) {
            historyIndex = 0
            historyFooterIndex = -1
            historyTopIndex = -1
        } else if (historyIndex > historyItems.lastIndex) {
            historyIndex = historyItems.lastIndex
        }
    }
    LaunchedEffect(channel.id) {
        if (channel.kind == ChannelKind.LIVE) viewModel.ensureEpg(channel)
    }
    LaunchedEffect(channel.id) {
        val parent = seriesParent
        val hasCurrentEpisode = uiState.activeSeriesEpisodes.any { it.channel.id == channel.id }
        if (parent != null && !hasCurrentEpisode) {
            JarvisLog.i("PLAYER load series episodes series=${parent.seriesId ?: parent.id}")
            viewModel.loadEpisodes(parent)
        }
    }

    BackHandler(enabled = channelListOpen || historyListOpen || seriesPanelOpen) {
        if (channelListOpen) {
            if (pickerGroupsOpen) {
                pickerGroupsOpen = false
            } else {
                JarvisLog.i("PLAYER channel list close")
                channelListOpen = false
                pickerEpgFocused = false
            }
        } else if (seriesPanelOpen) {
            if (seriesPanelZoneEpisodes) {
                seriesPanelZoneEpisodes = false
            } else {
                JarvisLog.i("PLAYER series panel close")
                seriesPanelOpen = false
            }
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
        viewModel.savePlaybackPosition(channel.id, saveable, duration)
        JarvisLog.i(
            "PLAYER position save reason=$reason id=${channel.id} " +
                "positionMs=$saveable durationMs=$duration"
        )
    }

    fun togglePlayPause() {
        JarvisLog.i("PLAYER toggle playPause (playWhenReady=${exoPlayer.playWhenReady})")
        if (exoPlayer.playbackState == Player.STATE_ENDED) {
            exoPlayer.seekTo(0L)
            positionMs = 0L
            exoPlayer.play()
            isPlayWhenReady = true
            return
        }
        if (exoPlayer.playWhenReady) {
            exoPlayer.pause()
            saveCurrentPosition("pause")
        } else {
            exoPlayer.play()
        }
    }

    fun seekBy(deltaMs: Long) {
        if (!isResumable) return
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
        if (!isResumable) return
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

    fun showGestureNotice(text: String) {
        gestureNotice = text
        gestureNoticeTick += 1
    }

    val gestureEnabled = !isInPip &&
        resumePromptMs <= 0L &&
        !channelListOpen &&
        !historyListOpen &&
        !seriesPanelOpen &&
        !exitConfirmOpen &&
        !subtitleDialogOpen &&
        !subtitleSearchDialogOpen &&
        !archiveOpen &&
        !sleepTimerDialogOpen

    val swipeModifier = if (gestureEnabled) {
        Modifier.pointerInput(channel.id) {
            var kind = PlayerGestureKind.NONE
            var decided = false
            var startX = 0f
            var totalDx = 0f
            var totalDy = 0f
            var widthPx = 0f
            var heightPx = 0f
            var startPositionMs = 0L
            var durationAtStartMs = 0L
            var startVolume = 0
            var maxVolume = 0
            var startBrightness = -1f
            detectDragGestures(
                onDragStart = { offset ->
                    kind = PlayerGestureKind.NONE
                    decided = false
                    startX = offset.x
                    totalDx = 0f
                    totalDy = 0f
                    widthPx = size.width.toFloat()
                    heightPx = size.height.toFloat()
                    startPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                    durationAtStartMs = exoPlayer.duration.takeIf { it > 0L } ?: 0L
                    startVolume = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                    maxVolume = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0
                    startBrightness = activity?.window?.attributes?.screenBrightness ?: -1f
                },
                onDrag = { change, dragAmount ->
                    totalDx += dragAmount.x
                    totalDy += dragAmount.y
                    if (!decided) {
                        val next = PlayerGestures.classify(
                            totalDx = totalDx,
                            totalDy = totalDy,
                            startX = startX,
                            width = widthPx,
                            resumable = isResumable,
                            durationMs = durationAtStartMs,
                        )
                        if (next != PlayerGestureKind.NONE) {
                            kind = next
                            decided = true
                        }
                    }
                    when (kind) {
                        PlayerGestureKind.SEEK -> {
                            val target = PlayerGestures.seekPreviewMs(
                                startMs = startPositionMs,
                                dx = totalDx,
                                width = widthPx,
                                durationMs = durationAtStartMs,
                            )
                            showGestureNotice(
                                context.getString(
                                    R.string.player_gesture_seek,
                                    PlayerSeek.formatTime(target),
                                ),
                            )
                        }
                        PlayerGestureKind.VOLUME -> {
                            val fraction = PlayerGestures.verticalFraction(totalDy, heightPx)
                            val index = PlayerGestures.volumeIndex(startVolume, fraction, maxVolume)
                            audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
                            showGestureNotice(
                                context.getString(
                                    R.string.player_gesture_volume,
                                    PlayerGestures.volumePercent(index, maxVolume),
                                ),
                            )
                        }
                        PlayerGestureKind.BRIGHTNESS -> {
                            val act = activity
                            if (act != null) {
                                val fraction = PlayerGestures.verticalFraction(totalDy, heightPx)
                                val brightness = PlayerGestures.brightnessFor(startBrightness, fraction)
                                val params = act.window.attributes
                                params.screenBrightness = brightness
                                act.window.attributes = params
                                showGestureNotice(
                                    context.getString(
                                        R.string.player_gesture_brightness,
                                        PlayerGestures.brightnessPercent(brightness),
                                    ),
                                )
                            }
                        }
                        PlayerGestureKind.NONE -> Unit
                    }
                    if (kind != PlayerGestureKind.NONE) change.consume()
                },
                onDragEnd = {
                    if (kind == PlayerGestureKind.SEEK) {
                        val target = PlayerGestures.seekPreviewMs(
                            startMs = startPositionMs,
                            dx = totalDx,
                            width = widthPx,
                            durationMs = durationAtStartMs,
                        )
                        val delta = target - startPositionMs
                        if (delta != 0L) seekBy(delta)
                    }
                    kind = PlayerGestureKind.NONE
                    decided = false
                },
                onDragCancel = {
                    kind = PlayerGestureKind.NONE
                    decided = false
                    gestureNotice = null
                },
            )
        }
    } else {
        Modifier
    }

    fun chooseResumeContinue() {
        val target = resumePromptMs
        if (target <= 0L) return
        resumePromptMs = 0L
        controlsVisible = false
        exoPlayer.seekTo(target)
        positionMs = target
        resumeNotice = context.getString(R.string.player_resumed_from, PlayerSeek.formatTime(target))
        exoPlayer.play()
        JarvisLog.i("PLAYER resume choice=continue id=${channel.id} targetMs=$target")
    }

    fun chooseResumeStartOver() {
        if (resumePromptMs <= 0L) return
        resumePromptMs = 0L
        controlsVisible = false
        exoPlayer.seekTo(0L)
        positionMs = 0L
        viewModel.clearPlaybackPosition(channel.id)
        exoPlayer.play()
        JarvisLog.i("PLAYER resume choice=start_over id=${channel.id}")
    }

    LaunchedEffect(exoPlayer, isPlaying, isResumable) {
        if (!isResumable) return@LaunchedEffect
        while (true) {
            delay(5000)
            if (exoPlayer.isPlaying) saveCurrentPosition("tick")
        }
    }

    BackHandler(enabled = resumePromptMs > 0L) {
        chooseResumeStartOver()
    }

    LaunchedEffect(resumeNotice) {
        if (resumeNotice != null) {
            delay(4000)
            resumeNotice = null
        }
    }

    LaunchedEffect(gestureNoticeTick) {
        if (gestureNotice != null) {
            delay(1100)
            gestureNotice = null
        }
    }

    fun openPlayerChannelMenu(target: PlaybackTarget, openCategories: Boolean = false) {
        val listId = target.listId ?: activeProviderListId ?: uiState.source.currentListId.orEmpty()
        if (listId.isBlank()) return
        JarvisLog.i(
            "PLAYER channel menu open id=${target.channel.id} list=$listId categories=$openCategories",
        )
        onOpenChannelMenu(target.channel, listId, openCategories)
    }

    fun openChannelList() {
        if (pickerTargets.isEmpty() && !canBrowsePickerGroups) return
        val currentIndex = PlayerChannels.targetIndex(pickerTargets, currentTarget)
        pickerIndex = if (currentIndex >= 0) currentIndex else 0
        pickerGroupsOpen = false
        pickerEpgFocused = false
        pickerProgramIndex = 0
        pickerCenterHold.reset()
        controlsVisible = false
        historyListOpen = false
        channelListOpen = true
        interactionTick += 1
        JarvisLog.i("PLAYER channel list open channels=${pickerTargets.size} index=$pickerIndex group=${activePickerGroup ?: "SCOPE"}")
    }

    fun openPickerGroups() {
        if (!canBrowsePickerGroups) return
        val currentGroup = activePickerGroup
        val previewGroup = pickerPreview?.group?.trim().orEmpty()
        val mappedPreview = if (previewGroup.isEmpty()) ChannelFilters.UNCATEGORIZED else previewGroup
        val currentIndex = currentGroup?.let { pickerGroupIds.indexOf(it) } ?: -1
        val previewIndex = pickerGroupIds.indexOf(mappedPreview)
        pickerGroupIndex = when {
            currentIndex >= 0 -> currentIndex
            previewIndex >= 0 -> previewIndex
            else -> pickerGroupIds.indexOf(ChannelFilters.ALL).coerceAtLeast(0)
        }
        pickerCenterHold.reset()
        pickerGroupsOpen = true
        pickerEpgFocused = false
        interactionTick += 1
        JarvisLog.i("PLAYER channel list groups open groups=${pickerGroupIds.size} index=$pickerGroupIndex")
    }

    fun choosePickerGroup(group: String) {
        pickerGroup = group
        val next = PlayerPickerGroups.targetsForGroup(
            group = group,
            currentLiveTargets = currentLiveTargets,
            favorites = uiState.source.favorites,
            categories = uiState.resolvedCategories,
        )
        val currentIndex = PlayerChannels.targetIndex(next, currentTarget)
        pickerIndex = if (currentIndex >= 0) currentIndex else 0
        pickerCenterHold.reset()
        pickerGroupsOpen = false
        pickerEpgFocused = false
        pickerProgramIndex = 0
        interactionTick += 1
        JarvisLog.i("PLAYER channel list group=${group.take(80)} channels=${next.size} index=$pickerIndex")
    }

    fun openSeriesPanel() {
        if (channel.kind != ChannelKind.SERIES || seriesSeasons.isEmpty()) return
        val seasons = seriesSeasons
        seriesPanelSeasonIndex = seasons.indexOfFirst { it.seasonNumber == (channel.seasonNumber ?: seasons.firstOrNull()?.seasonNumber) }
            .coerceAtLeast(0)
        val eps = seasons.getOrNull(seriesPanelSeasonIndex)?.episodes.orEmpty()
        seriesPanelEpisodeIndex = eps.indexOfFirst { it.episodeNumber == channel.episodeNumber }.coerceAtLeast(0)
        seriesPanelZoneEpisodes = true
        seriesPanelOpen = true
        channelListOpen = false
        historyListOpen = false
        controlsVisible = false
        seekHudVisible = false
        interactionTick += 1
        JarvisLog.i(
            "PLAYER series panel open seasons=${seasons.size} season=${channel.seasonNumber} " +
                "episode=${channel.episodeNumber}"
        )
    }

    fun closeSeriesPanel() {
        JarvisLog.i("PLAYER series panel close")
        seriesPanelOpen = false
    }

    fun openHistoryList() {
        val currentIndex = PlayerHistory.indexOf(historyItems, channel)
        historyIndex = if (currentIndex >= 0) currentIndex else 0
        historyFooterIndex = -1
        historyTopIndex = -1
        resolvingHistoryId = null
        historyNotice = null
        channelListOpen = false
        controlsVisible = false
        seekHudVisible = false
        historyListOpen = true
        interactionTick += 1
        JarvisLog.i("PLAYER history open items=${historyItems.size} index=$historyIndex")
    }

    fun closeHistoryList() {
        if (!historyListOpen) return
        historyListOpen = false
        historyFooterIndex = -1
        historyTopIndex = -1
        resolvingHistoryId = null
        JarvisLog.i("PLAYER history close")
    }

    fun removeSelectedHistoryChannel() {
        val item = historyItems.getOrNull(historyIndex) ?: return
        JarvisLog.i("PLAYER history remove id=${item.entry.channelId}")
        viewModel.removeFromHistory(item.entry.channelId)
    }

    fun selectTarget(target: PlaybackTarget) {
        JarvisLog.i("PLAYER channel select id=${target.channel.id} name=${target.channel.name.take(80)}")
        pickerCenterHold.reset()
        channelListOpen = false
        pickerGroupsOpen = false
        pickerEpgFocused = false
        historyListOpen = false
        seriesPanelOpen = false
        controlsVisible = false
        if (!PlayerChannels.sameTarget(target, currentTarget)) {
            val capturedFrame = if (settings.channelTransition.capturesFrame(switching = true)) {
                frameGrabber.capture()
            } else {
                null
            }
            if (capturedFrame != null) {
                JarvisLog.i("PLAYER transition keepPicture captured=true to=${target.channel.id}")
            }
            onPreviousTargetChange(currentTarget)
            viewModel.playTarget(target) {
                if (capturedFrame != null) onTransitionFrame(capturedFrame)
            }
        }
    }

    fun playHistoryItem(item: PlayerHistoryItem) {
        if (resolvingHistoryId != null) return
        val listId = item.entry.listId ?: activeProviderListId
        val resolvedChannel = item.channel
        if (resolvedChannel != null) {
            historyNotice = null
            selectTarget(PlaybackTarget(listId, resolvedChannel))
            return
        }
        if (!item.isResolvable) {
            historyNotice = context.getString(R.string.player_history_unavailable)
            return
        }
        historyNotice = null
        resolvingHistoryId = item.entry.channelId
        JarvisLog.i(
            "PLAYER history resolve id=${item.entry.channelId} kind=${item.entry.kind} " +
                "series=${item.entry.seriesId} season=${item.entry.seasonNumber} " +
                "episode=${item.entry.episodeNumber}"
        )
        playerScope.launch {
            val resolved = viewModel.resolveHistoryEpisode(item.entry)
            resolvingHistoryId = null
            if (resolved != null) {
                selectTarget(PlaybackTarget(listId, resolved))
            } else {
                historyNotice = context.getString(R.string.player_history_unavailable)
            }
        }
    }

    fun applyAudioSelection(index: Int, markManual: Boolean = true) {
        if (markManual) manualAudioChoice = true
        audioSelection = index
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
        if (index in audioTracks.indices) {
            val choice = audioTracks[index]
            builder.setOverrideForType(TrackSelectionOverride(choice.group, choice.trackIndex))
        }
        exoPlayer.trackSelectionParameters = builder.build()
        JarvisLog.i(
            "PLAYER audio select index=$index label=${audioTracks.getOrNull(index)?.label ?: "auto"} " +
                "manual=$markManual"
        )
    }

    fun cycleAudioSelection() {
        if (audioTracks.isEmpty()) return
        val next = when {
            audioSelection < 0 -> 0
            audioSelection >= audioTracks.lastIndex -> -1
            else -> audioSelection + 1
        }
        applyAudioSelection(next, markManual = true)
    }

    fun applyTextSelection(index: Int, markManual: Boolean = true) {
        if (markManual) manualTextChoice = true
        externalSubtitleActive = false
        textSelection = index
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (index in textTracks.indices) {
            val choice = textTracks[index]
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setOverrideForType(TrackSelectionOverride(choice.group, choice.trackIndex))
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        }
        exoPlayer.trackSelectionParameters = builder.build()
        JarvisLog.i(
            "PLAYER text select index=$index label=${textTracks.getOrNull(index)?.label ?: "off"} " +
                "manual=$markManual"
        )
    }

    fun selectExternalSubtitle(markManual: Boolean = true) {
        if (attachedSubtitleLabel == null || externalSubtitleCues.isEmpty()) return
        if (markManual) manualTextChoice = true
        externalSubtitleActive = true
        textSelection = -1
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        exoPlayer.trackSelectionParameters = builder.build()
        JarvisLog.i("PLAYER text select external manual=$markManual")
    }

    fun updateSubtitleDelay(newDelayMs: Long) {
        val clamped = newDelayMs.coerceIn(-SubtitleDelay.MAX_MS, SubtitleDelay.MAX_MS)
        subtitleDelayMs = clamped
        subtitleDelayUs.set(SubtitleDelay.offsetUs(clamped))
        JarvisLog.i("PLAYER subtitle delay=${SubtitleDelay.format(clamped)}")
    }

    fun attachExternalSubtitle(file: File, auto: Boolean): Boolean {
        if (!SubtitlePolicy.canAttachExternal(channel.kind)) {
            JarvisLog.w("PLAYER external subtitle ignored for live id=${channel.id}")
            return false
        }
        return try {
            // Render the downloaded SRT in our own overlay. Replacing the MediaItem here used
            // to reopen the network stream and could stall/block the provider connection.
            val cues = SubtitleCues.parse(file.readText(Charsets.UTF_8))
            if (cues.isEmpty()) {
                JarvisLog.w("PLAYER external subtitle empty id=${channel.id} file=${file.name}")
                Toast.makeText(context, subtitleApplyFailedNotice, Toast.LENGTH_SHORT).show()
                return false
            }
            attachedSubtitleLabel = externalSubtitleLabel
            externalSubtitleCues = cues
            selectExternalSubtitle(markManual = !auto)
            JarvisLog.i(
                "PLAYER external subtitle attach id=${channel.id} auto=$auto cues=${cues.size} " +
                    "posMs=${exoPlayer.currentPosition.coerceAtLeast(0L)}"
            )
            return true
        } catch (error: Exception) {
            attachedSubtitleLabel = null
            externalSubtitleCues = emptyList()
            externalSubtitleActive = false
            JarvisLog.e("PLAYER external subtitle attach failed id=${channel.id}", error)
            Toast.makeText(context, subtitleApplyFailedNotice, Toast.LENGTH_SHORT).show()
            false
        }
    }

    LaunchedEffect(tracksVersion, settings.preferDolbyAudio, manualAudioChoice) {
        if (tracksVersion <= 0) return@LaunchedEffect
        if (!settings.preferDolbyAudio || manualAudioChoice || audioTracks.isEmpty()) {
            return@LaunchedEffect
        }
        val bestIndex = PlayerAudioPolicy.chooseDolby(
            tracks = audioTracks.map { it.info },
            systemLanguage = Locale.getDefault().language,
        )
        if (bestIndex != null && audioSelection != bestIndex) {
            applyAudioSelection(bestIndex, markManual = false)
        }
    }

    LaunchedEffect(tracksVersion, settings.subtitlesEnabled, manualTextChoice, attachedSubtitleLabel) {
        if (tracksVersion <= 0) return@LaunchedEffect
        if (!settings.subtitlesEnabled || manualTextChoice) return@LaunchedEffect
        val embeddedChoices = textTracks.filterNot { it.external }
        val embeddedTrackInfos = embeddedChoices.map { choice ->
            SubtitleTrackInfo(
                language = choice.info.language,
                label = choice.info.label,
                mimeType = choice.info.mimeType,
            )
        }
        val embeddedIndex = SubtitlePolicy.chooseEmbeddedRomanian(embeddedTrackInfos)
        when (
            val action = SubtitlePolicy.decide(
                enabled = settings.subtitlesEnabled,
                manualChoiceMade = manualTextChoice,
                kind = channel.kind,
                embeddedRomanianIndex = embeddedIndex,
                hasExternalSubtitle = attachedSubtitleLabel != null,
            )
        ) {
            is AutoSubtitleAction.SelectEmbedded -> {
                val choice = embeddedChoices.getOrNull(action.index)
                val actualIndex = if (choice != null) textTracks.indexOf(choice) else -1
                if (actualIndex >= 0 && textSelection != actualIndex) {
                    applyTextSelection(actualIndex, markManual = false)
                }
            }

            AutoSubtitleAction.SearchOnline -> {
                if (!autoSubtitleSearchStarted) {
                    autoSubtitleSearchStarted = true
                    autoSubtitleSearchTrigger += 1
                }
            }

            AutoSubtitleAction.None -> Unit
        }
    }

    LaunchedEffect(autoSubtitleSearchTrigger) {
        if (autoSubtitleSearchTrigger <= 0) return@LaunchedEffect
        val metadataTarget = seriesParent ?: channel
        val metadata = subtitleMetadata ?: if (metadataTarget.kind == ChannelKind.LIVE) {
            null
        } else {
            try {
                viewModel.loadOmdbMetadata(metadataTarget)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
        if (metadata != null) subtitleMetadata = metadata
        val query = SubtitleTitle.fromChannel(
            channel = channel,
            parentName = seriesParent?.name,
            language = settings.subtitleLanguage,
            listId = activeProviderListId,
            imdbId = metadata?.imdbId,
        )
        val result = withContext(Dispatchers.IO) { subtitleRepository.autoPick(query) }
        result.fold(
            onSuccess = { file ->
                if (manualTextChoice || !settings.subtitlesEnabled) {
                    JarvisLog.i("PLAYER subtitle auto discarded id=${channel.id}")
                } else if (file != null) {
                    JarvisLog.i("PLAYER subtitle auto attached id=${channel.id}")
                    attachExternalSubtitle(file, auto = true)
                    Toast.makeText(context, autoSubtitleAppliedNotice, Toast.LENGTH_SHORT).show()
                } else {
                    JarvisLog.i("PLAYER subtitle auto none id=${channel.id}")
                    Toast.makeText(context, subtitleNoneFoundNotice, Toast.LENGTH_SHORT).show()
                }
            },
            onFailure = { error ->
                JarvisLog.w("PLAYER subtitle auto failed id=${channel.id}: ${error.javaClass.simpleName}")
            },
        )
    }

    fun cycleAspect() {
        aspectMode = aspectMode.next()
        JarvisLog.i("PLAYER aspect=${aspectMode.key}")
    }

    fun cycleSpeed() {
        if (channel.kind == ChannelKind.LIVE) return
        val index = PLAYBACK_SPEEDS.indexOfFirst { it == playbackSpeed }
        val next = PLAYBACK_SPEEDS[(index + 1) % PLAYBACK_SPEEDS.size]
        playbackSpeed = next
        JarvisLog.i("PLAYER speed=${formatSpeed(next)}")
    }

    fun playArchive(startMs: Long, endMs: Long) {
        archiveOpen = false
        val archiveChannel = channel.copy(
            id = "${channel.id}-archive-$startMs",
            name = "${channel.name} · ${ImFormat.dateTime(startMs)}",
            archiveStartMs = startMs,
            archiveEndMs = endMs,
        )
        JarvisLog.i("PLAYER archive play id=${channel.id} startMs=$startMs endMs=$endMs")
        selectTarget(PlaybackTarget(activeProviderListId, archiveChannel))
    }

    LaunchedEffect(nextCountdown > 0) {
        if (nextCountdown > 0) {
            controlsVisible = true
            withFrameNanos { }
            runCatching { nextFocus.requestFocus() }
        }
    }

    LaunchedEffect(nextCountdown) {
        if (nextCountdown > 0) {
            delay(1000)
            if (nextCountdown <= 1) {
                nextCountdown = 0
                val next = latestNextEpisode
                if (next != null) {
                    JarvisLog.i("PLAYER next episode auto id=${next.channel.id}")
                    selectTarget(next)
                }
            } else {
                nextCountdown -= 1
            }
        }
    }

    LaunchedEffect(zapDigits) {
        if (zapDigits.isEmpty()) return@LaunchedEffect
        delay(ZAP_DIGIT_TIMEOUT_MS)
        val number = zapDigits.toIntOrNull() ?: 0
        zapDigits = ""
        val target = zapTargets.getOrNull(number - 1)
        if (target != null && !PlayerChannels.sameTarget(target, currentTarget)) {
            JarvisLog.i("PLAYER zap number=$number id=${target.channel.id}")
            selectTarget(target)
        }
    }

    fun zapBy(delta: Int) {
        if (zapTargets.size <= 1) return
        val currentIndex = PlayerChannels.targetIndex(zapTargets, currentTarget)
        val base = if (currentIndex >= 0) currentIndex else 0
        val next = PlayerChannels.stepIndex(base, delta, zapTargets.size)
        val target = zapTargets.getOrNull(next) ?: return
        if (!PlayerChannels.sameTarget(target, currentTarget)) {
            JarvisLog.i("PLAYER zap delta=$delta from=${channel.id} to=${target.channel.id}")
            selectTarget(target)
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
            pickerEpgFocused = false
            historyListOpen = false
            controlsVisible = false
        } else {
            externalNotice = context.getString(R.string.player_pip_unavailable)
            controlsVisible = true
        }
    }

    fun triggerOkShort() {
        interactionTick += 1
        if (controlsVisible) return
        if (seekHudVisible) {
            controlsVisible = true
            return
        }
        val isLive = channel.kind == ChannelKind.LIVE
        val startMenu = settings.osdStartMenu.resolve(
            channelsMenuVisible = settings.osdShowChannels,
            recentMenuVisible = settings.osdShowRecent,
            live = isLive,
            hasChannelsOrEpisodes = (isLive && (pickerTargets.isNotEmpty() || canBrowsePickerGroups)) ||
                (isSeriesEpisode && seriesSeasons.isNotEmpty()),
            hasRecent = historyItems.isNotEmpty(),
        )
        when (startMenu) {
            PlayerOsdStartMenu.CHANNEL_LIST -> {
                if (isSeriesEpisode && seriesSeasons.isNotEmpty()) openSeriesPanel() else openChannelList()
            }
            PlayerOsdStartMenu.RECENT_CHANNELS -> openHistoryList()
            PlayerOsdStartMenu.CONTROLS -> if (isResumable) {
                seekHudVisible = true
                seekHudTick += 1
            } else {
                controlsVisible = true
            }
        }
    }

    fun triggerPreviousChannel() {
        val prev = previousTarget
        if (prev != null && !PlayerChannels.sameTarget(prev, currentTarget)) {
            JarvisLog.i("PLAYER previous channel id=${prev.channel.id}")
            selectTarget(prev)
        }
    }

    fun triggerOkLong() {
        val prev = previousTarget
        if (prev != null && !PlayerChannels.sameTarget(prev, currentTarget)) {
            JarvisLog.i("PLAYER previous channel id=${prev.channel.id}")
            selectTarget(prev)
        } else {
            JarvisLog.i("PLAYER hold center channel menu id=${channel.id}")
            openPlayerChannelMenu(currentTarget)
        }
    }

    fun requestExit() {
        val now = System.currentTimeMillis()
        when (
            PlayerExitGuard.decide(
                mode = settings.exitValidation,
                nowMs = now,
                lastBackAtMs = lastExitBackAtMs.takeIf { it > 0L },
            )
        ) {
            PlayerExitGuard.Decision.ExitNow,
            PlayerExitGuard.Decision.ExitDoubleBack -> {
                lastExitBackAtMs = 0L
                exitHintVisible = false
                JarvisLog.i("UI player back id=${channel.id} exit=${settings.exitValidation.key}")
                onBack()
            }

            PlayerExitGuard.Decision.Confirm -> {
                lastExitBackAtMs = 0L
                exitHintVisible = false
                exitConfirmOpen = true
                JarvisLog.i("UI player exit confirm id=${channel.id}")
            }

            PlayerExitGuard.Decision.FirstBack -> {
                lastExitBackAtMs = now
                exitHintVisible = true
                exitHintTick += 1
                JarvisLog.i("UI player exit double-back hint id=${channel.id}")
            }
        }
    }

    fun exitToRoute(target: PlayerExitRoute) {
        exitConfirmOpen = false
        lastExitBackAtMs = 0L
        exitHintVisible = false
        controlsVisible = false
        JarvisLog.i("UI player exit route=${target.name} id=${channel.id}")
        onExitToRoute(target)
    }

    fun triggerContextBack() {
        if (seekHudVisible) {
            seekHudVisible = false
        } else if (controlsVisible) {
            if (settings.backHidesControlsFirst) {
                controlsVisible = false
            } else {
                requestExit()
            }
        } else {
            requestExit()
        }
    }

    fun performRemoteAction(remoteAction: RemoteAction, triggeredKeyCode: Int = 0) {
        when (remoteAction) {
            RemoteAction.NONE -> Unit
            RemoteAction.OK_CONTEXT -> triggerOkShort()
            RemoteAction.SHOW_HUD -> {
                seekHudVisible = false
                controlsVisible = true
                interactionTick += 1
            }
            RemoteAction.CHANNEL_UP -> zapBy(-1)
            RemoteAction.CHANNEL_DOWN -> zapBy(1)
            RemoteAction.PREVIOUS_CHANNEL -> triggerPreviousChannel()
            RemoteAction.CHANNEL_LIST -> openChannelList()
            RemoteAction.CHANNEL_MENU -> openPlayerChannelMenu(currentTarget)
            RemoteAction.RECENT_OR_EPISODES -> if (isSeriesEpisode) openSeriesPanel() else openHistoryList()
            RemoteAction.FAVORITE -> viewModel.toggleFavoriteChannel(favoriteChannel)
            RemoteAction.SEEK_BACK -> seekBy(-seekBackStepMs)
            RemoteAction.SEEK_FORWARD -> seekBy(seekForwardStepMs)
            RemoteAction.PLAY_PAUSE -> when (triggeredKeyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY -> exoPlayer.play()
                KeyEvent.KEYCODE_MEDIA_PAUSE -> exoPlayer.pause()
                else -> togglePlayPause()
            }
            RemoteAction.SUBTITLES -> subtitleDialogOpen = true
            RemoteAction.AUDIO_TRACKS -> cycleAudioSelection()
            RemoteAction.ASPECT_RATIO -> cycleAspect()
            RemoteAction.RELOAD_STREAM -> reloadStream()
            RemoteAction.PICTURE_IN_PICTURE -> enterPip()
            RemoteAction.PROGRAM_INFO -> {
                controlsVisible = false
                seekHudVisible = false
                showInfoBanner = true
                bannerRequest += 1
            }
            RemoteAction.BACK_CONTEXT -> triggerContextBack()
            RemoteAction.CLOSE_PLAYER -> requestExit()
        }
    }

    BackHandler(
        enabled = !channelListOpen && !historyListOpen && !seriesPanelOpen && resumePromptMs <= 0L,
    ) {
        if (nextCountdown > 0) {
            nextCountdown = 0
            controlsVisible = false
            JarvisLog.i("PLAYER next episode cancelled id=${channel.id}")
        } else {
            triggerContextBack()
        }
    }

    val activeSubtitleLabel = when {
        externalSubtitleActive && attachedSubtitleLabel != null -> attachedSubtitleLabel ?: externalSubtitleLabel
        else -> textTracks.getOrNull(textSelection)?.label ?: stringResource(R.string.player_track_off)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isFullscreen || isInPip) Color.Black else ImColors.Bg)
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

                if (subtitleDialogOpen || subtitleSearchDialogOpen || exitConfirmOpen) {
                    return@onPreviewKeyEvent false
                }

                if (!isInPip && isFullscreen && resumePromptMs > 0L) {
                    if (action == KeyEvent.ACTION_DOWN) {
                        if (native.repeatCount == 0 && (isLeft || isRight)) {
                            resumePromptChoice = if (resumePromptChoice == 0) 1 else 0
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (action == KeyEvent.ACTION_UP) {
                        if (native.repeatCount == 0) {
                            when {
                                isBackKey -> chooseResumeStartOver()
                                isCenterKey && resumePromptMs > 0L -> {
                                    if (resumePromptChoice == 0) chooseResumeContinue() else chooseResumeStartOver()
                                }
                            }
                        }
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent true
                }

                if (
                    PlayerErrorPolicy.errorActionsHandle(
                        keyCode = keyCode,
                        playbackError = playbackError,
                        isFullscreen = isFullscreen,
                        isInPip = isInPip,
                    )
                ) {
                    return@onPreviewKeyEvent false
                }

                if (!isInPip && isFullscreen && channelListOpen) {
                    if (action == KeyEvent.ACTION_DOWN) {
                        if (!isCenterKey) pickerCenterHold.reset()
                        if (pickerGroupsOpen) {
                            when {
                                isUp -> {
                                    if (pickerGroupIds.isNotEmpty()) {
                                        pickerGroupIndex = PlayerChannels.stepIndex(
                                            pickerGroupIndex,
                                            -1,
                                            pickerGroupIds.size,
                                        )
                                        interactionTick += 1
                                    }
                                }

                                isDown -> {
                                    if (pickerGroupIds.isNotEmpty()) {
                                        pickerGroupIndex = PlayerChannels.stepIndex(
                                            pickerGroupIndex,
                                            1,
                                            pickerGroupIds.size,
                                        )
                                        interactionTick += 1
                                    }
                                }

                                isCenterKey -> {
                                    if (native.repeatCount == 0) {
                                        pickerGroupIds.getOrNull(pickerGroupIndex)
                                            ?.let { choosePickerGroup(it) }
                                    }
                                }

                                isRight -> {
                                    pickerGroupsOpen = false
                                }

                                isLeft -> {
                                    if (native.repeatCount == 0) {
                                        JarvisLog.i("PLAYER channel list close")
                                        pickerCenterHold.reset()
                                        pickerGroupsOpen = false
                                        channelListOpen = false
                                        pickerEpgFocused = false
                                    }
                                }
                            }
                        } else if (pickerEpgFocused) {
                            when {
                                isUp -> {
                                    if (pickerPrograms.isNotEmpty()) {
                                        pickerProgramIndex = PlayerChannels.stepIndex(
                                            pickerProgramIndex,
                                            -1,
                                            pickerPrograms.size,
                                        )
                                        interactionTick += 1
                                    }
                                }

                                isDown -> {
                                    if (pickerPrograms.isNotEmpty()) {
                                        pickerProgramIndex = PlayerChannels.stepIndex(
                                            pickerProgramIndex,
                                            1,
                                            pickerPrograms.size,
                                        )
                                        interactionTick += 1
                                    }
                                }

                                isLeft -> {
                                    pickerEpgFocused = false
                                    interactionTick += 1
                                }

                                isRight -> { }

                                isCenterKey -> { }
                            }
                        } else {
                            when {
                                isUp -> {
                                    if (pickerTargets.isNotEmpty()) {
                                        pickerIndex = PlayerChannels.stepIndex(
                                            pickerIndex,
                                            -1,
                                            pickerTargets.size,
                                        )
                                        pickerProgramIndex = 0
                                        interactionTick += 1
                                    }
                                }

                                isDown -> {
                                    if (pickerTargets.isNotEmpty()) {
                                        pickerIndex = PlayerChannels.stepIndex(
                                            pickerIndex,
                                            1,
                                            pickerTargets.size,
                                        )
                                        pickerProgramIndex = 0
                                        interactionTick += 1
                                    }
                                }

                                isCenterKey -> {
                                    val hold = pickerCenterHold.onDown(native.eventTime, native.repeatCount)
                                    if (hold == ImHoldEvent.LONG_PRESS) {
                                        pickerCenterHold.reset()
                                        pickerTargets.getOrNull(pickerIndex)
                                            ?.let { openPlayerChannelMenu(it) }
                                    }
                                }

                                isLeft -> {
                                    pickerCenterHold.reset()
                                    if (canBrowsePickerGroups) {
                                        openPickerGroups()
                                    } else {
                                        JarvisLog.i("PLAYER channel list close")
                                        channelListOpen = false
                                        pickerEpgFocused = false
                                    }
                                }

                                isRight -> {
                                    pickerCenterHold.reset()
                                    val preview = pickerTargets.getOrNull(pickerIndex)?.channel
                                    if (preview?.kind == ChannelKind.LIVE) {
                                        pickerProgramIndex = 0
                                        pickerEpgFocused = true
                                        interactionTick += 1
                                    } else {
                                        JarvisLog.i("PLAYER channel list close")
                                        channelListOpen = false
                                        pickerEpgFocused = false
                                    }
                                }
                            }
                        }
                    } else if (action == KeyEvent.ACTION_UP) {
                        if (isCenterKey && !pickerGroupsOpen && !pickerEpgFocused) {
                            when (pickerCenterHold.onUp(native.eventTime)) {
                                ImHoldEvent.TAP -> pickerTargets.getOrNull(pickerIndex)?.let { selectTarget(it) }
                                ImHoldEvent.LONG_PRESS -> pickerTargets.getOrNull(pickerIndex)
                                    ?.let { openPlayerChannelMenu(it) }

                                else -> Unit
                            }
                        } else if (isBackKey) {
                            pickerCenterHold.reset()
                            if (pickerGroupsOpen) {
                                pickerGroupsOpen = false
                            } else {
                                JarvisLog.i("PLAYER channel list close")
                                channelListOpen = false
                            }
                        }
                    }
                    return@onPreviewKeyEvent true
                }

                if (!isInPip && isFullscreen && seriesPanelOpen) {
                    if (action == KeyEvent.ACTION_DOWN) {
                        when {
                            isUp -> {
                                if (seriesPanelZoneEpisodes) {
                                    if (safeSeriesEpisodeIndex > 0) seriesPanelEpisodeIndex = safeSeriesEpisodeIndex - 1
                                } else if (safeSeriesSeasonIndex > 0) {
                                    seriesPanelSeasonIndex = safeSeriesSeasonIndex - 1
                                    seriesPanelEpisodeIndex = seriesEpisodeIndexForSeason(seriesPanelSeasonIndex)
                                }
                            }

                            isDown -> {
                                if (seriesPanelZoneEpisodes) {
                                    if (safeSeriesEpisodeIndex < activeSeasonEpisodes.lastIndex) {
                                        seriesPanelEpisodeIndex = safeSeriesEpisodeIndex + 1
                                    }
                                } else if (safeSeriesSeasonIndex < seriesSeasons.lastIndex) {
                                    seriesPanelSeasonIndex = safeSeriesSeasonIndex + 1
                                    seriesPanelEpisodeIndex = seriesEpisodeIndexForSeason(seriesPanelSeasonIndex)
                                }
                            }

                            isRight -> {
                                if (!seriesPanelZoneEpisodes && activeSeasonEpisodes.isNotEmpty()) {
                                    seriesPanelZoneEpisodes = true
                                    seriesPanelEpisodeIndex = seriesEpisodeIndexForSeason(safeSeriesSeasonIndex)
                                }
                            }

                            isLeft -> {
                                if (seriesPanelZoneEpisodes) {
                                    seriesPanelZoneEpisodes = false
                                } else {
                                    closeSeriesPanel()
                                }
                            }

                            isCenterKey -> {
                                if (native.repeatCount == 0) {
                                    if (!seriesPanelZoneEpisodes) {
                                        if (activeSeasonEpisodes.isNotEmpty()) {
                                            seriesPanelZoneEpisodes = true
                                            seriesPanelEpisodeIndex = seriesEpisodeIndexForSeason(safeSeriesSeasonIndex)
                                        }
                                    } else {
                                        activeSeasonEpisodes.getOrNull(safeSeriesEpisodeIndex)?.let { episode ->
                                            selectTarget(PlaybackTarget(activeProviderListId, episode.channel))
                                        }
                                    }
                                }
                            }
                        }
                    } else if (action == KeyEvent.ACTION_UP && isBackKey) {
                        if (seriesPanelZoneEpisodes) {
                            seriesPanelZoneEpisodes = false
                        } else {
                            closeSeriesPanel()
                        }
                    }
                    return@onPreviewKeyEvent true
                }

                if (!isInPip && isFullscreen && historyListOpen) {
                    if (action == KeyEvent.ACTION_DOWN) {
                        if (historyTopIndex >= 0) {
                            when {
                                isDown -> {
                                    historyTopIndex = -1
                                    if (historyItems.isNotEmpty()) historyIndex = 0
                                }

                                isLeft -> historyTopIndex = 0

                                isRight -> historyTopIndex = 1

                                isCenterKey -> {
                                    if (native.repeatCount == 0) {
                                        if (historyTopIndex == 0) {
                                            removeSelectedHistoryChannel()
                                        } else {
                                            JarvisLog.i("PLAYER history clear")
                                            viewModel.clearHistory()
                                            historyFooterIndex = -1
                                            historyTopIndex = -1
                                        }
                                    }
                                }
                            }
                        } else if (historyFooterIndex >= 0) {
                            when {
                                isUp -> historyFooterIndex = -1

                                isLeft -> historyFooterIndex = 0

                                isRight -> historyFooterIndex = 1

                                isCenterKey -> {
                                    if (native.repeatCount == 0) {
                                        if (historyFooterIndex == 0) {
                                            removeSelectedHistoryChannel()
                                        } else {
                                            JarvisLog.i("PLAYER history clear")
                                            viewModel.clearHistory()
                                            historyFooterIndex = -1
                                            historyTopIndex = -1
                                        }
                                    }
                                }
                            }
                        } else {
                            when {
                                isUp -> {
                                    if (historyItems.isNotEmpty()) {
                                        if (historyIndex == 0) {
                                            historyTopIndex = 0
                                        } else {
                                            historyIndex = PlayerChannels.stepIndex(
                                                historyIndex,
                                                -1,
                                                historyItems.size,
                                            )
                                        }
                                    }
                                }

                                isDown -> {
                                    if (historyItems.isNotEmpty()) {
                                        if (historyIndex >= historyItems.lastIndex) {
                                            historyFooterIndex = 0
                                        } else {
                                            historyIndex = PlayerChannels.stepIndex(
                                                historyIndex,
                                                1,
                                                historyItems.size,
                                            )
                                        }
                                    }
                                }

                                isCenterKey -> {
                                    if (native.repeatCount == 0) {
                                        historyItems.getOrNull(historyIndex)?.let { item ->
                                            playHistoryItem(item)
                                        }
                                    }
                                }

                                isLeft || isRight -> closeHistoryList()
                            }
                        }
                    } else if (action == KeyEvent.ACTION_UP && isBackKey) {
                        closeHistoryList()
                    }
                    return@onPreviewKeyEvent true
                }

                val isDigitKey = keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9
                val isNumpadDigitKey = keyCode in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9
                if (
                    !isInPip &&
                    isFullscreen &&
                    channel.kind == ChannelKind.LIVE &&
                    !channel.isArchivePlayback &&
                    (isDigitKey || isNumpadDigitKey)
                ) {
                    if (action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) {
                        val digit = if (isDigitKey) {
                            keyCode - KeyEvent.KEYCODE_0
                        } else {
                            keyCode - KeyEvent.KEYCODE_NUMPAD_0
                        }
                        val nextDigits = (zapDigits + digit.toString()).takeLast(4)
                        zapDigits = if (nextDigits == "0") "" else nextDigits
                        controlsVisible = false
                    }
                    return@onPreviewKeyEvent true
                }

                if (!isInPip && isFullscreen && nextCountdown > 0 && isBackKey) {
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                        nextCountdown = 0
                        controlsVisible = false
                        JarvisLog.i("PLAYER next episode cancelled id=${channel.id}")
                    }
                    return@onPreviewKeyEvent true
                }

                if (!isInPip && isFullscreen && !controlsVisible && seekHudVisible && isBackKey) {
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                        seekHudVisible = false
                    }
                    return@onPreviewKeyEvent true
                }

                if (!isInPip && isFullscreen && controlsVisible && isBackKey) {
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                        if (settings.backHidesControlsFirst) {
                            controlsVisible = false
                        } else {
                            requestExit()
                        }
                    }
                    return@onPreviewKeyEvent true
                }

                if (isBackKey) {
                    val backAction = RemoteControl.actionFor(settings.remoteKeyMap, RemoteKey.BACK)
                    if (!isInPip && isFullscreen && backAction != RemoteAction.BACK_CONTEXT) {
                        if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                            performRemoteAction(backAction, keyCode)
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                        requestExit()
                    }
                    return@onPreviewKeyEvent true
                }

                if (!isInPip && action == KeyEvent.ACTION_DOWN && isFullscreen && controlsVisible) {
                    interactionTick += 1
                }
                if (!isInPip && isFullscreen && !controlsVisible && seekHudVisible &&
                    (isLeft || isRight)
                ) {
                    if (action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) {
                        if (isLeft) {
                            seekBy(-seekBackStepMs)
                        } else {
                            seekBy(seekForwardStepMs)
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                val remoteKey = RemoteKey.fromKeyCode(keyCode)
                if (remoteKey != null && !isInPip && isFullscreen) {
                    val override = settings.remoteKeyMap[remoteKey.name]
                    val remoteAction = override ?: remoteKey.defaultAction
                    val shouldHandle = !remoteKey.isNavigation || !controlsVisible
                    val hasMapping = override != null || remoteKey.defaultAction != RemoteAction.NONE
                    if (shouldHandle && hasMapping) {
                        when (remoteAction) {
                            RemoteAction.OK_CONTEXT -> {
                                if (action == KeyEvent.ACTION_DOWN) {
                                    if (native.repeatCount == 0) {
                                        centerPressActive = true
                                        centerLongConsumed = false
                                    } else if (centerPressActive && !centerLongConsumed) {
                                        centerLongConsumed = true
                                        triggerOkLong()
                                    }
                                    return@onPreviewKeyEvent true
                                }
                                if (action == KeyEvent.ACTION_UP) {
                                    if (!centerPressActive) {
                                        centerLongConsumed = false
                                        return@onPreviewKeyEvent true
                                    }
                                    centerPressActive = false
                                    if (centerLongConsumed) {
                                        centerLongConsumed = false
                                        return@onPreviewKeyEvent true
                                    }
                                    if (native.repeatCount == 0) triggerOkShort()
                                    return@onPreviewKeyEvent true
                                }
                                return@onPreviewKeyEvent true
                            }

                            RemoteAction.BACK_CONTEXT -> {
                                if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                                    triggerContextBack()
                                }
                                return@onPreviewKeyEvent true
                            }

                            else -> {
                                if (remoteKey.isNavigation) {
                                    if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) {
                                        performRemoteAction(remoteAction, keyCode)
                                    }
                                } else if (action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) {
                                    performRemoteAction(remoteAction, keyCode)
                                }
                                return@onPreviewKeyEvent true
                            }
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
                            seekBy(-seekBackStepMs)
                            return@onPreviewKeyEvent true
                        }

                        isForwardKey -> {
                            seekBy(seekForwardStepMs)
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
            PlayerVideoSurface(
                exoPlayer = exoPlayer,
                aspectMode = aspectMode,
                subtitleScalePercent = settings.subtitleScalePercent,
                subtitleColor = settings.subtitleColor,
                subtitleOutline = settings.subtitleOutline,
                subtitleBackground = settings.subtitleBackground,
                subtitlePosition = settings.subtitlePosition,
                loadingIndicator = settings.loadingIndicator,
                frameGrabber = frameGrabber,
                useTextureView = settings.channelTransition.requiresTextureView(),
                modifier = Modifier.fillMaxSize(),
            )
            transitionFrame?.let { frame ->
                Image(
                    bitmap = frame.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                )
            }
            ExternalSubtitleOverlay(
                exoPlayer = exoPlayer,
                cues = externalSubtitleCues,
                active = externalSubtitleActive,
                delayMs = subtitleDelayMs,
                scalePercent = settings.subtitleScalePercent,
                textColor = settings.subtitleColor,
                outline = settings.subtitleOutline,
                background = settings.subtitleBackground,
                position = settings.subtitlePosition,
                modifier = Modifier.fillMaxSize(),
            )
            if (!isInPip) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .then(swipeModifier)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { offset ->
                                if (
                                    resumePromptMs <= 0L &&
                                    isResumable &&
                                    !channelListOpen &&
                                    !historyListOpen &&
                                    !seriesPanelOpen
                                ) {
                                    val delta = if (offset.x < size.width / 2f) {
                                        -seekBackStepMs
                                    } else {
                                        seekForwardStepMs
                                    }
                                    seekBy(delta)
                                }
                            },
                            onTap = {
                                if (resumePromptMs > 0L) return@detectTapGestures
                                if (channelListOpen || historyListOpen) {
                                    channelListOpen = false
                                    historyListOpen = false
                                } else {
                                    interactionTick += 1
                                    controlsVisible = !controlsVisible
                                }
                            },
                        )
                    },
            )
            PlayerStatusOverlay(
                playbackError = playbackError,
                isBuffering = isBuffering,
                reconnectMessage = reconnectMessage,
                loadingIndicator = settings.loadingIndicator,
                isPlayWhenReady = isPlayWhenReady,
                playbackEnded = engineStatus == "ENDED",
                resumePromptVisible = resumePromptMs > 0L,
                onOpenVlc = { launchExternal(useVlc = true) },
                onChooseExternalPlayer = { launchExternal(useVlc = false) },
                modifier = Modifier.fillMaxSize(),
            )
            if (resumePromptMs > 0L && !isInPip) {
                PlayerResumePromptOverlay(
                    resumePromptMs = resumePromptMs,
                    resumePromptChoice = resumePromptChoice,
                    onContinue = { chooseResumeContinue() },
                    onStartOver = { chooseResumeStartOver() },
                )
            }
            resumeNotice?.takeIf { !seekHudVisible }?.let { notice ->
                Text(
                    text = notice,
                    color = ImColors.Bg,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 16.dp)
                        .background(ImColors.Accent, RoundedCornerShape(4.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            PlayerGestureNotice(
                notice = gestureNotice,
                modifier = Modifier.align(Alignment.Center),
            )
            if (isResumable && seekHudVisible && !controlsVisible && !channelListOpen && !historyListOpen && !seriesPanelOpen) {
                PlayerSeekHud(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    title = seekHudTitle,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(
                            start = if (
                                settings.clockVisibility != PlayerClockVisibility.DISABLED &&
                                settings.clockPosition.isTop &&
                                settings.clockPosition.isStart
                            ) {
                                140.dp
                            } else {
                                18.dp
                            },
                            end = if (
                                settings.clockVisibility != PlayerClockVisibility.DISABLED &&
                                settings.clockPosition.isTop &&
                                !settings.clockPosition.isStart
                            ) {
                                140.dp
                            } else {
                                18.dp
                            },
                        )
                        .padding(top = 18.dp),
                )
            }
            if (
                ((showChannelBanner && programIndicator.showsBanner) || showInfoBanner) &&
                !controlsVisible &&
                !channelListOpen &&
                !historyListOpen &&
                !seekHudVisible &&
                !seriesPanelOpen
            ) {
                PlayerChannelBanner(
                    channel = channel,
                    program = epgCurrent,
                    indicator = programIndicator,
                    infoRequested = showInfoBanner,
                    uncategorizedLabel = uncategorizedLabel,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(
                            start = 18.dp,
                            top = if (clockTopLeftReserve) 68.dp else 18.dp,
                        ),
                )
            }
            if (PlayerErrorPolicy.showControls(controlsVisible, playbackError)) {
                PlayerControlsOverlay(
                    clockTopReserve = clockTopReserve,
                    clockBottomReserve = clockBottomReserve,
                    settings = settings,
                    channel = channel,
                    uncategorizedLabel = uncategorizedLabel,
                    programTitle = programTitle,
                    epgNext = epgNext,
                    isFavorite = isFavorite,
                    isWidePlayer = isWidePlayer,
                    onToggleFavorite = { viewModel.toggleFavoriteChannel(favoriteChannel) },
                    isSeriesEpisode = isSeriesEpisode,
                    isResumable = isResumable,
                    isPlayWhenReady = isPlayWhenReady,
                    videoBadge = videoBadge,
                    externalNotice = externalNotice,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    seekBackStepMs = seekBackStepMs,
                    seekForwardStepMs = seekForwardStepMs,
                    videoWidth = videoWidth,
                    videoHeight = videoHeight,
                    audioTracks = audioTracks,
                    audioSelection = audioSelection,
                    activeSubtitleLabel = activeSubtitleLabel,
                    aspectLabel = aspectMode.label,
                    playbackSpeed = playbackSpeed,
                    canZap = zapTargets.size > 1,
                    previousTarget = previousTarget,
                    currentTarget = currentTarget,
                    sleepTimerEndAtMs = sleepTimerEndAtMs,
                    playFocus = playFocus,
                    viewModel = viewModel,
                    onBack = onBack,
                    onOpenSleepTimer = { sleepTimerDialogOpen = true },
                    onEnterPip = { enterPip() },
                    onReload = { reloadStream() },
                    onOpenMultiScreen = { multiScreenPickerOpen = true },
                    onOpenChannels = { if (isSeriesEpisode) openSeriesPanel() else openChannelList() },
                    onOpenHistory = { openHistoryList() },
                    onOpenGroups = { openPlayerChannelMenu(currentTarget, openCategories = true) },
                    onSeekBy = { delta -> seekBy(delta) },
                    onSeekToFraction = { fraction -> seekToFraction(fraction) },
                    onTogglePlayPause = { togglePlayPause() },
                    onZapBy = { step -> zapBy(step) },
                    onOpenVlc = { launchExternal(useVlc = true) },
                    onOpenOtherPlayer = { launchExternal(useVlc = false) },
                    onSelectTarget = { target -> selectTarget(target) },
                    onOpenArchive = { archiveOpen = true },
                    onNormalScreen = {
                        isFullscreen = false
                        controlsVisible = true
                    },
                    onCycleAspect = { cycleAspect() },
                    onCycleSpeed = { cycleSpeed() },
                    onCycleAudio = { cycleAudioSelection() },
                    onOpenSubtitles = { subtitleDialogOpen = true },
                )
            }
            val menuOpen = channelListOpen || historyListOpen || seriesPanelOpen
            val showClock = settings.clockVisibility.showsInPlayer(
                controlsVisible = controlsVisible,
                menuOpen = menuOpen,
            ) && !subtitleDialogOpen && !subtitleSearchDialogOpen
            if (showClock) {
                PlayerClockOverlay(
                    position = settings.clockPosition,
                    transparency = settings.clockTransparency,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            PlayerFullscreenPanels(
                seriesPanelOpen = seriesPanelOpen,
                seriesParent = seriesParent,
                seriesSeasons = seriesSeasons,
                activeSeasonEpisodes = activeSeasonEpisodes,
                safeSeriesSeasonIndex = safeSeriesSeasonIndex,
                safeSeriesEpisodeIndex = safeSeriesEpisodeIndex,
                seriesPanelZoneEpisodes = seriesPanelZoneEpisodes,
                isWidePlayer = isWidePlayer,
                onSeasonTap = { index ->
                    seriesPanelSeasonIndex = index
                    seriesPanelEpisodeIndex = seriesEpisodeIndexForSeason(index)
                    seriesPanelZoneEpisodes = false
                },
                onEpisodeTap = { index ->
                    activeSeasonEpisodes.getOrNull(index)?.let { episode ->
                        selectTarget(PlaybackTarget(activeProviderListId, episode.channel))
                    }
                },
                channelListOpen = channelListOpen,
                pickerTargets = pickerTargets,
                pickerIndex = pickerIndex,
                currentTarget = currentTarget,
                pickerListState = pickerListState,
                channel = channel,
                isSeriesEpisode = isSeriesEpisode,
                pickerPrograms = pickerPrograms,
                pickerProgramsLoading = uiState.epg.isLoadingFor(pickerPreview),
                pickerEpgFocused = pickerEpgFocused,
                pickerProgramIndex = pickerProgramIndex,
                canBrowsePickerGroups = canBrowsePickerGroups,
                pickerGroupIds = pickerGroupIds,
                pickerGroupCounts = pickerGroupCounts,
                pickerCategoryLabels = pickerCategoryLabels,
                activePickerGroup = activePickerGroup,
                pickerGroupsOpen = pickerGroupsOpen,
                pickerGroupIndex = pickerGroupIndex,
                onProgramTap = { idx ->
                    pickerProgramIndex = idx
                    pickerEpgFocused = true
                    interactionTick += 1
                },
                onSelectTarget = { selectTarget(it) },
                onChannelLongPress = { openPlayerChannelMenu(it) },
                historyListOpen = historyListOpen,
                historyItems = historyItems,
                historyIndex = historyIndex,
                historyListState = historyListState,
                resolvingHistoryId = resolvingHistoryId,
                historyNotice = historyNotice,
                onHistorySelect = { playHistoryItem(it) },
                onHistoryRemove = { removeSelectedHistoryChannel() },
                onHistoryClear = {
                    JarvisLog.i("PLAYER history clear")
                    viewModel.clearHistory()
                    historyFooterIndex = -1
                    historyTopIndex = -1
                },
                historyFooterIndex = historyFooterIndex,
                historyTopIndex = historyTopIndex,
            )
            }
        } else {
            PlayerEmbeddedLayout(
                channel = channel,
                uncategorizedLabel = uncategorizedLabel,
                settings = settings,
                isFavorite = isFavorite,
                onToggleFavorite = { viewModel.toggleFavoriteChannel(favoriteChannel) },
                viewModel = viewModel,
                sleepTimerEndAtMs = sleepTimerEndAtMs,
                exoPlayer = exoPlayer,
                aspectMode = aspectMode,
                frameGrabber = frameGrabber,
                transitionFrame = transitionFrame,
                swipeModifier = swipeModifier,
                playbackError = playbackError,
                isBuffering = isBuffering,
                reconnectMessage = reconnectMessage,
                isPlayWhenReady = isPlayWhenReady,
                engineStatus = engineStatus,
                resumePromptMs = resumePromptMs,
                externalSubtitleCues = externalSubtitleCues,
                externalSubtitleActive = externalSubtitleActive,
                subtitleDelayMs = subtitleDelayMs,
                gestureNotice = gestureNotice,
                externalNotice = externalNotice,
                streamUrl = streamUrl,
                isResumable = isResumable,
                positionMs = positionMs,
                durationMs = durationMs,
                seekBackStepMs = seekBackStepMs,
                seekForwardStepMs = seekForwardStepMs,
                playFocus = playFocus,
                previousTarget = previousTarget,
                currentTarget = currentTarget,
                aspectLabel = aspectMode.label,
                playbackSpeed = playbackSpeed,
                audioTracks = audioTracks,
                audioSelection = audioSelection,
                activeSubtitleLabel = activeSubtitleLabel,
                onBack = onBack,
                onOpenSleepTimer = { sleepTimerDialogOpen = true },
                onOpenMultiScreen = { multiScreenPickerOpen = true },
                onEnterPip = { enterPip() },
                onOpenVlc = { launchExternal(useVlc = true) },
                onOpenOtherPlayer = { launchExternal(useVlc = false) },
                onSeekBy = { delta -> seekBy(delta) },
                onSeekToFraction = { fraction -> seekToFraction(fraction) },
                onTogglePlayPause = { togglePlayPause() },
                onReload = { reloadStream() },
                onSelectTarget = { target -> selectTarget(target) },
                onOpenArchive = { archiveOpen = true },
                onFullscreen = {
                    isFullscreen = true
                    controlsVisible = true
                    interactionTick += 1
                },
                onCycleAspect = { cycleAspect() },
                onCycleSpeed = { cycleSpeed() },
                onCycleAudio = { cycleAudioSelection() },
                onOpenSubtitles = { subtitleDialogOpen = true },
            )
        }
        if (!isInPip && sleepTimerEndAtMs > 0L) {
            SleepTimerWarning(
                endAtMs = sleepTimerEndAtMs,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 72.dp),
            )
        }
        if (zapDigits.isNotEmpty()) {
            Text(
                text = stringResource(R.string.player_zap_number, zapDigits),
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 18.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ImColors.Accent)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
        PlayerNextEpisodeOverlay(
            countdown = if (isInPip) 0 else nextCountdown,
            target = nextEpisodeTarget,
            nextFocus = nextFocus,
            onPlayNow = {
                val next = nextEpisodeTarget
                nextCountdown = 0
                if (next != null) selectTarget(next)
            },
            onCancel = {
                nextCountdown = 0
                controlsVisible = false
            },
        )
        PlayerExitOverlays(
            hintVisible = exitHintVisible,
            hintTick = exitHintTick,
            confirmOpen = exitConfirmOpen,
            onHintTimeout = {
                exitHintVisible = false
                lastExitBackAtMs = 0L
            },
            onStay = { exitConfirmOpen = false },
            onHistory = {
                exitConfirmOpen = false
                lastExitBackAtMs = 0L
                exitHintVisible = false
                openHistoryList()
            },
            onOpenLive = { exitToRoute(PlayerExitRoute.LIVE) },
            onOpenMovies = { exitToRoute(PlayerExitRoute.MOVIES) },
            onOpenSeries = { exitToRoute(PlayerExitRoute.SERIES) },
            onExit = {
                exitConfirmOpen = false
                lastExitBackAtMs = 0L
                exitHintVisible = false
                JarvisLog.i("UI player exit confirmed id=${channel.id}")
                onBack()
            },
        )
        if (sleepTimerDialogOpen) {
            PlayerSleepTimerDialog(
                activeMinutes = sleepTimerMinutes,
                remainingMs = SleepTimer.remainingMs(sleepTimerEndAtMs, System.currentTimeMillis()),
                onSelectMinutes = { minutes ->
                    sleepTimerDialogOpen = false
                    onSleepTimerChange(minutes)
                },
                onDismiss = { sleepTimerDialogOpen = false },
            )
        }
        PlayerSubtitleMenuHost(
            open = subtitleDialogOpen,
            channelKind = channel.kind,
            textTracks = textTracks,
            textSelection = textSelection,
            externalSubtitleActive = externalSubtitleActive,
            externalAttached = attachedSubtitleLabel != null,
            delayMs = subtitleDelayMs,
            onSelectOff = {
                applyTextSelection(-1, markManual = true)
                subtitleDialogOpen = false
            },
            onSelectEmbedded = { index ->
                applyTextSelection(index, markManual = true)
                subtitleDialogOpen = false
            },
            onSelectExternal = {
                selectExternalSubtitle(markManual = true)
                subtitleDialogOpen = false
            },
            onOpenSearch = {
                subtitleDialogOpen = false
                subtitleSearchDialogOpen = true
            },
            onDelayChange = { newDelayMs -> updateSubtitleDelay(newDelayMs) },
            onDismiss = { subtitleDialogOpen = false },
        )
        PlayerSubtitleSearchHost(
            open = subtitleSearchDialogOpen,
            channel = channel,
            seriesParent = seriesParent,
            listId = activeProviderListId,
            subtitleLanguage = settings.subtitleLanguage,
            imdbId = subtitleMetadata?.imdbId,
            subtitleRepository = subtitleRepository,
            onApplied = { file ->
                if (attachExternalSubtitle(file, auto = false)) {
                    subtitleSearchDialogOpen = false
                    Toast.makeText(context, subtitleAppliedNotice, Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = {
                subtitleSearchDialogOpen = false
                subtitleDialogOpen = true
            },
        )
        if (archiveOpen && !isInPip && channel.hasArchive) {
            PlayerArchiveDialog(
                channel = channel,
                onDismiss = { archiveOpen = false },
                onPlay = { startMs, endMs -> playArchive(startMs, endMs) },
            )
        }
        if (multiScreenPickerOpen && !isInPip) {
            val primaryProviderName = uiState.source.savedLists
                .firstOrNull { it.id == uiState.activeListId }?.name
            val multiScreenCandidates = remember(
                uiState.source.channels,
                uiState.source.hiddenChannelIds,
                uiState.source.hiddenGroups.live,
                uiState.source.favorites,
                uiState.secondaryProviderChannels,
                uiState.activeListId,
                primaryProviderName,
                channel.id,
            ) {
                MultiScreenModels.liveCandidatesAcrossProviders(
                    primaryListId = uiState.activeListId,
                    primaryProviderName = primaryProviderName,
                    primaryChannels = uiState.source.channels,
                    primaryHiddenChannelIds = uiState.source.hiddenChannelIds,
                    primaryHiddenLiveGroups = uiState.source.hiddenGroups.live.toSet(),
                    primaryFavorites = uiState.source.favorites,
                    currentChannel = channel,
                    secondaryProviders = uiState.secondaryProviderChannels,
                )
            }
            MultiScreenPickerDialog(
                candidates = multiScreenCandidates,
                categories = uiState.resolvedCategories,
                onSelect = { candidate ->
                    multiScreenPickerOpen = false
                    viewModel.startMultiScreen(candidate.toTarget())
                },
                onDismiss = { multiScreenPickerOpen = false },
            )
        }
    }
}

@Composable
private fun BoxScope.PlayerControlsOverlay(
    clockTopReserve: Boolean,
    clockBottomReserve: Boolean,
    settings: AppSettings,
    channel: Channel,
    uncategorizedLabel: String,
    programTitle: String,
    epgNext: EpgProgram?,
    isFavorite: Boolean,
    isWidePlayer: Boolean,
    onToggleFavorite: () -> Unit,
    isSeriesEpisode: Boolean,
    isResumable: Boolean,
    isPlayWhenReady: Boolean,
    videoBadge: String?,
    externalNotice: String?,
    positionMs: Long,
    durationMs: Long,
    seekBackStepMs: Long,
    seekForwardStepMs: Long,
    videoWidth: Int,
    videoHeight: Int,
    audioTracks: List<TrackChoice>,
    audioSelection: Int,
    activeSubtitleLabel: String,
    aspectLabel: String,
    playbackSpeed: Float,
    canZap: Boolean,
    previousTarget: PlaybackTarget?,
    currentTarget: PlaybackTarget,
    sleepTimerEndAtMs: Long,
    playFocus: FocusRequester,
    viewModel: JarvisViewModel,
    onBack: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onEnterPip: () -> Unit,
    onReload: () -> Unit,
    onOpenMultiScreen: () -> Unit,
    onOpenChannels: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenGroups: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSeekToFraction: (Float) -> Unit,
    onTogglePlayPause: () -> Unit,
    onZapBy: (Int) -> Unit,
    onOpenVlc: () -> Unit,
    onOpenOtherPlayer: () -> Unit,
    onSelectTarget: (PlaybackTarget) -> Unit,
    onOpenArchive: () -> Unit,
    onNormalScreen: () -> Unit,
    onCycleAspect: () -> Unit,
    onCycleSpeed: () -> Unit,
    onCycleAudio: () -> Unit,
    onOpenSubtitles: () -> Unit,
) {
    Box(
        modifier = Modifier
            .matchParentSize()
            .background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.72f),
                    0.30f to Color.Transparent,
                    0.52f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.94f),
                )
            ),
    )
    Row(
        modifier = Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (clockTopReserve && settings.clockPosition.isStart) {
            Spacer(Modifier.width(84.dp))
        }
        HudButton(
            label = "←",
            onClick = onBack,
            compact = true,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.name,
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${(channel.group?.takeIf { it.isNotBlank() } ?: uncategorizedLabel).uppercase()} · ${channel.kind.name.uppercase()}",
                color = ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 11.sp,
                letterSpacing = 1.2.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        SleepTimerButton(
            endAtMs = sleepTimerEndAtMs,
            onClick = onOpenSleepTimer,
        )
        Spacer(Modifier.width(8.dp))
        HudButton(
            label = if (isFavorite) "★" else "☆",
            onClick = onToggleFavorite,
            accentColor = if (isFavorite) ImColors.Amber else ImColors.Accent,
            compact = true,
        )
        Spacer(Modifier.width(8.dp))
        HudButton(
            label = "PIP",
            onClick = onEnterPip,
            compact = true,
        )
        if (clockTopReserve && !settings.clockPosition.isStart) {
            Spacer(Modifier.width(84.dp))
        }
    }
    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = 22.dp)
            .padding(bottom = if (clockBottomReserve) 68.dp else 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        externalNotice?.let { notice ->
            Text(
                text = notice,
                color = ImColors.Amber,
                fontFamily = FontFamily.SansSerif,
                fontSize = 12.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ImColors.Amber.copy(alpha = 0.12f))
                    .border(1.dp, ImColors.Amber, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(84.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xCC1C2026))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                ImLogo(
                    logoUrl = channel.logo,
                    name = channel.name,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp),
                    letterSize = 20,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.name.uppercase(),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = programTitle,
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            videoBadge?.let { badge ->
                Spacer(Modifier.width(8.dp))
                ImPill(
                    text = badge,
                    selected = true,
                    height = 28.dp,
                    textSize = 11,
                )
            }
            Spacer(Modifier.width(10.dp))
            if (isWidePlayer) {
                PlayerOverlayIconRow(
                    isFavorite = isFavorite,
                    isLive = channel.kind == ChannelKind.LIVE,
                    channelsLabel = if (isSeriesEpisode) stringResource(R.string.player_episodes) else stringResource(R.string.player_channels),
                    onReload = onReload,
                    onPip = onEnterPip,
                    onMultiScreen = onOpenMultiScreen,
                    onChannels = onOpenChannels,
                    onHistory = onOpenHistory,
                    onGroups = onOpenGroups,
                    onToggleFavorite = onToggleFavorite,
                    showChannels = settings.osdShowChannels,
                    showHistory = settings.osdShowRecent,
                    showGroups = settings.osdShowGroups,
                )
            }
        }
        PlayerSeekRow(
            positionMs = positionMs,
            durationMs = durationMs,
            backStepMs = seekBackStepMs,
            forwardStepMs = seekForwardStepMs,
            onSeekBy = onSeekBy,
            onSeekToFraction = onSeekToFraction,
            onTogglePlayPause = onTogglePlayPause,
        )
        if (!isWidePlayer) {
            PlayerOverlayIconRow(
                isFavorite = isFavorite,
                isLive = channel.kind == ChannelKind.LIVE,
                channelsLabel = if (isSeriesEpisode) stringResource(R.string.player_episodes) else stringResource(R.string.player_channels),
                onReload = onReload,
                onPip = onEnterPip,
                onMultiScreen = onOpenMultiScreen,
                onChannels = onOpenChannels,
                onHistory = onOpenHistory,
                onGroups = onOpenGroups,
                onToggleFavorite = onToggleFavorite,
                showChannels = settings.osdShowChannels,
                showHistory = settings.osdShowRecent,
                showGroups = settings.osdShowGroups,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (isWidePlayer) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val nextTitle = epgNext?.title
                    if (channel.kind == ChannelKind.LIVE && !nextTitle.isNullOrBlank()) {
                        ImPill(
                            text = stringResource(R.string.im_player_next, nextTitle),
                            leadingIconRes = R.drawable.ic_skip_next,
                            height = 34.dp,
                            textSize = 12,
                        )
                    }
                    ImPill(
                        text = programTitle,
                        leadingIconRes = R.drawable.ic_clock,
                        height = 34.dp,
                        textSize = 12,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isResumable) {
                        HoldSeekButton(
                            label = "-${PlayerSeekSteps.shortLabel(seekBackStepMs.toInt())}",
                            onStep = { onSeekBy(-seekBackStepMs) },
                            compact = true,
                        )
                    }
                    PlayerIconButton(
                        iconRes = R.drawable.ic_skip_prev,
                        contentDescription = stringResource(R.string.player_channels),
                        onClick = { onZapBy(-1) },
                        enabled = canZap,
                        size = 46.dp,
                    )
                    PlayerPlayButton(
                        isPlaying = isPlayWhenReady,
                        onClick = onTogglePlayPause,
                        modifier = Modifier.focusRequester(playFocus),
                    )
                    PlayerIconButton(
                        iconRes = R.drawable.ic_skip_next,
                        contentDescription = stringResource(R.string.player_channels),
                        onClick = { onZapBy(1) },
                        enabled = canZap,
                        size = 46.dp,
                    )
                    if (isResumable) {
                        HoldSeekButton(
                            label = "+${PlayerSeekSteps.shortLabel(seekForwardStepMs.toInt())}",
                            onStep = { onSeekBy(seekForwardStepMs) },
                            compact = true,
                        )
                    }
                }
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val resolutionLabel = when {
                        videoWidth <= 0 || videoHeight <= 0 -> "—"
                        videoHeight >= 1080 -> stringResource(
                            R.string.im_player_full_hd,
                            videoWidth,
                            videoHeight,
                        )
                        videoHeight >= 720 -> stringResource(
                            R.string.im_player_hd,
                            videoWidth,
                            videoHeight,
                        )
                        else -> "${videoWidth}x${videoHeight}"
                    }
                    ImPill(
                        text = resolutionLabel,
                        height = 34.dp,
                        textSize = 12,
                    )
                    Spacer(Modifier.width(6.dp))
                    ImPill(
                        text = stringResource(R.string.im_player_fps),
                        height = 34.dp,
                        textSize = 12,
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                if (isResumable) {
                    HoldSeekButton(
                        label = "-${PlayerSeekSteps.shortLabel(seekBackStepMs.toInt())}",
                        onStep = { onSeekBy(-seekBackStepMs) },
                        compact = true,
                    )
                }
                PlayerIconButton(
                    iconRes = R.drawable.ic_skip_prev,
                    contentDescription = stringResource(R.string.player_channels),
                    onClick = { onZapBy(-1) },
                    enabled = canZap,
                    size = 46.dp,
                )
                PlayerPlayButton(
                    isPlaying = isPlayWhenReady,
                    onClick = onTogglePlayPause,
                    modifier = Modifier.focusRequester(playFocus),
                )
                PlayerIconButton(
                    iconRes = R.drawable.ic_skip_next,
                    contentDescription = stringResource(R.string.player_channels),
                    onClick = { onZapBy(1) },
                    enabled = canZap,
                    size = 46.dp,
                )
                if (isResumable) {
                    HoldSeekButton(
                        label = "+${PlayerSeekSteps.shortLabel(seekForwardStepMs.toInt())}",
                        onStep = { onSeekBy(seekForwardStepMs) },
                        compact = true,
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudButton(
                label = "VLC",
                onClick = onOpenVlc,
                compact = true,
            )
            HudButton(
                label = stringResource(R.string.player_other_players),
                onClick = onOpenOtherPlayer,
                compact = true,
            )
            previousTarget?.let { prev ->
                if (!PlayerChannels.sameTarget(prev, currentTarget)) {
                    HudButton(
                        label = stringResource(R.string.player_previous),
                        onClick = { onSelectTarget(prev) },
                        compact = true,
                    )
                }
            }
            if (channel.hasArchive && !channel.isArchivePlayback) {
                HudButton(
                    label = stringResource(R.string.player_archive),
                    onClick = onOpenArchive,
                    compact = true,
                )
            }
            HudButton(
                label = stringResource(R.string.player_normal),
                onClick = onNormalScreen,
                compact = true,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HudButton(
                label = stringResource(R.string.player_aspect, aspectLabel),
                onClick = onCycleAspect,
                compact = true,
            )
            if (channel.kind != ChannelKind.LIVE) {
                HudButton(
                    label = stringResource(R.string.player_speed, formatSpeed(playbackSpeed)),
                    onClick = onCycleSpeed,
                    compact = true,
                )
            }
            if (audioTracks.isNotEmpty()) {
                val trackLabel = audioTracks.getOrNull(audioSelection)?.label
                    ?: stringResource(R.string.player_track_auto)
                HudButton(
                    label = stringResource(R.string.player_audio, trackLabel.take(14)),
                    onClick = onCycleAudio,
                    compact = true,
                )
            }
            HudButton(
                label = stringResource(R.string.player_subtitle, activeSubtitleLabel.take(14)),
                onClick = onOpenSubtitles,
                compact = true,
            )
        }
    }
}

@Composable
private fun PlayerEmbeddedLayout(
    channel: Channel,
    uncategorizedLabel: String,
    settings: AppSettings,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    viewModel: JarvisViewModel,
    sleepTimerEndAtMs: Long,
    exoPlayer: ExoPlayer,
    aspectMode: VideoAspect,
    frameGrabber: PlayerFrameGrabber,
    transitionFrame: Bitmap?,
    swipeModifier: Modifier,
    playbackError: String?,
    isBuffering: Boolean,
    reconnectMessage: String?,
    isPlayWhenReady: Boolean,
    engineStatus: String,
    resumePromptMs: Long,
    externalSubtitleCues: List<SubtitleCue>,
    externalSubtitleActive: Boolean,
    subtitleDelayMs: Long,
    gestureNotice: String?,
    externalNotice: String?,
    streamUrl: String,
    isResumable: Boolean,
    positionMs: Long,
    durationMs: Long,
    seekBackStepMs: Long,
    seekForwardStepMs: Long,
    playFocus: FocusRequester,
    previousTarget: PlaybackTarget?,
    currentTarget: PlaybackTarget,
    aspectLabel: String,
    playbackSpeed: Float,
    audioTracks: List<TrackChoice>,
    audioSelection: Int,
    activeSubtitleLabel: String,
    onBack: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenMultiScreen: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenVlc: () -> Unit,
    onOpenOtherPlayer: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSeekToFraction: (Float) -> Unit,
    onTogglePlayPause: () -> Unit,
    onReload: () -> Unit,
    onSelectTarget: (PlaybackTarget) -> Unit,
    onOpenArchive: () -> Unit,
    onFullscreen: () -> Unit,
    onCycleAspect: () -> Unit,
    onCycleSpeed: () -> Unit,
    onCycleAudio: () -> Unit,
    onOpenSubtitles: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ImColors.Panel)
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
                    color = ImColors.Accent,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 15.sp,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${(channel.group?.takeIf { it.isNotBlank() } ?: uncategorizedLabel).uppercase()} · ${channel.kind.name.uppercase()}",
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 10.sp,
                    letterSpacing = 1.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            if (settings.clockVisibility != PlayerClockVisibility.DISABLED) {
                PlayerClockPill(transparency = settings.clockTransparency)
                Spacer(modifier = Modifier.width(8.dp))
            }
            SleepTimerButton(
                endAtMs = sleepTimerEndAtMs,
                onClick = onOpenSleepTimer,
            )
            Spacer(modifier = Modifier.width(8.dp))
            HudButton(
                label = if (isFavorite) "★ FAV" else "☆ FAV",
                onClick = onToggleFavorite,
                accentColor = if (isFavorite) ImColors.Amber else ImColors.Accent,
                compact = true,
            )
            if (channel.kind == ChannelKind.LIVE) {
                Spacer(modifier = Modifier.width(8.dp))
                PlayerIconButton(
                    iconRes = R.drawable.ic_multiscreen,
                    contentDescription = stringResource(R.string.player_multi_screen),
                    onClick = onOpenMultiScreen,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            HudButton(
                label = "PIP",
                onClick = onEnterPip,
                compact = true,
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black),
        ) {
            PlayerVideoSurface(
                exoPlayer = exoPlayer,
                aspectMode = aspectMode,
                subtitleScalePercent = settings.subtitleScalePercent,
                subtitleColor = settings.subtitleColor,
                subtitleOutline = settings.subtitleOutline,
                subtitleBackground = settings.subtitleBackground,
                subtitlePosition = settings.subtitlePosition,
                loadingIndicator = settings.loadingIndicator,
                frameGrabber = frameGrabber,
                useTextureView = settings.channelTransition.requiresTextureView(),
                modifier = Modifier.fillMaxSize(),
            )
            transitionFrame?.let { frame ->
                Image(
                    bitmap = frame.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                )
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .then(swipeModifier),
            )
            PlayerStatusOverlay(
                playbackError = playbackError,
                isBuffering = isBuffering,
                reconnectMessage = reconnectMessage,
                loadingIndicator = settings.loadingIndicator,
                isPlayWhenReady = isPlayWhenReady,
                playbackEnded = engineStatus == "ENDED",
                resumePromptVisible = resumePromptMs > 0L,
                onOpenVlc = onOpenVlc,
                onChooseExternalPlayer = onOpenOtherPlayer,
                modifier = Modifier.fillMaxSize(),
            )
            ExternalSubtitleOverlay(
                exoPlayer = exoPlayer,
                cues = externalSubtitleCues,
                active = externalSubtitleActive,
                delayMs = subtitleDelayMs,
                scalePercent = settings.subtitleScalePercent,
                textColor = settings.subtitleColor,
                outline = settings.subtitleOutline,
                background = settings.subtitleBackground,
                position = settings.subtitlePosition,
                modifier = Modifier.fillMaxSize(),
            )
            PlayerGestureNotice(
                notice = gestureNotice,
                modifier = Modifier.align(Alignment.Center),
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
                color = ImColors.Amber,
                fontFamily = FontFamily.SansSerif,
                fontSize = 10.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .border(1.dp, ImColors.Amber, RoundedCornerShape(4.dp))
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
            if (isResumable) {
                PlayerSeekRow(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    backStepMs = seekBackStepMs,
                    forwardStepMs = seekForwardStepMs,
                    onSeekBy = onSeekBy,
                    onSeekToFraction = onSeekToFraction,
                    onTogglePlayPause = onTogglePlayPause,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isResumable) {
                    HoldSeekButton(
                        label = "-${PlayerSeekSteps.shortLabel(seekBackStepMs.toInt())}",
                        onStep = { onSeekBy(-seekBackStepMs) },
                        compact = true,
                    )
                }
                HudButton(
                    label = if (isPlayWhenReady) stringResource(R.string.player_pause) else stringResource(R.string.player_play),
                    onClick = onTogglePlayPause,
                    modifier = Modifier.focusRequester(playFocus),
                    primary = true,
                )
                if (isResumable) {
                    HoldSeekButton(
                        label = "+${PlayerSeekSteps.shortLabel(seekForwardStepMs.toInt())}",
                        onStep = { onSeekBy(seekForwardStepMs) },
                        compact = true,
                    )
                }
                HudButton(
                    label = stringResource(R.string.player_reload),
                    onClick = onReload,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudButton(
                    label = "VLC",
                    onClick = onOpenVlc,
                )
                HudButton(
                    label = stringResource(R.string.player_other_players),
                    onClick = onOpenOtherPlayer,
                )
                previousTarget?.let { prev ->
                    if (!PlayerChannels.sameTarget(prev, currentTarget)) {
                        HudButton(
                            label = stringResource(R.string.player_previous),
                            onClick = { onSelectTarget(prev) },
                            compact = true,
                        )
                    }
                }
                if (channel.hasArchive && !channel.isArchivePlayback) {
                    HudButton(
                        label = stringResource(R.string.player_archive),
                        onClick = onOpenArchive,
                        compact = true,
                    )
                }
                HudButton(
                    label = stringResource(R.string.player_fullscreen),
                    onClick = onFullscreen,
                    compact = true,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HudButton(
                    label = stringResource(R.string.player_aspect, aspectLabel),
                    onClick = onCycleAspect,
                    compact = true,
                )
                if (channel.kind != ChannelKind.LIVE) {
                    HudButton(
                        label = stringResource(R.string.player_speed, formatSpeed(playbackSpeed)),
                        onClick = onCycleSpeed,
                        compact = true,
                    )
                }
                if (audioTracks.isNotEmpty()) {
                    val trackLabel = audioTracks.getOrNull(audioSelection)?.label
                        ?: stringResource(R.string.player_track_auto)
                    HudButton(
                        label = stringResource(R.string.player_audio, trackLabel.take(14)),
                        onClick = onCycleAudio,
                        compact = true,
                    )
                }
                HudButton(
                    label = stringResource(R.string.player_subtitle, activeSubtitleLabel.take(14)),
                    onClick = onOpenSubtitles,
                    compact = true,
                )
            }
        }
    }
}

@Composable
private fun BoxScope.PlayerResumePromptOverlay(
    resumePromptMs: Long,
    resumePromptChoice: Int,
    onContinue: () -> Unit,
    onStartOver: () -> Unit,
) {
    Column(
        modifier = Modifier
            .align(Alignment.Center)
            .widthIn(max = 520.dp)
            .fillMaxWidth(0.86f)
            .clip(RoundedCornerShape(ImDimens.CardRadius))
            .background(ImColors.Dialog)
            .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = stringResource(
                R.string.player_resume_prompt,
                PlayerSeek.formatTime(resumePromptMs),
            ),
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ResumePromptButton(
                label = stringResource(R.string.player_resume_continue),
                focused = resumePromptChoice == 0,
                primary = true,
                onClick = onContinue,
                modifier = Modifier.weight(1f),
            )
            ResumePromptButton(
                label = stringResource(R.string.player_resume_start_over),
                focused = resumePromptChoice == 1,
                primary = false,
                onClick = onStartOver,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BoxScope.PlayerFullscreenPanels(
    seriesPanelOpen: Boolean,
    seriesParent: Channel?,
    seriesSeasons: List<SeasonEpisodes>,
    activeSeasonEpisodes: List<SeriesEpisode>,
    safeSeriesSeasonIndex: Int,
    safeSeriesEpisodeIndex: Int,
    seriesPanelZoneEpisodes: Boolean,
    isWidePlayer: Boolean,
    onSeasonTap: (Int) -> Unit,
    onEpisodeTap: (Int) -> Unit,
    channelListOpen: Boolean,
    pickerTargets: List<PlaybackTarget>,
    pickerIndex: Int,
    currentTarget: PlaybackTarget?,
    pickerListState: LazyListState,
    channel: Channel,
    isSeriesEpisode: Boolean,
    pickerPrograms: List<EpgProgram>,
    pickerProgramsLoading: Boolean,
    pickerEpgFocused: Boolean,
    pickerProgramIndex: Int,
    canBrowsePickerGroups: Boolean,
    pickerGroupIds: List<String>,
    pickerGroupCounts: Map<String, Int>,
    pickerCategoryLabels: Map<String, String>,
    activePickerGroup: String?,
    pickerGroupsOpen: Boolean,
    pickerGroupIndex: Int,
    onProgramTap: (Int) -> Unit,
    onSelectTarget: (PlaybackTarget) -> Unit,
    onChannelLongPress: (PlaybackTarget) -> Unit,
    historyListOpen: Boolean,
    historyItems: List<PlayerHistoryItem>,
    historyIndex: Int,
    historyListState: LazyListState,
    resolvingHistoryId: String?,
    historyNotice: String?,
    onHistorySelect: (PlayerHistoryItem) -> Unit,
    onHistoryRemove: () -> Unit,
    onHistoryClear: () -> Unit,
    historyFooterIndex: Int,
    historyTopIndex: Int,
) {
    if (seriesPanelOpen) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(Color.Black.copy(alpha = 0.45f)),
        )
        ImSeriesSidePane(
            series = seriesParent,
            seasons = seriesSeasons,
            episodes = activeSeasonEpisodes,
            seasonIndex = safeSeriesSeasonIndex,
            episodeIndex = safeSeriesEpisodeIndex,
            loading = false,
            error = null,
            seasonsFocused = !seriesPanelZoneEpisodes,
            episodesFocused = seriesPanelZoneEpisodes,
            onRetry = {},
            onSeasonTap = onSeasonTap,
            onEpisodeTap = onEpisodeTap,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .fillMaxWidth(if (isWidePlayer) 0.6f else 0.92f)
                .widthIn(max = 460.dp)
                .padding(12.dp),
        )
    }
    if (channelListOpen) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(Color.Black.copy(alpha = 0.55f)),
        )
        ChannelPickerPanel(
            targets = pickerTargets,
            selectedIndex = pickerIndex,
            currentTarget = currentTarget,
            listState = pickerListState,
            seasonNumber = channel.seasonNumber.takeIf { isSeriesEpisode },
            programs = pickerPrograms,
            programsLoading = pickerProgramsLoading,
            programsFocused = pickerEpgFocused,
            selectedProgramIndex = pickerProgramIndex,
            programsEnabled = channel.kind == ChannelKind.LIVE,
            onProgramTap = onProgramTap,
            groups = if (canBrowsePickerGroups) pickerGroupIds else emptyList(),
            groupCounts = pickerGroupCounts,
            categoryLabels = pickerCategoryLabels,
            activeGroup = activePickerGroup,
            groupsOpen = pickerGroupsOpen,
            focusedGroupIndex = pickerGroupIndex,
            onSelect = onSelectTarget,
            onChannelLongPress = onChannelLongPress,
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
            items = historyItems,
            selectedIndex = historyIndex,
            currentChannelId = channel.id,
            listState = historyListState,
            resolvingId = resolvingHistoryId,
            notice = historyNotice,
            onSelect = onHistorySelect,
            onRemoveSelected = onHistoryRemove,
            onClearAll = onHistoryClear,
            footerIndex = historyFooterIndex,
            topActionIndex = historyTopIndex,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

@Composable
private fun PlayerSeekHud(
    positionMs: Long,
    durationMs: Long,
    title: String? = null,
    modifier: Modifier = Modifier,
) {
    val fraction = PlayerSeek.progress(positionMs, durationMs)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(ImColors.Dialog)
            .border(1.dp, ImColors.Outline, RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = PlayerSeek.formatTime(positionMs),
                color = ImColors.Accent,
                fontFamily = FontFamily.SansSerif,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
            ImProgressBar(
                fraction = fraction,
                modifier = Modifier.weight(1f),
                height = 6.dp,
            )
            Text(
                text = if (durationMs > 0L) PlayerSeek.formatTime(durationMs) else "--:--",
                color = ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun PlayerSeekRow(
    positionMs: Long,
    durationMs: Long,
    backStepMs: Long,
    forwardStepMs: Long,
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
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) Color(0x1AFFFFFF) else Color.Transparent)
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) centerGate.reset()
            }
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                when (native.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (native.action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) {
                            onSeekBy(-backStepMs)
                        }
                        true
                    }

                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (native.action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) {
                            onSeekBy(forwardStepMs)
                        }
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
            .border(
                width = if (focused) 1.5.dp else 0.dp,
                color = if (focused) ImColors.Accent else Color.Transparent,
                shape = RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = PlayerSeek.formatTime(positionMs),
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(32.dp)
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
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (focused) 8.dp else 6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x40FFFFFF)),
            ) {
                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(if (focused) 8.dp else 6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (focused) ImColors.Accent else ImColors.Text),
                    )
                }
            }
        }
        Text(
            text = if (durationMs > 0L) PlayerSeek.formatTime(durationMs) else "--:--",
            color = ImColors.TextDim,
            fontFamily = FontFamily.SansSerif,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun ChannelPickerPanel(
    targets: List<PlaybackTarget>,
    selectedIndex: Int,
    currentTarget: PlaybackTarget?,
    listState: LazyListState,
    seasonNumber: Int? = null,
    programs: List<EpgProgram> = emptyList(),
    programsLoading: Boolean = false,
    programsFocused: Boolean = false,
    selectedProgramIndex: Int = 0,
    programsEnabled: Boolean = false,
    onProgramTap: (Int) -> Unit = {},
    groups: List<String> = emptyList(),
    groupCounts: Map<String, Int> = emptyMap(),
    categoryLabels: Map<String, String> = emptyMap(),
    activeGroup: String? = null,
    groupsOpen: Boolean = false,
    focusedGroupIndex: Int = 0,
    onSelect: (PlaybackTarget) -> Unit,
    onChannelLongPress: (PlaybackTarget) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val channels = targets.map { it.channel }
    val previewTarget = targets.getOrNull(
        selectedIndex.coerceIn(0, (targets.size - 1).coerceAtLeast(0)),
    )
    val previewChannel = previewTarget?.channel
    val previewIsCurrent = previewTarget != null && currentTarget != null &&
        PlayerChannels.sameTarget(previewTarget, currentTarget)
    val previewPrograms = programs
    val previewLoading = programsLoading
    val now = rememberClockMillis()
    val uncategorizedLabel = stringResource(R.string.player_uncategorized)
    val nowLabel = stringResource(R.string.player_now)
    val seasonEpisodeFormat = stringResource(R.string.player_season_episode)
    val nowPlayingFullLabel = stringResource(R.string.player_now_playing_full)
    val noEpgInfoLabel = stringResource(R.string.player_no_epg_info)
    val allGroupsLabel = stringResource(R.string.im_group_all)
    val favoritesGroupLabel = stringResource(R.string.im_menu_favorites)
    val uncategorizedGroupLabel = stringResource(R.string.guide_uncategorized)
    val groupsLabel = stringResource(R.string.player_groups_label)
    val groupsHintFormat = stringResource(R.string.player_picker_groups_hint)
    val channelsGroupsHintFormat = stringResource(R.string.player_picker_channels_hint_groups)
    val holdGroupsHint = stringResource(R.string.im_player_picker_hold_groups)
    val emptyGroupLabel = stringResource(R.string.player_picker_empty_group)
    val programsHintFormat = stringResource(R.string.player_picker_programs_hint)
    val epgLoadingLabel = stringResource(R.string.player_epg_loading)
    val widePanel = rememberIsTvLayout()
    val showGroupsColumn = groupsOpen && groups.isNotEmpty()
    val groupListState = rememberLazyListState()
    LaunchedEffect(showGroupsColumn, focusedGroupIndex, groups.size) {
        if (showGroupsColumn && groups.isNotEmpty()) {
            val target = (focusedGroupIndex.coerceIn(0, groups.lastIndex) - 2).coerceAtLeast(0)
            groupListState.scrollToItem(target)
        }
    }
    val programListState = rememberLazyListState()
    LaunchedEffect(programsFocused, selectedProgramIndex, programs.size) {
        if (programs.isNotEmpty()) {
            val target = (selectedProgramIndex.coerceIn(0, programs.lastIndex) - 2).coerceAtLeast(0)
            programListState.scrollToItem(target)
        }
    }
    Row(
        modifier = modifier
            .fillMaxHeight()
            .widthIn(max = if (showGroupsColumn) 1200.dp else 900.dp)
            .fillMaxWidth(if (showGroupsColumn) 0.98f else 0.96f)
            .background(ImColors.Panel)
            .border(1.dp, ImColors.Accent.copy(alpha = 0.7f)),
    ) {
        if (showGroupsColumn) {
            Column(
                modifier = Modifier
                    .weight(if (widePanel) 0.55f else 1f)
                    .fillMaxHeight()
                    .background(ImColors.Bg.copy(alpha = 0.55f))
                    .padding(vertical = 12.dp),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp)) {
                    Text(
                        text = groupsLabel,
                        color = ImColors.Accent,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 16.sp,
                        letterSpacing = 2.sp,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = String.format(groupsHintFormat, groups.size),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 10.sp,
                        letterSpacing = 0.5.sp,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(ImColors.Outline),
                )
                LazyColumn(
                    state = groupListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 6.dp),
                ) {
                    itemsIndexed(groups, key = { _, group -> group }) { index, group ->
                        val focused = index == focusedGroupIndex
                        val selected = activeGroup != null && group == activeGroup
                        val label = when {
                            group == ChannelFilters.ALL -> allGroupsLabel
                            group == ChannelFilters.UNCATEGORIZED -> uncategorizedGroupLabel
                            group == PlayerPickerGroups.FAVORITES -> favoritesGroupLabel
                            PlayerPickerGroups.isCategoryGroup(group) -> categoryLabels[group] ?: group
                            else -> group
                        }
                        val count = groupCounts[group]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    when {
                                        focused -> ImColors.Accent.copy(alpha = 0.85f)
                                        selected -> ImColors.Accent.copy(alpha = 0.20f)
                                        else -> Color.Transparent
                                    },
                                )
                                .border(
                                    1.dp,
                                    when {
                                        focused -> ImColors.Text
                                        selected -> ImColors.Accent
                                        else -> Color.Transparent
                                    },
                                    RoundedCornerShape(6.dp),
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                color = ImColors.Text,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 12.sp,
                                fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (count != null) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = count.toString(),
                                    color = if (focused) ImColors.Text else ImColors.TextDim,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 10.sp,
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
                    .background(ImColors.Outline),
            )
        }
        if (!showGroupsColumn || widePanel) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(vertical = 12.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp)) {
                Text(
                    text = if (seasonNumber != null) stringResource(R.string.player_season_number, seasonNumber ?: 0) else stringResource(R.string.player_channels),
                    color = ImColors.Accent,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 16.sp,
                    letterSpacing = 2.sp,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when {
                        seasonNumber != null -> stringResource(R.string.player_picker_episodes_hint, channels.size)
                        groups.isNotEmpty() ->
                            String.format(channelsGroupsHintFormat, channels.size) + " · " + holdGroupsHint

                        programsEnabled -> String.format(stringResource(R.string.player_picker_channels_hint_programs), channels.size)
                        else -> stringResource(R.string.player_picker_channels_hint, channels.size)
                    },
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 10.sp,
                    letterSpacing = 0.5.sp,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(ImColors.Outline),
            )
            if (channels.isEmpty()) {
                Text(
                    text = emptyGroupLabel,
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 6.dp),
                ) {
                    itemsIndexed(channels, key = { index, item -> "$index|${item.id}" }) { index, item ->
                        val selected = index == selectedIndex
                        val target = targets.getOrNull(index)
                        val current = target != null && currentTarget != null &&
                            PlayerChannels.sameTarget(target, currentTarget)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (selected) {
                                        ImColors.Accent.copy(alpha = 0.20f)
                                    } else {
                                        Color.Transparent
                                    },
                                )
                                .border(
                                    1.dp,
                                    if (selected) ImColors.Accent else Color.Transparent,
                                    RoundedCornerShape(6.dp),
                                )
                                .imTapLong(
                                    onClick = { target?.let(onSelect) },
                                    onLongClick = { target?.let(onChannelLongPress) },
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = (index + 1).toString().padStart(3, '0'),
                                color = if (selected) ImColors.Accent else ImColors.AccentDim,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 10.sp,
                                modifier = Modifier.width(38.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    color = if (selected) ImColors.Accent else ImColors.Text,
                                    fontFamily = FontFamily.SansSerif,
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
                                    color = ImColors.TextDim,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (current) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = nowLabel,
                                    color = ImColors.Amber,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 9.sp,
                                    letterSpacing = 1.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(ImColors.Outline),
        )
        Column(
            modifier = Modifier
                .weight(1.3f)
                .fillMaxHeight()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (seasonNumber != null) stringResource(R.string.player_episode_label) else stringResource(R.string.player_program_label),
                color = ImColors.Accent,
                fontFamily = FontFamily.SansSerif,
                fontSize = 16.sp,
                letterSpacing = 2.sp,
            )
            Text(
                text = String.format(programsHintFormat, programs.size),
                color = ImColors.TextDim,
                fontFamily = FontFamily.SansSerif,
                fontSize = 12.sp,
                letterSpacing = 0.5.sp,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(ImColors.Card)
                    .border(1.dp, ImColors.Outline, RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = TvGuideState.formatClock(now),
                        color = ImColors.Accent,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 14.sp,
                        letterSpacing = 1.sp,
                    )
                    Text(
                        text = TvGuideState.formatGuideDate(now),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "LIVE",
                    color = ImColors.Amber,
                    fontFamily = FontFamily.SansSerif,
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
                            .background(ImColors.Bg),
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
                            color = ImColors.Text,
                            fontFamily = FontFamily.SansSerif,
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
                            color = ImColors.TextDim,
                            fontFamily = FontFamily.SansSerif,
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
                        .background(ImColors.Outline),
                )
                val selectedProgram = programs.getOrNull(
                    selectedProgramIndex.coerceIn(0, (programs.size - 1).coerceAtLeast(0)),
                )
                if (selectedProgram != null) {
                    val isCurrent = now >= selectedProgram.startMs && now < selectedProgram.endMs
                    Text(
                        text = TvGuideState.formatRange(selectedProgram),
                        color = ImColors.Accent,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 15.sp,
                        letterSpacing = 0.5.sp,
                    )
                    if (isCurrent) {
                        Text(
                            text = nowLabel,
                            color = ImColors.Amber,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 12.sp,
                            letterSpacing = 1.sp,
                        )
                    }
                    Text(
                        text = selectedProgram.title,
                        color = ImColors.Text,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val desc = selectedProgram.description?.trim()?.takeIf { it.isNotEmpty() }
                    if (desc != null) {
                        Text(
                            text = desc,
                            color = ImColors.TextDim,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 14.sp,
                            lineHeight = 19.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (previewIsCurrent) {
                    Text(
                        text = nowPlayingFullLabel,
                        color = ImColors.Amber,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 9.sp,
                        letterSpacing = 0.5.sp,
                    )
                }
            }
            if (programsEnabled) {
                if (programs.isEmpty()) {
                    Text(
                        text = if (programsLoading) epgLoadingLabel else noEpgInfoLabel,
                        color = ImColors.TextMuted,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                    )
                } else {
                    LazyColumn(
                        state = programListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 6.dp),
                    ) {
                        itemsIndexed(programs, key = { _, p -> "${p.startMs}-${p.title}" }) { index, program ->
                            val selected = index == selectedProgramIndex.coerceIn(0, programs.lastIndex)
                            val isCurrent = now >= program.startMs && now < program.endMs
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (selected) ImColors.Accent.copy(alpha = if (programsFocused) 0.28f else 0.20f)
                                        else Color.Transparent,
                                    )
                                    .border(
                                        1.dp,
                                        when {
                                            selected && programsFocused -> ImColors.Text
                                            selected -> ImColors.Accent
                                            else -> Color.Transparent
                                        },
                                        RoundedCornerShape(6.dp),
                                    )
                                    .clickable { onProgramTap(index) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = TvGuideState.formatClock(program.startMs),
                                    color = if (selected) ImColors.Accent else ImColors.TextDim,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 15.sp,
                                    modifier = Modifier.width(52.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = program.title,
                                        color = if (selected) ImColors.Accent else ImColors.Text,
                                        fontFamily = FontFamily.SansSerif,
                                        fontSize = 14.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (isCurrent) {
                                        Text(
                                            text = nowLabel,
                                            color = ImColors.Amber,
                                            fontFamily = FontFamily.SansSerif,
                                            fontSize = 11.sp,
                                            letterSpacing = 1.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

private const val ZOOM_ASPECT_SCALE = 1.25f

private class PlayerFrameGrabber {
    private var textureView: TextureView? = null

    fun attach(view: PlayerView) {
        textureView = view.videoSurfaceView as? TextureView
    }

    fun capture(): Bitmap? {
        val view = textureView ?: return null
        if (!view.isAvailable) return null
        return runCatching { view.bitmap }.getOrNull()
    }
}

@Composable
private fun BoxScope.PlayerNextEpisodeOverlay(
    countdown: Int,
    target: PlaybackTarget?,
    nextFocus: FocusRequester,
    onPlayNow: () -> Unit,
    onCancel: () -> Unit,
) {
    if (countdown <= 0) return
    Column(
        modifier = Modifier
            .align(Alignment.Center)
            .widthIn(max = 540.dp)
            .fillMaxWidth(0.86f)
            .clip(RoundedCornerShape(ImDimens.CardRadius))
            .background(ImColors.Dialog)
            .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.player_next_episode),
            color = ImColors.Accent,
            fontFamily = FontFamily.SansSerif,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp,
        )
        Text(
            text = target?.channel?.name.orEmpty(),
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.player_next_in, countdown),
            color = ImColors.TextDim,
            fontFamily = FontFamily.SansSerif,
            fontSize = 13.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HudButton(
                label = stringResource(R.string.player_play_now),
                onClick = onPlayNow,
                modifier = Modifier.focusRequester(nextFocus),
                primary = true,
            )
            HudButton(
                label = stringResource(R.string.player_cancel),
                onClick = onCancel,
            )
        }
    }
}

@Composable
private fun PlayerSubtitleMenuHost(
    open: Boolean,
    channelKind: ChannelKind,
    textTracks: List<TrackChoice>,
    textSelection: Int,
    externalSubtitleActive: Boolean,
    externalAttached: Boolean,
    delayMs: Long,
    onSelectOff: () -> Unit,
    onSelectEmbedded: (Int) -> Unit,
    onSelectExternal: () -> Unit,
    onOpenSearch: () -> Unit,
    onDelayChange: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!open) return
    val selectedChoice = if (externalSubtitleActive) null else textTracks.getOrNull(textSelection)
    val selectedEmbeddedIndex = selectedChoice
        ?.let { selected -> textTracks.indexOf(selected) }
        ?.takeIf { it >= 0 }
        ?: -1
    val externalSelected = externalSubtitleActive && externalAttached
    val embeddedLabels = ArrayList<String>(textTracks.size)
    for (choice in textTracks) {
        embeddedLabels += stringResource(R.string.im_subtitle_track_stream, choice.label)
    }
    PlayerSubtitleMenuDialog(
        channelKind = channelKind,
        embeddedLabels = embeddedLabels,
        selectedEmbeddedIndex = selectedEmbeddedIndex,
        externalAttached = externalAttached,
        externalSelected = externalSelected,
        delayMs = delayMs,
        onSelectOff = onSelectOff,
        onSelectEmbedded = onSelectEmbedded,
        onSelectExternal = onSelectExternal,
        onOpenSearch = onOpenSearch,
        onDelayChange = onDelayChange,
        onDismiss = onDismiss,
    )
}

@Composable
private fun PlayerSubtitleSearchHost(
    open: Boolean,
    channel: Channel,
    seriesParent: Channel?,
    listId: String?,
    subtitleLanguage: String,
    imdbId: String?,
    subtitleRepository: SubtitleRepository,
    onApplied: (File) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!open) return
    val searchQuery = remember(channel.id, listId, seriesParent?.name, imdbId, subtitleLanguage) {
        SubtitleTitle.fromChannel(
            channel = channel,
            parentName = seriesParent?.name,
            language = subtitleLanguage,
            listId = listId,
            imdbId = imdbId,
        )
    }
    PlayerSubtitleSearchDialog(
        listId = listId,
        initialTitle = searchQuery.title,
        initialYear = searchQuery.year?.toString().orEmpty(),
        initialImdbId = imdbId?.trim().orEmpty(),
        showSeriesFields = channel.kind == ChannelKind.SERIES && channel.episodeNumber != null,
        initialSeason = (channel.seasonNumber ?: searchQuery.season)?.toString().orEmpty(),
        initialEpisode = (channel.episodeNumber ?: searchQuery.episode)?.toString().orEmpty(),
        onSearch = { query ->
            withContext(Dispatchers.IO) { subtitleRepository.search(query) }
        },
        onDownload = { result, query ->
            withContext(Dispatchers.IO) { subtitleRepository.downloadManual(result, query) }
        },
        onApplied = onApplied,
        onDismiss = onDismiss,
    )
}

@Composable
private fun ExternalSubtitleOverlay(
    exoPlayer: ExoPlayer,
    cues: List<SubtitleCue>,
    active: Boolean,
    delayMs: Long,
    scalePercent: Int,
    textColor: SubtitleColor = SubtitleColor.WHITE,
    outline: Boolean = true,
    background: Boolean = true,
    position: SubtitlePosition = SubtitlePosition.NORMAL,
    modifier: Modifier = Modifier,
) {
    if (!active || cues.isEmpty()) return
    var visibleText by remember(cues) { mutableStateOf<String?>(null) }
    LaunchedEffect(exoPlayer, cues, delayMs) {
        while (true) {
            val positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val next = SubtitleCues.textAtWithDelay(cues, positionMs, delayMs)
            if (next != visibleText) visibleText = next
            delay(100)
        }
    }
    val text = visibleText ?: return
    val fontSize = if (scalePercent > 0) {
        20f * scalePercent.coerceIn(50, 200) / 100f
    } else {
        20f
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = position.overlayBottomPaddingDp.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val textStyle = TextStyle(
            fontSize = fontSize.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .then(
                    if (background) {
                        Modifier.background(Color.Black.copy(alpha = 0.55f))
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 10.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (outline) {
                val outlineOffsets = listOf(
                    -1.5f to 0f,
                    1.5f to 0f,
                    0f to -1.5f,
                    0f to 1.5f,
                    -1.5f to -1.5f,
                    1.5f to -1.5f,
                    -1.5f to 1.5f,
                    1.5f to 1.5f,
                )
                outlineOffsets.forEach { (dx, dy) ->
                    Text(
                        text = text,
                        color = Color.Black,
                        fontFamily = FontFamily.SansSerif,
                        style = textStyle,
                        modifier = Modifier.offset(dx.dp, dy.dp),
                    )
                }
            }
            Text(
                text = text,
                color = Color(textColor.argb),
                fontFamily = FontFamily.SansSerif,
                style = textStyle,
            )
        }
    }
}

@Composable
private fun PlayerGestureNotice(
    notice: String?,
    modifier: Modifier = Modifier,
) {
    if (notice == null) return
    Text(
        text = notice,
        color = ImColors.Text,
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ImColors.Bg.copy(alpha = 0.82f))
            .border(1.dp, ImColors.Accent, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun PlayerVideoSurface(
    exoPlayer: ExoPlayer,
    aspectMode: VideoAspect = VideoAspect.FIT,
    subtitleScalePercent: Int = 0,
    subtitleColor: SubtitleColor = SubtitleColor.WHITE,
    subtitleOutline: Boolean = true,
    subtitleBackground: Boolean = true,
    subtitlePosition: SubtitlePosition = SubtitlePosition.NORMAL,
    loadingIndicator: PlayerLoadingIndicator = PlayerLoadingIndicator.BUFFERING_ONLY,
    frameGrabber: PlayerFrameGrabber? = null,
    useTextureView: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val bufferingMode = when (loadingIndicator) {
        PlayerLoadingIndicator.DISABLED -> PlayerView.SHOW_BUFFERING_NEVER
        PlayerLoadingIndicator.BUFFERING_ONLY -> PlayerView.SHOW_BUFFERING_WHEN_PLAYING
        PlayerLoadingIndicator.ALWAYS -> PlayerView.SHOW_BUFFERING_ALWAYS
    }
    val subtitleSp = if (subtitleScalePercent > 0) {
        20f * subtitleScalePercent.coerceIn(50, 200) / 100f
    } else {
        0f
    }
    val captionStyle = remember(subtitleColor, subtitleOutline, subtitleBackground) {
        CaptionStyleCompat(
            subtitleColor.argb,
            SubtitleStyleSettings.backgroundArgb(subtitleBackground),
            SubtitleStyleSettings.NO_COLOR_ARGB,
            if (subtitleOutline) {
                CaptionStyleCompat.EDGE_TYPE_OUTLINE
            } else {
                CaptionStyleCompat.EDGE_TYPE_NONE
            },
            if (subtitleOutline) {
                SubtitleStyleSettings.OUTLINE_ARGB
            } else {
                SubtitleStyleSettings.NO_COLOR_ARGB
            },
            Typeface.DEFAULT,
        )
    }
    val resizeMode = when (aspectMode) {
        VideoAspect.FIT, VideoAspect.RATIO_16_9, VideoAspect.RATIO_4_3 ->
            AspectRatioFrameLayout.RESIZE_MODE_FIT
        VideoAspect.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        VideoAspect.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    }
    val zoom = aspectMode == VideoAspect.ZOOM
    val forcedRatio = when (aspectMode) {
        VideoAspect.RATIO_16_9 -> 16f / 9f
        VideoAspect.RATIO_4_3 -> 4f / 3f
        else -> null
    }
    val content: @Composable () -> Unit = {
        AndroidView(
            factory = { viewContext ->
                val layoutRes = if (useTextureView) {
                    R.layout.view_player_surface_texture
                } else {
                    R.layout.view_player_surface
                }
                val view = LayoutInflater.from(viewContext)
                    .inflate(layoutRes, null) as PlayerView
                view.apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    this.resizeMode = resizeMode
                    setShowBuffering(bufferingMode)
                    useController = false
                    player = exoPlayer
                }
                frameGrabber?.attach(view)
                view
            },
            update = { view ->
                view.resizeMode = resizeMode
                view.setShowBuffering(bufferingMode)
                view.useController = false
                view.player = exoPlayer
                frameGrabber?.attach(view)
                val surface = view.videoSurfaceView
                val scale = if (zoom) ZOOM_ASPECT_SCALE else 1f
                surface?.scaleX = scale
                surface?.scaleY = scale
                (surface?.parent as? ViewGroup)?.clipChildren = true
                view.clipChildren = true
                view.subtitleView?.let { subtitleView ->
                    if (subtitleSp > 0f) {
                        subtitleView.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subtitleSp)
                    }
                    subtitleView.setStyle(captionStyle)
                    subtitleView.setBottomPaddingFraction(subtitlePosition.bottomPaddingFraction)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
    Box(
        modifier = modifier
            .background(Color.Black)
            .clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        if (forcedRatio != null) {
            Box(
                modifier = Modifier
                    .aspectRatio(forcedRatio)
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                content()
            }
        } else {
            content()
        }
    }
}

@Composable
private fun PlayerStatusOverlay(
    playbackError: String?,
    isBuffering: Boolean,
    reconnectMessage: String? = null,
    loadingIndicator: PlayerLoadingIndicator = PlayerLoadingIndicator.BUFFERING_ONLY,
    isPlayWhenReady: Boolean = true,
    playbackEnded: Boolean = false,
    resumePromptVisible: Boolean = false,
    onOpenVlc: (() -> Unit)? = null,
    onChooseExternalPlayer: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val showOverlay = playbackError == null && loadingIndicator.showsOverlay(
        isBuffering = isBuffering,
        reconnecting = reconnectMessage != null,
        isPlayWhenReady = isPlayWhenReady,
        ended = playbackEnded,
        resumePromptVisible = resumePromptVisible,
        hasError = false,
    )
    val vlcFocus = remember { FocusRequester() }
    val chooserFocus = remember { FocusRequester() }
    val initialAction = PlayerErrorPolicy.initialErrorAction(
        hasVlc = onOpenVlc != null,
        hasChooser = onChooseExternalPlayer != null,
    )
    LaunchedEffect(playbackError, initialAction) {
        if (playbackError == null) return@LaunchedEffect
        withFrameNanos { }
        val target = when (initialAction) {
            PlayerErrorAction.VLC -> vlcFocus
            PlayerErrorAction.CHOOSER -> chooserFocus
            null -> null
        }
        runCatching { target?.requestFocus() }
    }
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
                    color = ImColors.Danger,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 14.sp,
                    letterSpacing = 2.sp,
                )
                Text(
                    text = playbackError,
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.player_stream_failed_hint),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                )
                if (onOpenVlc != null || onChooseExternalPlayer != null) {
                    Column(
                        modifier = Modifier.padding(top = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (onOpenVlc != null) {
                            HudButton(
                                label = stringResource(R.string.player_error_open_vlc),
                                onClick = onOpenVlc,
                                modifier = Modifier.focusRequester(vlcFocus),
                                compact = true,
                            )
                        }
                        if (onChooseExternalPlayer != null) {
                            HudButton(
                                label = stringResource(R.string.player_error_choose_player),
                                onClick = onChooseExternalPlayer,
                                modifier = Modifier.focusRequester(chooserFocus),
                                compact = true,
                            )
                        }
                    }
                }
            }
        } else if (showOverlay) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp)
                    .background(ImColors.Bg.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                    .border(1.dp, ImColors.Accent, RoundedCornerShape(4.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (loadingIndicator.showsSpinner) {
                    CircularProgressIndicator(
                        color = ImColors.Accent,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = reconnectMessage ?: stringResource(R.string.player_buffering_stream),
                    color = ImColors.Accent,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 10.sp,
                    letterSpacing = 1.5.sp,
                )
            }
        }
    }
}

internal fun Context.findActivity(): Activity? {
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
            color = ImColors.AccentDim,
            fontFamily = FontFamily.SansSerif,
            fontSize = 10.sp,
            letterSpacing = 1.5.sp,
            modifier = Modifier.width(70.dp),
        )
        Text(
            text = value,
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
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
        pressed || focused -> ImColors.Accent
        else -> Color(0xCC1C2026)
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(containerColor)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) ImColors.Text else Color(0x33FFFFFF),
                shape = RoundedCornerShape(50),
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
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun ResumePromptButton(
    label: String,
    focused: Boolean,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (focused || primary) ImColors.Accent else Color(0xCC1C2026))
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) ImColors.Text else Color(0x33FFFFFF),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun SleepTimerButton(
    endAtMs: Long,
    onClick: () -> Unit,
) {
    val remaining = rememberSleepRemaining(endAtMs)
    val active = endAtMs > 0L && remaining > 0L
    val label = if (active) {
        stringResource(R.string.player_sleep_active, SleepTimer.hudMinutes(remaining))
    } else {
        stringResource(R.string.player_sleep)
    }
    HudButton(
        label = label,
        onClick = onClick,
        compact = true,
        accentColor = if (active) ImColors.Amber else ImColors.Text,
    )
}

@Composable
private fun SleepTimerWarning(
    endAtMs: Long,
    modifier: Modifier = Modifier,
) {
    val remaining = rememberSleepRemaining(endAtMs)
    if (remaining <= 0L || remaining > SleepTimer.WARNING_MS) return
    Text(
        text = stringResource(R.string.player_sleep_warning, SleepTimer.warningSeconds(remaining)),
        color = ImColors.Bg,
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(ImColors.Amber)
            .border(1.dp, ImColors.Text.copy(alpha = 0.5f), RoundedCornerShape(50))
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun rememberSleepRemaining(endAtMs: Long): Long {
    var nowMs by remember(endAtMs) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endAtMs) {
        if (endAtMs <= 0L) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            val remaining = endAtMs - nowMs
            if (remaining <= 0L) break
            delay(minOf(remaining, 1_000L))
        }
    }
    return SleepTimer.remainingMs(endAtMs, nowMs)
}

@Composable
private fun HudButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    accentColor: Color = ImColors.Text,
    compact: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val centerKeyGate = remember { CenterKeyGate() }
    val containerColor = when {
        focused -> ImColors.Accent
        primary -> ImColors.Accent
        else -> Color(0xCC1C2026)
    }
    val contentColor = if (focused || primary) ImColors.Text else accentColor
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
                color = if (focused) ImColors.Text else Color(0x33FFFFFF),
                shape = RoundedCornerShape(50),
            ),
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        contentPadding = if (compact) {
            PaddingValues(horizontal = 14.dp, vertical = 8.dp)
        } else {
            PaddingValues(horizontal = 18.dp, vertical = 10.dp)
        },
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.SansSerif,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun PlayerOverlayIconRow(
    isFavorite: Boolean,
    isLive: Boolean,
    channelsLabel: String,
    onReload: () -> Unit,
    onPip: () -> Unit,
    onMultiScreen: (() -> Unit)? = null,
    onChannels: () -> Unit,
    onHistory: () -> Unit,
    onGroups: () -> Unit,
    onToggleFavorite: () -> Unit,
    showChannels: Boolean = true,
    showHistory: Boolean = true,
    showGroups: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PlayerIconButton(
            iconRes = R.drawable.ic_refresh_im,
            contentDescription = stringResource(R.string.player_reload),
            onClick = onReload,
        )
        PlayerIconButton(
            iconRes = R.drawable.ic_pip,
            contentDescription = "PiP",
            onClick = onPip,
        )
        if (isLive && onMultiScreen != null) {
            PlayerIconButton(
                iconRes = R.drawable.ic_multiscreen,
                contentDescription = stringResource(R.string.player_multi_screen),
                onClick = onMultiScreen,
            )
        }
        if (showChannels) {
            PlayerIconButton(
                iconRes = R.drawable.ic_playlist,
                contentDescription = channelsLabel,
                onClick = onChannels,
            )
        }
        if (showHistory) {
            PlayerIconButton(
                iconRes = R.drawable.ic_history,
                contentDescription = stringResource(R.string.im_menu_history),
                onClick = onHistory,
            )
        }
        if (showGroups) {
            PlayerIconButton(
                iconRes = R.drawable.ic_group_add,
                contentDescription = stringResource(R.string.im_player_add_to_group),
                onClick = onGroups,
            )
        }
        PlayerIconButton(
            iconRes = if (isFavorite) R.drawable.ic_star_menu else R.drawable.ic_star_outline_im,
            contentDescription = stringResource(R.string.im_menu_favorites),
            onClick = onToggleFavorite,
            tint = if (isFavorite) ImColors.Amber else ImColors.Text,
        )
    }
}

@Composable
private fun PlayerClockOverlay(
    position: PlayerClockPosition,
    transparency: PlayerClockTransparency,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = when (position) {
            PlayerClockPosition.DEFAULT, PlayerClockPosition.TOP_RIGHT -> Alignment.TopEnd
            PlayerClockPosition.TOP_LEFT -> Alignment.TopStart
            PlayerClockPosition.BOTTOM_LEFT -> Alignment.BottomStart
            PlayerClockPosition.BOTTOM_RIGHT -> Alignment.BottomEnd
        },
    ) {
        PlayerClockPill(
            transparency = transparency,
            modifier = Modifier.padding(18.dp),
        )
    }
}

@Composable
private fun PlayerClockPill(
    transparency: PlayerClockTransparency = PlayerClockTransparency.OFF,
    modifier: Modifier = Modifier,
) {
    val nowMs = rememberClockMillis()
    Text(
        text = ImFormat.clockTime24(nowMs),
        color = ImColors.Text.copy(alpha = transparency.textAlpha),
        fontFamily = FontFamily.SansSerif,
        fontSize = 18.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF13161B).copy(alpha = transparency.backgroundAlpha))
            .border(
                1.dp,
                Color.White.copy(alpha = transparency.borderAlpha),
                RoundedCornerShape(10.dp),
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

@Composable
private fun PlayerIconButton(
    iconRes: Int,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 42.dp,
    tint: Color = ImColors.Text,
) {
    var focused by remember { mutableStateOf(false) }
    val centerKeyGate = remember { CenterKeyGate() }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                when {
                    !enabled -> Color(0x6613161B)
                    focused -> ImColors.Accent
                    else -> Color(0xCC1C2026)
                }
            )
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) ImColors.Text else Color(0x33FFFFFF),
                shape = CircleShape,
            )
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) centerKeyGate.reset()
            }
            .onPreviewKeyEvent { event ->
                if (!enabled) return@onPreviewKeyEvent false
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
            .focusable(enabled = enabled)
            .pointerInput(enabled) {
                detectTapGestures { if (enabled) onClick() }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = if (enabled) tint else ImColors.TextMuted,
            modifier = Modifier.size(size * 0.5f),
        )
    }
}

@Composable
private fun PlayerPlayButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val centerKeyGate = remember { CenterKeyGate() }
    Box(
        modifier = modifier
            .size(64.dp)
            .clip(CircleShape)
            .background(ImColors.Accent)
            .border(
                width = if (focused) 3.dp else 1.dp,
                color = if (focused) ImColors.Text else Color(0x33FFFFFF),
                shape = CircleShape,
            )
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
            .focusable()
            .pointerInput(Unit) { detectTapGestures { onClick() } },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_im),
            contentDescription = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
            tint = ImColors.Text,
            modifier = Modifier.size(30.dp),
        )
    }
}
