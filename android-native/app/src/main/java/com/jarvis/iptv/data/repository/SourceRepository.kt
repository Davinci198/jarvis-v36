package com.jarvis.iptv.data.repository

import com.jarvis.iptv.data.backup.BackupListEntry
import com.jarvis.iptv.data.backup.BackupPayload
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.FormDraft
import com.jarvis.iptv.data.model.PlaybackPositionEntry
import com.jarvis.iptv.data.model.PlaybackPositions
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.data.model.SavedList
import com.jarvis.iptv.data.model.SeriesEpisode
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.model.WatchHistory
import com.jarvis.iptv.data.model.WatchHistoryEntry
import com.jarvis.iptv.data.model.deriveProviderGroups
import com.jarvis.iptv.data.model.seriesEpisodeName
import com.jarvis.iptv.data.model.withKind
import com.jarvis.iptv.data.remote.M3uParser
import com.jarvis.iptv.data.remote.M3uRemote
import com.jarvis.iptv.data.remote.MacUtils
import com.jarvis.iptv.data.remote.StalkerRemote
import com.jarvis.iptv.data.remote.StalkerUtils
import com.jarvis.iptv.data.remote.UrlSafety
import com.jarvis.iptv.data.remote.XtreamRemote
import com.jarvis.iptv.data.remote.magHeadersFor
import com.jarvis.iptv.data.settings.AppSettings
import com.jarvis.iptv.data.storage.SourceStorage
import com.jarvis.iptv.util.AppMessages
import com.jarvis.iptv.util.JarvisLog
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val STALKER_SERIES_PREFIX = "stalker-series-"
private const val XTREAM_SERIES_PREFIX = "series-"

data class HistoryEpisodeResolution(
    val channel: Channel,
    val episodes: List<SeriesEpisode>,
)

data class SourceState(
    val source: SourceConfig? = null,
    val channels: List<Channel> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val providerGroups: ProviderGroups = ProviderGroups(),
    val savedLists: List<SavedList> = emptyList(),
    val hiddenGroups: ProviderGroups = ProviderGroups(),
    val history: List<WatchHistoryEntry> = emptyList(),
    val playbackPositions: List<PlaybackPositionEntry> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val hydrated: Boolean = false,
)

private data class LoadedSource(
    val source: SourceConfig,
    val channels: List<Channel>,
    val groups: ProviderGroups,
)

