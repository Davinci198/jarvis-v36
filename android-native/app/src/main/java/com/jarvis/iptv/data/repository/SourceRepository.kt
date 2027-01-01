package com.jarvis.iptv.data.repository

import com.jarvis.iptv.data.backup.BackupListEntry
import com.jarvis.iptv.data.backup.BackupPayload
import com.jarvis.iptv.data.model.ActiveProviderChannels
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelRef
import com.jarvis.iptv.data.model.ChannelVisibility
import com.jarvis.iptv.data.model.CustomCategory
import com.jarvis.iptv.data.model.FormDraft
import com.jarvis.iptv.data.model.PlaybackPositionEntry
import com.jarvis.iptv.data.model.PlaybackPositions
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.data.model.RemoteSearchResult
import com.jarvis.iptv.data.model.ResolvedCategoryEntry
import com.jarvis.iptv.data.model.ResolvedCustomCategory
import com.jarvis.iptv.data.model.SavedList
import com.jarvis.iptv.data.model.SavedListEdit
import com.jarvis.iptv.data.model.SeriesEpisode
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.model.WatchHistory
import com.jarvis.iptv.data.model.WatchHistoryEntry
import com.jarvis.iptv.data.model.deriveProviderGroups
import com.jarvis.iptv.data.model.orderedGroupNames
import com.jarvis.iptv.data.model.seriesEpisodeName
import com.jarvis.iptv.data.model.withKind
import com.jarvis.iptv.data.epg.EpgSourceUrls
import com.jarvis.iptv.data.epg.M3uEpgDiscovery
import com.jarvis.iptv.data.epg.M3uEpgHeader
import com.jarvis.iptv.data.remote.M3uParser
import com.jarvis.iptv.data.remote.M3uRemote
import com.jarvis.iptv.data.remote.MacPlayLink
import com.jarvis.iptv.data.remote.MacUtils
import com.jarvis.iptv.data.remote.StalkerCategoryLookup
import com.jarvis.iptv.data.remote.StalkerRemote
import com.jarvis.iptv.data.remote.StalkerUtils
import com.jarvis.iptv.data.remote.UrlSafety
import com.jarvis.iptv.data.remote.XtreamRemote
import com.jarvis.iptv.data.remote.magHeadersFor
import com.jarvis.iptv.data.settings.AppSettings
import com.jarvis.iptv.data.storage.SourceStorage
import com.jarvis.iptv.data.storage.StoredChannels
import com.jarvis.iptv.util.AppMessages
import com.jarvis.iptv.util.JarvisLog
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val STALKER_SERIES_PREFIX = "stalker-series-"
private const val XTREAM_SERIES_PREFIX = "series-"
private const val LEGACY_FAVORITE_CHANNELS_KEY = "legacy"
const val MAX_SECONDARY_PROVIDER_CACHES = 2

data class HistoryEpisodeResolution(
    val channel: Channel,
    val episodes: List<SeriesEpisode>,
)

data class ResolvedChannel(
    val listId: String?,
    val channel: Channel,
)

data class SourceState(
    val source: SourceConfig? = null,
    val channels: List<Channel> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val favoriteChannels: List<Channel> = emptyList(),
    val providerGroups: ProviderGroups = ProviderGroups(),
    val savedLists: List<SavedList> = emptyList(),
    val activeListIds: Set<String> = emptySet(),
    val currentListId: String? = null,
    val hiddenGroups: ProviderGroups = ProviderGroups(),
    val hiddenChannelIds: Set<String> = emptySet(),
    val history: List<WatchHistoryEntry> = emptyList(),
    val playbackPositions: List<PlaybackPositionEntry> = emptyList(),
    val customCategories: List<CustomCategory> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val hydrated: Boolean = false,
) {
    val activeProviders: List<SavedList>
        get() = savedLists.filter { it.id in activeListIds }
}

private data class LoadedSource(
    val source: SourceConfig,
    val channels: List<Channel>,
    val groups: ProviderGroups,
    val expiresAt: Long? = null,
)

