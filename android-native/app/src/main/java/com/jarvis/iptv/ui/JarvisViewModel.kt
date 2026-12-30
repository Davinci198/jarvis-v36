package com.jarvis.iptv.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.iptv.data.backup.BackupCodec
import com.jarvis.iptv.data.deeplink.JarvisDeepLink
import com.jarvis.iptv.data.epg.EpgController
import com.jarvis.iptv.data.epg.EpgProgram
import com.jarvis.iptv.data.epg.EpgState
import com.jarvis.iptv.data.epg.EpgStatus
import com.jarvis.iptv.data.model.ActiveProviderChannels
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ChannelRef
import com.jarvis.iptv.data.model.FormDraft
import com.jarvis.iptv.data.model.PlaybackTarget
import com.jarvis.iptv.data.model.ResolvedCategoryEntry
import com.jarvis.iptv.data.model.SavedListEdit
import com.jarvis.iptv.data.model.SeriesEpisode
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.model.SourceMode
import com.jarvis.iptv.data.model.WatchHistoryEntry
import com.jarvis.iptv.data.profiles.ProfileManager
import com.jarvis.iptv.data.remote.PhoneListPayload
import com.jarvis.iptv.data.remote.PhoneRemoteAction
import com.jarvis.iptv.data.remote.PhoneRemoteServer
import com.jarvis.iptv.data.remote.StalkerUtils
import com.jarvis.iptv.data.remote.UrlSafety
import com.jarvis.iptv.data.repository.MAX_SECONDARY_PROVIDER_CACHES
import com.jarvis.iptv.data.repository.SourceRepository
import com.jarvis.iptv.data.repository.SourceState
import com.jarvis.iptv.data.settings.AppSettings
import com.jarvis.iptv.data.settings.AppSettingsStore
import com.jarvis.iptv.data.settings.EpgReminder
import com.jarvis.iptv.data.settings.EpgShift
import com.jarvis.iptv.data.omdb.OmdbMetadata
import com.jarvis.iptv.data.omdb.OmdbRepository
import com.jarvis.iptv.data.settings.ParentalControl
import com.jarvis.iptv.data.settings.SettingsTransferCodec
import com.jarvis.iptv.data.settings.UserAgentConfig
import com.jarvis.iptv.data.subtitles.SubtitleCache
import com.jarvis.iptv.ui.player.MultiScreenModels
import com.jarvis.iptv.ui.player.MultiScreenPane
import com.jarvis.iptv.update.AppUpdater
import com.jarvis.iptv.update.InstallPermissionRequiredException
import com.jarvis.iptv.update.UpdateInfo
import com.jarvis.iptv.util.AppMessages
import com.jarvis.iptv.util.JarvisLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

