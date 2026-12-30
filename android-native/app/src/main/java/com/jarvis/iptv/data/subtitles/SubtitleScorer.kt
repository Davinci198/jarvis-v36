package com.jarvis.iptv.data.subtitles

import kotlin.math.ln
import kotlin.math.min

/**
 * Pure relevance score (0..100) for an OpenSubtitles result against a query.
 * Prefers title match, year, season/episode, release token overlap and popularity.
 */
object SubtitleScorer {
    const val AUTO_THRESHOLD = 55.0

    fun score(result: SubtitleSearchResult, query: SubtitleQuery): Double {
        val queryTokens = SubtitleTitle.tokenize(query.title)
        val movieTokens = SubtitleTitle.tokenize(result.movieName)
        val releaseTokens = SubtitleTitle.tokenize(result.releaseName + " " + result.fileName)
        val titleScore = maxOf(
            titleMatchScore(queryTokens, movieTokens, SubtitleTitle.normalizeForMatch(query.title)),
            titleMatchScore(queryTokens, releaseTokens, SubtitleTitle.normalizeForMatch(query.title)),
        )
        if (titleScore <= 0.0) {
            return min(20.0, popularityScore(result.downloads))
        }
        var total = titleScore
        total += yearScore(result, query)
        total += seriesScore(result, query)
        total += releaseOverlapScore(queryTokens, releaseTokens, movieTokens)
        total += popularityScore(result.downloads)
        return total.coerceIn(0.0, 100.0)
    }

    fun pickBest(
        results: List<SubtitleSearchResult>,
        query: SubtitleQuery,
        threshold: Double = AUTO_THRESHOLD,
    ): SubtitleSearchResult? =
        results.asSequence()
            .map { it to score(it, query) }
            .filter { it.second >= threshold }
            .sortedWith(
                compareByDescending<Pair<SubtitleSearchResult, Double>> { it.second }
                    .thenByDescending { it.first.downloads }
                    .thenBy { it.first.id },
            )
            .firstOrNull()
            ?.first

    internal fun titleMatchScore(queryTokens: Set<String>, candidateTokens: Set<String>, normalizedQuery: String): Double {
        if (queryTokens.isEmpty() || candidateTokens.isEmpty()) return 0.0
        val candidateNormalized = candidateTokens.joinToString(" ")
        if (candidateNormalized == normalizedQuery) return 60.0
        val overlap = queryTokens.count { it in candidateTokens }
        if (overlap == 0) return 0.0
        val ratio = overlap.toDouble() / queryTokens.size.toDouble()
        return 50.0 * ratio
    }

    private fun yearScore(result: SubtitleSearchResult, query: SubtitleQuery): Double {
        if (query.isSeries) return 0.0
        val queryYear = query.year ?: return 0.0
        val resultYear = result.year ?: return 0.0
        return if (resultYear == queryYear) 20.0 else -25.0
    }

    private fun seriesScore(result: SubtitleSearchResult, query: SubtitleQuery): Double {
        if (!query.isSeries) return 0.0
        var total = 0.0
        val querySeason = query.season
        val queryEpisode = query.episode
        if (querySeason != null) {
            val resultSeason = result.season
            total += when {
                resultSeason == null -> -10.0
                resultSeason == querySeason -> 15.0
                else -> -35.0
            }
        }
        if (queryEpisode != null) {
            val resultEpisode = result.episode
            total += when {
                resultEpisode == null -> -15.0
                resultEpisode == queryEpisode -> 15.0
                else -> -35.0
            }
        }
        return total
    }

    private fun releaseOverlapScore(
        queryTokens: Set<String>,
        releaseTokens: Set<String>,
        movieTokens: Set<String>,
    ): Double {
        if (queryTokens.isEmpty() || releaseTokens.isEmpty()) return 0.0
        val extra = queryTokens.count { it in releaseTokens && it !in movieTokens }
        return min(10.0, extra * 2.0)
    }

    private fun popularityScore(downloads: Int): Double {
        if (downloads <= 0) return 0.0
        val scaled = ln(1.0 + downloads.toDouble()) / ln(1.0 + 10_000.0) * 10.0
        return scaled.coerceIn(0.0, 10.0)
    }
}
