package com.jarvis.iptv.data.omdb

import com.jarvis.iptv.data.remote.HttpFetcher
import com.jarvis.iptv.data.remote.TextResponse
import com.jarvis.iptv.util.JarvisLog

interface OmdbRemote {
    suspend fun validate(key: String): Boolean

    suspend fun lookupByTitle(
        key: String,
        title: String,
        year: Int?,
        mediaType: OmdbMediaType,
    ): OmdbMetadata?

    suspend fun search(
        key: String,
        title: String,
        year: Int?,
        mediaType: OmdbMediaType,
    ): List<OmdbSearchResult>

    suspend fun lookupById(key: String, imdbId: String): OmdbMetadata?
}

class OmdbClient(private val http: HttpFetcher) : OmdbRemote {
    override suspend fun validate(key: String): Boolean {
        val response = request(
            params = linkedMapOf(
                "apikey" to key,
                "t" to VALIDATION_TITLE,
                "type" to OmdbMediaType.MOVIE.apiType,
                "r" to "json",
            ),
            maxBytes = 512 * 1024,
            retries = 0,
        )
        if (response.status == 401) return false
        if (!response.ok) {
            JarvisLog.w("OMDB validate status=${response.status}")
            return false
        }
        if (OmdbModels.isInvalidApiKey(response.body)) return false
        if (OmdbModels.parseDetails(response.body) != null) return true
        if (OmdbModels.isLimitReached(response.body)) return true
        val error = OmdbModels.parseError(response.body)
        JarvisLog.w("OMDB validate error=${error?.take(80) ?: "unreadable response"}")
        return false
    }

    override suspend fun lookupByTitle(
        key: String,
        title: String,
        year: Int?,
        mediaType: OmdbMediaType,
    ): OmdbMetadata? {
        val params = linkedMapOf(
            "apikey" to key,
            "t" to title,
            "plot" to "full",
            "r" to "json",
            "type" to mediaType.apiType,
        )
        if (year != null) params["y"] = year.toString()
        val response = request(params, maxBytes = 2 * 1024 * 1024, retries = 1)
        if (!response.ok) {
            JarvisLog.w("OMDB lookup status=${response.status}")
            return null
        }
        val metadata = OmdbModels.parseDetails(response.body)
        if (metadata == null) {
            val error = OmdbModels.parseError(response.body)
            JarvisLog.i("OMDB lookup not found error=${error?.take(80) ?: "none"}")
        } else {
            JarvisLog.i("OMDB lookup found type=${mediaType.apiType} genres=${metadata.genres.size}")
        }
        return metadata
    }

    override suspend fun search(
        key: String,
        title: String,
        year: Int?,
        mediaType: OmdbMediaType,
    ): List<OmdbSearchResult> {
        val params = linkedMapOf(
            "apikey" to key,
            "s" to title,
            "r" to "json",
            "type" to mediaType.apiType,
        )
        if (year != null) params["y"] = year.toString()
        val response = request(params, maxBytes = 2 * 1024 * 1024, retries = 1)
        if (!response.ok) {
            JarvisLog.w("OMDB search status=${response.status}")
            return emptyList()
        }
        val results = OmdbModels.parseSearch(response.body)
        JarvisLog.i("OMDB search results=${results.size} type=${mediaType.apiType}")
        return results
    }

    override suspend fun lookupById(key: String, imdbId: String): OmdbMetadata? {
        val response = request(
            params = linkedMapOf(
                "apikey" to key,
                "i" to imdbId,
                "plot" to "full",
                "r" to "json",
            ),
            maxBytes = 2 * 1024 * 1024,
            retries = 1,
        )
        if (!response.ok) {
            JarvisLog.w("OMDB lookupById status=${response.status}")
            return null
        }
        val metadata = OmdbModels.parseDetails(response.body)
        JarvisLog.i("OMDB lookupById found=${metadata != null}")
        return metadata
    }

    private suspend fun request(
        params: Map<String, String>,
        maxBytes: Int,
        retries: Int,
    ): TextResponse = http.getText(
        url = OmdbModels.endpointUrl(params),
        headers = mapOf("Accept" to "application/json"),
        maxBytes = maxBytes,
        retries = retries,
    )

    private companion object {
        const val VALIDATION_TITLE = "Inception"
    }
}
