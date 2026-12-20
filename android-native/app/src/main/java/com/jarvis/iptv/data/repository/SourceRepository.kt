package com.jarvis.iptv.data.repository

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.FormDraft
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.remote.M3uParser
import com.jarvis.iptv.data.remote.M3uRemote
import com.jarvis.iptv.data.remote.MacUtils
import com.jarvis.iptv.data.remote.StalkerRemote
import com.jarvis.iptv.data.remote.StalkerUtils
import com.jarvis.iptv.data.remote.XtreamRemote
import com.jarvis.iptv.data.storage.SourceStorage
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

data class SourceState(
    val source: SourceConfig? = null,
    val channels: List<Channel> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val loading: Boolean = false,
    val error: String? = null,
    val hydrated: Boolean = false,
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

    suspend fun hydrate() {
        try {
            val data = storage.loadAll()
            cachedDraft = data.draft
            draftLoaded = true
            _state.update {
                it.copy(
                    source = data.source,
                    channels = data.channels,
                    favorites = data.favorites,
                    loading = false,
                    error = null,
                    hydrated = true,
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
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

    suspend fun loadM3uUrl(url: String, mac: String?): Result<Unit> = persistLoad {
        val effectiveMac = if (!mac.isNullOrBlank()) {
            MacUtils.normalize(mac)
        } else {
            MacUtils.detectFromUrl(url)
        }
        val content = m3u.fetch(url, effectiveMac)
        val channels = M3uParser.parse(content)
        if (channels.isEmpty()) {
            throw IllegalStateException("Playlist-ul M3U nu conține niciun canal.")
        }
        val source = SourceConfig.M3uUrl(
            url = url,
            mac = effectiveMac,
            sourceId = newSourceId("local-m3u"),
        )
        source to channels
    }

    suspend fun loadM3uRaw(content: String): Result<Unit> = persistLoad {
        val channels = M3uParser.parse(content)
        if (channels.isEmpty()) {
            throw IllegalStateException("Fișierul nu conține canale M3U valide (#EXTINF + URL).")
        }
        val source = SourceConfig.M3uFile(
            url = "local-file",
            sourceId = newSourceId("local-file"),
        )
        source to channels
    }

    suspend fun loadXtream(host: String, username: String, password: String): Result<Unit> = persistLoad {
        val loaded = xtream.load(host, username, password)
        val source = SourceConfig.Xtream(
            host = host,
            username = username,
            password = password,
            sourceId = newSourceId("xtream"),
        )
        source to loaded.channels
    }

    suspend fun loadStalker(portal: String, mac: String): Result<Unit> = persistLoad {
        val loaded = stalker.load(portal, mac)
        if (loaded.channels.isEmpty()) {
            val warning = loaded.warnings.firstOrNull()
            throw IllegalStateException(
                if (warning != null) {
                    "Portalul nu a returnat canale: $warning"
                } else {
                    "Portalul nu a returnat niciun canal pentru acest MAC."
                }
            )
        }
        val source = SourceConfig.Stalker(
            portal = loaded.portal.ifBlank { portal },
            mac = loaded.mac.ifBlank { StalkerUtils.normalizeMac(mac) },
            sourceId = newSourceId("stalker"),
        )
        source to loaded.channels
    }

    suspend fun resolveStream(channel: Channel): String {
        if (channel.url.isNotBlank()) return channel.url
        val cmd = channel.cmd
        if (channel.stalker && !cmd.isNullOrBlank()) {
            val source = _state.value.source
            if (source !is SourceConfig.Stalker) {
                throw IllegalStateException("Sursa Stalker nu este activă — reîncarcă portalul din SRC.")
            }
            val resolved = stalker.resolveLink(source.portal, source.mac, channel.kind, cmd)
            if (resolved.isBlank()) {
                throw IllegalStateException("Portalul nu a returnat un link de redare.")
            }
            return resolved
        }
        if (channel.kind == ChannelKind.SERIES) {
            throw IllegalStateException("Seriile nu au episoade încă — alege un canal Live sau VOD.")
        }
        throw IllegalStateException("Canalul nu are un stream valid.")
    }

    suspend fun clearSource() {
        _state.update {
            it.copy(
                source = null,
                channels = emptyList(),
                loading = false,
                error = null,
            )
        }
        try {
            storage.clearSourceAndChannels()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _state.update { it.copy(error = error.message) }
        }
    }

    fun toggleFavorite(id: String) {
        _state.update { current ->
            val favorites = if (id in current.favorites) {
                current.favorites - id
            } else {
                current.favorites + id
            }
            current.copy(favorites = favorites)
        }
        scope.launch {
            // Snapshot inside the lock: whichever write lands last persists the latest set.
            favoritesMutex.withLock {
                val latest = _state.value.favorites
                runCatching { storage.saveFavorites(latest) }
            }
        }
    }

    fun isFavorite(id: String): Boolean = id in _state.value.favorites

    private suspend fun persistLoad(
        block: suspend () -> Pair<SourceConfig, List<Channel>>,
    ): Result<Unit> {
        val previous = _state.value
        _state.update { it.copy(loading = true, error = null) }
        return try {
            val (source, channels) = block()
            storage.saveChannels(source, channels)
            storage.saveSource(source)
            _state.update {
                it.copy(
                    source = source,
                    channels = channels,
                    loading = false,
                    error = null,
                )
            }
            Result.success(Unit)
        } catch (error: CancellationException) {
            _state.update {
                it.copy(
                    source = previous.source,
                    channels = previous.channels,
                    loading = false,
                )
            }
            throw error
        } catch (error: Exception) {
            val message = error.message ?: "Încărcarea sursei a eșuat."
            _state.update {
                it.copy(
                    source = previous.source,
                    channels = previous.channels,
                    loading = false,
                    error = message,
                )
            }
            Result.failure(error)
        }
    }

    private fun newSourceId(prefix: String): String {
        val time = System.currentTimeMillis().toString(36)
        val random = UUID.randomUUID().toString().replace("-", "").take(6)
        return "$prefix-$time-$random"
    }
}
