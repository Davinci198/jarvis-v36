package com.jarvis.iptv.data.model

import java.text.Normalizer
import java.util.Locale

/**
 * Normalizes chaotic provider order without touching lists that are already arranged:
 * - VOD titles are sorted alphabetically (case-insensitive) within each group only
 *   when the provider order is not already alphabetical.
 * - SERIES episodes are grouped by show and ordered by season/episode within each
 *   group only when the provider order is not already normalized.
 * - LIVE channels and the positions of other groups/kinds are left untouched.
 */
object ChannelOrdering {
    private data class EpisodeKey(
        val showKey: String,
        val season: Int,
        val episode: Int,
    )

    private data class KeyedSeries(
        val channel: Channel,
        val key: EpisodeKey,
    )

    private data class KeyedMovie(
        val channel: Channel,
        val key: String,
    )

    private val EPISODE_PATTERNS = listOf(
        Regex("\\bS(\\d{1,2})\\s*E(\\d{1,3})\\b", RegexOption.IGNORE_CASE),
        Regex("\\bSeason\\s*(\\d{1,2})\\s*Episode\\s*(\\d{1,3})\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(\\d{1,2})x(\\d{1,3})\\b", RegexOption.IGNORE_CASE),
    )

    private val SERIES_COMPARATOR = compareBy<KeyedSeries> { it.key.showKey }
        .thenBy { it.key.season }
        .thenBy { it.key.episode }

    fun normalize(channels: List<Channel>): List<Channel> {
        if (channels.size < 2) return channels
        val slots = LinkedHashMap<Pair<ChannelKind, String>, MutableList<Int>>()
        channels.forEachIndexed { index, channel ->
            if (channel.kind == ChannelKind.VOD || channel.kind == ChannelKind.SERIES) {
                val group = channel.group?.trim().orEmpty()
                slots.getOrPut(channel.kind to group) { mutableListOf() } += index
            }
        }
        if (slots.isEmpty()) return channels
        var result: MutableList<Channel>? = null
        for ((key, indices) in slots) {
            if (indices.size < 2) continue
            val items = indices.map { channels[it] }
            val ordered = when (key.first) {
                ChannelKind.VOD -> sortedMovies(items)
                ChannelKind.SERIES -> sortedSeries(items)
                else -> items
            }
            if (ordered === items) continue
            val target = result ?: channels.toMutableList().also { result = it }
            indices.forEachIndexed { slot, index -> target[index] = ordered[slot] }
        }
        return result ?: channels
    }

    private fun sortedMovies(items: List<Channel>): List<Channel> {
        val keyed = items.map { KeyedMovie(it, sortKey(it.name)) }
        for (index in 1 until keyed.size) {
            if (keyed[index - 1].key > keyed[index].key) {
                return keyed.sortedWith(compareBy { it.key }).map { it.channel }
            }
        }
        return items
    }

    private fun sortedSeries(items: List<Channel>): List<Channel> {
        val keyed = items.map { KeyedSeries(it, seriesKey(it.name)) }
        for (index in 1 until keyed.size) {
            if (SERIES_COMPARATOR.compare(keyed[index - 1], keyed[index]) > 0) {
                return keyed.sortedWith(SERIES_COMPARATOR).map { it.channel }
            }
        }
        return items
    }

    private fun seriesKey(name: String): EpisodeKey {
        for (pattern in EPISODE_PATTERNS) {
            val match = pattern.find(name) ?: continue
            val rawShow = name.substring(0, match.range.first)
                .trim()
                .trimEnd('-', ':', '–', '—', '|', '.', '(', '[', ')', ']', ' ')
                .trim()
            val season = match.groupValues[1].toIntOrNull() ?: 0
            val episode = match.groupValues[2].toIntOrNull() ?: 0
            return EpisodeKey(
                showKey = sortKey(rawShow.ifEmpty { name }),
                season = season,
                episode = episode,
            )
        }
        return EpisodeKey(sortKey(name), 0, 0)
    }

    private fun sortKey(raw: String): String {
        val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
        val folded = buildString(decomposed.length) {
            for (char in decomposed) {
                if (Character.getType(char) != Character.NON_SPACING_MARK.toInt()) {
                    append(char.lowercaseChar())
                }
            }
        }
        val start = folded.indexOfFirst { it.isLetterOrDigit() }
        val key = if (start >= 0) folded.substring(start) else folded
        return key.ifEmpty { raw.trim().lowercase(Locale.ROOT) }
    }
}
