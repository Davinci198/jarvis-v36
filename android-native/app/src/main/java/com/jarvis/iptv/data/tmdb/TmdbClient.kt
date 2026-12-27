package com.jarvis.iptv.data.tmdb

import com.jarvis.iptv.data.remote.HttpFetcher
import com.jarvis.iptv.util.JarvisLog

interface TmdbRemote {
    suspend fun validate(auth: TmdbAuth): Boolean
    suspend fun search(
        auth: TmdbAuth,
        mediaType: TmdbMediaType,
        query: String,
        year: Int?,
    ): List<TmdbSearchResult>

    suspend fun details(
        auth: TmdbAuth,
        mediaType: TmdbMediaType,
        id: Int,
        language: String,
    ): TmdbMetadata?
}

class TmdbClient(private val http: HttpFetcher) : TmdbRemote {
    override suspend fun validate(auth: TmdbAuth): Boolean {
        val url = TmdbModels.endpointUrl(
            path = "/configuration",
            params = mapOf("language" to "en-US"),
            auth = auth,
        )
        val response = http.getText(
            url = url,
            headers = TmdbModels.headersFor(auth),
            maxBytes = 512 * 1024,
            retries = 0,
        )
        JarvisLog.i("TMDB validate status=${response.status}")
        return response.status == 200
    }

    override suspend fun search(
        auth: TmdbAuth,
        mediaType: TmdbMediaType,
        query: String,
        year: Int?,
    ): List<TmdbSearchResult> {
        val path = if (mediaType == TmdbMediaType.MOVIE) "/search/movie" else "/search/tv"
        val params = linkedMapOf(
            "query" to query,
            "language" to "ro-RO",
            "include_adult" to "false",
        )
        if (year != null) {
            if (mediaType == TmdbMediaType.MOVIE) {
                params["year"] = year.toString()
            } else {
                params["first_air_date_year"] = year.toString()
            }
        }
        val url = TmdbModels.endpointUrl(path, params, auth)
        val response = http.getText(
            url = url,
            headers = TmdbModels.headersFor(auth),
            maxBytes = 2 * 1024 * 1024,
            retries = 1,
        )
        if (response.status != 200) {
            JarvisLog.w("TMDB search status=${response.status}")
            return emptyList()
        }
        val parsed = TmdbModels.parseSearch(response.body, mediaType)
        JarvisLog.i("TMDB search results=${parsed.size} type=$mediaType")
        return parsed
    }

    override suspend fun details(
        auth: TmdbAuth,
        mediaType: TmdbMediaType,
        id: Int,
        language: String,
    ): TmdbMetadata? {
        val path = if (mediaType == TmdbMediaType.MOVIE) "/movie/$id" else "/tv/$id"
        val url = TmdbModels.endpointUrl(path, mapOf("language" to language), auth)
        val response = http.getText(
            url = url,
            headers = TmdbModels.headersFor(auth),
            maxBytes = 2 * 1024 * 1024,
            retries = 1,
        )
        if (response.status != 200) {
            JarvisLog.w("TMDB details status=${response.status} id=$id")
            return null
        }
        return TmdbModels.parseDetails(response.body, mediaType)
    }
}
