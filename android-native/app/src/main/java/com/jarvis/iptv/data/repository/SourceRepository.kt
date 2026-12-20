package com.jarvis.iptv.data.repository

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.FormDraft
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.model.deriveProviderGroups
import com.jarvis.iptv.data.remote.M3uParser
import com.jarvis.iptv.data.remote.M3uRemote
import com.jarvis.iptv.data.remote.MacUtils
import com.jarvis.iptv.data.remote.StalkerRemote
import com.jarvis.iptv.data.remote.StalkerUtils
import com.jarvis.iptv.data.remote.UrlSafety
import com.jarvis.iptv.data.remote.XtreamRemote
import com.jarvis.iptv.data.remote.magHeadersFor
import com.jarvis.iptv.data.storage.SourceStorage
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

data class SourceState(
    val source: SourceConfig? = null,
    val channels: List<Channel> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val providerGroups: ProviderGroups = ProviderGroups(),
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

    suspend fun hydrate() {
        JarvisLog.i("REPO hydrate start")
        try {
            val data = storage.loadAll()
            cachedDraft = data.draft
            draftLoaded = true
            _state.update {
                it.copy(
                    source = data.source,
                    channels = data.channels,
                    favorites = data.favorites,
                    providerGroups = data.providerGroups,
                    loading = false,
                    error = null,
                    hydrated = true,
                )
            }
            JarvisLog.i(
                "REPO hydrate ok source=${data.source?.javaClass?.simpleName ?: "none"} " +
                    "channels=${data.channels.size} favorites=${data.favorites.size}"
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

    suspend fun loadM3uUrl(url: String, mac: String?): Result<Unit> = persistLoad("m3u_url") {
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
            throw IllegalStateException("Playlist-ul M3U nu conține niciun canal.")
        }
        JarvisLog.i("REPO M3U parsed channels=${channels.size}")
        val source = SourceConfig.M3uUrl(
            url = url,
            mac = effectiveMac,
            sourceId = newSourceId("local-m3u"),
        )
        LoadedSource(source, channels, deriveProviderGroups(channels))
    }

    suspend fun loadM3uRaw(content: String): Result<Unit> = persistLoad("m3u_file") {
        JarvisLog.i("REPO loadM3uRaw start chars=${content.length}")
        val channels = M3uParser.parse(content)
        if (channels.isEmpty()) {
            throw IllegalStateException("Fișierul nu conține canale M3U valide (#EXTINF + URL).")
        }
        JarvisLog.i("REPO M3U file parsed channels=${channels.size}")
        val source = SourceConfig.M3uFile(
            url = "local-file",
            sourceId = newSourceId("local-file"),
        )
        LoadedSource(source, channels, deriveProviderGroups(channels))
    }

    suspend fun loadXtream(host: String, username: String, password: String): Result<Unit> = persistLoad("xtream") {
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

    suspend fun loadStalker(portal: String, mac: String): Result<Unit> = persistLoad("stalker") {
        JarvisLog.i(
            "REPO loadStalker start portal=${UrlSafety.maskUrl(portal)} mac=${UrlSafety.maskMac(mac)}"
        )
        val loaded = stalker.load(portal, mac)
        JarvisLog.i("REPO loadStalker parsed channels=${loaded.channels.size} warnings=${loaded.warnings.size}")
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
            "REPO resolveStream id=${channel.id} kind=${channel.kind} stalker=${channel.stalker} hasUrl=${channel.url.isNotBlank()}"
        )
        if (channel.url.isNotBlank()) {
            JarvisLog.i("REPO resolveStream direct url=${UrlSafety.maskUrl(channel.url)}")
            return channel.url
        }
        val cmd = channel.cmd
        if (channel.stalker && !cmd.isNullOrBlank()) {
            val source = _state.value.source
            if (source !is SourceConfig.Stalker) {
                JarvisLog.w("REPO resolveStream failed: Stalker source not active")
                throw IllegalStateException("Sursa Stalker nu este activă — reîncarcă portalul din SRC.")
            }
            val resolved = stalker.resolveLink(source.portal, source.mac, channel.kind, cmd)
            if (resolved.isBlank()) {
                JarvisLog.w("REPO resolveStream failed: blank Stalker link")
                throw IllegalStateException("Portalul nu a returnat un link de redare.")
            }
            JarvisLog.i("REPO resolveStream Stalker link=${UrlSafety.maskUrl(resolved)}")
            return resolved
        }
        if (channel.kind == ChannelKind.SERIES) {
            JarvisLog.w("REPO resolveStream failed: series without episodes")
            throw IllegalStateException("Seriile nu au episoade încă — alege un canal Live sau VOD.")
        }
        JarvisLog.w("REPO resolveStream failed: no URL/cmd")
        throw IllegalStateException("Canalul nu are un stream valid.")
    }

    suspend fun clearSource() {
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

    private suspend fun persistLoad(
        label: String,
        block: suspend () -> LoadedSource,
    ): Result<Unit> {
        val previous = _state.value
        JarvisLog.i("REPO load $label begin (previous=${previous.source?.javaClass?.simpleName ?: "none"})")
        _state.update { it.copy(loading = true, error = null) }
        return try {
            val (source, channels, groups) = block()
            storage.saveChannels(source, channels, groups)
            storage.saveSource(source)
            _state.update {
                it.copy(
                    source = source,
                    channels = channels,
                    providerGroups = groups,
                    loading = false,
                    error = null,
                )
            }
            JarvisLog.i("REPO load $label success sourceId=${source.sourceId} channels=${channels.size}")
            Result.success(Unit)
        } catch (error: CancellationException) {
            JarvisLog.w("REPO load $label cancelled")
            _state.update {
                it.copy(
                    source = previous.source,
                    channels = previous.channels,
                    providerGroups = previous.providerGroups,
                    loading = false,
                )
            }
            throw error
        } catch (error: Exception) {
            val message = error.message ?: "Încărcarea sursei a eșuat."
            JarvisLog.e("REPO load $label failed", error)
            _state.update {
                it.copy(
                    source = previous.source,
                    channels = previous.channels,
                    providerGroups = previous.providerGroups,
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
