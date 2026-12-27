package com.jarvis.iptv.data.tmdb

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.util.JarvisLog
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Resolves movie/series metadata from TMDB using the user's own API key or
 * Read Access Token (entered in Settings and stored encrypted). Results are
 * memoized in memory with a small LRU so detail screens stay cheap.
 */
class TmdbRepository(
    private val remote: TmdbRemote,
    private val keyStore: TmdbKeyStore,
) {
    private val cache = object : LinkedHashMap<String, TmdbMetadata?>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TmdbMetadata?>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }
    private val lookupMutex = Mutex()

    fun isConnected(): Boolean = keyStore.load() != null

    suspend fun connect(rawKey: String): TmdbConnectResult {
        val trimmed = rawKey.trim()
        val auth = TmdbModels.authFor(trimmed) ?: return TmdbConnectResult.INVALID_KEY
        val valid = try {
            remote.validate(auth)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            JarvisLog.w("TMDB connect failed: ${error.javaClass.simpleName}")
            return TmdbConnectResult.NETWORK_ERROR
        }
        if (!valid) return TmdbConnectResult.REJECTED
        keyStore.save(trimmed)
        synchronized(cache) { cache.clear() }
        return TmdbConnectResult.CONNECTED
    }

    fun disconnect() {
        keyStore.clear()
        synchronized(cache) { cache.clear() }
    }

    suspend fun metadataFor(channel: Channel): TmdbMetadata? {
        val mediaType = when (channel.kind) {
            ChannelKind.VOD -> TmdbMediaType.MOVIE
            ChannelKind.SERIES -> TmdbMediaType.TV
            ChannelKind.LIVE -> return null
        }
        val key = keyStore.load() ?: return null
        val auth = TmdbModels.authFor(key) ?: return null
        val query = TmdbModels.parseQuery(channel.name)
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
                lookup(auth, mediaType, query)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                JarvisLog.w("TMDB lookup failed: ${error.javaClass.simpleName}")
                null
            }
            synchronized(cache) { cache[cacheKey] = resolved }
            resolved
        }
    }

    private suspend fun lookup(
        auth: TmdbAuth,
        mediaType: TmdbMediaType,
        query: TmdbQuery,
    ): TmdbMetadata? {
        var results = remote.search(auth, mediaType, query.title, query.year)
        if (results.isEmpty() && query.year != null) {
            results = remote.search(auth, mediaType, query.title, null)
        }
        val best = TmdbModels.bestMatch(results, query.title, query.year) ?: return null
        val details = remote.details(auth, mediaType, best.id, PREFERRED_LANGUAGE)
            ?: return TmdbModels.metadataFromSearch(best)
        if (!details.overview.isNullOrBlank()) return details
        val fallback = try {
            remote.details(auth, mediaType, best.id, FALLBACK_LANGUAGE)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
        val fallbackOverview = fallback?.overview?.takeIf { it.isNotBlank() } ?: return details
        return details.copy(overview = fallbackOverview)
    }

    private data class CacheHit(val value: TmdbMetadata?)

    private companion object {
        const val MAX_CACHE_ENTRIES = 120
        const val PREFERRED_LANGUAGE = "ro-RO"
        const val FALLBACK_LANGUAGE = "en-US"
    }
}
