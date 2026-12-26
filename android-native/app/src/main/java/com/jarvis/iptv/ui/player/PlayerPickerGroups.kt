package com.jarvis.iptv.ui.player

import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.PlaybackTarget
import com.jarvis.iptv.data.model.ResolvedCustomCategory
import com.jarvis.iptv.ui.channels.ChannelFilters

/**
 * Group model for the in-player live channel picker.
 *
 * Custom groups always come first (newest first), followed by All, Favorites
 * and the provider groups. Group ids are prefixed so a provider group can never
 * collide with Favorites or a custom group.
 */
internal object PlayerPickerGroups {
    const val FAVORITES = "__picker_favorites__"
    private const val CATEGORY_PREFIX = "__picker_category__:"

    fun categoryGroupId(categoryId: String): String = CATEGORY_PREFIX + categoryId

    fun isCategoryGroup(group: String?): Boolean = group?.startsWith(CATEGORY_PREFIX) == true

    fun categoryIdOf(group: String): String = group.removePrefix(CATEGORY_PREFIX)

    /** Initial active group when a player was opened from a custom category scope. */
    fun activeGroup(selectedGroup: String?, scopeCategoryId: String?): String? =
        selectedGroup ?: scopeCategoryId?.let { categoryGroupId(it) }

    fun canBrowseGroups(kind: ChannelKind, groupIds: List<String>): Boolean =
        kind == ChannelKind.LIVE && groupIds.size > 1

    fun orderedCategories(categories: List<ResolvedCustomCategory>): List<ResolvedCustomCategory> =
        categories.sortedByDescending { it.category.createdAt }

    fun groupIds(
        categories: List<ResolvedCustomCategory>,
        providerGroups: List<String>,
    ): List<String> {
        val custom = orderedCategories(categories).map { categoryGroupId(it.id) }
        val provider = providerGroups.filterNot { it == ChannelFilters.ALL }
        return (custom + ChannelFilters.ALL + FAVORITES + provider).distinct()
    }

    fun liveCategoryTargets(category: ResolvedCustomCategory): List<PlaybackTarget> =
        category.entries.mapNotNull { entry ->
            val channel = entry.channel
            if (entry.providerActive && channel != null && channel.kind == ChannelKind.LIVE) {
                PlaybackTarget(entry.listId, channel)
            } else {
                null
            }
        }

    fun targetsForGroup(
        group: String,
        currentLiveTargets: List<PlaybackTarget>,
        favorites: Set<String>,
        categories: List<ResolvedCustomCategory>,
    ): List<PlaybackTarget> = when {
        group == ChannelFilters.ALL -> currentLiveTargets
        group == FAVORITES -> currentLiveTargets.filter { it.channel.id in favorites }
        isCategoryGroup(group) -> {
            val categoryId = categoryIdOf(group)
            categories.firstOrNull { it.id == categoryId }
                ?.let(::liveCategoryTargets)
                .orEmpty()
        }

        else -> currentLiveTargets
            .filter { ChannelFilters.matchesGroup(it.channel, group) }
            .ifEmpty { currentLiveTargets }
    }

    fun groupCount(
        group: String,
        currentLiveTargets: List<PlaybackTarget>,
        favorites: Set<String>,
        categories: List<ResolvedCustomCategory>,
    ): Int = targetsForGroup(group, currentLiveTargets, favorites, categories).size
}
