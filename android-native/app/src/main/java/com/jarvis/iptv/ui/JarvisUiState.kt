package com.jarvis.iptv.ui

import com.jarvis.iptv.data.epg.EpgState
import com.jarvis.iptv.data.model.ActiveProviderChannels
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.PlaybackTarget
import com.jarvis.iptv.data.model.RemoteSearchResult
import com.jarvis.iptv.data.model.ResolvedCustomCategory
import com.jarvis.iptv.data.model.SeriesEpisode
import com.jarvis.iptv.data.model.SourceMode
import com.jarvis.iptv.data.repository.SourceState
import com.jarvis.iptv.data.settings.AppSettings
import com.jarvis.iptv.data.omdb.OmdbConnectResult
import com.jarvis.iptv.data.profiles.AppProfile
import com.jarvis.iptv.data.profiles.ProfileManager
import com.jarvis.iptv.data.remote.PhoneRemoteSession
import com.jarvis.iptv.update.UpdateInfo

data class DraftState(
    val mode: SourceMode = SourceMode.M3U_URL,
    val m3uUrl: String = "",
    val m3uMac: String = "",
    val epgUrl: String = "",
    val host: String = "",
    val username: String = "",
    val password: String = "",
    val portal: String = "",
    val mac: String = "",
    val listName: String = "",
    val formReady: Boolean = false,
    val toast: String? = null,
)

data class UpdateState(
    val currentVersionName: String = "",
    val currentVersionCode: Long = 0L,
    val checking: Boolean = false,
    val downloading: Boolean = false,
    val progress: Int = 0,
    val info: UpdateInfo? = null,
    val needsInstallPermission: Boolean = false,
    val message: String? = null,
    val error: String? = null,
)

data class OmdbUiState(
    val connected: Boolean = false,
    val busy: Boolean = false,
    val status: OmdbConnectResult? = null,
)

data class PlaybackFailure(
    val channelName: String,
    val reason: String,
    val timestampMs: Long,
)

data class RemoteSearchState(
    val query: String = "",
    val kind: ChannelKind? = null,
    val results: List<RemoteSearchResult> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
)

data class JarvisUiState(
    val source: SourceState = SourceState(),
    val draft: DraftState = DraftState(),
    val epg: EpgState = EpgState(),
    val omdb: OmdbUiState = OmdbUiState(),
    val activeChannel: Channel? = null,
    val multiScreenTarget: PlaybackTarget? = null,
    val activeListId: String? = null,
    val resolvedCategories: List<ResolvedCustomCategory> = emptyList(),
    val activeProviderChannels: List<ActiveProviderChannels> = emptyList(),
    val secondaryProviderChannels: List<ActiveProviderChannels> = emptyList(),
    val remoteSearch: RemoteSearchState = RemoteSearchState(),
    val activeSeries: Channel? = null,
    val activeSeriesEpisodes: List<SeriesEpisode> = emptyList(),
    val update: UpdateState = UpdateState(),
    val settings: AppSettings = AppSettings(),
    val refreshingPlaylist: Boolean = false,
    val refreshingEpg: Boolean = false,
    val backupBusy: Boolean = false,
    val savedSubtitlesCount: Int = 0,
    val profiles: List<AppProfile> = emptyList(),
    val activeProfileId: String = ProfileManager.DEFAULT_PROFILE_ID,
    val profileLocked: Boolean = false,
    val phoneRemote: PhoneRemoteSession? = null,
    val phoneRemoteStarting: Boolean = false,
    val lastPlaybackError: PlaybackFailure? = null,
    val playRequestNonce: Long = 0L,
)