private data class SavedListWrite(
    val lists: List<SavedList>,
    val list: SavedList,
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
    private val workDispatcher: CoroutineDispatcher =
        scope.coroutineContext[CoroutineDispatcher] ?: Dispatchers.Default

    private var cachedDraft: FormDraft? = null
    private var draftLoaded = false
    private val favoritesMutex = Mutex()
    private val sourceMutex = Mutex()
    private val hiddenGroupsMutex = Mutex()
    private val hiddenChannelsMutex = Mutex()
    private val historyMutex = Mutex()
    private val playbackPositionsMutex = Mutex()

    private var activeListIdsState: Set<String> = emptySet()
    private var currentListIdState: String? = null
    private var favoritesByListState: Map<String, Set<String>> = emptyMap()
    private var favoriteChannelsByListState: Map<String, List<Channel>> = emptyMap()
    private var hiddenGroupsByListState: Map<String, ProviderGroups> = emptyMap()
    private var hiddenChannelsByListState: Map<String, Set<String>> = emptyMap()
    private var customCategoriesState: List<CustomCategory> = emptyList()
    private val listStoredCache = ConcurrentHashMap<String, StoredChannels>()
    private val liveCategoryCache = ConcurrentHashMap<String, StalkerCategoryLookup>()
    private val resolvedSeriesYears = ConcurrentHashMap<String, Int>()
    private var historyAllState: List<WatchHistoryEntry> = emptyList()
    private var playbackAllState: List<PlaybackPositionEntry> = emptyList()
    private var legacyFavoritesState: Set<String> = emptySet()
    private var legacyHiddenGroupsState: ProviderGroups = ProviderGroups()
    private val loggedReferenceIssues: MutableSet<String> = ConcurrentHashMap.newKeySet()

    suspend fun hydrate() {
        JarvisLog.i("REPO hydrate start")
        try {
            val data = storage.loadAll()
            cachedDraft = data.draft
            draftLoaded = true

            // Internal full state.
            val savedLists = data.savedLists.toMutableList()
            var activeListIds = data.activeListIds.filter { id -> savedLists.any { it.id == id } }.toMutableSet()
            var currentListId = data.currentListId
            // Validate currentListId: must belong to active + saved lists and match a non-null source.
            if (currentListId != null && (data.source == null || currentListId !in activeListIds || savedLists.none { it.id == currentListId })) {
                currentListId = null
            }

            val favoritesByList = data.favoritesByList.toMutableMap()
            val favoriteChannelsByList = data.favoriteChannelsByList.toMutableMap()
            val hiddenGroupsByList = data.hiddenGroupsByList.toMutableMap()
            val hiddenChannelsByList = data.hiddenChannelsByList.toMutableMap()
            val historyAll = data.history.toMutableList()
            val playbackAll = data.playbackPositions.toMutableList()
            var legacyFavorites = data.favorites
            var legacyHiddenGroups = data.hiddenGroups
            val hadLegacyData = data.favorites.isNotEmpty() ||
                data.hiddenGroups != ProviderGroups() ||
                data.history.any { it.listId == null } ||
                data.playbackPositions.any { it.listId == null }

            var listsChanged = false
            val providerGroups = if (data.providerGroups.isEmpty()) {
                withContext(workDispatcher) { deriveProviderGroups(data.channels) }
            } else {
                data.providerGroups
            }

            // Migrate a legacy single source into a saved list when needed.
            if (data.source != null && data.channels.isNotEmpty()) {
                val match = savedLists.firstOrNull { it.source.sourceId == data.source.sourceId }
                if (match == null) {
                    val name = data.draft?.listName?.trim().orEmpty().ifEmpty {
                        nextAutoListName(savedLists)
                    }
                    val now = System.currentTimeMillis()
                    val list = SavedList(
                        id = newListId(),
                        name = name,
                        source = data.source,
                        channelCount = data.channels.size,
                        createdAt = now,
                        updatedAt = now,
                    )
                    storage.saveListChannels(list, data.channels, providerGroups)
                    savedLists.add(list)
                    storage.saveSavedLists(savedLists)
                    listsChanged = true
                    currentListId = list.id
                    activeListIds = (activeListIds + list.id).toMutableSet()
                } else if (currentListId == null || currentListId !in activeListIds) {
                    currentListId = match.id
                    activeListIds = (activeListIds + match.id).toMutableSet()
                }
            }

            val customCategories = sanitizeCategories(data.customCategories, savedLists.map { it.id }.toSet())
            val categoriesChanged = customCategories != data.customCategories

            // Assign legacy values to current provider when no map entry yet.
            var assignedLegacy = false
            if (currentListId != null) {
                if (!favoritesByList.containsKey(currentListId)) {
                    favoritesByList[currentListId] = legacyFavorites
                    assignedLegacy = true
                }
                val legacySnapshots = favoriteChannelsByList.remove(LEGACY_FAVORITE_CHANNELS_KEY)
                if (legacySnapshots != null && !favoriteChannelsByList.containsKey(currentListId)) {
                    favoriteChannelsByList[currentListId] = legacySnapshots
                }
                if (!hiddenGroupsByList.containsKey(currentListId)) {
                    hiddenGroupsByList[currentListId] = legacyHiddenGroups
                    assignedLegacy = true
                }
                if (!hiddenChannelsByList.containsKey(currentListId)) {
                    // ensure key presence not required; leave absent to keep storage clean
                }
                val updatedHistory = historyAll.map { entry ->
                    if (entry.listId == null) entry.copy(listId = currentListId) else entry
                }
                if (updatedHistory != historyAll) assignedLegacy = true
                historyAll.clear()
                historyAll.addAll(updatedHistory)
                val updatedPlayback = playbackAll.map { entry ->
                    if (entry.listId == null) entry.copy(listId = currentListId) else entry
                }
                if (updatedPlayback != playbackAll) assignedLegacy = true
                playbackAll.clear()
                playbackAll.addAll(updatedPlayback)
                if (currentListId != null && hadLegacyData) {
                    legacyFavorites = emptySet()
                    legacyHiddenGroups = ProviderGroups()
                }
            }

            // Persist normalized state when changed.
            val activeChanged = activeListIds != data.activeListIds || currentListId != data.currentListId
            if (activeChanged) {
                storage.saveActiveState(activeListIds, currentListId)
            }
            val favoriteChannelsChangedRaw = favoriteChannelsByList != data.favoriteChannelsByList
            val sanitizedFavoriteChannels = favoriteChannelsByList.mapValues { (listKey, snapshots) ->
                val favoriteIds = if (listKey == LEGACY_FAVORITE_CHANNELS_KEY) {
                    legacyFavorites
                } else {
                    favoritesByList[listKey].orEmpty()
                }
                snapshots.filter { it.id in favoriteIds }.distinctBy { it.id }
            }.filterValues { it.isNotEmpty() }
            val favoriteChannelsByListChanged = favoriteChannelsChangedRaw || sanitizedFavoriteChannels != data.favoriteChannelsByList
            favoriteChannelsByList.clear()
            favoriteChannelsByList.putAll(sanitizedFavoriteChannels)
            val favoritesByListChanged = favoritesByList != data.favoritesByList
            if (favoritesByListChanged && currentListId != null) {
                storage.saveFavoritesByList(favoritesByList)
            }
            if (favoriteChannelsByListChanged && currentListId != null) {
                storage.saveFavoriteChannelsByList(favoriteChannelsByList)
            }
            val hiddenGroupsByListChanged = hiddenGroupsByList != data.hiddenGroupsByList
            if (hiddenGroupsByListChanged && currentListId != null) {
                storage.saveHiddenGroupsByList(hiddenGroupsByList)
            }
            val hiddenChannelsByListChanged = hiddenChannelsByList != data.hiddenChannelsByList
            if (hiddenChannelsByListChanged && currentListId != null) {
                storage.saveHiddenChannelsByList(hiddenChannelsByList)
            }
            val historyChanged = historyAll != data.history
            if (historyChanged && currentListId != null) {
                storage.saveHistory(historyAll)
            }
            val playbackChanged = playbackAll != data.playbackPositions
            if (playbackChanged && currentListId != null) {
                storage.savePlaybackPositions(playbackAll)
            }
            if (categoriesChanged) {
                storage.saveCustomCategories(customCategories)
            }
            if (currentListId != null && hadLegacyData) {
                storage.saveFavorites(emptySet())
                storage.saveHiddenGroups(ProviderGroups())
            }

            val activeList = currentListId?.let { id -> savedLists.firstOrNull { it.id == id } }
            val activeSource = activeList?.source ?: data.source
            val rawActive = if (activeList != null) {
                val storedActive = runCatching { storage.loadListChannels(activeList) }.getOrNull()
                if (storedActive != null && storedActive.channels.isNotEmpty()) {
                    StoredChannels(
                        storedActive.channels,
                        if (storedActive.groups.isEmpty()) {
                            withContext(workDispatcher) { deriveProviderGroups(storedActive.channels) }
                        } else {
                            storedActive.groups
                        },
                    )
                } else {
                    StoredChannels(data.channels, providerGroups)
                }
            } else {
                StoredChannels(data.channels, providerGroups)
            }
            val activePrepared = prepareStoredChannels(activeSource, rawActive)
            val activeChannels = activePrepared.channels
            val activeProviderGroups = activePrepared.groups
            if (activeList != null && activePrepared !== rawActive) {
                val migratedList = activeList.copy(channelCount = activeChannels.size)
                val listIndex = savedLists.indexOfFirst { it.id == activeList.id }
                if (listIndex >= 0) {
                    savedLists[listIndex] = migratedList
                    runCatching {
                        storage.saveListChannels(migratedList, activeChannels, activeProviderGroups)
                        storage.saveSavedLists(savedLists)
                    }
                }
            }

            // Store internal.
            activeListIdsState = activeListIds
            currentListIdState = currentListId
            favoritesByListState = favoritesByList
            favoriteChannelsByListState = favoriteChannelsByList
            hiddenGroupsByListState = hiddenGroupsByList
            hiddenChannelsByListState = hiddenChannelsByList
            customCategoriesState = customCategories
            listStoredCache.clear()
            if (currentListId != null && activeChannels.isNotEmpty()) {
                listStoredCache[currentListId] = StoredChannels(activeChannels, activeProviderGroups)
            }
            historyAllState = historyAll
            playbackAllState = playbackAll
            legacyFavoritesState = legacyFavorites
            legacyHiddenGroupsState = legacyHiddenGroups

            // Visible view.
            val visibleFavorites = if (currentListId != null) {
                favoritesByList.getOrElse(currentListId) { emptySet() }
            } else {
                legacyFavorites
            }
            val visibleFavoriteChannels = favoriteChannelsByList[
                if (currentListId != null) currentListId else LEGACY_FAVORITE_CHANNELS_KEY
            ].orEmpty().filter { it.id in visibleFavorites }
            val visibleHiddenGroups = if (currentListId != null) {
                hiddenGroupsByList.getOrElse(currentListId) { ProviderGroups() }
            } else {
                legacyHiddenGroups
            }
            val visibleHiddenChannels = if (currentListId != null) {
                hiddenChannelsByList.getOrElse(currentListId) { emptySet() }
            } else {
                emptySet()
            }
            val visibleHistory = if (currentListId != null) {
                historyAll.filter { it.listId == currentListId }
            } else {
                historyAll.filter { it.listId == null }
            }
            val visiblePlayback = if (currentListId != null) {
                playbackAll.filter { it.listId == currentListId }
            } else {
                playbackAll.filter { it.listId == null }
            }

            _state.update {
                it.copy(
                    source = activeSource,
                    channels = activeChannels,
                    favorites = visibleFavorites,
                    favoriteChannels = visibleFavoriteChannels,
                    providerGroups = activeProviderGroups,
                    savedLists = savedLists,
                    activeListIds = activeListIds,
                    currentListId = currentListId,
                    hiddenGroups = visibleHiddenGroups,
                    hiddenChannelIds = visibleHiddenChannels,
                    history = visibleHistory,
                    playbackPositions = visiblePlayback,
                    customCategories = customCategories,
                    loading = false,
                    error = null,
                    hydrated = true,
                )
            }
            JarvisLog.i(
                "REPO hydrate ok source=${data.source?.javaClass?.simpleName ?: "none"} " +
                    "channels=${activeChannels.size} favorites=${visibleFavorites.size} " +
                    "history=${visibleHistory.size}"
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

    suspend fun loadM3uUrl(
        url: String,
        mac: String?,
        listName: String? = null,
        epgUrl: String? = null,
    ): Result<Unit> = persistLoad("m3u_url", listName) {
        val playLink = M3uParser.parseMacPlayLink(url)
        if (playLink != null) {
            JarvisLog.i(
                "REPO loadM3uUrl recognized MAC play link portal=${UrlSafety.maskUrl(playLink.portal)} " +
                    "mac=${UrlSafety.maskMac(playLink.mac)}"
            )
            return@persistLoad loadStalkerSource(playLink.portal, playLink.mac, liveOnly = true)
        }
        JarvisLog.i(
            "REPO loadM3uUrl start url=${UrlSafety.maskUrl(url)} macProvided=${!mac.isNullOrBlank()}"
        )
        val effectiveMac = if (!mac.isNullOrBlank()) {
            MacUtils.normalize(mac)
        } else {
            MacUtils.detectFromUrl(url)
        }
        if (effectiveMac != null && M3uParser.isMacPortalUrl(url)) {
            val portal = StalkerUtils.normalizePortal(url).root
            JarvisLog.i(
                "REPO loadM3uUrl recognized MAC portal portal=${UrlSafety.maskUrl(portal)} " +
                    "mac=${UrlSafety.maskMac(effectiveMac)}"
            )
            return@persistLoad loadStalkerSource(portal, effectiveMac, liveOnly = true)
        }
        val manualEpgUrl = normalizeManualEpgUrl(epgUrl)
        val content = m3u.fetch(url, effectiveMac)
        val (channels, groups) = parseM3uChannels(
            content,
            AppMessages.t("The M3U playlist contains no channels.", "Playlist-ul M3U nu conține niciun canal."),
        )
        JarvisLog.i("REPO M3U parsed channels=${channels.size}")
        val autoEpgUrls = M3uEpgDiscovery.discover(
            playlistUrl = url,
            channelUrls = channels.map { it.url },
            embedded = M3uEpgHeader.parse(content),
        )
        JarvisLog.i("REPO M3U auto epg urls=${autoEpgUrls.size}")
        val source = SourceConfig.M3uUrl(
            url = url,
            mac = effectiveMac,
            sourceId = newSourceId("local-m3u"),
            epgUrl = manualEpgUrl,
            epgUrls = autoEpgUrls,
        )
        LoadedSource(source, channels, groups)
    }

    suspend fun loadM3uRaw(
        content: String,
        listName: String? = null,
        epgUrl: String? = null,
    ): Result<Unit> = persistLoad("m3u_file", listName) {
        JarvisLog.i("REPO loadM3uRaw start chars=${content.length}")
        val manualEpgUrl = normalizeManualEpgUrl(epgUrl)
        val (channels, groups) = parseM3uChannels(
            content,
            AppMessages.t("The file contains no valid M3U channels (#EXTINF + URL).", "Fișierul nu conține canale M3U valide (#EXTINF + URL)."),
        )
        JarvisLog.i("REPO M3U file parsed channels=${channels.size}")
        val autoEpgUrls = M3uEpgDiscovery.discover(
            playlistUrl = null,
            channelUrls = channels.map { it.url },
            embedded = M3uEpgHeader.parse(content),
        )
        JarvisLog.i("REPO M3U file auto epg urls=${autoEpgUrls.size}")
        val source = SourceConfig.M3uFile(
            url = "local-file",
            sourceId = newSourceId("local-file"),
            epgUrls = EpgSourceUrls.combineEpgUrls(manualEpgUrl, autoEpgUrls),
        )
        LoadedSource(source, channels, groups)
    }

    private fun normalizeManualEpgUrl(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        if (value.length > 2048 || !UrlSafety.isHttpUrl(value)) {
            throw IllegalArgumentException(
                AppMessages.t(
                    "Invalid EPG URL (must start with http:// or https://).",
                    "URL EPG invalid (trebuie să înceapă cu http:// sau https://).",
                ),
            )
        }
        return value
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
        val groups = if (loaded.groups.isEmpty()) {
            withContext(workDispatcher) { deriveProviderGroups(loaded.channels) }
        } else {
            loaded.groups
        }
        LoadedSource(source, loaded.channels, groups)
    }

    suspend fun loadStalker(portal: String, mac: String, listName: String? = null): Result<Unit> = persistLoad("stalker", listName) {
        loadStalkerSource(portal, mac)
    }

    private suspend fun loadStalkerSource(
        portal: String,
        mac: String,
        liveOnly: Boolean = false,
    ): LoadedSource {
        JarvisLog.i(
            "REPO loadStalker start portal=${UrlSafety.maskUrl(portal)} mac=${UrlSafety.maskMac(mac)} liveOnly=$liveOnly"
        )
        val normalizedPortal = runCatching { StalkerUtils.normalizePortal(portal).root }.getOrNull()
        val normalizedMac = runCatching { StalkerUtils.normalizeMac(mac) }.getOrNull()
        if (normalizedPortal != null && normalizedMac != null) {
            val target = normalizedPortal to normalizedMac
            val current = _state.value
            val currentSource = current.source
            if (currentSource is SourceConfig.Stalker &&
                current.channels.isNotEmpty() &&
                normalizeStalkerSource(currentSource) == target
            ) {
                val groups = if (current.providerGroups.isEmpty()) {
                    withContext(workDispatcher) { deriveProviderGroups(current.channels) }
                } else {
                    current.providerGroups
                }
                JarvisLog.i("REPO loadStalker cache hit current channels=${current.channels.size}")
                return LoadedSource(
                    currentSource,
                    current.channels,
                    groups,
                    expiresAt = current.savedLists
                        .firstOrNull { it.id == current.currentListId }
                        ?.expiresAt,
                )
            }
            val saved = current.savedLists
                .filter { it.source is SourceConfig.Stalker && it.channelCount > 0 }
                .filter { normalizeStalkerSource(it.source as SourceConfig.Stalker) == target }
                .maxByOrNull { it.channelCount }
            if (saved != null) {
                val stored = loadListForSwitch(saved)
                if (stored != null && stored.channels.isNotEmpty()) {
                    val groups = if (stored.groups.isEmpty()) {
                        withContext(workDispatcher) { deriveProviderGroups(stored.channels) }
                    } else {
                        stored.groups
                    }
                    JarvisLog.i(
                        "REPO loadStalker cache hit saved id=${saved.id} channels=${stored.channels.size}"
                    )
                    return LoadedSource(saved.source, stored.channels, groups, expiresAt = saved.expiresAt)
                }
            }
        }
        val loaded = if (liveOnly) stalker.loadLive(portal, mac) else stalker.load(portal, mac)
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
        )
        val groups = if (loaded.groups.isEmpty()) {
            withContext(workDispatcher) { deriveProviderGroups(loaded.channels) }
        } else {
            loaded.groups
        }
        return LoadedSource(source, loaded.channels, groups, expiresAt = loaded.expiresAt)
    }

    private fun normalizeStalkerSource(source: SourceConfig.Stalker): Pair<String, String>? {
        val portal = runCatching { StalkerUtils.normalizePortal(source.portal).root }.getOrNull() ?: return null
        val mac = runCatching { StalkerUtils.normalizeMac(source.mac) }.getOrNull() ?: return null
        return portal to mac
    }

    private suspend fun cachedLiveCategories(portal: String, mac: String): StalkerCategoryLookup? {
        val cacheKey = "$portal|$mac"
        liveCategoryCache[cacheKey]?.let { return it }
        val target = portal to mac
        val current = _state.value
        val currentSource = current.source
        if (currentSource is SourceConfig.Stalker &&
            current.channels.isNotEmpty() &&
            normalizeStalkerSource(currentSource) == target
        ) {
            liveLookupFromChannels(current.channels, current.providerGroups)?.let { lookup ->
                liveCategoryCache[cacheKey] = lookup
                JarvisLog.i("REPO live categories cache hit current mapped=${lookup.groupByStreamId.size}")
                return lookup
            }
        }
        val saved = current.savedLists
            .filter { it.source is SourceConfig.Stalker && it.channelCount > 0 }
            .filter { normalizeStalkerSource(it.source as SourceConfig.Stalker) == target }
            .maxByOrNull { it.channelCount }
        if (saved != null) {
            val stored = loadListForSwitch(saved)
            if (stored != null) {
                val groups = if (stored.groups.isEmpty()) {
                    withContext(workDispatcher) { deriveProviderGroups(stored.channels) }
                } else {
                    stored.groups
                }
                liveLookupFromChannels(stored.channels, groups)?.let { lookup ->
                    liveCategoryCache[cacheKey] = lookup
                    JarvisLog.i(
                        "REPO live categories cache hit saved id=${saved.id} mapped=${lookup.groupByStreamId.size}"
                    )
                    return lookup
                }
            }
        }
        return null
    }

    private fun liveLookupFromChannels(
        channels: List<Channel>,
        groups: ProviderGroups,
    ): StalkerCategoryLookup? {
        val map = LinkedHashMap<String, String>()
        for (channel in channels) {
            if (channel.kind != ChannelKind.LIVE) continue
            val group = channel.group?.takeIf { it.isNotBlank() } ?: continue
            val id = channel.id.removePrefix("stalker-live-")
            if (id.isNotEmpty() && id != channel.id) map.putIfAbsent(id, group)
        }
        if (map.isEmpty()) return null
        return StalkerCategoryLookup(map, groups.live)
    }

    private suspend fun parseM3uChannels(
        content: String,
        emptyMessage: String,
    ): Pair<List<Channel>, ProviderGroups> {
        val parsed = withContext(workDispatcher) { M3uParser.parse(content) }
        if (parsed.isEmpty()) throw IllegalStateException(emptyMessage)
        return enrichM3uChannels(parsed)
    }

    private suspend fun enrichM3uChannels(
        parsed: List<Channel>,
    ): Pair<List<Channel>, ProviderGroups> {
        val links = HashMap<String, MacPlayLink>()
        for (channel in parsed) {
            M3uParser.parseMacPlayLink(channel.url)?.let { links[channel.id] = it }
        }
        val missingLive = parsed.filter { channel ->
            channel.kind == ChannelKind.LIVE &&
                channel.group.isNullOrBlank() &&
                links[channel.id]?.kind == ChannelKind.LIVE
        }
        val lookups = HashMap<Pair<String, String>, StalkerCategoryLookup>()
        val portals = missingLive
            .mapNotNull { channel -> links[channel.id]?.let { it.portal to it.mac } }
            .distinct()
        for ((portal, mac) in portals) {
            val cached = cachedLiveCategories(portal, mac)
            val lookup = if (cached != null) {
                cached
            } else {
                try {
                    stalker.liveCategories(portal, mac)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    JarvisLog.w(
                        "REPO M3U category lookup failed portal=${UrlSafety.maskUrl(portal)} " +
                            "mac=${UrlSafety.maskMac(mac)}: ${error.message}"
                    )
                    null
                }
            }
            if (lookup != null && lookup.groupByStreamId.isNotEmpty()) {
                liveCategoryCache["$portal|$mac"] = lookup
                lookups[portal to mac] = lookup
            }
        }
        val enriched = if (lookups.isEmpty()) {
            parsed
        } else {
            parsed.map { channel ->
                if (!channel.group.isNullOrBlank()) {
                    channel
                } else {
                    val link = links[channel.id]
                    val group = link?.let { lookups[it.portal to it.mac]?.groupByStreamId?.get(it.streamKey) }
                    if (group.isNullOrBlank()) channel else channel.copy(group = group)
                }
            }
        }
        JarvisLog.i(
            "REPO M3U enriched channels=${enriched.size} listed=${parsed.size} " +
                "macPortals=${portals.size} categorized=${enriched.count { !it.group.isNullOrBlank() }}"
        )
        val derived = withContext(workDispatcher) { deriveProviderGroups(enriched) }
        val providerOrder = LinkedHashSet<String>()
        for (lookup in lookups.values) providerOrder += lookup.groupOrder
        val groups = if (providerOrder.isEmpty()) {
            derived
        } else {
            derived.copy(
                live = orderedGroupNames(
                    enriched.filter { it.kind == ChannelKind.LIVE },
                    providerOrder.toList(),
                ),
            )
        }
        return enriched to groups
    }

    private fun sourceForList(listId: String?): SourceConfig? {
        val state = _state.value
        if (listId == null || listId == state.currentListId) return state.source
        return state.savedLists.firstOrNull { it.id == listId }?.source
    }

    fun streamHeaders(channel: Channel, listId: String? = null): Map<String, String> {
        val source = sourceForList(listId)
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
            "REPO streamHeaders channel=${channel.id} list=${listId ?: "current"} " +
                "headers=${headers.keys.sorted()}"
        )
        return headers
    }

    suspend fun resolveStream(channel: Channel, listId: String? = null): String {
        JarvisLog.i(
            "REPO resolveStream id=${channel.id} list=${listId ?: "current"} kind=${channel.kind} " +
                "stalker=${channel.stalker} hasUrl=${channel.url.isNotBlank()} " +
                "archive=${channel.isArchivePlayback}"
        )
        if (channel.isArchivePlayback && channel.stalker && !channel.cmd.isNullOrBlank()) {
            val source = sourceForList(listId)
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
            val source = sourceForList(listId)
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

    /**
     * Legacy channels saved before the release year was mapped have no year.
     * Resolve it from the portal search once so metadata and subtitle lookups
     * pick the right remake instead of an older namesake.
     */
    suspend fun resolveChannelYear(channel: Channel): Channel {
        if (channel.kind != ChannelKind.SERIES || channel.year != null) return channel
        val source = _state.value.source as? SourceConfig.Stalker ?: return channel
        val seriesId = seriesIdOf(channel).ifEmpty { channel.seriesId?.trim().orEmpty() }
        if (seriesId.isEmpty()) return channel
        val cacheKey = "${source.portal.trimEnd('/')}|$seriesId"
        resolvedSeriesYears[cacheKey]?.let { year -> return channel.copy(year = year) }
        val title = channel.name.substringBefore(" · ").trim().ifEmpty { channel.name.trim() }
        if (title.isEmpty()) return channel
        val year = try {
            val results = stalker.search(source.portal, source.mac, ChannelKind.SERIES, title)
            val match = results.firstOrNull { candidate ->
                candidate.year != null && (
                    candidate.seriesId == seriesId ||
                        candidate.id == channel.id ||
                        candidate.id == "$STALKER_SERIES_PREFIX$seriesId"
                    )
            } ?: results.firstOrNull { candidate ->
                candidate.year != null && candidate.name.trim().equals(title, ignoreCase = true)
            }
            match?.year
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            JarvisLog.w("REPO resolveChannelYear failed series=$seriesId error=${error.javaClass.simpleName}")
            null
        }
        if (year == null) return channel
        resolvedSeriesYears[cacheKey] = year
        JarvisLog.i("REPO resolveChannelYear series=$seriesId year=$year")
        return channel.copy(year = year)
    }

    suspend fun loadEpisodes(series: Channel): List<SeriesEpisode> {
        val seriesId = seriesIdOf(series)
        if (seriesId.isEmpty()) {
            JarvisLog.w("REPO loadEpisodes failed: series without id id=${series.id}")
            throw IllegalStateException(AppMessages.t("The series does not have a valid ID.", "Serialul nu are un ID valid."))
        }
        val embedded = series.episodes
        if (embedded.isNotEmpty()) {
            JarvisLog.i("REPO loadEpisodes embedded series=${series.id} count=${embedded.size}")
            return embedded
        }
        val storedParent = _state.value.channels.firstOrNull { channel ->
            channel.kind == ChannelKind.SERIES &&
                channel.episodeNumber == null &&
                channel.episodes.isNotEmpty() &&
                seriesIdOf(channel) == seriesId
        }
        if (storedParent != null) {
            JarvisLog.i(
                "REPO loadEpisodes stored series=${series.id} count=${storedParent.episodes.size}"
            )
            return storedParent.episodes
        }
        val source = _state.value.source
        JarvisLog.i(
            "REPO loadEpisodes start series=${series.id} " +
                "source=${source?.javaClass?.simpleName ?: "none"}"
        )
        val seriesYear = resolveChannelYear(series).year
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
                                year = seriesYear,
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
                            year = seriesYear,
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
        val seriesId = com.jarvis.iptv.data.model.SeriesResume.seriesKeyOf(entry).orEmpty()
        val season = entry.seasonNumber
        val number = entry.episodeNumber
        if (seriesId.isEmpty() || season == null || number == null) {
            return cached?.let { HistoryEpisodeResolution(it, emptyList()) }
        }
        val parent = (channels.firstOrNull { channel ->
            channel.kind == ChannelKind.SERIES &&
                channel.episodeNumber == null &&
                seriesIdOf(channel) == seriesId
        } ?: Channel(
            id = if (_state.value.source is SourceConfig.Stalker) {
                "$STALKER_SERIES_PREFIX$seriesId"
            } else {
                "$XTREAM_SERIES_PREFIX$seriesId"
            },
            name = entry.name.substringBefore(" · S").ifBlank { entry.name },
            logo = entry.logo,
            group = entry.group,
            kind = ChannelKind.SERIES,
            year = entry.year,
            seriesId = seriesId,
            stalker = _state.value.source is SourceConfig.Stalker,
        )).let { candidate ->
            if (candidate.year == null && entry.year != null) candidate.copy(year = entry.year) else candidate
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

    suspend fun refreshActive(): Result<Unit> {
        val currentId = _state.value.currentListId
        if (currentId != null) return refreshSavedList(currentId)
        return refreshLegacySource()
    }

    private suspend fun refreshLegacySource(): Result<Unit> = sourceMutex.withLock {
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
            val loaded = loadSource(source)
            val now = System.currentTimeMillis()
            var listsChanged = false
            val updatedLists = state.savedLists.map { list ->
                if (list.source.sourceId == loaded.source.sourceId) {
                    listsChanged = true
                    val entry = list.copy(
                        source = loaded.source,
                        channelCount = loaded.channels.size,
                        updatedAt = now,
                        expiresAt = loaded.expiresAt ?: list.expiresAt,
                    )
                    storage.saveListChannels(entry, loaded.channels, loaded.groups)
                    entry
                } else {
                    list
                }
            }
            storage.saveChannels(loaded.source, loaded.channels, loaded.groups)
            storage.saveSource(loaded.source)
            listStoredCache.clear()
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

    /**
     * Silent refresh that fetches outside [sourceMutex] and never toggles loading, so the
     * user can switch providers instantly while it runs. Updates only [targetListId].
     */
    suspend fun refreshActiveInBackground(targetListId: String?): Result<Unit> {
        if (targetListId == null) return refreshActive()
        val state = _state.value
        val list = state.savedLists.firstOrNull { it.id == targetListId }
            ?: return Result.failure(
                IllegalStateException(
                    AppMessages.t("The saved list does not exist.", "Lista salvată nu există."),
                ),
            )
        val source = list.source
        if (source is SourceConfig.M3uFile) {
            return Result.failure(
                IllegalStateException(
                    AppMessages.t(
                        "Local file playlists cannot be refreshed automatically.",
                        "Listele din fișier local nu pot fi actualizate automat.",
                    ),
                ),
            )
        }
        JarvisLog.i("REPO refreshActive background start list=$targetListId type=${source.javaClass.simpleName}")
        return try {
            val loaded = loadSource(source)
            var appliedList: SavedList? = null
            var appliedCurrent = false
            val applied = sourceMutex.withLock {
                val currentState = _state.value
                val existing = currentState.savedLists.firstOrNull { it.id == targetListId }
                    ?: return@withLock Result.failure(
                        IllegalStateException(
                            AppMessages.t("The saved list does not exist.", "Lista salvată nu există."),
                        ),
                    )
                if (existing.source.sourceId != source.sourceId) {
                    return@withLock Result.failure(
                        IllegalStateException(
                            AppMessages.t(
                                "The saved list changed while refreshing.",
                                "Lista salvată s-a schimbat în timpul actualizării.",
                            ),
                        ),
                    )
                }
                val now = System.currentTimeMillis()
                val updatedList = existing.copy(
                    source = loaded.source,
                    channelCount = loaded.channels.size,
                    updatedAt = now,
                    expiresAt = loaded.expiresAt ?: existing.expiresAt,
                )
                val stored = StoredChannels(loaded.channels, loaded.groups)
                if (loaded.channels.isNotEmpty()) {
                    listStoredCache[updatedList.id] = stored
                } else {
                    listStoredCache.remove(updatedList.id)
                }
                val updatedLists = currentState.savedLists.map {
                    if (it.id == updatedList.id) updatedList else it
                }
                storage.saveSavedLists(updatedLists)
                val stillCurrent = currentState.currentListId == updatedList.id
                if (stillCurrent) {
                    storage.saveSource(loaded.source)
                    _state.update {
                        it.copy(
                            source = loaded.source,
                            channels = loaded.channels,
                            providerGroups = loaded.groups,
                            savedLists = updatedLists,
                            error = null,
                        )
                    }
                } else {
                    _state.update { it.copy(savedLists = updatedLists) }
                }
                appliedList = updatedList
                appliedCurrent = stillCurrent
                Result.success(Unit)
            }
            if (applied.isFailure) return applied
            val updatedList = appliedList ?: return Result.success(Unit)
            // Heavy file encryption/JSON write happens outside sourceMutex so provider
            // switching stays instant even with very large playlists.
            storage.saveListChannels(updatedList, loaded.channels, loaded.groups)
            if (appliedCurrent) {
                runCatching { storage.saveChannels(updatedList.source, loaded.channels, loaded.groups) }
                    .onFailure { JarvisLog.e("REPO refresh background saveChannels failed", it) }
            }
            if (_state.value.savedLists.none { it.id == updatedList.id }) {
                storage.deleteListChannels(updatedList.id)
                listStoredCache.remove(updatedList.id)
            }
            JarvisLog.i(
                "REPO refreshActive background ok list=${updatedList.id} " +
                    "channels=${loaded.channels.size} current=$appliedCurrent",
            )
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            JarvisLog.w("REPO refreshActive background failed list=$targetListId: ${error.message}")
            Result.failure(error)
        }
    }

    private suspend fun loadSource(source: SourceConfig): LoadedSource {
        JarvisLog.i("REPO loadSource start type=${source.javaClass.simpleName}")
        return when (source) {
            is SourceConfig.M3uUrl -> {
                val content = m3u.fetch(source.url, source.mac)
                val (channels, groups) = parseM3uChannels(
                    content,
                    AppMessages.t(
                        "The M3U playlist contains no channels.",
                        "Playlist-ul M3U nu conține niciun canal.",
                    ),
                )
                LoadedSource(source, channels, groups)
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
                    withContext(workDispatcher) { deriveProviderGroups(result.channels) }
                } else {
                    result.groups
                }
                LoadedSource(source, result.channels, groups)
            }

            is SourceConfig.Stalker -> {
                val result = stalker.load(source.portal, source.mac)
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
                    withContext(workDispatcher) { deriveProviderGroups(result.channels) }
                } else {
                    result.groups
                }
                LoadedSource(updatedSource, result.channels, groups, expiresAt = result.expiresAt)
            }

            is SourceConfig.M3uFile -> throw IllegalStateException(
                AppMessages.t(
                    "Local file playlists cannot be refreshed automatically.",
                    "Listele din fișier local nu pot fi actualizate automat.",
                ),
            )
        }
    }

    suspend fun buildBackup(settings: AppSettings): BackupPayload = sourceMutex.withLock {
        val state = _state.value
        val listEntries = state.savedLists.map { list ->
            val stored = runCatching { storage.loadListChannels(list) }.getOrNull()
                ?.let { prepareStoredChannels(list.source, it) }
            BackupListEntry(
                list = list,
                channels = stored?.channels.orEmpty(),
                groups = stored?.groups ?: ProviderGroups(),
            )
        }
        val existingIds = state.savedLists.map { it.id }.toSet()
        val sourceIds = state.savedLists.map { it.source.sourceId }.toSet()
        val sanitizedSettings = settings.retainProviders(existingIds, sourceIds)
        JarvisLog.i(
            "REPO buildBackup source=${state.source?.javaClass?.simpleName ?: "none"} " +
                "channels=${state.channels.size} lists=${listEntries.size}"
        )
        BackupPayload(
            formatVersion = 3,
            createdAtMs = System.currentTimeMillis(),
            source = state.source,
            channels = state.channels,
            favorites = state.favorites,
            providerGroups = state.providerGroups,
            savedLists = listEntries,
            hiddenGroups = state.hiddenGroups,
            history = historyAllState.filter { it.listId in existingIds },
            playbackPositions = playbackAllState.filter { it.listId in existingIds },
            settings = sanitizedSettings,
            activeListIds = state.activeListIds,
            currentListId = state.currentListId,
            favoritesByList = favoritesByListState.filterKeys { it in existingIds },
            hiddenGroupsByList = hiddenGroupsByListState.filterKeys { it in existingIds },
            hiddenChannelsByList = hiddenChannelsByListState.filterKeys { it in existingIds },
            customCategories = sanitizeCategories(customCategoriesState, existingIds),
        )
    }

    suspend fun restoreBackup(payload: BackupPayload): Result<Unit> = sourceMutex.withLock {
        JarvisLog.i(
            "REPO restoreBackup start source=${payload.source?.javaClass?.simpleName ?: "none"} " +
                "channels=${payload.channels.size} lists=${payload.savedLists.size} v=${payload.formatVersion}"
        )
        try {
            // Derive canonical v2 state first (no storage writes yet).
            val lists = payload.savedLists.map { it.list }.toMutableList()
            val favoritesByList = payload.favoritesByList.toMutableMap()
            val hiddenGroupsByList = payload.hiddenGroupsByList.toMutableMap()
            val hiddenChannelsByList = payload.hiddenChannelsByList.toMutableMap()
            val historyAll = mutableListOf<WatchHistoryEntry>()
            val playbackAll = mutableListOf<PlaybackPositionEntry>()

            val isV2 = payload.formatVersion >= 2
            var activeListIds: MutableSet<String>
            var currentListId: String?

            if (isV2) {
                activeListIds = payload.activeListIds
                    .filter { id -> lists.any { it.id == id } }
                    .toMutableSet()
                currentListId = payload.currentListId
                historyAll += payload.history
                playbackAll += payload.playbackPositions
            } else {
                // v1 migration: create/use a saved list for the source when present.
                activeListIds = mutableSetOf()
                currentListId = null
                if (payload.source != null && payload.channels.isNotEmpty()) {
                    val match = lists.firstOrNull { it.source.sourceId == payload.source.sourceId }
                    val migratedId = if (match != null) {
                        match.id
                    } else {
                        val name = nextAutoListName(lists)
                        val now = System.currentTimeMillis()
                        val list = SavedList(
                            id = newListId(),
                            name = name,
                            source = payload.source,
                            channelCount = payload.channels.size,
                            createdAt = now,
                            updatedAt = now,
                        )
                        lists.add(list)
                        list.id
                    }
                    activeListIds = mutableSetOf(migratedId)
                    currentListId = migratedId
                    if (!favoritesByList.containsKey(migratedId)) {
                        favoritesByList[migratedId] = payload.favorites
                    }
                    if (!hiddenGroupsByList.containsKey(migratedId)) {
                        hiddenGroupsByList[migratedId] = payload.hiddenGroups
                    }
                    if (!hiddenChannelsByList.containsKey(migratedId)) {
                        hiddenChannelsByList[migratedId] = emptySet()
                    }
                }
                // Rewrite legacy entries with null listId.
                val targetId = currentListId
                historyAll += payload.history.map { entry ->
                    if (entry.listId == null && targetId != null) entry.copy(listId = targetId) else entry
                }
                playbackAll += payload.playbackPositions.map { entry ->
                    if (entry.listId == null && targetId != null) entry.copy(listId = targetId) else entry
                }
            }

            // Filter active ids to saved lists.
            activeListIds = activeListIds.filter { id -> lists.any { it.id == id } }.toMutableSet()

            // Resolve currentListId: must be active + saved; fallback to list matching source sourceId.
            if (currentListId != null &&
                (currentListId !in activeListIds || lists.none { it.id == currentListId })
            ) {
                val fallback = payload.source?.let { s ->
                    lists.firstOrNull { it.source.sourceId == s.sourceId }?.id
                }
                if (fallback != null) {
                    currentListId = fallback
                    activeListIds.add(fallback)
                } else {
                    currentListId = null
                }
            }
            if (currentListId == null && payload.source != null && lists.isNotEmpty()) {
                val fallback = lists.firstOrNull { it.source.sourceId == payload.source.sourceId }?.id
                if (fallback != null) {
                    currentListId = fallback
                    activeListIds.add(fallback)
                }
            }

            // Keep only state for lists that actually exist in this payload.
            val allowedIds = lists.map { it.id }.toSet()
            favoritesByList.keys.retainAll { it in allowedIds }
            hiddenGroupsByList.keys.retainAll { it in allowedIds }
            hiddenChannelsByList.keys.retainAll { it in allowedIds }
            val customCategories = sanitizeCategories(payload.customCategories, allowedIds)

            // Persist canonical state.
            if (payload.source != null) {
                storage.saveSource(payload.source)
                storage.saveChannels(payload.source, payload.channels, payload.providerGroups)
            } else {
                storage.saveSource(null)
                storage.clearSourceAndChannels()
            }
            // Save each saved list channel file.
            for (list in lists) {
                val entry = payload.savedLists.firstOrNull { it.list.id == list.id }
                if (entry != null) {
                    storage.saveListChannels(list, entry.channels, entry.groups)
                } else if (payload.source != null && list.source.sourceId == payload.source.sourceId) {
                    storage.saveListChannels(list, payload.channels, payload.providerGroups)
                } else {
                    storage.saveListChannels(list, emptyList(), ProviderGroups())
                }
            }
            storage.saveSavedLists(lists)
            storage.saveActiveState(activeListIds, currentListId)
            storage.saveFavoritesByList(favoritesByList)
            storage.saveFavoriteChannelsByList(emptyMap())
            storage.saveHiddenGroupsByList(hiddenGroupsByList)
            storage.saveHiddenChannelsByList(hiddenChannelsByList)
            storage.saveCustomCategories(customCategories)
            storage.saveHistory(historyAll)
            storage.savePlaybackPositions(playbackAll)
            if (currentListId != null) {
                storage.saveFavorites(emptySet())
                storage.saveHiddenGroups(ProviderGroups())
            }

            // Internal state.
            activeListIdsState = activeListIds
            currentListIdState = currentListId
            favoritesByListState = favoritesByList
            favoriteChannelsByListState = emptyMap()
            hiddenGroupsByListState = hiddenGroupsByList
            hiddenChannelsByListState = hiddenChannelsByList
            customCategoriesState = customCategories
            listStoredCache.clear()
            historyAllState = historyAll
            playbackAllState = playbackAll
            legacyFavoritesState = emptySet()
            legacyHiddenGroupsState = ProviderGroups()

            // Visible view.
            val visibleFavorites = if (currentListId != null) {
                favoritesByList.getOrElse(currentListId) { emptySet() }
            } else {
                emptySet()
            }
            val visibleHiddenGroups = if (currentListId != null) {
                hiddenGroupsByList.getOrElse(currentListId) { ProviderGroups() }
            } else {
                ProviderGroups()
            }
            val visibleHiddenChannels = if (currentListId != null) {
                hiddenChannelsByList.getOrElse(currentListId) { emptySet() }
            } else {
                emptySet()
            }
            val visibleHistory = if (currentListId != null) {
                historyAll.filter { it.listId == currentListId }
            } else {
                historyAll.filter { it.listId == null }
            }
            val visiblePlayback = if (currentListId != null) {
                playbackAll.filter { it.listId == currentListId }
            } else {
                playbackAll.filter { it.listId == null }
            }

            _state.update {
                it.copy(
                    source = payload.source,
                    channels = payload.channels,
                    providerGroups = payload.providerGroups,
                    favorites = visibleFavorites,
                    favoriteChannels = emptyList(),
                    savedLists = lists,
                    activeListIds = activeListIds,
                    currentListId = currentListId,
                    hiddenGroups = visibleHiddenGroups,
                    hiddenChannelIds = visibleHiddenChannels,
                    history = visibleHistory,
                    playbackPositions = visiblePlayback,
                    customCategories = customCategories,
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
            activeListIdsState = emptySet()
            currentListIdState = null
            legacyFavoritesState = emptySet()
            legacyHiddenGroupsState = ProviderGroups()
            _state.update {
                it.copy(
                    source = null,
                    channels = emptyList(),
                    providerGroups = ProviderGroups(),
                    activeListIds = emptySet(),
                    currentListId = null,
                    favorites = emptySet(),
                    favoriteChannels = emptyList(),
                    hiddenGroups = ProviderGroups(),
                    hiddenChannelIds = emptySet(),
                    history = emptyList(),
                    playbackPositions = emptyList(),
                    loading = false,
                    error = null,
                )
            }
            try {
                storage.saveActiveState(emptySet(), null)
                storage.clearSourceAndChannels()
                storage.saveFavorites(emptySet())
                storage.saveHiddenGroups(ProviderGroups())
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
            val written = saveListEntry(
                existing = state.savedLists,
                requestedName = name,
                source = source,
                channels = state.channels,
                groups = state.providerGroups,
            )
            val updated = written.lists
            val saved = written.list
            storage.saveChannels(saved.source, state.channels, state.providerGroups)
            storage.saveSource(saved.source)
            activeListIdsState = activeListIdsState + saved.id
            currentListIdState = saved.id
            storage.saveActiveState(activeListIdsState, currentListIdState)
            val fav = favoritesByListState.getOrElse(saved.id) { emptySet() }
            val favChannels = favoriteSnapshotsFor(saved.id)
            val hg = hiddenGroupsByListState.getOrElse(saved.id) { ProviderGroups() }
            val hc = hiddenChannelsByListState.getOrElse(saved.id) { emptySet() }
            val hist = historyAllState.filter { it.listId == saved.id }
            val pos = playbackAllState.filter { it.listId == saved.id }
            _state.update {
                it.copy(
                    source = saved.source,
                    savedLists = updated,
                    activeListIds = activeListIdsState,
                    currentListId = currentListIdState,
                    favorites = fav,
                    favoriteChannels = favChannels,
                    hiddenGroups = hg,
                    hiddenChannelIds = hc,
                    history = hist,
                    playbackPositions = pos,
                )
            }
            JarvisLog.i("REPO saveCurrentList ok lists=${updated.size}")
            Result.success(Unit)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            JarvisLog.e("REPO saveCurrentList failed", error)
            Result.failure(error)
        }
    }

    private suspend fun prepareStoredChannels(
        source: SourceConfig?,
        stored: StoredChannels,
    ): StoredChannels {
        if (source !is SourceConfig.M3uUrl && source !is SourceConfig.M3uFile) return stored
        if (stored.channels.isEmpty()) return stored
        val regrouped = withContext(workDispatcher) { M3uParser.regroupSeries(stored.channels) }
        if (regrouped === stored.channels) return stored
        val groups = if (stored.groups.isEmpty()) {
            withContext(workDispatcher) { deriveProviderGroups(regrouped) }
        } else {
            stored.groups
        }
        return StoredChannels(regrouped, groups)
    }

    private suspend fun loadListForSwitch(list: SavedList): StoredChannels? {
        listStoredCache[list.id]?.takeIf { it.channels.isNotEmpty() }?.let { return it }
        val loaded = storage.loadListChannels(list) ?: return null
        val prepared = prepareStoredChannels(list.source, loaded)
        if (prepared.channels.isNotEmpty()) listStoredCache[list.id] = prepared
        return prepared
    }

    /**
     * Resolves a channel by id for deep links and EPG reminders. Prefers the given
     * provider list, then the current list, then searches cached/stored saved lists.
     * When a channel lives in another list, that provider is activated/selected so it
     * can be played.
     */
    suspend fun findChannel(
        channelId: String,
        listId: String? = null,
        reject: (Channel) -> Boolean = { false },
    ): ResolvedChannel? {
        val wanted = channelId.trim()
        if (wanted.isEmpty()) return null
        val state = _state.value
        if (listId == null || listId == state.currentListId) {
            state.channels.firstOrNull { it.id == wanted }?.let { channel ->
                return ResolvedChannel(state.currentListId, channel)
            }
        }
        val preferred = listId?.let { id -> state.savedLists.firstOrNull { it.id == id } }
        if (preferred != null && preferred.id != state.currentListId) {
            val loaded = loadListForSwitchSafe(preferred)
            val found = loaded?.channels?.firstOrNull { it.id == wanted }
            if (found != null) {
                if (reject(found)) return ResolvedChannel(preferred.id, found)
                val switched = switchToProviderForChannel(preferred.id)
                if (switched.isSuccess) return ResolvedChannel(preferred.id, found)
            }
        }
        if (listId != null && listId != state.currentListId) {
            state.channels.firstOrNull { it.id == wanted }?.let { channel ->
                return ResolvedChannel(state.currentListId, channel)
            }
        }
        val ordered = state.savedLists.sortedBy { if (it.id in state.activeListIds) 0 else 1 }
        for (list in ordered) {
            if (list.id == state.currentListId) continue
            val channels = listStoredCache[list.id]?.takeIf { it.channels.isNotEmpty() }?.channels
                ?: loadListForSwitchSafe(list)?.channels
            val found = channels?.firstOrNull { it.id == wanted } ?: continue
            if (reject(found)) return ResolvedChannel(list.id, found)
            val switched = switchToProviderForChannel(list.id)
            if (switched.isSuccess) return ResolvedChannel(list.id, found)
        }
        return null
    }

    private suspend fun loadListForSwitchSafe(list: SavedList): StoredChannels? =
        try {
            loadListForSwitch(list)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }

    private suspend fun switchToProviderForChannel(listId: String): Result<Unit> =
        if (listId in activeListIdsState) {
            selectProvider(listId)
        } else {
            activateSavedList(listId)
        }

    private fun persistCurrentChannelsAsync(source: SourceConfig, stored: StoredChannels) {
        scope.launch {
            runCatching { storage.saveChannels(source, stored.channels, stored.groups) }
                .onFailure { JarvisLog.e("REPO saveChannels async failed", it) }
        }
    }

    suspend fun activateSavedList(id: String): Result<Unit> = sourceMutex.withLock {
        val state = _state.value
        val list = state.savedLists.firstOrNull { it.id == id }
            ?: return@withLock Result.failure(IllegalStateException(AppMessages.t("The saved list does not exist.", "Lista salvată nu există.")))
        if (id == currentListIdState) {
            JarvisLog.i("REPO activateSavedList already current id=$id")
            return@withLock Result.success(Unit)
        }
        JarvisLog.i("REPO activateSavedList id=$id")
        val cached = listStoredCache[id]?.takeIf { it.channels.isNotEmpty() }
        if (cached == null) _state.update { it.copy(loading = true, error = it.error) }
        val rawStored = try {
            cached ?: loadListForSwitch(list)
        } catch (error: CancellationException) {
            _state.update { it.copy(loading = false) }
            throw error
        } catch (error: Exception) {
            val message = error.message ?: AppMessages.t("Failed to load the source.", "Încărcarea sursei a eșuat.")
            _state.update { it.copy(loading = false, error = message) }
            JarvisLog.e("REPO activateSavedList failed", error)
            return@withLock Result.failure(error)
        }
        if (rawStored == null) {
            val message = AppMessages.t("The saved list file could not be read.", "Fișierul listei salvate nu a putut fi citit.")
            _state.update { it.copy(loading = false, error = message) }
            return@withLock Result.failure(IllegalStateException(message))
        }
        if (rawStored.channels.isEmpty()) {
            val message = AppMessages.t("The saved list contains no channels.", "Lista salvată nu conține canale.")
            _state.update { it.copy(loading = false, error = message) }
            return@withLock Result.failure(IllegalStateException(message))
        }
        val stored = rawStored
        try {
            val previousId = currentListIdState
            if (previousId != null && previousId != id && state.channels.isNotEmpty()) {
                listStoredCache.putIfAbsent(
                    previousId,
                    StoredChannels(state.channels, state.providerGroups),
                )
            }
            storage.saveSource(list.source)
            activeListIdsState = activeListIdsState + id
            currentListIdState = id
            storage.saveActiveState(activeListIdsState, currentListIdState)
            val fav = favoritesByListState.getOrElse(id) { emptySet() }
            val favChannels = favoriteSnapshotsFor(id)
            val hg = hiddenGroupsByListState.getOrElse(id) { ProviderGroups() }
            val hc = hiddenChannelsByListState.getOrElse(id) { emptySet() }
            val hist = historyAllState.filter { it.listId == id }
            val pos = playbackAllState.filter { it.listId == id }
            _state.update {
                it.copy(
                    source = list.source,
                    channels = stored.channels,
                    providerGroups = stored.groups,
                    activeListIds = activeListIdsState,
                    currentListId = currentListIdState,
                    favorites = fav,
                    favoriteChannels = favChannels,
                    hiddenGroups = hg,
                    hiddenChannelIds = hc,
                    history = hist,
                    playbackPositions = pos,
                    loading = false,
                    error = null,
                )
            }
            persistCurrentChannelsAsync(list.source, stored)
            JarvisLog.i("REPO activateSavedList ok id=$id channels=${stored.channels.size}")
            Result.success(Unit)
        } catch (error: CancellationException) {
            _state.update { it.copy(loading = false) }
            throw error
        } catch (error: Exception) {
            val message = error.message ?: AppMessages.t("Failed to load the source.", "Încărcarea sursei a eșuat.")
            _state.update { it.copy(loading = false, error = message) }
            JarvisLog.e("REPO activateSavedList failed", error)
            Result.failure(error)
        }
    }

    suspend fun deactivateSavedList(id: String): Result<Unit> = sourceMutex.withLock {
        val state = _state.value
        val list = state.savedLists.firstOrNull { it.id == id }
            ?: return@withLock Result.failure(IllegalStateException(AppMessages.t("The saved list does not exist.", "Lista salvată nu există.")))
        if (id !in activeListIdsState) {
            JarvisLog.i("REPO deactivateSavedList inactive id=$id")
            return@withLock Result.success(Unit)
        }
        if (activeListIdsState.size <= 1) {
            return@withLock Result.failure(IllegalStateException(AppMessages.t("At least one active provider must remain.", "Trebuie să rămână cel puțin un provider activ.")))
        }
        if (id != currentListIdState) {
            activeListIdsState = activeListIdsState - id
            storage.saveActiveState(activeListIdsState, currentListIdState)
            _state.update { it.copy(activeListIds = activeListIdsState) }
            JarvisLog.i("REPO deactivateSavedList ok id=$id")
            return@withLock Result.success(Unit)
        }
        // current deactivation: switch to next active in savedLists order.
        val candidates = state.savedLists.filter { it.id in (activeListIdsState - id) }
        val next = candidates.firstOrNull()
        if (next == null) {
            activeListIdsState = activeListIdsState - id
            currentListIdState = null
            storage.saveActiveState(activeListIdsState, currentListIdState)
            storage.clearSourceAndChannels()
            _state.update {
                it.copy(
                    source = null,
                    channels = emptyList(),
                    providerGroups = ProviderGroups(),
                    activeListIds = activeListIdsState,
                    currentListId = null,
                    favorites = emptySet(),
                    favoriteChannels = emptyList(),
                    hiddenGroups = ProviderGroups(),
                    hiddenChannelIds = emptySet(),
                    history = emptyList(),
                    playbackPositions = emptyList(),
                    loading = false,
                    error = null,
                )
            }
            JarvisLog.i("REPO deactivateSavedList ok id=$id switchedTo=null")
            return@withLock Result.success(Unit)
        }
        val cached = listStoredCache[next.id]?.takeIf { it.channels.isNotEmpty() }
        if (cached == null) _state.update { it.copy(loading = true, error = it.error) }
        val rawStored = try {
            cached ?: loadListForSwitch(next)
        } catch (error: CancellationException) {
            _state.update { it.copy(loading = false) }
            throw error
        } catch (error: Exception) {
            val message = error.message ?: AppMessages.t("Failed to load the source.", "Încărcarea sursei a eșuat.")
            _state.update { it.copy(loading = false, error = message) }
            JarvisLog.e("REPO deactivateSavedList failed", error)
            return@withLock Result.failure(error)
        }
        if (rawStored == null) {
            val message = AppMessages.t("The saved list file could not be read.", "Fișierul listei salvate nu a putut fi citit.")
            _state.update { it.copy(loading = false, error = message) }
            return@withLock Result.failure(IllegalStateException(message))
        }
        if (rawStored.channels.isEmpty()) {
            val message = AppMessages.t("The saved list contains no channels.", "Lista salvată nu conține canale.")
            _state.update { it.copy(loading = false, error = message) }
            return@withLock Result.failure(IllegalStateException(message))
        }
        val stored = rawStored
        if (state.currentListId == id && state.channels.isNotEmpty()) {
            listStoredCache[id] = StoredChannels(state.channels, state.providerGroups)
        }
        activeListIdsState = activeListIdsState - id
        currentListIdState = next.id
        storage.saveSource(next.source)
        storage.saveActiveState(activeListIdsState, currentListIdState)
        val fav = favoritesByListState.getOrElse(next.id) { emptySet() }
        val favChannels = favoriteSnapshotsFor(next.id)
        val hg = hiddenGroupsByListState.getOrElse(next.id) { ProviderGroups() }
        val hc = hiddenChannelsByListState.getOrElse(next.id) { emptySet() }
        val hist = historyAllState.filter { it.listId == next.id }
        val pos = playbackAllState.filter { it.listId == next.id }
        _state.update {
            it.copy(
                source = next.source,
                channels = stored.channels,
                providerGroups = stored.groups,
                activeListIds = activeListIdsState,
                currentListId = currentListIdState,
                favorites = fav,
                favoriteChannels = favChannels,
                hiddenGroups = hg,
                hiddenChannelIds = hc,
                history = hist,
                playbackPositions = pos,
                loading = false,
                error = null,
            )
        }
        JarvisLog.i("REPO deactivateSavedList ok id=$id switchedTo=${next.id}")
        persistCurrentChannelsAsync(next.source, stored)
        Result.success(Unit)
    }

    suspend fun selectProvider(id: String): Result<Unit> = sourceMutex.withLock {
        if (id !in activeListIdsState) {
            return@withLock Result.failure(IllegalStateException(AppMessages.t("The selected provider is not active.", "Providerul selectat nu este activ.")))
        }
        if (id == currentListIdState) {
            JarvisLog.i("REPO selectProvider already current id=$id")
            return@withLock Result.success(Unit)
        }
        val state = _state.value
        val list = state.savedLists.firstOrNull { it.id == id }
            ?: return@withLock Result.failure(IllegalStateException(AppMessages.t("The saved list does not exist.", "Lista salvată nu există.")))
        val cached = listStoredCache[id]?.takeIf { it.channels.isNotEmpty() }
        JarvisLog.i("REPO selectProvider id=$id cached=${cached != null}")
        if (cached == null) _state.update { it.copy(loading = true, error = it.error) }
        val rawStored = try {
            cached ?: loadListForSwitch(list)
        } catch (error: CancellationException) {
            _state.update { it.copy(loading = false) }
            throw error
        } catch (error: Exception) {
            val message = error.message ?: AppMessages.t("Failed to load the source.", "Încărcarea sursei a eșuat.")
            _state.update { it.copy(loading = false, error = message) }
            JarvisLog.e("REPO selectProvider failed", error)
            return@withLock Result.failure(error)
        }
        if (rawStored == null) {
            val message = AppMessages.t("The saved list file could not be read.", "Fișierul listei salvate nu a putut fi citit.")
            _state.update { it.copy(loading = false, error = message) }
            return@withLock Result.failure(IllegalStateException(message))
        }
        if (rawStored.channels.isEmpty()) {
            val message = AppMessages.t("The saved list contains no channels.", "Lista salvată nu conține canale.")
            _state.update { it.copy(loading = false, error = message) }
            return@withLock Result.failure(IllegalStateException(message))
        }
        val stored = rawStored
        try {
            val previousId = currentListIdState
            if (previousId != null && state.channels.isNotEmpty()) {
                listStoredCache.putIfAbsent(
                    previousId,
                    StoredChannels(state.channels, state.providerGroups),
                )
            }
            storage.saveSource(list.source)
            currentListIdState = id
            storage.saveActiveState(activeListIdsState, currentListIdState)
            val fav = favoritesByListState.getOrElse(id) { emptySet() }
            val favChannels = favoriteSnapshotsFor(id)
            val hg = hiddenGroupsByListState.getOrElse(id) { ProviderGroups() }
            val hc = hiddenChannelsByListState.getOrElse(id) { emptySet() }
            val hist = historyAllState.filter { it.listId == id }
            val pos = playbackAllState.filter { it.listId == id }
            _state.update {
                it.copy(
                    source = list.source,
                    channels = stored.channels,
                    providerGroups = stored.groups,
                    currentListId = currentListIdState,
                    favorites = fav,
                    favoriteChannels = favChannels,
                    hiddenGroups = hg,
                    hiddenChannelIds = hc,
                    history = hist,
                    playbackPositions = pos,
                    loading = false,
                    error = null,
                )
            }
            persistCurrentChannelsAsync(list.source, stored)
            JarvisLog.i("REPO selectProvider ok id=$id channels=${stored.channels.size} cached=${cached != null}")
            Result.success(Unit)
        } catch (error: CancellationException) {
            _state.update { it.copy(loading = false) }
            throw error
        } catch (error: Exception) {
            val message = error.message ?: AppMessages.t("Failed to load the source.", "Încărcarea sursei a eșuat.")
            _state.update { it.copy(loading = false, error = message) }
            JarvisLog.e("REPO selectProvider failed", error)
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
            listStoredCache.remove(id)
            // Clean per-provider state.
            favoritesByListState = favoritesByListState - id
            favoriteChannelsByListState = favoriteChannelsByListState - id
            hiddenGroupsByListState = hiddenGroupsByListState - id
            hiddenChannelsByListState = hiddenChannelsByListState - id
            val updatedCategories = pruneCategoriesForList(customCategoriesState, id)
            if (updatedCategories != customCategoriesState) {
                customCategoriesState = updatedCategories
                storage.saveCustomCategories(updatedCategories)
                _state.update { it.copy(customCategories = updatedCategories) }
            }
            historyAllState = historyAllState.filterNot { it.listId == id }
            playbackAllState = playbackAllState.filterNot { it.listId == id }
            storage.saveFavoritesByList(favoritesByListState)
            storage.saveFavoriteChannelsByList(favoriteChannelsByListState)
            storage.saveHiddenGroupsByList(hiddenGroupsByListState)
            storage.saveHiddenChannelsByList(hiddenChannelsByListState)
            storage.saveHistory(historyAllState)
            storage.savePlaybackPositions(playbackAllState)

            val wasActive = id in activeListIdsState
            activeListIdsState = activeListIdsState - id
            val wasCurrent = currentListIdState == id
            if (wasCurrent) {
                val next = updated.firstOrNull { it.id in activeListIdsState }
                if (next != null) {
                    val stored = loadListForSwitch(next)
                    if (stored != null && stored.channels.isNotEmpty()) {
                        storage.saveSource(next.source)
                        currentListIdState = next.id
                        val fav = favoritesByListState.getOrElse(next.id) { emptySet() }
                        val favChannels = favoriteSnapshotsFor(next.id)
                        val hg = hiddenGroupsByListState.getOrElse(next.id) { ProviderGroups() }
                        val hc = hiddenChannelsByListState.getOrElse(next.id) { emptySet() }
                        val hist = historyAllState.filter { it.listId == next.id }
                        val pos = playbackAllState.filter { it.listId == next.id }
                        _state.update {
                            it.copy(
                                source = next.source,
                                channels = stored.channels,
                                providerGroups = stored.groups,
                                savedLists = updated,
                                activeListIds = activeListIdsState,
                                currentListId = currentListIdState,
                                favorites = fav,
                                favoriteChannels = favChannels,
                                hiddenGroups = hg,
                                hiddenChannelIds = hc,
                                history = hist,
                                playbackPositions = pos,
                                loading = false,
                                error = null,
                            )
                        }
                        persistCurrentChannelsAsync(next.source, stored)
                    } else {
                        currentListIdState = null
                        storage.clearSourceAndChannels()
                        _state.update {
                            it.copy(
                                source = null,
                                channels = emptyList(),
                                providerGroups = ProviderGroups(),
                                savedLists = updated,
                                activeListIds = activeListIdsState,
                                currentListId = null,
                                favorites = emptySet(),
                                favoriteChannels = emptyList(),
                                hiddenGroups = ProviderGroups(),
                                hiddenChannelIds = emptySet(),
                                history = emptyList(),
                                playbackPositions = emptyList(),
                                loading = false,
                                error = null,
                            )
                        }
                    }
                } else {
                    currentListIdState = null
                    storage.clearSourceAndChannels()
                    _state.update {
                        it.copy(
                            source = null,
                            channels = emptyList(),
                            providerGroups = ProviderGroups(),
                            savedLists = updated,
                            activeListIds = activeListIdsState,
                            currentListId = null,
                            favorites = emptySet(),
                            favoriteChannels = emptyList(),
                            hiddenGroups = ProviderGroups(),
                            hiddenChannelIds = emptySet(),
                            history = emptyList(),
                            playbackPositions = emptyList(),
                            loading = false,
                            error = null,
                        )
                    }
                }
            } else if (wasActive) {
                storage.saveActiveState(activeListIdsState, currentListIdState)
                _state.update { it.copy(savedLists = updated, activeListIds = activeListIdsState) }
            } else {
                _state.update { it.copy(savedLists = updated) }
            }
            if (wasCurrent || wasActive) {
                storage.saveActiveState(activeListIdsState, currentListIdState)
            }
            JarvisLog.i("REPO deleteSavedList ok id=$id active=$wasActive")
            Result.success(Unit)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            JarvisLog.e("REPO deleteSavedList failed", error)
            Result.failure(error)
        }
    }

    suspend fun renameSavedList(id: String, newName: String): Result<Unit> =
        updateSavedList(id, SavedListEdit(name = newName))

    suspend fun updateSavedList(
        id: String,
        newName: String,
        newMac: String? = null,
    ): Result<Unit> = updateSavedList(id, SavedListEdit(name = newName, mac = newMac))

    suspend fun updateSavedList(
        id: String,
        edit: SavedListEdit,
    ): Result<Unit> = sourceMutex.withLock {
        val state = _state.value
        val list = state.savedLists.firstOrNull { it.id == id }
            ?: return@withLock Result.failure(
                IllegalStateException(
                    AppMessages.t("The saved list does not exist.", "Lista salvată nu există."),
                ),
            )
        val trimmed = edit.name.trim()
        if (trimmed.isEmpty()) {
            return@withLock Result.failure(
                IllegalStateException(
                    AppMessages.t("The list name cannot be empty.", "Numele listei nu poate fi gol."),
                ),
            )
        }
        if (trimmed.length > 60) {
            return@withLock Result.failure(
                IllegalStateException(
                    AppMessages.t(
                        "The list name is too long (maximum 60 characters).",
                        "Numele listei este prea lung (maximum 60 de caractere).",
                    ),
                ),
            )
        }
        val duplicate = state.savedLists.any {
            it.id != id && it.name.trim().equals(trimmed, ignoreCase = true)
        }
        if (duplicate) {
            return@withLock Result.failure(
                IllegalStateException(
                    AppMessages.t("A list with this name already exists.", "Există deja o listă cu acest nume."),
                ),
            )
        }
        val sourceResult = applySavedListEdit(list.source, edit)
        if (sourceResult.isFailure) {
            return@withLock Result.failure(sourceResult.exceptionOrNull()!!)
        }
        val updatedSource = sourceResult.getOrThrow()
        val sourceChanged = updatedSource != list.source
        val updatedExpiresAt = if (sourceChanged && updatedSource is SourceConfig.Stalker) {
            null
        } else {
            list.expiresAt
        }
        if (list.name.trim() == trimmed && !sourceChanged) {
            return@withLock Result.success(Unit)
        }
        val updatedList = list.copy(
            name = trimmed,
            source = updatedSource,
            expiresAt = updatedExpiresAt,
        )
        val updatedLists = state.savedLists.map { if (it.id == id) updatedList else it }
        val isCurrent = state.currentListId == id
        try {
            storage.saveSavedLists(updatedLists)
            if (isCurrent && sourceChanged) {
                storage.saveSource(updatedSource)
            }
            _state.update { current ->
                if (isCurrent && sourceChanged) {
                    current.copy(savedLists = updatedLists, source = updatedSource)
                } else {
                    current.copy(savedLists = updatedLists)
                }
            }
            JarvisLog.i(
                "REPO updateSavedList id=$id name=${JarvisLog.scrub(trimmed)} sourceChanged=$sourceChanged",
            )
            Result.success(Unit)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            JarvisLog.e("REPO updateSavedList failed", error)
            Result.failure(error)
        }
    }

    private fun applySavedListEdit(source: SourceConfig, edit: SavedListEdit): Result<SourceConfig> =
        try {
            val updated = when (source) {
                is SourceConfig.Stalker -> {
                    val portal = if (edit.portal != null) {
                        StalkerUtils.normalizePortal(edit.portal).root
                    } else {
                        source.portal
                    }
                    val mac = if (edit.mac != null) StalkerUtils.normalizeMac(edit.mac) else source.mac
                    source.copy(portal = portal, mac = mac)
                }
                is SourceConfig.M3uUrl -> {
                    val url = edit.url?.trim() ?: source.url
                    if (url.isEmpty() || !UrlSafety.isHttpUrl(url)) {
                        throw IllegalArgumentException(
                            AppMessages.t(
                                "Enter a valid playlist URL (http:// or https://).",
                                "Introdu un URL valid de playlist (http:// sau https://).",
                            ),
                        )
                    }
                    val mac = if (edit.mac != null) {
                        edit.mac.trim().takeIf { it.isNotEmpty() }?.let { MacUtils.normalize(it) }
                    } else {
                        source.mac
                    }
                    val epgUrl = if (edit.epgUrl != null) normalizeManualEpgUrl(edit.epgUrl) else source.epgUrl
                    source.copy(url = url, mac = mac, epgUrl = epgUrl)
                }
                is SourceConfig.Xtream -> {
                    val host = edit.host?.trim() ?: source.host
                    if (host.isEmpty() || !UrlSafety.isHttpUrl(host)) {
                        throw IllegalArgumentException(
                            AppMessages.t(
                                "Enter a valid Xtream server (http:// or https://).",
                                "Introdu un server Xtream valid (http:// sau https://).",
                            ),
                        )
                    }
                    val username = edit.username?.trim() ?: source.username
                    if (username.isEmpty()) {
                        throw IllegalArgumentException(
                            AppMessages.t(
                                "The Xtream username cannot be empty.",
                                "Utilizatorul Xtream nu poate fi gol.",
                            ),
                        )
                    }
                    val password = edit.password ?: source.password
                    if (password.isBlank()) {
                        throw IllegalArgumentException(
                            AppMessages.t(
                                "The Xtream password cannot be empty.",
                                "Parola Xtream nu poate fi goală.",
                            ),
                        )
                    }
                    source.copy(host = host, username = username, password = password)
                }
                is SourceConfig.M3uFile -> source
            }
            Result.success(updated)
        } catch (error: Exception) {
            Result.failure(error)
        }

    /**
     * Builds (or refreshes) the encrypted per-list channel cache without activating the
     * list or switching the current provider. Used by the playlist manager Cache action
     * so non-active or secondary providers are available for multi-screen/categories.
     */
    suspend fun cacheSavedList(id: String): Result<Int> {
        val list = _state.value.savedLists.firstOrNull { it.id == id }
            ?: return Result.failure(
                IllegalStateException(
                    AppMessages.t("The saved list does not exist.", "Lista salvată nu există."),
                ),
            )
        JarvisLog.i("REPO cacheSavedList start id=$id type=${list.source.javaClass.simpleName}")
        _state.update { it.copy(loading = true, error = null) }
        val loaded = try {
            val state = _state.value
            if (state.currentListId == id && state.channels.isNotEmpty()) {
                LoadedSource(
                    state.source ?: list.source,
                    state.channels,
                    state.providerGroups,
                )
            } else {
                loadSource(list.source)
            }
        } catch (cancelled: CancellationException) {
            _state.update { it.copy(loading = false) }
            throw cancelled
        } catch (error: Exception) {
            JarvisLog.e("REPO cacheSavedList failed id=$id", error)
            _state.update { it.copy(loading = false) }
            return Result.failure(error)
        }
        if (loaded.channels.isEmpty()) {
            _state.update { it.copy(loading = false) }
            return Result.failure(
                IllegalStateException(
                    AppMessages.t(
                        "The provider returned no channels.",
                        "Furnizorul nu a returnat niciun canal.",
                    ),
                ),
            )
        }
        return try {
            val state = _state.value
            val existing = state.savedLists.firstOrNull { it.id == id }
            if (existing == null) {
                _state.update { it.copy(loading = false) }
                return Result.failure(
                    IllegalStateException(
                        AppMessages.t("The saved list does not exist.", "Lista salvată nu există."),
                    ),
                )
            }
            val updatedList = existing.copy(
                source = loaded.source,
                channelCount = loaded.channels.size,
                updatedAt = System.currentTimeMillis(),
                expiresAt = loaded.expiresAt ?: existing.expiresAt,
            )
            val stored = StoredChannels(loaded.channels, loaded.groups)
            listStoredCache[id] = stored
            val updatedLists = state.savedLists.map { if (it.id == id) updatedList else it }
            storage.saveSavedLists(updatedLists)
            storage.saveListChannels(updatedList, loaded.channels, loaded.groups)
            if (state.currentListId == id) {
                storage.saveSource(loaded.source)
                storage.saveChannels(loaded.source, loaded.channels, loaded.groups)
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
            } else {
                _state.update {
                    it.copy(
                        savedLists = updatedLists,
                        loading = false,
                        error = null,
                    )
                }
            }
            JarvisLog.i("REPO cacheSavedList ok id=$id channels=${loaded.channels.size}")
            Result.success(loaded.channels.size)
        } catch (cancelled: CancellationException) {
            _state.update { it.copy(loading = false) }
            throw cancelled
        } catch (error: Exception) {
            JarvisLog.e("REPO cacheSavedList write failed id=$id", error)
            _state.update { it.copy(loading = false) }
            Result.failure(error)
        }
    }

    suspend fun refreshSavedList(id: String): Result<Unit> {
        val list = _state.value.savedLists.firstOrNull { it.id == id }
            ?: return Result.failure(
                IllegalStateException(
                    AppMessages.t("The saved list does not exist.", "Lista salvată nu există."),
                ),
            )
        if (list.source is SourceConfig.M3uFile) {
            return Result.failure(
                IllegalStateException(
                    AppMessages.t(
                        "Local file playlists cannot be refreshed automatically.",
                        "Listele din fișier local nu pot fi actualizate automat.",
                    ),
                ),
            )
        }
        JarvisLog.i("REPO refreshSavedList start id=$id type=${list.source.javaClass.simpleName}")
        _state.update { it.copy(loading = true, error = null) }
        val loaded = try {
            loadSource(list.source)
        } catch (cancelled: CancellationException) {
            _state.update { it.copy(loading = false) }
            throw cancelled
        } catch (error: Exception) {
            JarvisLog.e("REPO refreshSavedList failed", error)
            _state.update { it.copy(loading = false, error = error.message) }
            return Result.failure(error)
        }
        var appliedList: SavedList? = null
        var appliedCurrent = false
        val applied = try {
            sourceMutex.withLock {
                val state = _state.value
                val existing = state.savedLists.firstOrNull { it.id == id }
                if (existing == null) {
                    _state.update { it.copy(loading = false) }
                    return@withLock Result.failure(
                        IllegalStateException(
                            AppMessages.t("The saved list does not exist.", "Lista salvată nu există."),
                        ),
                    )
                }
                if (existing.source.sourceId != list.source.sourceId) {
                    _state.update { it.copy(loading = false) }
                    return@withLock Result.failure(
                        IllegalStateException(
                            AppMessages.t(
                                "The saved list changed while refreshing.",
                                "Lista salvată s-a schimbat în timpul actualizării.",
                            ),
                        ),
                    )
                }
                val now = System.currentTimeMillis()
                val updatedList = existing.copy(
                    source = loaded.source,
                    channelCount = loaded.channels.size,
                    updatedAt = now,
                    expiresAt = loaded.expiresAt ?: existing.expiresAt,
                )
                val stored = StoredChannels(loaded.channels, loaded.groups)
                if (loaded.channels.isNotEmpty()) {
                    listStoredCache[id] = stored
                } else {
                    listStoredCache.remove(id)
                }
                val updatedLists = state.savedLists.map { if (it.id == id) updatedList else it }
                storage.saveSavedLists(updatedLists)
                val stillCurrent = state.currentListId == id
                if (stillCurrent) {
                    storage.saveSource(loaded.source)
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
                } else {
                    _state.update {
                        it.copy(
                            savedLists = updatedLists,
                            loading = false,
                            error = null,
                        )
                    }
                }
                appliedList = updatedList
                appliedCurrent = stillCurrent
                Result.success(Unit)
            }
        } catch (cancelled: CancellationException) {
            _state.update { it.copy(loading = false) }
            throw cancelled
        } catch (error: Exception) {
            JarvisLog.e("REPO refreshSavedList failed", error)
            _state.update { it.copy(loading = false, error = error.message) }
            return Result.failure(error)
        }
        if (applied.isFailure) return applied
        val updatedList = appliedList ?: return Result.success(Unit)
        return try {
            // Heavy file write runs outside sourceMutex so provider switching never waits.
            storage.saveListChannels(updatedList, loaded.channels, loaded.groups)
            if (_state.value.savedLists.none { it.id == id }) {
                storage.deleteListChannels(id)
                listStoredCache.remove(id)
            } else if (appliedCurrent && _state.value.currentListId == id) {
                storage.saveChannels(loaded.source, loaded.channels, loaded.groups)
            }
            JarvisLog.i("REPO refreshSavedList ok id=$id channels=${loaded.channels.size}")
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            _state.update { it.copy(loading = false) }
            throw cancelled
        } catch (error: Exception) {
            JarvisLog.e("REPO refreshSavedList failed", error)
            _state.update { it.copy(loading = false, error = error.message) }
            Result.failure(error)
        }
    }

    fun toggleFavorite(id: String) {
        toggleFavoriteInternal(id, null)
    }

    fun toggleFavoriteChannel(channel: Channel) {
        toggleFavoriteInternal(channel.id, channel)
    }

    private fun toggleFavoriteInternal(id: String, channel: Channel?) {
        val current = currentListIdState
        if (current == null) {
            val state = _state.value
            val added = id !in state.favorites
            val favorites = if (added) state.favorites + id else state.favorites - id
            val snapshot = channel ?: state.channels.firstOrNull { it.id == id }
            val snapshots = if (added) {
                val base = state.favoriteChannels.filterNot { it.id == id }
                if (snapshot != null) base + snapshot else base
            } else {
                state.favoriteChannels.filterNot { it.id == id }
            }
            _state.update { it.copy(favorites = favorites, favoriteChannels = snapshots) }
            legacyFavoritesState = favorites
            favoriteChannelsByListState = if (snapshots.isEmpty()) {
                favoriteChannelsByListState - LEGACY_FAVORITE_CHANNELS_KEY
            } else {
                favoriteChannelsByListState + (LEGACY_FAVORITE_CHANNELS_KEY to snapshots)
            }
            JarvisLog.i("REPO favorite id=$id added=$added")
            scope.launch {
                favoritesMutex.withLock {
                    val latest = _state.value.favorites
                    runCatching {
                        storage.saveFavorites(latest)
                        storage.saveFavoriteChannelsByList(favoriteChannelsByListState)
                    }.onFailure { JarvisLog.e("REPO saveFavorites failed", it) }
                }
            }
            return
        }
        val map = favoritesByListState.toMutableMap()
        val set = (map[current] ?: emptySet()).toMutableSet()
        val added = id !in set
        if (added) set.add(id) else set.remove(id)
        map[current] = set
        favoritesByListState = map
        val existingSnapshots = favoriteChannelsByListState[current].orEmpty()
        val snapshot = channel
            ?: _state.value.channels.firstOrNull { it.id == id }
            ?: existingSnapshots.firstOrNull { it.id == id }
        val updatedSnapshots = if (added) {
            val base = existingSnapshots.filterNot { it.id == id }
            if (snapshot != null) base + snapshot else base
        } else {
            existingSnapshots.filterNot { it.id == id }
        }
        val snapshotMap = favoriteChannelsByListState.toMutableMap()
        if (updatedSnapshots.isEmpty()) snapshotMap.remove(current) else snapshotMap[current] = updatedSnapshots
        favoriteChannelsByListState = snapshotMap
        _state.update { it.copy(favorites = set, favoriteChannels = updatedSnapshots) }
        JarvisLog.i("REPO favorite id=$id added=$added")
        scope.launch {
            favoritesMutex.withLock {
                runCatching {
                    storage.saveFavoritesByList(favoritesByListState)
                    storage.saveFavoriteChannelsByList(favoriteChannelsByListState)
                }.onFailure { JarvisLog.e("REPO saveFavoritesByList failed", it) }
            }
        }
    }

    private fun favoriteSnapshotsFor(listId: String?): List<Channel> {
        val key = listId ?: LEGACY_FAVORITE_CHANNELS_KEY
        val ids = if (listId != null) {
            favoritesByListState[listId].orEmpty()
        } else {
            legacyFavoritesState
        }
        return favoriteChannelsByListState[key].orEmpty().filter { it.id in ids }
    }

    fun isFavorite(id: String): Boolean = id in _state.value.favorites

    fun toggleHiddenChannel(id: String) {
        val current = currentListIdState
        if (current == null) {
            val updated = if (id in _state.value.hiddenChannelIds) {
                _state.value.hiddenChannelIds - id
            } else {
                _state.value.hiddenChannelIds + id
            }
            _state.update { it.copy(hiddenChannelIds = updated) }
            return
        }
        val map = hiddenChannelsByListState.toMutableMap()
        val set = (map[current] ?: emptySet()).toMutableSet()
        if (id in set) set.remove(id) else set.add(id)
        map[current] = set
        hiddenChannelsByListState = map
        _state.update { it.copy(hiddenChannelIds = set) }
        scope.launch {
            hiddenChannelsMutex.withLock {
                runCatching { storage.saveHiddenChannelsByList(hiddenChannelsByListState) }
                    .onFailure { JarvisLog.e("REPO saveHiddenChannelsByList failed", it) }
            }
        }
    }

    fun isChannelHidden(id: String): Boolean = id in _state.value.hiddenChannelIds

    fun clearHiddenChannels() {
        val current = currentListIdState
        if (current == null) {
            if (_state.value.hiddenChannelIds.isEmpty()) return
            _state.update { it.copy(hiddenChannelIds = emptySet()) }
            return
        }
        val existing = hiddenChannelsByListState[current].orEmpty()
        if (existing.isEmpty()) return
        val map = hiddenChannelsByListState.toMutableMap()
        map[current] = emptySet()
        hiddenChannelsByListState = map
        _state.update { it.copy(hiddenChannelIds = emptySet()) }
        JarvisLog.i("REPO hidden channels cleared list=$current count=${existing.size}")
        scope.launch {
            hiddenChannelsMutex.withLock {
                runCatching { storage.saveHiddenChannelsByList(hiddenChannelsByListState) }
                    .onFailure { JarvisLog.e("REPO saveHiddenChannelsByList failed", it) }
            }
        }
    }

    fun recordWatch(channel: Channel, listId: String? = currentListIdState) {
        val ownerListId = listId ?: currentListIdState
        val now = System.currentTimeMillis()
        historyAllState = WatchHistory.record(historyAllState, channel, now, listId = ownerListId)
        val visible = if (currentListIdState != null) {
            historyAllState.filter { it.listId == currentListIdState }
        } else {
            historyAllState.filter { it.listId == null }
        }
        val total = visible.size
        _state.update { it.copy(history = visible) }
        JarvisLog.i("REPO history add id=${channel.id} list=${ownerListId ?: "none"} kind=${channel.kind} total=$total")
        scope.launch {
            historyMutex.withLock {
                runCatching { storage.saveHistory(historyAllState) }
                    .onFailure { JarvisLog.e("REPO saveHistory failed", it) }
            }
        }
    }

    fun clearHistory() {
        val listId = currentListIdState
        historyAllState = historyAllState.filterNot { it.listId == listId }
        _state.update { it.copy(history = emptyList()) }
        JarvisLog.i("REPO history clear")
        scope.launch {
            historyMutex.withLock {
                runCatching { storage.saveHistory(historyAllState) }
                    .onFailure { JarvisLog.e("REPO saveHistory failed", it) }
            }
        }
    }

    fun removeFromHistory(channelId: String) {
        val listId = currentListIdState
        historyAllState = WatchHistory.remove(historyAllState, channelId, listId)
        val visible = if (listId != null) {
            historyAllState.filter { it.listId == listId }
        } else {
            historyAllState.filter { it.listId == null }
        }
        _state.update { it.copy(history = visible) }
        JarvisLog.i("REPO history remove id=$channelId total=${visible.size}")
        scope.launch {
            historyMutex.withLock {
                runCatching { storage.saveHistory(historyAllState) }
                    .onFailure { JarvisLog.e("REPO saveHistory failed", it) }
            }
        }
    }

    fun playbackPosition(channelId: String): Long =
        PlaybackPositions.positionFor(_state.value.playbackPositions, channelId, currentListIdState)

    fun recordPlaybackPosition(channelId: String, positionMs: Long, durationMs: Long = 0L) {
        val listId = currentListIdState
        val now = System.currentTimeMillis()
        playbackAllState = PlaybackPositions.record(
            playbackAllState,
            channelId,
            positionMs,
            now,
            listId = listId,
            durationMs = durationMs,
        )
        val visible = if (listId != null) {
            playbackAllState.filter { it.listId == listId }
        } else {
            playbackAllState.filter { it.listId == null }
        }
        val total = visible.size
        _state.update { it.copy(playbackPositions = visible) }
        JarvisLog.i("REPO playback position id=$channelId positionMs=$positionMs total=$total")
        scope.launch {
            playbackPositionsMutex.withLock {
                runCatching { storage.savePlaybackPositions(playbackAllState) }
                    .onFailure { JarvisLog.e("REPO savePlaybackPositions failed", it) }
            }
        }
    }

    fun clearPlaybackPosition(channelId: String) {
        val listId = currentListIdState
        playbackAllState = PlaybackPositions.clear(playbackAllState, channelId, listId = listId)
        val visible = if (listId != null) {
            playbackAllState.filter { it.listId == listId }
        } else {
            playbackAllState.filter { it.listId == null }
        }
        _state.update { it.copy(playbackPositions = visible) }
        JarvisLog.i("REPO playback clear id=$channelId")
        scope.launch {
            playbackPositionsMutex.withLock {
                runCatching { storage.savePlaybackPositions(playbackAllState) }
                    .onFailure { JarvisLog.e("REPO savePlaybackPositions failed", it) }
            }
        }
    }

    fun toggleGroupHidden(kind: ChannelKind, group: String) {
        val name = group.trim()
        if (name.isEmpty()) return
        var hidden = false
        val current = currentListIdState
        _state.update { state ->
            val existing = state.hiddenGroups.forKind(kind)
            hidden = name !in existing
            val updated = if (hidden) (existing + name).distinct() else existing - name
            state.copy(hiddenGroups = state.hiddenGroups.withKind(kind, updated))
        }
        if (current == null) {
            legacyHiddenGroupsState = _state.value.hiddenGroups
        } else {
            val map = hiddenGroupsByListState.toMutableMap()
            val hg = _state.value.hiddenGroups
            map[current] = hg
            hiddenGroupsByListState = map
        }
        JarvisLog.i("REPO group visibility kind=${kind.name} hidden=$hidden")
        persistHiddenGroups()
    }

    fun setHiddenGroups(kind: ChannelKind, groups: List<String>) {
        val names = groups.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val current = currentListIdState
        _state.update { state ->
            state.copy(hiddenGroups = state.hiddenGroups.withKind(kind, names))
        }
        if (current == null) {
            legacyHiddenGroupsState = _state.value.hiddenGroups
        } else {
            val map = hiddenGroupsByListState.toMutableMap()
            map[current] = _state.value.hiddenGroups
            hiddenGroupsByListState = map
        }
        JarvisLog.i("REPO group visibility kind=${kind.name} hiddenCount=${names.size}")
        persistHiddenGroups()
    }

    private fun persistHiddenGroups() {
        val targetList = currentListIdState
        scope.launch {
            hiddenGroupsMutex.withLock {
                if (targetList == null) {
                    val latest = _state.value.hiddenGroups
                    runCatching { storage.saveHiddenGroups(latest) }
                        .onFailure { JarvisLog.e("REPO saveHiddenGroups failed", it) }
                } else {
                    runCatching { storage.saveHiddenGroupsByList(hiddenGroupsByListState) }
                        .onFailure { JarvisLog.e("REPO saveHiddenGroupsByList failed", it) }
                }
            }
        }
    }

    suspend fun createCategory(name: String, initialRef: ChannelRef? = null): Result<Unit> = sourceMutex.withLock {
        val trimmed = name.trim()
        validateCategoryName(trimmed, customCategoriesState, excludeId = null)?.let { message ->
            return@withLock Result.failure(IllegalStateException(message))
        }
        val now = System.currentTimeMillis()
        val entries = if (initialRef != null && initialRef.listId.isNotBlank() && initialRef.channelId.isNotBlank()) {
            listOf(initialRef)
        } else {
            emptyList()
        }
        val category = CustomCategory(
            id = newCategoryId(),
            name = trimmed,
            entries = entries,
            createdAt = now,
            updatedAt = now,
        )
        persistCategories(customCategoriesState + category)
    }

    suspend fun renameCategory(id: String, newName: String): Result<Unit> = sourceMutex.withLock {
        val category = customCategoriesState.firstOrNull { it.id == id }
            ?: return@withLock Result.failure(IllegalStateException(categoryMissingMessage()))
        val trimmed = newName.trim()
        validateCategoryName(trimmed, customCategoriesState, excludeId = id)?.let { message ->
            return@withLock Result.failure(IllegalStateException(message))
        }
        if (category.name == trimmed) return@withLock Result.success(Unit)
        val updated = customCategoriesState.map { current ->
            if (current.id == id) {
                current.copy(name = trimmed, updatedAt = System.currentTimeMillis())
            } else {
                current
            }
        }
        persistCategories(updated)
    }

    suspend fun deleteCategory(id: String): Result<Unit> = sourceMutex.withLock {
        if (customCategoriesState.none { it.id == id }) {
            return@withLock Result.failure(IllegalStateException(categoryMissingMessage()))
        }
        persistCategories(customCategoriesState.filterNot { it.id == id })
    }

    suspend fun toggleCategoryMembership(
        categoryId: String,
        listId: String,
        channelId: String,
    ): Result<Boolean> = sourceMutex.withLock {
        val category = customCategoriesState.firstOrNull { it.id == categoryId }
            ?: return@withLock Result.failure(IllegalStateException(categoryMissingMessage()))
        val exists = category.entries.any { it.listId == listId && it.channelId == channelId }
        val entries = if (exists) {
            category.entries.filterNot { it.listId == listId && it.channelId == channelId }
        } else {
            category.entries + ChannelRef(listId, channelId)
        }
        val updated = customCategoriesState.map { current ->
            if (current.id == categoryId) {
                current.copy(entries = entries, updatedAt = System.currentTimeMillis())
            } else {
                current
            }
        }
        val saved = persistCategories(updated)
        val error = saved.exceptionOrNull()
        if (error != null) {
            return@withLock Result.failure(error)
        }
        Result.success(!exists)
    }

    suspend fun removeFromCategory(
        categoryId: String,
        listId: String,
        channelId: String,
    ): Result<Unit> = sourceMutex.withLock {
        val category = customCategoriesState.firstOrNull { it.id == categoryId }
            ?: return@withLock Result.failure(IllegalStateException(categoryMissingMessage()))
        if (category.entries.none { it.listId == listId && it.channelId == channelId }) {
            return@withLock Result.success(Unit)
        }
        val updated = customCategoriesState.map { current ->
            if (current.id == categoryId) {
                current.copy(
                    entries = current.entries.filterNot { it.listId == listId && it.channelId == channelId },
                    updatedAt = System.currentTimeMillis(),
                )
            } else {
                current
            }
        }
        persistCategories(updated)
    }

    suspend fun resolveCategories(): List<ResolvedCustomCategory> {
        val state = _state.value
        val listsById = state.savedLists.associateBy { it.id }
        val currentId = state.currentListId
        val active = state.activeListIds
        val hiddenByList = hiddenChannelsByListState
        val fallbackCache = mutableMapOf<String, Pair<SavedList, Channel>?>()
        return state.customCategories.mapNotNull { category ->
            val entries = category.entries.mapNotNull { ref ->
                val list = listsById[ref.listId] ?: return@mapNotNull null
                val channels = channelsForCategory(
                    listId = ref.listId,
                    currentId = currentId,
                    currentChannels = state.channels,
                    list = list,
                )
                var resolvedList = list
                var channel = channels.firstOrNull { it.id == ref.channelId }
                if (channel == null) {
                    val cacheKey = "${ref.listId}|${ref.channelId}"
                    val fallback = if (fallbackCache.containsKey(cacheKey)) {
                        fallbackCache[cacheKey]
                    } else {
                        findChannelInOtherLists(
                            state = state,
                            currentId = currentId,
                            skipListId = ref.listId,
                            channelId = ref.channelId,
                        ).also { fallbackCache[cacheKey] = it }
                    }
                    if (fallback != null) {
                        resolvedList = fallback.first
                        channel = fallback.second
                        val issueKey = "moved|$cacheKey|${resolvedList.id}"
                        if (loggedReferenceIssues.add(issueKey)) {
                            JarvisLog.w(
                                "REPO category ref resolved in another list category=${category.id.take(20)} " +
                                    "storedList=${ref.listId} actualList=${resolvedList.id} channel=${ref.channelId.take(60)}"
                            )
                        }
                    }
                }
                val hidden = hiddenByList[resolvedList.id].orEmpty()
                if (channel != null && ChannelVisibility.isHidden(channel, hidden)) {
                    return@mapNotNull null
                }
                if (channel == null) {
                    val issueKey = "missing|${ref.listId}|${ref.channelId}"
                    if (loggedReferenceIssues.add(issueKey)) {
                        JarvisLog.w(
                            "REPO category ref unresolved category=${category.id.take(20)} " +
                                "list=${ref.listId} channel=${ref.channelId.take(60)} channels=${channels.size}"
                        )
                    }
                }
                ResolvedCategoryEntry(
                    listId = resolvedList.id,
                    channelId = channel?.id ?: ref.channelId,
                    channel = channel,
                    providerName = resolvedList.name,
                    providerActive = resolvedList.id in active,
                    refListId = ref.listId,
                )
            }
            ResolvedCustomCategory(category = category, entries = entries)
        }
    }

    private suspend fun findChannelInOtherLists(
        state: SourceState,
        currentId: String?,
        skipListId: String,
        channelId: String,
    ): Pair<SavedList, Channel>? {
        for (candidate in state.savedLists) {
            if (candidate.id == skipListId) continue
            val channels = channelsForCategory(
                listId = candidate.id,
                currentId = currentId,
                currentChannels = state.channels,
                list = candidate,
            )
            val match = channels.firstOrNull { it.id == channelId }
            if (match != null) return candidate to match
        }
        return null
    }

    private suspend fun channelsForCategory(
        listId: String,
        currentId: String?,
        currentChannels: List<Channel>,
        list: SavedList,
    ): List<Channel> {
        if (listId == currentId) return currentChannels
        listStoredCache[listId]?.takeIf { it.channels.isNotEmpty() }?.let { return it.channels }
        val loaded = runCatching { storage.loadListChannels(list) }
        val stored = loaded.getOrNull()?.let { prepareStoredChannels(list.source, it) }
        if (loaded.isSuccess && stored != null) {
            if (stored.channels.isNotEmpty()) listStoredCache[listId] = stored
            return stored.channels
        }
        val reason = if (loaded.isFailure) {
            loaded.exceptionOrNull()?.javaClass?.simpleName ?: "error"
        } else {
            "missing-or-mismatch"
        }
        val issueKey = "load|$listId|$reason"
        if (loggedReferenceIssues.add(issueKey)) {
            JarvisLog.w("REPO list channels unavailable id=$listId reason=$reason")
        }
        return emptyList()
    }

    /** Channels of every active provider list, in saved-list order, for global search. */
    suspend fun resolveActiveProviderChannels(): List<ActiveProviderChannels> {
        val state = _state.value
        val currentId = state.currentListId
        val active = state.activeListIds
        val hiddenByList = hiddenChannelsByListState
        return state.savedLists
            .filter { it.id in active }
            .map { list ->
                providerChannelsSnapshot(
                    list = list,
                    channels = channelsForCategory(
                        listId = list.id,
                        currentId = currentId,
                        currentChannels = state.channels,
                        list = list,
                    ),
                    hiddenChannelIds = hiddenByList[list.id].orEmpty(),
                )
            }
    }

    /**
     * Queries portal-side search for active Stalker providers. Live channels are
     * already loaded completely, so live searches are local-only.
     */
    suspend fun searchStalkerProviders(
        query: String,
        kind: ChannelKind?,
    ): Result<List<RemoteSearchResult>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty() || kind == ChannelKind.LIVE) {
            return Result.success(emptyList())
        }
        val state = _state.value
        val lists = state.savedLists.filter {
            it.id in state.activeListIds && it.source is SourceConfig.Stalker
        }
        if (lists.isEmpty()) return Result.success(emptyList())
        val results = mutableListOf<RemoteSearchResult>()
        var firstError: Exception? = null
        for (list in lists) {
            val source = list.source as SourceConfig.Stalker
            try {
                val channels = stalker.search(source.portal, source.mac, kind, trimmed)
                results += channels.map { RemoteSearchResult(list.id, list.name, it) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (firstError == null) firstError = error
                JarvisLog.w("REPO searchStalker list=${list.id} failed: ${error.message}")
            }
        }
        return if (results.isEmpty() && firstError != null) {
            Result.failure(firstError)
        } else {
            Result.success(results)
        }
    }

    /**
     * Up to [maxCaches] cached channel snapshots for secondary providers, other than
     * the current list. When [preferredListIds] is supplied, those lists are used in
     * that order (skipping blank/missing/current/uncached entries); otherwise the next
     * saved lists in saved-list order are used. Only the encrypted per-list channel
     * cache is read; no network refresh and no EPG is loaded for them.
     */
    suspend fun resolveSecondaryProviderChannels(
        maxCaches: Int = MAX_SECONDARY_PROVIDER_CACHES,
        preferredListIds: List<String>? = null,
    ): List<ActiveProviderChannels> {
        val limit = maxCaches.coerceAtLeast(0)
        if (limit == 0) return emptyList()
        val state = _state.value
        val currentId = state.currentListId
        val hiddenByList = hiddenChannelsByListState
        val result = mutableListOf<ActiveProviderChannels>()
        val candidates = if (preferredListIds != null) {
            preferredListIds.asSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && it != currentId }
                .distinct()
                .mapNotNull { id -> state.savedLists.firstOrNull { it.id == id } }
        } else {
            state.savedLists.asSequence().filter { it.id != currentId }
        }
        for (list in candidates) {
            if (result.size >= limit) break
            val channels = channelsForCategory(
                listId = list.id,
                currentId = currentId,
                currentChannels = state.channels,
                list = list,
            )
            if (channels.isEmpty()) continue
            result += providerChannelsSnapshot(
                list = list,
                channels = channels,
                hiddenChannelIds = hiddenByList[list.id].orEmpty(),
            )
        }
        if (result.isNotEmpty()) {
            JarvisLog.i(
                "REPO secondaryCaches count=${result.size} ids=${result.joinToString { it.listId }}"
            )
        }
        return result
    }

    private fun providerChannelsSnapshot(
        list: SavedList,
        channels: List<Channel>,
        hiddenChannelIds: Set<String>,
    ): ActiveProviderChannels {
        val hiddenGroups = hiddenGroupsByListState[list.id]?.live
            .orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        return ActiveProviderChannels(
            listId = list.id,
            providerName = list.name,
            channels = channels,
            hiddenChannelIds = hiddenChannelIds,
            hiddenLiveGroups = hiddenGroups,
            favorites = favoritesByListState[list.id].orEmpty(),
        )
    }

    private suspend fun persistCategories(updated: List<CustomCategory>): Result<Unit> = try {
        storage.saveCustomCategories(updated)
        customCategoriesState = updated
        _state.update { it.copy(customCategories = updated) }
        JarvisLog.i("REPO categories saved count=${updated.size}")
        Result.success(Unit)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        JarvisLog.e("REPO categories save failed", error)
        Result.failure(error)
    }

    private fun validateCategoryName(
        trimmed: String,
        existing: List<CustomCategory>,
        excludeId: String?,
    ): String? {
        if (trimmed.isEmpty()) {
            return AppMessages.t("The category name cannot be empty.", "Numele categoriei nu poate fi gol.")
        }
        if (trimmed.length > 60) {
            return AppMessages.t(
                "The category name is too long (maximum 60 characters).",
                "Numele categoriei este prea lung (maximum 60 de caractere).",
            )
        }
        val duplicate = existing.any {
            it.id != excludeId && it.name.trim().equals(trimmed, ignoreCase = true)
        }
        if (duplicate) {
            return AppMessages.t(
                "A category with this name already exists.",
                "Există deja o categorie cu acest nume.",
            )
        }
        return null
    }

    private fun categoryMissingMessage(): String =
        AppMessages.t("The category does not exist.", "Categoria nu există.")

    private fun sanitizeCategories(
        categories: List<CustomCategory>,
        allowedListIds: Set<String>,
    ): List<CustomCategory> {
        val seenCategoryIds = mutableSetOf<String>()
        val result = mutableListOf<CustomCategory>()
        for (category in categories) {
            val id = category.id.trim()
            if (id.isEmpty() || !seenCategoryIds.add(id)) continue
            val name = category.name.trim()
            if (name.isEmpty()) continue
            val seenEntries = mutableSetOf<String>()
            val entries = category.entries.filter { ref ->
                ref.listId in allowedListIds &&
                    ref.channelId.isNotBlank() &&
                    seenEntries.add("${ref.listId}|${ref.channelId}")
            }
            result += category.copy(id = id, name = name, entries = entries)
        }
        return result
    }

    private fun pruneCategoriesForList(
        categories: List<CustomCategory>,
        listId: String,
    ): List<CustomCategory> = categories.map { category ->
        val filtered = category.entries.filterNot { it.listId == listId }
        if (filtered.size == category.entries.size) {
            category
        } else {
            category.copy(entries = filtered, updatedAt = System.currentTimeMillis())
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
            val loaded = block()
            val source = loaded.source
            val channels = loaded.channels
            val groups = loaded.groups
            sourceMutex.withLock {
                val beforeSwitch = _state.value
                val existing = beforeSwitch.savedLists
                val written = saveListEntry(
                    existing = existing,
                    requestedName = listName,
                    source = source,
                    channels = channels,
                    groups = groups,
                    expiresAt = loaded.expiresAt,
                )
                val savedLists = written.lists
                val saved = written.list
                val savedSource = saved.source
                val previousId = beforeSwitch.currentListId
                if (previousId != null && previousId != saved.id && beforeSwitch.channels.isNotEmpty()) {
                    listStoredCache.putIfAbsent(
                        previousId,
                        StoredChannels(beforeSwitch.channels, beforeSwitch.providerGroups),
                    )
                }
                storage.saveChannels(savedSource, channels, groups)
                storage.saveSource(savedSource)
                activeListIdsState = activeListIdsState + saved.id
                currentListIdState = saved.id
                storage.saveActiveState(activeListIdsState, currentListIdState)
                val fav = favoritesByListState.getOrElse(saved.id) { emptySet() }
                val favChannels = favoriteSnapshotsFor(saved.id)
                val hg = hiddenGroupsByListState.getOrElse(saved.id) { ProviderGroups() }
                val hc = hiddenChannelsByListState.getOrElse(saved.id) { emptySet() }
                val hist = historyAllState.filter { it.listId == saved.id }
                val pos = playbackAllState.filter { it.listId == saved.id }
                _state.update {
                    it.copy(
                        source = savedSource,
                        channels = channels,
                        providerGroups = groups,
                        savedLists = savedLists,
                        activeListIds = activeListIdsState,
                        currentListId = currentListIdState,
                        favorites = fav,
                        favoriteChannels = favChannels,
                        hiddenGroups = hg,
                        hiddenChannelIds = hc,
                        history = hist,
                        playbackPositions = pos,
                        loading = false,
                        error = null,
                    )
                }
                JarvisLog.i("REPO load $label success sourceId=${savedSource.sourceId} channels=${channels.size}")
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
        expiresAt: Long? = null,
    ): SavedListWrite {
        val trimmed = requestedName?.trim().orEmpty()
        val match = if (trimmed.isNotEmpty()) {
            existing.firstOrNull { it.name.trim().equals(trimmed, ignoreCase = true) }
        } else {
            null
        }
        val now = System.currentTimeMillis()
        val name = match?.name ?: trimmed.ifEmpty { nextAutoListName(existing) }
        val list = if (match != null) {
            val matchedSource = if (existing.any { it.id != match.id && it.source.sourceId == source.sourceId }) {
                cloneSourceWithNewId(source)
            } else {
                source
            }
            match.copy(
                source = matchedSource,
                channelCount = channels.size,
                updatedAt = now,
                expiresAt = expiresAt ?: match.expiresAt,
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
                expiresAt = expiresAt,
            )
        }
        storage.saveListChannels(list, channels, groups)
        if (channels.isNotEmpty()) {
            listStoredCache[list.id] = StoredChannels(channels, groups)
        } else {
            listStoredCache.remove(list.id)
        }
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
        return SavedListWrite(updated, list)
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

    private fun newCategoryId(): String {
        val time = System.currentTimeMillis().toString(36)
        val random = UUID.randomUUID().toString().replace("-", "").take(6)
        return "cat-$time-$random"
    }
}