class JarvisViewModel(
    private val repo: SourceRepository,
    private val updater: AppUpdater? = null,
    private val epg: EpgController? = null,
    private val settingsStore: AppSettingsStore? = null,
    private val omdb: OmdbRepository? = null,
    private val subtitleCache: SubtitleCache? = null,
    private val profiles: ProfileManager? = null,
) : ViewModel() {
    private enum class DraftField {
        MODE, M3U_URL, M3U_MAC, EPG_URL, HOST, USERNAME, PASSWORD, PORTAL, MAC, LIST_NAME,
    }

    private val _ui = MutableStateFlow(
        JarvisUiState(
            update = UpdateState(
                currentVersionName = updater?.currentVersionName.orEmpty(),
                currentVersionCode = updater?.currentVersionCode ?: 0L,
            ),
        ),
    )
    val ui: StateFlow<JarvisUiState> = _ui.asStateFlow()

    private var draftSaveJob: Job? = null
    private var remoteSearchJob: Job? = null
    private var categoriesJob: Job? = null
    private var providerChannelsJob: Job? = null
    private var providerChannelsRefreshPending = false
    private var pendingSilentRefresh = false
    private data class PendingChannelOpen(val channelId: String, val listId: String?)
    private var pendingChannelOpen: PendingChannelOpen? = null
    private var channelOpenInFlight = false
    private val channelOpenMutex = Mutex()
    private var submitInFlight = false
    private var rawProviderChannels: List<ActiveProviderChannels> = emptyList()
    private var rawSecondaryProviderChannels: List<ActiveProviderChannels> = emptyList()
    private val providerSwitchMutex = Mutex()
    private val profileSwitchMutex = Mutex()
    private var downloadedUpdate: Pair<Int, File>? = null
    private var phoneRemoteServer: PhoneRemoteServer? = null
    private var phoneRemoteGeneration = 0
    @Volatile
    private var phoneRemoteHandler: ((PhoneRemoteAction) -> Unit)? = null
    @Volatile
    private var phoneRemoteTextHandler: ((String) -> Unit)? = null
    private val touchedBeforeHydration = mutableSetOf<DraftField>()
    @Volatile
    private var lastRepoState: SourceState = SourceState()

    init {
        JarvisLog.i("UI ViewModel init")
        val initialSettings = settingsStore?.load() ?: AppSettings()
        UserAgentConfig.update(initialSettings.userAgent)
        val activeLocked = profiles?.activeProfile()?.pinHash != null
        _ui.update {
            it.copy(
                settings = initialSettings,
                omdb = OmdbUiState(connected = omdb?.isConnected() == true),
                savedSubtitlesCount = subtitleCache?.list()?.size ?: 0,
                profiles = profiles?.profiles().orEmpty(),
                activeProfileId = profiles?.activeProfileId() ?: ProfileManager.DEFAULT_PROFILE_ID,
                profileLocked = activeLocked,
            )
        }
        viewModelScope.launch {
            repo.state.collect { sourceState ->
                lastRepoState = sourceState
                _ui.update { state ->
                    state.copy(
                        source = filterParental(sourceState, state.settings),
                        activeListId = sourceState.currentListId,
                    )
                }
                scheduleCategoriesRefresh()
                scheduleProviderChannelsRefresh()
                epg?.prepare(
                    sourceState.source,
                    sourceState.channels,
                    _ui.value.settings.epgChannelMap,
                )
                if (sourceState.hydrated) {
                    tryProcessPendingChannelOpen()
                }
            }
        }
        val epgController = epg
        if (epgController != null) {
            viewModelScope.launch {
                epgController.state.collect { epgState ->
                    val shiftMs = EpgShift.shiftMs(_ui.value.settings.epgShiftMinutes)
                    _ui.update { it.copy(epg = epgState.copy(shiftMs = shiftMs)) }
                    val sourceId = epgState.sourceId
                    if (epgState.updatedAtMs > 0 && !sourceId.isNullOrBlank()) {
                        val current = _ui.value.settings.lastEpgRefreshBySource[sourceId]
                        if (epgState.updatedAtMs != current) {
                            updateSettings {
                                it.copy(
                                    lastEpgRefreshBySource = it.lastEpgRefreshBySource +
                                        (sourceId to epgState.updatedAtMs),
                                )
                            }
                        }
                    }
                }
            }
        }
        viewModelScope.launch {
            repo.hydrate()
            restoreDraft()
            migrateSettingsForCurrentProvider()
            maybeAutoRefresh()
            tryProcessPendingChannelOpen()
            JarvisLog.i(
                "UI init ready formReady=${_ui.value.draft.formReady} " +
                    "channels=${_ui.value.source.channels.size} favorites=${_ui.value.source.favorites.size}"
            )
        }
        if (updater != null) {
            checkForUpdateInternal(silent = true)
        }
    }

    private fun scheduleCategoriesRefresh() {
        categoriesJob?.cancel()
        categoriesJob = viewModelScope.launch {
            try {
                val resolved = repo.resolveCategories()
                _ui.update { it.copy(resolvedCategories = resolved) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                JarvisLog.w("UI resolveCategories failed: ${error.message}")
            }
        }
    }

    private fun scheduleProviderChannelsRefresh() {
        if (providerChannelsJob?.isActive == true) {
            providerChannelsRefreshPending = true
            return
        }
        providerChannelsJob = viewModelScope.launch {
            try {
                do {
                    providerChannelsRefreshPending = false
                    val providers = repo.resolveActiveProviderChannels()
                    val settings = _ui.value.settings
                    val preferredSecondary = if (settings.secondaryCacheSelectionManual) {
                        listOf(
                            settings.secondaryCacheSlot1Id,
                            settings.secondaryCacheSlot2Id,
                        ).filter { it.isNotBlank() }
                    } else {
                        null
                    }
                    val secondary = runCatching {
                        repo.resolveSecondaryProviderChannels(preferredListIds = preferredSecondary)
                    }
                        .onFailure { error ->
                            JarvisLog.w("UI resolveSecondaryProviderChannels failed: ${error.message}")
                        }
                        .getOrDefault(emptyList())
                    rawProviderChannels = providers
                    rawSecondaryProviderChannels = secondary
                    JarvisLog.i(
                        "UI providerChannels active=${providers.size} secondary=${secondary.size} " +
                            "ids=${secondary.joinToString { it.listId }} manual=${settings.secondaryCacheSelectionManual}"
                    )
                    _ui.update { state ->
                        state.copy(
                            activeProviderChannels = filterParentalProviders(providers, state.settings),
                            secondaryProviderChannels = filterParentalProviders(secondary, state.settings),
                        )
                    }
                } while (providerChannelsRefreshPending)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                JarvisLog.w("UI resolveActiveProviderChannels failed: ${error.message}")
            }
        }
    }

    private fun filterParentalProviders(
        providers: List<ActiveProviderChannels>,
        settings: AppSettings,
    ): List<ActiveProviderChannels> {
        if (!settings.parentalLockEnabled) return providers
        return providers.map { provider ->
            val visible = provider.channels.filterNot { ParentalControl.isAdultChannel(it) }
            if (visible.size == provider.channels.size) {
                provider
            } else {
                provider.copy(channels = visible)
            }
        }
    }

    private fun migrateSettingsForCurrentProvider() {
        val listId = repo.state.value.currentListId
        val sourceId = repo.state.value.source?.sourceId
        if (listId == null && sourceId == null) return
        updateSettings { it.migrateForProvider(listId, sourceId) }
    }

    private fun maybeAutoRefresh() {
        val settings = _ui.value.settings
        val hours = settings.autoRefreshHours
        if (hours <= 0) return
        val source = repo.state.value.source ?: return
        if (source is SourceConfig.M3uFile) return
        val listId = repo.state.value.currentListId
        val staleAfterMs = hours * 60L * 60L * 1000L
        val now = System.currentTimeMillis()
        val last = if (listId != null) {
            settings.lastPlaylistRefreshByList[listId]
                ?: if (settings.lastPlaylistRefreshByList.isEmpty()) settings.lastPlaylistRefreshAtMs else 0L
        } else {
            settings.lastPlaylistRefreshAtMs
        }
        if (last <= 0L || now - last >= staleAfterMs) {
            JarvisLog.i("UI auto refresh playlist stale hours=$hours")
            refreshPlaylist(silent = true)
        }
    }

    fun onModeChange(mode: SourceMode) {
        markTouched(DraftField.MODE)
        JarvisLog.i("UI mode change -> $mode")
        updateDraft { it.copy(mode = mode) }
    }

    fun onM3uUrlChange(v: String) {
        markTouched(DraftField.M3U_URL)
        updateDraft { it.copy(m3uUrl = v) }
    }

    fun onM3uMacChange(v: String) {
        markTouched(DraftField.M3U_MAC)
        updateDraft { it.copy(m3uMac = v) }
    }

    fun onEpgUrlChange(v: String) {
        markTouched(DraftField.EPG_URL)
        updateDraft { it.copy(epgUrl = v.take(2048)) }
    }

    fun onHostChange(v: String) {
        markTouched(DraftField.HOST)
        updateDraft { it.copy(host = v) }
    }

    fun onUsernameChange(v: String) {
        markTouched(DraftField.USERNAME)
        updateDraft { it.copy(username = v) }
    }

    fun onPasswordChange(v: String) {
        markTouched(DraftField.PASSWORD)
        updateDraft { it.copy(password = v) }
    }

    fun onPortalChange(v: String) {
        markTouched(DraftField.PORTAL)
        updateDraft { it.copy(portal = v) }
    }

    fun onMacChange(v: String) {
        markTouched(DraftField.MAC)
        updateDraft { it.copy(mac = v) }
    }

    fun onListNameChange(v: String) {
        markTouched(DraftField.LIST_NAME)
        updateDraft { it.copy(listName = v.take(60)) }
    }

    fun startNewList() {
        draftSaveJob?.cancel()
        val ready = _ui.value.draft.formReady
        val blank = DraftState(formReady = ready)
        _ui.update { it.copy(draft = blank) }
        if (!ready) return
        draftSaveJob = viewModelScope.launch {
            persistDraft(blank.toFormDraft())
        }
    }

    fun searchRemote(query: String, kind: ChannelKind?) {
        val trimmed = query.trim()
        remoteSearchJob?.cancel()
        remoteSearchJob = null
        if (trimmed.isEmpty() || kind == ChannelKind.LIVE) {
            _ui.update { state ->
                if (state.remoteSearch == RemoteSearchState()) state
                else state.copy(remoteSearch = RemoteSearchState())
            }
            return
        }
        _ui.update { state ->
            state.copy(
                remoteSearch = RemoteSearchState(
                    query = trimmed,
                    kind = kind,
                    loading = true,
                ),
            )
        }
        remoteSearchJob = viewModelScope.launch {
            val result = repo.searchStalkerProviders(trimmed, kind)
            if (_ui.value.remoteSearch.query != trimmed || _ui.value.remoteSearch.kind != kind) {
                return@launch
            }
            val next = result.fold(
                onSuccess = { hits ->
                    val settings = _ui.value.settings
                    val visible = if (!settings.parentalLockEnabled) {
                        hits
                    } else {
                        hits.filterNot { ParentalControl.isAdultChannel(it.channel) }
                    }
                    RemoteSearchState(
                        query = trimmed,
                        kind = kind,
                        results = visible,
                    )
                },
                onFailure = { error ->
                    RemoteSearchState(
                        query = trimmed,
                        kind = kind,
                        error = error.message
                            ?: AppMessages.t("Search failed.", "Căutarea a eșuat."),
                    )
                },
            )
            _ui.update { it.copy(remoteSearch = next) }
        }
    }

    fun clearRemoteSearch() {
        remoteSearchJob?.cancel()
        remoteSearchJob = null
        _ui.update { state ->
            if (state.remoteSearch == RemoteSearchState()) state
            else state.copy(remoteSearch = RemoteSearchState())
        }
    }

    private fun markTouched(field: DraftField) {
        if (!_ui.value.draft.formReady) touchedBeforeHydration += field
    }

    fun submit() {
        if (submitInFlight) {
            JarvisLog.w("UI submit ignored: already in flight")
            return
        }
        val snapshot = _ui.value.draft
        if (!snapshot.formReady) {
            JarvisLog.w("UI submit ignored: form not ready")
            return
        }
        logLoaded(snapshot, label = "submit")
        draftSaveJob?.cancel()
        submitInFlight = true
        viewModelScope.launch {
            try {
                persistDraft(snapshot.toFormDraft())
                val listName = snapshot.listName.trim().ifEmpty { null }
                val result = when (snapshot.mode) {
                    SourceMode.M3U_URL -> {
                        val url = snapshot.m3uUrl.trim()
                        if (url.isEmpty()) {
                            showToast(AppMessages.t("Enter the M3U playlist URL.", "Introdu URL-ul playlist-ului M3U."))
                            return@launch
                        }
                        repo.loadM3uUrl(
                            url,
                            snapshot.m3uMac.trim().ifEmpty { null },
                            listName,
                            snapshot.epgUrl.trim().ifEmpty { null },
                        )
                    }

                    SourceMode.XTREAM -> {
                        val host = snapshot.host.trim()
                        val username = snapshot.username.trim()
                        val password = snapshot.password
                        if (host.isEmpty() || username.isEmpty() || password.isBlank()) {
                            showToast(AppMessages.t("Fill in the Xtream host, username and password.", "Completează host, utilizator și parola Xtream."))
                            return@launch
                        }
                        repo.loadXtream(host, username, password, listName)
                    }

                    SourceMode.STALKER -> {
                        val portal = snapshot.portal.trim()
                        val mac = snapshot.mac.trim().ifEmpty {
                            StalkerUtils.detectMacFromUrl(portal).orEmpty()
                        }
                        if (portal.isEmpty() || !MAC_REGEX.matches(mac)) {
                            showToast(AppMessages.t("Fill in the portal and a valid MAC (AA:BB:CC:DD:EE:FF).", "Completează portalul și un MAC valid (AA:BB:CC:DD:EE:FF)."))
                            return@launch
                        }
                        repo.loadStalker(portal, mac, listName)
                    }
                }
                result.onSuccess {
                    syncListNameFromActive()
                    showToast("Playlist loaded")
                    JarvisLog.i("UI submit success mode=${snapshot.mode}")
                }.onFailure { error ->
                    JarvisLog.e("UI submit failed mode=${snapshot.mode}", error)
                    showToast(error.message ?: AppMessages.t("Failed to load the source.", "Încărcarea sursei a eșuat."))
                }
            } finally {
                submitInFlight = false
            }
        }
    }

    fun receiveListFromPhone(payload: PhoneListPayload) {
        if (submitInFlight) {
            JarvisLog.w("UI receiveListFromPhone ignored: already in flight")
            showToast(AppMessages.t("A playlist is already loading.", "O listă este deja în curs de încărcare."))
            return
        }
        val normalized = payload.normalized()
        if (!normalized.isValid) {
            JarvisLog.w("UI receiveListFromPhone invalid payload")
            showToast(AppMessages.t("The phone did not send a valid playlist.", "Telefonul nu a trimis o listă validă."))
            return
        }
        val listName = normalized.name
        val mode = if (normalized.hasLink) SourceMode.M3U_URL else SourceMode.XTREAM
        val current = _ui.value.draft
        val nextDraft = current.copy(
            mode = mode,
            m3uUrl = if (normalized.hasLink) normalized.link else current.m3uUrl,
            m3uMac = if (normalized.hasLink) normalized.mac else current.m3uMac,
            epgUrl = if (normalized.hasLink) "" else current.epgUrl,
            host = if (normalized.hasLink) current.host else normalized.xtreamHost,
            username = if (normalized.hasLink) current.username else normalized.xtreamUser,
            password = if (normalized.hasLink) current.password else normalized.xtreamPassword,
            listName = listName,
        )
        draftSaveJob?.cancel()
        submitInFlight = true
        viewModelScope.launch {
            try {
                _ui.update { it.copy(draft = nextDraft) }
                persistDraft(nextDraft.toFormDraft())
                logLoaded(nextDraft, label = "phone")
                val result = if (normalized.hasLink) {
                    repo.loadM3uUrl(
                        normalized.link,
                        normalized.mac.ifEmpty { null },
                        listName.ifEmpty { null },
                    )
                } else {
                    repo.loadXtream(
                        normalized.xtreamHost,
                        normalized.xtreamUser,
                        normalized.xtreamPassword,
                        listName.ifEmpty { null },
                    )
                }
                result.onSuccess {
                    syncListNameFromActive()
                    showToast(AppMessages.t("Playlist received from phone", "Listă primită de pe telefon"))
                    JarvisLog.i("UI receiveListFromPhone success mode=$mode")
                }.onFailure { error ->
                    JarvisLog.e("UI receiveListFromPhone failed mode=$mode", error)
                    showToast(error.message ?: AppMessages.t("Failed to load the source.", "Încărcarea sursei a eșuat."))
                }
            } finally {
                submitInFlight = false
            }
        }
    }

    fun loadM3uFile(content: String) {
        JarvisLog.i("UI loadM3uFile chars=${content.length}")
        viewModelScope.launch {
            val listName = _ui.value.draft.listName.trim().ifEmpty { null }
            val epgUrl = _ui.value.draft.epgUrl.trim().ifEmpty { null }
            val result = repo.loadM3uRaw(content, listName, epgUrl)
            result.onSuccess {
                syncListNameFromActive()
                showToast("Playlist loaded")
                JarvisLog.i("SOURCES loaded mode=M3U_FILE")
            }.onFailure { error ->
                JarvisLog.e("UI loadM3uFile failed", error)
                showToast(error.message ?: AppMessages.t("The M3U file could not be loaded.", "Fișierul M3U nu a putut fi încărcat."))
            }
        }
    }

    fun saveCurrentList() {
        val requested = _ui.value.draft.listName.trim()
        JarvisLog.i("UI saveCurrentList nameSet=${requested.isNotEmpty()}")
        viewModelScope.launch {
            repo.saveCurrentList(requested.ifEmpty { null }).onSuccess {
                val currentId = repo.state.value.currentListId
                val saved = if (currentId != null) {
                    repo.state.value.savedLists.firstOrNull { it.id == currentId }
                } else if (requested.isEmpty()) {
                    repo.state.value.savedLists.maxByOrNull { it.updatedAt }
                } else {
                    repo.state.value.savedLists.firstOrNull {
                        it.name.equals(requested, ignoreCase = true)
                    }
                }
                if (saved != null && _ui.value.draft.listName.trim() != saved.name) {
                    updateDraft { it.copy(listName = saved.name) }
                }
                showToast(AppMessages.t("List saved", "Listă salvată"))
            }.onFailure { error ->
                JarvisLog.e("UI saveCurrentList failed", error)
                showToast(error.message ?: AppMessages.t("The list could not be saved.", "Lista nu a putut fi salvată."))
            }
        }
    }

    fun activateSavedList(id: String) {
        JarvisLog.i("UI activateSavedList id=$id")
        viewModelScope.launch {
            repo.activateSavedList(id).onSuccess {
                val list = repo.state.value.savedLists.firstOrNull { it.id == id }
                showToast(if (list != null) {
                    AppMessages.t("List activated: ${list.name}", "Listă activată: ${list.name}")
                } else {
                    AppMessages.t("List activated", "Listă activată")
                })
                maybeAutoRefresh()
            }.onFailure { error ->
                JarvisLog.e("UI activateSavedList failed", error)
                showToast(error.message ?: AppMessages.t("The list could not be activated.", "Lista nu a putut fi activată."))
            }
        }
    }

    fun selectProvider(id: String) {
        if (_ui.value.source.loading) return
        JarvisLog.i("UI selectProvider id=$id")
        viewModelScope.launch {
            repo.selectProvider(id).onSuccess {
                maybeAutoRefresh()
            }.onFailure { error ->
                JarvisLog.e("UI selectProvider failed", error)
                showToast(error.message ?: AppMessages.t("The list could not be activated.", "Lista nu a putut fi activată."))
            }
        }
    }

    fun deactivateSavedList(id: String) {
        JarvisLog.i("UI deactivateSavedList id=$id")
        viewModelScope.launch {
            repo.deactivateSavedList(id).onSuccess {
                maybeAutoRefresh()
                showToast(AppMessages.t("Provider deactivated", "Provider dezactivat"))
            }.onFailure { error ->
                JarvisLog.e("UI deactivateSavedList failed", error)
                error.message?.let { showToast(it) }
            }
        }
    }

    fun deleteSavedList(id: String) {
        JarvisLog.i("UI deleteSavedList id=$id")
        viewModelScope.launch {
            val list = repo.state.value.savedLists.firstOrNull { it.id == id }
            repo.deleteSavedList(id).onSuccess {
                updateSettings { it.withoutProvider(id, list?.source?.sourceId) }
                if (repo.state.value.currentListId != null) maybeAutoRefresh()
                showToast(AppMessages.t("List deleted", "Listă ștearsă"))
            }.onFailure { error ->
                JarvisLog.e("UI deleteSavedList failed", error)
                showToast(error.message ?: AppMessages.t("The list could not be deleted.", "Lista nu a putut fi ștearsă."))
            }
        }
    }

    fun moveSavedList(id: String, delta: Int) {
        if (delta == 0) return
        JarvisLog.i("UI moveSavedList id=$id delta=$delta")
        viewModelScope.launch {
            repo.moveSavedList(id, delta).onFailure { error ->
                JarvisLog.e("UI moveSavedList failed", error)
                showToast(error.message ?: AppMessages.t("The list could not be moved.", "Lista nu a putut fi mutată."))
            }
        }
    }

    private fun syncListNameFromActive() {
        val state = repo.state.value
        val source = state.source ?: return
        val current = _ui.value.draft.listName.trim()
        val matching = state.savedLists.filter { it.source.sourceId == source.sourceId }
        val saved = if (current.isNotEmpty()) {
            matching.firstOrNull { it.name.equals(current, ignoreCase = true) }
                ?: matching.maxByOrNull { it.updatedAt }
        } else {
            matching.maxByOrNull { it.updatedAt }
        } ?: return
        if (current != saved.name) {
            updateDraft { it.copy(listName = saved.name) }
        }
    }

    suspend fun renameSavedList(id: String, newName: String): Result<Unit> =
        applySavedListUpdate(
            id,
            SavedListEdit(name = newName),
            AppMessages.t("Name updated", "Nume actualizat"),
        )

    suspend fun updateSavedList(
        id: String,
        edit: SavedListEdit,
    ): Result<Unit> = applySavedListUpdate(
        id,
        edit,
        AppMessages.t("List updated", "Listă actualizată"),
    )

    suspend fun updateSavedList(id: String, newName: String, newMac: String? = null): Result<Unit> =
        applySavedListUpdate(
            id,
            SavedListEdit(name = newName, mac = newMac),
            AppMessages.t("List updated", "Listă actualizată"),
        )

    private suspend fun applySavedListUpdate(
        id: String,
        edit: SavedListEdit,
        successToast: String,
    ): Result<Unit> {
        JarvisLog.i("UI updateSavedList id=$id macProvided=${edit.mac != null}")
        val result = repo.updateSavedList(id, edit)
        result.onSuccess {
            if (repo.state.value.currentListId == id) {
                val saved = repo.state.value.savedLists.firstOrNull { it.id == id }
                val resolvedName = saved?.name ?: edit.name.trim()
                updateDraft { draft ->
                    when (val source = saved?.source) {
                        is SourceConfig.Stalker -> draft.copy(
                            listName = resolvedName,
                            portal = source.portal,
                            mac = source.mac,
                        )
                        is SourceConfig.M3uUrl -> draft.copy(
                            listName = resolvedName,
                            m3uUrl = source.url,
                            m3uMac = source.mac.orEmpty(),
                            epgUrl = source.epgUrl.orEmpty(),
                        )
                        is SourceConfig.Xtream -> draft.copy(
                            listName = resolvedName,
                            host = source.host,
                            username = source.username,
                            password = source.password,
                        )
                        is SourceConfig.M3uFile -> draft.copy(listName = resolvedName)
                        null -> draft.copy(listName = resolvedName)
                    }
                }
            }
            showToast(successToast)
        }
        return result
    }

    /**
     * Selects the list used for the primary cache. Active providers are switched with
     * [selectProvider]; an inactive saved list is activated first.
     */
    fun selectPrimaryCacheList(id: String) {
        if (_ui.value.source.loading) return
        val state = repo.state.value
        if (id !in state.activeListIds) {
            activateSavedList(id)
        } else {
            selectProvider(id)
        }
    }

    /**
     * Assigns [listId] (or clears the slot with null) to secondary cache slot [slot]
     * (0 or 1) and switches to manual secondary cache selection.
     */
    fun setSecondaryCacheSlot(slot: Int, listId: String?) {
        if (slot !in 0 until MAX_SECONDARY_PROVIDER_CACHES) return
        val normalized = listId?.trim()?.takeIf { it.isNotEmpty() }
        updateSettings { settings ->
            val autoSlots = if (settings.secondaryCacheSelectionManual) {
                listOf(
                    settings.secondaryCacheSlot1Id,
                    settings.secondaryCacheSlot2Id,
                )
            } else {
                rawSecondaryProviderChannels
                    .take(MAX_SECONDARY_PROVIDER_CACHES)
                    .map { it.listId }
            }
            val slots = MutableList(MAX_SECONDARY_PROVIDER_CACHES) { index ->
                autoSlots.getOrNull(index).orEmpty()
            }
            if (normalized != null) {
                for (index in slots.indices) {
                    if (index != slot && slots[index] == normalized) {
                        slots[index] = ""
                    }
                }
                slots[slot] = normalized
            } else {
                slots[slot] = ""
            }
            settings.copy(
                secondaryCacheSelectionManual = true,
                secondaryCacheSlot1Id = slots[0],
                secondaryCacheSlot2Id = slots[1],
            )
        }
    }

    fun resetSecondaryCacheSelection() {
        updateSettings {
            it.copy(
                secondaryCacheSelectionManual = false,
                secondaryCacheSlot1Id = "",
                secondaryCacheSlot2Id = "",
            )
        }
    }

    suspend fun cacheSavedList(id: String): Result<Int> {
        JarvisLog.i("UI cacheSavedList id=$id")
        val result = repo.cacheSavedList(id)
        result.onSuccess { count ->
            showToast(
                AppMessages.t(
                    "Cache saved: $count channels",
                    "Cache salvat: $count canale",
                ),
            )
        }.onFailure { error ->
            JarvisLog.e("UI cacheSavedList failed id=$id", error)
            showToast(
                error.message ?: AppMessages.t(
                    "The cache could not be updated.",
                    "Cache-ul nu a putut fi actualizat.",
                ),
            )
        }
        return result
    }

    suspend fun refreshSavedList(id: String): Result<Unit> {
        JarvisLog.i("UI refreshSavedList id=$id")
        val result = repo.refreshSavedList(id)
        result.onSuccess {
            updateSettings {
                it.copy(
                    lastPlaylistRefreshByList = it.lastPlaylistRefreshByList + (id to System.currentTimeMillis()),
                )
            }
            showToast(AppMessages.t("Playlist updated", "Listă actualizată"))
        }
        return result
    }

    fun clearSource() {
        JarvisLog.i("UI clearSource requested")
        viewModelScope.launch {
            repo.clearSource()
        }
    }

    fun toggleFavorite(id: String) {
        JarvisLog.i("UI toggleFavorite id=$id")
        repo.toggleFavorite(id)
    }

    fun toggleFavoriteChannel(channel: Channel) {
        JarvisLog.i("UI toggleFavorite id=${channel.id}")
        repo.toggleFavoriteChannel(channel)
    }

    fun toggleGroupHidden(kind: ChannelKind, group: String) {
        JarvisLog.i("UI toggleGroupHidden kind=${kind.name}")
        repo.toggleGroupHidden(kind, group)
    }

    fun setHiddenGroups(kind: ChannelKind, groups: List<String>) {
        JarvisLog.i("UI setHiddenGroups kind=${kind.name} count=${groups.size}")
        repo.setHiddenGroups(kind, groups)
    }

    fun toggleHiddenChannel(id: String) {
        val wasHidden = repo.isChannelHidden(id)
        JarvisLog.i("UI toggleHiddenChannel id=$id wasHidden=$wasHidden")
        repo.toggleHiddenChannel(id)
        if (wasHidden) {
            showToast(AppMessages.t("Channel restored", "Canal reactivat"))
        } else {
            showToast(
                AppMessages.t(
                    "Channel hidden. You can restore it from Hidden channels.",
                    "Canal ascuns. Îl poți reactiva din Canale ascunse.",
                ),
            )
        }
    }

    fun clearHiddenChannels() {
        JarvisLog.i("UI clearHiddenChannels")
        repo.clearHiddenChannels()
    }

    fun checkForUpdate() {
        checkForUpdateInternal(silent = false)
    }

    private fun checkForUpdateInternal(silent: Boolean) {
        val updater = updater ?: return
        val update = _ui.value.update
        if (update.checking || update.downloading) return
        _ui.update { state ->
            state.copy(
                update = state.update.copy(
                    checking = true,
                    error = null,
                    message = null,
                ),
            )
        }
        viewModelScope.launch {
            val result = updater.checkForUpdate()
            result.onSuccess { info ->
                val needsPermission = info != null && !updater.canInstallPackages()
                _ui.update { state ->
                    state.copy(
                        update = state.update.copy(
                            checking = false,
                            info = info,
                            needsInstallPermission = needsPermission,
                            error = null,
                            message = if (info == null && !silent) {
                                AppMessages.t("You already have the latest version.", "Ai deja ultima versiune.")
                            } else {
                                null
                            },
                        ),
                    )
                }
                JarvisLog.i(
                    "UI update check available=${info != null} latest=${info?.versionCode ?: 0}"
                )
            }.onFailure { error ->
                _ui.update { state ->
                    state.copy(
                        update = state.update.copy(
                            checking = false,
                            error = if (silent) {
                                null
                            } else {
                                error.message ?: AppMessages.t("Checking for updates failed.", "Verificarea actualizărilor a eșuat.")
                            },
                        ),
                    )
                }
                JarvisLog.e("UI update check failed", error)
            }
        }
    }

    fun downloadAndInstallUpdate() {
        val updater = updater ?: return
        val update = _ui.value.update
        val info = update.info ?: return
        if (update.checking || update.downloading) return
        if (!updater.canInstallPackages()) {
            _ui.update { state ->
                state.copy(
                    update = state.update.copy(
                        needsInstallPermission = true,
                        error = null,
                        message = AppMessages.t(
                            "Allow installing unknown apps for JARVIS, then press UPDATE again.",
                            "Permite instalarea aplicațiilor necunoscute pentru JARVIS, " +
                                "apoi apasă din nou ACTUALIZEAZĂ.",
                        ),
                    ),
                )
            }
            updater.openInstallPermissionSettings()
            return
        }
        val cached = downloadedUpdate
        if (cached != null && cached.first == info.versionCode && cached.second.exists()) {
            _ui.update { state ->
                state.copy(
                    update = state.update.copy(
                        needsInstallPermission = false,
                        error = null,
                    ),
                )
            }
            viewModelScope.launch {
                installDownloadedUpdate(updater, info, cached.second)
            }
            return
        }
        _ui.update { state ->
            state.copy(
                update = state.update.copy(
                    downloading = true,
                    progress = 0,
                    needsInstallPermission = false,
                    error = null,
                    message = null,
                ),
            )
        }
        JarvisLog.i("UI update download requested version=${info.versionCode}")
        viewModelScope.launch {
            val result = updater.downloadUpdate(info) { percent ->
                _ui.update { state ->
                    state.copy(
                        update = state.update.copy(progress = percent.coerceIn(0, 100)),
                    )
                }
            }
            result.onSuccess { file ->
                downloadedUpdate = info.versionCode to file
                _ui.update { state ->
                    state.copy(
                        update = state.update.copy(
                            downloading = false,
                            progress = 100,
                        ),
                    )
                }
                installDownloadedUpdate(updater, info, file)
            }.onFailure { error ->
                _ui.update { state ->
                    state.copy(
                        update = state.update.copy(
                            downloading = false,
                            error = error.message ?: AppMessages.t("Downloading the update failed.", "Descărcarea actualizării a eșuat."),
                        ),
                    )
                }
                JarvisLog.e("UI update download failed", error)
            }
        }
    }

    private suspend fun installDownloadedUpdate(updater: AppUpdater, info: UpdateInfo, file: File) {
        val installResult = withContext(Dispatchers.IO) {
            updater.installUpdate(file, info.versionCode)
        }
        installResult.onSuccess {
            _ui.update { state ->
                state.copy(
                    update = state.update.copy(
                        message = AppMessages.t("The Android installer has been opened. Confirm the update.", "Instalatorul Android a fost deschis. Confirmă actualizarea."),
                        error = null,
                        needsInstallPermission = false,
                    ),
                )
            }
            JarvisLog.i("UI update install requested version=${info.versionCode}")
        }.onFailure { error ->
            val needsPermission =
                error is InstallPermissionRequiredException || !updater.canInstallPackages()
            if (needsPermission) {
                _ui.update { state ->
                    state.copy(
                        update = state.update.copy(
                            needsInstallPermission = true,
                            error = null,
                            message = AppMessages.t(
                                "Allow installing unknown apps for JARVIS, then press UPDATE again.",
                                "Permite instalarea aplicațiilor necunoscute pentru JARVIS, " +
                                    "apoi apasă din nou ACTUALIZEAZĂ.",
                            ),
                        ),
                    )
                }
                updater.openInstallPermissionSettings()
            } else {
                _ui.update { state ->
                    state.copy(
                        update = state.update.copy(
                            error = error.message ?: AppMessages.t("Installing the update failed.", "Instalarea actualizării a eșuat."),
                        ),
                    )
                }
            }
            JarvisLog.e("UI update install failed", error)
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val previous = _ui.value.settings
        val updated = transform(previous)
        if (updated == previous) return
        if (updated.userAgent != previous.userAgent) {
            UserAgentConfig.update(updated.userAgent)
        }
        _ui.update { state ->
            state.copy(
                settings = updated,
                source = filterParental(lastRepoState, updated),
                activeProviderChannels = filterParentalProviders(rawProviderChannels, updated),
                secondaryProviderChannels = filterParentalProviders(rawSecondaryProviderChannels, updated),
                epg = state.epg.copy(shiftMs = EpgShift.shiftMs(updated.epgShiftMinutes)),
            )
        }
        settingsStore?.save(updated)
        if (updated.epgChannelMap != previous.epgChannelMap) {
            val repoState = repo.state.value
            epg?.prepare(repoState.source, repoState.channels, updated.epgChannelMap)
        }
        if (
            updated.secondaryCacheSelectionManual != previous.secondaryCacheSelectionManual ||
            updated.secondaryCacheSlot1Id != previous.secondaryCacheSlot1Id ||
            updated.secondaryCacheSlot2Id != previous.secondaryCacheSlot2Id
        ) {
            scheduleProviderChannelsRefresh()
        }
        JarvisLog.i(
            "UI settings updated buffer=${updated.bufferMs} aspect=${updated.aspectMode} " +
                "userAgent=${updated.userAgent} display=${updated.displayMode} " +
                "autoplay=${updated.autoplayNext} reconnect=${updated.autoReconnect} " +
                "parental=${updated.parentalLockEnabled} reminders=${updated.reminders.size} " +
                "groups=live:${updated.liveGroup.ifBlank { "-" }} " +
                "movies:${updated.moviesGroup.ifBlank { "-" }} " +
                "series:${updated.seriesGroup.ifBlank { "-" }}"
        )
    }

    fun switchProfile(profileId: String) {
        val manager = profiles ?: return
        if (manager.activeProfileId() == profileId) return
        if (!manager.switchTo(profileId)) return
        applyProfileChange(manager)
    }

    fun verifyProfilePin(profileId: String, pin: String): Boolean =
        profiles?.verifyPin(profileId, pin) == true

    /** Unlocks the protected profile active at app startup; keeps pending deep links until unlocked. */
    fun unlockActiveProfile(pin: String): Boolean {
        val manager = profiles
        if (manager == null) {
            _ui.update { it.copy(profileLocked = false) }
            return true
        }
        val active = manager.activeProfileId()
        if (!manager.verifyPin(active, pin)) return false
        _ui.update { it.copy(profileLocked = false) }
        JarvisLog.i("UI profile unlocked id=$active")
        tryProcessPendingChannelOpen()
        return true
    }

    /** Switches profiles only after verifying the target profile PIN when one is set. */
    fun switchProfileWithPin(profileId: String, pin: String): Boolean {
        val manager = profiles ?: return false
        if (manager.profiles().none { it.id == profileId }) return false
        if (manager.isProtected(profileId) && !manager.verifyPin(profileId, pin)) return false
        if (manager.activeProfileId() == profileId) return true
        if (!manager.switchTo(profileId)) return false
        applyProfileChange(manager)
        return true
    }

    fun setProfilePin(profileId: String, pin: String?): Boolean {
        val manager = profiles ?: return false
        val updated = manager.setPin(profileId, pin)
        if (!updated) return false
        val cleared = pin.isNullOrBlank()
        _ui.update { it.copy(profiles = manager.profiles()) }
        JarvisLog.i("UI profile pin ${if (cleared) "cleared" else "set"} id=$profileId")
        showToast(
            if (cleared) {
                AppMessages.t("Profile PIN removed.", "PIN-ul profilului a fost eliminat.")
            } else {
                AppMessages.t("Profile PIN set.", "PIN-ul profilului a fost setat.")
            },
        )
        return true
    }

    fun addProfile(name: String) {
        val manager = profiles ?: return
        manager.addProfile(name).onSuccess { profile ->
            manager.switchTo(profile.id)
            applyProfileChange(manager)
        }.onFailure {
            showToast(
                AppMessages.t(
                    "Profile could not be created. Use a unique name (max. 32 characters).",
                    "Profilul nu a putut fi creat. Folosește un nume unic (max. 32 de caractere).",
                ),
            )
        }
    }

    fun renameProfile(profileId: String, name: String) {
        val manager = profiles ?: return
        manager.renameProfile(profileId, name).onSuccess {
            _ui.update {
                it.copy(
                    profiles = manager.profiles(),
                    activeProfileId = manager.activeProfileId(),
                )
            }
            showToast(AppMessages.t("Profile renamed.", "Profil redenumit."))
        }.onFailure {
            showToast(
                AppMessages.t(
                    "Profile could not be renamed. Use a unique name (max. 32 characters).",
                    "Profilul nu a putut fi redenumit. Folosește un nume unic (max. 32 de caractere).",
                ),
            )
        }
    }

    fun deleteProfile(profileId: String) {
        val manager = profiles ?: return
        val wasActive = manager.activeProfileId() == profileId
        manager.deleteProfile(profileId).onSuccess {
            if (wasActive) {
                applyProfileChange(manager)
            } else {
                _ui.update {
                    it.copy(
                        profiles = manager.profiles(),
                        activeProfileId = manager.activeProfileId(),
                    )
                }
            }
            showToast(AppMessages.t("Profile deleted.", "Profil șters."))
        }.onFailure {
            showToast(
                AppMessages.t(
                    "The default profile cannot be deleted.",
                    "Profilul implicit nu poate fi șters.",
                ),
            )
        }
    }

    private fun applyProfileChange(manager: ProfileManager) {
        viewModelScope.launch {
            profileSwitchMutex.withLock {
                val loadedSettings = settingsStore?.load() ?: AppSettings()
                UserAgentConfig.update(loadedSettings.userAgent)
                epg?.prepare(null, emptyList(), loadedSettings.epgChannelMap)
                _ui.update { state ->
                    state.copy(
                        settings = loadedSettings,
                        profiles = manager.profiles(),
                        activeProfileId = manager.activeProfileId(),
                        profileLocked = false,
                        lastPlaybackError = null,
                        source = SourceState(loading = true),
                        activeListId = null,
                        activeChannel = null,
                        multiScreenTarget = null,
                        activeSeries = null,
                        activeSeriesEpisodes = emptyList(),
                        resolvedCategories = emptyList(),
                        activeProviderChannels = emptyList(),
                        secondaryProviderChannels = emptyList(),
                        epg = EpgState(),
                    )
                }
                repo.hydrate()
                migrateSettingsForCurrentProvider()
                scheduleCategoriesRefresh()
                scheduleProviderChannelsRefresh()
                JarvisLog.i("UI profile switched id=${manager.activeProfileId()}")
            }
        }
    }

    fun setPhoneRemoteHandler(handler: ((PhoneRemoteAction) -> Unit)?) {
        phoneRemoteHandler = handler
    }
    fun setPhoneRemoteTextHandler(handler: ((String) -> Unit)?) {
        phoneRemoteTextHandler = handler
    }

    fun startPhoneRemote() {
        if (phoneRemoteServer != null || _ui.value.phoneRemoteStarting) return
        phoneRemoteGeneration += 1
        val generation = phoneRemoteGeneration
        _ui.update { it.copy(phoneRemoteStarting = true) }
        viewModelScope.launch {
            val server = PhoneRemoteServer(
                settingsExport = { exportSettingsForLan() },
                onImportSettings = { raw ->
                    importSettingsFromLan(raw).exceptionOrNull()?.message
                },
                onAction = { action ->
                    phoneRemoteHandler?.invoke(action)
                },
                onText = { text ->
                    phoneRemoteTextHandler?.invoke(text)
                },
            )
            val session = withContext(Dispatchers.IO) { server.start() }
            if (generation != phoneRemoteGeneration) {
                server.stop()
                return@launch
            }
            if (session == null) {
                _ui.update { it.copy(phoneRemoteStarting = false, phoneRemote = null) }
                showToast(
                    AppMessages.t(
                        "No Wi-Fi/LAN address found. Connect the TV to the same network as the phone and try again.",
                        "Nu a fost găsită o adresă Wi-Fi/LAN. Conectează TV-ul la aceeași rețea ca telefonul și încearcă din nou.",
                    ),
                )
            } else {
                phoneRemoteServer = server
                _ui.update { it.copy(phoneRemoteStarting = false, phoneRemote = session) }
                JarvisLog.i("UI phone remote started port=${session.port}")
            }
        }
    }

    fun stopPhoneRemote() {
        phoneRemoteGeneration += 1
        val server = phoneRemoteServer
        phoneRemoteServer = null
        if (server != null) runCatching { server.stop() }
        val hadSession = _ui.value.phoneRemote != null || _ui.value.phoneRemoteStarting
        _ui.update { it.copy(phoneRemote = null, phoneRemoteStarting = false) }
        if (hadSession) JarvisLog.i("UI phone remote stopped")
    }

    fun exportSettingsForLan(): String = SettingsTransferCodec.export(_ui.value.settings)

    fun importSettingsFromLan(raw: String): Result<Unit> {
        val imported = SettingsTransferCodec.import(raw)
        if (imported.isFailure) {
            return Result.failure(imported.exceptionOrNull() ?: IllegalArgumentException("Invalid settings file"))
        }
        val portable = imported.getOrThrow()
        val current = _ui.value.settings
        val merged = portable.copy(
            parentalLockEnabled = current.parentalLockEnabled,
            parentalPinHash = current.parentalPinHash,
            reminders = current.reminders,
            epgChannelMap = current.epgChannelMap,
            groupSelections = current.groupSelections,
            lastPlaylistRefreshByList = current.lastPlaylistRefreshByList,
            lastEpgRefreshBySource = current.lastEpgRefreshBySource,
            lastPlaylistRefreshAtMs = current.lastPlaylistRefreshAtMs,
            lastEpgRefreshAtMs = current.lastEpgRefreshAtMs,
        )
        updateSettings { merged }
        showToast(AppMessages.t("Settings received from phone.", "Setări primite de pe telefon."))
        return Result.success(Unit)
    }

    override fun onCleared() {
        stopPhoneRemote()
        super.onCleared()
    }

    fun refreshSavedSubtitlesCount() {
        val count = subtitleCache?.list()?.size ?: 0
        _ui.update { state ->
            if (state.savedSubtitlesCount == count) state else state.copy(savedSubtitlesCount = count)
        }
    }

    fun clearSavedSubtitles() {
        val cache = subtitleCache
        val removed = cache?.list()?.size ?: 0
        cache?.clear()
        refreshSavedSubtitlesCount()
        if (removed > 0) {
            showToast(AppMessages.t("Saved subtitles deleted.", "Subtitrările salvate au fost șterse."))
        } else {
            showToast(AppMessages.t("No saved subtitles.", "Nu sunt subtitrări salvate."))
        }
    }

    private fun filterParental(sourceState: SourceState, settings: AppSettings): SourceState {
        if (!settings.parentalLockEnabled) return sourceState
        val visible = sourceState.channels.filterNot { ParentalControl.isAdultChannel(it) }
        return if (visible.size == sourceState.channels.size) {
            sourceState
        } else {
            sourceState.copy(channels = visible)
        }
    }

    fun consumeToast() {
        _ui.update { it.copy(draft = it.draft.copy(toast = null)) }
    }

    fun playChannel(channel: Channel) {
        if (_ui.value.profileLocked) {
            JarvisLog.w("UI playChannel blocked: profile locked")
            return
        }
        JarvisLog.i(
            "UI playChannel id=${channel.id} kind=${channel.kind} name=${channel.name.take(80)} " +
                "stalking=${channel.stalker} hasUrl=${channel.url.isNotBlank()} hasCmd=${!channel.cmd.isNullOrBlank()}"
        )
        _ui.update {
            it.copy(
                activeChannel = channel,
                multiScreenTarget = null,
                activeListId = repo.state.value.currentListId,
            )
        }
        repo.recordWatch(channel)
    }

    fun startMultiScreen(secondary: PlaybackTarget) {
        if (_ui.value.profileLocked) return
        val primaryChannel = _ui.value.activeChannel
        if (primaryChannel == null) {
            showToast(AppMessages.t("Open a live channel first.", "Deschide mai întâi un canal live."))
            return
        }
        if (primaryChannel.kind != ChannelKind.LIVE || secondary.channel.kind != ChannelKind.LIVE) {
            showToast(
                AppMessages.t(
                    "Multi-screen works only with live channels.",
                    "Multi-screen funcționează doar cu canale live.",
                ),
            )
            return
        }
        val currentListId = repo.state.value.currentListId
        val primaryTarget = PlaybackTarget(currentListId, primaryChannel)
        if (!MultiScreenModels.isValidPair(primaryTarget, secondary)) {
            showToast(AppMessages.t("Choose a different channel.", "Alege un alt canal."))
            return
        }
        val targetListId = secondary.listId
        if (targetListId != null && targetListId != currentListId &&
            repo.state.value.savedLists.none { it.id == targetListId }
        ) {
            showToast(
                AppMessages.t(
                    "The channel provider is no longer available.",
                    "Providerul canalului nu mai este disponibil.",
                ),
            )
            return
        }
        val settings = _ui.value.settings
        if (settings.parentalLockEnabled && ParentalControl.isAdultChannel(secondary.channel)) {
            showToast(
                AppMessages.t(
                    "This channel is locked by parental control.",
                    "Acest canal este blocat de controlul parental.",
                ),
            )
            return
        }
        _ui.update { it.copy(multiScreenTarget = secondary) }
        repo.recordWatch(secondary.channel, targetListId ?: currentListId)
        JarvisLog.i(
            "UI startMultiScreen primary=${primaryChannel.id} primaryList=${currentListId ?: "none"} " +
                "secondary=${secondary.channel.id} secondaryList=${targetListId ?: "current"}"
        )
    }

    fun stopMultiScreen() {
        if (_ui.value.multiScreenTarget == null) return
        JarvisLog.i("UI stopMultiScreen")
        _ui.update { it.copy(multiScreenTarget = null) }
    }

    /**
     * Changes the channel of the active multi-screen pane with D-pad up/down, cycling
     * through the live visible channels of the pane's own provider. The provider is not
     * switched and the other pane keeps playing.
     */
    fun stepMultiScreenChannel(pane: MultiScreenPane, delta: Int) {
        if (delta == 0 || _ui.value.profileLocked) return
        val state = _ui.value
        val primaryChannel = state.activeChannel ?: return
        val secondaryTarget = state.multiScreenTarget ?: return
        val primaryTarget = PlaybackTarget(state.activeListId, primaryChannel)
        val target = if (pane == MultiScreenPane.PRIMARY) primaryTarget else secondaryTarget
        val other = if (pane == MultiScreenPane.PRIMARY) secondaryTarget else primaryTarget
        val provider = providerChannelsForMultiScreenPane(state, target.listId) ?: return
        val channels = MultiScreenModels.zapChannels(
            channels = provider.channels,
            hiddenChannelIds = provider.hiddenChannelIds,
            hiddenLiveGroups = provider.hiddenLiveGroups,
        )
        val next = MultiScreenModels.nextZapTarget(target, channels, other, delta) ?: return
        if (pane == MultiScreenPane.PRIMARY) {
            _ui.update { it.copy(activeChannel = next.channel) }
            repo.recordWatch(next.channel, next.listId)
        } else {
            _ui.update { it.copy(multiScreenTarget = next) }
            repo.recordWatch(next.channel, next.listId)
        }
        JarvisLog.i(
            "UI multiZap pane=$pane delta=$delta from=${target.channel.id} " +
                "to=${next.channel.id} list=${next.listId ?: "current"}"
        )
    }

    private fun providerChannelsForMultiScreenPane(
        state: JarvisUiState,
        listId: String?,
    ): ActiveProviderChannels? {
        val currentId = repo.state.value.currentListId
        val resolvedId = listId ?: currentId ?: return null
        if (resolvedId == currentId || resolvedId == state.activeListId) {
            if (state.source.source == null && state.source.channels.isEmpty()) return null
            val name = state.source.savedLists
                .firstOrNull { it.id == resolvedId }
                ?.name
                ?.takeIf { it.isNotBlank() }
                ?: state.activeProviderChannels
                    .firstOrNull { it.listId == resolvedId }
                    ?.providerName
                ?: ""
            return ActiveProviderChannels(
                listId = resolvedId,
                providerName = name,
                channels = state.source.channels,
                hiddenChannelIds = state.source.hiddenChannelIds,
                hiddenLiveGroups = state.source.hiddenGroups.live
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .toSet(),
                favorites = state.source.favorites,
            )
        }
        return state.secondaryProviderChannels.firstOrNull { it.listId == resolvedId }
            ?: state.activeProviderChannels.firstOrNull { it.listId == resolvedId }
    }

    fun reportPlaybackFailure(channel: Channel, reason: String) {
        val text = reason.trim()
        if (text.isEmpty()) return
        val failure = PlaybackFailure(
            channelName = channel.name.take(120),
            reason = text.replace('\n', ' ').take(300),
            timestampMs = System.currentTimeMillis(),
        )
        _ui.update { state ->
            state.copy(lastPlaybackError = failure)
        }
        JarvisLog.w("UI playback failure channel=${channel.id} reason=${text.take(120)}")
    }

    /** Handles `jarvis://watch?channel=...&list=...` deep links (cold and warm start). */
    fun openDeepLink(raw: String?) {
        val request = JarvisDeepLink.parse(raw)
        if (request == null) {
            JarvisLog.w("UI deep link ignored")
            return
        }
        requestOpenChannel(request.channelId, request.listId)
    }

    /** Handles reminder notification taps and auto-switch broadcasts. */
    fun openReminderChannel(channelId: String, listId: String?) {
        requestOpenChannel(channelId, listId)
    }

    private fun requestOpenChannel(channelId: String, listId: String?) {
        val wanted = channelId.trim()
        if (wanted.isEmpty()) return
        pendingChannelOpen = PendingChannelOpen(wanted, listId?.trim()?.takeIf { it.isNotEmpty() })
        tryProcessPendingChannelOpen()
    }

    private fun bumpPlayRequest() {
        _ui.update { state ->
            val next = maxOf(System.currentTimeMillis(), state.playRequestNonce + 1L)
            state.copy(playRequestNonce = next)
        }
    }

    private fun tryProcessPendingChannelOpen() {
        if (!_ui.value.source.hydrated || _ui.value.profileLocked) return
        val request = pendingChannelOpen ?: return
        if (channelOpenInFlight) return
        pendingChannelOpen = null
        channelOpenInFlight = true
        viewModelScope.launch {
            try {
                channelOpenMutex.withLock {
                    val settings = _ui.value.settings
                    val resolved = repo.findChannel(request.channelId, request.listId) { channel ->
                        settings.parentalLockEnabled && ParentalControl.isAdultChannel(channel)
                    }
                    if (resolved != null) {
                        if (settings.parentalLockEnabled && ParentalControl.isAdultChannel(resolved.channel)) {
                            JarvisLog.w("UI openChannel blocked by parental lock id=${resolved.channel.id}")
                            showToast(
                                AppMessages.t(
                                    "This channel is locked by parental control.",
                                    "Acest canal este blocat de controlul parental.",
                                ),
                            )
                        } else {
                            JarvisLog.i("UI openChannel resolved id=${resolved.channel.id} list=${resolved.listId}")
                            playChannel(resolved.channel)
                            bumpPlayRequest()
                        }
                    } else {
                        JarvisLog.w("UI openChannel not found id=${request.channelId}")
                        showToast(
                            AppMessages.t(
                                "Channel not found.",
                                "Canalul nu a fost găsit.",
                            ),
                        )
                    }
                }
            } finally {
                channelOpenInFlight = false
                if (pendingChannelOpen != null && _ui.value.source.hydrated && !_ui.value.profileLocked) {
                    tryProcessPendingChannelOpen()
                }
            }
        }
    }

    suspend fun createCategory(name: String, initialRef: ChannelRef? = null): Result<Unit> {
        val result = repo.createCategory(name, initialRef)
        result.onSuccess {
            showToast(AppMessages.t("Category created", "Categorie creată"))
        }.onFailure { error ->
            JarvisLog.e("UI createCategory failed", error)
            showToast(error.message ?: AppMessages.t("The category could not be created.", "Categoria nu a putut fi creată."))
        }
        return result
    }

    suspend fun renameCategory(id: String, newName: String): Result<Unit> {
        val result = repo.renameCategory(id, newName)
        result.onSuccess {
            showToast(AppMessages.t("Category renamed", "Categorie redenumită"))
        }.onFailure { error ->
            JarvisLog.e("UI renameCategory failed", error)
            showToast(error.message ?: AppMessages.t("The category could not be renamed.", "Categoria nu a putut fi redenumită."))
        }
        return result
    }

    suspend fun deleteCategory(id: String): Result<Unit> {
        val result = repo.deleteCategory(id)
        result.onSuccess {
            showToast(AppMessages.t("Category deleted", "Categorie ștearsă"))
        }.onFailure { error ->
            JarvisLog.e("UI deleteCategory failed", error)
            showToast(error.message ?: AppMessages.t("The category could not be deleted.", "Categoria nu a putut fi ștearsă."))
        }
        return result
    }

    fun toggleChannelInCategory(categoryId: String, listId: String, channelId: String) {
        val categoryName = _ui.value.resolvedCategories.firstOrNull { it.id == categoryId }?.name
            ?: repo.state.value.customCategories.firstOrNull { it.id == categoryId }?.name
            ?: ""
        viewModelScope.launch {
            repo.toggleCategoryMembership(categoryId, listId, channelId).onSuccess { added ->
                if (added) {
                    showToast(AppMessages.t("Added to “$categoryName”", "Adăugat în „$categoryName”"))
                } else {
                    showToast(AppMessages.t("Removed from “$categoryName”", "Scos din „$categoryName”"))
                }
            }.onFailure { error ->
                JarvisLog.e("UI toggleChannelInCategory failed", error)
                showToast(error.message ?: AppMessages.t("The category could not be updated.", "Categoria nu a putut fi actualizată."))
            }
        }
    }

    fun removeChannelFromCategory(categoryId: String, listId: String, channelId: String) {
        viewModelScope.launch {
            repo.removeFromCategory(categoryId, listId, channelId).onSuccess {
                showToast(AppMessages.t("Removed from category", "Scos din categorie"))
            }.onFailure { error ->
                JarvisLog.e("UI removeChannelFromCategory failed", error)
                showToast(error.message ?: AppMessages.t("The category could not be updated.", "Categoria nu a putut fi actualizată."))
            }
        }
    }

    private suspend fun switchProviderForPlayback(listId: String): Boolean {
        if (repo.state.value.currentListId == listId) return true
        val result = repo.selectProvider(listId)
        if (result.isFailure) {
            val error = result.exceptionOrNull()
            JarvisLog.e("UI switchProviderForPlayback failed id=$listId", error)
            showToast(
                error?.message ?: AppMessages.t(
                    "The provider could not be activated.",
                    "Providerul nu a putut fi activat.",
                ),
            )
            return false
        }
        _ui.update { it.copy(activeListId = listId) }
        maybeAutoRefresh()
        return true
    }

    fun playTarget(target: PlaybackTarget, onStarted: () -> Unit = {}) {
        val listId = target.listId
        if (listId == null || repo.state.value.currentListId == listId) {
            playChannel(target.channel)
            onStarted()
            return
        }
        viewModelScope.launch {
            providerSwitchMutex.withLock {
                if (switchProviderForPlayback(listId)) {
                    playChannel(target.channel)
                    onStarted()
                }
            }
        }
    }

    fun playCategoryEntry(entry: ResolvedCategoryEntry, onStarted: () -> Unit = {}) {
        val channel = entry.channel
        if (channel == null) {
            showToast(AppMessages.t("This channel is no longer available.", "Acest canal nu mai este disponibil."))
            return
        }
        if (!entry.providerActive) {
            showToast(
                AppMessages.t(
                    "The provider for this channel is deactivated.",
                    "Providerul acestui canal este dezactivat.",
                ),
            )
            return
        }
        viewModelScope.launch {
            providerSwitchMutex.withLock {
                if (switchProviderForPlayback(entry.listId)) {
                    playChannel(channel)
                    onStarted()
                }
            }
        }
    }

    fun withProvider(listId: String?, onReady: () -> Unit) {
        if (listId == null || repo.state.value.currentListId == listId) {
            onReady()
            return
        }
        viewModelScope.launch {
            providerSwitchMutex.withLock {
                if (switchProviderForPlayback(listId)) {
                    onReady()
                }
            }
        }
    }

    fun ensureEpg(channel: Channel? = null) {
        epg?.request(channel)
    }

    fun setEpgOverride(channelId: String, epgId: String?) {
        val sourceId = repo.state.value.source?.sourceId
        updateSettings { it.withEpgOverride(sourceId, channelId, epgId) }
        showToast(
            if (epgId.isNullOrBlank()) {
                AppMessages.t("EPG mapping cleared.", "Maparea EPG a fost ștearsă.")
            } else {
                AppMessages.t("EPG mapping saved.", "Maparea EPG a fost salvată.")
            },
        )
    }

    fun toggleReminder(channel: Channel, program: EpgProgram) {
        if (program.startMs <= System.currentTimeMillis()) {
            showToast(AppMessages.t("This program has already started.", "Această emisiune a început deja."))
            return
        }
        val listId = repo.state.value.currentListId
        val reminder = EpgReminder(
            id = EpgReminder.idFor(listId, channel.id, program.startMs),
            channelId = channel.id,
            channelName = channel.name,
            programTitle = program.title,
            startMs = program.startMs,
            listId = listId,
        )
        val hadReminder = _ui.value.settings.hasReminder(listId, channel.id, program.startMs)
        updateSettings { it.withReminder(reminder) }
        showToast(
            if (hadReminder) {
                AppMessages.t("Reminder removed.", "Memento șters.")
            } else {
                AppMessages.t("Reminder set.", "Memento setat.")
            },
        )
    }

    fun refreshPlaylist(silent: Boolean = false) {
        if (_ui.value.refreshingPlaylist) {
            if (silent) pendingSilentRefresh = true
            return
        }
        if (_ui.value.source.source == null) {
            if (!silent) showToast(AppMessages.t("There is no active playlist.", "Nu există o listă activă."))
            return
        }
        JarvisLog.i("UI refreshPlaylist start silent=$silent")
        _ui.update { it.copy(refreshingPlaylist = true) }
        val capturedListId = repo.state.value.currentListId
        viewModelScope.launch {
            val result = if (silent) {
                repo.refreshActiveInBackground(capturedListId)
            } else {
                repo.refreshActive()
            }
            val now = System.currentTimeMillis()
            _ui.update { it.copy(refreshingPlaylist = false) }
            result.onSuccess {
                updateSettings { settings ->
                    if (capturedListId != null) {
                        settings.copy(
                            lastPlaylistRefreshByList = settings.lastPlaylistRefreshByList +
                                (capturedListId to now),
                        )
                    } else {
                        settings.copy(lastPlaylistRefreshAtMs = now)
                    }
                }
                if (!silent) showToast(AppMessages.t("Playlist updated.", "Lista a fost actualizată."))
            }.onFailure { error ->
                if (!silent) {
                    showToast(
                        error.message ?: AppMessages.t("Playlist update failed.", "Actualizarea listei a eșuat."),
                    )
                }
            }
            if (pendingSilentRefresh) {
                pendingSilentRefresh = false
                maybeAutoRefresh()
            }
        }
    }

    fun refreshEpg() {
        val controller = epg ?: return
        if (_ui.value.refreshingEpg) return
        val source = repo.state.value.source
        if (source == null) {
            showToast(AppMessages.t("There is no active playlist.", "Nu există o listă activă."))
            return
        }
        JarvisLog.i("UI refreshEpg start")
        _ui.update { it.copy(refreshingEpg = true) }
        viewModelScope.launch {
            val job = controller.refresh()
            if (job != null) runCatching { job.join() }
            val now = System.currentTimeMillis()
            _ui.update { it.copy(refreshingEpg = false) }
            val sourceId = repo.state.value.source?.sourceId
            val refreshed = job != null && controller.state.value.status == EpgStatus.READY
            if (refreshed) {
                updateSettings { settings ->
                    if (sourceId != null) {
                        settings.copy(
                            lastEpgRefreshBySource = settings.lastEpgRefreshBySource + (sourceId to now),
                        )
                    } else {
                        settings.copy(lastEpgRefreshAtMs = now)
                    }
                }
                showToast(AppMessages.t("EPG refreshed.", "EPG a fost actualizat."))
            } else {
                showToast(AppMessages.t("EPG refresh failed.", "Actualizarea EPG a eșuat."))
            }
        }
    }

    suspend fun createBackup(passphrase: String): Result<ByteArray> {
        _ui.update { it.copy(backupBusy = true) }
        return try {
            val payload = repo.buildBackup(_ui.value.settings)
            val bytes = withContext(Dispatchers.Default) {
                BackupCodec.encode(payload, passphrase)
            }
            JarvisLog.i("UI backup created bytes=${bytes.size}")
            Result.success(bytes)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            JarvisLog.e("UI backup create failed", error)
            Result.failure(error)
        } finally {
            _ui.update { it.copy(backupBusy = false) }
        }
    }

    suspend fun restoreBackup(bytes: ByteArray, passphrase: String): Result<Unit> {
        _ui.update { it.copy(backupBusy = true) }
        return try {
            val payload = withContext(Dispatchers.Default) {
                BackupCodec.decode(bytes, passphrase)
            }
            val result = withContext(NonCancellable) { repo.restoreBackup(payload) }
            result.onSuccess {
                val restoredSettings = payload.settings
                if (restoredSettings != null) {
                    updateSettings { restoredSettings }
                    migrateSettingsForCurrentProvider()
                } else {
                    migrateSettingsForCurrentProvider()
                }
                JarvisLog.i("UI backup restored")
            }
            result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            JarvisLog.e("UI backup restore failed", error)
            Result.failure(error)
        } finally {
            _ui.update { it.copy(backupBusy = false) }
        }
    }

    fun clearHistory() {
        JarvisLog.i("UI clearHistory")
        repo.clearHistory()
    }

    fun removeFromHistory(channelId: String) {
        JarvisLog.i("UI removeFromHistory id=$channelId")
        repo.removeFromHistory(channelId)
    }

    fun playbackPosition(channelId: String): Long = repo.playbackPosition(channelId)

    fun savePlaybackPosition(channelId: String, positionMs: Long, durationMs: Long = 0L) {
        repo.recordPlaybackPosition(channelId, positionMs, durationMs)
    }

    fun clearPlaybackPosition(channelId: String) {
        repo.clearPlaybackPosition(channelId)
    }

    suspend fun resolveStream(channel: Channel, listId: String? = null): String {
        JarvisLog.i("UI resolveStream id=${channel.id} list=${listId ?: "current"} kind=${channel.kind}")
        return repo.resolveStream(channel, listId)
    }

    suspend fun loadEpisodes(series: Channel): Result<List<SeriesEpisode>> {
        JarvisLog.i("UI loadEpisodes series=${series.id}")
        return try {
            val episodes = repo.loadEpisodes(series)
            _ui.update { it.copy(activeSeriesEpisodes = episodes) }
            Result.success(episodes)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            JarvisLog.w("UI loadEpisodes failed: ${error.message}")
            Result.failure(error)
        }
    }

    fun consumeOmdbStatus() {
        if (_ui.value.omdb.status == null) return
        _ui.update { it.copy(omdb = it.omdb.copy(status = null)) }
    }

    fun connectOmdb(rawKey: String) {
        val repo = omdb ?: return
        if (_ui.value.omdb.busy) return
        _ui.update { it.copy(omdb = OmdbUiState(connected = it.omdb.connected, busy = true)) }
        viewModelScope.launch {
            val result = repo.connect(rawKey)
            JarvisLog.i("UI OMDB connect result=$result")
            _ui.update {
                it.copy(
                    omdb = OmdbUiState(
                        connected = repo.isConnected(),
                        busy = false,
                        status = result,
                    ),
                )
            }
        }
    }

    fun disconnectOmdb() {
        val repo = omdb ?: return
        repo.disconnect()
        JarvisLog.i("UI OMDB disconnected")
        _ui.update { it.copy(omdb = OmdbUiState(connected = false)) }
    }

    suspend fun loadOmdbMetadata(channel: Channel): OmdbMetadata? {
        val repository = omdb ?: return null
        return repository.metadataFor(repo.resolveChannelYear(channel))
    }

    suspend fun resolveHistoryEpisode(entry: WatchHistoryEntry): Channel? {
        JarvisLog.i("UI resolveHistoryEpisode id=${entry.channelId}")
        return try {
            val resolved = repo.resolveHistoryEpisodeWithEpisodes(entry)
            if (resolved != null && resolved.episodes.isNotEmpty()) {
                _ui.update { it.copy(activeSeriesEpisodes = resolved.episodes) }
            }
            resolved?.channel
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            JarvisLog.w("UI resolveHistoryEpisode failed: ${error.message}")
            null
        }
    }

    fun openSeries(series: Channel) {
        JarvisLog.i(
            "UI openSeries id=${series.id} name=${series.name.take(80)} seriesId=${series.seriesId}"
        )
        _ui.update { it.copy(activeSeries = series, activeSeriesEpisodes = emptyList()) }
    }

    fun streamHeaders(channel: Channel, listId: String? = null): Map<String, String> =
        repo.streamHeaders(channel, listId)

    private suspend fun restoreDraft() {
        val stored = repo.loadStoredDraft()
        val restored = if (stored != null) {
            DraftState(
                mode = stored.mode,
                m3uUrl = stored.m3uUrl,
                m3uMac = stored.m3uMac,
                epgUrl = stored.epgUrl,
                host = stored.host,
                username = stored.username,
                password = stored.password,
                portal = stored.portal,
                mac = stored.mac,
                listName = stored.listName,
            )
        } else {
            DraftState()
        }
        val hadPreHydrationEdits = touchedBeforeHydration.isNotEmpty()
        JarvisLog.i(
            "UI draft restore source=${if (stored != null) "stored" else "blank"} " +
                "preHydrationEdits=$hadPreHydrationEdits"
        )
        _ui.update { state ->
            val merged = mergeTouched(restored, state.draft)
            state.copy(
                draft = merged.copy(
                    toast = state.draft.toast,
                    formReady = true,
                ),
            )
        }
        touchedBeforeHydration.clear()
        if (hadPreHydrationEdits) scheduleDraftSave()
    }

    private fun mergeTouched(base: DraftState, edited: DraftState): DraftState {
        var merged = base
        if (DraftField.MODE in touchedBeforeHydration) merged = merged.copy(mode = edited.mode)
        if (DraftField.M3U_URL in touchedBeforeHydration) merged = merged.copy(m3uUrl = edited.m3uUrl)
        if (DraftField.M3U_MAC in touchedBeforeHydration) merged = merged.copy(m3uMac = edited.m3uMac)
        if (DraftField.EPG_URL in touchedBeforeHydration) merged = merged.copy(epgUrl = edited.epgUrl)
        if (DraftField.HOST in touchedBeforeHydration) merged = merged.copy(host = edited.host)
        if (DraftField.USERNAME in touchedBeforeHydration) merged = merged.copy(username = edited.username)
        if (DraftField.PASSWORD in touchedBeforeHydration) merged = merged.copy(password = edited.password)
        if (DraftField.PORTAL in touchedBeforeHydration) merged = merged.copy(portal = edited.portal)
        if (DraftField.MAC in touchedBeforeHydration) merged = merged.copy(mac = edited.mac)
        if (DraftField.LIST_NAME in touchedBeforeHydration) merged = merged.copy(listName = edited.listName)
        return merged
    }

    private fun updateDraft(transform: (DraftState) -> DraftState) {
        _ui.update { state ->
            state.copy(draft = transform(state.draft))
        }
        scheduleDraftSave()
    }

    private fun scheduleDraftSave() {
        if (!_ui.value.draft.formReady) return
        draftSaveJob?.cancel()
        draftSaveJob = viewModelScope.launch {
            delay(DEBOUNCE_MS)
            persistDraft(_ui.value.draft.toFormDraft())
        }
    }

    private suspend fun persistDraft(draft: FormDraft) {
        try {
            repo.saveDraft(draft)
            JarvisLog.i("UI draft saved mode=${draft.mode}")
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            JarvisLog.e("UI draft save failed mode=${draft.mode}", error)
        }
    }

    private fun showToast(message: String) {
        JarvisLog.i("UI toast ${JarvisLog.scrub(message)}")
        _ui.update { it.copy(draft = it.draft.copy(toast = message)) }
    }

    private fun logLoaded(draft: DraftState, label: String = "loaded") {
        val detail = when (draft.mode) {
            SourceMode.M3U_URL ->
                "url=${UrlSafety.maskUrl(draft.m3uUrl.trim())} mac=${UrlSafety.maskMac(draft.m3uMac.trim())}"

            SourceMode.XTREAM ->
                "host=${UrlSafety.maskUrl(draft.host.trim())} userSet=${draft.username.isNotBlank()} passSet=${draft.password.isNotBlank()}"

            SourceMode.STALKER ->
                "portal=${UrlSafety.maskUrl(draft.portal.trim())} mac=${UrlSafety.maskMac(draft.mac.trim())}"
        }
        JarvisLog.i("SOURCES $label mode=${draft.mode} $detail")
    }

    private fun DraftState.toFormDraft(): FormDraft = FormDraft(
        mode = mode,
        m3uUrl = m3uUrl,
        m3uMac = m3uMac,
        epgUrl = epgUrl,
        host = host,
        username = username,
        password = password,
        portal = portal,
        mac = mac,
        listName = listName,
    )

    private companion object {
        const val DEBOUNCE_MS = 300L
        val MAC_REGEX = Regex("^([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}$")
    }
}
