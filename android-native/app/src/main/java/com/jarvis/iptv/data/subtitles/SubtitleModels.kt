package com.jarvis.iptv.data.subtitles

/** Query used for OpenSubtitles searches and cache keys. */
data class SubtitleQuery(
    val title: String,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val language: String = "ro",
    val listId: String? = null,
    val originalName: String = "",
    val imdbId: String? = null,
) {
    val isSeries: Boolean get() = season != null || episode != null
}

/** One entry returned by the legacy OpenSubtitles REST search. */
data class SubtitleSearchResult(
    val id: String,
    val fileName: String,
    val releaseName: String,
    val movieName: String,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val downloads: Int = 0,
    val format: String = "",
    val downloadUrl: String = "",
    val language: String = "",
)