class SourceRepository(
    private val storage: SourceStorage,
    private val m3u: M3uRemote,
    private val xtream: XtreamRemote,
    private val stalker: StalkerRemote,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val _state = MutableStateFlow(SourceState())
    val state: StateFlow<SourceState> = _state.asStateFlow()

    private var cachedDraft: FormDraft? = null
    private var draftLoaded = false
    private val favoritesMutex = Mutex()
    private val sourceMutex = Mutex()
    private val hiddenGroupsMutex = Mutex()
    private val historyMutex = Mutex()
    private val playbackPositionsMutex = Mutex()

    suspend fun hydrate() {
        JarvisLog.i("REPO hydrate start")
        try {
            val data = storage.loadAll()
            cachedDraft = data.draft
            draftLoaded = true
            val providerGroups = if (data.providerGroups.isEmpty()) {
                deriveProviderGroups(data.channels)
            } else {
                data.providerGroups
            }
            _state.update {
                it.copy(
                    source = data.source,
                    channels = data.channels,
                    favorites = data.favorites,
                    providerGroups = providerGroups,
                    savedLists = data.savedLists,
                    hiddenGroups = data.hiddenGroups,
                    history = data.history,
                    playbackPositions = data.playbackPositions,
                    loading = false,
                    error = null,
                    hydrated = true,
                )
            }
            JarvisLog.i(
                "REPO hydrate ok source=${data.source?.javaClass?.simpleName ?: "none"} " +
                    "channels=${data.channels.size} favorites=${data.favorites.size} " +
                    "history=${data.history.size}"
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            JarvisLog.e("REPO hydrate failed", error)
            _state.update {
                it.copy(
                    loading = false,
                    error = error.message,
                    hydrated = true,
                )
            }
        }
    }

    suspend fun loadStoredDraft(): FormDraft? {
        if (draftLoaded) return cachedDraft
        return try {
            val draft = storage.loadAll().draft
            cachedDraft = draft
            draftLoaded = true
            draft
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
    }

    suspend fun saveDraft(draft: FormDraft) {
        storage.saveDraft(draft)
        if (draftLoaded) cachedDraft = draft
    }

    suspend fun loadM3uUrl(url: String, mac: String?, listName: String? = null): Result<Unit> = persistLoad("m3u_url", listName) {
        JarvisLog.i(
            "REPO loadM3uUrl start url=${UrlSafety.maskUrl(url)} macProvided=${!mac.isNullOrBlank()}"
        )
        val effectiveMac = if (!mac.isNullOrBlank()) {
            MacUtils.normalize(mac)
        } else {
            MacUtils.detectFromUrl(url)
        }
        val content = m3u.fetch(url, effectiveMac)
        val channels = M3uParser.parse(content)
        if (channels.isEmpty()) {
            throw IllegalStateException(AppMessages.t("The M3U playlist contains no channels.", "Playlist-ul M3U nu conține niciun canal."))
        }
        JarvisLog.i("REPO M3U parsed channels=${channels.size}")
        val source = SourceConfig.M3uUrl(
            url = url,
            mac = effectiveMac,
            sourceId = newSourceId("local-m3u"),
        )
        LoadedSource(source, channels, deriveProviderGroups(channels))
    }

    suspend fun loadM3uRaw(content: String, listName: String? = null): Result<Unit> = persistLoad("m3u_file", listName) {
        JarvisLog.i("REPO loadM3uRaw start chars=${content.length}")
        val channels = M3uParser.parse(content)
        if (channels.isEmpty()) {
            throw IllegalStateException(AppMessages.t("The file contains no valid M3U channels (#EXTINF + URL).", "Fișierul nu conține canale M3U valide (#EXTINF + URL)."))
        }
        JarvisLog.i("REPO M3U file parsed channels=${channels.size}")
        val source = SourceConfig.M3uFile(
            url = "local-file",
            sourceId = newSourceId("local-file"),
        )
        LoadedSource(source, channels, deriveProviderGroups(channels))
    }

    suspend fun loadXtream(
        host: String,
        username: String,
        password: String,
        listName: String? = null,
    ): Result<Unit> = persistLoad("xtream", listName) {
        JarvisLog.i("REPO loadXtream start host=${UrlSafety.maskUrl(host)} userProvided=${username.isNotBlank()}")
        val loaded = xtream.load(host, username, password)
        JarvisLog.i("REPO loadXtream parsed channels=${loaded.channels.size} warnings=${loaded.warnings.size}")
        val source = SourceConfig.Xtream(
            host = host,
            username = username,
            password = password,
            sourceId = newSourceId("xtream"),
        )
        val groups = if (loaded.groups.isEmpty()) deriveProviderGroups(loaded.channels) else loaded.groups
        LoadedSource(source, loaded.channels, groups)
    }

    suspend fun loadStalker(
        portal: String,
        mac: String,
        listName: String? = null,
        serial: String? = null,
    ): Result<Unit> = persistLoad("stalker", listName) {
        val normalizedSerial = StalkerUtils.normalizeSerial(serial)
        JarvisLog.i(
            "REPO loadStalker start portal=${UrlSafety.maskUrl(portal)} " +
                "mac=${UrlSafety.maskMac(mac)} serialSet=${normalizedSerial != null}"
        )
        val loaded = stalker.load(portal, mac, serial = normalizedSerial)
        JarvisLog.i("REPO loadStalker parsed channels=${loaded.channels.size} warnings=${loaded.warnings.size}")
        if (loaded.channels.isEmpty()) {
            val warning = loaded.warnings.firstOrNull()
            throw IllegalStateException(
                if (warning != null) {
                    AppMessages.t("The portal returned no channels: $warning", "Portalul nu a returnat canale: $warning")
                } else {
                    AppMessages.t("The portal returned no channels for this MAC.", "Portalul nu a returnat niciun canal pentru acest MAC.")
                }
            )
        }
        val source = SourceConfig.Stalker(
            portal = loaded.portal.ifBlank { portal },
            mac = loaded.mac.ifBlank { StalkerUtils.normalizeMac(mac) },
            sourceId = newSourceId("stalker"),
            serial = normalizedSerial,
        )
        val groups = if (loaded.groups.isEmpty()) deriveProviderGroups(loaded.channels) else loaded.groups
        LoadedSource(source, loaded.channels, groups)
    }

    fun streamHeaders(channel: Channel): Map<String, String> {
        val source = _state.value.source
        val headers = when (source) {
            is SourceConfig.Stalker -> if (channel.stalker || channel.url.isBlank()) {
                magHeadersFor(source.portal, source.mac)
            } else {
                emptyMap()
            }

            is SourceConfig.M3uUrl -> {
                val mac = source.mac
                if (!mac.isNullOrBlank()) {
                    magHeadersFor(channel.url.ifBlank { source.url }, mac)
                } else {
                    emptyMap()
                }
            }

            else -> emptyMap()
        }
        JarvisLog.i(
            "REPO streamHeaders channel=${channel.id} headers=${headers.keys.sorted()}"
        )
        return headers
    }

    suspend fun resolveStream(channel: Channel): String {
        JarvisLog.i(
            "REPO resolveStream id=${channel.id} kind=${channel.kind} stalker=${channel.stalker} " +
                "hasUrl=${channel.url.isNotBlank()} archive=${channel.isArchivePlayback}"
        )
        if (channel.isArchivePlayback && channel.stalker && !channel.cmd.isNullOrBlank()) {
            val source = _state.value.source
            if (source !is SourceConfig.Stalker) {
                JarvisLog.w("REPO resolveStream failed: Stalker source not active for archive")
                throw IllegalStateException(AppMessages.t("The Stalker source is not active — reload the portal from SRC.", "Sursa Stalker nu este activă — reîncarcă portalul din SRC."))
            }
            val startMs = channel.archiveStartMs
            val endMs = channel.archiveEndMs
            if (startMs == null || endMs == null || endMs <= startMs) {
                JarvisLog.w("REPO resolveStream failed: invalid archive interval")
                throw IllegalStateException(AppMessages.t("The archive interval is not valid.", "Intervalul din arhivă nu este valid."))
            }
            val resolved = stalker.resolveArchiveLink(
                source.portal,
                source.mac,
                channel.cmd,
                startMs,
                endMs,
            )
            if (resolved.isBlank()) {
                JarvisLog.w("REPO resolveStream failed: blank Stalker archive link")
                throw IllegalStateException(AppMessages.t("The portal did not return an archive link.", "Portalul nu a returnat un link de arhivă."))
            }
            JarvisLog.i("REPO resolveStream Stalker archive link=${UrlSafety.maskUrl(resolved)}")
            return resolved
        }
        if (channel.url.isNotBlank()) {
            JarvisLog.i("REPO resolveStream direct url=${UrlSafety.maskUrl(channel.url)}")
            return channel.url
        }
        val cmd = channel.cmd
        if (channel.stalker && !cmd.isNullOrBlank()) {
            val source = _state.value.source
            if (source !is SourceConfig.Stalker) {
                JarvisLog.w("REPO resolveStream failed: Stalker source not active")
                throw IllegalStateException(AppMessages.t("The Stalker source is not active — reload the portal from SRC.", "Sursa Stalker nu este activă — reîncarcă portalul din SRC."))
            }
            val resolved = stalker.resolveLink(
                source.portal,
                source.mac,
                channel.kind,
                cmd,
                channel.episodeNumber,
            )
            if (resolved.isBlank()) {
                JarvisLog.w("REPO resolveStream failed: blank Stalker link")
                throw IllegalStateException(AppMessages.t("The portal did not return a playback link.", "Portalul nu a returnat un link de redare."))
            }
            JarvisLog.i("REPO resolveStream Stalker link=${UrlSafety.maskUrl(resolved)}")
            return resolved
        }
        if (channel.kind == ChannelKind.SERIES) {
            JarvisLog.w("REPO resolveStream failed: series without episodes")
            throw IllegalStateException(AppMessages.t("The series has no available episodes.", "Serialul nu are episoade disponibile."))
        }
        JarvisLog.w("REPO resolveStream failed: no URL/cmd")
        throw IllegalStateException(AppMessages.t("The channel does not have a valid stream.", "Canalul nu are un stream valid."))
    }

    suspend fun loadEpisodes(series: Channel): List<SeriesEpisode> {
        val seriesId = seriesIdOf(series)
        if (seriesId.isEmpty()) {
            JarvisLog.w("REPO loadEpisodes failed: series without id id=${series.id}")
            throw IllegalStateException(AppMessages.t("The series does not have a valid ID.", "Serialul nu are un ID valid."))
        }
        val source = _state.value.source
        JarvisLog.i(
            "REPO loadEpisodes start series=${series.id} " +
                "source=${source?.javaClass?.simpleName ?: "none"}"
        )
        val episodes = when (source) {
            is SourceConfig.Stalker -> {
                if (!series.stalker) {
                    throw IllegalStateException(AppMessages.t("The series does not belong to the active Stalker source.", "Serialul nu aparține sursei Stalker active."))
                }
                val seasons = stalker.loadSeasons(source.portal, source.mac, seriesId)
                seasons.flatMap { season ->
                    season.episodes.map { number ->
                        SeriesEpisode(
                            seasonNumber = season.number,
                            episodeNumber = number,
                            title = null,
                            channel = Channel(
                                id = "stalker-series-$seriesId-s${season.number}-e$number",
                                name = seriesEpisodeName(series.name, season.number, number, null),
                                logo = series.logo,
                                group = series.group,
                                kind = ChannelKind.SERIES,
                                seriesId = seriesId,
                                seasonNumber = season.number,
                                episodeNumber = number,
                                cmd = season.cmd,
                                stalker = true,
                            ),
                        )
                    }
                }
            }

            is SourceConfig.Xtream -> {
                val fetched = xtream.loadEpisodes(
                    source.host,
                    source.username,
                    source.password,
                    seriesId,
                )
                fetched.map { episode ->
                    SeriesEpisode(
                        seasonNumber = episode.seasonNumber,
                        episodeNumber = episode.episodeNumber,
                        title = episode.title,
                        channel = Channel(
                            id = "series-$seriesId-s${episode.seasonNumber}-e${episode.episodeNumber}",
                            name = seriesEpisodeName(
                                series.name,
                                episode.seasonNumber,
                                episode.episodeNumber,
                                episode.title,
                            ),
                            url = episode.url,
                            logo = series.logo,
                            group = series.group,
                            kind = ChannelKind.SERIES,
                            seriesId = seriesId,
                            seasonNumber = episode.seasonNumber,
                            episodeNumber = episode.episodeNumber,
                        ),
                    )
                }
            }

            else -> throw IllegalStateException(AppMessages.t("The active source has no series with episodes.", "Sursa activă nu are seriale cu episoade."))
        }
        JarvisLog.i("REPO loadEpisodes done series=${series.id} count=${episodes.size}")
        return episodes
    }

    suspend fun resolveHistoryEpisode(entry: WatchHistoryEntry): Channel? =
        resolveHistoryEpisodeWithEpisodes(entry)?.channel

    suspend fun resolveHistoryEpisodeWithEpisodes(
        entry: WatchHistoryEntry,
    ): HistoryEpisodeResolution? {
        val channels = _state.value.channels
        val cached = channels.firstOrNull { it.id == entry.channelId }
        val needsEpisodes = entry.kind == ChannelKind.SERIES && entry.episodeNumber != null
        if (cached != null && !needsEpisodes) {
            return HistoryEpisodeResolution(cached, emptyList())
        }
        if (entry.kind != ChannelKind.SERIES) {
            return cached?.let { HistoryEpisodeResolution(it, emptyList()) }
        }
        val seriesId = entry.seriesId?.trim().orEmpty()
        val season = entry.seasonNumber
        val number = entry.episodeNumber
        if (seriesId.isEmpty() || season == null || number == null) {
            return cached?.let { HistoryEpisodeResolution(it, emptyList()) }
        }
        val parent = channels.firstOrNull { channel ->
            channel.kind == ChannelKind.SERIES &&
                channel.episodeNumber == null &&
                seriesIdOf(channel) == seriesId
        } ?: run {
            val isStalker = _state.value.source is SourceConfig.Stalker
            Channel(
                id = if (isStalker) {
                    "$STALKER_SERIES_PREFIX$seriesId"
                } else {
                    "$XTREAM_SERIES_PREFIX$seriesId"
                },
                name = entry.name.substringBefore(" · S").ifBlank { entry.name },
                logo = entry.logo,
                group = entry.group,
                kind = ChannelKind.SERIES,
                seriesId = seriesId,
                stalker = isStalker,
            )
        }
        val episodes = try {
            loadEpisodes(parent)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (cached != null) return HistoryEpisodeResolution(cached, emptyList())
            throw error
        }
        val channel = episodes.firstOrNull {
            it.seasonNumber == season && it.episodeNumber == number
        }?.channel
        return when {
            channel != null -> HistoryEpisodeResolution(channel, episodes)
            cached != null -> HistoryEpisodeResolution(cached, emptyList())
            else -> null
        }
    }

    private fun seriesIdOf(series: Channel): String {
        val explicit = series.seriesId?.trim().orEmpty()
        if (explicit.isNotEmpty()) return explicit
        if (series.episodeNumber != null) return ""
        val id = series.id.trim()
        return when {
            id.startsWith(STALKER_SERIES_PREFIX) -> id.removePrefix(STALKER_SERIES_PREFIX)
            id.startsWith(XTREAM_SERIES_PREFIX) -> id.removePrefix(XTREAM_SERIES_PREFIX)
            else -> ""
        }
    }

    suspend fun refreshActive(): Result<Unit> = sourceMutex.withLock {
        val state = _state.value
        val source = state.source
            ?: return@withLock Result.failure(
                IllegalStateException(
                    AppMessages.t(
                        "There is no active playlist to refresh.",
                        "Nu există nicio listă activă de actualizat.",
                    ),
                ),
            )
        if (source is SourceConfig.M3uFile) {
            return@withLock Result.failure(
                IllegalStateException(
                    AppMessages.t(
                        "Local file playlists cannot be refreshed automatically.",
                        "Listele din fișier local nu pot fi actualizate automat.",
                    ),
                ),
            )
        }
        JarvisLog.i("REPO refreshActive start type=${source.javaClass.simpleName}")
        _state.update { it.copy(loading = true, error = null) }
        try {
            val loaded: LoadedSource = when (source) {
                is SourceConfig.M3uUrl -> {
                    val content = m3u.fetch(source.url, source.mac)
                    val channels = M3uParser.parse(content)
                    if (channels.isEmpty()) {
                        throw IllegalStateException(
                            AppMessages.t(
                                "The M3U playlist contains no channels.",
                                "Playlist-ul M3U nu conține niciun canal.",
                            ),
                        )
                    }
                    LoadedSource(source, channels, deriveProviderGroups(channels))
                }

                is SourceConfig.Xtream -> {
                    val result = xtream.load(source.host, source.username, source.password)
                    if (result.channels.isEmpty()) {
                        throw IllegalStateException(
                            AppMessages.t(
                                "The provider returned no channels.",
                                "Furnizorul nu a returnat niciun canal.",
                            ),
                        )
                    }
                    val groups = if (result.groups.isEmpty()) {
                        deriveProviderGroups(result.channels)
                    } else {
                        result.groups
                    }
                    LoadedSource(source, result.channels, groups)
                }

                is SourceConfig.Stalker -> {
                    val result = stalker.load(source.portal, source.mac, serial = source.serial)
                    if (result.channels.isEmpty()) {
                        val warning = result.warnings.firstOrNull()
                        throw IllegalStateException(
                            if (warning != null) {
                                AppMessages.t(
                                    "The portal returned no channels: $warning",
                                    "Portalul nu a returnat canale: $warning",
                                )
                            } else {
                                AppMessages.t(
                                    "The portal returned no channels for this MAC.",
                                    "Portalul nu a returnat niciun canal pentru acest MAC.",
                                )
                            },
                        )
                    }
                    val updatedSource = source.copy(
                        portal = result.portal.ifBlank { source.portal },
                        mac = result.mac.ifBlank { source.mac },
                    )
                    val groups = if (result.groups.isEmpty()) {
                        deriveProviderGroups(result.channels)
                    } else {
                        result.groups
                    }
                    LoadedSource(updatedSource, result.channels, groups)
                }

                is SourceConfig.M3uFile -> throw IllegalStateException(
                    AppMessages.t(
                        "Local file playlists cannot be refreshed automatically.",
                        "Listele din fișier local nu pot fi actualizate automat.",
                    ),
                )
            }
            val now = System.currentTimeMillis()
            var listsChanged = false
            val updatedLists = state.savedLists.map { list ->
                if (list.source.sourceId == loaded.source.sourceId) {
                    listsChanged = true
                    val entry = list.copy(
                        source = loaded.source,
                        channelCount = loaded.channels.size,
                        updatedAt = now,
                    )
                    storage.saveListChannels(entry, loaded.channels, loaded.groups)
                    entry
                } else {
                    list
                }
            }
            storage.saveChannels(loaded.source, loaded.channels, loaded.groups)
            storage.saveSource(loaded.source)
            if (listsChanged) storage.saveSavedLists(updatedLists)
            _state.update {
                it.copy(
                    source = loaded.source,
                    channels = loaded.channels,
                    providerGroups = loaded.groups,
                    savedLists = updatedLists,
                    loading = false,
                    error = null,
                )
            }
            JarvisLog.i("REPO refreshActive ok channels=${loaded.channels.size}")
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            _state.update { it.copy(loading = false) }
            throw cancelled
        } catch (error: Exception) {
            JarvisLog.e("REPO refreshActive failed", error)
            _state.update { it.copy(loading = false, error = error.message) }
            Result.failure(error)
        }
    }

    suspend fun buildBackup(settings: AppSettings): BackupPayload = sourceMutex.withLock {
        val state = _state.value
        val listEntries = state.savedLists.map { list ->
            val stored = runCatching { storage.loadListChannels(list) }.getOrNull()
            BackupListEntry(
                list = list,
                channels = stored?.channels.orEmpty(),
                groups = stored?.groups ?: ProviderGroups(),
            )
        }
        JarvisLog.i(
            "REPO buildBackup source=${state.source?.javaClass?.simpleName ?: "none"} " +
                "channels=${state.channels.size} lists=${listEntries.size}"
        )
        BackupPayload(
            createdAtMs = System.currentTimeMillis(),
            source = state.source,
            channels = state.channels,
            favorites = state.favorites,
            providerGroups = state.providerGroups,
            savedLists = listEntries,
            hiddenGroups = state.hiddenGroups,
            history = state.history,
            playbackPositions = state.playbackPositions,
            settings = settings,
        )
    }

    suspend fun restoreBackup(payload: BackupPayload): Result<Unit> = sourceMutex.withLock {
        JarvisLog.i(
            "REPO restoreBackup start source=${payload.source?.javaClass?.simpleName ?: "none"} " +
                "channels=${payload.channels.size} lists=${payload.savedLists.size}"
        )
        try {
            if (payload.source != null) {
                storage.saveSource(payload.source)
                storage.saveChannels(payload.source, payload.channels, payload.providerGroups)
            } else {
                storage.saveSource(null)
                storage.clearSourceAndChannels()
            }
            storage.saveFavorites(payload.favorites)
            storage.saveHiddenGroups(payload.hiddenGroups)
            storage.saveHistory(payload.history)
            storage.savePlaybackPositions(payload.playbackPositions)
            val lists = payload.savedLists.map { it.list }
            for (entry in payload.savedLists) {
                storage.saveListChannels(entry.list, entry.channels, entry.groups)
            }
            storage.saveSavedLists(lists)
            _state.update {
                it.copy(
                    source = payload.source,
                    channels = payload.channels,
                    providerGroups = payload.providerGroups,
                    favorites = payload.favorites,
                    savedLists = lists,
                    hiddenGroups = payload.hiddenGroups,
                    history = payload.history,
                    playbackPositions = payload.playbackPositions,
                    loading = false,
                    error = null,
                )
            }
            JarvisLog.i("REPO restoreBackup ok")
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            JarvisLog.e("REPO restoreBackup failed", error)
            _state.update { it.copy(error = error.message) }
            Result.failure(error)
        }
    }

    suspend fun clearSource() {
        sourceMutex.withLock {
            JarvisLog.i("REPO clearSource")
            _state.update {
                it.copy(
                    source = null,
                    channels = emptyList(),
                    providerGroups = ProviderGroups(),
                    loading = false,
                    error = null,
                )
            }
            try {
                storage.clearSourceAndChannels()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                JarvisLog.e("REPO clearSource failed", error)
                _state.update { it.copy(error = error.message) }
            }
        }
    }

    suspend fun saveCurrentList(name: String?): Result<Unit> = sourceMutex.withLock {
        val state = _state.value
        val source = state.source
        if (source == null || state.channels.isEmpty()) {
            return@withLock Result.failure(IllegalStateException(AppMessages.t("There is no active source to save.", "Nu există o sursă activă de salvat.")))
        }
        try {
            val updated = saveListEntry(
                existing = state.savedLists,
                requestedName = name,
                source = source,
                channels = state.channels,
                groups = state.providerGroups,
            )
            _state.update { it.copy(savedLists = updated) }
            JarvisLog.i("REPO saveCurrentList ok lists=${updated.size}")
            Result.success(Unit)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            JarvisLog.e("REPO saveCurrentList failed", error)
            Result.failure(error)
        }
    }

    suspend fun activateSavedList(id: String): Result<Unit> = sourceMutex.withLock {
        val state = _state.value
        val list = state.savedLists.firstOrNull { it.id == id }
            ?: return@withLock Result.failure(IllegalStateException(AppMessages.t("The saved list does not exist.", "Lista salvată nu există.")))
        JarvisLog.i("REPO activateSavedList id=$id")
        try {
            val stored = storage.loadListChannels(list)
                ?: return@withLock Result.failure(
                    IllegalStateException(AppMessages.t("The saved list file could not be read.", "Fișierul listei salvate nu a putut fi citit."))
                )
            if (stored.channels.isEmpty()) {
                return@withLock Result.failure(IllegalStateException(AppMessages.t("The saved list contains no channels.", "Lista salvată nu conține canale.")))
            }
            storage.saveChannels(list.source, stored.channels, stored.groups)
            storage.saveSource(list.source)
            _state.update {
                it.copy(
                    source = list.source,
                    channels = stored.channels,
                    providerGroups = stored.groups,
                    loading = false,
                    error = null,
                )
            }
            JarvisLog.i("REPO activateSavedList ok id=$id channels=${stored.channels.size}")
            Result.success(Unit)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            JarvisLog.e("REPO activateSavedList failed", error)
            Result.failure(error)
        }
    }

    suspend fun moveSavedList(id: String, delta: Int): Result<Unit> = sourceMutex.withLock {
        val current = _state.value.savedLists
        val index = current.indexOfFirst { it.id == id }
        if (index < 0) {
            return@withLock Result.failure(
                IllegalStateException(AppMessages.t("The saved list does not exist.", "Lista salvată nu există.")),
            )
        }
        val target = index + delta
        if (delta == 0 || target !in current.indices) {
            return@withLock Result.success(Unit)
        }
        val updated = current.toMutableList().apply { add(target, removeAt(index)) }
        try {
            storage.saveSavedLists(updated)
            _state.update { it.copy(savedLists = updated) }
            JarvisLog.i("REPO moveSavedList id=$id from=$index to=$target")
            Result.success(Unit)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            JarvisLog.e("REPO moveSavedList failed", error)
            Result.failure(error)
        }
    }

    suspend fun deleteSavedList(id: String): Result<Unit> = sourceMutex.withLock {
        val state = _state.value
        val list = state.savedLists.firstOrNull { it.id == id }
            ?: return@withLock Result.failure(IllegalStateException(AppMessages.t("The saved list does not exist.", "Lista salvată nu există.")))
        JarvisLog.i("REPO deleteSavedList id=$id")
        try {
            val updated = state.savedLists.filterNot { it.id == id }
            storage.saveSavedLists(updated)
            storage.deleteListChannels(id)
            val isActive = state.source?.sourceId == list.source.sourceId
            if (isActive) {
                storage.clearSourceAndChannels()
                _state.update {
                    it.copy(
                        source = null,
                        channels = emptyList(),
                        providerGroups = ProviderGroups(),
                        savedLists = updated,
                        loading = false,
                        error = null,
                    )
                }
            } else {
                _state.update { it.copy(savedLists = updated) }
            }
            JarvisLog.i("REPO deleteSavedList ok id=$id active=$isActive")
            Result.success(Unit)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            JarvisLog.e("REPO deleteSavedList failed", error)
            Result.failure(error)
        }
    }

    fun toggleFavorite(id: String) {
        var added = false
        _state.update { current ->
            added = id !in current.favorites
            val favorites = if (added) current.favorites + id else current.favorites - id
            current.copy(favorites = favorites)
        }
        JarvisLog.i("REPO favorite id=$id added=$added")
        scope.launch {
            // Snapshot inside the lock: whichever write lands last persists the latest set.
            favoritesMutex.withLock {
                val latest = _state.value.favorites
                runCatching { storage.saveFavorites(latest) }
                    .onFailure { JarvisLog.e("REPO saveFavorites failed", it) }
            }
        }
    }

    fun isFavorite(id: String): Boolean = id in _state.value.favorites

    fun recordWatch(channel: Channel) {
        var total = 0
        _state.update { current ->
            val updated = WatchHistory.record(current.history, channel, System.currentTimeMillis())
            total = updated.size
            current.copy(history = updated)
        }
        JarvisLog.i("REPO history add id=${channel.id} kind=${channel.kind} total=$total")
        scope.launch {
            historyMutex.withLock {
                val latest = _state.value.history
                runCatching { storage.saveHistory(latest) }
                    .onFailure { JarvisLog.e("REPO saveHistory failed", it) }
            }
        }
    }

    fun clearHistory() {
        _state.update { it.copy(history = emptyList()) }
        JarvisLog.i("REPO history clear")
        scope.launch {
            historyMutex.withLock {
                runCatching { storage.saveHistory(emptyList()) }
                    .onFailure { JarvisLog.e("REPO saveHistory failed", it) }
            }
        }
    }

    fun playbackPosition(channelId: String): Long =
        PlaybackPositions.positionFor(_state.value.playbackPositions, channelId)

    fun recordPlaybackPosition(channelId: String, positionMs: Long) {
        var total = 0
        _state.update { current ->
            val updated = PlaybackPositions.record(
                current.playbackPositions,
                channelId,
                positionMs,
                System.currentTimeMillis(),
            )
            total = updated.size
            current.copy(playbackPositions = updated)
        }
        JarvisLog.i("REPO playback position id=$channelId positionMs=$positionMs total=$total")
        scope.launch {
            playbackPositionsMutex.withLock {
                val latest = _state.value.playbackPositions
                runCatching { storage.savePlaybackPositions(latest) }
                    .onFailure { JarvisLog.e("REPO savePlaybackPositions failed", it) }
            }
        }
    }

    fun clearPlaybackPosition(channelId: String) {
        _state.update { current ->
            current.copy(
                playbackPositions = PlaybackPositions.clear(current.playbackPositions, channelId),
            )
        }
        JarvisLog.i("REPO playback clear id=$channelId")
        scope.launch {
            playbackPositionsMutex.withLock {
                val latest = _state.value.playbackPositions
                runCatching { storage.savePlaybackPositions(latest) }
                    .onFailure { JarvisLog.e("REPO savePlaybackPositions failed", it) }
            }
        }
    }

    fun toggleGroupHidden(kind: ChannelKind, group: String) {
        val name = group.trim()
        if (name.isEmpty()) return
        var hidden = false
        _state.update { current ->
            val existing = current.hiddenGroups.forKind(kind)
            hidden = name !in existing
            val updated = if (hidden) (existing + name).distinct() else existing - name
            current.copy(hiddenGroups = current.hiddenGroups.withKind(kind, updated))
        }
        JarvisLog.i("REPO group visibility kind=${kind.name} hidden=$hidden")
        persistHiddenGroups()
    }

    fun setHiddenGroups(kind: ChannelKind, groups: List<String>) {
        val names = groups.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        _state.update { current ->
            current.copy(hiddenGroups = current.hiddenGroups.withKind(kind, names))
        }
        JarvisLog.i("REPO group visibility kind=${kind.name} hiddenCount=${names.size}")
        persistHiddenGroups()
    }

    private fun persistHiddenGroups() {
        scope.launch {
            hiddenGroupsMutex.withLock {
                val latest = _state.value.hiddenGroups
                runCatching { storage.saveHiddenGroups(latest) }
                    .onFailure { JarvisLog.e("REPO saveHiddenGroups failed", it) }
            }
        }
    }

    private suspend fun persistLoad(
        label: String,
        listName: String?,
        block: suspend () -> LoadedSource,
    ): Result<Unit> {
        val previous = _state.value
        JarvisLog.i("REPO load $label begin (previous=${previous.source?.javaClass?.simpleName ?: "none"})")
        _state.update { it.copy(loading = true, error = null) }
        return try {
            val (source, channels, groups) = block()
            sourceMutex.withLock {
                val existing = _state.value.savedLists
                val savedLists = saveListEntry(
                    existing = existing,
                    requestedName = listName,
                    source = source,
                    channels = channels,
                    groups = groups,
                )
                storage.saveChannels(source, channels, groups)
                storage.saveSource(source)
                _state.update {
                    it.copy(
                        source = source,
                        channels = channels,
                        providerGroups = groups,
                        savedLists = savedLists,
                        loading = false,
                        error = null,
                    )
                }
                JarvisLog.i("REPO load $label success sourceId=${source.sourceId} channels=${channels.size}")
            }
            Result.success(Unit)
        } catch (error: CancellationException) {
            JarvisLog.w("REPO load $label cancelled")
            _state.update { it.copy(loading = false) }
            throw error
        } catch (error: Exception) {
            val message = error.message ?: AppMessages.t("Failed to load the source.", "Încărcarea sursei a eșuat.")
            JarvisLog.e("REPO load $label failed", error)
            _state.update { it.copy(loading = false, error = message) }
            Result.failure(error)
        }
    }

    private suspend fun saveListEntry(
        existing: List<SavedList>,
        requestedName: String?,
        source: SourceConfig,
        channels: List<Channel>,
        groups: ProviderGroups,
    ): List<SavedList> {
        val trimmed = requestedName?.trim().orEmpty()
        val match = if (trimmed.isNotEmpty()) {
            existing.firstOrNull { it.name.trim().equals(trimmed, ignoreCase = true) }
        } else {
            null
        }
        val now = System.currentTimeMillis()
        val name = match?.name ?: trimmed.ifEmpty { nextAutoListName(existing) }
        val list = if (match != null) {
            match.copy(
                source = source,
                channelCount = channels.size,
                updatedAt = now,
            )
        } else {
            val listSource = if (existing.any { it.source.sourceId == source.sourceId }) {
                cloneSourceWithNewId(source)
            } else {
                source
            }
            SavedList(
                id = newListId(),
                name = name,
                source = listSource,
                channelCount = channels.size,
                createdAt = now,
                updatedAt = now,
            )
        }
        storage.saveListChannels(list, channels, groups)
        val updated = if (match != null) {
            existing.map { if (it.id == match.id) list else it }
        } else {
            existing + list
        }
        storage.saveSavedLists(updated)
        JarvisLog.i(
            "REPO list saved id=${list.id} name=${JarvisLog.scrub(list.name)} " +
                "channels=${channels.size} updated=${match != null}"
        )
        return updated
    }

    private fun nextAutoListName(existing: List<SavedList>): String {
        val names = existing.map { it.name.trim() }
        var n = 1
        while (names.any { it.equals("Listă $n", ignoreCase = true) }) n += 1
        return "Listă $n"
    }

    private fun cloneSourceWithNewId(source: SourceConfig): SourceConfig = when (source) {
        is SourceConfig.M3uUrl -> source.copy(sourceId = newSourceId("local-m3u"))
        is SourceConfig.M3uFile -> source.copy(sourceId = newSourceId("local-file"))
        is SourceConfig.Xtream -> source.copy(sourceId = newSourceId("xtream"))
        is SourceConfig.Stalker -> source.copy(sourceId = newSourceId("stalker"))
    }

    private fun newSourceId(prefix: String): String {
        val time = System.currentTimeMillis().toString(36)
        val random = UUID.randomUUID().toString().replace("-", "").take(6)
        return "$prefix-$time-$random"
    }

    private fun newListId(): String {
        val time = System.currentTimeMillis().toString(36)
        val random = UUID.randomUUID().toString().replace("-", "").take(6)
        return "list-$time-$random"
    }
}
