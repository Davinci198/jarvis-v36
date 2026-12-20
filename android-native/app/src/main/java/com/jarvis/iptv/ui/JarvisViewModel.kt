package com.jarvis.iptv.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.FormDraft
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.model.SourceMode
import com.jarvis.iptv.data.remote.UrlSafety
import com.jarvis.iptv.data.repository.SourceRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class JarvisViewModel(private val repo: SourceRepository) : ViewModel() {
    private enum class DraftField {
        MODE, M3U_URL, M3U_MAC, HOST, USERNAME, PASSWORD, PORTAL, MAC,
    }

    private val _ui = MutableStateFlow(JarvisUiState())
    val ui: StateFlow<JarvisUiState> = _ui.asStateFlow()

    private var draftSaveJob: Job? = null
    private val touchedBeforeHydration = mutableSetOf<DraftField>()

    init {
        viewModelScope.launch {
            repo.state.collect { sourceState ->
                _ui.update { it.copy(source = sourceState) }
            }
        }
        viewModelScope.launch {
            repo.hydrate()
            restoreDraft()
        }
    }

    fun onModeChange(mode: SourceMode) {
        markTouched(DraftField.MODE)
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

    private fun markTouched(field: DraftField) {
        if (!_ui.value.draft.formReady) touchedBeforeHydration += field
    }

    fun submit() {
        val snapshot = _ui.value.draft
        if (!snapshot.formReady) return
        draftSaveJob?.cancel()
        viewModelScope.launch {
            persistDraft(snapshot.toFormDraft())
            val result = when (snapshot.mode) {
                SourceMode.M3U_URL -> {
                    val url = snapshot.m3uUrl.trim()
                    if (url.isEmpty()) {
                        showToast("Introdu URL-ul playlist-ului M3U.")
                        return@launch
                    }
                    repo.loadM3uUrl(url, snapshot.m3uMac.trim().ifEmpty { null })
                }

                SourceMode.XTREAM -> {
                    val host = snapshot.host.trim()
                    val username = snapshot.username.trim()
                    val password = snapshot.password
                    if (host.isEmpty() || username.isEmpty() || password.isBlank()) {
                        showToast("Completează host, utilizator și parola Xtream.")
                        return@launch
                    }
                    repo.loadXtream(host, username, password)
                }

                SourceMode.STALKER -> {
                    val portal = snapshot.portal.trim()
                    val mac = snapshot.mac.trim()
                    if (portal.isEmpty() || !MAC_REGEX.matches(mac)) {
                        showToast("Completează portalul și un MAC valid (AA:BB:CC:DD:EE:FF).")
                        return@launch
                    }
                    repo.loadStalker(portal, mac)
                }
            }
            result.onSuccess {
                showToast("Playlist loaded")
                logLoaded(snapshot)
            }.onFailure { error ->
                showToast(error.message ?: "Încărcarea sursei a eșuat.")
            }
        }
    }

    fun loadM3uFile(content: String) {
        viewModelScope.launch {
            val result = repo.loadM3uRaw(content)
            result.onSuccess {
                showToast("Playlist loaded")
                runCatching { Log.i(TAG, "SOURCES loaded mode=M3U_FILE") }
            }.onFailure { error ->
                showToast(error.message ?: "Fișierul M3U nu a putut fi încărcat.")
            }
        }
    }

    fun clearSource() {
        viewModelScope.launch {
            repo.clearSource()
        }
    }

    fun toggleFavorite(id: String) {
        repo.toggleFavorite(id)
    }

    fun consumeToast() {
        _ui.update { it.copy(draft = it.draft.copy(toast = null)) }
    }

    fun playChannel(channel: Channel) {
        _ui.update { it.copy(activeChannel = channel) }
    }

    suspend fun resolveStream(channel: Channel): String = repo.resolveStream(channel)

    private suspend fun restoreDraft() {
        val stored = repo.loadStoredDraft()
        val restored = if (stored != null) {
            DraftState(
                mode = stored.mode,
                m3uUrl = stored.m3uUrl,
                m3uMac = stored.m3uMac,
                host = stored.host,
                username = stored.username,
                password = stored.password,
                portal = stored.portal,
                mac = stored.mac,
            )
        } else {
            prefillFromSource(repo.state.value.source)
        }
        val hadPreHydrationEdits = touchedBeforeHydration.isNotEmpty()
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
        if (DraftField.HOST in touchedBeforeHydration) merged = merged.copy(host = edited.host)
        if (DraftField.USERNAME in touchedBeforeHydration) merged = merged.copy(username = edited.username)
        if (DraftField.PASSWORD in touchedBeforeHydration) merged = merged.copy(password = edited.password)
        if (DraftField.PORTAL in touchedBeforeHydration) merged = merged.copy(portal = edited.portal)
        if (DraftField.MAC in touchedBeforeHydration) merged = merged.copy(mac = edited.mac)
        return merged
    }

    private fun prefillFromSource(source: SourceConfig?): DraftState = when (source) {
        is SourceConfig.M3uUrl -> DraftState(
            mode = SourceMode.M3U_URL,
            m3uUrl = source.url,
            m3uMac = source.mac.orEmpty(),
        )

        is SourceConfig.Xtream -> DraftState(
            mode = SourceMode.XTREAM,
            host = source.host,
            username = source.username,
            password = source.password,
        )

        is SourceConfig.Stalker -> DraftState(
            mode = SourceMode.STALKER,
            portal = source.portal,
            mac = source.mac,
        )

        is SourceConfig.M3uFile, null -> DraftState(mode = SourceMode.M3U_URL)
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
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Keep the form usable even if a draft write fails; the next edit retries.
        }
    }

    private fun showToast(message: String) {
        _ui.update { it.copy(draft = it.draft.copy(toast = message)) }
    }

    private fun logLoaded(draft: DraftState) {
        val detail = when (draft.mode) {
            SourceMode.M3U_URL ->
                "url=${UrlSafety.maskUrl(draft.m3uUrl.trim())} mac=${UrlSafety.maskMac(draft.m3uMac.trim())}"

            SourceMode.XTREAM ->
                "host=${UrlSafety.maskUrl(draft.host.trim())}"

            SourceMode.STALKER ->
                "portal=${UrlSafety.maskUrl(draft.portal.trim())} mac=${UrlSafety.maskMac(draft.mac.trim())}"
        }
        runCatching { Log.i(TAG, "SOURCES loaded mode=${draft.mode} $detail") }
    }

    private fun DraftState.toFormDraft(): FormDraft = FormDraft(
        mode = mode,
        m3uUrl = m3uUrl,
        m3uMac = m3uMac,
        host = host,
        username = username,
        password = password,
        portal = portal,
        mac = mac,
    )

    private companion object {
        const val TAG = "JARVIS"
        const val DEBOUNCE_MS = 300L
        val MAC_REGEX = Regex("^([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}$")
    }
}
