package com.jarvis.iptv.data.subtitles

import java.io.File
import kotlinx.coroutines.CancellationException

/** Coordinates search, download, decoding and cache persistence for subtitles. */
class SubtitleRepository(
    private val cache: SubtitleCache,
    private val client: OpenSubtitlesClient,
) {
    suspend fun search(query: SubtitleQuery): Result<List<SubtitleSearchResult>> = client.search(query)

    /** Runs the automatic search; returns null when no result reaches the confidence threshold. */
    suspend fun autoPick(query: SubtitleQuery): Result<File?> {
        val results = client.search(query).getOrElse { return Result.failure(it) }
        val best = SubtitleScorer.pickBest(results, query) ?: return Result.success(null)
        return fetchAndStore(best, query).map { it as File? }
    }

    suspend fun downloadManual(result: SubtitleSearchResult, query: SubtitleQuery): Result<File> =
        fetchAndStore(result, query)

    fun cacheKey(result: SubtitleSearchResult, query: SubtitleQuery): String =
        cache.cacheKey(
            listId = query.listId,
            title = query.title,
            year = query.year,
            season = query.season,
            episode = query.episode,
            language = query.language,
            fileId = result.id,
        )

    private suspend fun fetchAndStore(result: SubtitleSearchResult, query: SubtitleQuery): Result<File> {
        val key = cacheKey(result, query)
        cache.read(key)?.let { return Result.success(it) }
        val bytes = client.download(result).getOrElse { return Result.failure(it) }
        return try {
            val text = SubtitleCodec.decode(bytes)
            if (text.isBlank()) throw IllegalStateException("Empty subtitle")
            Result.success(cache.write(key, text))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }
}
