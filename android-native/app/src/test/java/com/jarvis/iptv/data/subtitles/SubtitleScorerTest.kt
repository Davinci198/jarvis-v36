package com.jarvis.iptv.data.subtitles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleScorerTest {
    private fun result(
        id: String,
        movieName: String,
        year: Int? = null,
        season: Int? = null,
        episode: Int? = null,
        releaseName: String = "",
        fileName: String = "",
        downloads: Int = 0,
    ) = SubtitleSearchResult(
        id = id,
        fileName = fileName.ifEmpty { "$id.srt" },
        releaseName = releaseName.ifEmpty { movieName },
        movieName = movieName,
        year = year,
        season = season,
        episode = episode,
        downloads = downloads,
        format = "srt",
        downloadUrl = "https://example.test/$id",
        language = "rum",
    )

    @Test
    fun exactTitleWithMatchingYearIsPickedAutomatically() {
        val query = SubtitleQuery(title = "Film Test", year = 2020)
        val wrongYear = result("wrong", "Film Test", year = 1999, downloads = 5000)
        val good = result("good", "Film Test", year = 2020, downloads = 10)
        val scores = mapOf("good" to SubtitleScorer.score(good, query), "wrong" to SubtitleScorer.score(wrongYear, query))
        assertTrue(scores["good"]!! >= SubtitleScorer.AUTO_THRESHOLD)
        assertTrue(scores["good"]!! > scores["wrong"]!!)
        assertEquals(good, SubtitleScorer.pickBest(listOf(wrongYear, good), query))
    }

    @Test
    fun matchingSeriesEpisodeBeatsWrongEpisode() {
        val query = SubtitleQuery(title = "Breaking Bad", season = 2, episode = 5)
        val wrong = result("wrong", "Breaking Bad", season = 2, episode = 6, downloads = 9000)
        val right = result("right", "Breaking Bad", season = 2, episode = 5, downloads = 5)
        assertTrue(SubtitleScorer.score(right, query) > SubtitleScorer.score(wrong, query))
        assertEquals(right, SubtitleScorer.pickBest(listOf(wrong, right), query))
    }

    @Test
    fun seriesYearMismatchDoesNotPenalizeEpisodeResult() {
        val query = SubtitleQuery(title = "Charmed", year = 2018, season = 4, episode = 1)
        val episodeYear = result(
            "reboot",
            "Charmed",
            year = 2022,
            season = 4,
            episode = 1,
            downloads = 212,
        )
        val premiereYear = result(
            "premiere",
            "Charmed",
            year = 2018,
            season = 4,
            episode = 1,
            downloads = 212,
        )
        assertEquals(
            SubtitleScorer.score(premiereYear, query),
            SubtitleScorer.score(episodeYear, query),
            0.001,
        )
    }

    @Test
    fun wrongTitleIsRejectedEvenWithSeasonMatch() {
        val query = SubtitleQuery(title = "Breaking Bad", season = 2, episode = 5)
        val unrelated = result("other", "Completely Different Show", season = 2, episode = 5, downloads = 100)
        assertTrue(SubtitleScorer.score(unrelated, query) <= 20.0)
        assertNull(SubtitleScorer.pickBest(listOf(unrelated), query))
    }

    @Test
    fun popularityBreaksTiesBetweenEqualMatches() {
        val query = SubtitleQuery(title = "Film Test", year = 2020)
        val popular = result("a", "Film Test", year = 2020, downloads = 4000)
        val rare = result("b", "Film Test", year = 2020, downloads = 3)
        assertEquals(popular, SubtitleScorer.pickBest(listOf(rare, popular), query))
    }

    @Test
    fun releaseTokensImprovePartialTitleMatch() {
        val query = SubtitleQuery(title = "Film Test")
        val plain = result("plain", "Film Test", releaseName = "Other Group")
        val release = result("release", "Film", releaseName = "Release Film Test 1080p", fileName = "Film.Test.srt")
        assertNotNull(SubtitleScorer.pickBest(listOf(plain, release), query))
        assertTrue(
            SubtitleScorer.score(release, query) > SubtitleScorer.score(result("p2", "Film", releaseName = "Other"), query),
        )
    }
}
