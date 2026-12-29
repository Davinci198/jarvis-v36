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
import kotlinx.coroutines.delay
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
    private val maxStalkerChannels: Int = 512,
    private val cache: EpgDiskCache? = null,
) {
    private data class Active(
        val sourceId: String,
        val source: SourceConfig,
        val channelsRef: List<Channel>,
        val liveChannels: List<Channel>,
        val overrides: Map<String, String> = emptyMap(),
        val channelTvgIds: Map<String, String> = emptyMap(),
        val channelNameKeys: Map<String, String> = emptyMap(),
        val wantedTvgIds: Set<String> = emptySet(),
        val wantedChannelNames: Set<String> = emptySet(),
    )

    private val _state = MutableStateFlow(EpgState())
    val state: StateFlow<EpgState> = _state.asStateFlow()

    private val lock = Any()
    private var active: Active? = null
    private var generation = 0
    private var bulkJob: Job? = null
    private var bulkStarted = false
    private var stalkerBulkJob: Job? = null
    private var stalkerBulkAttempted = false
    private var stalkerBulkAttemptedAtMs = 0L
    private var stalkerBulkLoadedAtMs = 0L
    private var stalkerBulkDisabled = false
    private var cacheLoadJob: Job? = null
    private var cacheSaveJob: Job? = null
    private val stalkerJobs = mutableMapOf<String, Job>()
    private val stalkerAttempted = mutableSetOf<String>()
    private val stalkerFailures = mutableMapOf<String, Int>()
    private val stalkerOrder = LinkedHashSet<String>()
    private val stalkerRetryAfterMs = mutableMapOf<String, Long>()
    private var lastStalkerRequestChannelId: String? = null
    private var lastStalkerRequestAtMs: Long = Long.MIN_VALUE

    fun prepare(
        source: SourceConfig?,
        channels: List<Channel>,
        epgOverrides: Map<String, String> = emptyMap(),
    ) {
        val newActive = source?.let { src ->
            val live = channels.filter { it.kind == ChannelKind.LIVE }
            val explicitOverrides = LinkedHashMap<String, String>()
            val channelTvgIds = LinkedHashMap<String, String>()
            val channelNameKeys = LinkedHashMap<String, String>()
            for (channel in live) {
                val override = EpgSourceUrls.normalizeTvgId(
                    epgOverrides[EpgSourceUrls.epgMapKey(src.sourceId, channel.id)],
                )
                if (override != null) explicitOverrides[channel.id] = override
                val explicit = override ?: EpgSourceUrls.normalizeTvgId(channel.tvgId)
                if (explicit != null) channelTvgIds[channel.id] = explicit
                val nameKey = EpgSourceUrls.normalizeChannelName(channel.name)
                if (nameKey.isNotEmpty()) channelNameKeys[channel.id] = nameKey
            }
            Active(
                sourceId = src.sourceId,
                source = src,
                channelsRef = channels,
                liveChannels = live,
                overrides = explicitOverrides,
                channelTvgIds = channelTvgIds,
                channelNameKeys = channelNameKeys,
                wantedTvgIds = channelTvgIds.values.toSet(),
                wantedChannelNames = channelNameKeys.values.toSet(),
            )
        }
        val current: Active?
        val gen: Int
        synchronized(lock) {
            val old = active
            if (old == null && newActive == null) return
            if (old != null && newActive != null &&
                old.sourceId == newActive.sourceId &&
                old.source == newActive.source &&
                old.channelsRef === newActive.channelsRef &&
                old.overrides == newActive.overrides
            ) {
                return
            }
            generation += 1
            gen = generation
            bulkJob?.cancel()
            bulkJob = null
            stalkerBulkJob?.cancel()
            stalkerBulkJob = null
            cacheLoadJob?.cancel()
            cacheLoadJob = null
            cacheSaveJob?.cancel()
            cacheSaveJob = null
            stalkerJobs.values.forEach { it.cancel() }
            stalkerJobs.clear()
            stalkerAttempted.clear()
            stalkerFailures.clear()
            stalkerOrder.clear()
            stalkerRetryAfterMs.clear()
            lastStalkerRequestChannelId = null
            lastStalkerRequestAtMs = Long.MIN_VALUE
            bulkStarted = false
            stalkerBulkAttempted = false
            stalkerBulkAttemptedAtMs = 0L
            stalkerBulkLoadedAtMs = 0L
            stalkerBulkDisabled = false
            active = newActive
            current = newActive
        }
        _state.value = EpgState(sourceId = current?.sourceId, status = EpgStatus.IDLE)
        if (current != null) {
            val disk = cache
            if (disk != null) {
                synchronized(lock) {
                    if (active?.sourceId == current.sourceId && generation == gen) {
                        // Reading/decompressing a portal-wide EPG cache can take a moment;
                        // keep it off the main thread.
                        cacheLoadJob = scope.launch {
                            val cached = try {
                                disk.load(current.sourceId)
                            } catch (error: Exception) {
                                JarvisLog.w(
                                    "EPG cache load failed type=${error.javaClass.simpleName}"
                                )
                                null
                            }
                            if (cached != null) applyCached(current, cached, gen)
                        }
                    }
                }
            }
            JarvisLog.i(
                "EPG prepare source=${current.source.javaClass.simpleName} " +
                    "live=${current.liveChannels.size} tvgIds=${current.wantedTvgIds.size} " +
                    "nameKeys=${current.wantedChannelNames.size} overrides=${current.overrides.size}"
            )
        } else {
            JarvisLog.i("EPG prepare source=none")
        }
    }

    private fun applyCached(current: Active, cached: EpgState, gen: Int) {
        var mergedChannels: Map<String, List<EpgProgram>>? = null
        synchronized(lock) {
            if (active?.sourceId != current.sourceId || generation != gen) return
            val now = clock()
            val existing = _state.value
            if (existing.sourceId != current.sourceId) return
            val merged = LinkedHashMap(cached.channelPrograms)
            for ((channelId, programs) in existing.channelPrograms) {
                if (programs.isEmpty()) continue
                merged[channelId] = mergePrograms(
                    existing = merged[channelId].orEmpty(),
                    incoming = programs.filter { it.endMs > now },
                    now = now,
                )
            }
            val hasPrograms = merged.values.any { it.isNotEmpty() }
            _state.value = existing.copy(
                status = when {
                    existing.status == EpgStatus.LOADING -> EpgStatus.LOADING
                    hasPrograms -> EpgStatus.READY
                    else -> existing.status
                },
                channelPrograms = merged,
                updatedAtMs = maxOf(existing.updatedAtMs, cached.updatedAtMs),
            )
            if (hasPrograms) {
                mergedChannels = merged
                if (current.source is SourceConfig.Stalker && !stalkerBulkAttempted) {
                    val freshChannels = current.liveChannels.count { channel ->
                        merged[channel.id]?.any { it.endMs > now } == true
                    }
                    if (freshChannels >= minOf(
                            current.liveChannels.size,
                            BULK_EPG_DETECT_CHANNELS,
                        ).coerceAtLeast(1)
                    ) {
                        // The cached data already covers all live channels, so treat it as
                        // a completed bulk load; refresh after BULK_REFRESH_MS from its save time.
                        stalkerBulkAttempted = true
                        stalkerBulkAttemptedAtMs = cached.updatedAtMs
                        stalkerBulkLoadedAtMs = cached.updatedAtMs.coerceAtLeast(1L)
                    }
                }
            }
        }
        mergedChannels?.let { programs ->
            JarvisLog.i(
                "EPG cache loaded channels=${programs.size} " +
                    "programs=${programs.values.sumOf { it.size }}"
            )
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
            stalkerBulkJob?.cancel()
            stalkerBulkJob = null
            cacheLoadJob?.cancel()
            cacheLoadJob = null
            cacheSaveJob?.cancel()
            cacheSaveJob = null
            stalkerJobs.values.forEach { it.cancel() }
            stalkerJobs.clear()
            stalkerAttempted.clear()
            stalkerFailures.clear()
            stalkerOrder.clear()
            stalkerRetryAfterMs.clear()
            lastStalkerRequestChannelId = null
            lastStalkerRequestAtMs = Long.MIN_VALUE
            bulkStarted = false
            stalkerBulkAttempted = false
            stalkerBulkAttemptedAtMs = 0L
            stalkerBulkLoadedAtMs = 0L
            stalkerBulkDisabled = false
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
                cache?.clear()
                maybeStartStalkerBulk(current, clock())
                job = stalkerBulkJob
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
                val now = clock()
                if (channel == null) {
                    maybeStartStalkerBulk(current, now)
                    return
                }
                val target = channel
                if (target.kind != ChannelKind.LIVE || !target.stalker) return
                val shouldSkip = synchronized(lock) {
                    val hasPrograms = _state.value.channelPrograms[target.id]
                        ?.any { it.endMs > now } == true
                    if (!hasPrograms && target.id in stalkerAttempted) {
                        val retryAt = stalkerRetryAfterMs[target.id] ?: Long.MIN_VALUE
                        if (now >= retryAt) {
                            stalkerAttempted.remove(target.id)
                            stalkerRetryAfterMs.remove(target.id)
                        }
                    }
                    val inFlight = stalkerJobs.containsKey(target.id)
                    val recentDuplicate = lastStalkerRequestChannelId == target.id &&
                        (now - lastStalkerRequestAtMs) in 0L..999L
                    // Skip in-flight/fresh duplicates; allow retry when previous attempt failed
                    // or when the previously loaded programs have expired.
                    val skip = inFlight || hasPrograms || (recentDuplicate && target.id in stalkerAttempted)
                    if (!skip) {
                        lastStalkerRequestChannelId = target.id
                        lastStalkerRequestAtMs = now
                    }
                    skip
                }
                maybeStartStalkerBulk(current, now)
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
                is SourceConfig.M3uUrl -> {
                    val autoUrls = if (source.epgUrls.isNotEmpty()) {
                        source.epgUrls
                    } else {
                        val headerUrls = try {
                            remote.fetchPlaylistEpgUrls(source.url, source.mac)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            JarvisLog.w("EPG playlist header failed type=${error.javaClass.simpleName}")
                            emptyList()
                        }
                        M3uEpgDiscovery.discover(
                            playlistUrl = source.url,
                            channelUrls = current.liveChannels.map { it.url },
                            embedded = headerUrls,
                        )
                    }
                    EpgSourceUrls.combineEpgUrls(source.epgUrl, autoUrls)
                }

                is SourceConfig.Xtream -> listOf(
                    EpgSourceUrls.xtreamXmltvUrl(source.host, source.username, source.password)
                )

                is SourceConfig.M3uFile -> {
                    val autoUrls = if (source.epgUrls.isNotEmpty()) {
                        source.epgUrls
                    } else {
                        M3uEpgDiscovery.discover(
                            playlistUrl = null,
                            channelUrls = current.liveChannels.map { it.url },
                            embedded = emptyList(),
                        )
                    }
                    EpgSourceUrls.combineEpgUrls(null, autoUrls)
                }
                is SourceConfig.Stalker -> emptyList()
            }
            if (urls.isEmpty()) {
                markStatus(current.sourceId, EpgStatus.UNAVAILABLE)
                JarvisLog.i("EPG unavailable reason=no-url")
                return
            }
            if (current.wantedTvgIds.isEmpty() && current.wantedChannelNames.isEmpty()) {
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
                        wantedChannelNames = current.wantedChannelNames,
                    )
                    for ((lookupKey, programs) in parsed) {
                        val combined = (merged[lookupKey].orEmpty() + programs)
                            .distinctBy { it.startMs to it.title }
                            .sortedBy { it.startMs }
                            .take(XmltvParser.DEFAULT_MAX_PER_CHANNEL)
                        if (combined.isNotEmpty()) merged[lookupKey] = combined
                    }
                    val covered = if (current.wantedTvgIds.isNotEmpty()) {
                        merged.keys.containsAll(current.wantedTvgIds)
                    } else {
                        current.wantedChannelNames.any { EpgSourceUrls.nameLookupKey(it) in merged }
                    }
                    if (covered) break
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
                val explicitId = current.channelTvgIds[channel.id]
                val explicitPrograms = explicitId?.let { merged[it] }.orEmpty()
                val namePrograms = current.channelNameKeys[channel.id]
                    ?.let { merged[EpgSourceUrls.nameLookupKey(it)] }
                    .orEmpty()
                val programs = if (explicitPrograms.isNotEmpty()) explicitPrograms else namePrograms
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
            scheduleCacheSave(current.sourceId, channelPrograms, nowSaved)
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
                    stalkerRetryAfterMs.remove(oldest)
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
        var savedAt = 0L
        synchronized(lock) {
            if (active?.sourceId != sourceId || generation != gen) return
            if (channelId !in stalkerOrder && channelId !in stalkerAttempted) return
            val now = clock()
            val merged = mergePrograms(
                existing = _state.value.channelPrograms[channelId].orEmpty(),
                incoming = programs,
                now = now,
            )
            stalkerRetryAfterMs[channelId] = if (merged.isEmpty()) {
                now + STALKER_EMPTY_RETRY_MS
            } else {
                merged.maxOf { it.endMs } + 1_000L
            }
            _state.update { state ->
                if (state.sourceId != sourceId) {
                    state
                } else {
                    // Preserve bulk-loaded channels; only per-channel entries are tracked in
                    // stalkerOrder and may be evicted by ensureStalker().
                    val next = LinkedHashMap(state.channelPrograms)
                    next[channelId] = merged
                    state.copy(
                        status = if (state.status == EpgStatus.ERROR && merged.isNotEmpty()) {
                            EpgStatus.READY
                        } else {
                            state.status
                        },
                        channelPrograms = next,
                        loadingChannelIds = state.loadingChannelIds - channelId,
                        updatedAtMs = now,
                    )
                }
            }
            val snapshot = _state.value
            if (snapshot.sourceId == sourceId && merged.isNotEmpty()) {
                snapshotToSave = snapshot.channelPrograms
                savedAt = snapshot.updatedAtMs
            }
        }
        snapshotToSave?.let { scheduleCacheSave(sourceId, it, savedAt) }
    }

    private fun maybeStartStalkerBulk(current: Active, now: Long) {
        synchronized(lock) {
            if (active?.sourceId != current.sourceId || stalkerBulkDisabled) return
            val refreshDue = when {
                !stalkerBulkAttempted -> true
                stalkerBulkLoadedAtMs > 0L -> now - stalkerBulkLoadedAtMs >= BULK_REFRESH_MS
                else -> now - stalkerBulkAttemptedAtMs >= BULK_FAIL_RETRY_MS
            }
            if (!refreshDue || stalkerBulkJob?.isActive == true) return
            stalkerBulkAttempted = true
            stalkerBulkAttemptedAtMs = now
            _state.update { state ->
                if (state.sourceId == current.sourceId) {
                    state.copy(status = EpgStatus.LOADING)
                } else {
                    state
                }
            }
            val gen = generation
            stalkerBulkJob = scope.launch { loadStalkerBulk(current, gen) }
        }
    }

    private suspend fun loadStalkerBulk(current: Active, gen: Int) {
        var unsupported = false
        var failed = false
        try {
            val source = current.source as? SourceConfig.Stalker ?: return
            val raw = try {
                remote.fetchStalkerBulkEpg(
                    portal = source.portal,
                    mac = source.mac,
                    nowMs = clock(),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failed = true
                JarvisLog.w("EPG stalker bulk failed type=${error.javaClass.simpleName}")
                null
            }
            if (raw == null) {
                if (!failed) {
                    unsupported = true
                    JarvisLog.i("EPG stalker bulk unavailable; using per-channel EPG")
                }
                return
            }
            val mapped = LinkedHashMap<String, List<EpgProgram>>()
            for (channel in current.liveChannels) {
                val rawId = EpgSourceUrls.stalkerRawChannelId(channel.id)
                val programs = raw[rawId] ?: continue
                if (programs.isNotEmpty()) mapped[channel.id] = programs
            }
            applyStalkerBulk(current.sourceId, mapped, gen)
            JarvisLog.i(
                "EPG stalker bulk mapped channels=${mapped.size} raw=${raw.size}"
            )
        } finally {
            val self = currentCoroutineContext()[Job]
            synchronized(lock) {
                if (stalkerBulkJob === self) stalkerBulkJob = null
                if (active?.sourceId == current.sourceId && generation == gen) {
                    if (unsupported) {
                        stalkerBulkDisabled = true
                    }
                    if (failed || unsupported) {
                        val now = clock()
                        val hasFreshPrograms = _state.value.channelPrograms.values.any { programs ->
                            programs.any { it.endMs > now }
                        }
                        val fallbackStatus = when {
                            hasFreshPrograms -> EpgStatus.READY
                            unsupported -> EpgStatus.IDLE
                            else -> EpgStatus.ERROR
                        }
                        _state.update { state ->
                            if (state.sourceId != current.sourceId) {
                                state
                            } else {
                                state.copy(status = fallbackStatus)
                            }
                        }
                    } else {
                        stalkerBulkLoadedAtMs = clock()
                    }
                }
            }
        }
    }

    private fun applyStalkerBulk(sourceId: String, mapped: Map<String, List<EpgProgram>>, gen: Int) {
        var snapshotToSave: Map<String, List<EpgProgram>>? = null
        var savedAt = 0L
        synchronized(lock) {
            if (active?.sourceId != sourceId || generation != gen) return
            val now = clock()
            _state.update { state ->
                if (state.sourceId != sourceId) {
                    state
                } else {
                    val next = LinkedHashMap(state.channelPrograms)
                    for ((channelId, programs) in mapped) {
                        next[channelId] = mergePrograms(
                            existing = next[channelId].orEmpty(),
                            incoming = programs,
                            now = now,
                        )
                    }
                    state.copy(
                        status = EpgStatus.READY,
                        channelPrograms = next,
                        updatedAtMs = now,
                    )
                }
            }
            val snapshot = _state.value
            if (snapshot.sourceId == sourceId && snapshot.channelPrograms.isNotEmpty()) {
                snapshotToSave = snapshot.channelPrograms
                savedAt = snapshot.updatedAtMs
            }
        }
        snapshotToSave?.let { scheduleCacheSave(sourceId, it, savedAt) }
    }

    private fun mergePrograms(
        existing: List<EpgProgram>,
        incoming: List<EpgProgram>,
        now: Long,
    ): List<EpgProgram> =
        // Keep incoming entries as returned by the remote; callers already filtered
        // them against the request time and clock skew must not drop fresh programs.
        (existing.filter { it.endMs > now } + incoming)
            .associateBy { it.startMs to it.title }
            .values
            .sortedBy { it.startMs }
            .take(STALKER_MAX_PROGRAMS)

    private fun scheduleCacheSave(
        sourceId: String,
        programs: Map<String, List<EpgProgram>>,
        savedAtMs: Long,
    ) {
        val disk = cache ?: return
        synchronized(lock) {
            cacheSaveJob?.cancel()
            cacheSaveJob = scope.launch {
                delay(CACHE_SAVE_DEBOUNCE_MS)
                disk.save(sourceId, programs, savedAtMs)
            }
        }
    }

    private fun markStatus(sourceId: String, status: EpgStatus) {
        _state.update { state ->
            if (state.sourceId == sourceId) state.copy(status = status) else state
        }
    }

    private fun isCurrent(sourceId: String, gen: Int): Boolean =
        synchronized(lock) { active?.sourceId == sourceId && generation == gen }

    companion object {
        private const val MAX_XMLTV_URLS = 6
        private const val MAX_STALKER_ATTEMPTS = 2
        private const val BULK_EPG_DETECT_CHANNELS = 1000
        private const val BULK_REFRESH_MS = 12L * 60L * 60L * 1000L
        private const val BULK_FAIL_RETRY_MS = 10L * 60L * 1000L
        private const val STALKER_EMPTY_RETRY_MS = 5L * 60L * 1000L
        private const val CACHE_SAVE_DEBOUNCE_MS = 750L
        private const val STALKER_MAX_PROGRAMS = 120
    }
}
