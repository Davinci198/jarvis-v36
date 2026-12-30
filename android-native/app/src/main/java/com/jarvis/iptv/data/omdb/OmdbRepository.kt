package com.jarvis.iptv.data.omdb

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.util.JarvisLog
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Resolves movie/series metadata from OMDb using the user's own free API key
 * (email only, no personal contact details required). Results are memoized in
 * memory with a small LRU so detail screens stay cheap.
 */
class OmdbRepository(
    private val remote: OmdbRemote,
    private val keyStore: OmdbKeyStore,
) {
    private val cache = object : LinkedHashMap<String, OmdbMetadata?>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, OmdbMetadata?>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }
    private val lookupMutex = Mutex()

    fun isConnected(): Boolean = keyStore.load() != null

    suspend fun connect(rawKey: String): OmdbConnectResult {
        val key = OmdbModels.apiKeyFor(rawKey) ?: return OmdbConnectResult.INVALID_KEY
        val valid = try {
            remote.validate(key)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            JarvisLog.w("OMDB connect failed: ${error.javaClass.simpleName}")
            return OmdbConnectResult.NETWORK_ERROR
        }
        if (!valid) return OmdbConnectResult.REJECTED
        keyStore.save(key)
        synchronized(cache) { cache.clear() }
        return OmdbConnectResult.CONNECTED
    }

    fun disconnect() {
        keyStore.clear()
        synchronized(cache) { cache.clear() }
    }

    suspend fun metadataFor(channel: Channel): OmdbMetadata? {
        val mediaType = when (channel.kind) {
            ChannelKind.VOD -> OmdbMediaType.MOVIE
            ChannelKind.SERIES -> OmdbMediaType.SERIES
            ChannelKind.LIVE -> return null
        }
        val key = keyStore.load()?.let { OmdbModels.apiKeyFor(it) } ?: return null
        val query = OmdbModels.parseQuery(channel.name, channel.year)
        if (query.title.isBlank()) return null
        val cacheKey = "${mediaType.name}|${query.title.lowercase(Locale.ROOT)}|${query.year ?: ""}"
        val cached = synchronized(cache) {
            if (cache.containsKey(cacheKey)) CacheHit(cache[cacheKey]) else null
        }
        if (cached != null) return cached.value
        return lookupMutex.withLock {
            val afterWait = synchronized(cache) {
                if (cache.containsKey(cacheKey)) CacheHit(cache[cacheKey]) else null
            }
            if (afterWait != null) return@withLock afterWait.value
            val resolved = try {
                lookup(key, mediaType, query)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                JarvisLog.w("OMDB lookup failed: ${error.javaClass.simpleName}")
                null
            }
            synchronized(cache) { cache[cacheKey] = resolved }
            resolved
        }
    }

    private suspend fun lookup(
        key: String,
        mediaType: OmdbMediaType,
        query: OmdbQuery,
    ): OmdbMetadata? {
        val direct = remote.lookupByTitle(key, query.title, query.year, mediaType)
        if (direct != null) return direct
        if (query.year != null) {
            val withoutYear = remote.lookupByTitle(key, query.title, null, mediaType)
            if (withoutYear != null) return withoutYear
        }
        var results = remote.search(key, query.title, query.year, mediaType)
        if (results.isEmpty() && query.year != null) {
            results = remote.search(key, query.title, null, mediaType)
        }
        val best = OmdbModels.bestMatch(results, query.title, query.year) ?: return null
        return remote.lookupById(key, best.imdbId) ?: OmdbModels.metadataFromSearch(best)
    }

    private data class CacheHit(val value: OmdbMetadata?)

    private companion object {
        const val MAX_CACHE_ENTRIES = 120
    }
}
