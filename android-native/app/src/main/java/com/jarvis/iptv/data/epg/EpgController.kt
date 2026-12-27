package com.jarvis.iptv.data.epg

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.remote.magHeadersFor
import com.jarvis.iptv.util.JarvisLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class EpgController(
    private val remote: EpgRemote,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clock: () -> Long = System::currentTimeMillis,
    private val maxStalkerChannels: Int = 96,
    private val cache: EpgDiskCache? = null,
) {
    private data class Active(
        val sourceId: String,
        val source: SourceConfig,
        val channelsRef: List<Channel>,
        val liveChannels: List<Channel>,
        val wantedTvgIds: Set<String>,
    )

    private val _state = MutableStateFlow(EpgState())
    val state: StateFlow<EpgState> = _state.asStateFlow()

    private val lock = Any()
    private var active: Active? = null
    private var generation = 0
    private var bulkJob: Job? = null
    private var bulkStarted = false
    private val stalkerJobs = mutableMapOf<String, Job>()
    private val stalkerAttempted = mutableSetOf<String>()
    private val stalkerFailures = mutableMapOf<String, Int>()
    private val stalkerOrder = LinkedHashSet<String>()
    private var lastStalkerRequestChannelId: String? = null
    private var lastStalkerRequestAtMs: Long = Long.MIN_VALUE

    fun prepare(source: SourceConfig?, channels: List<Channel>) {
        val newActive = source?.let { src ->
            val live = channels.filter { it.kind == ChannelKind.LIVE }
            Active(
                sourceId = src.sourceId,
                source = src,
                channelsRef = channels,
                liveChannels = live,
                wantedTvgIds = live.mapNotNull { EpgSourceUrls.normalizeTvgId(it.tvgId) }.toSet(),
            )
        }
        val current: Active?
        synchronized(lock) {
            val old = active
            if (old == null && newActive == null) return
            if (old != null && newActive != null &&
                old.sourceId == newActive.sourceId &&
                old.source == newActive.source &&
                old.channelsRef === newActive.channelsRef
            ) {
                return
            }
            generation += 1
            bulkJob?.cancel()
            bulkJob = null
            stalkerJobs.values.forEach { it.cancel() }
            stalkerJobs.clear()
            stalkerAttempted.clear()
            stalkerFailures.clear()
            stalkerOrder.clear()
            lastStalkerRequestChannelId = null
            lastStalkerRequestAtMs = Long.MIN_VALUE
            bulkStarted = false
            active = newActive
            current = newActive
        }
        val cached = current?.let { cache?.load(it.sourceId) }
        _state.value = cached ?: EpgState(sourceId = current?.sourceId, status = EpgStatus.IDLE)
        if (cached != null) {
            JarvisLog.i(
                "EPG cache loaded channels=${cached.channelPrograms.size} " +
                    "programs=${cached.channelPrograms.values.sumOf { it.size }}"
            )
        }
        if (current != null) {
            JarvisLog.i(
                "EPG prepare source=${current.source.javaClass.simpleName} " +
                    "live=${current.liveChannels.size} tvgIds=${current.wantedTvgIds.size}"
            )
        } else {
            JarvisLog.i("EPG prepare source=none")
        }
    }

    fun refresh(): Job? {
        val current: Active
        val job: Job?
        synchronized(lock) {
            val activeNow = active ?: return null
            current = activeNow
            generation += 1
            bulkJob?.cancel()
            bulkJob = null
            stalkerJobs.values.forEach { it.cancel() }
            stalkerJobs.clear()
            stalkerAttempted.clear()
            stalkerFailures.clear()
            stalkerOrder.clear()
            lastStalkerRequestChannelId = null
            lastStalkerRequestAtMs = Long.MIN_VALUE
            bulkStarted = false
            _state.update { state ->
                if (state.sourceId == current.sourceId) {
                    state.copy(
                        status = EpgStatus.IDLE,
                        loadingChannelIds = emptySet(),
                        channelPrograms = if (current.source is SourceConfig.Stalker) {
                            emptyMap()
                        } else {
                            state.channelPrograms
                        },
                    )
                } else {
                    state
                }
            }
            if (current.source is SourceConfig.Stalker) {
                job = null
            } else {
                ensureBulk(current)
                job = bulkJob
            }
        }
        JarvisLog.i("EPG refresh source=${current.source.javaClass.simpleName}")
        return job
    }

    fun request(channel: Channel?) {
        val current = active ?: return
        when (current.source) {
            is SourceConfig.Stalker -> {
                val target = channel ?: return
                if (target.kind != ChannelKind.LIVE || !target.stalker) return
                val now = clock()
                val shouldSkip = synchronized(lock) {
                    val inFlight = stalkerJobs.containsKey(target.id)
                    val hasPrograms = _state.value.channelPrograms[target.id]
                        ?.any { it.endMs > now } == true
                    val recentDuplicate = lastStalkerRequestChannelId == target.id &&
                        (now - lastStalkerRequestAtMs) in 0L..999L
                    // Skip in-flight/fresh duplicates; allow retry when previous attempt failed.
                    val skip = inFlight || hasPrograms || (recentDuplicate && target.id in stalkerAttempted)
                    if (!skip) {
                        lastStalkerRequestChannelId = target.id
                        lastStalkerRequestAtMs = now
                    }
                    skip
                }
                if (shouldSkip) return
                ensureStalker(current, target)
            }

            is SourceConfig.M3uUrl -> ensureBulk(current)
            is SourceConfig.Xtream -> ensureBulk(current)
            is SourceConfig.M3uFile -> ensureBulk(current)
        }
    }

    private fun ensureBulk(current: Active) {
        synchronized(lock) {
            if (active?.sourceId != current.sourceId || bulkStarted) return
            bulkStarted = true
            _state.update { state ->
                if (state.sourceId == current.sourceId) {
                    state.copy(status = EpgStatus.LOADING)
                } else {
                    state
                }
            }
            val gen = generation
            bulkJob = scope.launch { loadBulk(current, gen) }
        }
    }

    private suspend fun loadBulk(current: Active, gen: Int) {
        try {
            val urls = when (val source = current.source) {
                is SourceConfig.M3uUrl -> remote.fetchPlaylistEpgUrls(source.url, source.mac)
                is SourceConfig.Xtream -> listOf(
                    EpgSourceUrls.xtreamXmltvUrl(source.host, source.username, source.password)
                )

                is SourceConfig.M3uFile -> emptyList()
                is SourceConfig.Stalker -> emptyList()
            }
            if (urls.isEmpty()) {
                markStatus(current.sourceId, EpgStatus.UNAVAILABLE)
                JarvisLog.i("EPG unavailable reason=no-url")
                return
            }
            if (current.wantedTvgIds.isEmpty()) {
                markStatus(current.sourceId, EpgStatus.UNAVAILABLE)
                JarvisLog.i("EPG unavailable reason=no-tvg-ids")
                return
            }
            val now = clock()
            val merged = linkedMapOf<String, List<EpgProgram>>()
            var lastError: Exception? = null
            for (url in urls.take(MAX_XMLTV_URLS)) {
                try {
                    val headers = xmltvHeaders(current.source, url)
                    val parsed = remote.fetchXmltv(
                        url = url,
                        headers = headers,
                        wantedTvgIds = current.wantedTvgIds,
                        nowMs = now,
                        windowMs = XmltvParser.DEFAULT_WINDOW_MS,
                        maxPerChannel = XmltvParser.DEFAULT_MAX_PER_CHANNEL,
                    )
                    for ((tvgId, programs) in parsed) {
                        val combined = (merged[tvgId].orEmpty() + programs)
                            .distinctBy { it.startMs to it.title }
                            .sortedBy { it.startMs }
                            .take(XmltvParser.DEFAULT_MAX_PER_CHANNEL)
                        if (combined.isNotEmpty()) merged[tvgId] = combined
                    }
                    if (merged.keys.containsAll(current.wantedTvgIds)) break
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    lastError = error
                    JarvisLog.w("EPG xmltv failed type=${error.javaClass.simpleName}")
                }
            }
            if (merged.isEmpty() && lastError != null) {
                markStatus(current.sourceId, EpgStatus.ERROR)
                JarvisLog.w("EPG xmltv failed all sources")
                return
            }
            val channelPrograms = LinkedHashMap<String, List<EpgProgram>>()
            for (channel in current.liveChannels) {
                val tvgId = EpgSourceUrls.normalizeTvgId(channel.tvgId) ?: continue
                val programs = merged[tvgId] ?: continue
                if (programs.isNotEmpty()) channelPrograms[channel.id] = programs
            }
            if (!isCurrent(current.sourceId, gen)) return
            val nowSaved = clock()
            _state.value = EpgState(
                sourceId = current.sourceId,
                status = EpgStatus.READY,
                channelPrograms = channelPrograms,
                loadingChannelIds = emptySet(),
                updatedAtMs = nowSaved,
            )
            cache?.save(current.sourceId, channelPrograms, nowSaved)
            JarvisLog.i(
                "EPG xmltv ready channels=${channelPrograms.size} " +
                    "programs=${channelPrograms.values.sumOf { it.size }}"
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (isCurrent(current.sourceId, gen)) {
                markStatus(current.sourceId, EpgStatus.ERROR)
                JarvisLog.w("EPG bulk failed type=${error.javaClass.simpleName}")
            }
        }
    }

    private fun xmltvHeaders(source: SourceConfig, url: String): Map<String, String> {
        if (source is SourceConfig.M3uUrl &&
            !source.mac.isNullOrBlank() &&
            EpgSourceUrls.sameOrigin(source.url, url)
        ) {
            return magHeadersFor(url, source.mac)
        }
        return emptyMap()
    }

    private fun ensureStalker(current: Active, target: Channel) {
        val evictedJobs = mutableListOf<Job>()
        synchronized(lock) {
            if (active?.sourceId != current.sourceId) return
            if (target.id in stalkerAttempted || stalkerJobs.containsKey(target.id)) return
            stalkerAttempted += target.id
            stalkerOrder.add(target.id)
            val evicted = mutableListOf<String>()
            while (stalkerOrder.size > maxStalkerChannels.coerceAtLeast(1)) {
                val oldest = stalkerOrder.first()
                stalkerOrder.remove(oldest)
                if (oldest != target.id) {
                    stalkerAttempted.remove(oldest)
                    stalkerFailures.remove(oldest)
                    evicted += oldest
                    stalkerJobs.remove(oldest)?.let { evictedJobs += it }
                }
            }
            _state.update { state ->
                if (state.sourceId != current.sourceId) {
                    state
                } else {
                    val kept = state.channelPrograms.filterKeys { key -> key !in evicted }
                    state.copy(
                        channelPrograms = kept,
                        loadingChannelIds = state.loadingChannelIds - evicted.toSet() + target.id,
                    )
                }
            }
            val gen = generation
            stalkerJobs[target.id] = scope.launch { loadStalker(current, target, gen) }
        }
        evictedJobs.forEach { it.cancel() }
    }

    private suspend fun loadStalker(current: Active, target: Channel, gen: Int) {
        try {
            val source = current.source as? SourceConfig.Stalker
                ?: throw IllegalStateException("Not a Stalker source")
            val programs = remote.fetchStalkerShortEpg(
                portal = source.portal,
                mac = source.mac,
                channelId = target.id,
                nowMs = clock(),
            )
            synchronized(lock) { stalkerFailures.remove(target.id) }
            applyStalker(current.sourceId, target.id, programs, gen)
            JarvisLog.i("EPG stalker ready channel=${target.id} programs=${programs.size}")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            synchronized(lock) {
                if (active?.sourceId == current.sourceId) {
                    val attempts = (stalkerFailures[target.id] ?: 0) + 1
                    stalkerFailures[target.id] = attempts
                    if (attempts < MAX_STALKER_ATTEMPTS) {
                        stalkerAttempted.remove(target.id)
                    }
                }
            }
            applyStalker(current.sourceId, target.id, emptyList(), gen)
            JarvisLog.w("EPG stalker failed channel=${target.id} type=${error.javaClass.simpleName}")
        } finally {
            val self = currentCoroutineContext()[Job]
            synchronized(lock) {
                if (stalkerJobs[target.id] === self) stalkerJobs.remove(target.id)
            }
        }
    }

    private fun applyStalker(sourceId: String, channelId: String, programs: List<EpgProgram>, gen: Int) {
        var snapshotToSave: Map<String, List<EpgProgram>>? = null
        synchronized(lock) {
            if (active?.sourceId != sourceId || generation != gen) return
            if (channelId !in stalkerOrder && channelId !in stalkerAttempted) return
            _state.update { state ->
                if (state.sourceId != sourceId) {
                    state
                } else {
                    val next = LinkedHashMap<String, List<EpgProgram>>()
                    for (id in stalkerOrder) {
                        val value = if (id == channelId) programs else state.channelPrograms[id]
                        if (value != null) next[id] = value
                    }
                    if (channelId !in next) next[channelId] = programs
                    state.copy(
                        channelPrograms = next,
                        loadingChannelIds = state.loadingChannelIds - channelId,
                        updatedAtMs = clock(),
                    )
                }
            }
            val snapshot = _state.value
            if (snapshot.sourceId == sourceId && programs.isNotEmpty()) {
                snapshotToSave = snapshot.channelPrograms
            }
        }
        snapshotToSave?.let { cache?.save(sourceId, it, clock()) }
    }

    private fun markStatus(sourceId: String, status: EpgStatus) {
        _state.update { state ->
            if (state.sourceId == sourceId) state.copy(status = status) else state
        }
    }

    private fun isCurrent(sourceId: String, gen: Int): Boolean =
        synchronized(lock) { active?.sourceId == sourceId && generation == gen }

    companion object {
        private const val MAX_XMLTV_URLS = 2
        private const val MAX_STALKER_ATTEMPTS = 2
    }
}
